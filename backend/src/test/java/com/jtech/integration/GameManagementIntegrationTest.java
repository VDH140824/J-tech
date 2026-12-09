package com.jtech.integration;

import com.jtech.integration.support.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Game Management — Integration Tests")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
class GameManagementIntegrationTest extends BaseIntegrationTest {

    private JsonNode play(String session, int score) throws Exception {
        return send(student, "POST", "/student/games/results", Map.of("sessionId", session,
            "gameType", "KANJI_FRUIT", "title", key, "correctCount", 2, "totalCount", 3, "score", score));
    }

    @Nested
    @Order(1)
    @DisplayName("1. SAVE RESULT")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class SaveResult {
        @Test
        @Order(1)
        @DisplayName("TC_GAME_GR_001 — Game awards coins and records study activity")
        void tc_game_gr_001() throws Exception {
            var result = play(UUID.randomUUID().toString(), 40);
            assertEquals(20, result.required("coinAwarded").asLong());
            assertEquals(1, sessions());
            assertEquals(1, number("select count(*) from coin_transaction where user_id=? and source_type='GAME' and amount=20", uid));
        }

        @Test
        @Order(2)
        @DisplayName("TC_GAME_GR_002 — Replaying a session keeps the original reward")
        void tc_game_gr_002() throws Exception {
            String id = UUID.randomUUID().toString();
            var first = play(id, 40);
            long before = balance();
            assertEquals(first, play(id, 80));
            assertEquals(before, balance());
            assertEquals(1, sessions());
        }
    }

    @Nested
    @Order(2)
    @DisplayName("2. LEADERBOARD")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class Leaderboard {
        @Test
        @Order(1)
        @DisplayName("TC_GAME_LB_001 — Leaderboard retains the best score")
        void tc_game_lb_001() throws Exception {
            play(UUID.randomUUID().toString(), 80);
            play(UUID.randomUUID().toString(), 20);
            var board = read(student, "/student/games/leaderboard?gameType=KANJI_FRUIT");
            assertEquals(80, board.required("currentUser").required("score").asInt());
        }
    }
}
