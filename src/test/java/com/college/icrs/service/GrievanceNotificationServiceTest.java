package com.college.icrs.service;

import com.college.icrs.model.Category;
import com.college.icrs.model.Grievance;
import com.college.icrs.model.Role;
import com.college.icrs.model.Status;
import com.college.icrs.model.User;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class GrievanceNotificationServiceTest {

    private final EmailService emailService = mock(EmailService.class);
    private final GrievanceNotificationService service = new GrievanceNotificationService(emailService);

    private final User student = user("asha@college.edu", "Asha", Role.STUDENT);
    private final User faculty = user("icc@college.edu", "ICC Committee", Role.FACULTY);

    @Test
    void facultyCommentEmailDoesNotNameTheStudentOnHiddenIdentityCases() {
        service.sendCommentEmailToFaculty(faculty, grievance("Complaint", true), student, "Please help.");

        assertThat(sentBody(faculty.getEmail())).contains("The student").doesNotContain("asha", "Asha");
    }

    @Test
    void escapesUserTextInTheHtmlBodyButNotInTheSubject() {
        service.sendCommentEmailToStudent(student, grievance("Fees <b>", false), faculty, "<img src=x>");

        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendAsync(eq(student.getEmail()), subject.capture(), body.capture());
        assertThat(subject.getValue()).endsWith("Fees <b>");
        assertThat(body.getValue()).contains("&lt;img src=x&gt;", "Fees &lt;b&gt;").doesNotContain("<img");
    }

    @Test
    void addressesPeopleByNameNotEmailAddress() {
        service.sendAssignmentEmail(student, faculty, grievance("Fees", false));

        assertThat(sentBody(student.getEmail())).contains("Dear Asha", "ICC Committee").doesNotContain("@");
    }

    @Test
    void holdsAnEmailUntilTheSaveItReportsHasCommitted() {
        TransactionSynchronizationManager.initSynchronization();
        try {
            service.sendStatusChangeEmail(student, grievance("Fees", false), Status.IN_PROGRESS, Status.RESOLVED);
            verifyNoInteractions(emailService);

            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);

            assertThat(sentBody(student.getEmail())).contains("RESOLVED");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private String sentBody(String recipient) {
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendAsync(eq(recipient), anyString(), body.capture());
        return body.getValue();
    }

    private static User user(String email, String name, Role role) {
        return User.builder().email(email).username(name).role(role).build();
    }

    private Grievance grievance(String title, boolean hideIdentity) {
        Category category = new Category();
        category.setName(hideIdentity ? "Harassment / PoSH" : "Finance & Scholarships");
        category.setHideIdentity(hideIdentity);

        Grievance grievance = new Grievance();
        grievance.setId(3L);
        grievance.setTitle(title);
        grievance.setDescription("Description");
        grievance.setCategory(category);
        grievance.setStudent(student);
        return grievance;
    }
}
