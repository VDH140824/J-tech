package com.jtech.integration;

import com.jtech.integration.support.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.mock.web.MockMultipartFile;

@DisplayName("Kanji Learning — Integration Tests")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
class KanjiLearningIntegrationTest extends BaseIntegrationTest {

    private long lessonId;
    private String deck, exercise, tests;
    private final String pdf = "https://example.test/kanji.pdf";
    private final String exams = "/student/kanji-tests";

    @BeforeEach
    void material() {
        lessonId = lesson("KANJI");
        db.update("update lesson set documents=json_array(json_object('url',?,'name','Kanji')) where id=?", pdf, lessonId);
        deck = "/student/chapters/" + chapter + "/kanji-flashcards";
        tests = "/student/chapters/" + chapter + "/kanji-tests";
        exercise = "/student/lessons/" + lessonId + "/kanji-exercises";
    }

    private MockMultipartFile card(String status) throws Exception {
        return new MockMultipartFile("request", "card.json", "application/json", json.writeValueAsBytes(
            Map.of("characterText", "木", "meaningVi", "Cây", "onyomi", "モク", "kunyomi", "き",
                "status", status, "displayOrder", 1)));
    }

    private long create() throws Exception {
        return ok(moderator, multipart("/lessons/" + lessonId + "/kanji").file(card("DRAFT"))).required("id").asLong();
    }

    private void remember(long id, boolean state) throws Exception {
        send(student, "PUT", deck + "/" + id + "/progress", Map.of("remembered", state));
    }

    private long mini() throws Exception {
        return publish(draft(miniRequest("KANJI", lessonId)));
    }

    private JsonNode start(long id) throws Exception {
        return ok(student, post(exams + "/chapters/" + chapter + "/" + id + "/start"));
    }

    private String attempt() throws Exception {
        return exams + "/attempts/" + start(mini()).required("id");
    }

    private Map<String, Object> passing() {
        return Map.of("answers", Map.of("0", "Yes", "1", "Yes", "2", "Yes", "3", "Yes", "4", "No"));
    }

    @Nested
    @Order(1)
    @DisplayName("1. LESSONS AND MATERIALS")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class LessonsAndMaterials {
        @Test
        @Order(1)
        @DisplayName("TC_KANJI_001 — Find published lesson and material")
        void tc_kanji_001() throws Exception {
            var view = read(student, "/student/courses/" + course + "/chapters");
            assertEquals(lessonId, view.at("/chapters/0/lessons/0/id").asLong());
            assertTrue(view.at("/chapters/0/lessons/0/documents").asText().contains(pdf));
        }

        @Test
        @Order(2)
        @DisplayName("TC_KANJI_002 — Rename material and reopen lesson")
        void tc_kanji_002() throws Exception {
            send(moderator, "PATCH", "/moderator/kanji/chapters/" + chapter + "/content/documents/name",
                Map.of("lessonId", lessonId, "url", pdf, "name", "New material"));
            assertEquals("New material", read(student, "/lessons/" + lessonId).required("title").asText());
        }
    }

    @Nested
    @Order(2)
    @DisplayName("2. KANJI MANAGEMENT AND FLASHCARDS")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class KanjiManagementAndFlashcards {
        @Test
        @Order(1)
        @DisplayName("TC_KANJI_003 — Draft card visible only to moderator")
        void tc_kanji_003() throws Exception {
            long id = create();
            assertEquals(id, read(moderator, "/moderator/kanji/chapters/" + chapter + "/flashcards").at("/0/card/id").asLong());
            assertTrue(read(student, deck).isEmpty());
        }

        @Test
        @Order(2)
        @DisplayName("TC_KANJI_004 — Publish card and load its readings")
        void tc_kanji_004() throws Exception {
            ok(moderator, multipart(org.springframework.http.HttpMethod.PUT, "/kanji/" + create()).file(card("PUBLISHED")));
            assertEquals("モク", read(student, deck).at("/0/card/onyomi").asText());
        }

        @Test
        @Order(3)
        @DisplayName("TC_KANJI_005 — Duplicate card does not create a second record")
        void tc_kanji_005() throws Exception {
            create();
            perform(moderator, multipart("/lessons/" + lessonId + "/kanji").file(card("DRAFT"))).andExpect(status().isConflict());
            assertEquals(1, number("select count(*) from kanji where lesson_id=?", lessonId));
        }

        @Test
        @Order(4)
        @DisplayName("TC_KANJI_006 — Remember twice without affecting another learner")
        void tc_kanji_006() throws Exception {
            long id = character(lessonId);
            remember(id, true);
            remember(id, true);
            assertTrue(read(student, deck).at("/0/card/remembered").asBoolean());
            assertTrue(read(other, deck).at("/0/card/remembered").isBoolean());
            assertFalse(read(other, deck).at("/0/card/remembered").asBoolean());
            assertEquals(1, number("select count(*) from flashcard_progress where kanji_id=?", id));
        }

        @Test
        @Order(5)
        @DisplayName("TC_KANJI_007 — Clear remembered status and reload deck")
        void tc_kanji_007() throws Exception {
            long id = character(lessonId);
            remember(id, true);
            remember(id, false);
            assertEquals("false", read(student, deck).at("/0/card/remembered").asText());
        }

        @Test
        @Order(6)
        @DisplayName("TC_KANJI_008 — Draft lesson deck returns 404")
        void tc_kanji_008() throws Exception {
            db.update("update lesson set status='DRAFT' where id=?", lessonId);
            perform(student, get("/student/lessons/" + lessonId + "/kanji-flashcards")).andExpect(status().isNotFound());
        }
    }

