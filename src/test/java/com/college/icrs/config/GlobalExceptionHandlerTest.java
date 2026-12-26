package com.college.icrs.config;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.security.SignatureException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.stream.Stream;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    static Stream<JwtException> rejectedTokens() {
        return Stream.of(
                new ExpiredJwtException(null, null, "expired"),
                new SignatureException("bad signature"));
    }

    @ParameterizedTest
    @MethodSource("rejectedTokens")
    void rejectedTokensAreUnauthorizedNotServerErrors(JwtException failure) throws Exception {
        MockMvcBuilders.standaloneSetup(new FailingController(failure))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build()
                .perform(get("/probe"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Your session is no longer valid. Please sign in again."));
    }

    @RestController
    static class FailingController {

        private final RuntimeException failure;

        FailingController(RuntimeException failure) {
            this.failure = failure;
        }

        @GetMapping("/probe")
        String probe() {
            throw failure;
        }
    }
}
