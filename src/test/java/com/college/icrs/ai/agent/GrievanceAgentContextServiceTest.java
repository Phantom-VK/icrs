package com.college.icrs.ai.agent;

import com.college.icrs.model.Comment;
import com.college.icrs.model.Role;
import com.college.icrs.model.User;
import com.college.icrs.repository.CommentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GrievanceAgentContextServiceTest {

    @Mock
    private CommentRepository commentRepository;

    @InjectMocks
    private GrievanceAgentContextService service;

    @Test
    void sendsRolesToTheModelInsteadOfNamesOrAddresses() {
        User student = User.builder().email("asha@college.edu").username("Asha").role(Role.STUDENT).build();
        Comment comment = new Comment();
        comment.setAuthor(student);
        comment.setBody("Still broken.");
        when(commentRepository.findByGrievanceIdOrderByCreatedAtAsc(5L)).thenReturn(List.of(comment));

        assertThat(service.buildCommentContext(5L)).isEqualTo("- Student: Still broken.");
    }
}
