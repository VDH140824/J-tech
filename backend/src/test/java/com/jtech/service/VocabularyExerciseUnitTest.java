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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;

/** Bài tập Từ vựng: chỉ là câu hỏi is_exercise_question = TRUE của bài học (giống Bài tập Ngữ pháp). */
class VocabularyExerciseUnitTest {

    private static final long LESSON = 2L;

    private final VocabularyTestQuestionRepository questions = mock(VocabularyTestQuestionRepository.class);
    private final LessonRepository lessons = mock(LessonRepository.class);
    private final VocabularyService vocabulary = mock(VocabularyService.class);
    private final ObjectMapper json = new ObjectMapper();
    private final Authentication auth = mock(Authentication.class);
    private final VocabularyExerciseService service =
        new VocabularyExerciseService(questions, lessons, vocabulary, json,
            mock(com.jtech.repository.VocabularyTestRepository.class),
            mock(com.jtech.repository.VocabularyTestQuestionLinkRepository.class));

    private VocabularyExerciseRequest.Question mcq(List<String> options, String answer) {
        return new VocabularyExerciseRequest.Question(VocabularyTestQuestion.Type.MCQ, "Chọn nghĩa của 先生", "先生: giáo viên",
            VocabularyTestQuestion.Difficulty.EASY, options, answer, Map.of());
    }

    private VocabularyTestQuestion question(long id, VocabularyTestQuestion.Type type, String answer) throws Exception {
        var q = new VocabularyTestQuestion();
        q.setId(id);
        q.setLessonId(LESSON);
        q.setSkill(VocabularyTestQuestion.Skill.VOCABULARY);
        q.setExerciseQuestion(true);
        q.setQuestionType(type);
        q.setContent("Câu " + id);
        q.setAnswerData(json.writeValueAsString(type == VocabularyTestQuestion.Type.MCQ
            ? new VocabularyExerciseService.AnswerData(List.of("giáo viên", "học sinh"), answer, Map.of())
            : new VocabularyExerciseService.AnswerData(List.of(), answer, Map.of())));
        return q;
    }

    private List<VocabularyTestQuestion> fiveFillIn() throws Exception {
        var list = new ArrayList<VocabularyTestQuestion>();
        for (long id = 1; id <= 5; id++) list.add(question(id, VocabularyTestQuestion.Type.FILL_IN, "せんせい"));
        when(questions.findExerciseQuestions(LESSON)).thenReturn(list);
        return list;
    }

    @Test
    @DisplayName("createExerciseQuestion/UTCID01: câu mới là câu bài tập TRUE, xếp cuối danh sách")
    void create_marksExerciseQuestionAndAppends() {
        when(questions.maxExerciseDisplayOrder(LESSON)).thenReturn(4);
        when(questions.saveAndFlush(any())).thenAnswer(i -> {
            VocabularyTestQuestion q = i.getArgument(0);
            q.setId(9L);
            return q;
        });
        var saved = service.create(LESSON, mcq(List.of("giáo viên", "học sinh", "bác sĩ"), "giáo viên"), auth);
        verify(vocabulary).lockLesson(LESSON, auth);
        verify(questions).saveAndFlush(argThat(q -> Boolean.TRUE.equals(q.getExerciseQuestion())
            && q.getSkill() == VocabularyTestQuestion.Skill.VOCABULARY && q.getLessonId() == LESSON
            && q.getDisplayOrder() == 5));
        assertEquals("giáo viên", saved.correctAnswer());
    }

