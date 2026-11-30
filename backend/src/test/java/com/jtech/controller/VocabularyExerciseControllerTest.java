package com.jtech.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jtech.exception.GlobalExceptionHandler;
import com.jtech.service.VocabularyExerciseService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.*;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class VocabularyExerciseControllerTest {

    @Configuration
    @EnableMethodSecurity
    static class SecurityConfiguration {}

    @Test
    void studentsCannotReadAnswersOrChangeTests() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.register(SecurityConfiguration.class);
            context.registerBean(VocabularyExerciseService.class, () ->
                mock(VocabularyExerciseService.class)
            );
            context.registerBean(com.jtech.service.FeedbackService.class, () ->
                mock(com.jtech.service.FeedbackService.class)
            );
            context.registerBean(com.jtech.service.LearningActivityService.class, () ->
                mock(com.jtech.service.LearningActivityService.class)
            );
            context.registerBean(com.jtech.service.StudentVocabularyMiniTestService.class, () ->
                mock(com.jtech.service.StudentVocabularyMiniTestService.class)
            );
            context.registerBean(com.jtech.service.VocabularyChapterTestService.class, () ->
                mock(com.jtech.service.VocabularyChapterTestService.class)
            );
            context.register(
                VocabularyExerciseController.class,
                StudentVocabularyExerciseController.class,
                VocabularyChapterTestController.class
            );
            context.refresh();
            SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                    "student",
                    "",
                    List.of(new SimpleGrantedAuthority("ROLE_STUDENT"))
                )
            );
            var controller = context.getBean(VocabularyExerciseController.class);
            var authentication = SecurityContextHolder.getContext().getAuthentication();
            assertThrows(AccessDeniedException.class, () -> controller.list(1L, authentication));
            assertThrows(AccessDeniedException.class, () -> controller.archive(1L, authentication));
            assertThrows(AccessDeniedException.class, () ->
                controller.preview(1L, java.util.Map.of(), authentication)
            );
            assertThrows(AccessDeniedException.class, () ->
                context.getBean(VocabularyChapterTestController.class).setup(1L)
            );
            assertThrows(AccessDeniedException.class, () ->
                context
                    .getBean(VocabularyChapterTestController.class)
                    .preview(1L, java.util.Map.of())
            );
            context.getBean(StudentVocabularyExerciseController.class).get(
                2L, SecurityContextHolder.getContext().getAuthentication()
            );
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void invalidExerciseQuestionIsRejectedBeforeWrites() throws Exception {
        var service = mock(VocabularyExerciseService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new VocabularyExerciseController(service))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
        mvc.perform(
            post("/moderator/vocabulary/lessons/1/exercise-questions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"questionType":"MCQ","content":" ","difficulty":"EASY","options":["A","B"],"correctAnswer":"A"}
                    """
                )
        ).andExpect(status().isBadRequest());
        verify(service, never()).create(anyLong(), any(), any());
    }
}
