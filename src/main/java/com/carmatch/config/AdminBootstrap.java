package com.carmatch.config;

import com.carmatch.entity.User;
import com.carmatch.enums.Role;
import com.carmatch.repository.UserRepository;
import com.carmatch.util.Emails;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Creates the first admin from ADMIN_EMAIL / ADMIN_PASSWORD when there is none.
 * Once an admin exists the variables are ignored. The password is never logged.
 */
@Component
@ConditionalOnProperty(name = "app.admin.bootstrap-enabled", havingValue = "true")
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);
    private static final int MIN_PASSWORD_LENGTH = 8; // same rule as registration

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final String email;
    private final String password;
    private final boolean required;

    public AdminBootstrap(UserRepository userRepository,
                          PasswordEncoder passwordEncoder,
                          @Value("${app.admin.email}") String email,
                          @Value("${app.admin.password}") String password,
                          @Value("${app.admin.required}") boolean required) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.email = Emails.normalize(email);
        this.password = password;
        this.required = required;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (userRepository.existsByRole(Role.ADMIN)) {
            return;
        }
        if (email.isBlank() || password.isBlank()) {
            String message = "No admin account exists. Set ADMIN_EMAIL and ADMIN_PASSWORD to create one.";
            if (required) {
                throw new IllegalStateException(message);
            }
            log.warn(message);
            return;
        }
        if (password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalStateException(
                    "ADMIN_PASSWORD must be at least " + MIN_PASSWORD_LENGTH + " characters.");
        }
        // Never promote an existing account: whoever registered it knows its password.
        if (userRepository.existsByEmail(email)) {
            throw new IllegalStateException(
                    "ADMIN_EMAIL already belongs to a normal account. Use a different address.");
        }

        User admin = new User();
        admin.setName("Admin");
        admin.setEmail(email);
        admin.setPassword(passwordEncoder.encode(password));
        admin.setRole(Role.ADMIN);
        admin.setIsActive(true);
        admin.setIsEmailVerified(true); // login requires a verified email
        userRepository.save(admin);
        log.info("Created the first admin account.");
    }
}
