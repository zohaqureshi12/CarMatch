package com.carmatch.email;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class MimeMessageBuilderTest {

    private static final String FROM = "carmatch@example.com";

    @Test
    void buildsBothPartsWithHeadersAndCrlf() {
        String raw = MimeMessageBuilder.buildRaw(FROM, "user@example.com", "Verify",
                "code 123456\nbye", "<p>123456</p>");

        assertTrue(raw.matches("[A-Za-z0-9_-]+"), "not base64url");
        String mime = new String(Base64.getUrlDecoder().decode(raw), StandardCharsets.US_ASCII);
        assertFalse(mime.replace("\r\n", "").contains("\n"), "bare line feed");

        String[] headAndBody = mime.split("\r\n\r\n", 2);
        assertTrue(headAndBody[0].startsWith("From: CarMatch <carmatch@example.com>\r\n"
                + "To: user@example.com\r\nSubject: Verify\r\nMIME-Version: 1.0\r\n"));
        String boundary = headAndBody[0].replaceAll("(?s).*boundary=\"([^\"]+)\".*", "$1");
        String[] parts = headAndBody[1].split("--" + boundary);
        assertEquals(4, parts.length); // before, text, html, after
        assertTrue(parts[1].contains("text/plain") && parts[1].contains("code 123456\r\nbye"));
        assertTrue(parts[2].contains("text/html") && parts[2].contains("<p>123456</p>"));
        assertEquals("--\r\n", parts[3]);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "a@example.com\r\nBcc: victim@example.com", "a@example.com\n", "a@example.com,b@example.com",
            "Name <a@example.com>", "a b@example.com", "\"a\"@example.com", "nobody", ""})
    void refusesAnythingThatIsNotOnePlainAddress(String to) {
        EmailSendException e = assertThrows(EmailSendException.class,
                () -> MimeMessageBuilder.buildRaw(FROM, to, "s", "t", "h"));
        assertEquals(EmailSendException.ADDRESS_INVALID, e.getCode());
        assertFalse(e.isRetryable());
    }

    @Test
    void refusesALineBreakInTheSubject() {
        assertThrows(IllegalArgumentException.class,
                () -> MimeMessageBuilder.buildRaw(FROM, "a@example.com", "a\r\nBcc: b@example.com", "t", "h"));
    }
}
