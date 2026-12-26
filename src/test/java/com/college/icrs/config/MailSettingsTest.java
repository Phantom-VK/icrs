package com.college.icrs.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.mail.MailSenderAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.ResourcePropertySource;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.io.IOException;
import java.io.UncheckedIOException;

import static org.assertj.core.api.Assertions.assertThat;

class MailSettingsTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(MailSenderAutoConfiguration.class))
            .withInitializer(context -> context.getEnvironment().getPropertySources().addLast(appProperties()))
            .withPropertyValues("support.email=support@example.invalid", "support.email.pass=not-a-password");

    @Test
    void shouldBuildMailSenderFromApplicationProperties() {
        runner.run(context -> {
            JavaMailSenderImpl sender = context.getBean(JavaMailSenderImpl.class);

            assertThat(sender.getHost()).isEqualTo("smtp.gmail.com");
            assertThat(sender.getPort()).isEqualTo(587);
            assertThat(sender.getUsername()).isEqualTo("support@example.invalid");
            assertThat(sender.getJavaMailProperties())
                    .containsEntry("mail.smtp.auth", "true")
                    .containsEntry("mail.smtp.starttls.enable", "true");
        });
    }

    @Test
    void shouldUseTheConfiguredMailHost() {
        runner.withPropertyValues("spring.mail.host=mail.example.invalid", "spring.mail.port=2525")
                .run(context -> {
                    JavaMailSenderImpl sender = context.getBean(JavaMailSenderImpl.class);

                    assertThat(sender.getHost()).isEqualTo("mail.example.invalid");
                    assertThat(sender.getPort()).isEqualTo(2525);
                });
    }

    private static ResourcePropertySource appProperties() {
        try {
            return new ResourcePropertySource(new FileSystemResource("application.properties"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
