package com.jtech.service.impl;

import com.jtech.entity.UserStatus;
import com.jtech.repository.UserRepository;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdminStatsServiceImplTest {
    @Test
    void dashboardIncludesGeminiTokenTotalsAndRateLimitEvents() {
        var users = mock(UserRepository.class);
        var jdbc = mock(JdbcTemplate.class);
        when(users.count()).thenReturn(10L);
        when(users.countByStatus(UserStatus.ACTIVE)).thenReturn(7L);
        when(users.countByStatus(UserStatus.PENDING)).thenReturn(1L);
        when(users.countByStatus(UserStatus.REJECTED)).thenReturn(1L);
        when(users.countByStatus(UserStatus.LOCKED)).thenReturn(1L);
        when(jdbc.queryForMap(contains("reading_session")))
                .thenReturn(Map.of("input_tokens", 100L, "output_tokens", 50L));
        when(jdbc.queryForMap(argThat(sql ->
                sql.contains("audit_log") && sql.contains("GEMINI_RATE_LIMIT"))))
                .thenReturn(Map.of("total", 4L, "last_30_days", 2L));

        var stats = new AdminStatsServiceImpl(users, jdbc).getDashboardStats();

        assertEquals(100L, stats.getGeminiInputTokens());
        assertEquals(50L, stats.getGeminiOutputTokens());
        assertEquals(150L, stats.getGeminiTotalTokens());
        assertEquals(4L, stats.getGeminiRateLimitEvents());
        assertEquals(2L, stats.getGeminiRateLimitEventsLast30Days());
    }
}
