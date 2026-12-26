package com.college.icrs.ai.triage;

import com.college.icrs.ai.policy.AutoResolutionPolicyService;
import com.college.icrs.config.IcrsProperties;
import com.college.icrs.model.Grievance;
import com.college.icrs.model.Status;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** The only place that decides whether the AI may close a case. */
@Component
@RequiredArgsConstructor
public class AutoResolutionGate {

    private final IcrsProperties icrsProperties;
    private final AutoResolutionPolicyService autoResolutionPolicyService;

    boolean allows(Grievance grievance, Resolution resolution, Double confidence) {
        if (grievance.getStatus() == Status.RESOLVED || grievance.getStatus() == Status.REJECTED) return false;
        if (grievance.confidential()) return false;
        if (!StringUtils.hasText(resolution.resolutionText())) return false;
        if (confidence == null) return false;
        if (confidence < icrsProperties.getAi().getAutoResolveConfidenceThreshold()) return false;
        // Both must agree: the rules can only narrow what the model proposes, never overrule its refusal.
        return Boolean.TRUE.equals(resolution.autoResolve())
                && autoResolutionPolicyService.supportsRoutineAutoResolve(grievance);
    }
}
