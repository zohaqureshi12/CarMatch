package com.carmatch.config;

import com.carmatch.entity.User;
import com.carmatch.enums.Role;
import com.carmatch.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AdminBootstrapTest {

    private final UserRepository users = mock(UserRepository.class);
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);

    private AdminBootstrap bootstrap(String email, String password, boolean required) {
        return new AdminBootstrap(users, encoder, email, password, required);
    }

    @Test
    void noAdmin_createsVerifiedAdminWithHashedPassword() {
        bootstrap("Boss@X.com", "long-enough", true).run(null);

        verify(users).save(argThat((User u) -> u.getEmail().equals("boss@x.com")
                && u.getRole() == Role.ADMIN
                && u.getIsActive() && u.getIsEmailVerified()
                && encoder.matches("long-enough", u.getPassword())));
    }

    @Test
    void adminExists_doesNothingEvenWithoutVariables() {
        when(users.existsByRole(Role.ADMIN)).thenReturn(true);
        bootstrap("", "", true).run(null);
        verify(users, never()).save(any());
    }

    @Test
    void missingVariables_failOnlyWhenRequired() {
        assertThrows(IllegalStateException.class, () -> bootstrap("", "", true).run(null));
        assertThrows(IllegalStateException.class, () -> bootstrap("a@x.com", "", true).run(null));
        assertDoesNotThrow(() -> bootstrap("", "", false).run(null));
        verify(users, never()).save(any());
    }

    @Test
    void shortPasswordOrTakenEmail_isRefused() {
        assertThrows(IllegalStateException.class, () -> bootstrap("a@x.com", "short", false).run(null));
        when(users.existsByEmail("a@x.com")).thenReturn(true);
        assertThrows(IllegalStateException.class, () -> bootstrap("a@x.com", "long-enough", false).run(null));
        verify(users, never()).save(any());
    }
}
