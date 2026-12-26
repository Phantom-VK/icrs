package com.college.icrs.service;

import com.college.icrs.logging.IcrsLog;
import com.college.icrs.model.Role;
import com.college.icrs.model.User;
import com.college.icrs.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** Owns the account that authors AI comments. It is disabled, so nobody can log in with it. */
@Service
@RequiredArgsConstructor
@Slf4j
public class SystemAccountService {

    private static final String SYSTEM_STUDENT_ID = "AI_SYSTEM";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    /** Returns the system account, creating it or locking one left open by earlier versions. */
    public User systemAccount(String email) {
        User account = userRepository.findByEmail(email).orElse(null);
        if (account == null) {
            log.info(IcrsLog.event("grievance.system-author.create", "email", email));
            account = new User();
            account.setUsername("AI System");
            account.setEmail(email);
            account.setRole(Role.ADMIN);
            account.setDepartment("SYSTEM");
            account.setStudentId(SYSTEM_STUDENT_ID);
            return lock(account);
        }

        boolean openSystemAccount = SYSTEM_STUDENT_ID.equals(account.getStudentId())
                && account.getRole() == Role.ADMIN
                && account.isEnabled();
        return openSystemAccount ? lock(account) : account;
    }

    private User lock(User account) {
        account.setPassword(passwordEncoder.encode(UUID.randomUUID().toString()));
        account.setEnabled(false);
        account.setVerificationCode(null);
        account.setVerificationCodeExpiresAt(null);
        return userRepository.save(account);
    }
}
