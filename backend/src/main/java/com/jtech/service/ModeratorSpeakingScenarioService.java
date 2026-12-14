package com.jtech.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jtech.dto.request.SpeakingScenarioRequest;
import com.jtech.dto.response.DeleteResultResponse;
import com.jtech.dto.response.SpeakingResponses.ScriptLine;
import com.jtech.dto.response.SpeakingResponses.ScriptSegment;
import com.jtech.dto.response.SpeakingScenarioAdminResponse;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ModeratorSpeakingScenarioService {

  private static final TypeReference<List<ScriptLine>> SCRIPT =
    new TypeReference<>() {};
  private static final List<String> ALLOWED_STATUSES = List.of(
    "DRAFT",
    "PUBLISHED",
    "HIDDEN",
    "ARCHIVED"
  );

  private final JdbcTemplate jdbc;
  private final ObjectMapper json;

  public ModeratorSpeakingScenarioService(
    JdbcTemplate jdbc,
    ObjectMapper json
  ) {
    this.jdbc = jdbc;
    this.json = json;
  }

  @Transactional(readOnly = true)
  public List<SpeakingScenarioAdminResponse> list(long chapterId) {
    requireChapter(chapterId);
    return jdbc.query(
      """
      SELECT sc.id, sc.chapter_id, sc.title, sc.situation, sc.ai_role, sc.student_role,
        sc.sample_script, sc.display_order, sc.status, sc.created_at, sc.updated_at,
        (SELECT COUNT(*) FROM speaking_session ss WHERE ss.scenario_id = sc.id) AS session_count
      FROM speaking_scenario sc
      WHERE sc.chapter_id = ?
      ORDER BY sc.display_order, sc.id
      """,
      (rs, row) ->
        new SpeakingScenarioAdminResponse(
          rs.getLong("id"),
          rs.getLong("chapter_id"),
          rs.getString("title"),
          rs.getString("situation"),
          rs.getString("ai_role"),
          rs.getString("student_role"),
          readScript(rs.getString("sample_script")),
          rs.getInt("display_order"),
          rs.getString("status"),
          rs.getInt("session_count"),
          rs.getTimestamp("created_at").toLocalDateTime(),
          rs.getTimestamp("updated_at") == null
            ? null
            : rs.getTimestamp("updated_at").toLocalDateTime()
        ),
      chapterId
    );
  }

  @Transactional
  public SpeakingScenarioAdminResponse create(
    long chapterId,
    SpeakingScenarioRequest request,
    String email
  ) {
    requireChapter(chapterId);
    validateRequest(request);
    long moderatorId = moderatorId(email);
    int displayOrder =
      request.displayOrder() == null
        ? nextDisplayOrder(chapterId)
        : request.displayOrder();
    String script = writeScript(request.script());

    jdbc.update(
      """
      INSERT INTO speaking_scenario
        (chapter_id, title, situation, ai_role, student_role, sample_script, display_order,
         status, created_by, updated_by, updated_at)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NOW())
      """,
      chapterId,
      request.title().trim(),
      request.situation().trim(),
      request.aiRole().trim(),
      request.studentRole().trim(),
      script,
      displayOrder,
      request.status(),
      moderatorId,
      moderatorId
    );

    Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    return get(id);
  }

  @Transactional
  public SpeakingScenarioAdminResponse update(
    long id,
    SpeakingScenarioRequest request,
    String email
  ) {
    validateRequest(request);
    // Lock the row so the script check and the update see the same stored script.
    List<String> stored = jdbc.queryForList(
      "SELECT sample_script FROM speaking_scenario WHERE id = ? FOR UPDATE",
      String.class,
      id
    );
    if (stored.isEmpty()) throw notFound(
      "Không tìm thấy tình huống luyện nói."
    );
    // Practice sessions read the scenario's current script by line index, so changing the script
    // after learners practised would misalign their recorded turns.
    if (
      sessionCount(id) > 0 &&
      !sameScript(readScript(stored.getFirst()), request.script())
    ) {
      throw new ResponseStatusException(
        HttpStatus.CONFLICT,
        "Tình huống đã có phiên luyện tập nên không thể sửa kịch bản. Hãy tạo tình huống mới."
      );
    }
    long moderatorId = moderatorId(email);

    jdbc.update(
      """
      UPDATE speaking_scenario
      SET title = ?, situation = ?, ai_role = ?, student_role = ?, sample_script = ?,
          display_order = COALESCE(?, display_order), status = ?, updated_by = ?, updated_at = NOW()
      WHERE id = ?
      """,
      request.title().trim(),
      request.situation().trim(),
      request.aiRole().trim(),
      request.studentRole().trim(),
      writeScript(request.script()),
      request.displayOrder(),
      request.status(),
      moderatorId,
      id
    );
    return get(id);
  }

  @Transactional
  public DeleteResultResponse delete(long id, String email) {
    requireScenario(id);
    if (sessionCount(id) > 0) {
      archive(id, moderatorId(email));
      return new DeleteResultResponse(id, true);
    }

    try {
      jdbc.update("DELETE FROM speaking_scenario WHERE id = ?", id);
    } catch (DataIntegrityViolationException exception) {
      // A session can be created after the count; preserve the scenario if its foreign key blocks deletion.
      archive(id, moderatorId(email));
      return new DeleteResultResponse(id, true);
    }
    return new DeleteResultResponse(id, false);
  }

  private SpeakingScenarioAdminResponse get(long id) {
    List<SpeakingScenarioAdminResponse> scenarios = jdbc.query(
      """
      SELECT sc.id, sc.chapter_id, sc.title, sc.situation, sc.ai_role, sc.student_role,
        sc.sample_script, sc.display_order, sc.status, sc.created_at, sc.updated_at,
        (SELECT COUNT(*) FROM speaking_session ss WHERE ss.scenario_id = sc.id) AS session_count
      FROM speaking_scenario sc
      WHERE sc.id = ?
      """,
      (rs, row) ->
        new SpeakingScenarioAdminResponse(
          rs.getLong("id"),
          rs.getLong("chapter_id"),
          rs.getString("title"),
          rs.getString("situation"),
          rs.getString("ai_role"),
          rs.getString("student_role"),
          readScript(rs.getString("sample_script")),
          rs.getInt("display_order"),
          rs.getString("status"),
          rs.getInt("session_count"),
          rs.getTimestamp("created_at").toLocalDateTime(),
          rs.getTimestamp("updated_at") == null
            ? null
            : rs.getTimestamp("updated_at").toLocalDateTime()
        ),
      id
    );
    if (scenarios.isEmpty()) throw notFound(
      "Không tìm thấy tình huống luyện nói."
    );
    return scenarios.getFirst();
  }

  private void requireChapter(long chapterId) {
    Integer count = jdbc.queryForObject(
      "SELECT COUNT(*) FROM chapter WHERE id = ?",
      Integer.class,
      chapterId
    );
    if (count == null || count == 0) throw notFound(
      "Không tìm thấy chương học."
    );
  }

  private void requireScenario(long id) {
    Integer count = jdbc.queryForObject(
      "SELECT COUNT(*) FROM speaking_scenario WHERE id = ?",
      Integer.class,
      id
    );
    if (count == null || count == 0) throw notFound(
      "Không tìm thấy tình huống luyện nói."
    );
  }

  private int sessionCount(long scenarioId) {
    Integer sessions = jdbc.queryForObject(
      "SELECT COUNT(*) FROM speaking_session WHERE scenario_id = ?",
      Integer.class,
      scenarioId
    );
    return sessions == null ? 0 : sessions;
  }

  /**
   * Compares scripts by content, ignoring surrounding whitespace, blank hints and free=false,
   * so re-sending an unchanged script from the form is not treated as an edit.
   */
  private static boolean sameScript(
    List<ScriptLine> stored,
    List<SpeakingScenarioRequest.ScriptLineRequest> requested
  ) {
    List<ScriptLine> normalizedRequest = requested
      .stream()
      .map(line ->
        new ScriptLine(
          line.speaker(),
          line
            .segments()
            .stream()
            .map(segment ->
              new ScriptSegment(segment.text(), segment.free())
            )
            .toList(),
          line.translation(),
          line.hint()
        )
      )
      .toList();
    return normalize(stored).equals(normalize(normalizedRequest));
  }

  private static List<ScriptLine> normalize(List<ScriptLine> script) {
    return script
      .stream()
      .map(line ->
        new ScriptLine(
          line.speaker(),
          line.segments() == null
            ? List.of()
            : line
              .segments()
              .stream()
              .map(segment ->
                new ScriptSegment(
                  trim(segment.text()),
                  Boolean.TRUE.equals(segment.free()) ? Boolean.TRUE : null
                )
              )
              .toList(),
          trim(line.translation()),
          trim(line.hint())
        )
      )
      .toList();
  }

  /** Trims a value and treats blank as absent. */
  private static String trim(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }

  private long moderatorId(String email) {
    List<Long> ids = jdbc.queryForList(
      "SELECT id FROM user_account WHERE email = ?",
      Long.class,
      email
    );
    if (ids.isEmpty()) {
      throw new ResponseStatusException(
        HttpStatus.UNAUTHORIZED,
        "Không tìm thấy tài khoản."
      );
    }
    return ids.getFirst();
  }

  private int nextDisplayOrder(long chapterId) {
    Integer next = jdbc.queryForObject(
      "SELECT COALESCE(MAX(display_order), 0) + 1 FROM speaking_scenario WHERE chapter_id = ?",
      Integer.class,
      chapterId
    );
    return next == null ? 1 : next;
  }

  private void validateRequest(SpeakingScenarioRequest request) {
    if (
      request == null || request.script() == null || request.script().isEmpty()
    ) {
      throw new ResponseStatusException(
        HttpStatus.BAD_REQUEST,
        "Kịch bản cần có ít nhất một lượt thoại."
      );
    }
    if (!ALLOWED_STATUSES.contains(request.status())) {
      throw new ResponseStatusException(
        HttpStatus.BAD_REQUEST,
        "Trạng thái tình huống không hợp lệ."
      );
    }
    if (request.displayOrder() != null && request.displayOrder() < 0) {
      throw new ResponseStatusException(
        HttpStatus.BAD_REQUEST,
        "Thứ tự hiển thị không được âm."
      );
    }

    boolean hasAi = false;
    boolean hasStudent = false;
    for (SpeakingScenarioRequest.ScriptLineRequest line : request.script()) {
      if (
        line == null ||
        line.speaker() == null ||
        line.segments() == null ||
        line.segments().isEmpty() ||
        line.translation() == null ||
        line.translation().isBlank()
      ) {
        throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST,
          "Mỗi lượt thoại cần có người nói, đoạn thoại và bản dịch."
        );
      }
      if (!"AI".equals(line.speaker()) && !"STUDENT".equals(line.speaker())) {
        throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST,
          "Người nói chỉ được là AI hoặc STUDENT."
        );
      }
      hasAi |= "AI".equals(line.speaker());
      hasStudent |= "STUDENT".equals(line.speaker());
      if (
        line
          .segments()
          .stream()
          .anyMatch(
            segment ->
              segment == null ||
              segment.text() == null ||
              segment.text().isBlank()
          )
      ) {
        throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST,
          "Đoạn thoại không được để trống."
        );
      }
    }
    if (!hasAi || !hasStudent) {
      throw new ResponseStatusException(
        HttpStatus.BAD_REQUEST,
        "Kịch bản cần có ít nhất một lượt thoại của AI và học viên."
      );
    }
  }

  private void archive(long id, long moderatorId) {
    jdbc.update(
      """
      UPDATE speaking_scenario
      SET status = 'ARCHIVED', updated_by = ?, updated_at = NOW()
      WHERE id = ?
      """,
      moderatorId,
      id
    );
  }

  private String writeScript(
    List<SpeakingScenarioRequest.ScriptLineRequest> script
  ) {
    try {
      return json.writeValueAsString(script);
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException(
        "Không thể lưu kịch bản Speaking.",
        exception
      );
    }
  }

  private List<ScriptLine> readScript(String value) {
    if (value == null || value.isBlank()) return List.of();
    try {
      return json.readValue(value, SCRIPT);
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException(
        "Dữ liệu speaking_scenario.sample_script không hợp lệ.",
        exception
      );
    }
  }

  private static ResponseStatusException notFound(String message) {
    return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
  }
}
