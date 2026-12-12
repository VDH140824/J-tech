package com.jtech.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jtech.dto.request.QuestionBankRequest;
import com.jtech.dto.response.QuestionBankResponse;
import com.jtech.entity.Question;
import com.jtech.entity.User;
import com.jtech.repository.QuestionBankQueryRepository;
import com.jtech.repository.QuestionBankRepository;
import com.jtech.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit test UC-39 Quản lý ngân hàng câu hỏi.
 * Mỗi test ứng với đúng một UTCID trong Report5_Unit Test.xlsx (QB-01 → QB-07, UTCID01 → UTCID28).
 * Dữ liệu: Nhật 1 > Chương 1 > bài 1 (lesson 10 = Từ vựng bài 1, 11 = Kanji bài 1, 12 = Ngữ pháp bài 1,
 * grammar 20 = điểm ngữ pháp "N1 は N2 です。"), Moderator plinh6042@gmail.com (userId 1).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class QuestionBankServiceTest {

    private static final String EMAIL = "plinh6042@gmail.com";

    @Mock private QuestionBankRepository questions;
    @Mock private QuestionBankQueryRepository queries;
    @Mock private UserRepository users;

    private final ObjectMapper json = new ObjectMapper();
    private QuestionBankService service;
    private Question stored;

    @BeforeEach
    void setUp() {
        service = new QuestionBankService(questions, queries, users, json);
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(User.builder().userId(1L).email(EMAIL).build()));
        when(questions.save(any(Question.class))).thenAnswer(inv -> {
            Question q = inv.getArgument(0);
            if (q.getId() == null) q.setId(50L);
            stored = q;
            return q;
        });
        when(questions.saveAndFlush(any(Question.class))).thenAnswer(inv -> stored = inv.getArgument(0));
        when(questions.findById(anyLong())).thenAnswer(inv -> Optional.ofNullable(stored));
        when(queries.findSummary(anyLong())).thenAnswer(inv -> Optional.of(summary(inv.getArgument(0))));
        when(queries.findLessonSkill(10L)).thenReturn(Optional.of("VOCABULARY"));
        when(queries.findLessonSkill(11L)).thenReturn(Optional.of("KANJI"));
        when(queries.findGrammarLesson(20L)).thenReturn(Optional.of(12L));
    }

    // ===================== helpers =====================

    private static QuestionBankResponse.Summary summary(long id) {
        return new QuestionBankResponse.Summary(id, Question.Skill.VOCABULARY, Question.QuestionType.MCQ,
                Question.Difficulty.EASY, Question.QuestionStatus.ACTIVE, "学生 nghĩa là gì?", true, 1L, "Nhật 1", 1L, 1,
                "Chương 1", 10L, "Từ vựng bài 1", null, LocalDateTime.now());
    }

    private static QuestionBankRequest request(Question.Skill skill, Question.QuestionType type, Long lessonId,
            Long grammarId, String content, List<String> options, String correct, Map<String, String> matches) {
        return new QuestionBankRequest(skill, type, lessonId, grammarId, content, " giải thích ",
                Question.Difficulty.EASY, null, options, correct, matches);
    }

    private static QuestionBankRequest vocabMcq(List<String> options, String correct) {
        return request(Question.Skill.VOCABULARY, Question.QuestionType.MCQ, 10L, null, "  学生 nghĩa là gì?  ",
                options, correct, null);
    }

    private static QuestionBankRequest vocabMcq() {
        return vocabMcq(List.of("học sinh", "giáo viên", "bác sĩ"), "học sinh");
    }

    private static QuestionBankRequest withContent(QuestionBankRequest r, String content) {
        return new QuestionBankRequest(r.skill(), r.questionType(), r.lessonId(), r.grammarId(), content,
                r.explanation(), r.difficulty(), r.isExerciseQuestion(), r.options(), r.correctAnswer(), r.matches());
    }

    private static final String VOCAB_DATA =
            "{\"options\":[\"học sinh\",\"giáo viên\",\"bác sĩ\"],\"correctAnswer\":\"học sinh\",\"matches\":{}}";

    /** Câu hỏi Từ vựng bài 1, trắc nghiệm, đang dùng: lựa chọn học sinh / giáo viên / bác sĩ, đúng là học sinh. */
    private Question existingQuestion() {
        Question q = new Question();
        q.setId(50L);
        q.setSkill(Question.Skill.VOCABULARY);
        q.setQuestionType(Question.QuestionType.MCQ);
        q.setLessonId(10L);
        q.setContent("学生 nghĩa là gì?");
        q.setAnswerData(VOCAB_DATA);
        q.setDifficulty(Question.Difficulty.EASY);
        q.setIsExerciseQuestion(false);
        q.setStatus(Question.QuestionStatus.ACTIVE);
        q.setCreatedAt(LocalDateTime.now());
        stored = q;
        return q;
    }

    private static Map<String, String> pairs(int n) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 1; i <= n; i++) m.put("trái " + i, "phải " + i);
        return m;
    }

    private ResponseStatusException assertError(HttpStatus expected, String message, Runnable action) {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, action::run);
        assertEquals(expected.value(), ex.getStatusCode().value());
        assertEquals(message, ex.getReason());
        return ex;
    }

    private ResponseStatusException assertAnswerError(Question.Skill skill, Question.QuestionType type,
            QuestionBankRequest r, String message) {
        return assertError(HttpStatus.BAD_REQUEST, message, () -> service.validateAnswer(skill, type, r));
    }

    // ===================== QB-01 createBankQuestion =====================

    @Test
    void QB01_UTCID01_createVocabularyMcq_savedAsDraft() throws Exception {
        QuestionBankResponse.Detail detail = service.create(vocabMcq(), EMAIL);

        assertEquals(50L, detail.summary().id());
        assertEquals("学生 nghĩa là gì?", stored.getContent());
        assertEquals(10L, stored.getLessonId());
        assertEquals(Question.QuestionStatus.DRAFT, stored.getStatus());
        assertEquals(1L, stored.getCreatedBy());
        assertFalse(stored.getIsExerciseQuestion());
        assertEquals("học sinh", json.readTree(stored.getAnswerData()).path("correctAnswer").asText());
    }

    @Test
    void QB01_UTCID02_createGrammarMcq_savedAsAtoD() throws Exception {
        service.create(request(Question.Skill.GRAMMAR, Question.QuestionType.MCQ, null, 20L,
                "わたし（　）マイク・ミラーです。", List.of("は", "が", "を", "に"), "を", null), EMAIL);

        JsonNode data = json.readTree(stored.getAnswerData());
        assertEquals("を", data.path("options").path("C").asText());
        assertEquals("C", data.path("correctAnswer").asText());
        assertEquals(20L, stored.getGrammarId());
        assertEquals(12L, stored.getLessonId());
    }

    @Test
    void QB01_UTCID03_createKanjiFillIn_answerTrimmed() throws Exception {
        service.create(request(Question.Skill.KANJI, Question.QuestionType.FILL_IN, 11L, null,
                "Cách đọc của 駅?", null, " えき ", null), EMAIL);

        assertEquals(11L, stored.getLessonId());
        assertEquals("えき", json.readTree(stored.getAnswerData()).path("correctAnswer").asText());
    }

    @Test
    void QB02_UTCID04_answeredQuestion_answerChangeBlocked() {
        existingQuestion();
        when(queries.hasAttempts(50L)).thenReturn(true);

        assertError(HttpStatus.CONFLICT, QuestionBankService.ANSWER_LOCKED, () -> service.update(50L,
                vocabMcq(List.of("học sinh", "giáo viên", "bác sĩ"), "giáo viên"), EMAIL));
        verify(questions, never()).saveAndFlush(any());
    }

    @Test
    void QB02_UTCID05_answeredQuestion_contentOnly_saved() {
        existingQuestion();
        when(queries.hasAttempts(50L)).thenReturn(true);

        service.update(50L, withContent(vocabMcq(), "Nội dung mới"), EMAIL);

        assertEquals("Nội dung mới", stored.getContent());
        assertEquals(VOCAB_DATA, stored.getAnswerData());
        assertEquals(1L, stored.getUpdatedBy());
    }

    @Test
    void QB02_UTCID06_notAnswered_answerChanged_saved() throws Exception {
        existingQuestion();
        when(queries.hasAttempts(50L)).thenReturn(false);

        service.update(50L, vocabMcq(List.of("học sinh", "sinh viên"), "sinh viên"), EMAIL);

        assertEquals("sinh viên", json.readTree(stored.getAnswerData()).path("correctAnswer").asText());
    }

    @Test
    void QB02_UTCID07_changeSkill_rejected() {
        existingQuestion();
        QuestionBankRequest kanji = request(Question.Skill.KANJI, Question.QuestionType.MCQ, 11L, null,
                "学生 nghĩa là gì?", List.of("học sinh", "giáo viên"), "học sinh", null);

        assertError(HttpStatus.BAD_REQUEST, "Không thể đổi kỹ năng của câu hỏi đã tạo.",
                () -> service.update(50L, kanji, EMAIL));
        verify(questions, never()).saveAndFlush(any());
    }

    @Test
    void QB02_UTCID08_deletedQuestion_notFound() {
        stored = null;
        assertError(HttpStatus.NOT_FOUND, QuestionBankService.NOT_FOUND,
                () -> service.update(50L, withContent(vocabMcq(), "Nội dung mới"), EMAIL));
    }

    // ===================== QB-03 deleteBankQuestion =====================

    @Test
    void QB03_UTCID09_unusedQuestion_deleted() {
        Question q = existingQuestion();

        QuestionBankResponse.DeleteResult result = service.delete(50L, EMAIL);

        assertFalse(result.archived());
        verify(questions).delete(q);
    }

    @Test
    void QB03_UTCID10_answeredQuestion_archived() {
        existingQuestion();
        when(queries.hasAttempts(50L)).thenReturn(true);

        QuestionBankResponse.DeleteResult result = service.delete(50L, EMAIL);

        assertTrue(result.archived());
        assertEquals("Câu hỏi đã có học viên làm bài.", result.reason());
        assertEquals(Question.QuestionStatus.ARCHIVED, stored.getStatus());
        verify(questions, never()).delete(any());
    }

    @Test
    void QB03_UTCID11_questionInTest_archived() {
        existingQuestion();
        when(queries.isInTest(50L)).thenReturn(true);

        QuestionBankResponse.DeleteResult result = service.delete(50L, EMAIL);

        assertTrue(result.archived());
        assertEquals("Câu hỏi đang thuộc một bài kiểm tra.", result.reason());
        verify(questions, never()).delete(any());
    }

    // ===================== QB-04 validateBankQuestionAnswer =====================

    @Test
    void QB04_UTCID12_mcqTwoOptions_accepted() {
        QuestionBankService.Answer a = service.validateAnswer(Question.Skill.VOCABULARY, Question.QuestionType.MCQ,
                vocabMcq(List.of(" 先生 ", "学生"), "先生"));
        assertEquals(List.of("先生", "学生"), a.options());
        assertEquals("先生", a.correctAnswer());
    }

    @Test
    void QB04_UTCID13_mcqSevenOptions_rejected() {
        assertAnswerError(Question.Skill.VOCABULARY, Question.QuestionType.MCQ,
                vocabMcq(List.of("học sinh", "giáo viên", "bác sĩ", "nhân viên", "kỹ sư", "sinh viên", "giáo sư"), "học sinh"),
                "Câu trắc nghiệm cần từ 2 đến 6 lựa chọn.");
    }

    @Test
    void QB04_UTCID14_duplicateOptions_rejected() {
        assertAnswerError(Question.Skill.VOCABULARY, Question.QuestionType.MCQ,
                vocabMcq(List.of("ＡＢ", "ab"), "ab"), "Các lựa chọn không được trùng nhau.");
    }

    @Test
    void QB04_UTCID15_correctAnswerNotInOptions_rejected() {
        assertAnswerError(Question.Skill.VOCABULARY, Question.QuestionType.MCQ,
                vocabMcq(List.of("học sinh", "giáo viên"), "bác sĩ"), "Vui lòng chọn đáp án đúng trong các lựa chọn.");
    }

    @Test
    void QB04_UTCID16_fillInEmptyAnswer_rejected() {
        assertAnswerError(Question.Skill.VOCABULARY, Question.QuestionType.FILL_IN,
                request(Question.Skill.VOCABULARY, Question.QuestionType.FILL_IN, 10L, null, "Điền nghĩa của 先生",
                        null, "  ", null),
                "Câu điền đáp án phải có đáp án đúng.");
    }

    @Test
    void QB04_UTCID17_fillInAnswer201Chars_rejected() {
        assertAnswerError(Question.Skill.VOCABULARY, Question.QuestionType.FILL_IN,
                request(Question.Skill.VOCABULARY, Question.QuestionType.FILL_IN, 10L, null, "Điền nghĩa của 先生",
                        null, "a".repeat(201), null),
                "Đáp án tối đa 200 ký tự.");
    }

    @Test
    void QB04_UTCID18_kanjiMatchingOnePair_rejected() {
        assertAnswerError(Question.Skill.KANJI, Question.QuestionType.MATCHING,
                request(Question.Skill.KANJI, Question.QuestionType.MATCHING, 11L, null, "Nối kanji với nghĩa",
                        null, null, Map.of("山", "núi")),
                "Câu nối cần từ 2 đến 10 cặp.");
    }

    @Test
    void QB04_UTCID19_matchingElevenPairs_rejected() {
        assertAnswerError(Question.Skill.VOCABULARY, Question.QuestionType.MATCHING,
                request(Question.Skill.VOCABULARY, Question.QuestionType.MATCHING, 10L, null, "Nối từ với nghĩa",
                        null, null, pairs(11)),
                "Câu nối cần từ 2 đến 10 cặp.");
    }

    // ===================== QB-05 getBankQuestionDetail =====================

    @Test
    void QB05_UTCID20_unusedQuestion_canDelete() {
        existingQuestion();
        when(queries.linkedTests(50L)).thenReturn(List.of());

        QuestionBankResponse.Detail detail = service.detail(50L);

        assertTrue(detail.canDelete());
        assertFalse(detail.attempted());
        assertNull(detail.retentionReason());
        assertEquals("học sinh", detail.correctAnswer());
    }

    @Test
    void QB05_UTCID21_deletedQuestion_notFound() {
        stored = null;
        assertError(HttpStatus.NOT_FOUND, QuestionBankService.NOT_FOUND, () -> service.detail(50L));
    }

    // ===================== QB-06 searchBankQuestions =====================

    @Test
    void QB06_UTCID22_filterKanjiLesson1Keyword_returnsList() {
        QuestionBankQueryRepository.Filter filter = new QuestionBankQueryRepository.Filter(Question.Skill.KANJI, null,
                Question.QuestionStatus.ACTIVE, 1L, 1L, 11L, "駅", null);
        QuestionBankResponse.Page page = new QuestionBankResponse.Page(List.of(), 1, 1, 0, 10);
        when(queries.search(filter, 0, 10)).thenReturn(page);

        assertSame(page, service.search(filter, 0, 10));
        verify(queries).search(filter, 0, 10);
    }

    @Test
    void QB06_UTCID23_filterNotInAnyTest_hidesQuestionsInTests() {
        // Lọc "Chưa dùng trong bài kiểm tra nào" (Từ vựng bài 1): chạy câu SQL thật của bộ lọc trên JdbcTemplate giả
        org.springframework.jdbc.core.JdbcTemplate db = mock(org.springframework.jdbc.core.JdbcTemplate.class);
        when(db.queryForObject(anyString(), eq(Long.class), any(Object[].class))).thenReturn(1L);
        QuestionBankQueryRepository repo = new QuestionBankQueryRepository(db);
        QuestionBankQueryRepository.Filter filter = new QuestionBankQueryRepository.Filter(Question.Skill.VOCABULARY, null,
                Question.QuestionStatus.ACTIVE, 1L, 1L, 10L, null, QuestionBankQueryRepository.NOT_IN_ANY_TEST);

        repo.search(filter, 0, 10);

        org.mockito.ArgumentCaptor<String> sql = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.ArgumentCaptor<Object[]> args = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(db).queryForObject(sql.capture(), eq(Long.class), args.capture());
        assertTrue(sql.getValue().contains("NOT EXISTS (SELECT 1 FROM test_question tq WHERE tq.question_id = q.id)"));
        assertFalse(java.util.Arrays.asList(args.getValue()).contains(0L), "0 không phải id bài kiểm tra");
    }

    // ===================== QB-07 changeBankQuestionStatus (Nháp ↔ Đã xuất bản, Lưu trữ) =====================

    @Test
    void QB07_UTCID24_publishDraft_becomesActive() {
        Question q = existingQuestion();
        q.setStatus(Question.QuestionStatus.DRAFT);

        service.publish(50L, EMAIL);

        assertEquals(Question.QuestionStatus.ACTIVE, stored.getStatus());
        assertEquals(1L, stored.getUpdatedBy());
    }

    @Test
    void QB07_UTCID25_unpublishUnusedQuestion_becomesDraft() {
        existingQuestion();

        service.unpublish(50L, EMAIL);

        assertEquals(Question.QuestionStatus.DRAFT, stored.getStatus());
        assertEquals(1L, stored.getUpdatedBy());
    }

    @Test
    void QB07_UTCID26_unpublishAnsweredQuestion_rejected() {
        existingQuestion();
        when(queries.hasAttempts(50L)).thenReturn(true);

        assertError(HttpStatus.CONFLICT, QuestionBankService.UNPUBLISH_USED, () -> service.unpublish(50L, EMAIL));
        assertEquals(Question.QuestionStatus.ACTIVE, stored.getStatus());
    }

    @Test
    void QB07_UTCID27_archiveUnusedQuestion_rejected() {
        existingQuestion();

        assertError(HttpStatus.CONFLICT, QuestionBankService.ARCHIVE_UNUSED, () -> service.archive(50L, EMAIL));
        assertEquals(Question.QuestionStatus.ACTIVE, stored.getStatus());
    }

    @Test
    void QB07_UTCID28_archiveAnsweredQuestion_archived() {
        existingQuestion();
        when(queries.hasAttempts(50L)).thenReturn(true);

        QuestionBankResponse.DeleteResult result = service.archive(50L, EMAIL);

        assertTrue(result.archived());
        assertEquals("Câu hỏi đã có học viên làm bài.", result.reason());
        assertEquals(Question.QuestionStatus.ARCHIVED, stored.getStatus());
    }
}
