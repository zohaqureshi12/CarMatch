package com.carmatch.email;

/**
 * Why an email could not be sent. The code is a fixed word to search for in the logs.
 * The message must never contain a token, the OTP or the full recipient address.
 */
public class EmailSendException extends RuntimeException {

    public static final String REFRESH_TOKEN_INVALID = "GMAIL_REFRESH_TOKEN_INVALID";
    public static final String CLIENT_INVALID = "GMAIL_CLIENT_INVALID";
    public static final String TOKEN_FAILED = "GMAIL_TOKEN_FAILED";
    public static final String SEND_FAILED = "GMAIL_SEND_FAILED";
    public static final String GMAIL_UNAVAILABLE = "GMAIL_UNAVAILABLE";
    public static final String ADDRESS_INVALID = "EMAIL_ADDRESS_INVALID";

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
