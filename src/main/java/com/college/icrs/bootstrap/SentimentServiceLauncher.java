package com.college.icrs.bootstrap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

public final class SentimentServiceLauncher {

    private static final Logger log = LoggerFactory.getLogger(SentimentServiceLauncher.class);

    private SentimentServiceLauncher() {
    }

    public static void startIfConfigured(String[] args) {
        SentimentLauncherConfig config = SentimentLauncherConfig.from(loadApplicationProperties(Path.of("")), args);
        if (!config.shouldStart()) {
            return;
        }

        if (SentimentLauncherSupport.isSentimentServiceHealthy(config.baseUrl(), 1500)) {
            log.info("Sentiment service already running at {}", config.baseUrl());
            return;
        }

        File workingDir = SentimentLauncherSupport.resolveWorkingDir(config.workingDirPath());
        if (!workingDir.exists() || !workingDir.isDirectory()) {
            log.warn("Sentiment service working directory not found: {}", workingDir.getAbsolutePath());
            return;
        }

        try {
            Process process = new ProcessBuilder("bash", "-lc", SentimentLauncherSupport.buildStartCommand(config.baseUrl()))
                    .directory(workingDir)
                    .redirectErrorStream(true)
                    .start();

            Thread outputThread = new Thread(() -> SentimentLauncherSupport.streamProcessOutput(process, log), "sentiment-service-stdout");
            outputThread.setDaemon(true);
            outputThread.start();

            Runtime.getRuntime().addShutdownHook(new Thread(() -> stop(process)));

            if (SentimentLauncherSupport.waitForSentimentService(process, config.baseUrl(), config.startupWaitMs())) {
                log.info("Sentiment service auto-started successfully at {}", config.baseUrl());
            } else {
                log.warn("Sentiment service did not become healthy (process running: {}, wait limit: {} ms)",
                        process.isAlive(), config.startupWaitMs());
            }
        } catch (Exception e) {
            log.warn("Failed to auto-start sentiment service: {}", e.getMessage());
        }
    }

    /** The service is a child of the shell that launches it, so ending the shell alone leaves it running. */
    static void stop(Process process) {
        List<ProcessHandle> children = process.descendants().toList();
        process.destroy();
        children.forEach(ProcessHandle::destroy);
    }

    /** Like Spring Boot, lets an application.properties beside the app override the packaged one. */
    static Properties loadApplicationProperties(Path appDir) {
        Properties properties = new Properties();
        try (InputStream packaged = SentimentServiceLauncher.class.getClassLoader()
                .getResourceAsStream("application.properties")) {
            if (packaged != null) {
                properties.load(packaged);
            }
        } catch (IOException e) {
            log.debug("Unable to load packaged application.properties for sentiment bootstrap: {}", e.getMessage());
        }

        Path external = appDir.resolve("application.properties");
        if (Files.isRegularFile(external)) {
            try (InputStream inputStream = Files.newInputStream(external)) {
                properties.load(inputStream);
            } catch (IOException e) {
                log.warn("Unable to read {} for sentiment bootstrap: {}", external.toAbsolutePath(), e.getMessage());
            }
        }
        return properties;
    }
}
