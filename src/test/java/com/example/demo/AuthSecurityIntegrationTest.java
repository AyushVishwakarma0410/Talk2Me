package com.example.demo;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void protectedEndpointsRejectMissingToken() throws Exception {
        mockMvc.perform(get("/api/rooms"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        mockMvc.perform(get("/history").param("roomId", "general"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void registerLoginRefreshRotationAndReuseDetection() throws Exception {
        String username = "testuser_" + System.nanoTime();
        String password = "Password123!";
        Map<String, String> registration = Map.of(
                "username", username, "email", username + "@example.com", "password", password);

        // 1. Register
        MvcResult registerResult = postJson("/api/auth/register", registration, 201);
        String registerRefreshToken = read(registerResult, "refreshToken");

        // 2. Duplicate register
        postJson("/api/auth/register", registration, 409);

        // 3. Login immediately: must work even within the same second
        MvcResult loginResult = postJson("/api/auth/login",
                Map.of("username", username, "password", password), 200);
        String accessToken = read(loginResult, "accessToken");
        String refreshToken = read(loginResult, "refreshToken");
        assertNotEquals(registerRefreshToken, refreshToken);

        // 4. Access protected endpoints
        mockMvc.perform(get("/api/rooms")
                        .param("username", username)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/history")
                        .param("roomId", "general")
                        .param("username", username)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());

        // 5. Rotate refresh token
        MvcResult refreshResult = postJson("/api/auth/refresh",
                Map.of("refreshToken", refreshToken), 200);
        String rotatedToken = read(refreshResult, "refreshToken");
        assertNotEquals(refreshToken, rotatedToken);

        // 6. Replay old token
        postJson("/api/auth/refresh", Map.of("refreshToken", refreshToken), 401);

        // 7. Logout
        postJson("/api/auth/logout", Map.of("refreshToken", rotatedToken), 204);
    }

    private MvcResult postJson(String url, Object body, int expectedStatus) throws Exception {
        return mockMvc.perform(post(url)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().is(expectedStatus))
                .andReturn();
    }

    private String read(MvcResult result, String field) throws Exception {
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get(field).asText();
    }
}