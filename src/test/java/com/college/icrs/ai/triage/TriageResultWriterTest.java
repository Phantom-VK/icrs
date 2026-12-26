package com.college.icrs.ai.triage;

import com.college.icrs.ai.policy.AutoResolutionPolicyService;
import com.college.icrs.config.IcrsProperties;
import com.college.icrs.model.Category;
import com.college.icrs.model.Grievance;
import com.college.icrs.model.Priority;
import com.college.icrs.model.Sentiment;
import com.college.icrs.model.Status;
import com.college.icrs.repository.GrievanceRepository;
import com.college.icrs.model.Subcategory;
import com.college.icrs.service.GrievanceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TriageResultWriterTest {

    @Mock
    private GrievanceService grievanceService;

    @Mock
    private GrievanceRepository grievanceRepository;

    @Mock
    private AutoResolutionPolicyService autoResolutionPolicyService;

    private TriageResultWriter writer;

    @BeforeEach
    void setUp() {
        IcrsProperties icrsProperties = new IcrsProperties();
        icrsProperties.getAi().setAutoResolveConfidenceThreshold(0.70d);
        writer = new TriageResultWriter(
                grievanceRepository,
                grievanceService,
                new AutoResolutionGate(icrsProperties, autoResolutionPolicyService),
                icrsProperties
        );
        ReflectionTestUtils.setField(writer, "modelName", "deepseek-chat");
    }

    @Test
    void shouldAutoResolveEligibleNonSensitiveGrievance() {
        Grievance grievance = grievance(10L, false, false, "IT Support", "WiFi / Network");
        stubReview(10L, grievance);
        when(autoResolutionPolicyService.supportsRoutineAutoResolve(grievance)).thenReturn(true);

        finalizeDecision(
                10L,
                "mock-sentiment",
                0.94d,
                true,
                "Please reconnect to campus WiFi.",
                "Known campus WiFi issue.",
                0.90d
        );

        ArgumentCaptor<Double> confidenceCaptor = ArgumentCaptor.forClass(Double.class);
        ArgumentCaptor<String> modelCaptor = ArgumentCaptor.forClass(String.class);

        verify(grievanceService).markResolvedByAi(
                eq(10L),
                eq("Please reconnect to campus WiFi."),
                eq("Known campus WiFi issue."),
                confidenceCaptor.capture(),
                modelCaptor.capture(),
                eq("DEEPSEEK_AGENTIC_V1")
        );
        verify(grievanceService).addSystemComment(
                10L,
                "ai.system@icrs.local",
                "[AI Auto-Resolution]\nPlease reconnect to campus WiFi."
        );
        verify(grievanceService, never()).updateAiRecommendation(
                anyLong(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any()
        );

        assertThat(confidenceCaptor.getValue()).isEqualTo(0.92d, within(0.0001d));
        assertThat(modelCaptor.getValue()).isEqualTo("deepseek-chat + sentiment:mock-sentiment");
    }

    @Test
    void shouldRouteSensitiveGrievanceToManualReviewEvenWhenAutoResolveIsRequested() {
        Grievance grievance = grievance(11L, true, true, "Harassment / PoSH", "PoSH Complaint");
        stubReview(11L, grievance);

        finalizeDecision(
                11L,
                "mock-sentiment",
                0.97d,
                true,
                "Auto response from AI",
                "LLM suggested auto resolution",
                0.97d
        );

        ArgumentCaptor<Double> confidenceCaptor = ArgumentCaptor.forClass(Double.class);

        verify(grievanceService).updateAiRecommendation(
                eq(11L),
                eq("Auto response from AI"),
                eq("LLM suggested auto resolution"),
                confidenceCaptor.capture(),
                eq("deepseek-chat + sentiment:mock-sentiment"),
                eq("DEEPSEEK_AGENTIC_V1"),
                any()
        );
        verify(grievanceService, never()).markResolvedByAi(
                anyLong(),
                anyString(),
                anyString(),
                anyDouble(),
                anyString(),
                anyString()
        );
        verify(grievanceService, never()).addSystemComment(anyLong(), anyString(), anyString());
        verifyNoInteractions(autoResolutionPolicyService);

        assertThat(confidenceCaptor.getValue()).isEqualTo(0.97d, within(0.0001d));
    }

    @Test
    void shouldRouteToManualReviewBelowTheConfidenceThreshold() {
        stubReview(12L, grievance(12L, false, false, "IT Support", "WiFi / Network"));

        finalizeDecision(12L, null, 0.60d, true, "Reconnect.", "Note", 0.60d);

        verify(grievanceService, never()).markResolvedByAi(any(), any(), any(), any(), any(), any());
    }

    @Test
    void shouldRouteToManualReviewWithoutResolutionText() {
        stubReview(13L, grievance(13L, false, false, "IT Support", "WiFi / Network"));

        finalizeDecision(13L, null, 0.95d, true, "  ", "Note", 0.95d);

        verify(grievanceService, never()).markResolvedByAi(any(), any(), any(), any(), any(), any());
    }

    @Test
    void shouldKeepACaseOpenWhenTheModelRefusesEvenIfARoutineRuleMatches() {
        assertStaysOpen(14L, false);
    }

    @Test
    void shouldKeepACaseOpenWhenTheModelGivesNoAnswer() {
        assertStaysOpen(15L, null);
    }

    @Test
    void shouldKeepACaseOpenWhenNoRoutineRuleMatches() {
        Grievance grievance = grievance(16L, false, false, "IT Support", "WiFi / Network");
        stubReview(16L, grievance);
        when(autoResolutionPolicyService.supportsRoutineAutoResolve(grievance)).thenReturn(false);

        finalizeDecision(16L, null, 0.95d, true, "Reconnect.", "Note", 0.95d);

        verify(grievanceService, never()).markResolvedByAi(any(), any(), any(), any(), any(), any());
    }

    private void assertStaysOpen(long id, Boolean modelAnswer) {
        Grievance grievance = grievance(id, false, false, "IT Support", "WiFi / Network");
        stubReview(id, grievance);
        lenient().when(autoResolutionPolicyService.supportsRoutineAutoResolve(grievance)).thenReturn(true);

        finalizeDecision(id, null, 0.95d, modelAnswer, "Reconnect.", "Note", 0.95d);

        verify(grievanceService, never()).markResolvedByAi(any(), any(), any(), any(), any(), any());
    }

    @Test
    void shouldSaveTheWholeClassification() {
        stubReview(17L, grievance(17L, false, false, "IT Support", "WiFi / Network"));

        finalizeDecision(17L, null, 0.90d, false, "Reconnect.", "Note", 0.70d);

        verify(grievanceService).applyAiDecisionMetadata(eq(17L), eq(Priority.LOW), eq(Sentiment.NEGATIVE),
                eq("Network issue"), anyDouble(), eq("deepseek-chat"), eq("DEEPSEEK_AGENTIC_V1"), any());
    }

    @Test
    void shouldUseMediumForAPriorityItDoesNotKnow() {
        stubReview(18L, grievance(18L, false, false, "IT Support", "WiFi / Network"));

        writer.write(context(18L, Status.IN_PROGRESS, null),
                new Classification("URGENT", "Network issue", 0.9d),
                new Resolution(false, "Reconnect.", "Note", 0.9d));

        verify(grievanceService).applyAiDecisionMetadata(eq(18L), eq(Priority.MEDIUM), any(), any(), any(), any(), any(), any());
    }

    @Test
    void shouldNotOverwriteAStaffDecisionMadeWhileTheModelWasThinking() {
        Grievance grievance = grievance(19L, false, false, "IT Support", "WiFi / Network");
        grievance.setStatus(Status.REJECTED);
        stubReview(19L, grievance);
        lenient().when(autoResolutionPolicyService.supportsRoutineAutoResolve(grievance)).thenReturn(true);

        finalizeDecision(19L, null, 0.95d, true, "Reconnect.", "Note", 0.95d);

        verify(grievanceService).applyAiDecisionMetadata(eq(19L), any(), any(), any(), any(), any(), any(), any());
        verify(grievanceService, never()).markResolvedByAi(any(), any(), any(), any(), any(), any());
        verify(grievanceService, never()).updateAiRecommendation(any(), any(), any(), any(), any(), any(), any());
        verify(grievanceService, never()).addSystemComment(any(), any(), any());
        assertThat(grievance.getStatus()).isEqualTo(Status.REJECTED);
        assertThat(grievance.getAiResolutionText()).isEqualTo("Reconnect.");
        assertThat(grievance.getAiResolutionComment()).isEqualTo("Note");
    }

    @Test
    void shouldNeverAutoResolveARejectedCase() {
        Grievance grievance = grievance(20L, false, false, "IT Support", "WiFi / Network");
        grievance.setStatus(Status.REJECTED);
        stubReview(20L, grievance);
        lenient().when(autoResolutionPolicyService.supportsRoutineAutoResolve(grievance)).thenReturn(true);

        writer.write(context(20L, Status.REJECTED, null),
                new Classification("LOW", "Network issue", 0.95d),
                new Resolution(true, "Reconnect.", "Note", 0.95d));

        verify(grievanceService, never()).markResolvedByAi(any(), any(), any(), any(), any(), any());
    }

    private void finalizeDecision(long id, String sentimentModel, Double classificationConfidence, Boolean autoResolve,
                                  String resolutionText, String internalComment, Double resolutionConfidence) {
        writer.write(context(id, Status.IN_PROGRESS, sentimentModel),
                new Classification("LOW", "Network issue", classificationConfidence),
                new Resolution(autoResolve, resolutionText, internalComment, resolutionConfidence));
    }

    private TriageContext context(long id, Status statusAtStart, String sentimentModel) {
        return new TriageContext(id, statusAtStart, "Network issue", "Campus WiFi disconnects during class.",
                "IT Support", "WiFi / Network", false, false, Sentiment.NEGATIVE, sentimentModel, "", "");
    }

    private void stubReview(long id, Grievance grievance) {
        when(grievanceRepository.findByIdForUpdate(id)).thenReturn(Optional.of(grievance));
    }

    private Grievance grievance(long id, boolean sensitive, boolean hideIdentity, String categoryName, String subcategoryName) {
        Category category = new Category();
        category.setName(categoryName);
        category.setSensitive(sensitive);
        category.setHideIdentity(hideIdentity);

        Subcategory subcategory = new Subcategory();
        subcategory.setName(subcategoryName);
        subcategory.setCategory(category);

        Grievance grievance = new Grievance();
        grievance.setId(id);
        grievance.setTitle("Network issue");
        grievance.setDescription("Campus WiFi disconnects during class.");
        grievance.setCategory(category);
        grievance.setSubcategory(subcategory);
        grievance.setStatus(Status.IN_PROGRESS);
        return grievance;
    }
}
