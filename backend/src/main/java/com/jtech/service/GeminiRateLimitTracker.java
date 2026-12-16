package com.jtech.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jtech.repository.SystemLogRepository;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

@Component
public class GeminiRateLimitTracker {
    public enum Feature {
        AI_READING,
        AI_SPEAKING
    }

    private static final Logger log = LoggerFactory.getLogger(GeminiRateLimitTracker.class);

    private final SystemLogRepository logs;
    private final ObjectMapper json;

    public GeminiRateLimitTracker(SystemLogRepository logs, ObjectMapper json) {
        this.logs = logs;
        this.json = json;
    }

    public void record(Feature feature, String model) {
        try {
            String detail = json.writeValueAsString(Map.of(
                    "feature", feature.name(),
                    "model", model,
                    "http_status", 429));
            logs.append(null, "GEMINI_RATE_LIMIT", "GEMINI", null,
                    "WARNING", detail, null, null);
        } catch (JsonProcessingException | DataAccessException e) {
            log.error("Failed to record Gemini rate limit for feature {} and model {}", feature, model, e);
        }
    }
}