    @Nested
    @Order(3)
    @DisplayName("3. KANJI EXERCISES")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class KanjiExercises {
        @Test
        @Order(1)
        @DisplayName("TC_KANJI_009 — Load two questions assigned to one material")
        void tc_kanji_009() throws Exception {
            question(lessonId, "KANJI", true, 1);
            question(lessonId, "KANJI", true, 2);
            assertEquals(2, read(student, exercise).size());
        }

        @Test
        @Order(2)
        @DisplayName("TC_KANJI_010 — Mixed answers return per-question feedback")
        void tc_kanji_010() throws Exception {
            long a = question(lessonId, "KANJI", true, 1);
            long b = question(lessonId, "KANJI", true, 2);
            var result = send(student, "POST", exercise + "/submit", Map.of("questionIds", List.of(a, b),
                "answers", Map.of(a, Map.of("value","Yes"), b, Map.of("value","No"))));
            assertEquals(1, result.required("correctCount").asInt());
            assertEquals(2, result.required("questions").size());
            assertEquals(1, sessions());
        }

        @Test
        @Order(3)
        @DisplayName("TC_KANJI_011 — Incomplete question list cannot record practice")
        void tc_kanji_011() throws Exception {
            long a = question(lessonId, "KANJI", true, 1);
            question(lessonId, "KANJI", true, 2);
            perform(student, body("POST", exercise + "/submit", Map.of("questionIds", List.of(a), "answers", Map.of())))
                .andExpect(status().isConflict());
            assertEquals(0, sessions());
        }

        @Test
        @Order(4)
        @DisplayName("TC_KANJI_012 — Multiple legacy documents suppress unassigned questions")
        void tc_kanji_012() throws Exception {
            question(lessonId, "KANJI", true, 1);
            db.update("update lesson set documents=json_array(?,?) where id=?", pdf, pdf + "2", lessonId);
            assertTrue(read(student, exercise).isEmpty());
        }

        @Test
        @Order(5)
        @DisplayName("TC_KANJI_013 — Empty submission cannot record a score")
        void tc_kanji_013() throws Exception {
            perform(student, body("POST", exercise + "/submit", Map.of("questionIds", List.of(), "answers", Map.of())))
                .andExpect(status().isBadRequest());
            assertEquals(0, sessions());
        }
    }

    @Nested
    @Order(4)
    @DisplayName("4. MINI TEST AND RESULTS")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class MiniTestAndResults {
        @Test
        @Order(1)
        @DisplayName("TC_KANJI_014 — Draft mini test stays hidden")
        void tc_kanji_014() throws Exception {
            draft(miniRequest("KANJI", lessonId));
            assertTrue(read(student, tests).isEmpty());
        }

        @Test
        @Order(2)
        @DisplayName("TC_KANJI_015 — Published test appears in chapter")
        void tc_kanji_015() throws Exception {
            long id = mini();
            assertEquals(id, read(student, tests).at("/0/id").asLong());
        }

        @Test
        @Order(3)
        @DisplayName("TC_KANJI_016 — Resume the active attempt")
        void tc_kanji_016() throws Exception {
            long id = mini();
            assertEquals(start(id).required("id"), start(id).required("id"));
        }

        @Test
        @Order(4)
        @DisplayName("TC_KANJI_017 — Ten minute deadline is visible to the student")
        void tc_kanji_017() throws Exception {
            var view = start(mini());
            long seconds = java.time.Duration.between(java.time.Instant.parse(view.required("serverTime").asText()),
                java.time.Instant.parse(view.required("deadlineAt").asText())).getSeconds();
            assertTrue(seconds > 580 && seconds <= 600);
        }

        @Test
        @Order(5)
        @DisplayName("TC_KANJI_018 — Saved answer survives reopening")
        void tc_kanji_018() throws Exception {
            String path = attempt();
            send(student, "PUT", path + "/answers", Map.of("answers", Map.of("0", "Yes")));
            assertEquals("Yes", read(student, path).at("/answers/0").asText());
        }

        @Test
        @Order(6)
        @DisplayName("TC_KANJI_019 — Passing threshold is reflected in latest result")
        void tc_kanji_019() throws Exception {
            var result = send(student, "POST", attempt() + "/submit", passing());
            assertEquals(80, result.required("score").asInt());
            assertTrue(result.required("passed").asBoolean());
            assertEquals(result.required("id"), read(student, exams + "/chapters/" + chapter + "/latest").required("id"));
        }

        @Test
        @Order(7)
        @DisplayName("TC_KANJI_020 — Resubmission preserves final score")
        void tc_kanji_020() throws Exception {
            String url = attempt() + "/submit";
            send(student, "POST", url, passing());
            assertEquals(80, send(student, "POST", url, Map.of("answers", Map.of())).required("score").asInt());
            assertEquals(1, sessions());
        }

        @Test
        @Order(8)
        @DisplayName("TC_KANJI_021 — Expired retake is graded using saved answers")
        void tc_kanji_021() throws Exception {
            long id = mini();
            send(student, "POST", exams + "/attempts/" + start(id).required("id") + "/submit", passing());
            long retake = start(id).required("id").asLong();
            String path = exams + "/attempts/" + retake;
            send(student, "PUT", path + "/answers", Map.of("answers", Map.of("0", "Yes")));
            db.update("update test_attempt set started_at=utc_timestamp()-interval 11 minute, deadline_at=utc_timestamp()-interval 1 minute where id=?", retake);
            var result = read(student, path);
            assertEquals("AUTO_SUBMITTED", result.required("status").asText());
            assertEquals(1, result.required("correctCount").asInt());
        }
    }
}
