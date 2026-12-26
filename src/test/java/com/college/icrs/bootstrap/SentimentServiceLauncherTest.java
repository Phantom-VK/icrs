package com.college.icrs.bootstrap;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class SentimentServiceLauncherTest {

    @Test
    void readsTheApplicationPropertiesBesideTheApp(@TempDir Path appDir) throws IOException {
        Files.writeString(appDir.resolve("application.properties"), "icrs.ai.sentiment.startup-wait-ms=90000\n");

        assertThat(SentimentServiceLauncher.loadApplicationProperties(appDir))
                .containsEntry("icrs.ai.sentiment.startup-wait-ms", "90000");
    }

    @Test
    void stoppingAlsoStopsWhatTheShellStarted() throws Exception {
        Process shell = new ProcessBuilder("bash", "-c", "sleep 30; true").start();
        List<ProcessHandle> children = waitForChildren(shell);

        try {
            SentimentServiceLauncher.stop(shell);

            for (ProcessHandle child : children) {
                child.onExit().get(5, TimeUnit.SECONDS);
            }
            assertThat(children).noneMatch(ProcessHandle::isAlive);
        } finally {
            children.forEach(ProcessHandle::destroyForcibly);
        }
    }

    private List<ProcessHandle> waitForChildren(Process shell) throws InterruptedException {
        for (int attempt = 0; attempt < 100; attempt++) {
            List<ProcessHandle> children = shell.descendants().toList();
            if (!children.isEmpty()) {
                return children;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("The shell never started its child process");
    }
}
