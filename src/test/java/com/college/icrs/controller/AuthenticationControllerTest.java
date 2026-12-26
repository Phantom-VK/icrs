package com.college.icrs.controller;

import com.college.icrs.dto.RegisterUserDto;
import com.college.icrs.model.User;
import com.college.icrs.service.AuthenticationService;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AuthenticationControllerTest {

    @Test
    void signupNeverReturnsTheVerificationCode() {
        AuthenticationService service = mock(AuthenticationService.class);
        when(service.signup(any())).thenReturn(User.builder()
                .id(1L)
                .email("new@college.edu")
                .username("New Student")
                .verificationCode("123456")
                .verificationCodeExpiresAt(LocalDateTime.now())
                .build());

        var body = new AuthenticationController(service).signup(new RegisterUserDto()).getBody();

        assertThat(body).containsEntry("email", "new@college.edu")
                .doesNotContainKeys("verificationCode", "verificationCodeExpiresAt")
                .doesNotContainValue("123456");
    }
}
