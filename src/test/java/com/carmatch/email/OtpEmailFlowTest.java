package com.carmatch.email;

import com.carmatch.entity.User;
import com.carmatch.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** The real endpoints with a fake sender: what the user sees when email works, fails or hangs. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class OtpEmailFlowTest {

    private static final AtomicInteger testNumber = new AtomicInteger();

    @Autowired private MockMvc mvc;
    @Autowired private UserRepository users;
    @Autowired private FakeEmailSender sender;

    private String email;
    private String ip;

    @BeforeEach
    void setUp() {
        sender.reset();
        int n = testNumber.incrementAndGet();
        email = "someone" + n + "@example.com";
        ip = "10.0.0." + n; // the rate limit is per IP
    }

    private ResultActions call(String path, String json) throws Exception {
        return mvc.perform(post("/api/auth/" + path)
                .with(request -> { request.setRemoteAddr(ip); return request; })
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions register() throws Exception {
        return call("register", "{\"name\":\"Someone\",\"email\":\"" + email + "\",\"password\":\"password123\"}");
    }

    private ResultActions resend() throws Exception {
        return call("resend-otp", "{\"email\":\"" + email + "\"}");
    }

    private ResultActions verify(String otp) throws Exception {
        return call("verify-otp", "{\"email\":\"" + email + "\",\"otp\":\"" + otp + "\"}");
    }

    private FakeEmailSender.Email nextEmail() throws InterruptedException {
        FakeEmailSender.Email sent = sender.attempts.poll(5, TimeUnit.SECONDS);
        assertNotNull(sent, "no email was attempted");
        return sent;
    }

    private User user() {
        return users.findByEmail(email).orElseThrow();
    }

    @Test
    void emailHoldsTheSavedCodeInBothFormats() throws Exception {
        register().andExpect(status().isOk());

        FakeEmailSender.Email sent = nextEmail();
        String otp = user().getOtp();
        assertTrue(otp.matches("[1-9]\\d{5}"), otp);
        assertEquals(email, sent.to());
        assertEquals("CarMatch - Verify Your Email", sent.subject());
        for (String body : new String[]{sent.text(), sent.html()}) {
            assertTrue(body.contains(otp));
            assertTrue(body.contains("expires in 10 minutes"));
        }
        verify(otp).andExpect(status().isOk());
        assertTrue(user().getIsEmailVerified());
    }

    @Test
    void failedEmailDoesNotBreakRegisterAndResendRecovers(CapturedOutput output) throws Exception {
        sender.failure = new EmailSendException(EmailSendException.REFRESH_TOKEN_INVALID, "regenerate it", false);

        register().andExpect(status().isOk());
        nextEmail();
        String firstOtp = user().getOtp();

        resend().andExpect(status().isOk()).andExpect(jsonPath("$.message", containsString("request another")));
        nextEmail();

        sender.failure = null;
        resend().andExpect(status().isOk());
        String lastOtp = nextEmail().text().replaceAll("(?s).*code is: (\\d{6}).*", "$1");
        assertEquals(user().getOtp(), lastOtp);
        verify(lastOtp).andExpect(status().isOk());

        // The two failures were logged before the last email, or are about to be.
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (output.getAll().split("GMAIL_REFRESH_TOKEN_INVALID", -1).length < 3 && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
        assertEquals(2, output.getAll().split("GMAIL_REFRESH_TOKEN_INVALID", -1).length - 1);
        assertFalse(output.getAll().contains(email), "full address in the log");
        assertFalse(output.getAll().contains(firstOtp), "code in the log");
        assertFalse(output.getAll().contains(lastOtp), "code in the log");
    }

    @Test
    void unexpectedErrorDoesNotBreakRegister(CapturedOutput output) throws Exception {
        sender.failure = new IllegalStateException("boom");
        register().andExpect(status().isOk());
        nextEmail();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!output.getAll().contains("EMAIL_UNEXPECTED_ERROR") && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
        assertTrue(output.getAll().contains("EMAIL_UNEXPECTED_ERROR"));
    }

    @Test
    void registerAnswersWhileTheSenderIsStillBusy() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        sender.blockUntil = release;
        try {
            register().andExpect(status().isOk());
            assertTrue(sender.attempts.isEmpty(), "register waited for the email");
        } finally {
            release.countDown();
        }
        assertEquals(email, nextEmail().to());
    }
}
