package com.carmatch.email;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;

/** The only EmailSender in the test profile. Remembers emails instead of sending them. */
@Component
@Profile("test")
public class FakeEmailSender implements EmailSender {

    public record Email(String to, String subject, String text, String html) {}

    /** Every send, including the ones that then fail. */
    public final BlockingQueue<Email> attempts = new LinkedBlockingQueue<>();
    public volatile RuntimeException failure;
    public volatile CountDownLatch blockUntil;

    public void reset() {
        attempts.clear();
        failure = null;
        blockUntil = null;
    }

    @Override
    public void send(String to, String subject, String text, String html) {
        CountDownLatch latch = blockUntil;
        if (latch != null) {
            try {
                latch.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        attempts.add(new Email(to, subject, text, html));
        if (failure != null) {
            throw failure;
        }
    }
}
