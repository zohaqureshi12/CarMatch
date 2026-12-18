package com.carmatch.config;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.client.HttpClientErrorException;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class EmailConfigTest {

    /** Some Java HTTP clients turn a 401 on a POST into a connection error, which would hide it. */
    @Test
    void theRealHttpClientReportsA401AsA401() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(401, -1);
            exchange.close();
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
            assertThrows(HttpClientErrorException.Unauthorized.class, () -> EmailConfig.googleClient()
                    .post().uri(url).contentType(MediaType.APPLICATION_JSON).body(Map.of("raw", "x"))
                    .retrieve().toBodilessEntity());
        } finally {
            server.stop(0);
        }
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
