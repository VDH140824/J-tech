package com.jtech.service.impl;

import com.jtech.dto.response.AdminDashboardStatsResponse;
import com.jtech.entity.UserStatus;
import com.jtech.repository.UserRepository;
import com.jtech.service.AdminStatsService;
import java.util.ArrayList;
import java.util.List;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminStatsServiceImpl implements AdminStatsService {

    private final UserRepository userRepository;
    private final JdbcTemplate jdbc;

    public AdminStatsServiceImpl(UserRepository userRepository, JdbcTemplate jdbc) {
        this.userRepository = userRepository;
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public AdminDashboardStatsResponse getDashboardStats() {
        AdminDashboardStatsResponse stats = new AdminDashboardStatsResponse();

        long totalUsers = userRepository.count();
        long activeUsers = userRepository.countByStatus(UserStatus.ACTIVE);
        long pendingUsers = userRepository.countByStatus(UserStatus.PENDING);
        long rejectedUsers = userRepository.countByStatus(UserStatus.REJECTED);
        long lockedUsers = userRepository.countByStatus(UserStatus.LOCKED);

        stats.setTotalUsers(totalUsers);
        stats.setActiveUsers(activeUsers);
        stats.setPendingUsers(pendingUsers);
        stats.setRejectedUsers(rejectedUsers);
        stats.setLockedUsers(lockedUsers);

        Map<String, Object> tokenUsage = jdbc.queryForMap("""
                SELECT COALESCE(SUM(input_tokens), 0) AS input_tokens,
                       COALESCE(SUM(output_tokens), 0) AS output_tokens
                FROM (
                  SELECT input_tokens, output_tokens FROM reading_session
                  UNION ALL
                  SELECT input_tokens, output_tokens FROM speaking_session
                ) AS usage_rows
                """);
        long inputTokens = ((Number) tokenUsage.get("input_tokens")).longValue();
        long outputTokens = ((Number) tokenUsage.get("output_tokens")).longValue();
        stats.setGeminiInputTokens(inputTokens);
        stats.setGeminiOutputTokens(outputTokens);
        stats.setGeminiTotalTokens(inputTokens + outputTokens);

        Map<String, Object> rateLimits = jdbc.queryForMap("""
                SELECT COUNT(*) AS total,
                       COALESCE(SUM(CASE
                         WHEN created_at >= DATE_SUB(CURRENT_TIMESTAMP, INTERVAL 30 DAY) THEN 1
                         ELSE 0
                       END), 0) AS last_30_days
                FROM audit_log
                WHERE entity_type = 'GEMINI'
                  AND action = 'GEMINI_RATE_LIMIT'
                """);
        stats.setGeminiRateLimitEvents(((Number) rateLimits.get("total")).longValue());
        stats.setGeminiRateLimitEventsLast30Days(((Number) rateLimits.get("last_30_days")).longValue());

        List<AdminDashboardStatsResponse.MonthlyStat> growthStats = new ArrayList<>();
        var now = java.time.LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        YearMonth currentMonth = YearMonth.from(now);
        List<Map<String,Object>> registrations = jdbc.queryForList("""
            SELECT DATE_FORMAT(created_at, '%Y-%m') AS registration_month, COUNT(*) AS registrations
            FROM user_account
            WHERE created_at IS NOT NULL AND created_at <= ?
            GROUP BY DATE_FORMAT(created_at, '%Y-%m')
            ORDER BY registration_month
            """, now);
        Map<YearMonth,Long> counts = new HashMap<>();
        for (var row : registrations) {
            counts.put(YearMonth.parse(row.get("registration_month").toString()),
                ((Number)row.get("registrations")).longValue());
        }
        // No invented history before the first account; missing months represent zero registrations.
        if (!counts.isEmpty()) {
            YearMonth firstMonth = counts.keySet().stream().min(YearMonth::compareTo).orElseThrow();
            for (YearMonth month=firstMonth; !month.isAfter(currentMonth); month=month.plusMonths(1)) {
                String label = "Thg " + month.getMonthValue() + "/" + month.getYear();
                growthStats.add(new AdminDashboardStatsResponse.MonthlyStat(label,counts.getOrDefault(month,0L)));
            }
        }
        stats.setUserGrowthStats(growthStats);

        return stats;
    }
}
