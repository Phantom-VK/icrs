package com.college.icrs.ai.service;

import com.college.icrs.ai.triage.GrievanceTriageService;
import com.college.icrs.config.IcrsProperties;
import com.college.icrs.logging.IcrsLog;
import com.college.icrs.model.Grievance;
import com.college.icrs.model.Status;
import com.college.icrs.repository.GrievanceRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

@Service
@Slf4j
public class AgenticAiService {

    private static final int RECOVERY_BATCH_SIZE = 50;
    private static final List<Status> OPEN_STATUSES = List.of(Status.SUBMITTED, Status.IN_PROGRESS);

    private final IcrsProperties icrsProperties;
    private final GrievanceTriageService triageService;
    private final GrievanceRepository grievanceRepository;
    private final Executor aiTaskExecutor;
    private final Set<Long> dispatchedIds = ConcurrentHashMap.newKeySet();
    private long recoveryCursor;

    public AgenticAiService(IcrsProperties icrsProperties, GrievanceTriageService triageService,
                            GrievanceRepository grievanceRepository, @Qualifier("aiTaskExecutor") Executor aiTaskExecutor) {
        this.icrsProperties = icrsProperties;
        this.triageService = triageService;
        this.grievanceRepository = grievanceRepository;
        this.aiTaskExecutor = aiTaskExecutor;
    }

    public void processNewGrievanceAsync(Long grievanceId) {
        if (!icrsProperties.getAi().isEnabled() || !dispatchedIds.add(grievanceId)) {
            return;
        }
        try {
            aiTaskExecutor.execute(() -> {
                try {
                    processNewGrievance(grievanceId);
                } finally {
                    dispatchedIds.remove(grievanceId);
                }
            });
        } catch (TaskRejectedException e) {
            dispatchedIds.remove(grievanceId);
            throw e;
        }
    }

    @Scheduled(initialDelayString = "${icrs.ai.recovery-interval-ms:30000}",
            fixedDelayString = "${icrs.ai.recovery-interval-ms:30000}")
    public void recoverUnprocessedGrievances() {
        if (!icrsProperties.getAi().isEnabled()) {
            return;
        }
        List<Long> ids = grievanceRepository.findUnprocessedIds(recoveryCursor, OPEN_STATUSES,
                Grievance.CONFIDENTIAL_STAFF_ROUTING, PageRequest.of(0, RECOVERY_BATCH_SIZE));
        for (long id : ids) {
            try {
                processNewGrievanceAsync(id);
                recoveryCursor = id;
            } catch (TaskRejectedException e) {
                // Resume from this case on the next scan, after the executor has had time to drain.
                return;
            }
        }
        if (ids.size() < RECOVERY_BATCH_SIZE) {
            recoveryCursor = 0;
        }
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