    @Test
    @DisplayName("createExerciseQuestion/UTCID02: đáp án trùng nhau thì báo lỗi")
    void create_rejectsDuplicateOptions() {
        assertThrows(IllegalArgumentException.class,
            () -> service.create(LESSON, mcq(List.of("giáo viên", "Giáo viên "), "giáo viên"), auth));
        verify(questions, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("createExerciseQuestion/UTCID03: đáp án đúng không nằm trong các lựa chọn thì báo lỗi")
    void create_rejectsMissingCorrectAnswer() {
        assertThrows(IllegalArgumentException.class,
            () -> service.create(LESSON, mcq(List.of("giáo viên", "học sinh"), "bác sĩ"), auth));
    }

    @Test
    @DisplayName("updateExerciseQuestion/UTCID01: sửa nội dung câu bài tập")
    void update_changesContent() throws Exception {
        var q = question(3L, VocabularyTestQuestion.Type.MCQ, "giáo viên");
        when(questions.findById(3L)).thenReturn(Optional.of(q));
        when(questions.saveAndFlush(q)).thenReturn(q);
        service.update(3L, mcq(List.of("giáo viên", "học sinh"), "học sinh"), auth);
        assertEquals("Chọn nghĩa của 先生", q.getContent());
        assertTrue(q.getAnswerData().contains("\"correctAnswer\":\"học sinh\""));
    }

    @Test
    @DisplayName("updateExerciseQuestion/UTCID02: câu kiểm tra của Ngân hàng (FALSE) không sửa ở đây")
    void update_rejectsBankQuestion() throws Exception {
        var q = question(3L, VocabularyTestQuestion.Type.MCQ, "giáo viên");
        q.setExerciseQuestion(false);
        when(questions.findById(3L)).thenReturn(Optional.of(q));
        assertThrows(ResponseStatusException.class,
            () -> service.update(3L, mcq(List.of("giáo viên", "học sinh"), "học sinh"), auth));
    }

    @Test
    @DisplayName("archiveExerciseQuestion/UTCID01: xóa câu bài tập là chuyển Lưu trữ")
    void archive_setsArchived() throws Exception {
        var q = question(3L, VocabularyTestQuestion.Type.MCQ, "giáo viên");
        when(questions.findById(3L)).thenReturn(Optional.of(q));
        service.archive(3L, auth);
        assertEquals(VocabularyTestQuestion.Status.ARCHIVED, q.getStatus());
        verify(questions).save(q);
    }

    @Test
    @DisplayName("studentExercise/UTCID01: mỗi lượt lấy ngẫu nhiên 5 câu bài tập của bài, không kèm đáp án")
    void studentExercise_returnsQuestions() throws Exception {
        var pool = new ArrayList<VocabularyTestQuestion>();
        for (long id = 1; id <= 7; id++) pool.add(question(id, VocabularyTestQuestion.Type.FILL_IN, "せんせい"));
        when(questions.findExerciseQuestions(LESSON)).thenReturn(pool);
        var lesson = new Lesson();
        lesson.setTitle("Bài 1: Chào hỏi");
        when(lessons.findById(LESSON)).thenReturn(Optional.of(lesson));
        var exercise = service.studentExercise(LESSON, auth);
        assertEquals(5, exercise.questions().size());
        assertEquals(5, exercise.questions().stream().map(q -> q.id()).distinct().count());
        assertTrue(exercise.questions().stream().allMatch(q -> q.id() >= 1 && q.id() <= 7));
        assertEquals("Bài 1: Chào hỏi", exercise.title());
    }

    @Test
    @DisplayName("studentExercise/UTCID02: bài chưa có câu bài tập thì báo không tìm thấy")
    void studentExercise_emptyLesson() {
        when(questions.findExerciseQuestions(LESSON)).thenReturn(List.of());
        assertThrows(ResponseStatusException.class, () -> service.studentExercise(LESSON, auth));
    }

    @Test
    @DisplayName("submitExercise/UTCID01: chấm điểm trên server, câu bỏ trống tính sai, nộp là hoàn thành")
    void submit_gradesAndCompletes() throws Exception {
        fiveFillIn();
        var result = service.submitExercise(LESSON, List.of(1L, 2L, 3L, 4L, 5L),
            Map.of("1", "せんせい", "2", " ＳＥＮＳＥＩ ", "3", "せんせい", "4", "sai"), auth);
        assertEquals(2, result.correctCount());
        assertEquals(new BigDecimal("40.00"), result.score());
        assertTrue(result.passed());
    }

    @Test
    @DisplayName("submitExercise/UTCID02: câu đã phát không còn trong bài tập (bị xóa) thì báo lỗi")
    void submit_rejectsChangedQuestionSet() throws Exception {
        fiveFillIn();
        assertThrows(IllegalStateException.class,
            () -> service.submitExercise(LESSON, List.of(1L, 2L, 9L), Map.of(), auth));
    }

    @Test
    @DisplayName("submitExercise/UTCID03: câu trả lời không thuộc bài tập thì báo lỗi")
    void submit_rejectsForeignAnswer() throws Exception {
        fiveFillIn();
        assertThrows(IllegalArgumentException.class,
            () -> service.submitExercise(LESSON, List.of(1L, 2L, 3L, 4L, 5L), Map.of("99", "x"), auth));
    }
}
