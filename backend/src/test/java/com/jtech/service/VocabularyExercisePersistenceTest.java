package com.jtech.service;

import static org.junit.jupiter.api.Assertions.*;

import com.jtech.dto.request.VocabularyExerciseRequest;
import com.jtech.entity.*;
import com.jtech.repository.*;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.transaction.annotation.Transactional;

// Opt-in local MySQL check (-Djtech.integration=true). All inserted test content is rolled back.
// Bài tập Từ vựng = các câu is_exercise_question = TRUE của bài học, không có đề trong bảng test.
@SpringBootTest
@Transactional
@EnabledIfSystemProperty(named = "jtech.integration", matches = "true")
class VocabularyExercisePersistenceTest {

    @Autowired
    VocabularyExerciseService service;

    @Autowired
    CourseRepository courses;

    @Autowired
    ChapterRepository chapters;

    @Autowired
    LessonRepository lessons;

    @Autowired
    VocabularyTestQuestionRepository questions;

    @Autowired
    @org.springframework.beans.factory.annotation.Qualifier("requestMappingHandlerMapping")
    org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping mappings;

    @Test
    void createsListsGradesAndArchivesExerciseQuestionsUsingExistingSchema() {
        assertTrue(
            mappings
                .getHandlerMethods()
                .keySet()
                .stream()
                .anyMatch(mapping ->
                    mapping
                        .getPatternValues()
                        .contains("/moderator/vocabulary/lessons/{lessonId}/exercise-questions")
                )
        );
        var course = new Course();
        course.setCode("TST" + UUID.randomUUID().toString().substring(0, 8));
        course.setName("Exercise integration check");
        course.setDisplayOrder(1);
        course.setStatus(Course.Status.DRAFT);
        courses.saveAndFlush(course);
        var chapter = new Chapter();
        chapter.setCourse(course);
        chapter.setChapterNo(1);
        chapter.setTitle("Test chapter");
        chapter.setDisplayOrder(1);
        chapter.setStatus(Course.Status.DRAFT);
        chapters.saveAndFlush(chapter);
        var lesson = new Lesson();
        lesson.setChapter(chapter);
        lesson.setLessonNo(1);
        lesson.setTitle("Test lesson");
        lesson.setDisplayOrder(1);
        lesson.setSkillType(Lesson.SkillType.VOCABULARY);
        lesson.setStatus(Course.Status.DRAFT);
        lessons.saveAndFlush(lesson);
        var authentication = new UsernamePasswordAuthenticationToken(
            "integration-test",
            "",
            List.of(new SimpleGrantedAuthority("ROLE_MODERATOR"))
        );

        var mcq = service.create(
            lesson.getId(),
            new VocabularyExerciseRequest.Question(
                VocabularyTestQuestion.Type.MCQ,
                "猫 nghĩa là gì?",
                "猫 là mèo",
                VocabularyTestQuestion.Difficulty.EASY,
                List.of("Mèo", "Chó"),
                "Mèo",
                Map.of()
            ),
            authentication
        );
        var matching = service.create(
            lesson.getId(),
            new VocabularyExerciseRequest.Question(
                VocabularyTestQuestion.Type.MATCHING,
                "Nối từ",
                "Giải thích nối",
                VocabularyTestQuestion.Difficulty.EASY,
                List.of(),
                "",
                Map.of("猫", "Mèo", "犬", "Chó")
            ),
            authentication
        );
        var saved = questions.findById(mcq.id()).orElseThrow();
        assertTrue(saved.getExerciseQuestion());
        assertEquals(VocabularyTestQuestion.Skill.VOCABULARY, saved.getSkill());
        assertEquals(2, service.list(lesson.getId(), authentication).size());

        Map<String, String> answers = new HashMap<>();
        answers.put(mcq.id().toString(), "Mèo");
        answers.put(matching.id().toString(), "{\"犬\":\"Chó\",\"猫\":\"Mèo\"}");
        var result = service.preview(lesson.getId(), answers, authentication);
        assertEquals(new BigDecimal("100.00"), result.score());
        assertTrue(result.passed());

        service.archive(mcq.id(), authentication);
        assertEquals(
            VocabularyTestQuestion.Status.ARCHIVED,
            questions.findById(mcq.id()).orElseThrow().getStatus()
        );
        assertEquals(1, service.list(lesson.getId(), authentication).size());
    }
}
