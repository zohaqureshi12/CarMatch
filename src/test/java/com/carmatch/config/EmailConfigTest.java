package com.carmatch.config;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class EmailConfigTest {

    /** EmailRelayClient must see the redirect, so that it can check where it goes. */
    @Test
    void theRealHttpClientDoesNotFollowRedirects() throws Exception {
        AtomicInteger followed = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/exec", exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.getResponseHeaders().set("Location", "/result");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/result", exchange -> {
            followed.incrementAndGet();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/exec";
            ResponseEntity<byte[]> response = EmailConfig.relayHttp()
                    .post().uri(url).contentType(MediaType.APPLICATION_JSON).body(Map.of("to", "x"))
                    .retrieve().toEntity(byte[].class);
            assertEquals(302, response.getStatusCode().value());
            assertEquals("/result", String.valueOf(response.getHeaders().getLocation()));
            assertEquals(0, followed.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void wrongUrlOrShortSecretStopsStartupWithoutShowingTheValue() {
        String good = "https://script.google.com/macros/s/test-id/exec";
        String secret = "x".repeat(32);
        EmailConfig config = new EmailConfig();
        assertDoesNotThrow(() -> config.emailRelayClient(good, secret));
        for (String bad : new String[]{good.replace("/exec", "/dev"), good + " ", good.replace("https", "http"),
                "https://example.com/macros/s/test-id/exec"}) {
            String message = assertThrows(IllegalStateException.class,
                    () -> config.emailRelayClient(bad, secret)).getMessage();
            assertTrue(message.contains("EMAIL_RELAY_URL") && !message.contains("test-id"), message);
        }
        String message = assertThrows(IllegalStateException.class,
                () -> config.emailRelayClient(good, "short-value")).getMessage();
        assertTrue(message.contains("EMAIL_RELAY_SECRET") && !message.contains("short-value"), message);
    }

    @Test
    void aFullQueueDropsTheTaskInsteadOfThrowing() {
        ThreadPoolTaskExecutor executor = new EmailConfig().emailExecutor();
        executor.initialize();
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger ran = new AtomicInteger();
        try {
            for (int i = 0; i < 60; i++) { // 2 running + 50 queued + 8 too many
                assertDoesNotThrow(() -> executor.submit(() -> {
                    try {
                        release.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    ran.incrementAndGet();
                }));
            }
        } finally {
            release.countDown();
            executor.shutdown(); // waits for the queue
        }
        assertEquals(52, ran.get());
    }
}
