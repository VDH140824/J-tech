package com.jtech.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

class AiUsageLimitServiceTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final SystemSettingService settings = mock(SystemSettingService.class);
    private final AiUsageLimitService service = new AiUsageLimitService(jdbc, settings);

    @Test
    void allowsUsageBelowConfiguredDailyLimit() {
        when(settings.maxDailyAiUsage()).thenReturn(20);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(7L), eq(7L))).thenReturn(19);

        service.checkLimit(7L);

        verify(jdbc).queryForObject(anyString(), eq(Integer.class), eq(7L), eq(7L));
    }

    @Test
    void rejectsUsageAtConfiguredDailyLimit() {
        when(settings.maxDailyAiUsage()).thenReturn(20);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(7L), eq(7L))).thenReturn(20);

        var failure = assertThrows(ResponseStatusException.class, () -> service.checkLimit(7L));

        assertEquals(429, failure.getStatusCode().value());
        assertEquals(
            "Hôm nay bạn đã sử dụng AI 20/20 lượt. Hãy quay lại vào ngày mai.",
            failure.getReason()
        );
    }
}
