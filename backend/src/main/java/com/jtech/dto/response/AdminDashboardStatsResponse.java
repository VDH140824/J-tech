package com.jtech.dto.response;

import java.util.List;

public class AdminDashboardStatsResponse {

    private long totalUsers;
    private long activeUsers;
    private long pendingUsers;
    private long rejectedUsers;
    private long lockedUsers;
    private long geminiInputTokens;
    private long geminiOutputTokens;
    private long geminiTotalTokens;
    private long geminiRateLimitEvents;
    private long geminiRateLimitEventsLast30Days;

    private List<MonthlyStat> userGrowthStats;

    public static class MonthlyStat {

        private String label;
        private long value;

        public MonthlyStat(String label, long value) {
            this.label = label;
            this.value = value;
        }

        public String getLabel() {
            return label;
        }

        public long getValue() {
            return value;
        }
    }

    public AdminDashboardStatsResponse() {}

    public long getTotalUsers() {
        return totalUsers;
    }

    public void setTotalUsers(long totalUsers) {
        this.totalUsers = totalUsers;
    }

    public long getActiveUsers() {
        return activeUsers;
    }

    public void setActiveUsers(long activeUsers) {
        this.activeUsers = activeUsers;
    }

    public long getPendingUsers() {
        return pendingUsers;
    }

    public void setPendingUsers(long pendingUsers) {
        this.pendingUsers = pendingUsers;
    }

    public long getRejectedUsers() {
        return rejectedUsers;
    }

    public void setRejectedUsers(long rejectedUsers) {
        this.rejectedUsers = rejectedUsers;
    }

    public long getLockedUsers() {
        return lockedUsers;
    }

    public void setLockedUsers(long lockedUsers) {
        this.lockedUsers = lockedUsers;
    }

    public long getGeminiInputTokens() {
        return geminiInputTokens;
    }

    public void setGeminiInputTokens(long geminiInputTokens) {
        this.geminiInputTokens = geminiInputTokens;
    }

    public long getGeminiOutputTokens() {
        return geminiOutputTokens;
    }

    public void setGeminiOutputTokens(long geminiOutputTokens) {
        this.geminiOutputTokens = geminiOutputTokens;
    }

    public long getGeminiTotalTokens() {
        return geminiTotalTokens;
    }

    public void setGeminiTotalTokens(long geminiTotalTokens) {
        this.geminiTotalTokens = geminiTotalTokens;
    }

    public long getGeminiRateLimitEvents() {
        return geminiRateLimitEvents;
    }

    public void setGeminiRateLimitEvents(long geminiRateLimitEvents) {
        this.geminiRateLimitEvents = geminiRateLimitEvents;
    }

    public long getGeminiRateLimitEventsLast30Days() {
        return geminiRateLimitEventsLast30Days;
    }

    public void setGeminiRateLimitEventsLast30Days(long geminiRateLimitEventsLast30Days) {
        this.geminiRateLimitEventsLast30Days = geminiRateLimitEventsLast30Days;
    }

    public List<MonthlyStat> getUserGrowthStats() {
        return userGrowthStats;
    }

    public void setUserGrowthStats(List<MonthlyStat> userGrowthStats) {
        this.userGrowthStats = userGrowthStats;
    }
}
