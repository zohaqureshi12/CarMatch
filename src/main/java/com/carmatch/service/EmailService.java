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

    private final EmailSender sender;

    public EmailService(EmailSender sender) {
        this.sender = sender;
    }

    /**
     * Runs on a background thread, so the request never waits for the relay and never fails because
     * of it. Every error ends up in the log; the user can ask for a new code with resend-otp.
     */
    @Async("emailExecutor")
    public void sendOtpEmail(String toEmail, String otp) {
        try {
            sender.sendCode(toEmail, otp);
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
