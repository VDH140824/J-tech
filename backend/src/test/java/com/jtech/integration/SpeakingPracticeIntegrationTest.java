package com.jtech.integration;

import com.jtech.integration.support.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.jtech.service.AzurePronunciationClient;
import com.jtech.service.SpeakingFeedbackClient;
import com.jtech.dto.response.SpeakingResponses.TurnFeedback;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import static org.mockito.Mockito.*;

@DisplayName("Speaking Practice — Integration Tests")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
class SpeakingPracticeIntegrationTest extends BaseIntegrationTest {

    private long scenario;
    private String list;

    @BeforeEach
    void script() {
        list = "/student/chapters/" + chapter + "/speaking-scenarios";
        scenario = insert("""
            insert into speaking_scenario(chapter_id,title,situation,ai_role,student_role,sample_script,status)
            values(?,?,'Meeting','Teacher','Student',
              '[{"speaker":"AI","segments":[{"text":"こんにちは"}]},{"speaker":"STUDENT","segments":[{"text":"はい"}]},
                {"speaker":"AI","segments":[{"text":"さようなら"}]},{"speaker":"STUDENT","segments":[{"text":"さようなら"}]}]',
              'PUBLISHED')
            """, chapter, key);
        when(azure.recognize(any())).thenReturn("はい");
        when(azure.assess(any(), anyString())).thenReturn(new AzurePronunciationClient.Assessment(
            "はい", List.of(new AzurePronunciationClient.Word("はい", 90)), 90, 90, 90, 90));
    }

    private String start(boolean swapped) throws Exception {
        var result = ok(student, post("/student/speaking-scenarios/" + scenario + "/sessions?swapped=" + swapped));
        return "/student/speaking-sessions/" + result.required("id").asLong();
    }

    private MockHttpServletRequestBuilder turn(String url, int line) {
        return multipart(url + "/turns").file("audio", new byte[2048]).param("lineIndex", String.valueOf(line));
    }

    private String spoken() throws Exception {
        String url = start(false);
        ok(student, turn(url, 1));
        return url;
    }

    @Nested
    @Order(1)
    @DisplayName("1. SCENARIOS AND SESSIONS")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class ScenariosAndSessions {
        @Test
        @Order(1)
        @DisplayName("TC_SPEAK_001 — List published scenarios")
        void tc_speak_001() throws Exception {
            assertEquals(scenario, read(student, list).get(0).required("id").asLong());
        }

        @Test
        @Order(2)
        @DisplayName("TC_SPEAK_002 — Unpublished chapter hides scenarios")
        void tc_speak_002() throws Exception {
            db.update("update chapter set status='DRAFT' where id=?", chapter);
            perform(student, get(list)).andExpect(status().isNotFound());
        }

        @Test
        @Order(3)
        @DisplayName("TC_SPEAK_003 — Normal and swapped sessions remain distinct")
        void tc_speak_003() throws Exception {
            assertNotEquals(start(false), start(true));
            assertEquals(1, number("select count(*) from speaking_session where user_id=? and swapped=true", uid));
        }

        @Test
        @Order(4)
        @DisplayName("TC_SPEAK_004 — Unpublished scenario cannot start")
        void tc_speak_004() throws Exception {
            db.update("update speaking_scenario set status='DRAFT' where id=?", scenario);
            perform(student, post("/student/speaking-scenarios/" + scenario + "/sessions")).andExpect(status().isNotFound());
        }
    }

