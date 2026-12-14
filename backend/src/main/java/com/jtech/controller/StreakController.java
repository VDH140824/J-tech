package com.jtech.controller;

import com.jtech.service.FeedbackService;
import com.jtech.service.LearningActivityService;
import com.jtech.service.StreakService;
import java.security.Principal;
import java.util.List;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class StreakController {
    public record ReminderPreferenceRequest(Boolean enabled) {}

    private final FeedbackService access;
    private final StreakService streaks;
    private final LearningActivityService activities;
    public StreakController(FeedbackService access, StreakService streaks, LearningActivityService activities) {
        this.access = access;
        this.streaks = streaks;
        this.activities = activities;
    }
    @GetMapping("/streak")
    public StreakService.Summary summary(Principal principal) {
        long studentId = access.actor(principal, "STUDENT").getUserId();
        try {
            return streaks.getStreakSummary(studentId);
        } catch (BadSqlGrammarException error) {
            var cause = error.getSQLException();
            if (cause != null && "42S02".equals(cause.getSQLState())) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Thiếu bảng study_session hoặc streak_milestone. Kiểm tra schema J-Tech và khởi động lại backend.",
                    error);
            }
            throw error;
        }
    }

    @GetMapping("/streak/reminder")
    public StreakService.ReminderPreference reminder(Principal principal) {
        return streaks.getReminderPreference(access.actor(principal, "STUDENT").getUserId());
    }

    @PatchMapping("/streak/reminder")
    public StreakService.ReminderPreference updateReminder(
            Principal principal, @RequestBody ReminderPreferenceRequest request) {
        long studentId = access.actor(principal, "STUDENT").getUserId();
        if (request.enabled() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cần chọn bật hoặc tắt nhắc học.");
        }
        return streaks.updateReminderPreference(studentId, request.enabled());
    }

    @PostMapping("/streak/kanji-writing/duration")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void recordKanjiWritingDuration(Principal principal, @RequestHeader("X-Study-Timing") String timing) {
        long studentId = access.actor(principal, "STUDENT").getUserId();
        activities.recordClientDuration(studentId, timing);
    }

    @GetMapping("/streak/leaderboard")
    public List<StreakService.LeaderboardEntry> leaderboard(Principal principal) {
        access.actor(principal, "STUDENT");
        try {
            return streaks.getStreakLeaderboard();
        } catch (BadSqlGrammarException error) {
            var cause = error.getSQLException();
            if (cause != null && "42S02".equals(cause.getSQLState())) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Thiếu bảng study_session. Kiểm tra schema J-Tech và khởi động lại backend.", error);
            }
            throw error;
        }
    }
}
