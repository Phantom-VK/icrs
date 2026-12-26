package com.college.icrs.ai.triage;

import com.college.icrs.ai.knowledge.ResolutionGuidanceService;
import com.college.icrs.ai.service.SentimentAnalysisService;
import com.college.icrs.config.IcrsProperties;
import com.college.icrs.model.Category;
import com.college.icrs.model.Grievance;
import com.college.icrs.model.Sentiment;
import com.college.icrs.model.Status;
import com.college.icrs.model.User;
import com.college.icrs.rag.RagService;
import com.college.icrs.service.GrievanceService;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Runs the pipeline with a fake model and asserts on what the model saw and what gets saved. */
class GrievanceTriageServiceTest {

    private static final String CLASSIFIER_REPLY =
            "{\"priority\":\"LOW\",\"aiTitle\":\"Library WiFi drops\",\"confidence\":0.9,\"unexpected\":1}";
    private static final String RESOLVER_REPLY =
            "{\"autoResolve\":true,\"resolutionText\":\"Reconnect.\",\"internalComment\":\"Routine.\",\"confidence\":0.8}";

    private final GrievanceService grievanceService = mock(GrievanceService.class);
    private final TriageResultWriter writer = mock(TriageResultWriter.class);
    private final Category category = new Category();
    private final Grievance grievance = new Grievance();
    private final List<String> prompts = new ArrayList<>();
    private String classifierReply = CLASSIFIER_REPLY;
    private String resolverReply = RESOLVER_REPLY;

    @BeforeEach
    void setUp() {
        category.setName("IT Support");
        category.setHideIdentity(false);
        User staff = new User();
        staff.setEmail("desk@college.edu");
        grievance.setId(5L);
        grievance.setTitle("WiFi");
        grievance.setDescription("WiFi drops in the library.");
        grievance.setCategory(category);
        grievance.setAssignedTo(staff);
        grievance.setStatus(Status.SUBMITTED);
        when(grievanceService.getGrievanceById(5L)).thenReturn(grievance);
    }

    @Test
    void callsTheModelExactlyTwice() {
        service().triage(5L);

        assertThat(prompts).hasSize(2);
    }

    @Test
    void givesBothPromptsTheSensitivityFlagsAndSimilarCases() {
        service().triage(5L);

        assertThat(prompts).allSatisfy(prompt -> assertThat(prompt)
                .contains("sensitiveCategory: false", "hideIdentity: false", "SIMILAR-CASE"));
    }

    @Test
    void neverPutsTheAssigneeAddressInAPrompt() {
        service().triage(5L);

        assertThat(prompts).hasSize(2).noneMatch(prompt -> prompt.contains("desk@college.edu"));
    }

    @Test
    void givesTheResolverTheOfficeGuidanceAndTheClassifiersTitle() {
        service().triage(5L);

        assertThat(prompts.get(1)).contains("OFFICE-GUIDANCE", "classificationTitle: Library WiFi drops");
    }

    @Test
    void handsBothAnswersToTheWriterTogether() {
        service().triage(5L);

        Saved saved = saved();
        assertThat(saved.context().grievanceId()).isEqualTo(5L);
        assertThat(saved.context().statusAtStart()).isEqualTo(Status.SUBMITTED);
        assertThat(saved.context().sentiment()).isEqualTo(Sentiment.NEGATIVE);
        assertThat(saved.classification()).isEqualTo(new Classification("LOW", "Library WiFi drops", 0.9d));
        assertThat(saved.resolution()).isEqualTo(new Resolution(true, "Reconnect.", "Routine.", 0.8d));
    }

    @Test
    void savesMediumPriorityWhenTheClassifierFails() {
        classifierReply = null;

        service().triage(5L);

        assertThat(saved().classification()).isEqualTo(new Classification("MEDIUM", "WiFi", 0.35d));
    }

    @Test
    void sendsTheCaseToManualReviewWhenTheResolverFails() {
        resolverReply = null;

        service().triage(5L);

        Resolution resolution = saved().resolution();
        assertThat(resolution.autoResolve()).isFalse();
        assertThat(resolution.resolutionText()).contains("manual review");
        assertThat(resolution.confidence()).isEqualTo(0.35d);
    }

