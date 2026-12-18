package com.copart.chatbot.ratelimit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "rate-limit.requests-per-minute=3")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RateLimitTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void requestsOverTheLimitGet429AndOtherUsersAreUnaffected() throws Exception {
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(get("/api/usage").header("X-User-Id", "rl-user"))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(get("/api/usage").header("X-User-Id", "rl-user"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.error").value("RATE_LIMIT_EXCEEDED"));

        // separate bucket per user
        mockMvc.perform(get("/api/usage").header("X-User-Id", "another-user"))
                .andExpect(status().isOk());
    }

    @Test
    void healthEndpointIsNotRateLimited() throws Exception {
        for (int i = 0; i < 6; i++) {
            mockMvc.perform(get("/api/health").header("X-User-Id", "health-user"))
                    .andExpect(status().isOk());
        }
    }
}
