package com.jtech.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.math.BigDecimal;
import java.security.Principal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/**
 * Tiến độ ở Trang chủ và Kết quả bài kiểm tra của học viên (StudentTestProgressController).
 * Tên test PGxx_UTCIDnn khớp sheet trong Report5_Unit Test.xlsx.
 * Dữ liệu: khóa Nhật 1 > Chương 1 > Ngữ pháp bài 1 và Mini test Ngữ pháp bài 1 (10 câu, 15 phút, điểm đạt 70).
 * Controller đọc DB bằng câu SQL; test thay JdbcTemplate bằng bản giả trả về các dòng dữ liệu đã chuẩn bị,
 * nên chỉ kiểm phần Java (đọc kết quả, tham số gửi đi, ghi lần mở bài), không kiểm câu SQL.
 */
class StudentTestProgressControllerTest {

    private static final String EMAIL = "hocvien@gmail.com";
    private static final long STUDENT = 2L;
    private static final long NHAT_1 = 1L;
    private static final long CHUONG_1 = 1L;
    private static final long NGU_PHAP_BAI_1 = 12L;
    private static final long MINI_TEST_NGU_PHAP_BAI_1 = 30L;
    private static final Principal HOC_VIEN = () -> EMAIL;

    /** JdbcTemplate giả: trả dòng theo câu SQL và ghi lại mọi lệnh đã chạy. */
    static class FakeJdbc extends JdbcTemplate {
        Function<String, List<Map<String, Object>>> rows = sql -> List.of();
        List<Long> users = List.of(STUDENT);
        final List<Object[]> queryArgs = new ArrayList<>();
        final List<String> querySql = new ArrayList<>();
        final List<String> updateSql = new ArrayList<>();
        final List<Object[]> updateArgs = new ArrayList<>();

        @Override
        public <T> List<T> query(String sql, RowMapper<T> mapper, Object... args) {
            querySql.add(sql);
            queryArgs.add(args);
            List<T> out = new ArrayList<>();
            int i = 0;
            for (Map<String, Object> row : rows.apply(sql)) {
                try {
                    out.add(mapper.mapRow(rs(row), i++));
                } catch (SQLException e) {
                    throw new IllegalStateException(e);
                }
            }
            return out;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> List<T> queryForList(String sql, Class<T> type, Object... args) {
            return (List<T>) users;
        }

        @Override
        public int update(String sql, Object... args) {
            updateSql.add(sql);
            updateArgs.add(args);
            return 1;
        }
    }

    /** ResultSet giả đọc từ Map (theo tên cột, hoặc theo thứ tự cột 1, 2...). */
    private static ResultSet rs(Map<String, Object> row) {
        List<Object> ordered = new ArrayList<>(row.values());
        return mock(ResultSet.class, invocation -> {
            if (invocation.getArguments().length == 0) return null;
            Object key = invocation.getArgument(0);
            Object v = key instanceof Integer index ? ordered.get(index - 1) : row.get((String) key);
            return switch (invocation.getMethod().getName()) {
                case "getLong" -> v == null ? 0L : ((Number) v).longValue();
                case "getInt" -> v == null ? 0 : ((Number) v).intValue();
                case "getBoolean" -> v instanceof Boolean b ? b : v != null && ((Number) v).intValue() != 0;
                case "getString" -> v == null ? null : v.toString();
                case "getBigDecimal" -> (BigDecimal) v;
                default -> v; // getObject
            };
        });
    }

    private static Map<String, Object> row(Object... kv) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private FakeJdbc jdbc;
    private StudentTestProgressController controller;

    @BeforeEach
    void setUp() {
        jdbc = new FakeJdbc();
        controller = new StudentTestProgressController(jdbc);
    }

    private static Map<String, Object> status(boolean attempted, boolean passed) {
        return row("id", MINI_TEST_NGU_PHAP_BAI_1, "test_type", "MINI_TEST", "lesson_id", NGU_PHAP_BAI_1,
                "chapter_id", CHUONG_1, "skill", "GRAMMAR", "attempted", attempted, "passed", passed);
    }

