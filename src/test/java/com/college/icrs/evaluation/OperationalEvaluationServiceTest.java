package com.college.icrs.evaluation;

import com.college.icrs.dto.GrievanceResponseDTO;
import com.college.icrs.model.Grievance;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class OperationalEvaluationServiceTest {

    @Test
    void stopsWaitingForACaseThatWentStraightToStaff() {
        GrievanceResponseDTO routed = new GrievanceResponseDTO();
        routed.setAiDecisionSource(Grievance.CONFIDENTIAL_STAFF_ROUTING);

        assertThat(OperationalEvaluationService.isDecided(routed)).isTrue();
    }

    @Test
    void keepsWaitingForACaseThatHasNoDecisionYet() {
        GrievanceResponseDTO pending = new GrievanceResponseDTO();

        assertThat(OperationalEvaluationService.isDecided(pending)).isFalse();

        pending.setAiDecisionAt(LocalDateTime.now());
        assertThat(OperationalEvaluationService.isDecided(pending)).isTrue();
    }
}
