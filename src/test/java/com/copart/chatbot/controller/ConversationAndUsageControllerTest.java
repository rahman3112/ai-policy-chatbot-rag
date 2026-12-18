package com.copart.chatbot.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ConversationAndUsageControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper mapper;

    @Test
    void newAskHistoryClearFlow() throws Exception {
        String created = mockMvc.perform(post("/api/conversations").header("X-User-Id", "flow-user"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = mapper.readTree(created).get("conversationId").asText();

        mockMvc.perform(post("/api/chat").header("X-User-Id", "flow-user").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conversationId\":\"" + id + "\",\"message\":\"How many sick leave days are provided?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversationId").value(id));

        mockMvc.perform(get("/api/conversations/" + id).header("X-User-Id", "flow-user"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages.length()").value(2))
                .andExpect(jsonPath("$.messages[0].role").value("user"));

        // another user cannot read it
        mockMvc.perform(get("/api/conversations/" + id).header("X-User-Id", "someone-else"))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/conversations/" + id).header("X-User-Id", "flow-user"))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/conversations/" + id).header("X-User-Id", "flow-user"))
                .andExpect(status().isNotFound());
    }

    @Test
    void usageEndpointShowsTotalsAndBreakdown() throws Exception {
        mockMvc.perform(post("/api/chat").header("X-User-Id", "usage-user").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"What is the domestic meal reimbursement limit?\"}"))
                .andExpect(status().isOk());

        String body = mockMvc.perform(get("/api/usage").header("X-User-Id", "usage-user"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requests").isNumber())
                .andExpect(jsonPath("$.totalTokens").isNumber())
                .andExpect(jsonPath("$.estimatedCost").isNumber())
                .andExpect(jsonPath("$.inputTokenBreakdown.contextTokens").isNumber())
                .andExpect(jsonPath("$.currentUser.today.requests").value(1))
                .andExpect(jsonPath("$.limits.maxInputTokens").value(4000))
                .andReturn().getResponse().getContentAsString();
        JsonNode json = mapper.readTree(body);
        assert json.get("currentUser").get("remainingTokens").asLong() < 10000;
    }
}
