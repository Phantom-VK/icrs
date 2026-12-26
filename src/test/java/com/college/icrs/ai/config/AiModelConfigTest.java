package com.college.icrs.ai.config;

import com.college.icrs.config.IcrsProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Talks to a local stub that always fails, to see what the client sends and how often it retries. */
class AiModelConfigTest {

    private final List<String> requests = new CopyOnWriteArrayList<>();
    private HttpServer server;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(500, -1);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void retriesAFailedCallOnlyOnce() {
        assertThatThrownBy(() -> config().decisionChatModel().chat("hello")).isInstanceOf(RuntimeException.class);

        assertThat(requests).hasSize(2);
    }

    @Test
    void capsRepliesAtTheConfiguredTokenLimit() {
        assertThatThrownBy(() -> config().decisionChatModel().chat("hello")).isInstanceOf(RuntimeException.class);

        assertThat(requests.getFirst()).contains("\"max_tokens\" : 400").contains("\"json_object\"");
    }

    private AiModelConfig config() {
        AiModelConfig config = new AiModelConfig(new IcrsProperties());
        ReflectionTestUtils.setField(config, "apiKey", "test-key");
        ReflectionTestUtils.setField(config, "baseUrl", "http://127.0.0.1:" + server.getAddress().getPort());
        ReflectionTestUtils.setField(config, "modelName", "test-model");
        return config;
    }
}
