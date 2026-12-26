package com.college.icrs.config;

import com.college.icrs.service.SystemAccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SystemAccountInitializer implements CommandLineRunner {

    private final SystemAccountService systemAccountService;
    private final IcrsProperties properties;

    @Override
    public void run(String... args) {
        systemAccountService.systemAccount(properties.getAi().getSystemUserEmail());
    }
}
