package com.jtech.service;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AiUsageLimitService {

    private final JdbcTemplate jdbc;
    private final SystemSettingService settings;

    public AiUsageLimitService(JdbcTemplate jdbc, SystemSettingService settings) {
        this.jdbc = jdbc;
        this.settings = settings;
    }

    public void checkLimit(long userId) {
        int limit = settings.maxDailyAiUsage();
        Integer used = jdbc.queryForObject("""
                SELECT (
                  (SELECT COUNT(*) FROM reading_session WHERE user_id = ? AND created_at >= CURDATE() AND status != 'FAILED') +
                  (SELECT COUNT(*) FROM speaking_session WHERE user_id = ? AND started_at >= CURDATE() AND status != 'FAILED')
                )""", Integer.class, userId, userId);

        if (used != null && used >= limit) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                "Hôm nay bạn đã sử dụng AI " + used + "/" + limit + " lượt. Hãy quay lại vào ngày mai.");
        }
    }
}
