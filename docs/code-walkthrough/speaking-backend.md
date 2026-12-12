# Đọc code từng dòng — Luyện nói AI (Backend)

Tài liệu đi theo đường chạy của request trong backend Spring Boot: Controller → `SpeakingService` → `AzurePronunciationClient` (chấm phát âm) → `SpeakingFeedbackClient` (Gemini nhận xét) → DTO. Mỗi phần có link tới file kèm số dòng, đoạn code chép nguyên văn, rồi giải thích theo số dòng (`L98` = dòng 98 của file đó).

> Tài liệu tổng quan về tham số và response: [../speaking-flow.md](../speaking-flow.md). Phần frontend: [speaking-frontend.md](speaking-frontend.md).
>
> Code chép theo trạng thái branch `An` ngày 01/12/2026. Prompt Gemini dài nên chỉ chép phần đầu và phần quan trọng; các dòng lược bỏ được ghi rõ.

## Mục lục

1. [Controller — `StudentSpeakingController`](#1-controller--studentspeakingcontroller)
2. [DTO — `SpeakingResponses`](#2-dto--speakingresponses)
3. [Service — khởi tạo và hằng số](#3-service--khởi-tạo-và-hằng-số)
4. [Service — danh sách tình huống `scenarios`](#4-service--danh-sách-tình-huống-scenarios)
5. [Service — bắt đầu phiên `start`](#5-service--bắt-đầu-phiên-start)
6. [Service — chấm một lượt nói `submitTurn`](#6-service--chấm-một-lượt-nói-submitturn)
7. [Service — kết thúc phiên `finish`, `get`, `result`](#7-service--kết-thúc-phiên-finish-get-result)
8. [Service — các hàm phụ](#8-service--các-hàm-phụ)
9. [Azure — `AzurePronunciationClient`](#9-azure--azurepronunciationclient)
10. [Gemini — `SpeakingFeedbackClient`](#10-gemini--speakingfeedbackclient)
11. [Tóm tắt luồng `submitTurn`](#11-tóm-tắt-luồng-submitturn)

---

## 1. Controller — `StudentSpeakingController`

File: [backend/src/main/java/com/jtech/controller/StudentSpeakingController.java](../../backend/src/main/java/com/jtech/controller/StudentSpeakingController.java)

```java
16  /** AI speaking practice for learners. The frontend contract is frontend/api/speakingApi.ts. */
17  @RestController
18  @RequestMapping("/student")
19  @PreAuthorize("hasAnyAuthority('ROLE_STUDENT', 'STUDENT')")
20  public class StudentSpeakingController {
21      private final SpeakingService speaking;
22
23      public StudentSpeakingController(SpeakingService speaking) { this.speaking = speaking; }
```

- **L17** `@RestController`: giá trị trả về được chuyển thành JSON.
- **L18**: các đường dẫn bắt đầu bằng `/student`. Khác với reading, mỗi endpoint ghi phần còn lại đầy đủ vì chúng không cùng tiền tố.
- **L19**: chỉ học viên gọi được; sai quyền thì trả 403.
- **L23**: constructor injection. Controller chỉ phụ thuộc `SpeakingService`.

```java
25      @GetMapping("/chapters/{chapterId}/speaking-scenarios")
26      public List<Scenario> scenarios(@PathVariable long chapterId, Principal principal) {
27          return speaking.scenarios(chapterId, principal.getName());
28      }
29
30      @PostMapping("/speaking-scenarios/{scenarioId}/sessions")
31      /** {@code swapped=true} lets the learner play the AI role of the scenario. */
32      public SessionStarted start(@PathVariable long scenarioId,
33              @RequestParam(defaultValue = "false") boolean swapped, Principal principal) {
34          return speaking.start(scenarioId, swapped, principal.getName());
35      }
```

- **L25–28**: `GET /student/chapters/{chapterId}/speaking-scenarios` trả danh sách tình huống của một chương. `@PathVariable` lấy `chapterId` từ URL. `principal.getName()` là email trong JWT; service tự đổi email thành `userId`.
- **L30–35**: `POST /student/speaking-scenarios/{scenarioId}/sessions?swapped=true` mở một phiên mới.
  - `swapped` là query param, mặc định `false`.
  - Khi bằng `true`, học viên đóng vai AI trong kịch bản (đổi vai).
  - Request không có body.

```java
37      /** {@code audio} is a 16 kHz mono 16-bit PCM WAV recording of one learner line. */
38      @PostMapping("/speaking-sessions/{sessionId}/turns")
39      public TurnResult submitTurn(@PathVariable long sessionId, @RequestParam int lineIndex,
40              @RequestParam MultipartFile audio, Principal principal) throws IOException {
41          return speaking.submitTurn(sessionId, lineIndex, audio.getBytes(), principal.getName());
42      }
43
44      @PostMapping("/speaking-sessions/{sessionId}/finish")
45      public SessionResult finish(@PathVariable long sessionId, Principal principal) {
46          return speaking.finish(sessionId, principal.getName());
47      }
48
49      @GetMapping("/speaking-sessions/{sessionId}")
50      public SessionResult get(@PathVariable long sessionId, Principal principal) {
51          return speaking.get(sessionId, principal.getName());
52      }
```

- **L38–42**: `POST /student/speaking-sessions/{sessionId}/turns` gửi một lượt nói. Request là `multipart/form-data` gồm 2 phần:
  - `lineIndex`: số dòng trong kịch bản. `@RequestParam` đọc được cả từ form field.
  - `audio`: file WAV 16 kHz mono 16-bit. Frontend đã chuyển đổi định dạng trước khi gửi.
  - `audio.getBytes()` đọc toàn bộ file vào mảng byte rồi đưa cho service.
- **L44–47**: `POST …/finish` kết thúc phiên và nhận nhận xét tổng kết. Không có body.
- **L49–52**: `GET …/{sessionId}` xem lại kết quả phiên. Trang kết quả gọi endpoint này.

---

## 2. DTO — `SpeakingResponses`

File: [backend/src/main/java/com/jtech/dto/response/SpeakingResponses.java](../../backend/src/main/java/com/jtech/dto/response/SpeakingResponses.java)

```java
 9      /** A piece of one script line. {@code free} marks the part the learner may replace. */
10      public record ScriptSegment(String text, Boolean free) {}
11
12      /** One line of speaking_scenario.sample_script. {@code speaker} is AI or STUDENT. */
13      public record ScriptLine(String speaker, List<ScriptSegment> segments, String translation, String hint) {
14          public String text() {
15              return segments == null ? "" : segments.stream().map(ScriptSegment::text).reduce("", String::concat);
16          }
17
18          /** The fixed (non-replaceable) text of the line, used to tell which spoken words were free. */
19          public String fixedText() {
20              return segments == null ? "" : segments.stream()
21                      .filter(s -> !Boolean.TRUE.equals(s.free())).map(ScriptSegment::text).reduce("", String::concat);
22          }
23      }
```

- **L10** `ScriptSegment`: một mảnh của câu. `free = true` đánh dấu phần học viên được tự thay, ví dụ tên đồ uống trong `[オレンジジュース]をください`. Kiểu là `Boolean` (có thể `null`) chứ không phải `boolean`, vì JSON trong DB thường không ghi trường này.
- **L13** `ScriptLine`: một dòng kịch bản, lưu trong cột JSON `speaking_scenario.sample_script`.
  - `speaker` là `"AI"` hoặc `"STUDENT"`.
  - `translation` là bản dịch tiếng Việt.
  - `hint` là gợi ý cho phần tự do.
- **L14–16** `text()`: nối mọi mảnh thành câu đầy đủ.
- **L19–22** `fixedText()`: chỉ nối các mảnh **không** tự do. Service dùng chuỗi này để biết từ nào học viên tự thay.

```java
25      public record Scenario(long id, long chapterId, String title, String situation, String aiRole,
26              String studentRole, List<ScriptLine> script, int completedCount) {}
27
28      public record SessionStarted(long id) {}
29
30      public record WordScore(String text, double accuracy, Boolean free) {}
31
32      /** One concrete correction: what went wrong with {@code word} and how to fix it. */
33      public record Tip(String word, String issue, String fix) {}
...
41      public record TurnFeedback(String verdict, String comment, String suggestion, List<Tip> tips) {}
42
43      public record TurnResult(int lineIndex, String recognizedText, List<WordScore> words, double accuracy,
44              double fluency, double completeness, double pronScore, TurnFeedback feedback) {}
45
46      public record SessionResult(long id, long scenarioId, String scenarioTitle, int turnCount, double pronScore,
47              double accuracy, double fluency, double completeness, String overallFeedback,
48              List<WordScore> weakWords) {}
```

- **L25–26** `Scenario`: một tình huống kèm toàn bộ kịch bản. `completedCount` là số phiên học viên này đã hoàn thành.
- **L28** `SessionStarted`: chỉ chứa `id` phiên mới.
- **L30** `WordScore`: điểm từng từ (0–100). `free = true` khi đó là từ học viên tự thay.
- **L33** `Tip`: một lời khuyên phát âm, gồm `word` (từ nào), `issue` (vấn đề gì) và `fix` (sửa thế nào).
- **L41** `TurnFeedback`: nhận xét Gemini cho một câu.
  - `verdict` là một trong `FOLLOWS_SCRIPT`, `FITS_SITUATION`, `UNNATURAL`, `OFF_TOPIC`, `IMPOLITE`. `INAPPROPRIATE` không bao giờ xuất hiện ở đây vì lượt đó bị từ chối (L131 của service).
  - `suggestion = null` khi câu đã đúng.
- **L43–44** `TurnResult`: kết quả một lượt nói. Đây là response của `/turns` và cũng là phần tử được lưu trong cột JSON `turns_data`.
  - 4 điểm Azure: `accuracy`, `fluency`, `completeness`, `pronScore` (điểm tổng).
  - `feedback` có thể `null` khi Gemini lỗi.
- **L46–48** `SessionResult`: kết quả cả phiên. Điểm là trung bình các lượt; `weakWords` là các từ yếu nhất.

---

## 3. Service — khởi tạo và hằng số

File: [backend/src/main/java/com/jtech/service/SpeakingService.java](../../backend/src/main/java/com/jtech/service/SpeakingService.java)

```java
30  @Service
31  public class SpeakingService {
32      private static final int MAX_AUDIO_BYTES = 4 * 1024 * 1024; // about two minutes of 16 kHz mono PCM
33      private static final double WEAK_WORD_SCORE = 85;
34      private static final int MAX_WEAK_WORDS = 12;
35      private static final TypeReference<List<ScriptLine>> SCRIPT = new TypeReference<>() {};
36      private static final TypeReference<List<TurnResult>> TURNS = new TypeReference<>() {};
37      private static final String PUBLISHED_CHAPTER = """
38              c.status = 'PUBLISHED' AND EXISTS (SELECT 1 FROM course co WHERE co.id = c.course_id
39                AND co.status = 'PUBLISHED' AND co.deleted_at IS NULL)""";
40
41      private final JdbcTemplate jdbc;
42      private final ObjectMapper json;
43      private final TransactionTemplate tx;
44      private final AzurePronunciationClient azure;
45      private final SpeakingFeedbackClient feedback;
```

- **L32**: file âm thanh tối đa 4 MB, khoảng 2 phút WAV 16 kHz mono 16-bit (32 KB/giây).
- **L33**: từ có điểm dưới 85 bị coi là "từ yếu".
- **L34**: trang kết quả hiện tối đa 12 từ yếu.
- **L35–36**: kiểu dữ liệu để Jackson đọc JSON thành `List<ScriptLine>` / `List<TurnResult>`. Cần `TypeReference` vì Java xoá kiểu generic khi chạy.
- **L37–39**: đoạn điều kiện SQL dùng lại nhiều lần. Chương phải `PUBLISHED`, và môn chứa nó cũng phải `PUBLISHED` và chưa bị xoá mềm. Alias `c` là bảng `chapter`.
- **L41–45**: các dependency:
  - `jdbc`: chạy SQL thuần.
  - `json`: Jackson.
  - `tx`: mở transaction bằng code, không dùng `@Transactional`, để chỉ phần ghi DB nằm trong transaction còn phần gọi Azure/Gemini (chậm) thì nằm ngoài.
  - `azure` và `feedback`: hai client gọi dịch vụ ngoài.

---

## 4. Service — danh sách tình huống `scenarios`

```java
56      /** Published scenarios of a published chapter that have a usable script. */
57      public List<Scenario> scenarios(long chapterId, String email) {
58          long userId = userId(email);
59          Integer chapters = jdbc.queryForObject(
60                  "SELECT COUNT(*) FROM chapter c WHERE c.id = ? AND " + PUBLISHED_CHAPTER, Integer.class, chapterId);
61          if (chapters == null || chapters == 0) throw notFound("Không tìm thấy chương học.");
62          return jdbc.query("""
63                  SELECT sc.id, sc.chapter_id, sc.title, sc.situation, sc.ai_role, sc.student_role, sc.sample_script,
64                    (SELECT COUNT(*) FROM speaking_session s WHERE s.scenario_id = sc.id AND s.user_id = ?
65                      AND s.status = 'COMPLETED') AS completed_count
66                  FROM speaking_scenario sc
67                  WHERE sc.chapter_id = ? AND sc.status = 'PUBLISHED'
68                  ORDER BY sc.display_order, sc.id
69                  """, (rs, row) -> new Scenario(rs.getLong("id"), rs.getLong("chapter_id"), rs.getString("title"),
70                  rs.getString("situation"), rs.getString("ai_role"), rs.getString("student_role"),
71                  readScript(rs.getString("sample_script")), rs.getInt("completed_count")), userId, chapterId)
72                  .stream().filter(s -> s.script().stream().anyMatch(l -> "STUDENT".equals(l.speaker()))).toList();
73      }
```

- **L58**: đổi email thành `user_account.id` (L227).
- **L59–61**: kiểm tra chương tồn tại và đã xuất bản. Không có thì trả 404. Nhờ bước này, học viên không xem được tình huống của chương nháp.
- **L62–68**: lấy các tình huống `PUBLISHED` của chương, sắp theo `display_order`.
- **L64–65**: subquery đếm số phiên `COMPLETED` của **chính học viên này** cho từng tình huống. Trang danh sách dùng số này để hiện "Đã luyện N lần".
- **L69–71**: mapper đổi mỗi dòng SQL thành `Scenario`. `readScript` parse JSON kịch bản (L233).
- **L71**: hai tham số `?` theo thứ tự xuất hiện trong SQL: `userId` cho subquery, `chapterId` cho `WHERE`.
- **L72**: bỏ tình huống không có dòng `STUDENT` nào, vì học viên không có gì để nói.

---

## 5. Service — bắt đầu phiên `start`

```java
76      public SessionStarted start(long scenarioId, boolean swapped, String email) {
77          long userId = userId(email);
78          var scripts = jdbc.queryForList("""
79                  SELECT sc.sample_script FROM speaking_scenario sc JOIN chapter c ON c.id = sc.chapter_id
80                  WHERE sc.id = ? AND sc.status = 'PUBLISHED' AND\s""" + PUBLISHED_CHAPTER, String.class, scenarioId);
81          String learner = swapped ? "AI" : "STUDENT";
82          if (scripts.isEmpty() || readScript(scripts.getFirst()).stream().noneMatch(l -> learner.equals(l.speaker())))
83              throw notFound("Không tìm thấy tình huống luyện nói.");
84          var key = new GeneratedKeyHolder();
85          jdbc.update(connection -> {
86              var statement = connection.prepareStatement(
87                      "INSERT INTO speaking_session (user_id, scenario_id, swapped) VALUES (?, ?, ?)",
88                      Statement.RETURN_GENERATED_KEYS);
89              statement.setLong(1, userId);
90              statement.setLong(2, scenarioId);
91              statement.setBoolean(3, swapped);
92              return statement;
93          }, key);
94          return new SessionStarted(key.getKey().longValue());
95      }
```

- **L78–80**: lấy kịch bản của tình huống, chỉ khi tình huống, chương và môn đều đã xuất bản. `\s` trong text block giữ lại một dấu cách ở cuối dòng để nối với `PUBLISHED_CHAPTER`.
- **L81**: xác định vai học viên **theo kịch bản gốc**. Đổi vai thì học viên nói các dòng `"AI"`.
- **L82–83**: không có tình huống, hoặc kịch bản không có dòng nào cho vai đó, thì trả 404.
- **L84–93**: `INSERT` một phiên mới. Các cột `status` (`IN_PROGRESS`), `turns_data`, `turn_count`, `input_tokens`… lấy giá trị mặc định trong DB. `RETURN_GENERATED_KEYS` yêu cầu MySQL trả về `id` tự tăng và lưu vào `key`.
- **L94**: response là `{"id": 57}`.

---

## 6. Service — chấm một lượt nói `submitTurn`

Đây là hàm quan trọng nhất. Thứ tự: kiểm tra đầu vào → Azure nhận dạng → Azure chấm → Gemini nhận xét → lưu vào DB trong transaction.

### 6.1 Kiểm tra đầu vào

```java
 97      /** Scores one learner line. Re-sending the same line replaces its earlier result. */
 98      public TurnResult submitTurn(long sessionId, int lineIndex, byte[] wav, String email) {
 99          Session session = session(sessionId, userId(email));
100          if (!"IN_PROGRESS".equals(session.status()))
101              throw new ResponseStatusException(HttpStatus.CONFLICT, "Phiên luyện nói này đã kết thúc.");
102          List<ScriptLine> script = session.context().script();
103          if (lineIndex < 0 || lineIndex >= script.size() || !"STUDENT".equals(script.get(lineIndex).speaker()))
104              throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dòng này không phải lượt nói của bạn.");
105          if (wav == null || wav.length < 1024)
106              throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không nhận được âm thanh. Hãy nói lại.");
107          if (wav.length > MAX_AUDIO_BYTES)
108              throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Đoạn ghi âm quá dài, hãy nói ngắn hơn.");
```

- **L99**: tải phiên **của đúng học viên này** (L198). Phiên của người khác cũng báo 404, không tiết lộ là phiên có tồn tại.
- **L100–101**: phiên đã kết thúc thì trả 409.
- **L102**: kịch bản lấy từ `context`. Với phiên đổi vai, kịch bản này **đã được đổi speaker** (L209–211), nên từ đây trở đi lượt của học viên luôn là `"STUDENT"`.
- **L103–104**: `lineIndex` phải nằm trong kịch bản và phải là lượt của học viên, nếu không trả 400.
- **L105–106**: file dưới 1 KB thì gần như không có âm thanh (riêng header WAV đã là 44 byte), trả 400.
- **L107–108**: quá 4 MB thì trả 413.

### 6.2 Gọi Azure hai lần

```java
110          ScriptLine line = script.get(lineIndex);
111          // Transcribe freely first: assessment against the script would bend the learner's own words
112          // (e.g. a replaced free part) back into the script. Score against what they actually said.
113          String spoken = azure.recognize(wav);
114          if (spoken == null || normalize(spoken).isEmpty())
115              throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
116                      "Chưa nghe rõ câu bạn nói. Hãy nói to, rõ hơn rồi thử lại.");
117          String reference = normalize(spoken).equals(normalize(line.text())) ? line.text() : spoken;
118          var assessment = azure.assess(wav, reference);
119          if (assessment == null || assessment.words().isEmpty())
120              throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
121                      "Chưa nghe rõ câu bạn nói. Hãy nói to, rõ hơn rồi thử lại.");
```

- **L111–113**: **lần 1 — nhận dạng tự do**, không đưa câu mẫu cho Azure. Nếu đưa câu mẫu ngay, Azure có xu hướng "nghe" theo câu mẫu, và phần học viên tự thay sẽ bị kéo về chữ trong kịch bản.
- **L114–116**: không nghe được gì thì trả 422.
- **L117**: chọn câu tham chiếu để chấm:
  - Nếu học viên nói **giống hệt** câu mẫu (sau khi bỏ dấu câu và khoảng trắng), dùng câu mẫu, vì nó có chữ Hán viết chuẩn.
  - Nếu khác, dùng chính câu học viên nói, để chấm phát âm của câu học viên thật sự nói chứ không phạt vì khác kịch bản. Gemini chấm phần nội dung ở bước sau.
- **L118**: **lần 2 — chấm phát âm** với câu tham chiếu vừa chọn.
- **L119–121**: không có từ nào được chấm thì trả 422.

### 6.3 Đánh dấu từ tự do và gọi Gemini

```java
123          boolean hasFree = line.segments().stream().anyMatch(s -> Boolean.TRUE.equals(s.free()));
124          String fixed = line.fixedText();
125          List<WordScore> words = assessment.words().stream().map(w -> new WordScore(w.text(), w.accuracy(),
126                  hasFree && !fixed.contains(w.text()) ? Boolean.TRUE : null)).toList();
127          TurnResult scored = new TurnResult(lineIndex, assessment.recognizedText(), words, assessment.accuracy(),
128                  assessment.fluency(), assessment.completeness(), assessment.pronScore(), null);
129
130          var review = feedback.reviewTurn(session.context(), lineIndex, scored);
```

- **L123**: dòng này có phần tự do hay không.
- **L124**: phần cố định của câu.
- **L125–126**: đổi từng từ Azure trả về thành `WordScore`. Một từ được đánh `free = true` khi dòng có phần tự do **và** từ đó không nằm trong phần cố định, tức là học viên tự thay. Còn lại là `null`, và Jackson vẫn ghi `"free": null` vào JSON. Frontend dùng cờ này để tô màu khác cho từ tự thay.
- **L127–128**: kết quả tạm thời gồm điểm Azure, `feedback = null`.
- **L130**: gửi cho Gemini nhận xét (phần 10.2). Trả về `null` nếu Gemini chưa cấu hình hoặc lỗi; hàm này không ném lỗi.

### 6.4 Từ chối câu thô tục

```java
131          if (review != null && SpeakingFeedbackClient.INAPPROPRIATE.equals(review.value().verdict())) {
132              // Rude speech earns no score and is not saved; only the Gemini usage is recorded.
133              jdbc.update("UPDATE speaking_session SET input_tokens = input_tokens + ?, output_tokens = output_tokens + ? WHERE id = ?",
134                      review.inputTokens(), review.outputTokens(), sessionId);
135              throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
136                      "Câu vừa nói có từ ngữ không phù hợp với tình huống. Hãy nói lại một cách lịch sự.");
137          }
138          TurnResult turn = review == null ? scored : new TurnResult(lineIndex, scored.recognizedText(), words,
139                  scored.accuracy(), scored.fluency(), scored.completeness(), scored.pronScore(), review.value());
```

- **L131**: Gemini đánh giá câu là chửi bới hoặc xúc phạm.
- **L133–134**: không lưu lượt nói, chỉ cộng số token đã dùng để theo dõi chi phí.
- **L135–136**: trả 422. Frontend hiện thông báo và yêu cầu nói lại.
- **L138–139**: ghép nhận xét Gemini vào kết quả. Record là bất biến nên phải tạo object mới. Nếu Gemini lỗi thì vẫn lưu điểm Azure, chỉ thiếu phần nhận xét.

### 6.5 Lưu vào DB trong transaction

```java
141          tx.executeWithoutResult(status -> {
142              var rows = jdbc.queryForList(
143                      "SELECT status, turns_data FROM speaking_session WHERE id = ? FOR UPDATE", sessionId);
144              if (!"IN_PROGRESS".equals(rows.getFirst().get("status")))
145                  throw new ResponseStatusException(HttpStatus.CONFLICT, "Phiên luyện nói này đã kết thúc.");
146              List<TurnResult> turns = new ArrayList<>(readTurns((String) rows.getFirst().get("turns_data")));
147              turns.removeIf(t -> t.lineIndex() == lineIndex);
148              turns.add(turn);
149              turns.sort(Comparator.comparingInt(TurnResult::lineIndex));
150              jdbc.update("""
151                      UPDATE speaking_session SET turns_data = ?, turn_count = ?,
152                        input_tokens = input_tokens + ?, output_tokens = output_tokens + ? WHERE id = ?
153                      """, write(turns), turns.size(), review == null ? 0 : review.inputTokens(),
154                      review == null ? 0 : review.outputTokens(), sessionId);
155          });
156          return turn;
157      }
```

- **L141**: mở transaction. Phần gọi Azure/Gemini ở trên có thể mất vài giây nên được để **ngoài** transaction, tránh giữ khoá DB lâu.
- **L142–143** `FOR UPDATE`: khoá dòng phiên. Nếu học viên gửi hai lượt gần như cùng lúc, request sau phải đợi request trước ghi xong, nên không lượt nào bị mất khi cả hai cùng đọc–sửa–ghi cột JSON.
- **L144–145**: kiểm tra lại trạng thái **sau khi khoá**, vì trong lúc chờ Azure/Gemini, phiên có thể đã được `finish`.
- **L146**: đọc danh sách lượt hiện có. Bọc trong `ArrayList` vì danh sách Jackson trả về có thể không sửa được.
- **L147–148**: nói lại cùng một dòng thì **thay** kết quả cũ, không thêm bản trùng.
- **L149**: sắp lượt theo thứ tự dòng.
- **L150–154**: ghi lại toàn bộ JSON, cập nhật `turn_count` và cộng dồn token Gemini.
- **L156**: trả về `TurnResult` của lượt vừa chấm.

---

## 7. Service — kết thúc phiên `finish`, `get`, `result`

```java
159      /** Ends the session with an overall review. Finishing twice returns the same result. */
160      public SessionResult finish(long sessionId, String email) {
161          Session session = session(sessionId, userId(email));
162          if ("COMPLETED".equals(session.status())) return result(session);
163          if (!"IN_PROGRESS".equals(session.status()))
164              throw new ResponseStatusException(HttpStatus.CONFLICT, "Phiên luyện nói này đã kết thúc.");
165          if (session.turns().isEmpty())
166              throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bạn cần nói ít nhất một câu trước khi kết thúc.");
167
168          var review = feedback.reviewSession(session.context(), session.turns(),
169                  average(session.turns(), TurnResult::pronScore));
170          jdbc.update("""
171                  UPDATE speaking_session SET status = 'COMPLETED', ended_at = NOW(), overall_feedback = ?,
172                    input_tokens = input_tokens + ?, output_tokens = output_tokens + ?
173                  WHERE id = ? AND status = 'IN_PROGRESS'
174                  """, review == null ? null : review.value(), review == null ? 0 : review.inputTokens(),
175                  review == null ? 0 : review.outputTokens(), sessionId);
176          return result(session(sessionId, session.userId()));
177      }
```

- **L162**: gọi `finish` lần hai (ví dụ người dùng bấm hai lần) thì trả lại kết quả cũ, không báo lỗi. Đây là thao tác idempotent.
- **L163–164**: các trạng thái khác `IN_PROGRESS` (nếu có) trả 409.
- **L165–166**: chưa nói câu nào thì không cho kết thúc, trả 400.
- **L168–169**: Gemini viết nhận xét tổng kết 3 dòng (phần 10.3), dựa trên điểm phát âm trung bình.
- **L170–175**: đánh dấu `COMPLETED` và lưu nhận xét. Điều kiện `AND status = 'IN_PROGRESS'` bảo đảm hai request `finish` chạy song song chỉ ghi một lần.
- **L176**: đọc lại phiên từ DB để trả kết quả có nhận xét mới.

```java
179      public SessionResult get(long sessionId, String email) {
180          return result(session(sessionId, userId(email)));
181      }
182
183      private SessionResult result(Session session) {
184          List<TurnResult> turns = session.turns();
185          List<WordScore> weak = turns.stream().flatMap(t -> t.words().stream())
186                  .filter(w -> w.accuracy() < WEAK_WORD_SCORE)
187                  .sorted(Comparator.comparingDouble(WordScore::accuracy)).limit(MAX_WEAK_WORDS).toList();
188          return new SessionResult(session.id(), session.scenarioId(), session.context().title(), turns.size(),
189                  average(turns, TurnResult::pronScore), average(turns, TurnResult::accuracy),
190                  average(turns, TurnResult::fluency), average(turns, TurnResult::completeness),
191                  session.overallFeedback(), weak);
192      }
```

- **L179–181** `get`: không kiểm tra trạng thái, nên phiên đang làm dở cũng xem được (lúc đó `overallFeedback = null`).
- **L185–187** từ yếu:
  - Gom mọi từ của mọi lượt.
  - Giữ từ có điểm dưới 85.
  - Sắp từ điểm thấp nhất lên đầu.
  - Lấy tối đa 12 từ.
  - Một từ có thể xuất hiện nhiều lần nếu nói sai ở nhiều lượt.
- **L188–191**: điểm của phiên là trung bình cộng các lượt, làm tròn 1 chữ số thập phân (L265).

---

## 8. Service — các hàm phụ

```java
194      private record Session(long id, long userId, long scenarioId, String status, String overallFeedback,
195              List<TurnResult> turns, SpeakingFeedbackClient.Context context) {}
196
197      /** Loads a session of {@code userId}; another learner's session is reported as not found. */
198      private Session session(long sessionId, long userId) {
199          var sessions = jdbc.query("""
200                  SELECT s.id, s.user_id, s.scenario_id, s.status, s.overall_feedback, s.turns_data, s.swapped,
201                    sc.title, sc.situation, sc.ai_role, sc.student_role, sc.sample_script
202                  FROM speaking_session s JOIN speaking_scenario sc ON sc.id = s.scenario_id
203                  WHERE s.id = ? AND s.user_id = ?
204                  """, (rs, row) -> {
205              List<ScriptLine> script = readScript(rs.getString("sample_script"));
206              boolean swapped = rs.getBoolean("swapped");
207              // A swapped session is the same conversation seen from the other side, so turn validation,
208              // scoring and the feedback prompts all work on the swapped script unchanged.
209              var context = swapped
210                      ? new SpeakingFeedbackClient.Context(rs.getString("title"), rs.getString("situation"),
211                              rs.getString("student_role"), rs.getString("ai_role"), swapSpeakers(script))
212                      : new SpeakingFeedbackClient.Context(rs.getString("title"), rs.getString("situation"),
213                              rs.getString("ai_role"), rs.getString("student_role"), script);
214              return new Session(rs.getLong("id"), rs.getLong("user_id"), rs.getLong("scenario_id"),
215                      rs.getString("status"), rs.getString("overall_feedback"), readTurns(rs.getString("turns_data")),
216                      context);
217          }, sessionId, userId);
218          if (sessions.isEmpty()) throw notFound("Không tìm thấy phiên luyện nói.");
219          return sessions.getFirst();
220      }
```

- **L194–195** `Session`: record nội bộ gom dữ liệu phiên, các lượt đã parse và `context` cho prompt.
- **L199–203**: JOIN phiên với tình huống. `AND s.user_id = ?` là **chốt bảo mật**: chỉ chủ phiên mới đọc được.
- **L209–213**: **đổi vai** bằng cách đổi cả tên vai và speaker trong kịch bản:
  - `aiRole` ⇄ `studentRole` (L211 truyền `student_role` vào vị trí `aiRole`).
  - `swapSpeakers` đổi `"AI"` ⇄ `"STUDENT"` trên từng dòng.
  - Nhờ vậy `submitTurn`, `result` và prompt Gemini không cần biết phiên có đổi vai hay không.
- **L218**: không tìm thấy, hoặc không phải phiên của mình, thì trả 404.

```java
222      private static List<ScriptLine> swapSpeakers(List<ScriptLine> script) {
223          return script.stream().map(l -> new ScriptLine("AI".equals(l.speaker()) ? "STUDENT" : "AI",
224                  l.segments(), l.translation(), l.hint())).toList();
225      }
226
227      private long userId(String email) {
228          var ids = jdbc.queryForList("SELECT id FROM user_account WHERE email = ?", Long.class, email);
229          if (ids.isEmpty()) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Không tìm thấy tài khoản.");
230          return ids.getFirst();
231      }
232
233      private List<ScriptLine> readScript(String value) {
234          if (value == null || value.isBlank()) return List.of();
235          try {
236              return json.readValue(value, SCRIPT).stream()
237                      .filter(l -> l.segments() != null && !l.segments().isEmpty()).toList();
238          } catch (JsonProcessingException e) {
239              throw new IllegalStateException("Invalid speaking_scenario.sample_script", e);
240          }
241      }
```

- **L222–225**: tạo bản sao mỗi dòng với speaker đã đổi; nội dung giữ nguyên.
- **L227–231**: tra `id` từ email. Không có thì trả 401, trường hợp tài khoản bị xoá sau khi token được cấp.
- **L233–241**: parse JSON kịch bản và bỏ dòng không có `segments`. JSON hỏng là lỗi dữ liệu và thành lỗi 500 (`IllegalStateException`).

```java
243      private List<TurnResult> readTurns(String value) { ... json.readValue(value, TURNS) ... }   // L243–250
252      private String write(Object value) { ... json.writeValueAsString(value) ... }             // L252–258
```

- **L243–258**: đọc/ghi cột `turns_data`, cấu trúc giống `readScript`. `turns_data` trống thì trả về danh sách rỗng.

```java
260      /** Text without punctuation or spaces, for comparing what was said with the script. */
261      static String normalize(String text) {
262          return text == null ? "" : text.replaceAll("[\\p{P}\\p{S}\\p{Z}\\s]", "");
263      }
264
265      private static double average(List<TurnResult> turns, ToDoubleFunction<TurnResult> score) {
266          if (turns.isEmpty()) return 0;
267          double mean = turns.stream().mapToDouble(score).average().orElse(0);
268          return Math.round(mean * 10) / 10.0;
269      }
```

- **L262**: xoá mọi dấu câu (`\p{P}`, gồm cả `。`, `、`), ký hiệu (`\p{S}`) và khoảng trắng (`\p{Z}`, `\s`). Ví dụ `"お水を、ください。"` → `"お水をください"`. Hàm có phạm vi package (không `private`) vì `SpeakingFeedbackClient` cũng dùng.
- **L265–269**: trung bình cộng, làm tròn 1 chữ số thập phân (`87.25` → `87.3`). Danh sách rỗng trả `0`.

---

## 9. Azure — `AzurePronunciationClient`

File: [backend/src/main/java/com/jtech/service/AzurePronunciationClient.java](../../backend/src/main/java/com/jtech/service/AzurePronunciationClient.java)

### 9.1 Cấu hình

```java
34      public record Word(String text, double accuracy) {}
35
36      public record Assessment(String recognizedText, List<Word> words, double accuracy, double fluency,
37              double completeness, double pronScore) {}
...
43      private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
44
45      public AzurePronunciationClient(ObjectMapper json,
46              @Value("${app.speaking.azure.key:}") String key,
47              @Value("${app.speaking.azure.region:}") String region,
48              @Value("${app.speaking.azure.language:ja-JP}") String language) {
...
55      public boolean configured() {
56          return !key.isBlank() && !region.isBlank();
57      }
```

- **L34–37**: kết quả chấm đã được rút gọn từ JSON của Azure.
- **L43**: một `HttpClient` dùng chung, timeout kết nối 10 giây.
- **L46–48**: đọc cấu hình từ `application.yml`. Key và region lấy từ biến môi trường (`AZURE_SPEECH_KEY`, `AZURE_SPEECH_REGION`). Ngôn ngữ mặc định là `ja-JP`.
- **L55–57**: thiếu key hoặc region thì coi như chưa cấu hình.

### 9.2 `recognize` — nhận dạng tự do

```java
64      public String recognize(byte[] wav) {
65          JsonNode root = send(wav, null);
66          if (!"Success".equals(root.path("RecognitionStatus").asText())) return null;
67          String text = root.path("DisplayText").asText("").trim();
68          // The display form turns spoken numbers into digits (ふたり → 2人), which loses the reading:
69          // assessing against "2人" then expects に-にん. The lexical form keeps what was actually said.
70          if (DIGIT.matcher(text).find()) {
71              String lexical = WHITESPACE.matcher(root.path("NBest").path(0).path("Lexical").asText("")).replaceAll("");
72              if (!lexical.isEmpty()) return lexical;
73          }
74          return text.isEmpty() ? null : text;
75      }
76
77      private static final Pattern DIGIT = Pattern.compile("[0-9０-９]");
78      private static final Pattern WHITESPACE = Pattern.compile("\\s+");
```

- **L65**: gửi audio **không kèm** thiết lập chấm điểm, nên Azure chỉ chép lại lời nói.
- **L66**: Azure trả `RecognitionStatus` là `"Success"`, `"NoMatch"`, `"InitialSilenceTimeout"`… Khác `"Success"` thì trả `null`.
- **L67** `DisplayText`: câu đã định dạng, có dấu câu và chữ Hán.
- **L70–73**: nếu câu có chữ số (cả số thường lẫn số toàn khổ `０-９`), dùng dạng `Lexical` (chép đúng như đọc, ví dụ `ふたり`) và bỏ khoảng trắng. Lý do: nếu chấm theo `2人`, Azure sẽ chờ học viên đọc `に-にん`, và câu đọc đúng `ふたり` bị chấm sai.
- **L74**: câu rỗng thì trả `null`.

### 9.3 `assess` — chấm phát âm

```java
81      public Assessment assess(byte[] wav, String referenceText) {
82          try {
83              String settings = json.writeValueAsString(Map.of(
84                      "ReferenceText", referenceText,
85                      "GradingSystem", "HundredMark",
86                      "Granularity", "Word",
87                      "Dimension", "Comprehensive"));
88              return parse(send(wav, settings));
89          } catch (IOException e) {
90              log.warn("Azure pronunciation assessment error", e);
91              throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Không kết nối được dịch vụ chấm phát âm.");
92          }
93      }
```

- **L83–87**: thiết lập chấm điểm:
  - `ReferenceText`: câu tham chiếu (đã chọn ở L117 của service).
  - `HundredMark`: thang 0–100.
  - `Word`: chấm đến từng từ.
  - `Comprehensive`: trả đủ accuracy, fluency, completeness và điểm tổng.
- **L88**: gửi rồi parse kết quả (L131).
- **L89–92**: lỗi khi tạo JSON thì trả 502.

### 9.4 `send` — gọi REST API Azure

```java
 96      private JsonNode send(byte[] wav, String assessmentSettings) {
 97          if (!configured())
 98              throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
 99                      "Chức năng chấm phát âm chưa được cấu hình trên máy chủ.");
100          try {
101              // profanity=raw keeps swear words in the transcript (the default masks them as ***),
102              // so the AI review can recognise rude speech.
103              var uri = URI.create("https://" + region + ".stt.speech.microsoft.com/speech/recognition/conversation/"
104                      + "cognitiveservices/v1?format=detailed&profanity=raw&language="
105                      + URLEncoder.encode(language, StandardCharsets.UTF_8));
106              var builder = HttpRequest.newBuilder(uri)
107                      .timeout(Duration.ofSeconds(30))
108                      .header("Ocp-Apim-Subscription-Key", key)
109                      .header("Content-Type", "audio/wav; codecs=audio/pcm; samplerate=16000")
110                      .header("Accept", "application/json");
111              if (assessmentSettings != null)
112                  builder.header("Pronunciation-Assessment",
113                          Base64.getEncoder().encodeToString(assessmentSettings.getBytes(StandardCharsets.UTF_8)));
114              var request = builder.POST(HttpRequest.BodyPublishers.ofByteArray(wav)).build();
115              var response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
116              if (response.statusCode() != 200) {
117                  log.warn("Azure speech request failed: HTTP {} {}", response.statusCode(), response.body());
118                  throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
119                          "Không chấm được phát âm lúc này. Hãy thử nói lại.");
120              }
121              return json.readTree(response.body());
122          } catch (IOException e) { ... 502 ... }                       // L122–124
123          catch (InterruptedException e) { ... 503 ... }               // L125–128
```

- **L97–99**: chưa cấu hình Azure thì trả 503 với thông báo rõ ràng.
- **L103–105**: URL theo region, kèm 3 tham số:
  - `format=detailed`: trả thêm `NBest`, bao gồm điểm và dạng lexical.
  - `profanity=raw`: giữ nguyên từ chửi thay vì che bằng `***`, để Gemini còn nhận ra.
  - `language=ja-JP`.
- **L107**: mỗi request được tối đa 30 giây.
- **L108**: xác thực bằng subscription key trong header. Key không bao giờ nằm trên URL.
- **L109**: khai báo định dạng âm thanh. Đây là lý do frontend phải chuyển sang WAV PCM 16 kHz.
- **L111–113**: chỉ khi chấm điểm mới gửi thêm header `Pronunciation-Assessment` (JSON thiết lập mã hoá base64).
- **L114**: body là các byte WAV thô.
- **L116–120**: Azure trả khác 200 thì ghi log và trả 502 cho frontend.
- **L122–128**: lỗi mạng trả 502. Thread bị ngắt thì khôi phục cờ interrupt và trả 503.

### 9.5 `parse` — đọc điểm

```java
131      private Assessment parse(JsonNode root) {
132          if (!"Success".equals(root.path("RecognitionStatus").asText())) return null;
133          JsonNode best = root.path("NBest").path(0);
134          if (best.isMissingNode()) return null;
135          List<Word> words = new ArrayList<>();
136          for (JsonNode word : best.path("Words")) {
137              // Insertions are extra words the reference does not contain; they carry no accuracy.
138              if ("Insertion".equals(field(word, "ErrorType").asText())) continue;
139              words.add(new Word(word.path("Word").asText(), field(word, "AccuracyScore").asDouble()));
140          }
141          String text = root.path("DisplayText").asText(best.path("Display").asText(""));
142          return new Assessment(text, words, field(best, "AccuracyScore").asDouble(),
143                  field(best, "FluencyScore").asDouble(), field(best, "CompletenessScore").asDouble(),
144                  field(best, "PronScore").asDouble());
145      }
146
151      private static JsonNode field(JsonNode node, String name) {
152          JsonNode direct = node.path(name);
153          return direct.isMissingNode() ? node.path("PronunciationAssessment").path(name) : direct;
154      }
```

- **L133**: lấy kết quả tốt nhất, phần tử đầu tiên của `NBest`.
- **L136–140**: duyệt từng từ. Bỏ từ `Insertion` (từ thừa, không có trong câu tham chiếu nên không có điểm).
- **L141**: câu nhận dạng; nếu thiếu `DisplayText` thì dùng `NBest[0].Display`.
- **L142–144**: 4 điểm tổng của câu.
- **L151–154**: REST API đặt điểm trực tiếp trên node, còn Speech SDK đặt dưới `PronunciationAssessment`. Hàm này đọc được cả hai kiểu.

---

## 10. Gemini — `SpeakingFeedbackClient`

File: [backend/src/main/java/com/jtech/service/SpeakingFeedbackClient.java](../../backend/src/main/java/com/jtech/service/SpeakingFeedbackClient.java)

### 10.1 Hằng số và cấu hình

```java
36      /** Verdict for rude or abusive speech; such a turn is rejected instead of scored. */
37      public static final String INAPPROPRIATE = "INAPPROPRIATE";
38      /** Verdict for curt or provocative but not abusive speech; the turn is kept and the learner must say it again. */
39      public static final String IMPOLITE = "IMPOLITE";
40      /** Verdict for a reply that does not answer the line before it; the learner must answer again. */
41      public static final String OFF_TOPIC = "OFF_TOPIC";
42      private static final Set<String> VERDICTS =
43              Set.of("FOLLOWS_SCRIPT", "FITS_SITUATION", "UNNATURAL", OFF_TOPIC, IMPOLITE, INAPPROPRIATE);
44
45      /** Scenario details the prompts need. */
46      public record Context(String title, String situation, String aiRole, String studentRole, List<ScriptLine> script) {}
47
48      public record Reply<T>(T value, int inputTokens, int outputTokens) {}
...
56      private volatile boolean sendThinkingConfig = true;
57
58      public SpeakingFeedbackClient(ObjectMapper json,
59              @Value("${app.speaking.gemini.api-key:}") String apiKey,
60              @Value("${app.speaking.gemini.model:gemini-3.8-flash}") String model,
61              @Value("${app.speaking.gemini.timeout-seconds:60}") long timeoutSeconds) {
```

- **L37–43**: 6 mức đánh giá, xếp từ tốt tới xấu:
  - `FOLLOWS_SCRIPT`: đúng câu mẫu.
  - `FITS_SITUATION`: khác câu mẫu nhưng hợp tình huống.
  - `UNNATURAL`: đúng ý nhưng sai ngữ pháp hoặc không tự nhiên.
  - `OFF_TOPIC`: lạc đề. Frontend bắt học viên nói lại.
  - `IMPOLITE`: thiếu lịch sự. Frontend bắt học viên nói lại.
  - `INAPPROPRIATE`: thô tục. Backend từ chối, không lưu.
- **L46** `Context`: thông tin tình huống đưa vào prompt.
- **L48** `Reply<T>`: kết quả kèm số token vào/ra, để lưu chi phí.
- **L56**: cờ nhớ xem model có nhận `thinkingConfig` không (L221–225). `volatile` vì nhiều request chạy song song cùng đọc và ghi cờ này.
- **L59–61**: API key lấy từ biến môi trường. Model mặc định trong code là `gemini-3.8-flash`, nhưng `application.yml` ghi đè thành `${GEMINI_MODEL:gemini-3.1-flash-lite}`, nên khi chạy thực tế dùng giá trị trong yml.

### 10.2 `reviewTurn` — nhận xét một câu

```java
69      public Reply<TurnFeedback> reviewTurn(Context context, int lineIndex, TurnResult turn) {
70          ScriptLine line = context.script().get(lineIndex);
71          String wordScores = turn.words().stream()
72                  .map(w -> w.text() + " " + Math.round(w.accuracy())).collect(Collectors.joining(", "));
73          String prompt = """
74                  Bạn là giáo viên tiếng Nhật khó tính nhưng tận tâm, chữa một câu nói của học viên người Việt trong bài luyện hội thoại nhập vai.
75                  %s
76                  Câu người đối thoại vừa nói ngay trước lượt này: %s
77                  Câu học viên cần nói (dòng %d): %s
78                  Phần trong [ ] là phần học viên được phép thay bằng từ khác hợp tình huống. Gợi ý: %s
79                  Học viên thực tế nói (nhận dạng giọng nói): %s
...                 (L80–115: luật chấm — xem tóm tắt bên dưới)
116                  """.formatted(describe(context), previousLine(context, lineIndex), lineIndex, marked(line),
117                  line.hint() == null ? "không có" : line.hint(), turn.recognizedText(),
118                  Math.round(turn.accuracy()), Math.round(turn.fluency()), Math.round(turn.completeness()),
119                  wordScores.isEmpty() ? "không có" : wordScores);
```

- **L71–72**: điểm từng từ dạng `"お水 92, ください 78"`.
- **L74–79**: phần đầu prompt cho Gemini biết tình huống, câu người đối thoại vừa nói, câu mẫu (phần tự do đặt trong `[ ]`), gợi ý và câu học viên thực sự nói.
- **L80–115** (tóm tắt nội dung luật trong prompt):
  - **L80**: chữ số có thể do bản chép tự động tạo ra, không được coi là đọc sai.
  - **L81–82**: điểm Azure tổng và từng từ.
  - **L84**: trước hết tự hỏi câu học viên có đáp đúng ý câu trước không; đúng ngữ pháp nhưng lạc đề vẫn là `OFF_TOPIC`.
  - **L86–87**: `verdict` chỉ chấm **nội dung**, không chấm phát âm. Từ đệm (えっと) không bị tính là lỗi.
  - **L89–95**: định nghĩa 6 mức `verdict`. `INAPPROPRIATE` chỉ dùng khi câu vừa lạc đề vừa nghe giống từ chửi đã biết, vì Azure có thể nghe nhầm.
  - **L97**: nhiều lỗi thì lấy mức nặng nhất.
  - **L99–102** `comment`: 1–2 câu tiếng Việt, không khen chung chung.
  - **L104** `suggestion`: câu tiếng Nhật tốt hơn, hoặc chuỗi rỗng.
  - **L106–110** `tips`: tối đa 3 mục, chỉ cho từ có điểm dưới 80, dựa trên các lỗi người Việt hay mắc (trường âm, っ, ん…).
  - **L112–113**: ví dụ comment tệ và comment tốt.
  - **L115**: `verdict` phải khớp với `comment` và `suggestion`.
- **L116–119**: điền các `%s`/`%d` theo thứ tự xuất hiện.

```java
120          Map<String, Object> tip = Map.of("type", "OBJECT",
121                  "properties", Map.of(
122                          "word", Map.of("type", "STRING"),
123                          "issue", Map.of("type", "STRING"),
124                          "fix", Map.of("type", "STRING")),
125                  "required", List.of("word", "issue", "fix"));
126          Map<String, Object> schema = Map.of("type", "OBJECT",
127                  "properties", Map.of(
128                          "verdict", Map.of("type", "STRING", "enum", List.copyOf(VERDICTS)),
129                          "comment", Map.of("type", "STRING"),
130                          "suggestion", Map.of("type", "STRING"),
131                          "tips", Map.of("type", "ARRAY", "items", tip)),
132                  "required", List.of("verdict", "comment", "suggestion", "tips"),
133                  // The verdict comes last so the model settles it after writing its review, not before.
134                  "propertyOrdering", List.of("comment", "suggestion", "tips", "verdict"));
135          Reply<JsonNode> reply = generate(prompt, schema);
136          if (reply == null) return null;
```

- **L120–134** `responseSchema`: buộc Gemini trả về JSON đúng cấu trúc.
  - **L128** `enum`: `verdict` chỉ được là 1 trong 6 giá trị.
  - **L134** `propertyOrdering`: model viết `comment` → `suggestion` → `tips` trước, rồi mới viết `verdict`. Như vậy `verdict` dựa trên phần nhận xét đã viết, ít mâu thuẫn hơn.
- **L135–136**: gọi Gemini; lỗi thì trả `null`.

```java
137          String verdict = reply.value().path("verdict").asText();
138          String comment = reply.value().path("comment").asText("").trim();
139          if (!VERDICTS.contains(verdict) || comment.isEmpty()) return null;
140          String suggestion = reply.value().path("suggestion").asText("").trim();
141          // The model sometimes repeats the learner's own sentence as the "better" one; that is no suggestion.
142          if (SpeakingService.normalize(suggestion).equals(SpeakingService.normalize(turn.recognizedText())))
143              suggestion = "";
144          // A tip must point at a word the learner actually said and say how to fix it; anything else is noise.
145          String said = SpeakingService.normalize(turn.recognizedText());
146          List<Tip> tips = new ArrayList<>();
147          for (JsonNode node : reply.value().path("tips")) {
148              String word = node.path("word").asText("").trim();
149              String issue = node.path("issue").asText("").trim();
150              String fix = node.path("fix").asText("").trim();
151              boolean spoken = !word.isEmpty() && said.contains(SpeakingService.normalize(word));
152              if (spoken && !issue.isEmpty() && !fix.isEmpty() && tips.size() < 3) tips.add(new Tip(word, issue, fix));
153          }
154          return new Reply<>(new TurnFeedback(verdict, comment, suggestion.isEmpty() ? null : suggestion, tips),
155                  reply.inputTokens(), reply.outputTokens());
156      }
```

- **L139**: `verdict` lạ hoặc `comment` rỗng thì bỏ toàn bộ nhận xét, chỉ lưu điểm Azure.
- **L142–143**: model chép lại đúng câu học viên làm "gợi ý" thì xoá gợi ý.
- **L151–152**: chỉ giữ tip khi từ đó **thực sự có** trong câu học viên nói và có đủ `issue` lẫn `fix`. Tối đa 3 tip.
- **L154**: `suggestion` rỗng được đổi thành `null`.

### 10.3 `reviewSession` — nhận xét tổng kết

```java
159      public Reply<String> reviewSession(Context context, List<TurnResult> turns, double pronScore) {
160          String spoken = turns.stream().map(t -> "- Dòng %d: \"%s\" (phát âm %d/100%s)".formatted(t.lineIndex(),
161                  t.recognizedText(), Math.round(t.pronScore()),
162                  t.feedback() == null ? "" : ", " + t.feedback().verdict())).collect(Collectors.joining("\n"));
163          String prompt = """
164                  Bạn là giáo viên tiếng Nhật. Viết nhận xét tổng kết cho học viên người Việt sau một phiên luyện hội thoại nhập vai.
165                  %s
166                  Các câu học viên đã nói:
167                  %s
168                  Điểm phát âm trung bình: %d/100.
169
170                  Viết bằng tiếng Việt đúng 3 dòng, mỗi dòng một câu ngắn và bắt đầu bằng ký hiệu sau:
171                  ✓ điểm làm tốt
172                  △ điểm cần cải thiện nhất (ngữ pháp, cách nói hoặc âm cụ thể)
173                  💡 một lời khuyên luyện tập
174                  Khi trích tiếng Nhật, đặt trong 「」.
175                  """.formatted(describe(context), spoken, Math.round(pronScore));
176          Map<String, Object> schema = Map.of("type", "OBJECT",
177                  "properties", Map.of("feedback", Map.of("type", "STRING")),
178                  "required", List.of("feedback"));
179          Reply<JsonNode> reply = generate(prompt, schema);
180          if (reply == null) return null;
181          String feedback = reply.value().path("feedback").asText("").trim();
182          return feedback.isEmpty() ? null : new Reply<>(feedback, reply.inputTokens(), reply.outputTokens());
183      }
```

- **L160–162**: liệt kê từng câu đã nói kèm điểm và `verdict`, ví dụ `- Dòng 1: "お水をください" (phát âm 88/100, FOLLOWS_SCRIPT)`.
- **L170–174**: yêu cầu đúng 3 dòng bắt đầu bằng ✓, △, 💡. Frontend tách nhận xét theo dòng để hiển thị.
- **L176–178**: schema chỉ có một trường chuỗi `feedback`.
- **L182**: chuỗi rỗng thì trả `null`.

### 10.4 Hàm phụ dựng prompt

```java
185      private String describe(Context context) {
186          String script = IntStream.range(0, context.script().size()).mapToObj(i -> {
187              ScriptLine line = context.script().get(i);
188              String who = "AI".equals(line.speaker()) ? context.aiRole() : context.studentRole() + " (học viên)";
189              return "%d. %s: %s — %s".formatted(i, who, marked(line), line.translation());
190          }).collect(Collectors.joining("\n"));
...                 (L191–197: ghép "Tình huống / Vai AI / Vai học viên / Kịch bản mẫu")
200      /** The other speaker's line the learner is answering, so the review can judge whether the reply fits it. */
201      static String previousLine(Context context, int lineIndex) {
202          for (int i = lineIndex - 1; i >= 0; i--) {
203              ScriptLine line = context.script().get(i);
204              if ("AI".equals(line.speaker())) return marked(line).replace("[", "").replace("]", "");
205          }
206          return "không có (học viên mở đầu hội thoại)";
207      }
208
209      /** The line's text with replaceable parts wrapped in [ ]. */
210      private static String marked(ScriptLine line) {
211          return line.segments().stream()
212                  .map(s -> Boolean.TRUE.equals(s.free()) ? "[" + s.text() + "]" : s.text())
213                  .collect(Collectors.joining());
214      }
```

- **L186–190**: in cả kịch bản thành các dòng `"0. Nhân viên: いらっしゃいませ — Xin mời vào"`. Dòng của học viên được ghi thêm "(học viên)".
- **L202–206**: đi ngược từ dòng hiện tại để tìm câu gần nhất của AI, tức câu học viên đang đáp lại. Không có thì học viên là người mở đầu.
- **L210–214**: bọc phần tự do trong `[ ]`.

### 10.5 `generate` và `send` — gọi Gemini

```java
216      private Reply<JsonNode> generate(String prompt, Map<String, Object> schema) {
217          if (apiKey.isBlank()) return null;
218          try {
219              boolean withThinking = sendThinkingConfig;
220              var response = send(prompt, schema, withThinking);
221              if (response.statusCode() == 400 && withThinking) {
222                  // Some models (e.g. Lite ones) reject thinkingConfig; retry once without it.
223                  log.info("Gemini model {} returned HTTP 400; retrying without thinkingConfig", model);
224                  response = send(prompt, schema, false);
225                  if (response.statusCode() == 200) sendThinkingConfig = false;
226              } else if (response.statusCode() == 503 || response.statusCode() == 429) {
227                  // Overloaded or rate limited: these are usually short-lived, so wait briefly and retry once.
228                  log.info("Gemini model {} returned HTTP {}; retrying once", model, response.statusCode());
229                  Thread.sleep(1500);
230                  response = send(prompt, schema, withThinking);
231              }
232              if (response.statusCode() != 200) {
233                  log.warn("Gemini feedback failed: HTTP {} {}", response.statusCode(), response.body());
234                  return null;
235              }
236              JsonNode root = json.readTree(response.body());
237              StringBuilder text = new StringBuilder();
238              for (JsonNode part : root.path("candidates").path(0).path("content").path("parts"))
239                  text.append(part.path("text").asText(""));
240              if (text.isEmpty()) return null;
241              JsonNode usage = root.path("usageMetadata");
242              return new Reply<>(json.readTree(text.toString()), usage.path("promptTokenCount").asInt(),
243                      usage.path("candidatesTokenCount").asInt());
244          } catch (InterruptedException e) {
245              Thread.currentThread().interrupt();
246              return null;
247          } catch (Exception e) {
248              log.warn("Gemini feedback error", e);
249              return null;
250          }
251      }
```

- **L217**: không có API key thì trả `null`. Tính năng chấm phát âm vẫn chạy, chỉ không có nhận xét.
- **L221–225**: HTTP 400 khi đang gửi `thinkingConfig` có thể là do model không hỗ trợ trường này. Gửi lại một lần không kèm `thinkingConfig`; nếu thành công thì tắt cờ cho mọi request sau.
- **L226–231**: 503 (quá tải) hoặc 429 (vượt hạn mức) thì đợi 1,5 giây rồi thử lại một lần.
- **L232–235**: vẫn lỗi thì ghi log và trả `null`.
- **L237–240**: nối các `parts[].text` của câu trả lời đầu tiên. Khi có `responseSchema`, nội dung này là một chuỗi JSON.
- **L242–243**: parse chuỗi đó thành `JsonNode` và lấy số token từ `usageMetadata`.
- **L244–250**: mọi lỗi (mạng, JSON hỏng…) đều trả `null`. Lớp này **không bao giờ ném lỗi**, đúng như Javadoc ở L29–31.

```java
253      private HttpResponse<String> send(String prompt, Map<String, Object> schema, boolean withThinking)
254              throws Exception {
255          var config = new java.util.LinkedHashMap<String, Object>();
256          config.put("temperature", 0.3);
257          config.put("responseMimeType", "application/json");
258          config.put("responseSchema", schema);
259          // Short feedback does not need reasoning; skipping it keeps each turn fast.
260          if (withThinking) config.put("thinkingConfig", Map.of("thinkingBudget", 0));
261          var body = Map.of(
262                  "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", prompt)))),
263                  "generationConfig", config);
264          var uri = URI.create("https://generativelanguage.googleapis.com/v1beta/models/"
265                  + URLEncoder.encode(model, StandardCharsets.UTF_8) + ":generateContent");
266          var request = HttpRequest.newBuilder(uri)
267                  .timeout(timeout)
268                  .header("x-goog-api-key", apiKey)
269                  .header("Content-Type", "application/json")
270                  .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body), StandardCharsets.UTF_8))
271                  .build();
272          return http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
273      }
```

- **L256**: `temperature 0.3` cho câu trả lời ổn định, ít ngẫu nhiên.
- **L257–258**: bắt Gemini trả JSON theo schema.
- **L260** `thinkingBudget: 0`: tắt chế độ suy luận để mỗi lượt nhanh hơn.
- **L261–263**: body chuẩn của `generateContent`: một tin nhắn `user` chứa prompt, kèm `generationConfig`.
- **L264–265**: URL theo tên model. Tên được mã hoá URL để an toàn.
- **L267**: timeout của request, mặc định 60 giây (`GEMINI_TIMEOUT_SECONDS`).
- **L268**: API key gửi qua header `x-goog-api-key`, không đặt trên URL.

---

## 11. Tóm tắt luồng `submitTurn`

```text
POST /student/speaking-sessions/57/turns   (multipart: lineIndex=2, audio=turn.wav)
 └─ Controller.submitTurn → audio.getBytes()
     └─ SpeakingService.submitTurn
         ├─ session(57, userId)            404 nếu không phải của mình
         ├─ status IN_PROGRESS?            409
         ├─ lineIndex là lượt STUDENT?     400
         ├─ 1 KB ≤ wav ≤ 4 MB?             400 / 413
         ├─ azure.recognize(wav)           → "お水をください"        (rỗng → 422)
         ├─ reference = câu mẫu nếu khớp, ngược lại câu vừa nói
         ├─ azure.assess(wav, reference)   → điểm + từng từ          (rỗng → 422)
         ├─ đánh dấu từ free
         ├─ feedback.reviewTurn(...)       → verdict/comment/suggestion/tips (null nếu lỗi)
         │    └─ INAPPROPRIATE → chỉ cộng token, 422
         └─ tx: SELECT … FOR UPDATE → thay lượt cùng lineIndex → UPDATE turns_data
 ← TurnResult JSON
```

Xem thêm:

- [../speaking-flow.md](../speaking-flow.md): bảng tham số, mã lỗi và cấu trúc JSON.
- [speaking-frontend.md](speaking-frontend.md): frontend ghi âm, chuyển sang WAV, gửi lượt và xử lý `verdict` như thế nào.
