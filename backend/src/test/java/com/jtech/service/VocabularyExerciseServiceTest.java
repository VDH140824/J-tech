package com.jtech.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jtech.dto.request.VocabularyExerciseRequest;
import com.jtech.entity.Lesson;
import com.jtech.entity.VocabularyTestQuestion;
import com.jtech.repository.LessonRepository;
import com.jtech.repository.VocabularyTestQuestionRepository;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;

/** Bài tập Từ vựng theo thiết kế mới: các câu is_exercise_question = TRUE của bài học, không có đề. */
class VocabularyExerciseServiceTest {

    private final VocabularyTestQuestionRepository questions = mock(
        VocabularyTestQuestionRepository.class
    );
    private final LessonRepository lessons = mock(LessonRepository.class);
    private final VocabularyService vocabulary = mock(VocabularyService.class);
    private final ObjectMapper json = new ObjectMapper();
    private final Authentication auth = mock(Authentication.class);
    private final VocabularyExerciseService service = new VocabularyExerciseService(
        questions,
        lessons,
        vocabulary,
        json,
        mock(com.jtech.repository.VocabularyTestRepository.class),
        mock(com.jtech.repository.VocabularyTestQuestionLinkRepository.class)
    );

    private VocabularyTestQuestion fillIn(long id, String answer) throws Exception {
        var question = new VocabularyTestQuestion();
        question.setId(id);
        question.setLessonId(2L);
        question.setSkill(VocabularyTestQuestion.Skill.VOCABULARY);
        question.setExerciseQuestion(true);
        question.setQuestionType(VocabularyTestQuestion.Type.FILL_IN);
        question.setAnswerData(json.writeValueAsString(
            new VocabularyExerciseService.AnswerData(List.of(), answer, Map.of())
        ));
        return question;
    }

    @Test
    void studentReceivesQuestionsWithoutAnswersAndGetsGradedAfterSubmitting() throws Exception {
        when(questions.findExerciseQuestions(2L)).thenReturn(List.of());
        assertThrows(ResponseStatusException.class, () -> service.studentExercise(2L, auth));
        var question = new VocabularyTestQuestion();
        question.setId(8L);
        question.setQuestionType(VocabularyTestQuestion.Type.MCQ);
        question.setContent("猫");
        question.setExplanation("猫 nghĩa là mèo");
        question.setAnswerData(json.writeValueAsString(
            new VocabularyExerciseService.AnswerData(List.of("mèo", "chó"), "mèo", Map.of())
        ));
        when(questions.findExerciseQuestions(2L)).thenReturn(List.of(question));
        var lesson = new Lesson();
        lesson.setTitle("Bài 1");
        when(lessons.findById(2L)).thenReturn(Optional.of(lesson));
        var payload = json.valueToTree(service.studentExercise(2L, auth)).get("questions").get(0);
        assertEquals(2, payload.get("options").size());
        assertFalse(payload.has("correctAnswer"));
        assertFalse(payload.has("explanation"));
        assertFalse(payload.has("matches"));
        assertThrows(IllegalStateException.class, () -> service.submitExercise(2L, List.of(7L), Map.of(), auth));
        assertThrows(IllegalArgumentException.class, () -> service.submitExercise(2L, List.of(8L, 8L), Map.of(), auth));
        assertEquals(new BigDecimal("100.00"), service.submitExercise(2L, List.of(8L), Map.of("8", "mèo"), auth).score());
        assertFalse(service.submitExercise(2L, List.of(8L), Map.of("8", "chó"), auth).questions().getFirst().correct());
    }

    private VocabularyExerciseRequest.Question input(
        VocabularyTestQuestion.Type type,
        List<String> options,
        String answer,
        Map<String, String> pairs
    ) {
        return new VocabularyExerciseRequest.Question(
            type,
            "日本語",
            "Giải thích",
            VocabularyTestQuestion.Difficulty.EASY,
            options,
            answer,
            pairs
        );
    }

