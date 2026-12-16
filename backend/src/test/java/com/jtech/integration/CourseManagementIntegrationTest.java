package com.jtech.integration;

import com.jtech.integration.support.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Runs without a database so request validation is checked in every local build.
class CourseFormValidationTest {
    @Test void specialCharactersAreRejectedOnCreateAndUpdate() throws Exception {
        for (String field : List.of("code", "name")) {
            for (String symbol : List.of("@", "#", "$", "%", "_", "-", ".", "/", "!", "🙂", "\t", "\n", "\u200b", "\u0301")) {
                var input = new HashMap<String, Object>(Map.of("code", "JPD113", "name", "Nhật 1", "displayOrder", 0, "status", "DRAFT"));
                input.put(field, symbol + "N5");
                for (String method : List.of("POST", "PUT")) {
                    mvc.perform(request(org.springframework.http.HttpMethod.valueOf(method), "/moderator/courses" + (method.equals("PUT") ? "/1" : ""))
                        .contentType("application/json").content(json.writeValueAsBytes(input)))
                        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors." + field).isNotEmpty());
                }
            }
        }
        org.mockito.Mockito.verifyNoInteractions(repository);
    }

    @Test void allowsAccentsAndSpacesInNamesButNotInsideCodes() {
        try (var factory = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            for (String name : List.of("Nhật 1", "Tiếng Nhật N5", java.text.Normalizer.normalize("Nhật 1", java.text.Normalizer.Form.NFD))) {
                var input = new com.jtech.dto.request.CourseRequest(" JPD113 ", name, "", "", 0, com.jtech.entity.Course.Status.DRAFT, null);
                assertTrue(validator.validate(input).isEmpty());
            }
            var invalid = new com.jtech.dto.request.CourseRequest("JPD 113", "Nhật 1", "", "", 0, com.jtech.entity.Course.Status.DRAFT, null);
            assertFalse(validator.validate(invalid).isEmpty());
        }
    }
    private final com.jtech.repository.CourseRepository repository = org.mockito.Mockito.mock(com.jtech.repository.CourseRepository.class);
    private final org.springframework.test.web.servlet.MockMvc mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders
        .standaloneSetup(new com.jtech.controller.ModeratorCourseController(repository))
        .setControllerAdvice(new com.jtech.exception.GlobalExceptionHandler()).build();
    private final com.fasterxml.jackson.databind.ObjectMapper json = new com.fasterxml.jackson.databind.ObjectMapper();

