package com.jtech.controller;

import java.security.Principal;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Trang chủ Moderator: số liệu nội dung, việc cần làm, bài kiểm tra gần đây và lớp phụ trách.
 * Chỉ đọc các bảng có sẵn, không đổi DB. Bài kiểm tra tính giống màn Quản lý bài kiểm tra
 * (test_type MINI_TEST / CHAPTER_TEST, bỏ ARCHIVED).
 */
@RestController
@RequestMapping("/moderator/home")
@PreAuthorize("hasAnyAuthority('ROLE_MODERATOR', 'MODERATOR')")
public class ModeratorHomeController {

    public record Counts(int courses, int chapters, int lessons, int questions, int publishedTests, int draftTests,
                         int weeklyAttempts, Integer weeklyPassRate) {
    }

    public record FeedbackTodo(int count, String oldestTitle, LocalDateTime oldestAt) {
    }

    public record DraftTest(long id, String title) {
    }

    public record ChapterTodo(long courseId, String courseName, long chapterId, int chapterNo, String chapterTitle,
                              int unpublishedLessons, String lessonTitles) {
    }

    public record RecentTest(long id, String title, String testType, String status, int attempts,
                             Integer passRate, LocalDateTime changedAt) {
    }

    public record MyClass(long id, String code, String description, int studentCount) {
    }

    public record ModeratorHome(Counts counts, FeedbackTodo feedback, List<DraftTest> draftTests,
                                List<ChapterTodo> chapters, List<RecentTest> recentTests, List<MyClass> classes) {
    }

    private static final String TESTS = "t.test_type IN ('MINI_TEST', 'CHAPTER_TEST') AND t.status <> 'ARCHIVED'";

    private final JdbcTemplate jdbc;

