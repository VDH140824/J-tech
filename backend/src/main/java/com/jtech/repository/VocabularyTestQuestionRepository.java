package com.jtech.repository;

import com.jtech.entity.VocabularyTestQuestion;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface VocabularyTestQuestionRepository
    extends JpaRepository<VocabularyTestQuestion, Long>
{
    /** Câu bài tập Từ vựng đang dùng của bài học (is_exercise_question = TRUE), theo thứ tự hiển thị. */
    @Query(
        "select q from VocabularyTestQuestion q where q.lessonId = :lessonId and q.skill = com.jtech.entity.VocabularyTestQuestion.Skill.VOCABULARY " +
        "and q.exerciseQuestion = true and q.status = com.jtech.entity.VocabularyTestQuestion.Status.ACTIVE order by q.displayOrder, q.id"
    )
    List<VocabularyTestQuestion> findExerciseQuestions(Long lessonId);

    @Query(
        "select coalesce(max(q.displayOrder), 0) from VocabularyTestQuestion q where q.lessonId = :lessonId " +
        "and q.skill = com.jtech.entity.VocabularyTestQuestion.Skill.VOCABULARY and q.exerciseQuestion = true"
    )
    int maxExerciseDisplayOrder(Long lessonId);

    /** Câu của một đề (dùng cho test chương Từ vựng cũ). */
    @Query(
        "select q from VocabularyTestQuestion q join VocabularyTestQuestionLink l on l.questionId = q.id where l.testId = :testId order by q.displayOrder, q.id"
    )
    List<VocabularyTestQuestion> findForTest(Long testId);

    @Query(
        "select q from VocabularyTestQuestion q join Lesson l on q.lessonId = l.id where l.chapter.id = :chapterId and q.skill = :skill and q.questionType = :type and q.status = :status order by l.lessonNo, q.displayOrder, q.id"
    )
    List<VocabularyTestQuestion> findBankForChapter(
        Long chapterId,
        VocabularyTestQuestion.Skill skill,
        VocabularyTestQuestion.Type type,
        VocabularyTestQuestion.Status status
    );
}