    // ===== PG-01 getTestStatuses =====
    @Test
    void PG01_UTCID01_tests_chuaLamBaiNao_hienChuaLam() {
        jdbc.rows = sql -> List.of(status(false, false));

        List<StudentTestProgressController.TestStatus> result = controller.tests(NHAT_1, HOC_VIEN);

        assertEquals(1, result.size());
        StudentTestProgressController.TestStatus t = result.get(0);
        assertEquals("MINI_TEST", t.testType());
        assertEquals(NGU_PHAP_BAI_1, t.lessonId());
        assertFalse(t.attempted());
        assertFalse(t.passed());
        assertArrayEquals(new Object[]{EMAIL, EMAIL, NHAT_1}, jdbc.queryArgs.get(0));
    }

    @Test
    void PG01_UTCID02_tests_daNopChuaDat_hienDaLamChuaDat() {
        jdbc.rows = sql -> List.of(status(true, false));

        StudentTestProgressController.TestStatus t = controller.tests(NHAT_1, HOC_VIEN).get(0);

        assertTrue(t.attempted());
        assertFalse(t.passed());
    }

    @Test
    void PG01_UTCID03_tests_lanHaiDat_hienDaDat() {
        jdbc.rows = sql -> List.of(status(true, true));

        StudentTestProgressController.TestStatus t = controller.tests(NHAT_1, HOC_VIEN).get(0);

        assertTrue(t.attempted());
        assertTrue(t.passed());
    }

    // ===== PG-02 getTestResults =====
    private static Map<String, Object> result(int attempts, BigDecimal best, int passed, LocalDateTime last) {
        return row("id", MINI_TEST_NGU_PHAP_BAI_1, "test_type", "MINI_TEST", "skill", "GRAMMAR",
                "title", "Mini test Ngữ pháp bài 1", "passing_score", new BigDecimal("70.00"), "duration_minutes", 15,
                "chapter_id", CHUONG_1, "chapter_no", 1, "chapter_title", "Chương 1: はじめまして",
                "lesson_id", NGU_PHAP_BAI_1, "lesson_no", 1, "lesson_title", "Câu khẳng định danh từ",
                "lesson_skill", "GRAMMAR", "attempts", attempts, "best_score", best, "passed", passed,
                "last_submitted_at", last);
    }

    @Test
    void PG02_UTCID04_results_chuaLamBaiNao_soLan0ChuaCoDiem() {
        jdbc.rows = sql -> List.of(result(0, null, 0, null));

        List<StudentTestProgressController.TestResult> list = controller.results(NHAT_1, HOC_VIEN);

        assertEquals(1, list.size());
        StudentTestProgressController.TestResult r = list.get(0);
        assertEquals("Mini test Ngữ pháp bài 1", r.title());
        assertEquals(15, r.durationMinutes());
        assertEquals(0, r.attempts());
        assertNull(r.bestScore());
        assertFalse(r.passed());
        assertNull(r.lastSubmittedAt());
        assertArrayEquals(new Object[]{EMAIL, NHAT_1}, jdbc.queryArgs.get(0));
    }

    @Test
    void PG02_UTCID05_results_lamHaiLan60Va80_diemCaoNhat80Dat() {
        LocalDateTime last = LocalDateTime.of(2026, 12, 9, 20, 30);
        jdbc.rows = sql -> List.of(result(2, new BigDecimal("80.00"), 1, last));

        StudentTestProgressController.TestResult r = controller.results(NHAT_1, HOC_VIEN).get(0);

        assertEquals(2, r.attempts());
        assertEquals(0, new BigDecimal("80").compareTo(r.bestScore()));
        assertTrue(r.passed());
        assertEquals(last, r.lastSubmittedAt());
        assertEquals("Câu khẳng định danh từ", r.lessonTitle());
    }
}
