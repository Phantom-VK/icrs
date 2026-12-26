package com.college.icrs.service;

import com.college.icrs.dto.LoginUserDto;
import com.college.icrs.model.Role;
import com.college.icrs.model.User;
import com.college.icrs.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthenticationServiceTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final EmailService emailService = mock(EmailService.class);
    private final AuthenticationService service = new AuthenticationService(
            userRepository,
            mock(PasswordEncoder.class),
            mock(AuthenticationManager.class),
            emailService,
            mock(JwtService.class));

    @Test
    void loginReturnsTheNameNotTheEmailAddress() {
        LoginUserDto input = new LoginUserDto();
        input.setEmail("asha@college.edu");
        input.setPassword("secret");
        when(userRepository.findByEmail("asha@college.edu")).thenReturn(Optional.of(user(true)));

        assertThat(service.login(input).getUsername()).isEqualTo("Asha");
    }

    @Test
    void resentCodesLastAsLongAsTheEmailSays() throws Exception {
        User user = user(false);
        when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        LocalDateTime before = LocalDateTime.now();

        service.resendVerificationCode(user.getEmail());

        assertThat(user.getVerificationCodeExpiresAt())
                .isBetween(before.plusMinutes(15), LocalDateTime.now().plusMinutes(15));
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendVerificationEmail(eq(user.getEmail()), anyString(), body.capture());
        assertThat(body.getValue()).contains("expire in 15 minutes");
    }

    private User user(boolean enabled) {
        return User.builder()
                .email("asha@college.edu")
                .username("Asha")
                .role(Role.STUDENT)
                .enabled(enabled)
                .build();
    }
}
