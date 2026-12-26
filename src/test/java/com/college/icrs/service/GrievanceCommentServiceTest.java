package com.college.icrs.service;

import com.college.icrs.dto.CommentResponseDTO;
import com.college.icrs.exception.ResourceNotFoundException;
import com.college.icrs.model.Category;
import com.college.icrs.model.Comment;
import com.college.icrs.model.Grievance;
import com.college.icrs.model.Role;
import com.college.icrs.model.Status;
import com.college.icrs.model.User;
import com.college.icrs.rag.EmbeddingService;
import com.college.icrs.repository.CommentRepository;
import com.college.icrs.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GrievanceCommentServiceTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final CommentRepository commentRepository = mock(CommentRepository.class);
    private final SystemAccountService systemAccountService = mock(SystemAccountService.class);
    private final GrievanceNotificationService grievanceNotificationService = mock(GrievanceNotificationService.class);
    private final EmbeddingService embeddingService = mock(EmbeddingService.class);

    private final GrievanceCommentService service = new GrievanceCommentService(
            userRepository,
            commentRepository,
            systemAccountService,
            grievanceNotificationService,
            embeddingService
    );

    @Test
    void reindexesResolvedGrievanceWhenCommentIsAdded() {
        User student = user(1L, "student@college.edu", "Student", Role.STUDENT);
        User faculty = user(2L, "faculty@college.edu", "Faculty", Role.FACULTY);
        Grievance grievance = grievance(student, faculty, Status.RESOLVED);

        when(userRepository.findByEmail(student.getEmail())).thenReturn(Optional.of(student));
        when(commentRepository.save(any(Comment.class))).thenAnswer(invocation -> {
            Comment saved = invocation.getArgument(0);
            saved.setId(77L);
            return saved;
        });

        service.addComment(grievance, student.getEmail(), "Issue is resolved now.");

        verify(embeddingService).indexGrievance(grievance);
    }

    @Test
    void doesNotReindexUnresolvedGrievanceWhenCommentIsAdded() {
        User student = user(1L, "student@college.edu", "Student", Role.STUDENT);
        User faculty = user(2L, "faculty@college.edu", "Faculty", Role.FACULTY);
        Grievance grievance = grievance(student, faculty, Status.IN_PROGRESS);

        when(userRepository.findByEmail(student.getEmail())).thenReturn(Optional.of(student));
        when(commentRepository.save(any(Comment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.addComment(grievance, student.getEmail(), "Please review the attached screenshot.");

        verify(embeddingService, never()).indexGrievance(any(Grievance.class));
    }

    @Test
    void rejectsUnknownCommentAuthor() {
        Grievance grievance = grievance(user(1L, "student@college.edu", "Student", Role.STUDENT), null, Status.RESOLVED);
        when(userRepository.findByEmail("missing@college.edu")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.addComment(grievance, "missing@college.edu", "Hello"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void hidesTheStudentFromStaffOnHiddenIdentityCases() {
        User student = user(1L, "student@college.edu", "Student", Role.STUDENT);
        User faculty = user(2L, "faculty@college.edu", "Faculty", Role.FACULTY);
        Grievance grievance = hiddenIdentity(grievance(student, faculty, Status.IN_PROGRESS));
        when(userRepository.findByEmail(faculty.getEmail())).thenReturn(Optional.of(faculty));
        when(commentRepository.findByGrievanceIdOrderByCreatedAtAsc(44L))
                .thenReturn(List.of(comment(student), comment(faculty)));

        List<CommentResponseDTO> comments = service.getComments(grievance, faculty.getEmail());

        assertThat(comments.get(0).getAuthorName()).isEqualTo("Student (identity hidden)");
        assertThat(comments.get(0).getAuthorEmail()).isNull();
        assertThat(comments.get(1).getAuthorEmail()).isEqualTo(faculty.getEmail());
    }

    @Test
    void showsStudentsTheirOwnCommentsOnHiddenIdentityCases() {
        User student = user(1L, "student@college.edu", "Student", Role.STUDENT);
        Grievance grievance = hiddenIdentity(grievance(student, null, Status.IN_PROGRESS));
        when(userRepository.findByEmail(student.getEmail())).thenReturn(Optional.of(student));
        when(commentRepository.findByGrievanceIdOrderByCreatedAtAsc(44L)).thenReturn(List.of(comment(student)));

        assertThat(service.getComments(grievance, student.getEmail()).getFirst().getAuthorEmail())
                .isEqualTo(student.getEmail());
    }

    @Test
    void namesCommentAuthorsRatherThanShowingTheirAddressTwice() {
        User faculty = user(2L, "faculty@college.edu", "Dr Rao", Role.FACULTY);
        Grievance grievance = grievance(user(1L, "student@college.edu", "Asha", Role.STUDENT), faculty, Status.IN_PROGRESS);
        when(userRepository.findByEmail(faculty.getEmail())).thenReturn(Optional.of(faculty));
        when(commentRepository.findByGrievanceIdOrderByCreatedAtAsc(44L)).thenReturn(List.of(comment(faculty)));

        assertThat(service.getComments(grievance, faculty.getEmail()).getFirst().getAuthorName()).isEqualTo("Dr Rao");
    }

    private Grievance hiddenIdentity(Grievance grievance) {
        Category category = new Category();
        category.setName("Harassment / PoSH");
        category.setHideIdentity(true);
        grievance.setCategory(category);
        return grievance;
    }

    private Comment comment(User author) {
        Comment comment = new Comment();
        comment.setAuthor(author);
        comment.setBody("Text");
        return comment;
    }

    private User user(Long id, String email, String username, Role role) {
        return User.builder()
                .id(id)
                .email(email)
                .username(username)
                .password("secret")
                .role(role)
                .enabled(true)
                .build();
    }

    private Grievance grievance(User student, User faculty, Status status) {
        Grievance grievance = new Grievance();
        grievance.setId(44L);
        grievance.setTitle("WiFi issue");
        grievance.setDescription("WiFi issue");
        grievance.setStudent(student);
        grievance.setAssignedTo(faculty);
        grievance.setStatus(status);
        return grievance;
    }
}