    public ModeratorHomeController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public ModeratorHome home(Principal principal) {
        Counts counts = jdbc.queryForObject("""
                SELECT
                  (SELECT COUNT(*) FROM course c WHERE c.deleted_at IS NULL AND c.status <> 'ARCHIVED') AS courses,
                  (SELECT COUNT(*) FROM chapter ch JOIN course c ON c.id = ch.course_id
                     WHERE c.deleted_at IS NULL AND ch.status <> 'ARCHIVED') AS chapters,
                  (SELECT COUNT(*) FROM lesson l JOIN chapter ch ON ch.id = l.chapter_id JOIN course c ON c.id = ch.course_id
                     WHERE c.deleted_at IS NULL AND l.status <> 'ARCHIVED') AS lessons,
                  (SELECT COUNT(*) FROM question q WHERE q.status = 'ACTIVE'
                     AND q.skill IN ('VOCABULARY', 'KANJI', 'GRAMMAR')) AS questions,
                  (SELECT COUNT(*) FROM test t WHERE %1$s AND t.status = 'PUBLISHED') AS published_tests,
                  (SELECT COUNT(*) FROM test t WHERE %1$s AND t.status = 'DRAFT') AS draft_tests,
                  (SELECT COUNT(*) FROM test_attempt a JOIN test t ON t.id = a.test_id WHERE %1$s
                     AND a.status IN ('SUBMITTED', 'AUTO_SUBMITTED')
                     AND a.submitted_at >= CURRENT_DATE - INTERVAL 6 DAY) AS weekly_attempts,
                  (SELECT ROUND(100 * AVG(a.is_passed = TRUE)) FROM test_attempt a JOIN test t ON t.id = a.test_id
                     WHERE %1$s AND a.status IN ('SUBMITTED', 'AUTO_SUBMITTED')
                     AND a.submitted_at >= CURRENT_DATE - INTERVAL 6 DAY) AS weekly_pass_rate
                """.formatted(TESTS), (rs, row) -> new Counts(rs.getInt("courses"), rs.getInt("chapters"),
                rs.getInt("lessons"), rs.getInt("questions"), rs.getInt("published_tests"), rs.getInt("draft_tests"),
                rs.getInt("weekly_attempts"),
                rs.getObject("weekly_pass_rate") == null ? null : rs.getInt("weekly_pass_rate")));

        // Phản hồi Moderator xử lý: loại CONTENT (nội dung học), giống màn Phản hồi nội dung học
        FeedbackTodo feedback = jdbc.queryForObject("""
                SELECT COUNT(*) AS cnt,
                  (SELECT f2.title FROM feedback f2 WHERE f2.feedback_type = 'CONTENT' AND f2.status = 'PENDING'
                     ORDER BY f2.created_at, f2.id LIMIT 1) AS oldest_title,
                  MIN(f.created_at) AS oldest_at
                FROM feedback f WHERE f.feedback_type = 'CONTENT' AND f.status = 'PENDING'
                """, (rs, row) -> new FeedbackTodo(rs.getInt("cnt"), rs.getString("oldest_title"),
                rs.getObject("oldest_at", LocalDateTime.class)));

        List<DraftTest> drafts = jdbc.query("""
                SELECT t.id, t.title FROM test t WHERE %s AND t.status = 'DRAFT'
                ORDER BY COALESCE(t.updated_at, t.created_at) DESC, t.id DESC LIMIT 3
                """.formatted(TESTS), (rs, row) -> new DraftTest(rs.getLong("id"), rs.getString("title")));

        // Chương đang xuất bản nhưng còn bài chưa xuất bản (DRAFT / HIDDEN)
        List<ChapterTodo> chapters = jdbc.query("""
                SELECT c.id AS course_id, c.name AS course_name, ch.id AS chapter_id, ch.chapter_no, ch.title,
                  COUNT(*) AS cnt,
                  SUBSTRING_INDEX(GROUP_CONCAT(l.title ORDER BY l.display_order, l.lesson_no, l.id SEPARATOR ', '), ', ', 3) AS titles
                FROM lesson l
                JOIN chapter ch ON ch.id = l.chapter_id
                JOIN course c ON c.id = ch.course_id
                WHERE c.deleted_at IS NULL AND ch.status = 'PUBLISHED' AND l.status IN ('DRAFT', 'HIDDEN')
                GROUP BY c.id, c.name, ch.id, ch.chapter_no, ch.title, ch.display_order
                ORDER BY ch.display_order, ch.chapter_no
                LIMIT 2
                """, (rs, row) -> new ChapterTodo(rs.getLong("course_id"), rs.getString("course_name"),
                rs.getLong("chapter_id"), rs.getInt("chapter_no"), rs.getString("title"), rs.getInt("cnt"),
                rs.getString("titles")));

        List<RecentTest> recent = jdbc.query("""
                SELECT t.id, t.title, t.test_type, t.status,
                  (SELECT COUNT(*) FROM test_attempt a WHERE a.test_id = t.id
                     AND a.status IN ('SUBMITTED', 'AUTO_SUBMITTED')) AS attempts,
                  (SELECT ROUND(100 * AVG(a.is_passed = TRUE)) FROM test_attempt a WHERE a.test_id = t.id
                     AND a.status IN ('SUBMITTED', 'AUTO_SUBMITTED')) AS pass_rate,
                  COALESCE(t.updated_at, t.created_at) AS changed_at
                FROM test t WHERE %s
                ORDER BY changed_at DESC, t.id DESC LIMIT 3
                """.formatted(TESTS), (rs, row) -> new RecentTest(rs.getLong("id"), rs.getString("title"),
                rs.getString("test_type"), rs.getString("status"), rs.getInt("attempts"),
                rs.getObject("pass_rate") == null ? null : rs.getInt("pass_rate"),
                rs.getObject("changed_at", LocalDateTime.class)));

        List<MyClass> classes = jdbc.query("""
                SELECT r.id, r.code, r.description,
                  (SELECT COUNT(*) FROM classroom_member m WHERE m.classroom_id = r.id) AS students
                FROM classroom r JOIN user_account u ON u.id = r.moderator_id
                WHERE u.email = ? AND r.status = 'ACTIVE'
                ORDER BY r.created_at DESC, r.id DESC LIMIT 3
                """, (rs, row) -> new MyClass(rs.getLong("id"), rs.getString("code"), rs.getString("description"),
                rs.getInt("students")), principal.getName());

        return new ModeratorHome(counts, feedback, drafts, chapters, recent, classes);
    }
}
