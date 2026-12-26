package com.college.icrs.service;

import com.college.icrs.model.User;
import io.jsonwebtoken.ExpiredJwtException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    @Test
    void issuesATokenThatIdentifiesOnlyItsOwner() {
        JwtService service = service(60_000L);
        User owner = user("owner@college.edu");

        String token = service.generateToken(owner);

        assertThat(service.extractUsername(token)).isEqualTo("owner@college.edu");
        assertThat(service.isTokenValid(token, owner)).isTrue();
        assertThat(service.isTokenValid(token, user("other@college.edu"))).isFalse();
    }

    @Test
    void rejectsAnExpiredToken() {
        JwtService service = service(-60_000L);
        String token = service.generateToken(user("owner@college.edu"));

        assertThatThrownBy(() -> service.extractUsername(token)).isInstanceOf(ExpiredJwtException.class);
    }

    private JwtService service(long expirationMillis) {
        JwtService service = new JwtService();
        String secret = Base64.getEncoder().encodeToString("test-only-secret-key-of-32-bytes!".getBytes());
        ReflectionTestUtils.setField(service, "secretKey", secret);
        ReflectionTestUtils.setField(service, "jwtExpiration", expirationMillis);
        return service;
    }

    private User user(String email) {
        return User.builder().email(email).username("Name").build();
    }
}
