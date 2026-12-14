package com.jtech.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jtech.dto.request.QuestionGrammarCreateRequest;
import com.jtech.dto.request.QuestionGrammarUpdateRequest;
import com.jtech.dto.response.GrammarQuestionImportResponse.RowError;
import com.jtech.dto.response.GrammarQuestionImportResponse.SkippedRow;
import com.jtech.dto.response.QuestionGrammarResponse;
import com.jtech.exception.GrammarQuestionImportException;
import com.jtech.entity.Grammar;
import com.jtech.entity.Lesson;
import com.jtech.entity.Question;
import com.jtech.entity.User;
import com.jtech.repository.GrammarRepository;
import com.jtech.repository.LessonRepository;
import com.jtech.repository.QuestionGrammarRepository;
import com.jtech.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.apache.poi.ss.usermodel.FormulaError;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.util.function.Consumer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Service requirements grouped by public function. Validation tests deliberately
 * assert the agreed requirements even where the current implementation lacks them.
 * No Spring context, database, network, or DTO validation is involved.
 */
@ExtendWith(MockitoExtension.class)
class QuestionGrammarServiceTest {
    private static final long LESSON_ID = 10L;
    private static final long GRAMMAR_ID = 20L;
    private static final long QUESTION_ID = 30L;
    private static final long USER_ID = 40L;
    private static final String EMAIL = "moderator@example.com";
    private static final String VALID_ANSWER =
            "{\"options\":{\"A\":\"猫\",\"B\":\"犬\",\"C\":\"鳥\",\"D\":\"魚\"},\"correctAnswer\":\"A\"}";
    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 1, 1, 9, 0);
    private static final LocalDateTime UPDATED_AT = CREATED_AT.plusDays(1);

    @Mock QuestionGrammarRepository questionRepository;
    @Mock UserRepository userRepository;
    @Mock LessonRepository lessonRepository;
    @Mock GrammarRepository grammarRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private QuestionGrammarService service;
    private Question existing;

    @BeforeEach
    void setUp() {
        service = new QuestionGrammarService(questionRepository, userRepository,
                lessonRepository, grammarRepository, objectMapper);
        existing = question(QUESTION_ID);
    }

    @Nested
    @DisplayName("getAllGrammarQuestions(grammarId)")
    class GetAllGrammarQuestions {
        @Test
        @DisplayName("UTCID01 : Map every response field and preserve repository order")
        void mapsAllFieldsAndPreservesOrder() {
            existing.setDisplayOrder(1);
            Question second = question(5L);
            second.setDisplayOrder(2);
            when(grammarRepository.existsById(GRAMMAR_ID)).thenReturn(true);
            when(questionRepository.findByGrammarIdAndSkillAndStatusOrderByDisplayOrderAscIdAsc(
                    GRAMMAR_ID, Question.Skill.GRAMMAR, Question.QuestionStatus.ACTIVE))
                    .thenReturn(List.of(existing, second));

            List<QuestionGrammarResponse> result = service.getAllGrammarQuestions(GRAMMAR_ID);

            assertEquals(List.of(QUESTION_ID, 5L), result.stream().map(QuestionGrammarResponse::id).toList());
            assertEquals(response(existing), result.get(0));
            assertEquals(response(second), result.get(1));
        }

        @Test
        @DisplayName("UTCID02 : Reject a missing grammar before querying questions")
        void rejectsMissingGrammar() {
            when(grammarRepository.existsById(999L)).thenReturn(false);

            var error = assertThrows(ResponseStatusException.class, () -> service.getAllGrammarQuestions(999L));

            assertEquals(404, error.getStatusCode().value());
            verifyNoInteractions(questionRepository);
        }
    }

    @Nested
    @DisplayName("createQuestionGrammar(request, userEmail)")
    class CreateQuestionGrammar {
        @Test
        @DisplayName("UTCID01 : Save normalized fields, grammar link, defaults and creator audit")
        void createsQuestionAndReturnsSavedEntity() {
            prepareCreate();
            Input input = input().withText("content", "  Nội dung câu hỏi  ")
                    .withText("explanation", "  Giải thích đáp án  ")
                    .withAnswer("  " + VALID_ANSWER + "  ");
            when(questionRepository.save(any(Question.class))).thenAnswer(invocation -> {
                Question saved = invocation.getArgument(0);
                saved.setId(99L);
                return saved;
            });
            LocalDateTime before = LocalDateTime.now();

            QuestionGrammarResponse result = create(input);
            LocalDateTime after = LocalDateTime.now();

            Question saved = savedQuestion();
            assertAll(
                    () -> assertEquals(Question.Skill.GRAMMAR, saved.getSkill()),
                    () -> assertEquals(Question.QuestionStatus.ACTIVE, saved.getStatus()),
                    () -> assertEquals(LESSON_ID, saved.getLessonId()),
                    () -> assertEquals(GRAMMAR_ID, saved.getGrammarId()),
                    () -> assertEquals("Nội dung câu hỏi", saved.getContent()),
                    () -> assertEquals("Giải thích đáp án", saved.getExplanation()),
                    () -> assertEquals(VALID_ANSWER, saved.getAnswerData()),
                    () -> assertEquals(1, saved.getDisplayOrder()),
                    () -> assertEquals(USER_ID, saved.getCreatedBy()),
                    () -> assertWithin(saved.getCreatedAt(), before, after),
                    () -> assertNull(saved.getUpdatedBy()),
                    () -> assertNull(saved.getUpdatedAt()),
                    () -> assertEquals(response(saved), result),
                    () -> assertEquals(99L, result.id()));
            verify(userRepository).findByEmail(EMAIL);
        }

        @ParameterizedTest(name = "{0} / {1} / exercise={2}")
        @MethodSource("com.jtech.service.QuestionGrammarServiceTest#questionVariants")
        @DisplayName("UTCID02 : Retain question type, difficulty and exercise flag")
        void retainsVariants(Question.QuestionType type, Question.Difficulty difficulty, boolean exercise) {
            prepareCreate();
            String answer = type == Question.QuestionType.MCQ ? VALID_ANSWER : "{\"custom\":[\"existing format\"]}";
            Input value = new Input(type, "Nội dung", "Giải thích", answer, difficulty, exercise, 1);

            QuestionGrammarResponse result = create(value);

            assertEquals(type, result.questionType());
            assertEquals(difficulty, result.difficulty());
            assertEquals(exercise, result.isExerciseQuestion());
        }

        @Test
        @DisplayName("UTCID03 : Reject a missing lesson")
        void rejectsMissingLesson() {
            when(lessonRepository.findById(LESSON_ID)).thenReturn(Optional.empty());

            var error = assertThrows(IllegalArgumentException.class, () -> create(input()));

            assertEquals("Lesson not found", error.getMessage());
            verifyNoInteractions(grammarRepository, questionRepository);
        }

        @Test
        @DisplayName("UTCID03 : Reject a lesson from another skill")
        void rejectsOtherLessonSkill() {
            var lesson = new Lesson();
            lesson.setId(LESSON_ID);
            lesson.setSkillType(Lesson.SkillType.KANJI);
            when(lessonRepository.findById(LESSON_ID)).thenReturn(Optional.of(lesson));

            var error = assertThrows(IllegalArgumentException.class, () -> create(input()));

            assertEquals("Lesson is not a grammar lesson", error.getMessage());
            verifyNoInteractions(grammarRepository, questionRepository);
        }

        @Test
        @DisplayName("UTCID04 : Return 404 for a missing grammar")
        void rejectsMissingGrammar() {
            prepareCreate();
            when(grammarRepository.findByIdForQuestionImport(999L)).thenReturn(Optional.empty());

            var error = assertThrows(ResponseStatusException.class, () -> create(999L, input()));

            assertEquals(404, error.getStatusCode().value());
            verifyNoInteractions(questionRepository);
        }

        @Test
        @DisplayName("UTCID04 : Return 400 for a grammar from a different lesson")
        void rejectsGrammarFromDifferentLesson() {
            prepareCreate();
            var otherLesson = new Lesson();
            otherLesson.setId(11L);
            otherLesson.setSkillType(Lesson.SkillType.GRAMMAR);
            when(grammarRepository.findByIdForQuestionImport(GRAMMAR_ID))
                    .thenReturn(Optional.of(Grammar.builder().id(GRAMMAR_ID).lesson(otherLesson).build()));

            var error = assertThrows(ResponseStatusException.class, () -> create(input()));

            assertEquals(400, error.getStatusCode().value());
            verifyNoInteractions(questionRepository);
        }

        @Test
        @DisplayName("UTCID05 : Reject a missing user before saving")
        void rejectsMissingUser() {
            prepareCreate();
            when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());

            AccessDeniedException error = assertThrows(AccessDeniedException.class, () -> create(input()));

            assertEquals("User not found", error.getMessage());
            verify(questionRepository, never()).save(any());
        }

        @ParameterizedTest(name = "{0}: {1}")
        @MethodSource("com.jtech.service.QuestionGrammarServiceTest#invalidText")
        @DisplayName("UTCID06 : Reject missing or overlong text")
        void rejectsInvalidText(String field, String description, String value) {
            prepareCreate();
            assertRejected(() -> create(input().withText(field, value)), null);
        }

        @ParameterizedTest(name = "{0}: {1}")
        @MethodSource("com.jtech.service.QuestionGrammarServiceTest#validText")
        @DisplayName("UTCID06 : Accept 100 characters after trimming")
        void acceptsTextBoundary(String field, String description, String value) {
            prepareCreate();
            QuestionGrammarResponse result = create(input().withText(field, value));
            assertEquals(value.trim(), field.equals("content") ? result.content() : result.explanation());
            assertEquals(response(savedQuestion()), result);
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(ints = {-1, 0, 65536})
        @DisplayName("UTCID07 : Reject missing display order or values outside 1..65535")
        void rejectsDisplayOrder(Integer order) {
            prepareCreate();
            assertRejected(() -> create(input().withOrder(order)), null);
        }

        @ParameterizedTest
        @ValueSource(ints = {1, 65535})
        @DisplayName("UTCID07 : Accept display order boundaries")
        void acceptsDisplayOrder(int order) {
            prepareCreate();
            assertEquals(order, create(input().withOrder(order)).displayOrder());
            assertEquals(order, savedQuestion().getDisplayOrder());
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.jtech.service.QuestionGrammarServiceTest#invalidAnswers")
        @DisplayName("UTCID08 : Reject invalid MCQ data")
        void rejectsInvalidAnswers(String description, String answer) {
            prepareCreate();
            assertRejected(() -> create(input().withAnswer(answer)), null);
        }

        @Test
        @DisplayName("UTCID08 : Report malformed MCQ JSON")
        void rejectsMalformedJson() {
            prepareCreate();
            IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                    () -> create(input().withAnswer("{\"answer\":")));
            assertEquals("Answer data must be valid JSON", error.getMessage());
            assertInstanceOf(JsonProcessingException.class, error.getCause());
            verifyNoInteractions(userRepository);
            verify(questionRepository, never()).save(any());
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.jtech.service.QuestionGrammarServiceTest#validAnswers")
        @DisplayName("UTCID08 : Accept valid MCQ answers up to 100 characters each")
        void acceptsValidAnswers(String description, String answer, String expected) throws Exception {
            prepareCreate();
            QuestionGrammarResponse result = create(input().withAnswer(answer));
            assertEquals(objectMapper.readTree(expected), objectMapper.readTree(result.answerData()));
            assertEquals(result.answerData(), savedQuestion().getAnswerData());
        }

        @ParameterizedTest
        @EnumSource(value = Question.QuestionType.class, names = {"FILL_IN", "MATCHING"})
        @DisplayName("UTCID09 : Accept valid fill-in and matching JSON")
        void acceptsExistingNonMcqJson(Question.QuestionType type) {
            prepareCreate();
            String json = "{\"custom\":[\"" + "あ".repeat(100) + "\",\"existing format\"]}";
            assertTrue(json.length() > 100);
            QuestionGrammarResponse result = create(input().withType(type).withAnswer("  " + json + "  "));
            assertEquals(json, result.answerData());
        }

        @ParameterizedTest
        @EnumSource(value = Question.QuestionType.class, names = {"FILL_IN", "MATCHING"})
        @DisplayName("UTCID09 : Reject malformed fill-in and matching JSON")
        void rejectsMalformedNonMcqJson(Question.QuestionType type) {
            prepareCreate();
            assertRejected(() -> create(input().withType(type).withAnswer("{")), null);
        }

        @Test
        @DisplayName("UTCID10 : Reject duplicate content despite Unicode and whitespace differences")
        void rejectsDuplicateContentAfterNormalizingUnicodeAndWhitespace() {
            prepareCreate();
            when(questionRepository.findContentsByGrammarIdAndSkill(GRAMMAR_ID, Question.Skill.GRAMMAR))
                    .thenReturn(List.of("か\u3099\u00a0\n学生です。"));

            var error = assertThrows(ResponseStatusException.class,
                    () -> create(input().withText("content", "  が 学生です。  ")));

            assertEquals(409, error.getStatusCode().value());
            assertEquals("Câu hỏi đã tồn tại trong mục ngữ pháp này.", error.getReason());
            var order = inOrder(grammarRepository, questionRepository);
            order.verify(grammarRepository).findByIdForQuestionImport(GRAMMAR_ID);
            order.verify(questionRepository).findContentsByGrammarIdAndSkill(GRAMMAR_ID, Question.Skill.GRAMMAR);
            verify(questionRepository, never()).save(any());
        }

        @Test
        @DisplayName("UTCID11 : Allow the same content in a different grammar")
        void allowsSameContentInDifferentGrammar() {
            long targetGrammarId = 21L;
            String content = "わたし＿＿学生です。";
            prepareCreate(targetGrammarId);
            when(questionRepository.findContentsByGrammarIdAndSkill(anyLong(), eq(Question.Skill.GRAMMAR)))
                    .thenAnswer(invocation -> invocation.getArgument(0, Long.class) == GRAMMAR_ID
                            ? List.of(content) : List.of());

            var result = create(targetGrammarId, input().withText("content", content));

            assertEquals(targetGrammarId, result.grammarId());
            assertEquals(content, result.content());
            verify(questionRepository).findContentsByGrammarIdAndSkill(targetGrammarId, Question.Skill.GRAMMAR);
            verify(questionRepository, never()).findContentsByGrammarIdAndSkill(GRAMMAR_ID, Question.Skill.GRAMMAR);
            verify(questionRepository).save(any(Question.class));
        }

        @Test
        @DisplayName("UTCID12 : Propagate a save failure")
        void propagatesSaveFailure() {
            prepareCreate();
            DataIntegrityViolationException failure = new DataIntegrityViolationException("save failed");
            when(questionRepository.save(any())).thenThrow(failure);
            assertSame(failure, assertThrows(DataIntegrityViolationException.class, () -> create(input())));
        }
    }

    @Nested
    @DisplayName("updateQuestionGrammar(id, request, userEmail)")
    class UpdateQuestionGrammar {
        @Test
        @DisplayName("UTCID01 : Update question and audit fields")
        void updatesAllowedFieldsOnly() {
            prepareUpdate();
            Map<String, Object> immutable = immutableFields(existing);
            Input value = new Input(Question.QuestionType.MCQ, "  Câu hỏi mới  ", "  Giải thích mới  ",
                    "  " + VALID_ANSWER + "  ", Question.Difficulty.HARD, true, 12);
            LocalDateTime before = LocalDateTime.now();

            QuestionGrammarResponse result = update(value);
            LocalDateTime after = LocalDateTime.now();

            assertAll(
                    () -> assertEquals(immutable, immutableFields(existing)),
                    () -> assertEquals("Câu hỏi mới", existing.getContent()),
                    () -> assertEquals("Giải thích mới", existing.getExplanation()),
                    () -> assertEquals(VALID_ANSWER, existing.getAnswerData()),
                    () -> assertEquals(Question.QuestionType.MCQ, existing.getQuestionType()),
                    () -> assertEquals(Question.Difficulty.HARD, existing.getDifficulty()),
                    () -> assertEquals(12, existing.getDisplayOrder()),
                    () -> assertEquals(USER_ID, existing.getUpdatedBy()),
                    () -> assertWithin(existing.getUpdatedAt(), before, after),
                    () -> assertSame(existing, savedQuestion()),
                    () -> assertEquals(response(existing), result));
            verify(userRepository).findByEmail(EMAIL);
        }

        @Test
        @DisplayName("UTCID02 : Reject a missing question")
        void rejectsMissingQuestion() {
            when(questionRepository.findById(QUESTION_ID)).thenReturn(Optional.empty());
            NoSuchElementException error = assertThrows(NoSuchElementException.class, () -> update(input()));
            assertEquals("Question not found", error.getMessage());
            verifyNoInteractions(userRepository, grammarRepository, lessonRepository);
            verify(questionRepository, never()).save(any());
        }

        @ParameterizedTest
        @EnumSource(value = Question.Skill.class, names = "GRAMMAR", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("UTCID02 : Reject questions from other skills")
        void rejectsOtherSkills(Question.Skill skill) {
            existing.setSkill(skill);
            when(questionRepository.findById(QUESTION_ID)).thenReturn(Optional.of(existing));
            Map<String, Object> before = snapshot(existing);
            IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> update(input()));
            assertEquals("Question is not a grammar question", error.getMessage());
            assertEquals(before, snapshot(existing));
            verifyNoInteractions(userRepository);
            verify(questionRepository, never()).save(any());
        }

        @Test
        @DisplayName("UTCID03 : Reject a missing user before changing the question")
        void rejectsMissingUser() {
            prepareUpdate();
            when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());
            Map<String, Object> before = snapshot(existing);
            assertAll(
                    () -> assertEquals("User not found", assertThrows(AccessDeniedException.class,
                            () -> update(input())).getMessage()),
                    () -> assertEquals(before, snapshot(existing)),
                    () -> verify(questionRepository, never()).save(any()));
        }

        @ParameterizedTest(name = "{0}: {1}")
        @MethodSource("com.jtech.service.QuestionGrammarServiceTest#invalidText")
        @DisplayName("UTCID04 : Reject missing or overlong text before changing the question")
        void rejectsInvalidText(String field, String description, String value) {
            prepareUpdate();
            assertRejected(() -> update(input().withText(field, value)), existing);
        }

        @ParameterizedTest(name = "{0}: {1}")
        @MethodSource("com.jtech.service.QuestionGrammarServiceTest#validText")
        @DisplayName("UTCID04 : Accept 100 characters after trimming")
        void acceptsTextBoundary(String field, String description, String value) {
            prepareUpdate();
            QuestionGrammarResponse result = update(input().withText(field, value));
            assertEquals(value.trim(), field.equals("content") ? result.content() : result.explanation());
            assertEquals(response(savedQuestion()), result);
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(ints = {-1, 0, 65536})
        @DisplayName("UTCID05 : Reject missing display order or values outside 1..65535")
        void rejectsDisplayOrder(Integer order) {
            prepareUpdate();
            assertRejected(() -> update(input().withOrder(order)), existing);
        }

        @ParameterizedTest
        @ValueSource(ints = {1, 65535})
        @DisplayName("UTCID05 : Accept display order boundaries")
        void acceptsDisplayOrder(int order) {
            prepareUpdate();
            assertEquals(order, update(input().withOrder(order)).displayOrder());
            assertEquals(order, savedQuestion().getDisplayOrder());
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.jtech.service.QuestionGrammarServiceTest#invalidAnswers")
        @DisplayName("UTCID06 : Reject invalid MCQ data before changing the question")
        void rejectsInvalidAnswers(String description, String answer) {
            prepareUpdate();
            assertRejected(() -> update(input().withAnswer(answer)), existing);
        }

        @Test
        @DisplayName("UTCID06 : Report malformed MCQ JSON without changing the question")
        void rejectsMalformedJson() {
            prepareUpdate();
            Map<String, Object> before = snapshot(existing);
            IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                    () -> update(input().withAnswer("{\"answer\":")));
            assertEquals("Answer data must be valid JSON", error.getMessage());
            assertInstanceOf(JsonProcessingException.class, error.getCause());
            assertEquals(before, snapshot(existing));
            verifyNoInteractions(userRepository);
            verify(questionRepository, never()).save(any());
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.jtech.service.QuestionGrammarServiceTest#validAnswers")
        @DisplayName("UTCID06 : Accept valid MCQ answers up to 100 characters each")
        void acceptsValidAnswers(String description, String answer, String expected) throws Exception {
            prepareUpdate();
            QuestionGrammarResponse result = update(input().withAnswer(answer));
            assertEquals(objectMapper.readTree(expected), objectMapper.readTree(result.answerData()));
            assertEquals(result.answerData(), savedQuestion().getAnswerData());
        }

        @ParameterizedTest
        @EnumSource(value = Question.QuestionType.class, names = {"FILL_IN", "MATCHING"})
        @DisplayName("UTCID07 : Accept valid fill-in and matching JSON")
        void acceptsExistingNonMcqJson(Question.QuestionType type) {
            prepareUpdate();
            String json = "{\"custom\":[\"" + "あ".repeat(100) + "\",\"existing format\"]}";
            assertTrue(json.length() > 100);
            QuestionGrammarResponse result = update(input().withType(type).withAnswer("  " + json + "  "));
            assertEquals(json, result.answerData());
            assertEquals(type, result.questionType());
        }

        @ParameterizedTest
        @EnumSource(value = Question.QuestionType.class, names = {"FILL_IN", "MATCHING"})
        @DisplayName("UTCID07 : Reject malformed fill-in and matching JSON")
        void rejectsMalformedNonMcqJson(Question.QuestionType type) {
            prepareUpdate();
            assertRejected(() -> update(input().withType(type).withAnswer("{")), existing);
        }

        @Test
        @DisplayName("UTCID08 : Keep the archived status after editing")
        void updatesArchivedQuestionWithoutChangingStatus() {
            prepareUpdate();
            existing.setStatus(Question.QuestionStatus.ARCHIVED);
            assertEquals(Question.QuestionStatus.ARCHIVED, update(input()).status());
            verify(questionRepository).save(existing);
        }

        @Test
        @DisplayName("UTCID09 : Propagate a save failure")
        void propagatesSaveFailure() {
            prepareUpdate();
            DataIntegrityViolationException failure = new DataIntegrityViolationException("save failed");
            when(questionRepository.save(any())).thenThrow(failure);
            assertSame(failure, assertThrows(DataIntegrityViolationException.class, () -> update(input())));
        }
    }

    @Nested
    @DisplayName("deleteQuestionGrammar(id)")
    class DeleteQuestionGrammar {
        @Test
        @DisplayName("UTCID01 : Delete before flushing, once each")
        void deletesBeforeFlush() {
            when(questionRepository.findById(QUESTION_ID)).thenReturn(Optional.of(existing));
            service.deleteQuestionGrammar(QUESTION_ID);
            var ordered = inOrder(questionRepository);
            ordered.verify(questionRepository).findById(QUESTION_ID);
            ordered.verify(questionRepository).delete(existing);
            ordered.verify(questionRepository).flush();
            ordered.verifyNoMoreInteractions();
        }

        @Test
        @DisplayName("UTCID02 : Reject a missing question")
        void rejectsMissingQuestion() {
            when(questionRepository.findById(QUESTION_ID)).thenReturn(Optional.empty());
            assertEquals("Question not found", assertThrows(NoSuchElementException.class,
                    () -> service.deleteQuestionGrammar(QUESTION_ID)).getMessage());
            verify(questionRepository, never()).delete(any());
            verify(questionRepository, never()).flush();
        }

        @ParameterizedTest
        @EnumSource(value = Question.Skill.class, names = "GRAMMAR", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("UTCID03 : Reject questions from other skills")
        void rejectsOtherSkills(Question.Skill skill) {
            existing.setSkill(skill);
            when(questionRepository.findById(QUESTION_ID)).thenReturn(Optional.of(existing));
            assertEquals("Grammar question not found", assertThrows(NoSuchElementException.class,
                    () -> service.deleteQuestionGrammar(QUESTION_ID)).getMessage());
            verify(questionRepository, never()).delete(any());
            verify(questionRepository, never()).flush();
        }

        @Test
        @DisplayName("UTCID04 : Propagate a delete failure before flushing")
        void propagatesDeleteFailure() {
            when(questionRepository.findById(QUESTION_ID)).thenReturn(Optional.of(existing));
            DataIntegrityViolationException failure = new DataIntegrityViolationException("question in use");
            doThrow(failure).when(questionRepository).delete(existing);
            assertSame(failure, assertThrows(DataIntegrityViolationException.class,
                    () -> service.deleteQuestionGrammar(QUESTION_ID)));
            verify(questionRepository, never()).flush();
        }

        @Test
        @DisplayName("UTCID05 : Propagate a flush failure")
        void propagatesFlushFailure() {
            when(questionRepository.findById(QUESTION_ID)).thenReturn(Optional.of(existing));
            DataIntegrityViolationException failure = new DataIntegrityViolationException("question in use");
            doThrow(failure).when(questionRepository).flush();
            assertSame(failure, assertThrows(DataIntegrityViolationException.class,
                    () -> service.deleteQuestionGrammar(QUESTION_ID)));
            var ordered = inOrder(questionRepository);
            ordered.verify(questionRepository).delete(existing);
            ordered.verify(questionRepository).flush();
        }

        @Test
        @DisplayName("UTCID06 : Delete an archived grammar question")
        void deletesArchivedQuestion() {
            existing.setStatus(Question.QuestionStatus.ARCHIVED);
            when(questionRepository.findById(QUESTION_ID)).thenReturn(Optional.of(existing));
            service.deleteQuestionGrammar(QUESTION_ID);
            verify(questionRepository).delete(existing);
            verify(questionRepository).flush();
        }
    }

    @Nested
    @DisplayName("importGrammarQuestions(grammarId, file, userEmail)")
    class ImportExcel {
        private void prepare() {
            prepare(Lesson.SkillType.GRAMMAR);
        }

        private void prepare(Lesson.SkillType skill) {
            var lesson = new Lesson();
            lesson.setId(LESSON_ID);
            lesson.setSkillType(skill);
            prepareImportContext();
            when(grammarRepository.findByIdForQuestionImport(GRAMMAR_ID))
                    .thenReturn(Optional.of(Grammar.builder().id(GRAMMAR_ID).lesson(lesson).build()));
        }

        private void prepareImportContext() {
            when(grammarRepository.existsById(GRAMMAR_ID)).thenReturn(true);
            var user = new User();
            user.setUserId(USER_ID);
            when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        }

        private List<Question> importExcel(MultipartFile file) {
            prepare();
            service.importGrammarQuestions(GRAMMAR_ID, file, EMAIL);
            @SuppressWarnings("unchecked") ArgumentCaptor<List<Question>> captured = ArgumentCaptor.forClass(List.class);
            verify(questionRepository, atLeastOnce()).saveAllAndFlush(captured.capture());
            return captured.getValue();
        }

        private GrammarQuestionImportException rejectExcel(MultipartFile file) {
            var exception = assertThrows(GrammarQuestionImportException.class,
                    () -> service.importGrammarQuestions(GRAMMAR_ID, file, EMAIL));
            verifyNoInteractions(questionRepository);
            return exception;
        }

        @Test
        @DisplayName("UTCID01 : Append valid questions with the selected grammar, creator, and next display order")
        void imports100AndAppendsOrderWithTrustedContext() throws Exception {
            prepare();
            when(questionRepository.findMaxDisplayOrderByGrammarId(GRAMMAR_ID, Question.Skill.GRAMMAR)).thenReturn(20);
            var file = excelWorkbook(sheet -> {
                for (int i = 2; i < 102; i++) excelQuestion(sheet, i);
            });
            var result = service.importGrammarQuestions(GRAMMAR_ID, file, EMAIL);
            assertEquals(100, result.importedCount());
            assertTrue(result.skippedRows().isEmpty());
            @SuppressWarnings("unchecked") ArgumentCaptor<List<Question>> captured = ArgumentCaptor.forClass(List.class);
            verify(questionRepository).saveAllAndFlush(captured.capture());
            var saved = captured.getValue();
            assertEquals(21, saved.getFirst().getDisplayOrder());
            assertEquals(120, saved.getLast().getDisplayOrder());
            for (var q : saved) {
                assertEquals(GRAMMAR_ID, q.getGrammarId());
                assertEquals(LESSON_ID, q.getLessonId());
                assertEquals(USER_ID, q.getCreatedBy());
                assertEquals(Question.Skill.GRAMMAR, q.getSkill());
                assertEquals(Question.QuestionType.MCQ, q.getQuestionType());
                assertEquals(Question.QuestionStatus.ACTIVE, q.getStatus());
                assertTrue(q.getIsExerciseQuestion());
                assertNotNull(q.getCreatedAt());
                assertEquals("A", objectMapper.readTree(q.getAnswerData()).path("correctAnswer").asText());
            }
            var order = inOrder(grammarRepository, questionRepository);
            order.verify(grammarRepository).findByIdForQuestionImport(GRAMMAR_ID);
            order.verify(questionRepository).findContentsByGrammarIdAndSkill(GRAMMAR_ID, Question.Skill.GRAMMAR);
            order.verify(questionRepository).findMaxDisplayOrderByGrammarId(GRAMMAR_ID, Question.Skill.GRAMMAR);
            order.verify(questionRepository).saveAllAndFlush(anyList());
        }

        @Test
        @DisplayName("UTCID02 : Skip rows that contain only a question number")
        void imports100QuestionsAndSkipsNumberedBlankRows() throws Exception {
            var saved = importExcel(excelWorkbook(sheet -> {
                for (int i = 2; i < 102; i++) excelQuestion(sheet, i);
                sheet.createRow(102).createCell(0).setCellValue(999);
                sheet.createRow(1012).createCell(0).setCellValue(1000);
            }));
            assertEquals(100, saved.size());
            assertEquals("わたし＿＿学生です。", saved.getFirst().getContent());
            assertEquals("は", objectMapper.readTree(saved.getFirst().getAnswerData()).path("options").path("A").asText());
        }

        @Test
        @DisplayName("UTCID02 : Reject files with no questions, incomplete rows, or extra columns")
        void rejectsBlankPartialAndExtraColumnData() throws Exception {
            prepareImportContext();
            rejectExcel(excelWorkbook(sheet -> sheet.createRow(2).createCell(0).setCellValue(1)));
            rejectExcel(excelWorkbook(sheet -> sheet.createRow(2).createCell(2).setCellValue("A")));
            rejectExcel(excelWorkbook(sheet -> {
                excelQuestion(sheet, 2);
                sheet.getRow(2).createCell(9).setCellValue("extra");
            }));
        }

        @Test
        @DisplayName("UTCID03 : Accept extra whitespace in a valid column header")
        void handlesWhitespaceInHeaders() throws Exception {
            assertEquals(1, importExcel(excelWorkbook(sheet -> {
                excelQuestion(sheet, 2);
                sheet.getRow(1).getCell(6).setCellValue(" Đáp án\nđúng ");
            })).size());
        }

        @Test
        @DisplayName("UTCID03 : Reject incorrect column headers")
        void rejectsWrongHeaders() throws Exception {
            prepareImportContext();
            rejectExcel(excelWorkbook(sheet -> sheet.getRow(1).getCell(2).setCellValue("X")));
        }

        @Test
        @DisplayName("UTCID04 : Report validation errors by row and column")
        void collectsErrorsAcrossRowsWithoutShiftingMissingCells() throws Exception {
            prepareImportContext();
            var error = rejectExcel(excelWorkbook(sheet -> {
                excelQuestion(sheet, 2);
                sheet.getRow(2).removeCell(sheet.getRow(2).getCell(3));
                sheet.getRow(2).getCell(1).setCellValue("a".repeat(101));
                excelQuestion(sheet, 3);
                sheet.getRow(3).getCell(6).setCellValue("2");
                sheet.getRow(3).getCell(8).setCellValue("");
            }));
            assertEquals(4, error.getErrors().size());
            assertTrue(error.getErrors().stream().anyMatch(e -> e.row() == 3 && e.column().equals("B")));
            assertTrue(error.getErrors().stream().anyMatch(e -> e.row() == 4 && e.column().equals("Đáp án đúng")));
        }

        @Test
        @DisplayName("UTCID05 : Reject cells containing formulas")
        void rejectsFormulaCellsEvenWhenOtherwiseEmpty() throws Exception {
            prepareImportContext();
            var error = rejectExcel(excelWorkbook(sheet -> {
                excelQuestion(sheet, 2);
                sheet.getRow(2).getCell(2).setCellFormula("2+2");
                sheet.createRow(4).createCell(1).setCellFormula("\"\"");
            }));
            assertTrue(error.getErrors().stream().anyMatch(e -> e.row() == 3 && e.message().contains("công thức")));
            assertTrue(error.getErrors().stream().anyMatch(e -> e.row() == 5));
        }

        @Test
        @DisplayName("UTCID05 : Report the row and column of a cell containing an Excel error")
        void reportsExcelErrorCell() throws Exception {
            prepareImportContext();
            var error = rejectExcel(excelWorkbook(sheet -> {
                excelQuestion(sheet, 2);
                sheet.getRow(2).getCell(2).setCellErrorValue(FormulaError.DIV0.getCode());
            }));

            assertTrue(error.getErrors().contains(new RowError(3, "A",
                    "Chỉ nhập giá trị trực tiếp, không dùng công thức hoặc ô lỗi.")));
        }

        @ParameterizedTest
        @CsvSource({"Dễ,EASY", "Trung bình,MEDIUM", "Khó,HARD", "easy,EASY", "MEDIUM,MEDIUM", "HARD,HARD"})
        @DisplayName("UTCID06 : Normalize difficulty, correct answers, and numeric choices")
        void acceptsVietnameseAndEnglishDifficulty(String input, Question.Difficulty expected) throws Exception {
            var saved = importExcel(excelWorkbook(sheet -> {
                excelQuestion(sheet, 2);
                sheet.getRow(2).getCell(8).setCellValue(input);
                sheet.getRow(2).getCell(2).setCellValue(4);
                sheet.getRow(2).getCell(6).setCellValue(" a ");
            }));
            assertEquals(expected, saved.getFirst().getDifficulty());
            var answer = objectMapper.readTree(saved.getFirst().getAnswerData());
            assertEquals("4", answer.path("options").path("A").asText());
            assertEquals("A", answer.path("correctAnswer").asText());
        }

        @Test
        @DisplayName("UTCID07 : Reject missing, empty, unsupported, corrupt, or oversized files")
        void rejectsCorruptWrongExtensionEmptyAndOversizedFiles() {
            prepareImportContext();
            rejectExcel(null);
            rejectExcel(new MockMultipartFile("file", new byte[0]));
            rejectExcel(new MockMultipartFile("file", "file.xls", "", new byte[]{1}));
            rejectExcel(new MockMultipartFile("file", "file.xlsx", "", "not a workbook".getBytes()));
            var oversized = new MockMultipartFile("file", "file.xlsx", "", new byte[5 * 1024 * 1024 + 1]);
            assertEquals(413, assertThrows(ResponseStatusException.class,
                    () -> service.importGrammarQuestions(GRAMMAR_ID, oversized, EMAIL)).getStatusCode().value());
            verifyNoInteractions(questionRepository);
        }

        @Test
        @DisplayName("UTCID08 : Accept a file with exactly 500 questions")
        void acceptsMaximum500Questions() throws Exception {
            assertEquals(500, importExcel(excelWorkbook(sheet -> {
                for (int i = 2; i < 502; i++) excelQuestion(sheet, i);
            })).size());
        }

        @Test
        @DisplayName("UTCID08 : Reject a file with more than 500 questions")
        void rejectsOver500Questions() throws Exception {
            prepareImportContext();
            rejectExcel(excelWorkbook(sheet -> { for (int i = 2; i < 503; i++) excelQuestion(sheet, i); }));
        }

        @Test
        @DisplayName("UTCID08 : Reject a worksheet with data on row 10001")
        void rejectsSheetBeyondRowLimit() throws Exception {
            prepareImportContext();
            var error = rejectExcel(excelWorkbook(sheet -> {
                excelQuestion(sheet, 2);
                excelQuestion(sheet, 10_000);
            }));

            assertEquals(List.of(new RowError(0, "File", "Sheet vượt quá 10.000 dòng, vui lòng dùng mẫu gọn hơn.")),
                    error.getErrors());
        }

        @Test
        @DisplayName("UTCID09 : Reject an invalid grammar ID or a grammar that does not exist")
        void rejectsUnknownOrInvalidGrammar() {
            assertEquals(400, assertThrows(ResponseStatusException.class,
                    () -> service.importGrammarQuestions(0L, null, EMAIL)).getStatusCode().value());
            assertEquals(404, assertThrows(ResponseStatusException.class,
                    () -> service.importGrammarQuestions(GRAMMAR_ID, null, EMAIL)).getStatusCode().value());
            verifyNoInteractions(questionRepository, userRepository);
        }

        @Test
        @DisplayName("UTCID09 : Reject a grammar entry linked to a lesson from another skill")
        void rejectsGrammarFromOtherLessonSkill() throws Exception {
            prepare(Lesson.SkillType.KANJI);
            var file = excelWorkbook(sheet -> excelQuestion(sheet, 2));

            var error = assertThrows(ResponseStatusException.class,
                    () -> service.importGrammarQuestions(GRAMMAR_ID, file, EMAIL));

            assertEquals(400, error.getStatusCode().value());
            verifyNoInteractions(questionRepository);
        }

        @Test
        @DisplayName("UTCID09 : Reject an import when the user does not exist")
        void rejectsImportFromMissingUser() throws Exception {
            when(grammarRepository.existsById(GRAMMAR_ID)).thenReturn(true);
            when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());
            var file = excelWorkbook(sheet -> excelQuestion(sheet, 2));

            assertThrows(AccessDeniedException.class, () -> service.importGrammarQuestions(GRAMMAR_ID, file, EMAIL));

            verify(grammarRepository, never()).findByIdForQuestionImport(anyLong());
            verifyNoInteractions(questionRepository);
        }

        @Test
        @DisplayName("UTCID10 : Report duplicates already stored or repeated in the file and number only new questions")
        void skipsExistingAndRepeatedRowsAndAppendsOnlyNewQuestions() throws Exception {
            prepare();
            when(questionRepository.findContentsByGrammarIdAndSkill(GRAMMAR_ID, Question.Skill.GRAMMAR))
                    .thenReturn(List.of("  Mẫu\u3000câu đã có  "));
            when(questionRepository.findMaxDisplayOrderByGrammarId(GRAMMAR_ID, Question.Skill.GRAMMAR))
                    .thenReturn(65533);
            var file = excelWorkbook(sheet -> {
                excelQuestion(sheet, 2, "Mẫu câu đã có");
                excelQuestion(sheet, 4, "Câu mới");
                excelQuestion(sheet, 5, "Câu   mới");
                sheet.getRow(5).getCell(6).setCellValue("B");
                excelQuestion(sheet, 6, "Câu khác");
            });

            var result = service.importGrammarQuestions(GRAMMAR_ID, file, EMAIL);

            assertEquals(2, result.importedCount());
            assertEquals(List.of(
                    new SkippedRow(3, "Mẫu câu đã có", "Câu hỏi đã tồn tại trong mục ngữ pháp này."),
                    new SkippedRow(6, "Câu   mới", "Trùng nội dung với dòng 5 trong file.")), result.skippedRows());
            @SuppressWarnings("unchecked") ArgumentCaptor<List<Question>> captured = ArgumentCaptor.forClass(List.class);
            verify(questionRepository).saveAllAndFlush(captured.capture());
            var saved = captured.getValue();
            assertEquals(List.of("Câu mới", "Câu khác"), saved.stream().map(Question::getContent).toList());
            assertEquals(List.of(65534, 65535), saved.stream().map(Question::getDisplayOrder).toList());
        }

        @Test
        @DisplayName("UTCID11 : Report zero imports when every question already exists")
        void reportsZeroWhenEveryQuestionAlreadyExists() throws Exception {
            prepare();
            when(questionRepository.findContentsByGrammarIdAndSkill(GRAMMAR_ID, Question.Skill.GRAMMAR))
                    .thenReturn(List.of("わたし＿＿学生です。"));
            var file = excelWorkbook(sheet -> excelQuestion(sheet, 2));

            var result = service.importGrammarQuestions(GRAMMAR_ID, file, EMAIL);

            assertEquals(0, result.importedCount());
            assertEquals(List.of(new SkippedRow(3, "わたし＿＿学生です。",
                    "Câu hỏi đã tồn tại trong mục ngữ pháp này.")), result.skippedRows());
            verify(questionRepository, never()).findMaxDisplayOrderByGrammarId(anyLong(), any());
            verify(questionRepository, never()).saveAllAndFlush(anyList());
        }

        @Test
        @DisplayName("UTCID12 : Reject new questions when display order would exceed 65535")
        void rejectsOverflowBeforeSaving() throws Exception {
            prepare();
            when(questionRepository.findMaxDisplayOrderByGrammarId(GRAMMAR_ID, Question.Skill.GRAMMAR)).thenReturn(65535);
            var file = excelWorkbook(sheet -> excelQuestion(sheet, 2));
            assertEquals(400, assertThrows(ResponseStatusException.class,
                    () -> service.importGrammarQuestions(GRAMMAR_ID, file, EMAIL)).getStatusCode().value());
            verify(questionRepository, never()).saveAllAndFlush(anyList());
        }

        @Test
        @DisplayName("UTCID13 : Reject the batch when the file contains new, duplicate, and invalid rows")
        void mixedFileWithInvalidRowNeverLocksOrWrites() throws Exception {
            prepareImportContext();
            var file = excelWorkbook(sheet -> {
                excelQuestion(sheet, 2, "Câu mới");
                excelQuestion(sheet, 3, "Câu mới");
                excelQuestion(sheet, 4, "Câu có đáp án sai");
                sheet.getRow(4).getCell(6).setCellValue("E");
            });

            var error = assertThrows(GrammarQuestionImportException.class,
                    () -> service.importGrammarQuestions(GRAMMAR_ID, file, EMAIL));

            assertEquals(List.of(new RowError(5, "Đáp án đúng", "Chỉ chấp nhận một đáp án A, B, C hoặc D.")),
                    error.getErrors());
            verify(grammarRepository, never()).findByIdForQuestionImport(anyLong());
            verifyNoInteractions(questionRepository);
        }

        @Test
        @DisplayName("UTCID14 : Propagate the error when saving the batch fails")
        void propagatesBatchSaveFailure() throws Exception {
            prepare();
            var file = excelWorkbook(sheet -> excelQuestion(sheet, 2));
            var failure = new DataIntegrityViolationException("Batch save failed");
            doThrow(failure).when(questionRepository).saveAllAndFlush(anyList());

            assertSame(failure, assertThrows(DataIntegrityViolationException.class,
                    () -> service.importGrammarQuestions(GRAMMAR_ID, file, EMAIL)));
            verify(questionRepository).saveAllAndFlush(anyList());
        }
    }

    static MockMultipartFile excelWorkbook(Consumer<Sheet> fill) throws Exception {
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("Sheet 1 - Import Template");
            sheet.createRow(0).createCell(0).setCellValue("J-Tech");
            var header = sheet.createRow(1);
            String[] headers = {"STT", "Nội dung câu hỏi", "A", "B", "C", "D", "Đáp án đúng", "Giải thích", "Độ khó"};
            for (int i = 0; i < headers.length; i++) header.createCell(i).setCellValue(headers[i]);
            fill.accept(sheet);
            workbook.write(output);
            return new MockMultipartFile("file", "Form_question.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    static void excelQuestion(Sheet sheet, int index) {
        String content = index == 2 ? " わたし＿＿学生です。 " : " わたし＿＿学生です。 (" + (index - 1) + ") ";
        excelQuestion(sheet, index, content);
    }

    private static void excelQuestion(Sheet sheet, int index, String content) {
        var row = sheet.createRow(index);
        String[] data = {String.valueOf(index - 1), content, "は", "を", "に", "で", "A", "は đánh dấu chủ đề.", "Dễ"};
        for (int i = 0; i < data.length; i++) row.createCell(i).setCellValue(data[i]);
    }

    // Sources use only the agreed 100/101 text boundaries, plus required-input cases.
    static Stream<Arguments> invalidText() {
        List<Arguments> cases = new ArrayList<>();
        for (String field : List.of("content", "explanation")) {
            cases.add(Arguments.of(field, "null", null));
            cases.add(Arguments.of(field, "empty", ""));
            cases.add(Arguments.of(field, "spaces", "   "));
            cases.add(Arguments.of(field, "tab", "\t"));
            cases.add(Arguments.of(field, "newline", "\n"));
            for (String letter : List.of("x", "ế", "あ")) {
                cases.add(Arguments.of(field, "101 " + letter, letter.repeat(101)));
            }
        }
        return cases.stream();
    }

    static Stream<Arguments> validText() {
        List<Arguments> cases = new ArrayList<>();
        for (String field : List.of("content", "explanation")) {
            for (String letter : List.of("x", "ế", "あ")) {
                cases.add(Arguments.of(field, "100 " + letter, letter.repeat(100)));
                cases.add(Arguments.of(field, "trim 100 " + letter, " \t" + letter.repeat(100) + "\n "));
            }
        }
        return cases.stream();
    }

    static Stream<Arguments> questionVariants() {
        List<Arguments> cases = new ArrayList<>();
        for (Question.QuestionType type : Question.QuestionType.values()) {
            for (Question.Difficulty difficulty : Question.Difficulty.values()) {
                for (boolean exercise : List.of(true, false)) {
                    cases.add(Arguments.of(type, difficulty, exercise));
                }
            }
        }
        return cases.stream();
    }

    static Stream<Arguments> invalidAnswers() {
        List<Arguments> cases = new ArrayList<>();
        cases.add(Arguments.of("answerData null", null));
        cases.add(Arguments.of("answerData empty", ""));
        cases.add(Arguments.of("answerData blank", " \t\n "));
        for (String json : List.of("null", "123", "true", "\"answer\"", "{}", "[]",
                "{\"correctAnswer\":\"A\"}", "{\"options\":[],\"correctAnswer\":\"A\"}")) {
            cases.add(Arguments.of("wrong MCQ structure: " + json, json));
        }
        for (String key : List.of("A", "B", "C", "D")) {
            Map<String, Object> missing = options();
            missing.remove(key);
            cases.add(Arguments.of("missing option " + key, mcq(missing, "A")));
            for (Object value : new Object[]{null, "", "   ", "\t", "\n", 123, true, Map.of("text", "answer"), List.of("answer")}) {
                Map<String, Object> invalid = options();
                invalid.put(key, value);
                cases.add(Arguments.of("option " + key + " invalid: " + String.valueOf(value), mcq(invalid, "A")));
            }
            for (String letter : List.of("x", "ế", "あ")) {
                Map<String, Object> tooLong = options();
                tooLong.put(key, letter.repeat(101));
                cases.add(Arguments.of("option " + key + " 101 " + letter, mcq(tooLong, "A")));
            }
        }
        cases.add(Arguments.of("missing correctAnswer", json(Map.of("options", options()))));
        for (Object correct : new Object[]{null, "", " ", "E", "a", 1, true, List.of("A"), Map.of("key", "A")}) {
            cases.add(Arguments.of("invalid correctAnswer: " + String.valueOf(correct), mcq(options(), correct)));
        }
        return cases.stream();
    }

    static Stream<Arguments> validAnswers() {
        List<Arguments> cases = new ArrayList<>();
        for (String key : List.of("A", "B", "C", "D")) {
            String ordinary = mcq(options(), key);
            cases.add(Arguments.of("correct answer " + key, ordinary, ordinary));
            for (String letter : List.of("x", "ế", "あ")) {
                Map<String, Object> boundary = options();
                boundary.put(key, letter.repeat(100));
                String expected = mcq(boundary, key);
                cases.add(Arguments.of("option " + key + " 100 " + letter, expected, expected));
                boundary.put(key, " \t" + letter.repeat(100) + "\n ");
                cases.add(Arguments.of("trim option " + key + " 100 " + letter, mcq(boundary, key), expected));
            }
        }
        Map<String, Object> all = options();
        all.replaceAll((key, value) -> "あ".repeat(100));
        String longJson = mcq(all, "D");
        cases.add(Arguments.of("all options 100; total JSON > 100", longJson, longJson));
        return cases.stream();
    }

    private void prepareCreate() {
        prepareCreate(GRAMMAR_ID);
    }

    private void prepareCreate(long grammarId) {
        Lesson lesson = new Lesson();
        lesson.setId(LESSON_ID);
        lesson.setSkillType(Lesson.SkillType.GRAMMAR);
        Grammar grammar = Grammar.builder().id(grammarId).lesson(lesson).build();
        // Lenient lookups allow validation to move earlier without weakening no-save assertions.
        lenient().when(lessonRepository.findById(LESSON_ID)).thenReturn(Optional.of(lesson));
        lenient().when(grammarRepository.findByIdForQuestionImport(grammarId)).thenReturn(Optional.of(grammar));
        prepareUserAndSave();
    }

    private void prepareUpdate() {
        lenient().when(questionRepository.findById(QUESTION_ID)).thenReturn(Optional.of(existing));
        prepareUserAndSave();
    }

    private void prepareUserAndSave() {
        User user = new User();
        user.setUserId(USER_ID);
        user.setEmail(EMAIL);
        lenient().when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        // Returning the entity exposes accidental acceptance rather than a mock-induced mapping NPE.
        lenient().when(questionRepository.save(any(Question.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private QuestionGrammarResponse create(Input input) {
        return create(GRAMMAR_ID, input);
    }

    private QuestionGrammarResponse create(long grammarId, Input input) {
        return service.createQuestionGrammar(new QuestionGrammarCreateRequest(input.type(), LESSON_ID,
                grammarId, input.content(), input.explanation(), input.answer(), input.difficulty(),
                input.exercise(), input.order()), EMAIL);
    }

    private QuestionGrammarResponse update(Input input) {
        return service.updateQuestionGrammar(QUESTION_ID, new QuestionGrammarUpdateRequest(input.type(),
                input.content(), input.explanation(), input.answer(), input.difficulty(), input.order()), EMAIL);
    }

    private void assertRejected(Executable action, Question unchanged) {
        Map<String, Object> before = unchanged == null ? null : snapshot(unchanged);
        assertAll(
                () -> {
                    IllegalArgumentException error = assertThrows(IllegalArgumentException.class, action);
                    assertNotNull(error.getMessage());
                    assertFalse(error.getMessage().isBlank(), "Validation must identify invalid input");
                },
                () -> verify(questionRepository, never()).save(any()),
                () -> {
                    if (unchanged != null) assertEquals(before, snapshot(unchanged), "Rejected update must not mutate entity");
                });
    }

    private Question savedQuestion() {
        ArgumentCaptor<Question> captor = ArgumentCaptor.forClass(Question.class);
        verify(questionRepository).save(captor.capture());
        return captor.getValue();
    }

    private static void assertWithin(LocalDateTime value, LocalDateTime before, LocalDateTime after) {
        assertNotNull(value);
        assertFalse(value.isBefore(before));
        assertFalse(value.isAfter(after));
    }

    private static Question question(long id) {
        Question value = new Question();
        value.setId(id);
        value.setSkill(Question.Skill.GRAMMAR);
        value.setQuestionType(Question.QuestionType.FILL_IN);
        value.setLessonId(LESSON_ID);
        value.setGrammarId(GRAMMAR_ID);
        value.setListeningExerciseId(50L);
        value.setConjugationFormId(60L);
        value.setContent("Nội dung cũ");
        value.setMediaUrl("https://example.com/old.mp4");
        value.setMediaPublicId("old-video");
        value.setExplanation("Giải thích cũ");
        value.setAnswerData("{\"custom\":[\"old answer\"]}");
        value.setDifficulty(Question.Difficulty.EASY);
        value.setIsExerciseQuestion(false);
        value.setDisplayOrder(5);
        value.setStatus(Question.QuestionStatus.ACTIVE);
        value.setCreatedBy(70L);
        value.setUpdatedBy(80L);
        value.setCreatedAt(CREATED_AT);
        value.setUpdatedAt(UPDATED_AT);
        return value;
    }

    private static QuestionGrammarResponse response(Question value) {
        return new QuestionGrammarResponse(value.getId(), value.getSkill(), value.getQuestionType(),
                value.getLessonId(), value.getGrammarId(), value.getContent(), value.getMediaUrl(),
                value.getExplanation(), value.getAnswerData(), value.getDifficulty(), value.getIsExerciseQuestion(),
                value.getDisplayOrder(), value.getStatus(), value.getCreatedBy(), value.getUpdatedBy(),
                value.getCreatedAt(), value.getUpdatedAt());
    }

    private static Map<String, Object> immutableFields(Question value) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("id", value.getId());
        fields.put("skill", value.getSkill());
        fields.put("lessonId", value.getLessonId());
        fields.put("grammarId", value.getGrammarId());
        fields.put("listeningExerciseId", value.getListeningExerciseId());
        fields.put("conjugationFormId", value.getConjugationFormId());
        fields.put("mediaUrl", value.getMediaUrl());
        fields.put("mediaPublicId", value.getMediaPublicId());
        fields.put("exercise", value.getIsExerciseQuestion());
        fields.put("status", value.getStatus());
        fields.put("createdBy", value.getCreatedBy());
        fields.put("createdAt", value.getCreatedAt());
        return fields;
    }

    private static Map<String, Object> snapshot(Question value) {
        Map<String, Object> fields = immutableFields(value);
        fields.put("type", value.getQuestionType());
        fields.put("content", value.getContent());
        fields.put("explanation", value.getExplanation());
        fields.put("answer", value.getAnswerData());
        fields.put("difficulty", value.getDifficulty());
        fields.put("order", value.getDisplayOrder());
        fields.put("updatedBy", value.getUpdatedBy());
        fields.put("updatedAt", value.getUpdatedAt());
        return fields;
    }

    private static Map<String, Object> options() {
        return new LinkedHashMap<>(Map.of("A", "猫", "B", "犬", "C", "鳥", "D", "魚"));
    }

    private static String mcq(Map<String, Object> options, Object correct) {
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("options", options);
        answer.put("correctAnswer", correct);
        return json(answer);
    }

    private static String json(Object value) {
        try {
            return new ObjectMapper().writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new AssertionError("Invalid test fixture", exception);
        }
    }

    private static Input input() {
        return new Input(Question.QuestionType.MCQ, "Nội dung", "Giải thích", VALID_ANSWER,
                Question.Difficulty.MEDIUM, true, 1);
    }

    private record Input(Question.QuestionType type, String content, String explanation, String answer,
                         Question.Difficulty difficulty, boolean exercise, Integer order) {
        Input withText(String field, String value) {
            return new Input(type, field.equals("content") ? value : content,
                    field.equals("explanation") ? value : explanation, answer, difficulty, exercise, order);
        }

        Input withAnswer(String value) {
            return new Input(type, content, explanation, value, difficulty, exercise, order);
        }

        Input withOrder(Integer value) {
            return new Input(type, content, explanation, answer, difficulty, exercise, value);
        }

        Input withType(Question.QuestionType value) {
            return new Input(value, content, explanation, answer, difficulty, exercise, order);
        }
    }
}
