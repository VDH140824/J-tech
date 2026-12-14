package com.jtech.integration;

import com.jtech.integration.support.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.mock.web.MockMultipartFile;
import static org.mockito.Mockito.*;

@DisplayName("Vocabulary Learning — Integration Tests")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
class VocabularyLearningIntegrationTest extends BaseIntegrationTest {

    private long lessonId;
    private String words, deck, exercises, practice, documents;
    private final String url = "https://example.test/lesson.pdf";

    @BeforeEach
    void material() {
        lessonId = lesson("VOCABULARY");
        words = "/lessons/" + lessonId + "/vocabularies";
        deck = "/student/vocabulary/chapters/" + chapter + "/flashcards";
        exercises = "/moderator/vocabulary/lessons/" + lessonId + "/exercise-questions";
        practice = "/lessons/" + lessonId + "/vocabulary-exercise";
        documents = "/moderator/vocabulary/lessons/" + lessonId + "/documents";
    }

    private void pdf() throws Exception {
        var uploader = mock(com.cloudinary.Uploader.class);
        when(cloud.uploader()).thenReturn(uploader);
        when(uploader.upload(any(byte[].class), anyMap())).thenAnswer(call ->
            Map.of("secure_url", url, "public_id", ((Map<?, ?>) call.getArgument(1)).get("public_id")));
        when(uploader.destroy(anyString(), anyMap())).thenReturn(Map.of("result", "ok"));
        ok(moderator, multipart(documents)
            .file(new MockMultipartFile("file", "lesson.pdf", "application/pdf", "%PDF-1.4".getBytes()))
            .file(new MockMultipartFile("name", "", "text/plain", "Material".getBytes())));
    }

    private Map<String, Object> vocab(String meaning) {
        return Map.of("word", "猫", "reading", "ねこ", "meaningVi", meaning, "displayOrder", 1, "status", "PUBLISHED");
    }

    private Map<String, Object> exercise(String text) {
        return Map.of("questionType", "MCQ", "difficulty", "EASY", "content", text,
            "options", List.of("Cat", "Dog"), "correctAnswer", "Cat");
    }

    private long addExercise() throws Exception {
        return send(moderator, "POST", exercises, exercise(key)).required("id").asLong();
    }

    private long mini() throws Exception {
        return draft(miniRequest("VOCABULARY", lessonId));
    }

    private JsonNode start() throws Exception {
        return ok(student, post("/student/vocabulary/mini-tests/" + publish(mini()) + "/start"));
    }

    @Nested
    @Order(1)
    @DisplayName("1. LESSONS AND MATERIALS")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class LessonsAndMaterials {
        @Test
        @Order(1)
        @DisplayName("TC_VOCAB_001 — Find a published vocabulary lesson")
        void tc_vocab_001() throws Exception {
            assertEquals(lessonId, read(student, "/student/courses/" + course + "/chapters").at("/chapters/0/lessons/0/id").asLong());
        }

        @Test
        @Order(2)
        @DisplayName("TC_VOCAB_002 — View lesson material")
        void tc_vocab_002() throws Exception {
            db.update("update lesson set documents=json_array(json_object('url',?)) where id=?", url, lessonId);
            assertTrue(read(student, "/lessons/" + lessonId).required("documents").toString().contains(url));
        }

        @Test
        @Order(3)
        @DisplayName("TC_VOCAB_003 — Uploaded document appears in the lesson")
        void tc_vocab_003() throws Exception {
            pdf();
            assertTrue(read(student, "/lessons/" + lessonId).toString().contains(url));
        }

        @Test
        @Order(4)
        @DisplayName("TC_VOCAB_004 — Rename the uploaded material")
        void tc_vocab_004() throws Exception {
            pdf();
            send(moderator, "PATCH", documents + "/name", Map.of("url", url, "name", "Updated material"));
            assertTrue(read(student, "/lessons/" + lessonId).toString().contains("Updated material"));
        }

        @Test
        @Order(5)
        @DisplayName("TC_VOCAB_005 — Deleted material disappears from lesson")
        void tc_vocab_005() throws Exception {
            pdf();
            send(moderator, "DELETE", documents, Map.of("url", url));
            assertFalse(read(student, "/lessons/" + lessonId).toString().contains(url));
            verify(cloud.uploader()).destroy(anyString(), argThat(options ->
                "raw".equals(options.get("resource_type")) && Boolean.TRUE.equals(options.get("invalidate"))));
        }
    }

    @Nested
    @Order(2)
    @DisplayName("2. VOCABULARY MANAGEMENT")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class VocabularyManagement {
        @Test
        @Order(1)
        @DisplayName("TC_VOCAB_006 — Published word appears in flashcards")
        void tc_vocab_006() throws Exception {
            send(moderator, "POST", words, vocab("Cat"));
            assertEquals("Cat", read(student, deck).at("/0/meaningVi").asText());
        }

        @Test
        @Order(2)
        @DisplayName("TC_VOCAB_007 — Updated meaning appears in flashcards")
        void tc_vocab_007() throws Exception {
            send(moderator, "PUT", words + "/" + word(lessonId), vocab("Updated"));
            assertEquals("Updated", read(student, deck).at("/0/meaningVi").asText());
        }

        @Test
        @Order(3)
        @DisplayName("TC_VOCAB_008 — Archived word leaves the student deck")
        void tc_vocab_008() throws Exception {
            long id = word(lessonId);
            assertEquals(1, read(student, deck).size());
            ok(moderator, delete(words + "/" + id));
            assertEquals("ARCHIVED", db.queryForObject(
                "select status from vocabulary where id=?", String.class, id));
            assertTrue(read(student, deck).isEmpty());
        }
    }

