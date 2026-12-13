package com.jtech.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class GeminiRateLimitTracker {
    public enum Feature {
        AI_READING,
        AI_SPEAKING
    }

    private static final Logger log = LoggerFactory.getLogger(GeminiRateLimitTracker.class);

    private final JdbcTemplate jdbc;

    public GeminiRateLimitTracker(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void record(Feature feature, String model) {
        try {
            jdbc.update("INSERT INTO gemini_rate_limit_event (feature, model) VALUES (?, ?)",
                    feature.name(), model);
        } catch (DataAccessException e) {
            log.error("Failed to record Gemini rate limit for feature {} and model {}", feature, model, e);
        }
    }
}
