package com.jtech.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jtech.dto.request.SpeakingScenarioRequest;
import com.jtech.dto.response.SpeakingScenarioAdminResponse;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.web.server.ResponseStatusException;

class ModeratorSpeakingScenarioServiceTest {

  private static final long CHAPTER_ID = 12L;
  private static final long SCENARIO_ID = 34L;
  private static final long MODERATOR_ID = 56L;
  private static final String EMAIL = "moderator@test.local";

  private JdbcTemplate jdbc;
  private ModeratorSpeakingScenarioService service;

  @BeforeEach
  void setUp() {
    jdbc = mock(JdbcTemplate.class);
    service = new ModeratorSpeakingScenarioService(jdbc, new ObjectMapper());
  }

  @Test
  void rejectsScenarioScriptsWithoutBothSpeakingRoles() {
    when(
      jdbc.queryForObject(
        contains("FROM chapter"),
        eq(Integer.class),
        eq(CHAPTER_ID)
      )
    ).thenReturn(1);
    var request = new SpeakingScenarioRequest(
      "Chào hỏi",
      "Gặp nhau lần đầu",
      "Giáo viên",
      "Học viên",
      List.of(line("AI")),
      1,
      "DRAFT"
    );

    ResponseStatusException exception = assertThrows(
      ResponseStatusException.class,
      () -> service.create(CHAPTER_ID, request, EMAIL)
    );

    assertEquals(400, exception.getStatusCode().value());
    verify(jdbc, org.mockito.Mockito.never()).update(
      contains("INSERT INTO speaking_scenario"),
      org.mockito.ArgumentMatchers.<Object[]>any()
    );
  }

  @Test
  void deletesScenarioWithoutPracticeHistory() {
    when(
      jdbc.queryForObject(
        contains("FROM speaking_scenario"),
        eq(Integer.class),
        eq(SCENARIO_ID)
      )
    ).thenReturn(1);
    when(
      jdbc.queryForObject(
        contains("FROM speaking_session"),
        eq(Integer.class),
        eq(SCENARIO_ID)
      )
    ).thenReturn(0);
    when(
      jdbc.update("DELETE FROM speaking_scenario WHERE id = ?", SCENARIO_ID)
    ).thenReturn(1);

    var result = service.delete(SCENARIO_ID, EMAIL);

    assertEquals(SCENARIO_ID, result.id());
    assertEquals(false, result.archived());
    verify(jdbc).update(
      "DELETE FROM speaking_scenario WHERE id = ?",
      SCENARIO_ID
    );
  }

  @Test
  void archivesScenarioWithPracticeHistoryAndRecordsModerator() {
    when(
      jdbc.queryForObject(
        contains("FROM speaking_scenario"),
        eq(Integer.class),
        eq(SCENARIO_ID)
      )
    ).thenReturn(1);
    when(
      jdbc.queryForObject(
        contains("FROM speaking_session"),
        eq(Integer.class),
        eq(SCENARIO_ID)
      )
    ).thenReturn(2);
    when(
      jdbc.queryForList(
        "SELECT id FROM user_account WHERE email = ?",
        Long.class,
        EMAIL
      )
    ).thenReturn(List.of(MODERATOR_ID));

    var result = service.delete(SCENARIO_ID, EMAIL);

    assertEquals(SCENARIO_ID, result.id());
    assertEquals(true, result.archived());
    verify(jdbc).update(
      contains("status = 'ARCHIVED'"),
      eq(MODERATOR_ID),
      eq(SCENARIO_ID)
    );
    verify(jdbc, org.mockito.Mockito.never()).update(
      "DELETE FROM speaking_scenario WHERE id = ?",
      SCENARIO_ID
    );
  }

  @Test
  void rejectsScriptChangeWhenScenarioHasPracticeSessions() throws Exception {
    stubStoredScenarioWithSessions(List.of(line("AI"), line("STUDENT")), 3);
    var changed = request(
      List.of(line("AI"), line("STUDENT"), line("AI")),
      "PUBLISHED"
    );

    ResponseStatusException exception = assertThrows(
      ResponseStatusException.class,
      () -> service.update(SCENARIO_ID, changed, EMAIL)
    );

    assertEquals(409, exception.getStatusCode().value());
    verify(jdbc, never()).update(
      contains("UPDATE speaking_scenario"),
      ArgumentMatchers.<Object[]>any()
    );
  }

  @Test
  void updatesDetailsWhenScriptIsUnchangedDespitePracticeSessions()
    throws Exception {
    stubStoredScenarioWithSessions(List.of(line("AI"), line("STUDENT")), 3);
    when(
      jdbc.queryForList(
        "SELECT id FROM user_account WHERE email = ?",
        Long.class,
        EMAIL
      )
    ).thenReturn(List.of(MODERATOR_ID));
    var saved = new SpeakingScenarioAdminResponse(
      SCENARIO_ID,
      CHAPTER_ID,
      "Chào hỏi mới",
      "Gặp nhau lần đầu",
      "Giáo viên",
      "Học viên",
      List.of(),
      1,
      "HIDDEN",
      3,
      LocalDateTime.now(),
      LocalDateTime.now()
    );
    when(
      jdbc.query(
        contains("WHERE sc.id = ?"),
        ArgumentMatchers.<RowMapper<SpeakingScenarioAdminResponse>>any(),
        eq(SCENARIO_ID)
      )
    ).thenReturn(List.of(saved));
    // Same content as stored, but as the form sends it: blank hint, no free flag, extra spaces.
    var unchanged = request(
      List.of(
        new SpeakingScenarioRequest.ScriptLineRequest(
          "AI",
          List.of(
            new SpeakingScenarioRequest.ScriptSegmentRequest(" こんにちは。 ", null)
          ),
          "Xin chào.",
          ""
        ),
        line("STUDENT")
      ),
      "HIDDEN"
    );

    var result = service.update(SCENARIO_ID, unchanged, EMAIL);

    assertEquals("HIDDEN", result.status());
    verify(jdbc).update(
      contains("UPDATE speaking_scenario"),
      any(),
      any(),
      any(),
      any(),
      any(),
      any(),
      eq("HIDDEN"),
      eq(MODERATOR_ID),
      eq(SCENARIO_ID)
    );
  }

  private void stubStoredScenarioWithSessions(
    List<SpeakingScenarioRequest.ScriptLineRequest> storedScript,
    int sessions
  ) throws Exception {
    when(
      jdbc.queryForList(
        contains("FOR UPDATE"),
        eq(String.class),
        eq(SCENARIO_ID)
      )
    ).thenReturn(List.of(new ObjectMapper().writeValueAsString(storedScript)));
    when(
      jdbc.queryForObject(
        contains("FROM speaking_session"),
        eq(Integer.class),
        eq(SCENARIO_ID)
      )
    ).thenReturn(sessions);
  }

  private static SpeakingScenarioRequest request(
    List<SpeakingScenarioRequest.ScriptLineRequest> script,
    String status
  ) {
    return new SpeakingScenarioRequest(
      "Chào hỏi mới",
      "Gặp nhau lần đầu",
      "Giáo viên",
      "Học viên",
      script,
      1,
      status
    );
  }

  private static SpeakingScenarioRequest.ScriptLineRequest line(
    String speaker
  ) {
    return new SpeakingScenarioRequest.ScriptLineRequest(
      speaker,
      List.of(
        new SpeakingScenarioRequest.ScriptSegmentRequest("こんにちは。", false)
      ),
      "Xin chào.",
      null
    );
  }
}
