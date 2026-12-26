package com.college.icrs.service;

import com.college.icrs.dto.LoginUserDto;
import com.college.icrs.dto.RegisterUserDto;
import com.college.icrs.dto.VerifyUserDto;
import com.college.icrs.exception.ConflictException;
import com.college.icrs.exception.ExternalServiceException;
import com.college.icrs.exception.InvalidRequestException;
import com.college.icrs.exception.ResourceNotFoundException;
import com.college.icrs.exception.UnauthorizedException;
import com.college.icrs.logging.IcrsLog;
import com.college.icrs.model.Role;
import com.college.icrs.model.User;
import com.college.icrs.repository.UserRepository;
import com.college.icrs.responses.LoginResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthenticationService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Duration VERIFICATION_CODE_LIFETIME = Duration.ofMinutes(15);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final EmailService emailService;
    private final JwtService jwtService;

    public User signup(RegisterUserDto input) {
        log.info(IcrsLog.event("auth.signup.start", "email", input.getEmail(), "studentId", input.getStudentId()));
        if (userRepository.findByEmail(input.getEmail()).isPresent()) {
            log.warn(IcrsLog.event("auth.signup.conflict", "email", input.getEmail()));
            throw new ConflictException("User with email " + input.getEmail() + " already exists.");
        }

        User user = new User();

        user.setUsername(input.getUsername());
        user.setEmail(input.getEmail());
        user.setPassword(passwordEncoder.encode(input.getPassword()));
        user.setDepartment(input.getDepartment());
        user.setStudentId(input.getStudentId());
        user.setRole(Role.STUDENT);
        user.setEnabled(false);
        user.setVerificationCode(generateVerificationCode());
        user.setVerificationCodeExpiresAt(LocalDateTime.now().plus(VERIFICATION_CODE_LIFETIME));

        userRepository.save(user);
        sendVerificationEmail(user);
        log.info(IcrsLog.event("auth.signup.completed", "email", user.getEmail(), "enabled", user.isEnabled()));

        return user;
    }

    public LoginResponse login(LoginUserDto input) {
        log.info(IcrsLog.event("auth.login.start", "email", input.getEmail()));
        User user = userRepository.findByEmail(input.getEmail())
                .orElseThrow(() -> new UnauthorizedException("Invalid email or password."));

        if (!user.isEnabled()) {
            throw new UnauthorizedException("Account not verified. Please verify your email.");
        }

        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(input.getEmail(), input.getPassword()));

        String jwtToken = jwtService.generateToken(user);
        log.info(IcrsLog.event("auth.login.token-issued", "email", user.getEmail(), "role", user.getRole()));

        return new LoginResponse(
                jwtToken,
                jwtService.getExpirationTime(),
                user.getRole().name(),
                user.getDisplayName(),
                user.getEmail());

    }

    public void verifyUser(VerifyUserDto input) {
        log.info(IcrsLog.event("auth.verify.start", "email", input.getEmail()));
        User user = userRepository.findByEmail(input.getEmail())
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        if (user.getVerificationCodeExpiresAt() == null ||
                user.getVerificationCodeExpiresAt().isBefore(LocalDateTime.now())) {
            throw new InvalidRequestException("Verification code expired. Please request a new one.");
        }

        if (!user.getVerificationCode().equals(input.getVerificationCode())) {
            throw new InvalidRequestException("Invalid verification code.");
        }

        user.setEnabled(true);
        user.setVerificationCode(null);
        user.setVerificationCodeExpiresAt(null);
        userRepository.save(user);
        log.info(IcrsLog.event("auth.verify.completed", "email", user.getEmail()));
    }

    public void resendVerificationCode(String email) {
        log.info(IcrsLog.event("auth.resend.start", "email", email));
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        if (user.isEnabled()) {
            throw new InvalidRequestException("Account already verified.");
        }

        user.setVerificationCode(generateVerificationCode());
        user.setVerificationCodeExpiresAt(LocalDateTime.now().plus(VERIFICATION_CODE_LIFETIME));
        userRepository.save(user);

        sendVerificationEmail(user);
        log.info(IcrsLog.event("auth.resend.completed", "email", email));
    }

    private void sendVerificationEmail(User user) {
        String subject = "ICRS Account Verification Code";
        String html = "<h2>Welcome to ICRS</h2>"
                + "<p>Your verification code is: <b>" + user.getVerificationCode() + "</b></p>"
                + "<p>This code will expire in " + VERIFICATION_CODE_LIFETIME.toMinutes() + " minutes.</p>";

        try {
            emailService.sendVerificationEmail(user.getEmail(), subject, html);
            log.info(IcrsLog.event("auth.verification-email.sent", "email", user.getEmail()));
        } catch (Exception e) {
            log.warn(IcrsLog.event("auth.verification-email.failed", "email", user.getEmail(), "reason", e.getClass().getSimpleName()));
            throw new ExternalServiceException("Failed to send verification email.");
        }
    }

    private String generateVerificationCode() {
        int code = SECURE_RANDOM.nextInt(100000, 1_000_000);
        return String.valueOf(code);
    }
}