    @Test
    void rejectsDuplicateChoicesAndMissingCorrectAnswer() {
        assertThrows(IllegalArgumentException.class, () ->
            service.validateAnswer(
                input(VocabularyTestQuestion.Type.MCQ, List.of("Ａ", "A"), "A", Map.of())
            )
        );
        assertThrows(IllegalArgumentException.class, () ->
            service.validateAnswer(
                input(VocabularyTestQuestion.Type.MCQ, List.of("A", "B"), "C", Map.of())
            )
        );
        assertThrows(IllegalArgumentException.class, () ->
            service.validateAnswer(
                input(VocabularyTestQuestion.Type.FILL_IN, List.of(), " ", Map.of())
            )
        );
    }

    @Test
    void validatesMatchingPairsAndGradesIndependentOfPairOrder() {
        var data = service.validateAnswer(
            input(
                VocabularyTestQuestion.Type.MATCHING,
                List.of(),
                "",
                Map.of("猫", "mèo", "犬", "chó")
            )
        );
        assertTrue(
            service.matches(
                VocabularyTestQuestion.Type.MATCHING,
                data,
                "{\"犬\":\"chó\",\"猫\":\"mèo\"}"
            )
        );
        assertFalse(
            service.matches(
                VocabularyTestQuestion.Type.MATCHING,
                data,
                "{\"猫\":\"chó\",\"犬\":\"mèo\"}"
            )
        );
        assertFalse(
            service.matches(VocabularyTestQuestion.Type.MATCHING, data, "invalid-json")
        );
        assertFalse(
            service.matches(VocabularyTestQuestion.Type.MATCHING, data, "{\"猫\":\"mèo\"}")
        );
        assertThrows(IllegalArgumentException.class, () ->
            service.validateAnswer(
                input(
                    VocabularyTestQuestion.Type.MATCHING,
                    List.of(),
                    "",
                    Map.of("猫", "mèo", "犬", "mèo")
                )
            )
        );
    }

    @Test
    void fillInNormalizesWidthCaseAndWhitespaceButNotWrongWords() {
        var data = new VocabularyExerciseService.AnswerData(List.of(), "API Test", Map.of());
        assertTrue(
            service.matches(VocabularyTestQuestion.Type.FILL_IN, data, " ＡＰＩ   test ")
        );
        assertFalse(service.matches(VocabularyTestQuestion.Type.FILL_IN, data, "different"));
        assertFalse(service.matches(VocabularyTestQuestion.Type.FILL_IN, data, null));
    }

    @Test
    void calculatesScoreOnServerAndTreatsMissingAnswersAsWrong() throws Exception {
        List<VocabularyTestQuestion> items = new ArrayList<>();
        for (long id = 1; id <= 5; id++) items.add(fillIn(id, "正解"));
        when(questions.findExerciseQuestions(2L)).thenReturn(items);
        var result = service.preview(
            2L,
            Map.of("1", "正解", "2", "正解", "3", "正解", "4", "正解"),
            auth
        );
        assertEquals(new BigDecimal("80.00"), result.score());
        assertEquals(4, result.correctCount());
        assertTrue(result.passed());
        assertThrows(IllegalArgumentException.class, () ->
            service.preview(2L, Map.of("999", "正解"), auth)
        );
    }

    @Test
    void archiveOnlyChangesTheQuestionStatus() throws Exception {
        var question = fillIn(5L, "正解");
        question.setStatus(VocabularyTestQuestion.Status.ACTIVE);
        when(questions.findById(5L)).thenReturn(Optional.of(question));
        service.archive(5L, auth);
        assertEquals(VocabularyTestQuestion.Status.ARCHIVED, question.getStatus());
        verify(questions).save(question);
        verify(questions, never()).delete(any());
    }

    @Test
    void cannotChangeAQuestionThatIsNotAVocabularyExerciseQuestion() throws Exception {
        var testQuestion = fillIn(6L, "正解");
        testQuestion.setExerciseQuestion(false);
        var kanji = fillIn(7L, "正解");
        kanji.setSkill(VocabularyTestQuestion.Skill.KANJI);
        when(questions.findById(6L)).thenReturn(Optional.of(testQuestion));
        when(questions.findById(7L)).thenReturn(Optional.of(kanji));
        assertThrows(ResponseStatusException.class, () -> service.archive(6L, auth));
        assertThrows(ResponseStatusException.class, () -> service.archive(7L, auth));
        verify(questions, never()).save(any());
    }
}
