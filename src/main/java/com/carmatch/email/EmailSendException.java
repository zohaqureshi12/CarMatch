package com.carmatch.email;

/**
 * Why an email could not be sent. The code is a fixed word to search for in the logs.
 * The message must never contain the secret, the OTP or the full recipient address.
 */
public class EmailSendException extends RuntimeException {

    public static final String AUTH_FAILED = "RELAY_AUTH_FAILED";
    public static final String QUOTA_EXCEEDED = "RELAY_QUOTA_EXCEEDED";
    public static final String NOT_CONFIGURED = "RELAY_NOT_CONFIGURED";
    public static final String REJECTED = "RELAY_REJECTED";
    public static final String BAD_DEPLOYMENT = "RELAY_BAD_DEPLOYMENT";
    public static final String UNAVAILABLE = "RELAY_UNAVAILABLE";

    private final String code;
    private final boolean retryable;

    public EmailSendException(String code, String message, boolean retryable) {
        super(message);
        this.code = code;
        this.retryable = retryable;
    }

    public String getCode() { return code; }
    public boolean isRetryable() { return retryable; }
}
