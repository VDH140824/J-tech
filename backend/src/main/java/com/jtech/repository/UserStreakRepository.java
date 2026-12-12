package com.jtech.repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class UserStreakRepository {
    public record LeaderboardEntry(long userId, String fullName, String avatarUrl, int currentStreak,
            int totalLearningDays, long activeSeconds) {}

    private final JdbcTemplate db;
    public UserStreakRepository(JdbcTemplate db) { this.db = db; }

    public boolean isReminderEnabled(long studentId) {
        return Boolean.TRUE.equals(db.queryForObject(
            "SELECT reminder_enabled FROM user_account WHERE id=?", Boolean.class, studentId));
    }

    public void setReminderEnabled(long studentId, boolean enabled) {
        db.update("UPDATE user_account SET reminder_enabled=? WHERE id=?", enabled, studentId);
    }

    public List<LocalDate> findLearningDays(long studentId) {
        return db.query("SELECT DISTINCT study_date FROM study_session WHERE user_id=? AND status='COMPLETED' AND is_qualified=TRUE AND completed_at IS NOT NULL ORDER BY study_date",
            (rs, row) -> rs.getDate(1).toLocalDate(), studentId);
    }

    // The account lock serializes completion and milestone updates for this student.
    public boolean hasQualifiedDay(long studentId, LocalDate day) {
        return Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM study_session WHERE user_id=? AND study_date=?
                AND status='COMPLETED' AND is_qualified=TRUE AND completed_at IS NOT NULL)
            """, Boolean.class, studentId, day));
    }

    public List<Map<String, Object>> findStudentsWithoutLearningToday(LocalDate day) {
        return db.queryForList("""
            SELECT u.id AS user_id, u.email, u.full_name
            FROM user_account u
            JOIN role r ON r.id = u.role_id
            WHERE u.status='ACTIVE' AND r.code='STUDENT'
                AND u.reminder_enabled=TRUE AND u.reminder_time <= CURRENT_TIME()
                AND NOT EXISTS (
                    SELECT 1 FROM study_session s WHERE s.user_id=u.id AND s.study_date=?
                        AND s.status='COMPLETED' AND s.is_qualified=TRUE AND s.completed_at IS NOT NULL
                )
                AND NOT EXISTS (
                    SELECT 1 FROM notification n WHERE n.user_id=u.id
                        AND n.type='LEARNING_REMINDER' AND n.reminder_date=?
                )
            """, day, day);
    }

    public boolean markLearningReminderSent(long studentId, LocalDate day) {
        return db.update("""
            INSERT IGNORE INTO notification(user_id,type,title,content,reminder_date)
            VALUES(?,'LEARNING_REMINDER','Nhắc học hôm nay',
                'Hôm nay bạn chưa có hoạt động học được ghi nhận. Hãy học tiếng Nhật để duy trì chuỗi ngày học nhé!',?)
            """, studentId, day) == 1;
    }

    public void saveCompletedSession(long studentId, String type, String referenceColumn,
            long referenceId, LocalDateTime time) {
        String key = type + ":" + referenceId + ":" + time.toLocalDate();
        db.update("""
            INSERT INTO study_session(user_id,activity_key,activity_type,%s,study_date,
                started_at,ended_at,completed_at,is_qualified,status)
            VALUES (?,?,?,?,?,?,?,?,TRUE,'COMPLETED')
            ON DUPLICATE KEY UPDATE activity_key=activity_key
            """.formatted(referenceColumn), studentId, key, type, referenceId,
            time.toLocalDate(), time, time, time);
    }

    public void saveCompletedStandaloneSession(long studentId, String type, String activityKey, LocalDateTime time) {
        String key = type + ":" + activityKey + ":" + time.toLocalDate();
        db.update("""
            INSERT INTO study_session(user_id,activity_key,activity_type,section_type,study_date,
                started_at,ended_at,completed_at,is_qualified,status)
            VALUES (?,?,?, ?,?,?,?,?,TRUE,'COMPLETED')
            ON DUPLICATE KEY UPDATE activity_key=activity_key
            """, studentId, key, type, type, time.toLocalDate(), time, time, time);
    }

    public void updateStreak(long studentId, int current, int longest, LocalDate studyDate) {
        db.update("""
            UPDATE user_account
            SET current_streak=?, longest_streak=GREATEST(longest_streak,?),
                last_study_date=GREATEST(COALESCE(last_study_date,?),?)
            WHERE id=?
            """, current, longest, studyDate, studyDate, studentId);
    }

    // Timing is recorded separately so it does not change learning-day eligibility.
    public void saveActivityDuration(long studentId, String activityKey, LocalDateTime completed, long seconds) {
        db.update("""
            INSERT INTO study_session(user_id,activity_key,activity_type,study_date,
                started_at,ended_at,completed_at,active_seconds,is_qualified,status)
            VALUES (?,?,'LEARNING_DURATION',?,?,?,?,?,FALSE,'COMPLETED')
            ON DUPLICATE KEY UPDATE activity_key=activity_key
            """, studentId, activityKey, completed.toLocalDate(),
            completed.minusSeconds(seconds), completed, completed, seconds);
    }

    public int findLongest(long studentId) {
        return db.queryForObject("SELECT longest_streak FROM user_account WHERE id=?", Integer.class, studentId);
    }

    public List<LeaderboardEntry> findStreakLeaderboard(LocalDate today) {
        return db.query("""
            SELECT u.id, COALESCE(NULLIF(u.full_name,''), u.email) AS full_name, u.avatar_url,
                CASE WHEN u.last_study_date=? OR u.last_study_date=? THEN u.current_streak ELSE 0 END AS current_streak,
                COUNT(DISTINCT CASE WHEN s.status='COMPLETED' AND s.is_qualified=TRUE
                    AND s.completed_at IS NOT NULL THEN s.study_date END) AS total_learning_days,
                COALESCE(SUM(CASE WHEN s.status='COMPLETED' AND s.completed_at IS NOT NULL
                    AND (s.is_qualified=TRUE OR s.activity_type='LEARNING_DURATION') THEN
                        COALESCE(NULLIF(s.active_seconds,0), t.time_spent_sec, p.time_spent_sec, 0)
                    ELSE 0 END),0) AS active_seconds
            FROM user_account u
            JOIN role r ON r.id=u.role_id
            LEFT JOIN study_session s ON s.user_id=u.id
            LEFT JOIN test_attempt t ON t.id=s.test_attempt_id AND t.user_id=s.user_id
            LEFT JOIN practice_attempt p ON p.id=s.practice_attempt_id AND p.user_id=s.user_id
            WHERE u.status='ACTIVE' AND r.code='STUDENT'
            GROUP BY u.id, u.full_name, u.email, u.avatar_url, u.current_streak, u.last_study_date
            ORDER BY u.current_streak DESC, total_learning_days DESC, active_seconds DESC, full_name ASC, u.id ASC
            """, (rs, row) -> new LeaderboardEntry(rs.getLong("id"), rs.getString("full_name"),
                rs.getString("avatar_url"), rs.getInt("current_streak"), rs.getInt("total_learning_days"),
                rs.getLong("active_seconds")), today, today.minusDays(1));
    }
}
