package com.jtech.integration;

import com.jtech.integration.support.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Listening Practice — Integration Tests")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
class ListeningPracticeIntegrationTest extends BaseIntegrationTest {

    private String path;
    private long question;

    @BeforeEach
    void exercise() {
        long lesson = lesson("LISTENING");
        path = "/student/listening/" + lesson;
        long exercise = insert("""
            insert into listening_exercise(chapter_id,lesson_id,title,script_jp,script_vi,status,video_url)
            values(?,?,?,'こんにちは','Xin chào','PUBLISHED','https://example.test/audio.mp3')
            """, chapter, lesson, key);
        question = insert("""
            insert into question(skill,question_type,lesson_id,listening_exercise_id,content,answer_data)
            values('LISTENING','MCQ',?,?,'Greeting?',json_object('options',json_array('Hello','Bye'),'correctAnswer','A'))
            """, lesson, exercise);
        rules.saveCoinRewardRule("LISTENING", 12, true, number("select id from user_account where email=?", admin));
    }

    @org.springframework.beans.factory.annotation.Autowired
    private com.jtech.repository.SystemSettingRepository rules;

    private JsonNode submit(String answer) throws Exception {
        return send(student, "POST", path + "/submit", Map.of("answers", Map.of(question, answer)));
    }

    @Nested
    @Order(1)
    @DisplayName("1. LESSONS AND CONTENT")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class LessonsAndContent {
        @Test
        @Order(1)
        @DisplayName("TC_LISTEN_001 — List lessons for the selected course")
        void tc_listen_001() throws Exception {
            assertEquals(key, read(student, "/student/listening?courseId=" + course).get(0).required("title").asText());
        }

        @Test
        @Order(2)
        @DisplayName("TC_LISTEN_002 — Hide answers and translation until submission")
        void tc_listen_002() throws Exception {
            var detail = read(student, path);
            assertEquals(question, detail.at("/questions/0/id").asLong());
            assertNull(detail.findValue("correctAnswer"));
            assertFalse(detail.hasNonNull("scriptVi"));
        }

        @Test
        @Order(3)
        @DisplayName("TC_LISTEN_003 — Lesson without a published exercise returns 404")
        void tc_listen_003() throws Exception {
            db.update("update listening_exercise set status='DRAFT' where chapter_id=?", chapter);
            perform(student, get(path)).andExpect(status().isNotFound());
        }
    }

    @Nested
    @Order(2)
    @DisplayName("2. SUBMIT AND SCORING")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class SubmitAndScoring {
        @Test
        @Order(1)
        @DisplayName("TC_LISTEN_004 — Passing records progress and awards coins")
        void tc_listen_004() throws Exception {
            var result = submit("A");
            assertEquals(100, result.required("score").asInt());
            assertEquals(12, result.required("coinsAwarded").asLong());
            assertTrue(read(student, path).required("completed").asBoolean());
            assertEquals(1, sessions());
            assertTrue(balance() >= 12);
        }

        @Test
        @Order(2)
        @DisplayName("TC_LISTEN_005 — Second pass does not duplicate reward")
        void tc_listen_005() throws Exception {
            submit("A");
            long before = balance();
            assertEquals(0, submit("A").required("coinsAwarded").asLong());
            assertEquals(before, balance());
        }

        @Test
        @Order(3)
        @DisplayName("TC_LISTEN_006 — Failed attempt leaves lesson incomplete")
        void tc_listen_006() throws Exception {
            var result = submit("B");
            assertFalse(result.required("passed").asBoolean());
            assertEquals(0, result.required("coinsAwarded").asLong());
            assertFalse(read(student, path).required("completed").asBoolean());
        }

        @Test
        @Order(4)
        @DisplayName("TC_LISTEN_007 — Unanswered question creates no attempt")
        void tc_listen_007() throws Exception {
            perform(student, body("POST", path + "/submit", Map.of("answers", Map.of()))).andExpect(status().isBadRequest());
            assertEquals(0, sessions());
        }

        @Test
        @Order(5)
        @DisplayName("TC_LISTEN_008 — Foreign answer cannot complete lesson")
        void tc_listen_008() throws Exception {
            perform(student, body("POST", path + "/submit", Map.of("answers", Map.of("0", "A")))).andExpect(status().isBadRequest());
            assertEquals(0, sessions());
        }

        @Test
        @Order(6)
        @DisplayName("TC_LISTEN_009 — Restrict listening to students")
        void tc_listen_009() throws Exception {
            perform(moderator, get(path)).andExpect(status().isForbidden());
        }
    }
}
