package com.jtech.integration;

import com.jtech.integration.support.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Course Management — Integration Tests")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
class CourseManagementIntegrationTest extends BaseIntegrationTest {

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
