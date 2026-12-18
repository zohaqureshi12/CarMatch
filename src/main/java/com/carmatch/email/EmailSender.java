package com.carmatch.email;

/** Sends one email and returns when the provider accepted it. Throws EmailSendException if not. */
public interface EmailSender {
    void send(String to, String subject, String text, String html);
}
