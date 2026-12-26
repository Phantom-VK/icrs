package com.college.icrs.service;

import com.college.icrs.logging.IcrsLog;
import com.college.icrs.model.Grievance;
import com.college.icrs.model.Status;
import com.college.icrs.model.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.util.HtmlUtils;

import java.nio.charset.StandardCharsets;

@Service
@RequiredArgsConstructor
@Slf4j
public class GrievanceNotificationService {

    private final EmailService emailService;

    public void sendSubmissionEmail(User student, Grievance grievance) {
        if (student == null) return;
        log.info(IcrsLog.event("email.submission.prepare", "grievanceId", grievance.getId(), "studentEmail", student.getEmail()));
        String subject = "Grievance submitted: " + grievance.getTitle();
        String body = """
                <p>Dear %s,</p>
                <p>Your grievance "<b>%s</b>" has been submitted with status <b>%s</b>.</p>
                <p>Registration number: %s</p>
                """.formatted(escape(student.getDisplayName()), escape(grievance.getTitle()), grievance.getStatus(),
                        escape(grievance.getRegistrationNumber()));
        sendEmailSafe(student.getEmail(), subject, body);
    }

    public void sendAssignmentEmail(User student, User faculty, Grievance grievance) {
        if (student == null) return;
        log.info(IcrsLog.event("email.assignment.prepare",
                "grievanceId", grievance.getId(),
                "studentEmail", student.getEmail(),
                "facultyEmail", faculty != null ? faculty.getEmail() : null));
        String subject = "Grievance assigned: " + grievance.getTitle();
        String body = """
                <p>Dear %s,</p>
                <p>Your grievance "<b>%s</b>" has been assigned to <b>%s</b> and is now <b>%s</b>.</p>
                """.formatted(escape(student.getDisplayName()), escape(grievance.getTitle()),
                        faculty != null ? escape(faculty.getDisplayName()) : "faculty", grievance.getStatus());
        sendEmailSafe(student.getEmail(), subject, body);
    }

    public void sendStatusChangeEmail(User student, Grievance grievance, Status from, Status to) {
        if (student == null) return;
        log.info(IcrsLog.event("email.status-change.prepare",
                "grievanceId", grievance.getId(),
                "studentEmail", student.getEmail(),
                "fromStatus", from,
                "toStatus", to));
        String subject = "Grievance status updated: " + grievance.getTitle();
        String body = """
                <p>Dear %s,</p>
                <p>The status of your grievance "<b>%s</b>" changed from <b>%s</b> to <b>%s</b>.</p>
                """.formatted(escape(student.getDisplayName()), escape(grievance.getTitle()), from, to);
        sendEmailSafe(student.getEmail(), subject, body);
    }

    public void sendCommentEmailToStudent(User student, Grievance grievance, User author, String commentBody) {
        log.info(IcrsLog.event("email.comment-to-student.prepare",
                "grievanceId", grievance.getId(),
                "studentEmail", student.getEmail(),
                "authorEmail", author.getEmail()));
        String subject = "New comment on your grievance: " + grievance.getTitle();
        String body = """
                <p>Dear %s,</p>
                <p>%s added a comment on your grievance "<b>%s</b>":</p>
                <blockquote>%s</blockquote>
                """.formatted(escape(student.getDisplayName()), escape(author.getDisplayName()),
                        escape(grievance.getTitle()), escape(commentBody));
        sendEmailSafe(student.getEmail(), subject, body);
    }

    public void sendCommentEmailToFaculty(User faculty, Grievance grievance, User author, String commentBody) {
        log.info(IcrsLog.event("email.comment-to-faculty.prepare",
                "grievanceId", grievance.getId(),
                "facultyEmail", faculty.getEmail()));
        String subject = "New student comment on grievance: " + grievance.getTitle();
        String body = """
                <p>Hello %s,</p>
                <p>%s commented on grievance "<b>%s</b>":</p>
                <blockquote>%s</blockquote>
                """.formatted(escape(faculty.getDisplayName()),
                        grievance.hidesStudentIdentity() ? "The student" : escape(author.getDisplayName()),
                        escape(grievance.getTitle()), escape(commentBody));
        sendEmailSafe(faculty.getEmail(), subject, body);
    }

    private static String escape(String value) {
        return value == null ? "" : HtmlUtils.htmlEscape(value, StandardCharsets.UTF_8.name());
    }

    /** Inside a transaction the email waits for the commit, so a rolled-back change is never announced. */
    private void sendEmailSafe(String to, String subject, String body) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            dispatch(to, subject, body);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                dispatch(to, subject, body);
            }
        });
    }

    private void dispatch(String to, String subject, String body) {
        try {
            emailService.sendAsync(to, subject, body);
        } catch (Exception e) {
            log.warn(IcrsLog.event("email.dispatch.failed", "recipient", to, "subject", subject, "reason", e.getClass().getSimpleName()), e);
        }
    }
}
