package com.carmatch.api;

import com.carmatch.enums.Role;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ApiErrorsTest extends ApiTest {

    private String token(Role role) throws Exception {
        return login(newUser(role)).path("token").asText();
    }

    @Test
    void unknownUrl_returns404() throws Exception {
        get("/api/nothing-here", token(Role.USER)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value("error"));
    }

    @Test
    void wrongMethod_returns405() throws Exception {
        call(HttpMethod.DELETE, "/api/users/me", token(Role.USER), null)
                .andExpect(status().isMethodNotAllowed()).andExpect(jsonPath("$.status").value("error"));
    }

    @Test
    void missingFile_returns400() throws Exception {
        mvc.perform(multipart("/api/admin/cars/upload-image")
                        .header("Authorization", "Bearer " + token(Role.ADMIN)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value("error"));
    }

    @Test
    void uploadThatIsNotAnImage_returns400() throws Exception {
        mvc.perform(multipart("/api/admin/cars/upload-image")
                        .file(new MockMultipartFile("file", "notes.txt", "text/plain", "hello".getBytes()))
                        .header("Authorization", "Bearer " + token(Role.ADMIN)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value("error"));
    }

    /** The frontend logs the user out on every 401, so a typo here must not be one. */
    @Test
    void wrongCurrentPassword_returns400() throws Exception {
        call(HttpMethod.PATCH, "/api/users/me/change-password", token(Role.USER), Map.of(
                "currentPassword", "wrong-password", "newPassword", "password456", "confirmPassword", "password456"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Current password is incorrect"));
    }
}
