package com.college.icrs.config;

import com.college.icrs.model.Role;
import com.college.icrs.model.User;
import com.college.icrs.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CollegeSeedDataInitializerTest {

    private static final String LEGACY = "faculty123";

    private final Map<String, User> accounts = new LinkedHashMap<>();
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final UserRepository users = mock(UserRepository.class);
    private final IcrsProperties properties = new IcrsProperties();

    @BeforeEach
    void setUp() {
        when(users.findByEmail(anyString()))
                .thenAnswer(call -> Optional.ofNullable(accounts.get(call.<String>getArgument(0))));
        when(users.save(any(User.class))).thenAnswer(call -> {
            User user = call.getArgument(0);
            accounts.put(user.getEmail(), user);
            return user;
        });
    }

    @Test
    void newOfficeAccountsNeverGetTheOldSharedPassword() {
        seed();

        assertThat(accounts).hasSize(8).containsKey("icc@college.edu");
        assertThat(accounts.values()).allSatisfy(user -> {
            assertThat(user.getRole()).isEqualTo(Role.FACULTY);
            assertThat(encoder.matches(LEGACY, user.getPassword())).isFalse();
        });
    }

    @Test
    void appliesTheConfiguredPasswordToNewAndExistingOfficeAccounts() {
        existing("icc@college.edu", LEGACY, Role.FACULTY);
        properties.getSeed().setStaffPassword("a-much-better-password");

        seed();

        assertThat(accounts.values()).allSatisfy(user ->
                assertThat(encoder.matches("a-much-better-password", user.getPassword())).isTrue());
    }

    @Test
    void keepsExistingPasswordsWhenNothingIsConfigured() {
        User icc = existing("icc@college.edu", LEGACY, Role.FACULTY);

        seed();

        assertThat(encoder.matches(LEGACY, icc.getPassword())).isTrue();
    }

    @Test
    void neverAcceptsTheOldSharedPasswordFromConfiguration() {
        properties.getSeed().setStaffPassword(LEGACY);

        seed();

        assertThat(accounts.values())
                .allSatisfy(user -> assertThat(encoder.matches(LEGACY, user.getPassword())).isFalse());
    }

    @Test
    void doesNotChangeANonStaffAccountUsingAnOfficeEmail() {
        User student = existing("icc@college.edu", "their-own-password", Role.STUDENT);
        properties.getSeed().setStaffPassword("a-much-better-password");

        seed();

        assertThat(encoder.matches("their-own-password", student.getPassword())).isTrue();
    }

    private void seed() {
        new CollegeSeedDataInitializer(users, encoder, properties).run();
    }

    private User existing(String email, String password, Role role) {
        User user = User.builder().email(email).username("Desk").role(role).enabled(true)
                .password(encoder.encode(password)).build();
        accounts.put(email, user);
        return user;
    }
}
