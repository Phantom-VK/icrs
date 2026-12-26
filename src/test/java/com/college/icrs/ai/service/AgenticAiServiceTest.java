package com.college.icrs.ai.service;

import com.college.icrs.ai.triage.GrievanceTriageService;
import com.college.icrs.config.IcrsProperties;
import com.college.icrs.model.Grievance;
import com.college.icrs.model.Status;
import com.college.icrs.repository.GrievanceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.data.domain.PageRequest;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class AgenticAiServiceTest {

    @Mock
    private GrievanceTriageService triageService;

    @Mock
    private GrievanceRepository repository;

    private final ArrayDeque<Runnable> queue = new ArrayDeque<>();
    private IcrsProperties icrsProperties;
    private AgenticAiService agenticAiService;

    @BeforeEach
    void setUp() {
        icrsProperties = new IcrsProperties();
        agenticAiService = new AgenticAiService(icrsProperties, triageService, repository, queue::add);
    }

    @Test
    void shouldSkipWorkflowWhenAiIsDisabled() {
        icrsProperties.getAi().setEnabled(false);

        agenticAiService.processNewGrievance(42L);

        verifyNoInteractions(triageService);
    }

    @Test
    void shouldProcessWorkflowWhenAiIsEnabled() {
        icrsProperties.getAi().setEnabled(true);

        agenticAiService.processNewGrievance(42L);

        verify(triageService).triage(42L);
    }

    @Test
    void shouldSwallowWorkflowExceptions() {
        icrsProperties.getAi().setEnabled(true);
        doThrow(new IllegalStateException("workflow failed"))
                .when(triageService).triage(42L);

        assertThatNoException().isThrownBy(() -> agenticAiService.processNewGrievance(42L));
    }

    @Test
    void recoversMissingWorkWithoutDuplicatingWorkAlreadyQueued() {
        icrsProperties.getAi().setEnabled(true);
        pendingAfter(0L, List.of(42L, 43L));
        agenticAiService.processNewGrievanceAsync(42L);

        agenticAiService.recoverUnprocessedGrievances();

        assertThat(queue).hasSize(2);
        queue.forEach(Runnable::run);
        verify(triageService, times(1)).triage(42L);
        verify(triageService, times(1)).triage(43L);
    }

    @Test
    void retriesTheRejectedCaseWithoutRestartingTheScan() {
        icrsProperties.getAi().setEnabled(true);
        AgenticAiService limited = new AgenticAiService(icrsProperties, triageService, repository, task -> {
            if (!queue.isEmpty()) {
                throw new TaskRejectedException("Queue full");
            }
            queue.add(task);
        });
        pendingAfter(0L, List.of(42L, 43L));
        pendingAfter(42L, List.of(43L));

        limited.recoverUnprocessedGrievances();
        queue.remove().run();
        limited.recoverUnprocessedGrievances();
        queue.remove().run();

        verify(triageService, times(1)).triage(42L);
        verify(triageService, times(1)).triage(43L);
    }

    @Test
    void leavesTheBacklogAloneWhenAiIsDisabled() {
        icrsProperties.getAi().setEnabled(false);

        agenticAiService.recoverUnprocessedGrievances();

        verifyNoInteractions(repository, triageService);
    }

    @Test
    void givesUpOnACaseWhoseResultNeverSaves() {
        icrsProperties.getAi().setEnabled(true);
        pendingAfter(0L, List.of(42L));
        doThrow(new IllegalStateException("save failed")).when(triageService).triage(42L);

        for (int scan = 0; scan < 10; scan++) {
            agenticAiService.recoverUnprocessedGrievances();
            while (!queue.isEmpty()) {
                queue.remove().run();
            }
        }

        verify(triageService, times(3)).triage(42L);
    }

    @Test
    void doesNotCountAFullQueueAsAnAttempt() {
        icrsProperties.getAi().setEnabled(true);
        AtomicInteger refusals = new AtomicInteger(5);
        AgenticAiService busy = new AgenticAiService(icrsProperties, triageService, repository, task -> {
            if (refusals.getAndDecrement() > 0) {
                throw new TaskRejectedException("Queue full");
            }
            task.run();
        });
        pendingAfter(0L, List.of(42L));

        for (int scan = 0; scan < 6; scan++) {
            busy.recoverUnprocessedGrievances();
        }

        verify(triageService, times(1)).triage(42L);
    }

    @Test
    void onlyRecoversRecentCases() {
        icrsProperties.getAi().setEnabled(true);
        icrsProperties.getAi().setRecoveryMaxAge(Duration.ofHours(6));

        agenticAiService.recoverUnprocessedGrievances();

        ArgumentCaptor<LocalDateTime> createdAfter = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(repository).findUnprocessedIds(eq(0L), createdAfter.capture(), any(), any(), any());
        LocalDateTime sixHoursAgo = LocalDateTime.now().minusHours(6);
        assertThat(createdAfter.getValue()).isBetween(sixHoursAgo.minusMinutes(1), sixHoursAgo.plusMinutes(1));
    }

    @Test
    void doesNotScanWhenRecoveryIsOff() {
        icrsProperties.getAi().setEnabled(true);
        icrsProperties.getAi().setRecoveryEnabled(false);

        agenticAiService.recoverUnprocessedGrievances();

        verifyNoInteractions(repository, triageService);
    }

    private void pendingAfter(long cursor, List<Long> ids) {
        when(repository.findUnprocessedIds(eq(cursor), any(), eq(List.of(Status.SUBMITTED, Status.IN_PROGRESS)),
                eq(Grievance.CONFIDENTIAL_STAFF_ROUTING), eq(PageRequest.of(0, 50)))).thenReturn(ids);
    }
}
