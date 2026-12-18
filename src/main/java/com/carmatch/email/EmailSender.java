package com.carmatch.email;

/**
 * Sends a verification code and returns when the provider accepted it. Throws EmailSendException
 * if not. The wording of the email is in tools/email-relay/Code.gs.
 */
public interface EmailSender {
    void sendCode(String to, String code);
}
