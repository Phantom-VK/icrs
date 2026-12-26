package com.college.icrs.service;

import com.college.icrs.model.Role;
import com.college.icrs.model.User;
import com.college.icrs.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SystemAccountServiceTest {

    private static final String EMAIL = "ai.system@icrs.local";
    private static final String OLD_PASSWORD = "ai-system-disabled-login";

    private final UserRepository users = mock(UserRepository.class);
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final SystemAccountService service = new SystemAccountService(users, encoder);

    @Test
    void createsAnAccountNobodyCanLogInto() {
        when(users.findByEmail(EMAIL)).thenReturn(Optional.empty());
        when(users.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        User account = service.systemAccount(EMAIL);

        assertThat(account.isEnabled()).isFalse();
        assertThat(encoder.matches(OLD_PASSWORD, account.getPassword())).isFalse();
        assertThat(account.getRole()).isEqualTo(Role.ADMIN);
    }

    @Test
    void locksTheAccountCreatedByEarlierVersions() {
        User existing = account("AI_SYSTEM", Role.ADMIN);
        existing.setVerificationCode("123456");
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(existing));
        when(users.save(existing)).thenReturn(existing);

        service.systemAccount(EMAIL);

        assertThat(existing.isEnabled()).isFalse();
        assertThat(existing.getVerificationCode()).isNull();
        assertThat(encoder.matches(OLD_PASSWORD, existing.getPassword())).isFalse();
        verify(users).save(existing);
    }

    @Test
    void leavesAnUnrelatedAccountWithThatEmailAlone() {
        User student = account("2023BIT001", Role.STUDENT);
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(student));

        service.systemAccount(EMAIL);

        assertThat(student.isEnabled()).isTrue();
        verify(users, never()).save(any(User.class));
    }

    private User account(String studentId, Role role) {
        return User.builder()
                .email(EMAIL)
                .username("AI System")
                .password(encoder.encode(OLD_PASSWORD))
                .studentId(studentId)
                .role(role)
                .enabled(true)
                .build();
    }
}
