package com.college.icrs.config;

import com.college.icrs.logging.IcrsLog;
import com.college.icrs.model.Role;
import com.college.icrs.model.User;
import com.college.icrs.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.UUID;

/**
 * Creates the office accounts that grievances are assigned to. When
 * {@code icrs.seed.staff-password} is set it is applied to them at every start;
 * otherwise new accounts get a random password.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class CollegeSeedDataInitializer implements CommandLineRunner {

    /** Password shared by every office account in earlier versions. Never accepted again. */
    private static final String LEGACY_PASSWORD = "faculty123";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final IcrsProperties properties;

    @Override
    public void run(String... args) {
        ensureFaculty("faculty@college.edu", "Academic Desk");
        ensureFaculty("faculty2@college.edu", "Admin Desk");
        ensureFaculty("it.support@college.edu", "IT Support");
        ensureFaculty("hostel@college.edu", "Hostel Office");
        ensureFaculty("finance@college.edu", "Finance Office");
        ensureFaculty("discipline@college.edu", "Discipline Cell");
        ensureFaculty("examcell@college.edu", "Exam Cell");
        ensureFaculty("icc@college.edu", "ICC Committee");
    }

    private void ensureFaculty(String email, String name) {
        String configured = configuredPassword();
        User existing = userRepository.findByEmail(email).orElse(null);

        if (existing == null) {
            User faculty = new User();
            faculty.setUsername(name);
            faculty.setEmail(email);
            faculty.setPassword(passwordEncoder.encode(
                    configured != null ? configured : UUID.randomUUID().toString()));
            faculty.setRole(Role.FACULTY);
            faculty.setEnabled(true);
            userRepository.save(faculty);
        } else if (existing.getRole() == Role.FACULTY) {
            if (configured != null && !passwordEncoder.matches(configured, existing.getPassword())) {
                existing.setPassword(passwordEncoder.encode(configured));
                userRepository.save(existing);
                log.info(IcrsLog.event("seed.staff-password.updated", "email", email));
            } else if (configured == null && passwordEncoder.matches(LEGACY_PASSWORD, existing.getPassword())) {
                log.warn(IcrsLog.event("seed.staff-password.insecure", "email", email,
                        "action", "set icrs.seed.staff-password"));
            }
        }
    }

    private String configuredPassword() {
        String password = properties.getSeed().getStaffPassword();
        return StringUtils.hasText(password) && !LEGACY_PASSWORD.equals(password) ? password : null;
    }
}
