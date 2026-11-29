package com.jtech.controller;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Trang chủ Admin: phần số liệu chưa có API riêng (người dùng mới trong tháng, phản hồi hệ thống chờ xử lý,
 * nhật ký gần đây). Số người dùng theo trạng thái, biểu đồ tăng trưởng và danh sách chờ duyệt dùng API có sẵn
 * (/admin/stats/dashboard, /admin/users/pending). Chỉ đọc, không đổi DB.
 */
@RestController
@RequestMapping("/admin/home")
@PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ADMIN')")
public class AdminHomeController {

    public record FeedbackItem(long id, String title, String status, String fullName, String email,
                               LocalDateTime createdAt) {
    }

    public record LogItem(long id, String action, String level, String fullName, LocalDateTime createdAt) {
    }

    public record AdminHome(int newUsersThisMonth, int pendingFeedback, List<FeedbackItem> newFeedback,
                            List<LogItem> recentLogs) {
    }

    private final JdbcTemplate jdbc;

    public AdminHomeController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public AdminHome home() {
        Integer newUsers = jdbc.queryForObject("""
                SELECT COUNT(*) FROM user_account
                WHERE created_at >= DATE_FORMAT(CURRENT_DATE, '%Y-%m-01')
                """, Integer.class);
        // Phản hồi Admin xử lý: loại TECHNICAL (lỗi kỹ thuật / góp ý hệ thống), giống màn Phản hồi của Admin
        Integer pendingFeedback = jdbc.queryForObject(
                "SELECT COUNT(*) FROM feedback WHERE feedback_type = 'TECHNICAL' AND status = 'PENDING'", Integer.class);
        List<FeedbackItem> feedback = jdbc.query("""
                SELECT f.id, f.title, f.status, u.full_name, u.email, f.created_at
                FROM feedback f JOIN user_account u ON u.id = f.user_id
                WHERE f.feedback_type = 'TECHNICAL' AND f.status IN ('PENDING', 'IN_PROGRESS')
                ORDER BY f.created_at DESC, f.id DESC
                LIMIT 3
                """, (rs, row) -> new FeedbackItem(rs.getLong("id"), rs.getString("title"), rs.getString("status"),
                rs.getString("full_name"), rs.getString("email"), rs.getObject("created_at", LocalDateTime.class)));
        List<LogItem> logs = jdbc.query("""
                SELECT a.id, a.action, a.level, u.full_name, a.created_at
                FROM audit_log a LEFT JOIN user_account u ON u.id = a.user_id
                ORDER BY a.created_at DESC, a.id DESC
                LIMIT 3
                """, (rs, row) -> new LogItem(rs.getLong("id"), rs.getString("action"), rs.getString("level"),
                rs.getString("full_name"), rs.getObject("created_at", LocalDateTime.class)));
        return new AdminHome(newUsers == null ? 0 : newUsers, pendingFeedback == null ? 0 : pendingFeedback,
                feedback, logs);
    }
}
