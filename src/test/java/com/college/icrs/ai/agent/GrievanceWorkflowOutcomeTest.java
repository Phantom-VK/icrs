package com.college.icrs.ai.agent;

import com.college.icrs.ai.knowledge.ResolutionGuidanceService;
import com.college.icrs.ai.policy.AutoResolutionPolicyService;
import com.college.icrs.ai.service.SentimentAnalysisService;
import com.college.icrs.config.IcrsProperties;
import com.college.icrs.model.Category;
import com.college.icrs.model.Grievance;
import com.college.icrs.model.Priority;
import com.college.icrs.model.Status;
import com.college.icrs.rag.RagService;
import com.college.icrs.repository.CommentRepository;
import com.college.icrs.repository.StatusHistoryRepository;
import com.college.icrs.service.GrievanceService;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Runs the whole AI workflow with fake models and asserts only on what gets saved. */
class GrievanceWorkflowOutcomeTest {

    private final GrievanceService grievanceService = mock(GrievanceService.class);
    private final IcrsProperties properties = new IcrsProperties();

    @BeforeEach
    void setUp() {
        properties.getAi().setAutoResolveConfidenceThreshold(0.70d);

        Category category = new Category();
        category.setName("IT Support");
        Grievance grievance = new Grievance();
        grievance.setId(5L);
        grievance.setTitle("WiFi");
        grievance.setDescription("WiFi drops in the library.");
        grievance.setCategory(category);
        grievance.setStatus(Status.IN_PROGRESS);
        when(grievanceService.getGrievanceById(5L)).thenReturn(grievance);
    }

    @Test
    void autoResolvesWhenTheModelRecommendsItWithHighConfidence() {
        workflow(classifier(), resolver(true, 0.90d)).process(5L);

        verify(grievanceService).markResolvedByAi(
                eq(5L), eq("Reconnect to the campus network."), anyString(), anyDouble(), anyString(), anyString());
        verify(grievanceService).addSystemComment(eq(5L), anyString(), contains("Reconnect to the campus network."));
    }

    @Test
    void routesToManualReviewWhenTheResolverFails() {
        GrievanceResolverAiService failing = (a, b, c, d, e, f, g, h, i, j, k) -> {
            throw new IllegalStateException("model down");
        };

        workflow(classifier(), failing).process(5L);

        verify(grievanceService).updateAiRecommendation(
                eq(5L), contains("manual review"), anyString(), anyDouble(), anyString(), anyString(), any());
        verify(grievanceService, never()).markResolvedByAi(any(), any(), any(), any(), any(), any());
    }

    @Test
    void savesMediumPriorityWhenTheClassifierFails() {
        GrievanceClassifierAiService failing = (a, b, c, d, e, f, g, h, i) -> {
            throw new IllegalStateException("model down");
        };

        workflow(failing, resolver(false, 0.50d)).process(5L);

        verify(grievanceService).applyAiDecisionMetadata(
                eq(5L), eq(Priority.MEDIUM), isNull(), eq("WiFi"), anyDouble(), anyString(), anyString(), any());
    }

    private GrievanceClassifierAiService classifier() {
        return (a, b, c, d, e, f, g, h, i) -> {
            ClassificationDecision decision = new ClassificationDecision();
            decision.setPriority("LOW");
            decision.setAiTitle("Library WiFi drops");
            decision.setConfidence(0.90d);
            return decision;
        };
    }

    private GrievanceResolverAiService resolver(boolean autoResolve, double confidence) {
        return (a, b, c, d, e, f, g, h, i, j, k) -> {
            ResolutionDecision decision = new ResolutionDecision();
            decision.setAutoResolve(autoResolve);
            decision.setResolutionText("Reconnect to the campus network.");
            decision.setInternalComment("Routine.");
            decision.setConfidence(confidence);
            return decision;
        };
    }

    private GrievanceWorkflowGraph workflow(GrievanceClassifierAiService classifier, GrievanceResolverAiService resolver) {
        SentimentAnalysisService sentiment = mock(SentimentAnalysisService.class);
        when(sentiment.analyze(anyString())).thenReturn(SentimentAnalysisService.SentimentDecision.unavailable());

        RagService rag = mock(RagService.class);
        when(rag.buildContextSection(any())).thenReturn("");

        GrievanceAgentContextService context = new GrievanceAgentContextService(
                grievanceService, sentiment, rag,
                mock(CommentRepository.class), mock(StatusHistoryRepository.class),
                mock(ResolutionGuidanceService.class));

        ChatModel planner = new ChatModel() {
            @Override
            public ChatResponse chat(ChatRequest request) {
                return ChatResponse.builder().aiMessage(AiMessage.from("No extra context needed.")).build();
            }
        };

        AutoResolutionPolicyService policy = mock(AutoResolutionPolicyService.class);
        when(policy.supportsRoutineAutoResolve(any())).thenReturn(true);

        GrievanceAgentActionService actions = new GrievanceAgentActionService(grievanceService, properties, policy);
        ReflectionTestUtils.setField(actions, "modelName", "test-model");

        GrievanceAgentTools tools = new GrievanceAgentTools(
                context,
                new GrievanceContextPlannerAgent(planner, properties, context),
                new GrievanceAgentDecisionService(properties, classifier, resolver),
                actions);
        return new GrievanceWorkflowGraph(tools, new GrievanceWorkflowNodeHandler(tools));
    }
}