    @Test
    void cutsALongModelTitleBeforeUsingIt() {
        classifierReply = "{\"priority\":\"LOW\",\"aiTitle\":\"" + "x".repeat(200) + "\",\"confidence\":0.9}";

        service().triage(5L);

        assertThat(saved().classification().aiTitle()).hasSize(120);
    }

    @Test
    void leavesAClosedGrievanceAlone() {
        grievance.setStatus(Status.REJECTED);

        service().triage(5L);

        assertThat(prompts).isEmpty();
        verifyNoInteractions(writer);
    }

    @Test
    void routesSensitiveCasesWithoutSendingAnyTextToTriageIntegrations() {
        category.setSensitive(true);
        assertRoutesDirectlyToStaff();
    }

    @Test
    void routesHiddenIdentityCasesWithoutSendingAnyTextToTriageIntegrations() {
        category.setHideIdentity(true);
        assertRoutesDirectlyToStaff();
    }

    @Test
    void skipsPreviouslyTriagedCases() {
        grievance.setAiDecisionAt(LocalDateTime.now());

        service().triage(5L);

        assertThat(prompts).isEmpty();
        verifyNoInteractions(writer);
    }

    private void assertRoutesDirectlyToStaff() {
        SentimentAnalysisService sentiment = mock(SentimentAnalysisService.class);
        RagService rag = mock(RagService.class);
        ResolutionGuidanceService guidance = mock(ResolutionGuidanceService.class);
        GrievanceClassifier classifier = mock(GrievanceClassifier.class);
        GrievanceResolver resolver = mock(GrievanceResolver.class);
        new GrievanceTriageService(grievanceService, sentiment, rag, guidance, classifier, resolver,
                writer, new IcrsProperties()).triage(5L);

        verify(grievanceService).routeConfidentialGrievanceToStaff(5L);
        verifyNoInteractions(sentiment, rag, guidance, classifier, resolver, writer);
    }

    private record Saved(TriageContext context, Classification classification, Resolution resolution) {
    }

    private Saved saved() {
        ArgumentCaptor<TriageContext> context = ArgumentCaptor.forClass(TriageContext.class);
        ArgumentCaptor<Classification> classification = ArgumentCaptor.forClass(Classification.class);
        ArgumentCaptor<Resolution> resolution = ArgumentCaptor.forClass(Resolution.class);
        verify(writer).write(context.capture(), classification.capture(), resolution.capture());
        return new Saved(context.getValue(), classification.getValue(), resolution.getValue());
    }

    private GrievanceTriageService service() {
        SentimentAnalysisService sentiment = mock(SentimentAnalysisService.class);
        when(sentiment.analyze(anyString()))
                .thenReturn(new SentimentAnalysisService.SentimentDecision(Sentiment.NEGATIVE, 0.9d, "test-sentiment"));
        RagService rag = mock(RagService.class);
        when(rag.buildContextSection(any())).thenReturn("SIMILAR-CASE");
        ResolutionGuidanceService guidance = mock(ResolutionGuidanceService.class);
        when(guidance.buildContext(grievance)).thenReturn("OFFICE-GUIDANCE");

        ChatModel model = new ChatModel() {
            @Override
            public ChatResponse chat(ChatRequest request) {
                String prompt = text(request);
                prompts.add(prompt);
                String reply = prompt.contains("triage classifier") ? classifierReply : resolverReply;
                if (reply == null) {
                    throw new IllegalStateException("model down");
                }
                return ChatResponse.builder().aiMessage(AiMessage.from(reply)).build();
            }
        };
        TriageAiConfiguration ai = new TriageAiConfiguration();
        return new GrievanceTriageService(grievanceService, sentiment, rag, guidance,
                ai.grievanceClassifier(model), ai.grievanceResolver(model), writer, new IcrsProperties());
    }

    private static String text(ChatRequest request) {
        StringBuilder text = new StringBuilder();
        for (ChatMessage message : request.messages()) {
            if (message instanceof SystemMessage system) {
                text.append(system.text()).append('\n');
            } else if (message instanceof UserMessage user) {
                text.append(user.singleText()).append('\n');
            }
        }
        return text.toString();
    }
}
