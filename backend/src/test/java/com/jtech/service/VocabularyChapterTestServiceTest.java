package com.jtech.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jtech.dto.request.VocabularyChapterTestRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jtech.entity.*;
import com.jtech.repository.*;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VocabularyChapterTestServiceTest {

    private final ChapterRepository chapters = mock(ChapterRepository.class);
    private final LessonRepository lessons = mock(LessonRepository.class);
    private final VocabularyTestRepository tests = mock(VocabularyTestRepository.class);
    private final VocabularyTestQuestionRepository questions = mock(
        VocabularyTestQuestionRepository.class
    );
    private final VocabularyTestQuestionLinkRepository links = mock(
        VocabularyTestQuestionLinkRepository.class
    );
    private final VocabularyExerciseService exercises = mock(VocabularyExerciseService.class);
    private final VocabularyChapterTestService service = new VocabularyChapterTestService(
        chapters,
        lessons,
        tests,
        questions,
        links,
        mock(VocabularyService.class),
        exercises,
        new ObjectMapper()
    );

    @BeforeEach
    void setup() {
        when(chapters.findForUpdate(1L)).thenReturn(Optional.of(new Chapter()));
    }

    private VocabularyChapterTestRequest input(List<Long> ids) {
        return new VocabularyChapterTestRequest(
            "Vocab chương 1",
            "",
            20,
            new BigDecimal("70"),
            VocabularyTest.Status.DRAFT,
            ids
        );
    }

    @Test
    void chapterTestUsesTheFortyQuestionCombinedTestWithoutAppendingVocabulary() {
        var course = new Course();
        course.setStatus(Course.Status.PUBLISHED);
        var chapter = new Chapter();
        chapter.setId(1L);
        chapter.setCourse(course);
        chapter.setStatus(Course.Status.PUBLISHED);
        when(chapters.findById(1L)).thenReturn(Optional.of(chapter));

        var test = new VocabularyTest();
        test.setId(10L);
        test.setTestType(VocabularyTest.Type.CHAPTER_TEST);
        test.setSkill(VocabularyTest.Skill.ALL);
        test.setStatus(VocabularyTest.Status.PUBLISHED);
        test.setTitle("Test chương");
        test.setDurationMinutes(30);
        test.setPassingScore(new BigDecimal("70"));
        when(tests.findByChapterIdAndTestTypeAndSkillOrderByIdDesc(
            1L,
            VocabularyTest.Type.CHAPTER_TEST,
            VocabularyTest.Skill.ALL
        )).thenReturn(List.of(test));

        var lesson = new Lesson();
        lesson.setId(5L);
        lesson.setStatus(Course.Status.PUBLISHED);
        when(lessons.findByChapterIdAndStatusOrderByDisplayOrderAscLessonNoAscIdAsc(
            1L,
            Course.Status.PUBLISHED
        )).thenReturn(List.of(lesson));

        List<VocabularyTestQuestion> items = new ArrayList<>();
        Map<VocabularyTestQuestion.Skill, Integer> counts = Map.of(
            VocabularyTestQuestion.Skill.GRAMMAR, 14,
            VocabularyTestQuestion.Skill.VOCABULARY, 13,
            VocabularyTestQuestion.Skill.KANJI, 13
        );
        for (var entry : counts.entrySet()) {
            for (int i = 0; i < entry.getValue(); i++) {
                var question = new VocabularyTestQuestion();
                question.setId((long) (items.size() + 1));
                question.setSkill(entry.getKey());
                question.setQuestionType(VocabularyTestQuestion.Type.MCQ);
                question.setLessonId(5L);
                question.setStatus(VocabularyTestQuestion.Status.ACTIVE);
                question.setAnswerData("""
                    {"options":{"A":"đáp án 1","B":"đáp án 2","C":"đáp án 3","D":"đáp án 4"},"correctAnswer":"A"}
                    """);
                items.add(question);
                if (entry.getKey() == VocabularyTestQuestion.Skill.VOCABULARY) {
                    when(exercises.readAnswer(question)).thenReturn(
                        new VocabularyExerciseService.AnswerData(
                            List.of("đáp án 1", "đáp án 2", "đáp án 3", "đáp án 4"),
                            "đáp án 1",
                            Map.of()
                        )
                    );
                }
            }
        }
        when(questions.findForTest(10L)).thenReturn(items);

        var result = service.studentChapterTest(1L);

        assertEquals(40, result.questions().size());
        verify(tests, never()).findByChapterIdAndTestTypeAndSkillOrderByIdDesc(
            1L,
            VocabularyTest.Type.CHAPTER_TEST,
            VocabularyTest.Skill.VOCABULARY
        );
    }

    @Test
    void grammarAnswerDataUsesOptionTextForTheCorrectAnswer() {
        var question = new VocabularyTestQuestion();
        question.setId(172L);
        question.setSkill(VocabularyTestQuestion.Skill.GRAMMAR);
        question.setAnswerData("""
            {"options":{"A":"で","B":"へ","C":"は","D":"を"},"correctAnswer":"C"}
            """);

        var answer = service.answerData(question);

        assertEquals(List.of("で", "へ", "は", "を"), answer.options());
        assertEquals("は", answer.correctAnswer());
    }

    @Test
    void rejectsDuplicateQuestionIdsWithoutChangingBankOrLinks() {
        assertThrows(IllegalArgumentException.class, () ->
            service.save(1L, input(List.of(5L, 5L)))
        );
        verifyNoInteractions(links);
        verify(tests, never()).saveAndFlush(any());
    }

    @Test
    void refusesQuestionsOutsideEligibleVocabularyLessons() {
        var wrongLessonQuestion = new VocabularyTestQuestion();
        wrongLessonQuestion.setId(10L);
        wrongLessonQuestion.setLessonId(99L);
        when(
            questions.findBankForChapter(
                1L,
                VocabularyTestQuestion.Skill.VOCABULARY,
                VocabularyTestQuestion.Type.MCQ,
                VocabularyTestQuestion.Status.ACTIVE
            )
        ).thenReturn(List.of(wrongLessonQuestion));
        assertThrows(IllegalArgumentException.class, () -> service.save(1L, input(List.of(10L))));
        verifyNoInteractions(links);
        verify(tests, never()).saveAndFlush(any());
    }

    @Test
    void preventsEditingOnceAttemptsExist() {
        var test = new VocabularyTest();
        test.setId(8L);
        when(
            tests.findByChapterIdAndTestTypeAndSkillOrderByIdDesc(
                1L,
                VocabularyTest.Type.CHAPTER_TEST,
                VocabularyTest.Skill.VOCABULARY
            )
        ).thenReturn(List.of(test));
        when(tests.countAttempts(8L)).thenReturn(1L);
        assertThrows(IllegalStateException.class, () -> service.save(1L, input(List.of(10L))));
        verifyNoInteractions(links, questions);
    }
}
