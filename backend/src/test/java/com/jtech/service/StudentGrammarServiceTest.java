package com.jtech.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jtech.dto.response.StudentGrammarResponse;
import com.jtech.entity.User;
import com.jtech.repository.LearningProgressRepository.ContentType;
import com.jtech.repository.StudentGrammarQueryRepository;
import com.jtech.repository.StudentGrammarQueryRepository.AttemptRow;
import com.jtech.repository.StudentGrammarQueryRepository.LessonRow;
import com.jtech.repository.StudentGrammarQueryRepository.QuestionRow;
import com.jtech.repository.StudentGrammarQueryRepository.SectionProgress;
import com.jtech.repository.StudentGrammarQueryRepository.TestRow;
import com.jtech.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Bài tập, Mini test và kết quả Mini test Ngữ pháp của học viên (StudentGrammarService).
 * Tên test SGxx_UTCIDnn khớp sheet trong Report5_Unit Test.xlsx.
 * Dữ liệu: Nhật 1 > Chương 1 > Ngữ pháp bài 1 "Câu khẳng định danh từ" (điểm ngữ pháp "N1 は N2 です。"),
 * Mini test Ngữ pháp bài 1: 10 câu, 15 phút, điểm đạt 70 (trong giới hạn BR77, BR78).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StudentGrammarServiceTest {

    private static final String EMAIL = "hocvien@gmail.com";
    private static final long STUDENT = 2L;
    private static final long LESSON = 12L;          // Ngữ pháp bài 1
    private static final long GRAMMAR = 20L;         // N1 は N2 です。
    private static final long TEST = 30L;            // Mini test Ngữ pháp bài 1
    private static final long ATTEMPT = 500L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 9, 20, 0);
    private static final BigDecimal PASS = new BigDecimal("70.00");

    private static final String MCQ_DATA =
            "{\"options\":{\"A\":\"は\",\"B\":\"が\",\"C\":\"を\",\"D\":\"に\"},\"correctAnswer\":\"A\"}";
    private static final String MATCH_DATA = "{\"matches\":{\"わたし\":\"tôi\",\"がくせい\":\"học sinh\"}}";
    private static final String EXPLAIN = "は đánh dấu chủ đề của câu: N1 は N2 です。";

    @Mock private StudentGrammarQueryRepository queries;
    @Mock private UserRepository users;
    @Mock private LearningActivityService activity;

    private final ObjectMapper json = new ObjectMapper();
    private StudentGrammarService service;

    private static QuestionRow mcq(long id) {
        return new QuestionRow(id, "MCQ", "わたし（　）がくせいです。", EXPLAIN, MCQ_DATA, "N1 は N2 です。");
    }

    private static List<QuestionRow> questions(long from, int count) {
        return LongStream.range(from, from + count).mapToObj(StudentGrammarServiceTest::mcq).toList();
    }

    private static final List<QuestionRow> EXERCISE_8 = questions(101, 8);
    private static final List<QuestionRow> TEST_10 = questions(201, 10);
    private static final List<Long> TEST_IDS = TEST_10.stream().map(QuestionRow::id).toList();

    /** Trả lời n câu đầu đúng (A), các câu còn lại sai (B). */
    private static Map<String, String> answers(List<Long> ids, int correct) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < ids.size(); i++) m.put(ids.get(i).toString(), i < correct ? "A" : "B");
        return m;
    }

    private String snapshot(Map<String, String> answers) throws Exception {
        return json.writeValueAsString(new StudentGrammarService.Snapshot(TEST_IDS, answers));
    }

    private AttemptRow inProgress(long id, int no, LocalDateTime deadline, Map<String, String> saved) throws Exception {
        return new AttemptRow(id, TEST, STUDENT, no, "IN_PROGRESS", snapshot(saved), deadline.minusMinutes(15),
                deadline, null, null, 0, 10, null, 0);
    }

    private AttemptRow submitted(int correct) throws Exception {
        BigDecimal score = BigDecimal.valueOf(correct * 10L).setScale(2);
        return new AttemptRow(ATTEMPT, TEST, STUDENT, 1, "SUBMITTED", snapshot(answers(TEST_IDS, correct)),
                NOW.minusMinutes(10), NOW.plusMinutes(5), NOW, score, correct, 10,
                score.compareTo(PASS) >= 0, 600);
    }

    @BeforeEach
    void setUp() {
        service = new StudentGrammarService(queries, users, json, activity) {
            @Override
            LocalDateTime now() {
                return NOW;
            }
        };
        User student = new User();
        student.setUserId(STUDENT);
        student.setEmail(EMAIL);
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(student));
        when(queries.publishedGrammarLesson(LESSON)).thenReturn(Optional.of(new LessonRow(LESSON, 1L, 1,
                "Chương 1: はじめまして", "Nhật 1", 1, "Câu khẳng định danh từ", "Bài 1")));
        when(queries.grammars(LESSON)).thenReturn(List.of(new StudentGrammarResponse.GrammarPoint(GRAMMAR,
                "N1 は N2 です。", "N1 là N2", "Câu khẳng định danh từ", "わたしは がくせいです。",
                "Tôi là học sinh.", null, null)));
        when(queries.miniTest(TEST)).thenReturn(Optional.of(
                new TestRow(TEST, LESSON, "Mini test Ngữ pháp bài 1", 15, PASS)));
        when(queries.isPublished(TEST)).thenReturn(true);
        when(queries.testQuestions(TEST)).thenReturn(TEST_10);
        when(queries.questionsByIds(anyCollection())).thenAnswer(inv -> {
            java.util.Collection<Long> ids = inv.getArgument(0);
            return TEST_10.stream().filter(q -> ids.contains(q.id())).toList();
        });
    }

    private static void assertError(HttpStatus status, String message, Runnable action) {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, action::run);
        assertEquals(status, ex.getStatusCode());
        assertEquals(message, ex.getReason());
    }

    private static void assertScore(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), "điểm " + actual);
    }

    // ===== SG-03 checkGrammarExercise =====
    private static final List<Long> ISSUED = List.of(101L, 102L, 103L, 104L, 105L);

    @Test
    void SG01_UTCID01_checkExercise_lanDauDung4Tren5_diem80HoanThanh() {
        when(queries.exerciseQuestions(LESSON)).thenReturn(EXERCISE_8);
        when(queries.sectionProgress(STUDENT, LESSON)).thenReturn(new SectionProgress(false, null),
                new SectionProgress(true, new BigDecimal("80.00")));

        StudentGrammarResponse.ExerciseResult r = service.checkExercise(LESSON, ISSUED, answers(ISSUED, 4), EMAIL);

        assertEquals(4, r.correctCount());
        assertScore("80", r.score());
        assertTrue(r.lessonCompleted());
        assertTrue(r.firstCompletion());
        verify(queries).saveExerciseProgress(eq(STUDENT), eq(LESSON), argThat(s -> s.compareTo(new BigDecimal("80")) == 0), eq(NOW));
        verify(activity).recordContentCompletion(STUDENT, ContentType.GRAMMAR, GRAMMAR);
    }

    @Test
    void SG01_UTCID02_checkExercise_nopLaiDung3Tren5_diemCaoNhatVan80() {
        when(queries.exerciseQuestions(LESSON)).thenReturn(EXERCISE_8);
        when(queries.sectionProgress(STUDENT, LESSON)).thenReturn(new SectionProgress(true, new BigDecimal("80.00")));

        StudentGrammarResponse.ExerciseResult r = service.checkExercise(LESSON, ISSUED, answers(ISSUED, 3), EMAIL);

        assertScore("60", r.score());
        assertScore("80", r.bestScore());
        assertFalse(r.firstCompletion());
        verify(activity, never()).recordContentCompletion(anyLong(), any(), anyLong());
    }

    @Test
    void SG01_UTCID03_checkExercise_mot1CauDaLuuTru_baoLoiKhongCham() {
        // Câu 105 đã được phát nhưng Moderator chuyển sang Lưu trữ nên không còn trong câu bài tập của bài.
        when(queries.exerciseQuestions(LESSON)).thenReturn(EXERCISE_8.stream().filter(q -> q.id() != 105L).toList());

        assertError(HttpStatus.BAD_REQUEST, "Câu trả lời không thuộc bài này.",
                () -> service.checkExercise(LESSON, ISSUED, answers(ISSUED, 5), EMAIL));
        verify(queries, never()).saveExerciseProgress(anyLong(), anyLong(), any(), any());
    }

    @Test
    void SG01_UTCID04_checkExercise_baiKhongConCauNao_baoLoi() {
        when(queries.exerciseQuestions(LESSON)).thenReturn(List.of());
        List<Long> issued = List.of(101L, 102L, 103L);

        assertError(HttpStatus.NOT_FOUND, "Bài học chưa có câu luyện tập.",
                () -> service.checkExercise(LESSON, issued, answers(issued, 3), EMAIL));
        verify(queries, never()).saveExerciseProgress(anyLong(), anyLong(), any(), any());
    }

    // ===== SG-04 startGrammarMiniTest =====
    @Test
    void SG02_UTCID05_start_lanDau_taoLuot1Con15Phut() throws Exception {
        when(queries.attempts(TEST, STUDENT)).thenReturn(List.of());
        when(queries.nextAttemptNo(TEST, STUDENT)).thenReturn(1);
        when(queries.insertAttempt(anyLong(), anyLong(), anyInt(), anyInt(), anyString(), any(), any())).thenReturn(ATTEMPT);
        when(queries.attempt(ATTEMPT)).thenReturn(Optional.of(inProgress(ATTEMPT, 1, NOW.plusMinutes(15), Map.of())));

        StudentGrammarResponse.Attempt a = service.start(TEST, EMAIL);

        assertEquals(1, a.attemptNo());
        assertEquals(10, a.questions().size());
        assertEquals(15 * 60, a.remainingSeconds());
        verify(queries).insertAttempt(eq(TEST), eq(STUDENT), eq(1), eq(10), anyString(), eq(NOW), eq(NOW.plusMinutes(15)));
    }

    @Test
    void SG02_UTCID06_start_dangLamDoCon10Phut_moLaiGiuDapAn() throws Exception {
        when(queries.attempts(TEST, STUDENT)).thenReturn(List.of(
                inProgress(ATTEMPT, 1, NOW.plusMinutes(10), Map.of("201", "A"))));

        StudentGrammarResponse.Attempt a = service.start(TEST, EMAIL);

        assertEquals(ATTEMPT, a.id());
        assertEquals(10 * 60, a.remainingSeconds());
        assertEquals("A", a.answers().get("201"));
        verify(queries, never()).insertAttempt(anyLong(), anyLong(), anyInt(), anyInt(), anyString(), any(), any());
    }

    @Test
    void SG02_UTCID07_start_luotCuHetGio_tuNopVaTaoLuot2() throws Exception {
        AttemptRow old = inProgress(ATTEMPT, 1, NOW.minusMinutes(1), Map.of("201", "A"));
        when(queries.attempts(TEST, STUDENT)).thenReturn(List.of(old));
        when(queries.nextAttemptNo(TEST, STUDENT)).thenReturn(2);
        when(queries.insertAttempt(anyLong(), anyLong(), anyInt(), anyInt(), anyString(), any(), any())).thenReturn(501L);
        when(queries.attempt(501L)).thenReturn(Optional.of(inProgress(501L, 2, NOW.plusMinutes(15), Map.of())));

        StudentGrammarResponse.Attempt a = service.start(TEST, EMAIL);

        verify(queries).finish(eq(ATTEMPT), eq("AUTO_SUBMITTED"), anyString(), eq(1),
                argThat(s -> s.compareTo(new BigDecimal("10")) == 0), eq(false), eq(NOW));
        assertEquals(2, a.attemptNo());
        assertEquals(501L, a.id());
    }

    @Test
    void SG02_UTCID08_start_miniTestNhap_baoLoi() {
        when(queries.isPublished(TEST)).thenReturn(false);

        assertError(HttpStatus.NOT_FOUND, "Bài học chưa có mini test được xuất bản.", () -> service.start(TEST, EMAIL));
    }

    @Test
    void SG02_UTCID09_start_miniTestChuaCoCau_baoLoi() {
        when(queries.attempts(TEST, STUDENT)).thenReturn(List.of());
        when(queries.testQuestions(TEST)).thenReturn(List.of());

        assertError(HttpStatus.CONFLICT, "Mini test chưa có câu hỏi.", () -> service.start(TEST, EMAIL));
    }

    // ===== SG-06 submitGrammarMiniTest =====
    @Test
    void SG03_UTCID10_submit_dung8Tren10_diem80Dat() throws Exception {
        when(queries.attempt(ATTEMPT)).thenReturn(
                Optional.of(inProgress(ATTEMPT, 1, NOW.plusMinutes(5), Map.of())), Optional.of(submitted(8)));

        StudentGrammarResponse.AttemptResult r = service.submit(ATTEMPT, answers(TEST_IDS, 8), EMAIL);

        verify(queries).finish(eq(ATTEMPT), eq("SUBMITTED"), anyString(), eq(8),
                argThat(s -> s.compareTo(new BigDecimal("80")) == 0), eq(true), eq(NOW));
        assertScore("80", r.score());
        assertTrue(r.passed());
        assertEquals(10, r.results().size());
        assertEquals(EXPLAIN, r.results().get(0).explanation());
    }

    @Test
    void SG03_UTCID11_submit_dung6Tren10_diem60ChuaDat() throws Exception {
        when(queries.attempt(ATTEMPT)).thenReturn(
                Optional.of(inProgress(ATTEMPT, 1, NOW.plusMinutes(5), Map.of())), Optional.of(submitted(6)));

        StudentGrammarResponse.AttemptResult r = service.submit(ATTEMPT, answers(TEST_IDS, 6), EMAIL);

        verify(queries).finish(eq(ATTEMPT), eq("SUBMITTED"), anyString(), eq(6),
                argThat(s -> s.compareTo(new BigDecimal("60")) == 0), eq(false), eq(NOW));
        assertScore("60", r.score());
        assertFalse(r.passed());
    }

    @Test
    void SG03_UTCID12_submit_treHon30Giay_chamTheoDapAnDaLuu() throws Exception {
        when(queries.attempt(ATTEMPT)).thenReturn(
                Optional.of(inProgress(ATTEMPT, 1, NOW.minusSeconds(31), Map.of("201", "A"))),
                Optional.of(submitted(1)));

        service.submit(ATTEMPT, answers(TEST_IDS, 10), EMAIL);

        // Đáp án gửi lúc nộp (đúng cả 10) bị bỏ qua, chỉ chấm 1 câu đã lưu tạm.
        verify(queries).finish(eq(ATTEMPT), eq("AUTO_SUBMITTED"), anyString(), eq(1),
                argThat(s -> s.compareTo(new BigDecimal("10")) == 0), eq(false), eq(NOW));
    }

    @Test
    void SG03_UTCID13_submit_nopLaiLuotDaNop_traKetQuaCu() throws Exception {
        when(queries.attempt(ATTEMPT)).thenReturn(Optional.of(submitted(8)));

        StudentGrammarResponse.AttemptResult r = service.submit(ATTEMPT, answers(TEST_IDS, 2), EMAIL);

        assertScore("80", r.score());
        assertTrue(r.passed());
        verify(queries, never()).finish(anyLong(), anyString(), anyString(), anyInt(), any(), anyBoolean(), any());
    }

}
