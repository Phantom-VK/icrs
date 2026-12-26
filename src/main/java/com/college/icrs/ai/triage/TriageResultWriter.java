package com.college.icrs.ai.triage;

import com.college.icrs.config.IcrsProperties;
import com.college.icrs.logging.IcrsLog;
import com.college.icrs.model.Grievance;
import com.college.icrs.model.Priority;
import com.college.icrs.repository.GrievanceRepository;
import com.college.icrs.service.GrievanceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Locale;

/** The only AI class that writes to the database: every AI field is saved in one transaction. */
@Service
@RequiredArgsConstructor
@Slf4j
public class TriageResultWriter {

    private final GrievanceRepository grievanceRepository;
    private final GrievanceService grievanceService;
    private final AutoResolutionGate autoResolutionGate;
    private final IcrsProperties icrsProperties;

    @Value("${ai.modelname:deepseek-chat}")
    private String modelName;

    @Transactional
    public void write(TriageContext context, Classification classification, Resolution resolution) {
        long id = context.grievanceId();
        // Locked and read first, so a staff change made during the model calls is seen and cannot be overwritten.
        Grievance grievance = grievanceRepository.findByIdForUpdate(id).orElse(null);
        if (grievance == null) {
            log.info(IcrsLog.event("ai.workflow.skipped", "grievanceId", id, "reason", "deleted"));
            return;
        }
        if (grievance.getAiDecisionAt() != null || grievance.confidential()) {
            return;
        }
        boolean staffChangedStatus = grievance.getStatus() != context.statusAtStart();

        Double confidence = average(clamp(classification.confidence()), clamp(resolution.confidence()));
        String models = StringUtils.hasText(context.sentimentModelName())
                ? modelName + " + sentiment:" + context.sentimentModelName()
                : modelName;
        String source = decisionSource();
        String resolutionText = trimToNull(resolution.resolutionText());

        grievanceService.applyAiDecisionMetadata(id, priority(classification.priority()), context.sentiment(),
                classification.aiTitle(), confidence, models, source, LocalDateTime.now());

        if (staffChangedStatus) {
            grievance.setAiResolutionText(resolutionText);
            grievance.setAiResolutionComment(manualReviewComment(resolution));
            log.info(IcrsLog.event("ai.workflow.completed", "grievanceId", id, "outcome", "staff-already-acted"));
            return;
        }

        boolean autoResolve = autoResolutionGate.allows(grievance, resolution, confidence);
        log.info(IcrsLog.event("ai.workflow.decision.completed",
                "grievanceId", id,
                "priority", classification.priority(),
                "autoResolve", autoResolve,
                "confidence", confidence));

        if (autoResolve) {
            String comment = trimToNull(resolution.internalComment());
            grievanceService.markResolvedByAi(id, resolutionText,
                    comment != null ? comment : "Auto-resolved after AI confidence and policy checks.",
                    confidence, models, source);
            grievanceService.addSystemComment(id, systemUserEmail(), "[AI Auto-Resolution]\n" + resolutionText);
        } else {
            grievanceService.updateAiRecommendation(id, resolutionText, manualReviewComment(resolution),
                    confidence, models, source, LocalDateTime.now());
        }
        log.info(IcrsLog.event("ai.workflow.completed",
                "grievanceId", id, "outcome", autoResolve ? "auto-resolved" : "manual-review"));
    }

    private String manualReviewComment(Resolution resolution) {
        String comment = trimToNull(resolution.internalComment());
        return comment != null ? comment : "Routed for human review due to policy or confidence.";
    }

    private Priority priority(String value) {
        if (StringUtils.hasText(value)) {
            String name = value.trim().toUpperCase(Locale.ROOT);
            for (Priority priority : Priority.values()) {
                if (priority.name().equals(name)) {
                    return priority;
                }
            }
        }
        return Priority.MEDIUM;
    }

    private String decisionSource() {
        String source = icrsProperties.getAi().getDecisionSource();
        return StringUtils.hasText(source) ? source : "DEEPSEEK_AGENTIC_V1";
    }

    private String systemUserEmail() {
        String email = icrsProperties.getAi().getSystemUserEmail();
        return StringUtils.hasText(email) ? email : "ai.system@icrs.local";
    }

    private Double average(Double a, Double b) {
        if (a == null) return b;
        if (b == null) return a;
        return (a + b) / 2.0d;
    }

    private Double clamp(Double confidence) {
        if (confidence == null) return null;
        return Math.clamp(confidence, 0d, 1d);
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
