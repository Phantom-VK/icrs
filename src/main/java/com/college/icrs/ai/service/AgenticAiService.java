package com.college.icrs.ai.service;

import com.college.icrs.ai.triage.GrievanceTriageService;
import com.college.icrs.config.IcrsProperties;
import com.college.icrs.logging.IcrsLog;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
@Slf4j
@lombok.RequiredArgsConstructor
public class AgenticAiService {

    private final IcrsProperties icrsProperties;
    private final GrievanceTriageService triageService;

    @Async("aiTaskExecutor")
    public void processNewGrievanceAsync(Long grievanceId) {
        log.info(IcrsLog.event("ai.workflow.async-dispatched", "grievanceId", grievanceId));
        processNewGrievance(grievanceId);
    }

    public void processNewGrievance(Long grievanceId) {
        log.info(IcrsLog.event("ai.workflow.start", "grievanceId", grievanceId));
        if (!icrsProperties.getAi().isEnabled()) {
            log.info(IcrsLog.event("ai.workflow.skipped", "grievanceId", grievanceId, "reason", "ai-disabled"));
            return;
        }

        try {
            triageService.triage(grievanceId);
        } catch (Exception e) {
            log.error(IcrsLog.event("ai.workflow.failed", "grievanceId", grievanceId, "reason", e.getClass().getSimpleName()), e);
        }
    }
}