    @Test void invalidFieldsReturnFieldErrorsForCreateAndUpdate() throws Exception {
        for (var invalid : Map.<String, Object>of("code", " ", "name", " ", "description", "x".repeat(10001), "thumbnailUrl", "x".repeat(501), "displayOrder", -1).entrySet()) {
            var input = new HashMap<String, Object>(Map.of("code", "JPD113", "name", "Nhật 1", "displayOrder", 0, "status", "DRAFT"));
            input.put(invalid.getKey(), invalid.getValue());
            for (String method : List.of("POST", "PUT")) {
                mvc.perform(request(org.springframework.http.HttpMethod.valueOf(method), "/moderator/courses" + (method.equals("PUT") ? "/1" : ""))
                    .contentType("application/json").content(json.writeValueAsBytes(input)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors." + invalid.getKey()).isNotEmpty());
            }
        }
        org.mockito.Mockito.verifyNoInteractions(repository);
    }

    @Test void rejectsMalformedThumbnailAndDuplicateCode() throws Exception {
        for (String url : List.of("https://", "https:///a", "ftp://example.com/a", "https://example.com/a b")) {
            mvc.perform(post("/moderator/courses").contentType("application/json").content(json.writeValueAsBytes(
                Map.of("code", "JPD113", "name", "Nhật 1", "displayOrder", 0, "status", "DRAFT", "thumbnailUrl", url))))
                .andExpect(status().isBadRequest());
        }
        org.mockito.Mockito.verify(repository, org.mockito.Mockito.never()).saveAndFlush(org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.when(repository.existsByCodeIgnoreCase("JPD113")).thenReturn(true);
        mvc.perform(post("/moderator/courses").contentType("application/json").content(json.writeValueAsBytes(
            Map.of("code", " JPD113 ", "name", "Nhật 1", "displayOrder", 0, "status", "DRAFT"))))
            .andExpect(status().isConflict());
    }
}

@DisplayName("Course Management — Integration Tests")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
class CourseManagementIntegrationTest extends BaseIntegrationTest {

    @Test
    void rejectsInvalidCourseFieldsOnCreateAndUpdate() throws Exception {
        var input = new HashMap<String, Object>(Map.of("code", key + "V", "name", "Nhật 1", "displayOrder", 0, "status", "DRAFT"));
        for (var invalid : Map.<String, Object>of("code", "   ", "name", " ", "description", "a".repeat(10001), "thumbnailUrl", "a".repeat(501), "displayOrder", -1).entrySet()) {
            var request = new HashMap<>(input);
            request.put(invalid.getKey(), invalid.getValue());
            for (String method : List.of("POST", "PUT")) {
                String path = "/moderator/courses" + (method.equals("PUT") ? "/" + course : "");
                perform(moderator, body(method, path, request)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors." + invalid.getKey()).isNotEmpty());
            }
        }
        for (String url : List.of("https://", "https:///a", "ftp://example.com/a", "https://example.com/a b")) {
            var request = new HashMap<>(input);
            request.put("thumbnailUrl", url);
            perform(moderator, body("POST", "/moderator/courses", request)).andExpect(status().isBadRequest());
        }
    }

    @Test
    void trimsCourseInputAndRejectsDuplicateCode() throws Exception {
        var request = Map.of("code", " " + key + "V ", "name", " Nhật 1 ", "description", " Mô tả ",
            "thumbnailUrl", " https://example.com/a.png ", "displayOrder", 0, "status", "DRAFT");
        long id = send(moderator, "POST", "/moderator/courses", request).asLong();
        var saved = read(moderator, "/moderator/courses/" + id + "/edit");
        assertEquals("Nhật 1", saved.required("name").asText());
        assertEquals("Mô tả", saved.required("description").asText());
        assertEquals("https://example.com/a.png", saved.required("thumbnailUrl").asText());
        perform(moderator, body("POST", "/moderator/courses", request)).andExpect(status().isConflict());
    }

    private String chapters() { return "/student/courses/" + course + "/chapters"; }

    @Nested
    @Order(1)
    @DisplayName("1. STUDENT CHAPTERS")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class StudentChapters {
        @Test
        @Order(4)
        @DisplayName("TC_CRS_CH_004 — Moderator publishes a course, chapter and lesson for students")
        void tc_crs_ch_004() throws Exception {
            long created = send(moderator, "POST", "/moderator/courses", Map.of("code", key + "A",
                "name", key, "displayOrder", 1, "status", "PUBLISHED")).asLong();
            long section = send(moderator, "POST", "/moderator/courses/" + created + "/chapters",
                Map.of("chapterNo", 1, "title", key, "displayOrder", 1, "status", "PUBLISHED")).required("id").asLong();
            var lesson = upload(moderator, "/chapters/" + section + "/lessons", "request",
                Map.of("lessonNo", 1, "skillType", "GRAMMAR", "title", key, "description", "Grammar",
                    "displayOrder", 1, "status", "PUBLISHED"));
            var view = read(student, "/student/courses/" + created + "/chapters");
            assertEquals(lesson.required("id"), view.at("/chapters/0/lessons/0/id"));
        }

        @Test
        @Order(1)
        @DisplayName("TC_CRS_CH_001 — Published lesson appears under its chapter")
        void tc_crs_ch_001() throws Exception {
            long id = lesson("GRAMMAR");
            var first = read(student, chapters()).required("chapters").get(0);
            assertEquals(chapter, first.required("id").asLong());
            assertEquals(id, first.at("/lessons/0/id").asLong());
        }

        @Test
        @Order(2)
        @DisplayName("TC_CRS_CH_002 — Draft chapters hide their lessons")
        void tc_crs_ch_002() throws Exception {
            lesson("KANJI");
            db.update("update chapter set status='DRAFT' where id=?", chapter);
            assertTrue(read(student, chapters()).required("chapters").isEmpty());
        }

        @Test
        @Order(3)
        @DisplayName("TC_CRS_CH_003 — Draft lessons stay out of the published chapter")
        void tc_crs_ch_003() throws Exception {
            db.update("update lesson set status='DRAFT' where id=?", lesson("GRAMMAR"));
            assertEquals(0, read(student, chapters()).required("chapters").get(0).required("lessons").size());
        }
    }

    @Nested
    @Order(2)
    @DisplayName("2. COURSE VISIBILITY")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class CourseVisibility {
        @Test
        @Order(1)
        @DisplayName("TC_CRS_CV_001 — Deleted course blocks student chapter access")
        void tc_crs_cv_001() throws Exception {
            db.update("update course set deleted_at=now() where id=?", course);
            perform(student, get(chapters())).andExpect(status().isNotFound());
        }

        @Test
        @Order(2)
        @DisplayName("TC_CRS_CV_002 — Draft course blocks access to published children")
        void tc_crs_cv_002() throws Exception {
            lesson("VOCABULARY");
            db.update("update course set status='DRAFT' where id=?", course);
            perform(student, get(chapters())).andExpect(status().isNotFound());
        }
    }
}
