package com.carmatch.service;

import com.carmatch.email.EmailSendException;
import com.carmatch.email.EmailSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    private static final String SUBJECT = "CarMatch - Verify Your Email";

    // ASCII only, see MimeMessageBuilder. No links or images, they make spam filters suspicious.
    private static final String TEXT = """
            Welcome to CarMatch!

            Your verification code is: %s

            This code expires in 10 minutes.

            If you didn't create a CarMatch account, please ignore this email.
            """;

    private static final String HTML = """
            <!DOCTYPE html>
            <html>
            <body style="font-family: Arial, sans-serif; color: #222222;">
              <h2>Welcome to CarMatch!</h2>
              <p>Your verification code is:</p>
              <p style="font-size: 28px; font-weight: bold; letter-spacing: 4px;">%s</p>
              <p>This code expires in 10 minutes.</p>
              <p style="color: #666666;">If you didn't create a CarMatch account, please ignore this email.</p>
            </body>
            </html>
            """;

    private final EmailSender sender;

    public EmailService(EmailSender sender) {
        this.sender = sender;
    }

    /**
     * Runs on a background thread, so the request never waits for Google and never fails because
     * of it. Every error ends up in the log; the user can ask for a new code with resend-otp.
     */
    @Async("emailExecutor")
    public void sendOtpEmail(String toEmail, String otp) {
        try {
            sender.send(toEmail, SUBJECT, TEXT.formatted(otp), HTML.formatted(otp));
            log.info("OTP email accepted for {}", mask(toEmail));
        } catch (EmailSendException e) {
            log.error("{}: {} (recipient {})", e.getCode(), e.getMessage(), mask(toEmail));
        } catch (RuntimeException e) {
            log.error("EMAIL_UNEXPECTED_ERROR: {} (recipient {})",
                    e.getClass().getSimpleName(), mask(toEmail));
        }
    }

    // someone@example.com -> s***@example.com
    private static String mask(String email) {
        int at = email.lastIndexOf('@');
        return at < 1 ? "***" : email.charAt(0) + "***" + email.substring(at).replaceAll("[\\r\\n]", "");
    }
}
