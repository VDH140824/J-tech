package com.jtech.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jtech.repository.UserRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** Mini test Từ vựng: chấm điểm trên server, câu gửi cho học viên không kèm đáp án. */
class StudentVocabularyMiniTestServiceTest {

    private final StudentVocabularyMiniTestService service = new StudentVocabularyMiniTestService(
        mock(JdbcTemplate.class), mock(UserRepository.class), new ObjectMapper(), mock(LearningActivityService.class));

    private StudentVocabularyMiniTestService.QuestionRow mcq(long id) {
        return new StudentVocabularyMiniTestService.QuestionRow(id, "MCQ", "先生", "先生: giáo viên",
            "{\"options\":[\"giáo viên\",\"học sinh\",\"bác sĩ\"],\"correctAnswer\":\"giáo viên\",\"matches\":{}}");
    }

    @Test
    @DisplayName("Câu gửi cho học viên có lựa chọn nhưng không kèm đáp án")
    void toQuestion_hidesAnswer() {
        var question = service.toQuestion(mcq(1));
        assertEquals(3, question.options().size());
        assertEquals("giáo viên", question.options().getFirst().key());
    }

    @Test
    @DisplayName("Chấm điểm: đúng, sai, bỏ trống; điền đáp án bỏ qua khoảng trắng và chữ toàn khổ")
    void grade_countsCorrectAnswers() {
        var fill = new StudentVocabularyMiniTestService.QuestionRow(2L, "FILL_IN", "せんせい", null,
            "{\"options\":[],\"correctAnswer\":\"sensei\",\"matches\":{}}");
        var matching = new StudentVocabularyMiniTestService.QuestionRow(3L, "MATCHING", "Nối", null,
            "{\"options\":[],\"correctAnswer\":\"\",\"matches\":{\"猫\":\"mèo\",\"犬\":\"chó\"}}");
        var result = service.grade(List.of(mcq(1), fill, matching, mcq(4)),
            Map.of("1", "giáo viên", "2", " ＳＥＮＳＥＩ ", "3", "{\"犬\":\"chó\",\"猫\":\"mèo\"}"));
        assertEquals(3, result.correctCount());
        assertEquals(new BigDecimal("75.00"), result.score());
        assertFalse(result.results().get(3).correct());
        assertEquals("giáo viên", result.results().get(3).correctAnswer());
    }
}
