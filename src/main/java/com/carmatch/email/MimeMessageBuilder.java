package com.carmatch.email;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Builds a plain-text + HTML email (RFC 2822) and encodes it the way the Gmail API expects.
 * ASCII only, which is all our templates need. Gmail adds Date and Message-ID itself.
 */
final class MimeMessageBuilder {

    // One plain address. No spaces, line breaks, commas or brackets, so nobody can add headers or recipients.
    private static final Pattern ADDRESS =
            Pattern.compile("[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9.-]+");

    private MimeMessageBuilder() {}

    static boolean isPlainAddress(String address) {
        return address != null && ADDRESS.matcher(address).matches();
    }

    static String buildRaw(String from, String to, String subject, String text, String html) {
        if (!isPlainAddress(from) || !isPlainAddress(to)) {
            throw new EmailSendException(EmailSendException.ADDRESS_INVALID,
                    "The sender or recipient is not a plain email address.", false);
        }
        if (subject.contains("\r") || subject.contains("\n")) {
            throw new IllegalArgumentException("The subject must be a single line.");
        }
        String boundary = "carmatch-" + UUID.randomUUID();
        String message = String.join("\n",
                "From: CarMatch <" + from + ">",
                "To: " + to,
                "Subject: " + subject,
                "MIME-Version: 1.0",
                "Content-Type: multipart/alternative; boundary=\"" + boundary + "\"",
                "",
                "--" + boundary,
                "Content-Type: text/plain; charset=UTF-8",
                "Content-Transfer-Encoding: 7bit",
                "",
                text,
                // HTML goes last: mail apps show the last part they can display.
                "--" + boundary,
                "Content-Type: text/html; charset=UTF-8",
                "Content-Transfer-Encoding: 7bit",
                "",
                html,
                "--" + boundary + "--",
                "");
        if (!StandardCharsets.US_ASCII.newEncoder().canEncode(message)) {
            throw new IllegalArgumentException("Email content must be ASCII.");
        }
        byte[] bytes = message.replace("\r\n", "\n").replace("\n", "\r\n")
                .getBytes(StandardCharsets.US_ASCII);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
