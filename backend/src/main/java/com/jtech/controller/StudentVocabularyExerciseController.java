package com.jtech.controller;

import com.jtech.dto.response.StudentVocabularyExercise;
import com.jtech.dto.response.VocabularyTestResponse;
import com.jtech.service.FeedbackService;
import com.jtech.service.LearningActivityService;
import com.jtech.service.StudentVocabularyMiniTestService;
import com.jtech.service.VocabularyExerciseService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/**
 * Học viên làm Bài tập và Mini test Từ vựng của bài học, giống Ngữ pháp.
 * Nộp bài tập là bài được tính hoàn thành (ExerciseProgressAdvice). Mini test: StudentVocabularyMiniTestService.
 */
@RestController
@PreAuthorize("hasAnyAuthority('ROLE_STUDENT', 'STUDENT')")
public class StudentVocabularyExerciseController {
    private final VocabularyExerciseService service;
    private final FeedbackService access;
    private final LearningActivityService activities;
    private final StudentVocabularyMiniTestService miniTests;

    public StudentVocabularyExerciseController(
        VocabularyExerciseService service, FeedbackService access, LearningActivityService activities,
        StudentVocabularyMiniTestService miniTests
    ) {
        this.service = service;
        this.access = access;
        this.activities = activities;
        this.miniTests = miniTests;
    }

    @GetMapping("/lessons/{lessonId}/vocabulary-exercise")
    public StudentVocabularyExercise get(@PathVariable Long lessonId, Authentication authentication) {
        return service.studentExercise(lessonId, authentication);
    }

    @PostMapping("/lessons/{lessonId}/vocabulary-exercise/submit")
    public VocabularyTestResponse.Result submit(
        @PathVariable Long lessonId,
        @Valid @RequestBody Submission submission,
        Authentication authentication, @RequestHeader(name = "X-Study-Timing", required = false) String timing
    ) {
        long studentId = access.actor(authentication, "STUDENT").getUserId();
        var result = service.submitExercise(lessonId, submission.questionIds(), submission.answers(), authentication);
        // Bài tập không có đề riêng: lưu lượt luyện tập (practice_attempt) theo bài học.
        activities.recordExerciseCompletion(studentId, lessonId, lessonId, result, submission.answers());
        activities.recordClientDuration(studentId, timing);
        return result;
    }

    // ===== Mini test Từ vựng (giống Mini test Ngữ pháp) =====
    @GetMapping("/student/vocabulary/lessons/{lessonId}/mini-test")
    public StudentVocabularyMiniTestService.Lesson miniTest(@PathVariable long lessonId, Authentication authentication) {
        return miniTests.lesson(lessonId, authentication.getName());
    }

    /** Bắt đầu hoặc tiếp tục lượt làm. */
    @PostMapping("/student/vocabulary/mini-tests/{testId}/start")
    public StudentVocabularyMiniTestService.Attempt startMiniTest(@PathVariable long testId, Authentication authentication) {
        return miniTests.start(testId, authentication.getName());
    }

    @GetMapping("/student/vocabulary/attempts/{attemptId}")
    public StudentVocabularyMiniTestService.Attempt attempt(@PathVariable long attemptId, Authentication authentication) {
        return miniTests.attempt(attemptId, authentication.getName());
    }

    /** Lưu tạm câu trả lời. */
    @PutMapping("/student/vocabulary/attempts/{attemptId}/answers")
    public void saveAnswers(@PathVariable long attemptId, @RequestBody Answers body, Authentication authentication) {
        miniTests.saveAnswers(attemptId, body.answers(), authentication.getName());
    }

    @PostMapping("/student/vocabulary/attempts/{attemptId}/submit")
    public StudentVocabularyMiniTestService.AttemptResult submitMiniTest(
        @PathVariable long attemptId, @RequestBody Answers body, Authentication authentication
    ) {
        return miniTests.submit(attemptId, body.answers(), authentication.getName());
    }

    @GetMapping("/student/vocabulary/attempts/{attemptId}/result")
    public StudentVocabularyMiniTestService.AttemptResult result(@PathVariable long attemptId, Authentication authentication) {
        return miniTests.result(attemptId, authentication.getName());
    }

    public record Answers(Map<String, String> answers) {}

    public record Submission(@NotEmpty List<@NotNull Long> questionIds, @NotNull Map<String, String> answers) {}
}
