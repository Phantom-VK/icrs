package com.college.icrs.ai.service;

import com.college.icrs.ai.triage.GrievanceTriageService;
import com.college.icrs.config.IcrsProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class AgenticAiServiceTest {

    @Mock
    private GrievanceTriageService triageService;

    private IcrsProperties icrsProperties;
    private AgenticAiService agenticAiService;

    @BeforeEach
    void setUp() {
        icrsProperties = new IcrsProperties();
        agenticAiService = new AgenticAiService(icrsProperties, triageService);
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
}
