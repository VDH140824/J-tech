package com.jtech.service.impl;

import com.jtech.entity.UserStatus;
import com.jtech.repository.UserRepository;
import java.util.Map;
import java.util.List;
import java.time.YearMonth;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdminStatsServiceImplTest {
    private JdbcTemplate dashboardJdbc() {
        var jdbc=mock(JdbcTemplate.class);
        when(jdbc.queryForMap(contains("reading_session"))).thenReturn(Map.of("input_tokens",0L,"output_tokens",0L));
        when(jdbc.queryForMap(contains("gemini_rate_limit_event"))).thenReturn(Map.of("total",0L,"last_30_days",0L));
        return jdbc;
    }
    @Test void growthUsesRealMonthlyCountsAndFillsGapsFromFirstAccount() {
        var jdbc=dashboardJdbc();
        var current=YearMonth.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        when(jdbc.queryForList(contains("FROM user_account"),any(Object.class))).thenReturn(List.of(
            Map.of("registration_month",current.minusMonths(2).toString(),"registrations",2L),
            Map.of("registration_month",current.toString(),"registrations",5L)));
        var stats=new AdminStatsServiceImpl(mock(UserRepository.class),jdbc).getDashboardStats();
        var growth=stats.getUserGrowthStats();
        assertEquals(3,growth.size());
        assertEquals(2,growth.get(0).getValue());
        assertEquals(0,growth.get(1).getValue());
        assertEquals(5,growth.get(2).getValue());
        assertEquals("Thg "+current.minusMonths(2).getMonthValue()+"/"+current.minusMonths(2).getYear(),growth.get(0).getLabel());
    }
    @Test void noAccountsProducesNoInventedMonths() {
        var jdbc=dashboardJdbc();
        when(jdbc.queryForList(contains("FROM user_account"),any(Object.class))).thenReturn(List.of());
        assertEquals(0,new AdminStatsServiceImpl(mock(UserRepository.class),jdbc).getDashboardStats().getUserGrowthStats().size());
    }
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
