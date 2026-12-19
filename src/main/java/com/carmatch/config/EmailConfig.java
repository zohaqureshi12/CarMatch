package com.carmatch.config;

import com.carmatch.email.EmailRelayClient;
import com.carmatch.email.RelayEmailSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;

/** Background threads for email, and the relay client. Tests provide their own EmailSender. */
@Configuration
public class EmailConfig {

    private static final Logger log = LoggerFactory.getLogger(EmailConfig.class);
    private static final int MIN_SECRET_LENGTH = 32; // same rule as Code.gs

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
    public EmailRelayClient emailRelayClient(
            @Value("${email.relay.url}") String url,
            @Value("${email.relay.secret}") String secret) {
        // The /dev address only works for the script's owner, so it would fail on Render.
        if (!url.matches("https://script\\.google\\.com/macros/s/[A-Za-z0-9_-]+/exec")) {
            throw new IllegalStateException(
                    "EMAIL_RELAY_URL must look like https://script.google.com/macros/s/<id>/exec");
        }
        if (secret.length() < MIN_SECRET_LENGTH) {
            throw new IllegalStateException(
                    "EMAIL_RELAY_SECRET must be at least " + MIN_SECRET_LENGTH + " characters.");
        }
        return new EmailRelayClient(relayHttp(), URI.create(url), secret);
    }

    @Bean
    @Profile("!test")
    public RelayEmailSender relayEmailSender(EmailRelayClient relay) {
        return new RelayEmailSender(relay);
    }

    static RestClient relayHttp() {
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER) // EmailRelayClient checks the address first
                .connectTimeout(Duration.ofSeconds(5))
                .build());
        requests.setReadTimeout(Duration.ofSeconds(30)); // Apps Script can take a while to wake up
        return RestClient.builder().requestFactory(requests).build();
    }
}
