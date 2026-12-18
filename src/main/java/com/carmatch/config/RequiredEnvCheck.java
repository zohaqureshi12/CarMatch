package com.carmatch.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

import java.util.Arrays;
import java.util.List;

/**
 * Stops startup when a variable listed in app.required-env is missing or blank, and names
 * every one of them. Without it, Spring passes the text "${DB_URL}" on as if it were the value.
 * Only names are reported, never values. Registered in META-INF/spring.factories.
 */
public class RequiredEnvCheck implements EnvironmentPostProcessor, Ordered {

    static final String PROPERTY = "app.required-env";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        List<String> missing = Arrays.stream(environment.getProperty(PROPERTY, "").split(","))
                .map(String::trim)
                .filter(name -> !name.isEmpty())
                .filter(name -> environment.getProperty(name, "").isBlank())
                .toList();
        if (!missing.isEmpty()) {
            throw new IllegalStateException("Missing required environment variables: "
                    + String.join(", ", missing)
                    + " (active profiles: " + Arrays.toString(environment.getActiveProfiles())
                    + "). See application.properties.example.");
        }
    }

    // Last, so the profile files and .env are already loaded.
    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
