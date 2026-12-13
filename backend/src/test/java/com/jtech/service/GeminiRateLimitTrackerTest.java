package com.jtech.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jtech.repository.SystemLogRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class GeminiRateLimitTrackerTest {
    @Test
    void recordsRateLimitAsGeminiWarningInAuditLog() throws Exception {
        var logs = mock(SystemLogRepository.class);
        var tracker = new GeminiRateLimitTracker(logs, new ObjectMapper());
        var detail = ArgumentCaptor.forClass(String.class);

        tracker.record(GeminiRateLimitTracker.Feature.AI_READING, "test-model");

        verify(logs).append(isNull(), org.mockito.ArgumentMatchers.eq("GEMINI_RATE_LIMIT"),
                org.mockito.ArgumentMatchers.eq("GEMINI"), isNull(),
                org.mockito.ArgumentMatchers.eq("WARNING"), detail.capture(), isNull(), isNull());
        var json = new ObjectMapper().readTree(detail.getValue());
        assertEquals("AI_READING", json.path("feature").asText());
        assertEquals("test-model", json.path("model").asText());
        assertEquals(429, json.path("http_status").asInt());
    }
}
