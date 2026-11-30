package com.jtech.controller;

import com.jtech.dto.request.VocabularyExerciseRequest;
import com.jtech.dto.response.VocabularyTestResponse;
import com.jtech.service.VocabularyExerciseService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** Moderator quản lý câu bài tập Từ vựng của bài học (không có đề, giống Bài tập Ngữ pháp). */
@RestController
@RequestMapping("/moderator/vocabulary")
@PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ADMIN', 'ROLE_MODERATOR', 'MODERATOR')")
public class VocabularyExerciseController {

    private final VocabularyExerciseService service;

    public VocabularyExerciseController(VocabularyExerciseService service) {
        this.service = service;
    }

    @GetMapping("/lessons/{lessonId}/exercise-questions")
    public List<VocabularyTestResponse.Question> list(@PathVariable Long lessonId, Authentication authentication) {
        return service.list(lessonId, authentication);
    }

    @PostMapping("/lessons/{lessonId}/exercise-questions")
    public VocabularyTestResponse.Question create(
        @PathVariable Long lessonId,
        @Valid @RequestBody VocabularyExerciseRequest.Question request,
        Authentication authentication
    ) {
        return service.create(lessonId, request, authentication);
    }

    @PutMapping("/exercise-questions/{id}")
    public VocabularyTestResponse.Question update(
        @PathVariable Long id,
        @Valid @RequestBody VocabularyExerciseRequest.Question request,
        Authentication authentication
    ) {
        return service.update(id, request, authentication);
    }

    @DeleteMapping("/exercise-questions/{id}")
    public ResponseEntity<Void> archive(@PathVariable Long id, Authentication authentication) {
        service.archive(id, authentication);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/lessons/{lessonId}/exercise-questions/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public List<VocabularyTestResponse.Question> importQuestions(
        @PathVariable Long lessonId,
        @RequestPart("file") MultipartFile file,
        Authentication authentication
    ) {
        return service.importQuestions(lessonId, file, authentication);
    }

    @PostMapping("/lessons/{lessonId}/exercise-questions/preview")
    public VocabularyTestResponse.Result preview(
        @PathVariable Long lessonId,
        @RequestBody Map<String, String> answers,
        Authentication authentication
    ) {
        return service.preview(lessonId, answers, authentication);
    }
}