    @Nested
    @Order(3)
    @DisplayName("3. VOCABULARY EXERCISES")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class VocabularyExercises {
        @Test
        @Order(1)
        @DisplayName("TC_VOCAB_009 — Load assigned exercises without solutions")
        void tc_vocab_009() throws Exception {
            long id = addExercise();
            var view = read(student, practice);
            assertEquals(id, view.at("/questions/0/id").asLong());
            assertNull(view.findValue("correctAnswer"));
        }

        @Test
        @Order(2)
        @DisplayName("TC_VOCAB_010 — Complete an exercise and review the score")
        void tc_vocab_010() throws Exception {
            long id = addExercise();
            var result = send(student, "POST", practice + "/submit", Map.of("questionIds", List.of(id), "answers", Map.of(id, "Cat")));
            assertEquals(1, result.required("correctCount").asInt());
            assertEquals(100, result.required("score").asInt());
        }

        @Test
        @Order(3)
        @DisplayName("TC_VOCAB_011 — Created question appears in moderator list")
        void tc_vocab_011() throws Exception {
            long id = addExercise();
            assertEquals(id, read(moderator, exercises).at("/0/id").asLong());
        }

        @Test
        @Order(4)
        @DisplayName("TC_VOCAB_012 — Students receive the updated question")
        void tc_vocab_012() throws Exception {
            send(moderator, "PUT", "/moderator/vocabulary/exercise-questions/" + addExercise(), exercise("Updated"));
            assertEquals("Updated", read(student, practice).at("/questions/0/content").asText());
        }

        @Test
        @Order(5)
        @DisplayName("TC_VOCAB_013 — Archived question leaves the exercise")
        void tc_vocab_013() throws Exception {
            ok(moderator, delete("/moderator/vocabulary/exercise-questions/" + addExercise()));
            perform(student, get(practice)).andExpect(status().isNotFound());
        }
    }

    @Nested
    @Order(4)
    @DisplayName("4. VOCABULARY FLASHCARDS")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class VocabularyFlashcards {
        @Test
        @Order(1)
        @DisplayName("TC_VOCAB_014 — Moderator sees the chapter deck")
        void tc_vocab_014() throws Exception {
            long id = word(lessonId);
            assertEquals(id, read(moderator, "/moderator/vocabulary/chapters/" + chapter + "/flashcards").at("/0/id").asLong());
        }

        @Test
        @Order(2)
        @DisplayName("TC_VOCAB_015 — Remembered status is private to the learner")
        void tc_vocab_015() throws Exception {
            send(student, "PUT", deck + "/" + word(lessonId) + "/progress", Map.of("remembered", true));
            assertTrue(read(student, deck).at("/0/remembered").asBoolean());
            assertFalse(read(other, deck).get(0).required("remembered").asBoolean());
        }
    }

    @Nested
    @Order(5)
    @DisplayName("5. MINI TEST MANAGEMENT AND RESULTS")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class MiniTestManagementAndResults {
        @Test
        @Order(1)
        @DisplayName("TC_VOCAB_016 — Start published vocabulary mini test")
        void tc_vocab_016() throws Exception {
            var attempt = start();
            assertEquals("IN_PROGRESS", attempt.required("status").asText());
            assertEquals(5, attempt.required("questions").size());
        }

        @Test
        @Order(2)
        @DisplayName("TC_VOCAB_017 — Submit and review mini test result")
        void tc_vocab_017() throws Exception {
            var attempt = start();
            String path = "/student/vocabulary/attempts/" + attempt.required("id");
            send(student, "POST", path + "/submit", answerAll(attempt, "Yes"));
            assertEquals(5, read(student, path + "/result").required("correctCount").asInt());
            assertEquals(1, sessions());
        }

        @Test
        @Order(3)
        @DisplayName("TC_VOCAB_018 — View mini test in moderator management")
        void tc_vocab_018() throws Exception {
            assertEquals(key, read(moderator, "/moderator/tests/" + mini()).at("/summary/title").asText());
        }

        @Test
        @Order(4)
        @DisplayName("TC_VOCAB_019 — Create a mini test from bank candidates")
        void tc_vocab_019() throws Exception {
            var request = miniRequest("VOCABULARY", lessonId);
            var candidates = read(moderator, "/moderator/tests/candidates?testType=MINI_TEST&testSkill=VOCABULARY&lessonId=" + lessonId);
            assertEquals(5, candidates.size());
            assertEquals(5, read(moderator, "/moderator/tests/" + draft(request)).required("questions").size());
        }

        @Test
        @Order(5)
        @DisplayName("TC_VOCAB_020 — Update draft mini test")
        void tc_vocab_020() throws Exception {
            var request = new HashMap<>(miniRequest("VOCABULARY", lessonId));
            String path = "/moderator/tests/" + draft(request);
            request.put("title", "Revised");
            send(moderator, "PUT", path, request);
            assertEquals("Revised", read(moderator, path).at("/summary/title").asText());
        }

        @Test
        @Order(6)
        @DisplayName("TC_VOCAB_021 — Publish and unpublish an unused mini test")
        void tc_vocab_021() throws Exception {
            long id = publish(mini());
            String path = "/moderator/tests/" + id;
            assertEquals("PUBLISHED", read(moderator, path).at("/summary/status").asText());
            ok(moderator, put(path + "/unpublish"));
            perform(student, post("/student/vocabulary/mini-tests/" + id + "/start")).andExpect(status().isNotFound());
        }

        @Test
        @Order(7)
        @DisplayName("TC_VOCAB_022 — Delete an unused draft without deleting bank questions")
        void tc_vocab_022() throws Exception {
            long id = mini();
            ok(moderator, delete("/moderator/tests/" + id));
            assertEquals(0, number("select count(*) from test where id=?", id));
            assertEquals(5, number("select count(*) from question where lesson_id=?", lessonId));
        }
    }
}
