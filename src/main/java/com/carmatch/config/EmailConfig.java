package com.carmatch.config;

import com.carmatch.email.GmailAccessTokenProvider;
import com.carmatch.email.GmailEmailSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;

/** Background threads for email, and the Gmail client. Tests provide their own EmailSender. */
@Configuration
public class EmailConfig {

    private static final Logger log = LoggerFactory.getLogger(EmailConfig.class);

    @Bean
    public ThreadPoolTaskExecutor emailExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("email-");
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(50);
        // The default throws back into the request, which would turn a full queue into a failed registration.
        executor.setRejectedExecutionHandler((task, pool) ->
                log.error("EMAIL_QUEUE_FULL: dropped one email task, the user can ask for a new code."));
        // Let queued emails finish during a deploy.
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(20);
        return executor;
    }

    @Bean
    @Profile("!test")
    public GmailAccessTokenProvider gmailAccessTokenProvider(
            @Value("${gmail.client-id}") String clientId,
            @Value("${gmail.client-secret}") String clientSecret,
            @Value("${gmail.refresh-token}") String refreshToken) {
        return new GmailAccessTokenProvider(
                googleClient(), Clock.systemUTC(), clientId, clientSecret, refreshToken);
    }

    @Bean
    @Profile("!test")
    public GmailEmailSender gmailEmailSender(
            GmailAccessTokenProvider tokens,
            @Value("${gmail.sender-address}") String senderAddress) {
        return new GmailEmailSender(googleClient(), tokens, senderAddress);
    }

    static RestClient googleClient() {
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        requests.setReadTimeout(Duration.ofSeconds(10));
        return RestClient.builder().requestFactory(requests).build();
    }
}
