package com.carmatch.api;

import com.carmatch.entity.User;
import com.carmatch.enums.Role;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class UserProfileTest extends ApiTest {

    @Test
    void adminSeesWhetherTheEmailIsVerified() throws Exception {
        String admin = login(newUser(Role.ADMIN)).path("token").asText();
        User verified = newUser(Role.USER);
        User unverified = newUser(Role.USER);
        unverified.setIsEmailVerified(false);
        users.save(unverified);
        User unknown = newUser(Role.USER); // the column allows null
        unknown.setIsEmailVerified(null);
        users.save(unknown);

        expectVerified(admin, verified, true);
        expectVerified(admin, unverified, false);
        expectVerified(admin, unknown, false);
    }

    private void expectVerified(String admin, User user, boolean expected) throws Exception {
        get("/api/admin/users/" + user.getId(), admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.isEmailVerified").value(expected));
        // The list is sorted by id, so page n of size 1 is the user with n smaller ids
        long page = users.findAll().stream().filter(other -> other.getId() < user.getId()).count();
        get("/api/admin/users?size=1&page=" + page, admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].id").value(user.getId()))
                .andExpect(jsonPath("$.data.content[0].isEmailVerified").value(expected));
    }

    @Test
    void ownProfileHasItToo() throws Exception {
        get("/api/users/me", login(newUser(Role.USER)).path("token").asText())
                .andExpect(jsonPath("$.data.isEmailVerified").value(true));
    }
}
