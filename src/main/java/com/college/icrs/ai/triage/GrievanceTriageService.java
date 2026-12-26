package com.college.icrs.ai.triage;

import com.college.icrs.ai.knowledge.ResolutionGuidanceService;
import com.college.icrs.ai.service.SentimentAnalysisService;
import com.college.icrs.config.IcrsProperties;
import com.college.icrs.logging.IcrsLog;
import com.college.icrs.model.Category;
import com.college.icrs.model.Grievance;
import com.college.icrs.model.Status;
import com.college.icrs.rag.RagService;
import com.college.icrs.service.GrievanceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * Triages a new grievance: sentiment, similar cases, classify, resolve, then one write.
 * Deliberately not transactional, so no database connection is held while a model is thinking.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class GrievanceTriageService {

    private static final int MAX_TITLE_CHARS = 120;
    private static final double FALLBACK_CONFIDENCE = 0.35d;

    private final GrievanceService grievanceService;
    private final SentimentAnalysisService sentimentAnalysisService;
    private final RagService ragService;
    private final ResolutionGuidanceService resolutionGuidanceService;
    private final GrievanceClassifier classifier;
    private final GrievanceResolver resolver;
    private final TriageResultWriter writer;
    private final IcrsProperties icrsProperties;

    public void triage(long grievanceId) {
        Grievance grievance = grievanceService.getGrievanceById(grievanceId);
        if (grievance.getAiDecisionAt() != null
                || Grievance.CONFIDENTIAL_STAFF_ROUTING.equals(grievance.getAiDecisionSource())) {
            return;
        }
        if (grievance.getStatus() == Status.RESOLVED || grievance.getStatus() == Status.REJECTED) {
            log.info(IcrsLog.event("ai.workflow.skipped", "grievanceId", grievanceId, "reason", "already-closed"));
            return;
        }
        if (grievance.confidential()) {
            grievanceService.routeConfidentialGrievanceToStaff(grievanceId);
            return;
        }

        TriageContext context = read(grievance);
        Classification classification = classify(context);
        Resolution resolution = resolve(context, classification.aiTitle());
        writer.write(context, classification, resolution);
    }

    private TriageContext read(Grievance grievance) {
        SentimentAnalysisService.SentimentDecision sentiment = sentimentAnalysisService.analyze(grievance.getDescription());
        Category category = grievance.getCategory();
        return new TriageContext(
                grievance.getId(),
                grievance.getStatus(),
                safe(grievance.getTitle()),
                truncate(grievance.getDescription(), icrsProperties.getAi().getMaxDescriptionChars()),
                category != null ? safe(category.getName()) : "UNKNOWN",
                grievance.getSubcategory() != null ? safe(grievance.getSubcategory().getName()) : "UNKNOWN",
                category != null && Boolean.TRUE.equals(category.getSensitive()),
                category != null && Boolean.TRUE.equals(category.getHideIdentity()),
                sentiment.sentiment(),
                sentiment.modelName(),
                orNone(ragService.buildContextSection(ragService.retrieveSimilar(grievance))),
                orNone(resolutionGuidanceService.buildContext(grievance))
        );
    }

    private Classification classify(TriageContext context) {
        try {
            Classification answer = classifier.classify(context.title(), context.description(), context.category(),
                    context.subcategory(), sentimentName(context), context.policySignals(), context.similarCases());
            return new Classification(answer.priority(), title(answer.aiTitle(), context.title()), answer.confidence());
        } catch (RuntimeException e) {
            log.warn(IcrsLog.event("ai.classification.fallback", "grievanceId", context.grievanceId()), e);
            return new Classification("MEDIUM", title(null, context.title()), FALLBACK_CONFIDENCE);
        }
    }

    private Resolution resolve(TriageContext context, String classificationTitle) {
        try {
            Resolution answer = resolver.resolve(context.title(), context.description(), context.category(),
                    context.subcategory(), sentimentName(context), classificationTitle, context.policySignals(),
                    context.similarCases(), context.officeGuidance());
            if (answer != null) {
                return answer;
            }
            log.warn(IcrsLog.event("ai.resolution.fallback",
                    "grievanceId", context.grievanceId(), "reason", "empty-answer"));
        } catch (RuntimeException e) {
            log.warn(IcrsLog.event("ai.resolution.fallback", "grievanceId", context.grievanceId()), e);
        }
        return new Resolution(false,
                "Your grievance has been forwarded to the assigned college office for manual review and further action.",
                "Routed for human review because the AI decision was unavailable.",
                FALLBACK_CONFIDENCE);
    }

    private String sentimentName(TriageContext context) {
        return context.sentiment() != null ? context.sentiment().name() : "UNKNOWN";
    }

    private String title(String candidate, String fallback) {
        return truncate(StringUtils.hasText(candidate) ? candidate.trim() : fallback, MAX_TITLE_CHARS);
    }

    private String truncate(String value, int maxLength) {
        String text = safe(value);
        return text.length() <= maxLength ? text : text.substring(0, Math.max(maxLength, 0));
    }

    private String orNone(String section) {
        return StringUtils.hasText(section) ? section : "None.";
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }
}