    @Nested
    @Order(2)
    @DisplayName("2. TURNS AND PRONUNCIATION SCORING")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class TurnsAndPronunciationScoring {
        @Test
        @Order(1)
        @DisplayName("TC_SPEAK_005 — Score a learner turn")
        void tc_speak_005() throws Exception {
            var score = ok(student, turn(start(false), 1));
            assertEquals(83.7, score.required("pronScore").asDouble(), 0.0001);
            assertEquals(90, score.required("accuracy").asDouble());
            assertEquals(90, score.required("fluency").asDouble());
            assertEquals(90, score.required("completeness").asDouble());
            assertEquals("はい", score.required("recognizedText").asText());
        }

        @Test
        @Order(2)
        @DisplayName("TC_SPEAK_006 — Reject the AI line")
        void tc_speak_006() throws Exception {
            perform(student, turn(start(false), 0)).andExpect(status().isBadRequest());
            verifyNoInteractions(azure);
        }

        @Test
        @Order(3)
        @DisplayName("TC_SPEAK_007 — Silence leaves the session empty")
        void tc_speak_007() throws Exception {
            when(azure.recognize(any())).thenReturn("");
            String url = start(false);
            perform(student, turn(url, 1)).andExpect(status().isUnprocessableEntity());
            assertEquals(0, read(student, url).required("turnCount").asInt());
        }

        @Test
        @Order(4)
        @DisplayName("TC_SPEAK_008 — Inappropriate turn is not saved")
        void tc_speak_008() throws Exception {
            var review = new TurnFeedback("INAPPROPRIATE", "Try again", null, List.of());
            when(feedback.reviewTurn(any(), anyInt(), any())).thenReturn(new SpeakingFeedbackClient.Reply<>(review, 5, 2));
            String url = start(false);
            perform(student, turn(url, 1)).andExpect(status().isUnprocessableEntity());
            assertEquals(0, read(student, url).required("turnCount").asInt());
        }

        @Test
        @Order(5)
        @DisplayName("TC_SPEAK_009 — Resubmission replaces the same line")
        void tc_speak_009() throws Exception {
            String url = spoken();
            when(azure.assess(any(), anyString())).thenReturn(new AzurePronunciationClient.Assessment(
                "はい", List.of(new AzurePronunciationClient.Word("はい", 100)), 100, 100, 100, 100));
            assertEquals(93, ok(student, turn(url, 1)).required("pronScore").asDouble(), 0.0001);
            var result = read(student, url);
            assertEquals(1, result.required("turnCount").asInt());
            assertEquals(93, result.required("pronScore").asDouble());
        }

        @Test
        @Order(6)
        @DisplayName("TC_SPEAK_010 — Swapped session accepts original AI line")
        void tc_speak_010() throws Exception {
            assertEquals(0, ok(student, turn(start(true), 0)).required("lineIndex").asInt());
        }
    }

    @Nested
    @Order(3)
    @DisplayName("3. FINISH AND REVIEW")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class FinishAndReview {
        @Test
        @Order(1)
        @DisplayName("TC_SPEAK_011 — Finish and reload the scored result")
        void tc_speak_011() throws Exception {
            String url = spoken();
            when(azure.recognize(any())).thenReturn("さようなら");
            when(azure.assess(any(), anyString())).thenReturn(new AzurePronunciationClient.Assessment(
                "さようなら", List.of(new AzurePronunciationClient.Word("さようなら", 70)), 70, 70, 70, 70));
            assertEquals(65.1, ok(student, turn(url, 3)).required("pronScore").asDouble(), 0.0001);
            var result = ok(student, post(url + "/finish"));
            assertEquals(2, result.required("turnCount").asInt());
            assertEquals(74.4, result.required("pronScore").asDouble());
            assertEquals(result, read(student, url));
            assertEquals(1, sessions());
        }

        @Test
        @Order(2)
        @DisplayName("TC_SPEAK_012 — Finishing twice retains one completion")
        void tc_speak_012() throws Exception {
            String path = spoken() + "/finish";
            assertEquals(ok(student, post(path)), ok(student, post(path)));
            assertEquals(1, sessions());
        }

        @Test
        @Order(3)
        @DisplayName("TC_SPEAK_013 — Empty session cannot finish")
        void tc_speak_013() throws Exception {
            perform(student, post(start(false) + "/finish")).andExpect(status().isBadRequest());
            assertEquals(0, sessions());
        }

        @Test
        @Order(4)
        @DisplayName("TC_SPEAK_014 — Closed session rejects additional turns")
        void tc_speak_014() throws Exception {
            String url = spoken();
            ok(student, post(url + "/finish"));
            perform(student, turn(url, 1)).andExpect(status().isConflict());
        }

        @Test
        @Order(5)
        @DisplayName("TC_SPEAK_015 — Session belongs to its learner")
        void tc_speak_015() throws Exception {
            perform(other, get(start(false))).andExpect(status().isNotFound());
        }

        @Test
        @Order(6)
        @DisplayName("TC_SPEAK_016 — Restrict speaking to students")
        void tc_speak_016() throws Exception {
            perform(admin, get(list)).andExpect(status().isForbidden());
        }
    }
}
