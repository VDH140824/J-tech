package com.jtech.service;
 
import com.jtech.dto.request.TestManagementRequest;
import com.jtech.dto.response.TestManagementResponse;
import com.jtech.entity.User;
import com.jtech.repository.TestManagementQueryRepository;
import com.jtech.repository.TestManagementQueryRepository.TestRow;
import com.jtech.repository.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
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
 
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
 
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
/**
 * Quản lý bài kiểm tra (Moderator) - 29 case chính, tên test = mã sheet + UTCID trong Report5_Unit Test.xlsx
 * (TM-01 createTest, TM-02 updateTest, TM-03 publishTest, TM-04 deleteTest, TM-05 validateTestLimits,
 * TM-06 unpublishTest; UTCID01 ... UTCID29 đánh số liên tục giống file Excel).
 */
class TestManagementServiceTest {
 
    private static final String EMAIL = "plinh6042@gmail.com";
    private static final BigDecimal PASS = new BigDecimal("70");
 
    @Mock private TestManagementQueryRepository queries;
    @Mock private UserRepository users;
 
    private TestManagementService service;
    private final List<TestManagementResponse.QuestionItem> bank = new ArrayList<>();
 
    @BeforeEach
    void setUp() {
        service = new TestManagementService(queries, users);
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(User.builder().userId(1L).email(EMAIL).build()));
        when(queries.lesson(10L)).thenReturn(Optional.of(new TestManagementQueryRepository.LessonInfo(10L, 1L, "VOCABULARY", "PUBLISHED")));
        when(queries.lesson(13L)).thenReturn(Optional.of(new TestManagementQueryRepository.LessonInfo(13L, 1L, "LISTENING", "PUBLISHED")));
        when(queries.chapterExists(1L)).thenReturn(true);
        when(queries.insert(any(TestRow.class), anyLong())).thenReturn(100L);
        when(queries.findTest(100L)).thenReturn(Optional.of(row(100L, "MINI_TEST", "VOCABULARY", "DRAFT")));
        when(queries.findSummary(anyLong())).thenAnswer(inv -> Optional.of(summary(inv.getArgument(0), 0)));
        when(queries.findQuestions(any())).thenAnswer(inv -> {
            Collection<Long> ids = inv.getArgument(0);
            return bank.stream().filter(q -> ids.contains(q.id())).toList();
        });
        bank.add(question(1L, "VOCABULARY", 10L, "ACTIVE", false, "PUBLISHED"));
        bank.add(question(2L, "VOCABULARY", 10L, "ACTIVE", false, "PUBLISHED"));
        bank.add(question(3L, "KANJI", 11L, "ACTIVE", false, "PUBLISHED"));
        bank.add(question(4L, "GRAMMAR", 12L, "ACTIVE", false, "PUBLISHED"));
        bank.add(question(5L, "VOCABULARY", 10L, "ACTIVE", true, "PUBLISHED"));   // câu luyện tập
        bank.add(question(6L, "VOCABULARY", 10L, "ARCHIVED", false, "PUBLISHED"));
        bank.add(question(7L, "VOCABULARY", 20L, "ACTIVE", false, "PUBLISHED"));  // bài học thuộc Nhật 2 · Chương 1
        for (long id = 8L; id <= 10L; id++) bank.add(question(id, "VOCABULARY", 10L, "ACTIVE", false, "PUBLISHED"));
    }
 
 
    private static TestManagementResponse.QuestionItem question(long id, String skill, long lessonId, String status,
            boolean exercise, String lessonStatus) {
        long chapter = lessonId == 20L ? 4L : 1L; // chapter 1 = Nhật 1 · Chương 1, chapter 4 = Nhật 2 · Chương 1
        return new TestManagementResponse.QuestionItem(id, skill, "MCQ", "EASY", status, exercise, "Câu " + id,
                "{}", lessonId, lessonTitle(lessonId), lessonStatus, chapter);
    }
 
    /** Bài đầu tiên (lesson_no = 1) của mỗi kỹ năng trong chương; lesson 20 là bài đầu tiên của Nhật 2 · Chương 1. */
    private static String lessonTitle(long lessonId) {
        return switch ((int) lessonId) {
            case 10 -> "Từ vựng bài 1";
            case 11 -> "Kanji bài 1";
            case 12 -> "Ngữ pháp bài 1";
            case 20 -> "Từ vựng bài 4";
            default -> "Bài " + lessonId;
        };
    }
 
    private static TestManagementResponse.Summary summary(long id, long attempts) {
        return new TestManagementResponse.Summary(id, "MINI_TEST", "VOCABULARY", "DRAFT", "Đề", 1L, "Nhật 1", 1L, 1,
                "Chương 1", 10L, "Từ vựng bài 1", 0, 10, PASS, attempts, LocalDateTime.now());
    }
 
    private static TestManagementRequest mini(List<Long> ids) {
        return new TestManagementRequest(TestManagementRequest.TestType.MINI_TEST, "VOCABULARY", 10L, null, "  Mini test Bài 1  ",
                " mô tả ", 10, PASS, ids);
    }
 
    private static TestManagementRequest chapter(List<Long> ids) {
        return new TestManagementRequest(TestManagementRequest.TestType.CHAPTER_TEST, null, null, 1L, "Test chương 1", null,
                30, PASS, ids);
    }
 
    private static TestRow row(long id, String type, String skill, String status) {
        return new TestRow(id, type, skill, "MINI_TEST".equals(type) ? 10L : null, "CHAPTER_TEST".equals(type) ? 1L : null,
                "Đề", null, 10, PASS, status);
    }
 
    private List<TestManagementResponse.QuestionItem> pick(long... ids) {
        List<TestManagementResponse.QuestionItem> out = new ArrayList<>();
        for (long id : ids) out.add(bank.stream().filter(q -> q.id() == id).findFirst().orElseThrow());
        return out;
    }
 
    private static HttpStatus status(ResponseStatusException ex) {
        return HttpStatus.valueOf(ex.getStatusCode().value());
    }
 
    private ResponseStatusException assertStatus(HttpStatus expected, Runnable action) {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, action::run);
        assertEquals(expected, status(ex));
        return ex;
    }
 
    @SuppressWarnings("unchecked")
    private List<TestManagementResponse.QuestionItem> savedQuestions() {
        ArgumentCaptor<List<TestManagementResponse.QuestionItem>> captor = ArgumentCaptor.forClass(List.class);
        verify(queries).replaceQuestions(anyLong(), captor.capture());
        return captor.getValue();
    }

    private TestManagementRequest miniReq(String skill, Long lessonId, Long chapterId, int minutes, List<Long> ids) {
        return new TestManagementRequest(TestManagementRequest.TestType.MINI_TEST, skill, lessonId, chapterId, "Đề", null,
                minutes, PASS, ids);
    }

    private static List<Long> range(int n) {
        List<Long> ids = new ArrayList<>();
        for (long id = 1000L; id < 1000L + n; id++) ids.add(id);
        return ids;
    }

    private void givenTest(long id, String type, String skill, String status, long attempts, long... questionIds) {
        when(queries.findTest(id)).thenReturn(Optional.of(row(id, type, skill, status)));
        when(queries.questionsOf(id)).thenReturn(pick(questionIds));
        when(queries.countAttempts(id)).thenReturn(attempts);
    }

    // ===================== TM-01 createTest =====================
    @Test
    void TM01_UTCID01_createMiniTest_savesDraftInSelectedOrder() {
        service.create(mini(List.of(2L, 1L)), EMAIL);

        ArgumentCaptor<TestRow> captor = ArgumentCaptor.forClass(TestRow.class);
        verify(queries).insert(captor.capture(), eq(1L));
        TestRow saved = captor.getValue();
        assertEquals("MINI_TEST", saved.testType());
        assertEquals("VOCABULARY", saved.skill());
        assertEquals(Long.valueOf(10L), saved.lessonId());
        assertNull(saved.chapterId());
        assertEquals("Mini test Bài 1", saved.title());
        assertEquals("mô tả", saved.description());
        assertEquals("DRAFT", saved.status());
        assertEquals(List.of(2L, 1L), savedQuestions().stream().map(TestManagementResponse.QuestionItem::id).toList());
    }

    @Test
    void TM01_UTCID02_createChapterTest_threeSkills() {
        service.create(chapter(List.of(1L, 3L, 4L)), EMAIL);

        ArgumentCaptor<TestRow> captor = ArgumentCaptor.forClass(TestRow.class);
        verify(queries).insert(captor.capture(), eq(1L));
        assertEquals("CHAPTER_TEST", captor.getValue().testType());
        assertEquals("ALL", captor.getValue().skill());
        assertEquals(Long.valueOf(1L), captor.getValue().chapterId());
        assertEquals("DRAFT", captor.getValue().status());
        assertEquals(3, savedQuestions().size());
    }

    @Test
    void TM01_UTCID03_createKanjiMiniTest_byChapter() {
        service.create(miniReq("KANJI", null, 1L, 10, List.of(3L)), EMAIL);

        ArgumentCaptor<TestRow> captor = ArgumentCaptor.forClass(TestRow.class);
        verify(queries).insert(captor.capture(), eq(1L));
        assertEquals("MINI_TEST", captor.getValue().testType());
        assertEquals("KANJI", captor.getValue().skill());
        assertNull(captor.getValue().lessonId());
        assertEquals(Long.valueOf(1L), captor.getValue().chapterId());
        assertEquals(1, savedQuestions().size());
    }

    @Test
    void TM01_UTCID04_noQuestions_emptyDraftSaved() {
        service.create(mini(List.of()), EMAIL);
        verify(queries).insert(any(), eq(1L));
        assertTrue(savedQuestions().isEmpty());
    }

    @Test
    void TM01_UTCID05_kanjiQuestionInVocabularyMiniTest_rejected() {
        ResponseStatusException ex = assertStatus(HttpStatus.BAD_REQUEST, () -> service.create(mini(List.of(3L)), EMAIL));
        assertEquals(TestManagementService.INVALID_QUESTION.formatted("Câu 3"), ex.getReason());
        verify(queries, never()).insert(any(), anyLong());
    }

    @Test
    void TM01_UTCID06_archivedQuestion_rejected() {
        ResponseStatusException ex = assertStatus(HttpStatus.BAD_REQUEST, () -> service.create(mini(List.of(6L)), EMAIL));
        assertEquals(TestManagementService.ARCHIVED_QUESTION.formatted("Câu 6"), ex.getReason());
        verify(queries, never()).insert(any(), anyLong());
    }

    @Test
    void TM01_UTCID07_lessonIsNotVocabulary_rejected() {
        ResponseStatusException ex = assertStatus(HttpStatus.BAD_REQUEST,
                () -> service.create(miniReq("VOCABULARY", 13L, null, 10, List.of()), EMAIL));
        assertEquals("Bài học đã chọn không phải bài Từ vựng.", ex.getReason());
        verify(queries, never()).insert(any(), anyLong());
    }

    // ===================== TM-02 updateTest =====================
    @Test
    void TM02_UTCID08_updateDraft_replacesQuestions() {
        givenTest(100L, "MINI_TEST", "VOCABULARY", "DRAFT", 0, 1L);
        service.update(100L, mini(List.of(1L, 2L)), EMAIL);

        verify(queries).updateInfo(eq(100L), eq("Mini test Bài 1"), eq("mô tả"), eq(10), eq(PASS), eq(1L));
        assertEquals(List.of(1L, 2L), savedQuestions().stream().map(TestManagementResponse.QuestionItem::id).toList());
    }

    @Test
    void TM02_UTCID09_testWithAttempts_titleOnly_saved() {
        givenTest(100L, "MINI_TEST", "VOCABULARY", "PUBLISHED", 3, 1L);
        service.update(100L, mini(List.of(1L)), EMAIL);

        verify(queries).updateInfo(eq(100L), eq("Mini test Bài 1"), eq("mô tả"), eq(10), eq(PASS), eq(1L));
        verify(queries, never()).replaceQuestions(anyLong(), anyList());
    }

    @Test
    void TM02_UTCID10_testWithAttempts_changeQuestions_conflict() {
        givenTest(100L, "MINI_TEST", "VOCABULARY", "PUBLISHED", 3, 1L);
        ResponseStatusException ex = assertStatus(HttpStatus.CONFLICT,
                () -> service.update(100L, mini(List.of(1L, 2L)), EMAIL));
        assertEquals(TestManagementService.LOCKED, ex.getReason());
        verify(queries, never()).updateInfo(anyLong(), any(), any(), anyInt(), any(), anyLong());
        verify(queries, never()).replaceQuestions(anyLong(), anyList());
    }

    @Test
    void TM02_UTCID11_archivedQuestionAlreadyInTest_kept() {
        givenTest(100L, "MINI_TEST", "VOCABULARY", "DRAFT", 0, 6L);
        service.update(100L, mini(List.of(6L, 1L)), EMAIL);
        assertEquals(List.of(6L, 1L), savedQuestions().stream().map(TestManagementResponse.QuestionItem::id).toList());
    }

    @Test
    void TM02_UTCID12_testNotFound_throws404() {
        when(queries.findTest(404L)).thenReturn(Optional.empty());
        ResponseStatusException ex = assertStatus(HttpStatus.NOT_FOUND, () -> service.update(404L, mini(List.of()), EMAIL));
        assertEquals(TestManagementService.NOT_FOUND, ex.getReason());
        verify(queries, never()).updateInfo(anyLong(), any(), any(), anyInt(), any(), anyLong());
    }

    @Test
    void TM02_UTCID13_blankTitle_rejected() {
        givenTest(100L, "MINI_TEST", "VOCABULARY", "DRAFT", 0, 1L);
        TestManagementRequest r = new TestManagementRequest(TestManagementRequest.TestType.MINI_TEST, "VOCABULARY", 10L, null,
                "   ", null, 10, PASS, List.of(1L));
        ResponseStatusException ex = assertStatus(HttpStatus.BAD_REQUEST, () -> service.update(100L, r, EMAIL));
        assertEquals("Vui lòng nhập tên bài kiểm tra.", ex.getReason());
        verify(queries, never()).updateInfo(anyLong(), any(), any(), anyInt(), any(), anyLong());
    }

    // ===================== TM-03 publishTest =====================
    @Test
    void TM03_UTCID14_miniTestFiveQuestions_published() {
        givenTest(100L, "MINI_TEST", "VOCABULARY", "DRAFT", 0, 1L, 2L, 8L, 9L, 10L);
        service.publish(100L, EMAIL);
        verify(queries).updateStatus(100L, "PUBLISHED", 1L);
    }

    @Test
    void TM03_UTCID15_miniTestFourQuestions_rejected() {
        givenTest(100L, "MINI_TEST", "VOCABULARY", "DRAFT", 0, 1L, 2L, 8L, 9L);
        ResponseStatusException ex = assertStatus(HttpStatus.BAD_REQUEST, () -> service.publish(100L, EMAIL));
        assertEquals(TestManagementService.TOO_FEW.formatted("Mini test", 5, 4), ex.getReason());
        verify(queries, never()).updateStatus(anyLong(), any(), anyLong());
    }

    @Test
    void TM03_UTCID16_chapterTestMissingGrammar_rejected() {
        givenTest(200L, "CHAPTER_TEST", "ALL", "DRAFT", 0, 1L, 3L);
        ResponseStatusException ex = assertStatus(HttpStatus.BAD_REQUEST, () -> service.publish(200L, EMAIL));
        assertEquals(TestManagementService.MISSING_PARTS.formatted("Ngữ pháp"), ex.getReason());
        verify(queries, never()).updateStatus(anyLong(), any(), anyLong());
    }

    @Test
    void TM03_UTCID17_chapterTestThreeQuestions_rejected() {
        givenTest(200L, "CHAPTER_TEST", "ALL", "DRAFT", 0, 1L, 3L, 4L);
        ResponseStatusException ex = assertStatus(HttpStatus.BAD_REQUEST, () -> service.publish(200L, EMAIL));
        assertEquals(TestManagementService.TOO_FEW.formatted("Test chương", 15, 3), ex.getReason());
        verify(queries, never()).updateStatus(anyLong(), any(), anyLong());
    }

    @Test
    void TM03_UTCID18_lessonNotPublished_rejected() {
        bank.set(0, question(1L, "VOCABULARY", 10L, "ACTIVE", false, "DRAFT"));
        givenTest(100L, "MINI_TEST", "VOCABULARY", "DRAFT", 0, 1L, 2L, 8L, 9L, 10L);
        ResponseStatusException ex = assertStatus(HttpStatus.BAD_REQUEST, () -> service.publish(100L, EMAIL));
        assertEquals(TestManagementService.LESSON_NOT_PUBLISHED.formatted("Từ vựng bài 1"), ex.getReason());
        verify(queries, never()).updateStatus(anyLong(), any(), anyLong());
    }

    @Test
    void TM03_UTCID19_lessonAlreadyHasPublishedMiniTest_conflict() {
        givenTest(100L, "MINI_TEST", "VOCABULARY", "DRAFT", 0, 1L, 2L, 8L, 9L, 10L);
        when(queries.otherPublished(any())).thenReturn(true);
        ResponseStatusException ex = assertStatus(HttpStatus.CONFLICT, () -> service.publish(100L, EMAIL));
        assertEquals(TestManagementService.DUPLICATE_PUBLISHED_MINI, ex.getReason());
        verify(queries, never()).updateStatus(anyLong(), any(), anyLong());
    }

    // ===================== TM-04 deleteTest =====================
    @Test
    void TM04_UTCID20_noAttempts_deleted() {
        givenTest(100L, "MINI_TEST", "VOCABULARY", "DRAFT", 0);
        TestManagementResponse.DeleteResult result = service.delete(100L, EMAIL);
        assertFalse(result.archived());
        verify(queries).delete(100L);
    }

    @Test
    void TM04_UTCID21_withAttempts_archived() {
        givenTest(100L, "MINI_TEST", "VOCABULARY", "PUBLISHED", 2);
        TestManagementResponse.DeleteResult result = service.delete(100L, EMAIL);
        assertTrue(result.archived());
        assertEquals(TestManagementService.ARCHIVE_REASON, result.reason());
        verify(queries).updateStatus(100L, "ARCHIVED", 1L);
        verify(queries, never()).delete(anyLong());
    }

    // ===================== TM-05 validateTestLimits =====================
    @Test
    void TM05_UTCID22_miniTest41Minutes_rejected() {
        ResponseStatusException ex = assertStatus(HttpStatus.BAD_REQUEST,
                () -> service.create(miniReq("VOCABULARY", 10L, null, 41, List.of(1L)), EMAIL));
        assertEquals(TestManagementService.BAD_DURATION.formatted("mini test", 5, 40), ex.getReason());
        verify(queries, never()).insert(any(), anyLong());
    }

    @Test
    void TM05_UTCID23_miniTest40Minutes_accepted() {
        service.create(miniReq("VOCABULARY", 10L, null, 40, List.of()), EMAIL);
        verify(queries).insert(any(), eq(1L));
    }

    @Test
    void TM05_UTCID24_chapterTest5Minutes_accepted() {
        TestManagementRequest r = new TestManagementRequest(TestManagementRequest.TestType.CHAPTER_TEST, null, null, 1L,
                "Đề", null, 5, PASS, List.of());
        service.create(r, EMAIL);
        verify(queries).insert(any(), eq(1L));
    }

    @Test
    void TM05_UTCID25_miniTest21Questions_rejected() {
        ResponseStatusException ex = assertStatus(HttpStatus.BAD_REQUEST, () -> service.create(mini(range(21)), EMAIL));
        assertEquals(TestManagementService.TOO_MANY.formatted("Mini test", 20, 21), ex.getReason());
        verify(queries, never()).insert(any(), anyLong());
    }

    @Test
    void TM05_UTCID26_miniTest20Questions_accepted() {
        assertDoesNotThrow(() -> TestManagementService.validateLimits(
                row(1L, "MINI_TEST", "VOCABULARY", "DRAFT"), 40, range(20).size()));
    }

    @Test
    void TM05_UTCID26A_chapterTest60Questions_accepted() {
        assertDoesNotThrow(() -> TestManagementService.validateLimits(
                row(200L, "CHAPTER_TEST", "ALL", "DRAFT"), 30, 60));
    }

    @Test
    void TM05_UTCID27_chapterTest61Questions_rejected() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> TestManagementService.validateLimits(
                row(200L, "CHAPTER_TEST", "ALL", "DRAFT"), 30, 61));
        assertEquals(HttpStatus.BAD_REQUEST, status(ex));
        assertEquals(TestManagementService.TOO_MANY.formatted("Test chương", 60, 61), ex.getReason());
    }

    // ===================== TM-06 unpublishTest =====================
    @Test
    void TM06_UTCID28_publishedNoAttempts_backToDraft() {
        givenTest(100L, "MINI_TEST", "VOCABULARY", "PUBLISHED", 0);
        service.unpublish(100L, EMAIL);
        verify(queries).updateStatus(100L, "DRAFT", 1L);
    }

    @Test
    void TM06_UTCID29_publishedWithOneAttempt_conflict() {
        givenTest(100L, "MINI_TEST", "VOCABULARY", "PUBLISHED", 1);
        ResponseStatusException ex = assertStatus(HttpStatus.CONFLICT, () -> service.unpublish(100L, EMAIL));
        assertEquals(TestManagementService.LOCKED, ex.getReason());
        verify(queries, never()).updateStatus(anyLong(), any(), anyLong());
    }

    // ===================== TM-07 archiveTest (ô Trạng thái khi sửa) =====================
    @Test
    void TM07_UTCID30_publishedWithOneAttempt_archived() {
        givenTest(100L, "MINI_TEST", "VOCABULARY", "PUBLISHED", 1);
        service.archive(100L, EMAIL);
        verify(queries).updateStatus(100L, "ARCHIVED", 1L);
    }

    @Test
    void TM07_UTCID31_publishedNoAttempts_conflict() {
        givenTest(100L, "MINI_TEST", "VOCABULARY", "PUBLISHED", 0);
        ResponseStatusException ex = assertStatus(HttpStatus.CONFLICT, () -> service.archive(100L, EMAIL));
        assertEquals(TestManagementService.ARCHIVE_UNUSED, ex.getReason());
        verify(queries, never()).updateStatus(anyLong(), any(), anyLong());
    }
}
