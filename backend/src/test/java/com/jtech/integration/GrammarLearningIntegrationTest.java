package com.jtech.integration;

import com.jtech.integration.support.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Grammar Learning — Integration Tests")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
class GrammarLearningIntegrationTest extends BaseIntegrationTest {

    private long lessonId;
    private long point;
    private String path;

    @BeforeEach
    void material() {
        lessonId = lesson("GRAMMAR");
        point = grammar(lessonId);
        path = "/student/grammar/lessons/" + lessonId;
    }

    private JsonNode start(long test) throws Exception {
        return ok(student, post("/student/grammar/mini-tests/" + test + "/start"));
    }

    @Nested
    @Order(1)
    @DisplayName("1. GRAMMAR MATERIAL")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class GrammarMaterial {
        @Test
        @Order(1)
        @DisplayName("TC_GRM_MT_001 — Published grammar reaches students")
        void tc_grm_mt_001() throws Exception {
            assertEquals(point, read(student, path).at("/grammars/0/id").asLong());
        }

        @Test
        @Order(2)
        @DisplayName("TC_GRM_MT_002 — Draft grammar and linked questions are hidden")
        void tc_grm_mt_002() throws Exception {
            long id = question(lessonId, "GRAMMAR", true, 1);
            db.update("update question set grammar_id=? where id=?", point, id);
            db.update("update grammar set status='DRAFT' where id=?", point);
            var detail = read(student, path);
            assertTrue(detail.required("grammars").isEmpty());
            assertEquals(0, detail.required("exerciseCount").asInt());
        }
    }

    @Nested
    @Order(2)
    @DisplayName("2. GRAMMAR EXERCISE")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class GrammarExercise {
        @Test
        @Order(1)
        @DisplayName("TC_GRM_EX_001 — Grade a question from the current lesson")
        void tc_grm_ex_001() throws Exception {
            long id = question(lessonId, "GRAMMAR", true, 1);
            var result = send(student, "POST", path + "/exercise/check", Map.of("questionIds", List.of(id), "answers", Map.of(id, "A")));
            assertEquals(1, result.required("correctCount").asInt());
            assertEquals(100, result.required("score").asInt());
        }

        @Test
        @Order(2)
        @DisplayName("TC_GRM_EX_002 — Reject answers outside the lesson bank")
        void tc_grm_ex_002() throws Exception {
            question(lessonId, "GRAMMAR", true, 1);
            perform(student, body("POST", path + "/exercise/check", Map.of("questionIds", List.of(0), "answers", Map.of())))
                .andExpect(status().isBadRequest());
            assertEquals(0, sessions());
        }
    }

    @Nested
    @Order(3)
    @DisplayName("3. MINI TEST AND RESULTS")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class MiniTestAndResults {
        @Test
        @Order(1)
        @DisplayName("TC_GRM_MTST_001 — Resume the active grammar attempt")
        void tc_grm_mtst_001() throws Exception {
            long test = publish(draft(miniRequest("GRAMMAR", lessonId)));
            assertEquals(start(test).required("id"), start(test).required("id"));
        }

        @Test
        @Order(2)
        @DisplayName("TC_GRM_MTST_002 — Review a graded grammar attempt")
        void tc_grm_mtst_002() throws Exception {
            var attempt = start(publish(draft(miniRequest("GRAMMAR", lessonId))));
            String url = "/student/grammar/attempts/" + attempt.required("id");
            send(student, "POST", url + "/submit", answerAll(attempt, "A"));
            assertEquals(5, read(student, url + "/result").required("correctCount").asInt());
            assertEquals(1, sessions());
        }
    }
}
