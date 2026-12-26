package com.college.icrs.controller;

import com.college.icrs.ai.service.AgenticAiService;
import com.college.icrs.dto.GrievanceRequestDTO;
import com.college.icrs.dto.GrievanceResponseDTO;
import com.college.icrs.model.Category;
import com.college.icrs.model.Grievance;
import com.college.icrs.model.Status;
import com.college.icrs.model.User;
import com.college.icrs.service.GrievanceService;
import com.college.icrs.utils.GrievanceMapper;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.HttpStatus;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GrievanceControllerTest {

    private final GrievanceService grievanceService = mock(GrievanceService.class);
    private final CurrentUserResolver currentUserResolver = mock(CurrentUserResolver.class);
    private final GrievanceRequestAssembler assembler = mock(GrievanceRequestAssembler.class);
    private final AgenticAiService agenticAiService = mock(AgenticAiService.class);
    private final GrievanceController controller = new GrievanceController(
            grievanceService, new GrievanceMapper(), currentUserResolver, assembler, agenticAiService);

    @Test
    void statusUpdateResponseHidesTheStudent() {
        when(grievanceService.updateGrievanceStatus(1L, Status.RESOLVED)).thenReturn(grievance(1L, true));

        assertHidden(controller.updateStatus(1L, Status.RESOLVED).getBody());
    }

    @Test
    void assignmentResponseHidesTheStudent() {
        when(grievanceService.assignGrievanceToFaculty(1L, 9L)).thenReturn(grievance(1L, true));

        assertHidden(controller.assignGrievance(1L, 9L).getBody());
    }

    @Test
    void updateResponseHidesTheStudent() {
        when(grievanceService.updateGrievance(eq(1L), any())).thenReturn(grievance(1L, true));

        assertHidden(controller.updateGrievance(1L, null).getBody());
    }

    @Test
    void lookupByStudentLeavesOutHiddenIdentityCases() {
        when(grievanceService.getGrievancesByStudent(7L))
                .thenReturn(List.of(grievance(1L, true), grievance(2L, false)));

        assertThat(controller.getGrievancesByStudent(7L).getBody())
                .extracting(GrievanceResponseDTO::getId)
                .containsExactly(2L);
    }

    @Test
    void studentsDoNotSeeTheInternalAiNote() {
        User student = User.builder().id(7L).email("student@college.edu").username("Asha").build();
        when(currentUserResolver.requireAuthenticatedUser(any())).thenReturn(student);
        when(grievanceService.getGrievancesByStudent(7L)).thenReturn(List.of(grievance(2L, false)));

        GrievanceResponseDTO dto = controller.getMyGrievances(null).getBody().getFirst();

        assertThat(dto.getAiResolutionComment()).isNull();
        assertThat(dto.getAiResolutionText()).isEqualTo("Student-facing text");
    }

    @Test
    void submissionSucceedsWhenTheAiQueueIsFull() {
        User student = User.builder().id(7L).email("student@college.edu").username("Asha").build();
        when(currentUserResolver.requireAuthenticatedUser(any())).thenReturn(student);
        when(grievanceService.createGrievance(any(), eq(7L))).thenReturn(grievance(3L, false));
        doThrow(new TaskRejectedException("queue full")).when(agenticAiService).processNewGrievanceAsync(3L);

        var response = controller.createGrievance(new GrievanceRequestDTO(), null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody().getId()).isEqualTo(3L);
    }

    @Test
    void aConfidentialSubmissionIsNeverQueuedForTheModel() {
        User student = User.builder().id(7L).email("student@college.edu").username("Asha").build();
        when(currentUserResolver.requireAuthenticatedUser(any())).thenReturn(student);
        when(grievanceService.createGrievance(any(), eq(7L))).thenReturn(grievance(4L, true));

        controller.createGrievance(new GrievanceRequestDTO(), null);

        verifyNoInteractions(agenticAiService);
    }

    private void assertHidden(GrievanceResponseDTO dto) {
        assertThat(dto.isIdentityHidden()).isTrue();
        assertThat(dto.getStudentName()).isNull();
        assertThat(dto.getRegistrationNumber()).isNull();
    }

    private Grievance grievance(long id, boolean hideIdentity) {
        Category category = new Category();
        category.setName(hideIdentity ? "Harassment / PoSH" : "IT Support");
        category.setHideIdentity(hideIdentity);

        Grievance grievance = new Grievance();
        grievance.setId(id);
        grievance.setTitle("Title");
        grievance.setDescription("Description");
        grievance.setCategory(category);
        grievance.setRegistrationNumber("REG-1");
        grievance.setStudent(User.builder().id(7L).email("student@college.edu").username("Asha").build());
        grievance.setAiResolutionText("Student-facing text");
        grievance.setAiResolutionComment("Internal operator note");
        return grievance;
    }
}
