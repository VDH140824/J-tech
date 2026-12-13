# Đọc code từng dòng — AI Reading (Backend)

Tài liệu đi theo đường chạy của request trong backend Spring Boot: Controller → Service → Gemini client → Repository. Mỗi phần gồm: link tới file kèm số dòng, đoạn code chép nguyên văn từ codebase, rồi giải thích theo số dòng (`L68` = dòng 68 của file đó).

> Tài liệu tổng quan về tham số và response: [../ai-reading-flow.md](../ai-reading-flow.md). Phần frontend: [ai-reading-frontend.md](ai-reading-frontend.md).
>
> Code được chép theo trạng thái branch `An` ngày 01/12/2026. `ReadingGeneratorClient.java` đang có thay đổi chưa commit; nếu sau này file đổi thì số dòng có thể lệch.

## Mục lục

1. [Controller](#1-controller--studentaireadingcontrollerjava)
2. [DTO](#2-dto)
3. [Service – tạo bài `create`](#3-service--tạo-bài-create)
4. [Service – xem bài `get`](#4-service--xem-bài-get)
5. [Service – nộp bài `submit`](#5-service--nộp-bài-submit)
6. [Service – lịch sử và thưởng xu](#6-service--lịch-sử-và-thưởng-xu)
7. [Service – các hàm phụ](#7-service--các-hàm-phụ)
8. [Gemini client – `ReadingGeneratorClient`](#8-gemini-client--readinggeneratorclient)
9. [Repository – `AiReadingRepository`](#9-repository--aireadingrepository)
10. [`McqAnswerData.letter`](#10-mcqanswerdataletter)

---

## 1. Controller — `StudentAiReadingController.java`

File: [backend/src/main/java/com/jtech/controller/StudentAiReadingController.java](../../backend/src/main/java/com/jtech/controller/StudentAiReadingController.java)

```java
11  /** Trang "Đọc hiểu AI" của học viên. */
12  @RestController
13  @RequestMapping("/student/ai-reading")
14  @PreAuthorize("hasAnyAuthority('ROLE_STUDENT', 'STUDENT')")
15  public class StudentAiReadingController {
16      private final AiReadingService service;
17      private final FeedbackService access;
18
19      public StudentAiReadingController(AiReadingService service, FeedbackService access) {
20          this.service = service;
21          this.access = access;
22      }
```

- **L12** `@RestController`: mọi hàm trả về object Java, Spring tự chuyển thành JSON.
- **L13** `@RequestMapping`: mọi endpoint trong class bắt đầu bằng `/student/ai-reading`.
- **L14** `@PreAuthorize`: chỉ token có quyền `ROLE_STUDENT` hoặc `STUDENT` mới gọi được; sai quyền → 403.
- **L16–17**: hai dependency. `service` chứa nghiệp vụ. `access` là `FeedbackService`, được mượn hàm `actor()` để đổi `Principal` thành user.
- **L19–22**: constructor injection — Spring tự truyền 2 bean vào.

```java
24      /** Tạo bài đọc mới (hoặc trả lại bài chưa nộp của cùng lesson). */
25      @PostMapping
26      public AiReadingResponses.Detail create(@RequestBody(required = false) AiReadingRequests.Create request,
27              Principal principal) {
28          return service.create(request, studentId(principal));
29      }
```

- **L25** `POST /student/ai-reading`.
- **L26** `@RequestBody(required = false)`: body có thể trống; khi trống `request = null` (service sẽ trả 400 "Vui lòng chọn môn học hoặc bài học.").
- **L27** `Principal`: Spring Security đưa vào; `getName()` là email trong JWT.
- **L28**: lấy id học viên rồi chuyển cho service.

```java
31      @GetMapping
32      public AiReadingResponses.Page history(@RequestParam(defaultValue = "0") int page,
33              @RequestParam(defaultValue = "10") int size, Principal principal) {
34          return service.history(studentId(principal), page, size);
35      }
36
37      @GetMapping("/{id}")
38      public AiReadingResponses.Detail get(@PathVariable Long id, Principal principal) {
39          return service.get(id, studentId(principal));
40      }
41
42      @PostMapping("/{id}/submit")
43      public AiReadingResponses.Result submit(@PathVariable Long id, @RequestBody AiReadingRequests.Submit request,
44              Principal principal) {
45          return service.submit(id, studentId(principal), request);
46      }
47
48      private long studentId(Principal principal) {
49          return access.actor(principal, "STUDENT").getUserId();
50      }
```

- **L31–35** `GET /student/ai-reading?page=&size=`: `page` mặc định 0, `size` mặc định 10 (service còn giới hạn lại).
- **L37–40** `GET /student/ai-reading/{id}`: `{id}` trên URL gán vào `id`.
- **L42–46** `POST /student/ai-reading/{id}/submit`: body bắt buộc (`@RequestBody` mặc định `required = true`); thiếu body → 400 của Spring.
- **L48–50** `studentId`: `FeedbackService.actor()` tìm user theo email, kiểm tra `status = ACTIVE` và role đúng `STUDENT`, sai thì ném `AccessDeniedException` (403). Trả về `userId`.

## 2. DTO

File: [dto/request/AiReadingRequests.java](../../backend/src/main/java/com/jtech/dto/request/AiReadingRequests.java), [dto/response/AiReadingResponses.java](../../backend/src/main/java/com/jtech/dto/response/AiReadingResponses.java)

```java
/** Ưu tiên lessonId (bài READING), sau đó chapterId, cuối cùng courseId. */
public record Create(Long lessonId, Long courseId, Long chapterId) {}

/** answers: chỉ số câu ("0", "1", ...) → chữ cái A–D. */
public record Submit(Map<String, String> answers) {}
```

- `record`: class bất biến, Jackson tự map JSON `{ "lessonId": 5 }` vào. Kiểu `Long` (chữ hoa) để nhận được `null` khi field vắng.
- `Submit.answers`: key là **chuỗi** chỉ số câu vì key của JSON object luôn là chuỗi.

```java
public record Question(int index, String content, Map<String, String> options) {}
public record QuestionResult(int index, String selected, String correctAnswer, boolean correct, String explanation) {}
public record Result(int total, int correct, BigDecimal score, BigDecimal passingScore, boolean passed,
    long coinsAwarded, String translationVi, List<QuestionResult> results) {}
public record Detail(Long id, String title, String passageJp, Long courseId, String courseName, Long chapterId,
    Integer chapterNo, Long lessonId, String status, List<Question> questions, LocalDateTime createdAt,
    Result result) {}
public record HistoryItem(Long id, String title, String courseName, Integer chapterNo, String status,
    int totalQuestions, int correctCount, long coinsAwarded, LocalDateTime createdAt, LocalDateTime submittedAt) {}
public record Page(List<HistoryItem> items, int page, int size, long total) {}
```

- `Question` **không có** đáp án đúng → học viên không xem được đáp án qua DevTools trước khi nộp.
- `Result` chỉ có sau khi nộp: có `correctAnswer`, `explanation`, bản dịch.
- `Detail.result` = `null` khi bài chưa nộp.

## 3. Service — tạo bài `create`

File: [backend/src/main/java/com/jtech/service/AiReadingService.java](../../backend/src/main/java/com/jtech/service/AiReadingService.java)

### 3.1. Hằng số và constructor

```java
31  @Service
32  public class AiReadingService {
33      private static final Logger log = LoggerFactory.getLogger(AiReadingService.class);
34      public static final BigDecimal PASSING_SCORE = BigDecimal.valueOf(80);
35      private static final String COIN_RULE = "READING";
36      private static final String NOT_FOUND = "Không tìm thấy bài đọc.";
37      private static final int VOCABULARY_LIMIT = 40;
38      private static final int GRAMMAR_LIMIT = 10;
39      private static final int KANJI_LIMIT = 30;
...
50      public AiReadingService(AiReadingRepository readings, ReadingGeneratorClient generator,
51              LearningProgressRepository progress, LearningActivityService activities, CoinRewardService coins,
52              CoinTransactionRepository coinTransactions, ObjectMapper json,
53              AiUsageLimitService usageLimit) {
```

- **L34** điểm đạt 80 (`BigDecimal` để so sánh số thập phân chính xác).
- **L35** `COIN_RULE = "READING"`: tên luật thưởng xu trong bảng cấu hình xu.
- **L37–39**: số mục tối đa lấy từ DB để đưa vào prompt (40 từ vựng, 10 ngữ pháp, 30 kanji).
- **L50–53**: 7 dependency + `AiUsageLimitService` dùng cấu hình giới hạn AI chung của Admin.

```java
65      record StoredQuestion(String content, Map<String, String> options, String correctAnswer, String explanation) {}
```

- **L65**: hình dạng của một câu hỏi khi lưu trong cột JSON `questions_data` (có đáp án — chỉ ở server).

### 3.2. Kiểm tra cấu hình, phạm vi, bài cũ, giới hạn ngày

```java
67      /** Không chạy trong transaction vì phải chờ Gemini; mỗi lần ghi DB là một câu lệnh độc lập. */
68      public AiReadingResponses.Detail create(AiReadingRequests.Create request, long studentId) {
69          if (!generator.isConfigured()) {
70              throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Tính năng AI chưa được cấu hình.");
71          }
72          AiReadingRepository.Scope scope = resolveScope(request);
73          if (scope.lessonId() != null) {
74              var existing = readings.findGeneratedForLesson(studentId, scope.lessonId());
75              if (existing.isPresent()) return detail(existing.get(), scope);
76          }
77          LocalDateTime now = LocalDateTime.now(StreakService.LEARNING_ZONE);
78          usageLimit.checkLimit(studentId);
```

- **L67**: cố ý **không** có `@Transactional`. Gọi Gemini mất hàng chục giây; giữ transaction (và connection DB) lâu như vậy sẽ làm cạn pool.
- **L69–71**: chưa có API key → 503 ngay, không tốn truy vấn DB.
- **L72** `resolveScope` (mục 7.1): đổi `lessonId/chapterId/courseId` thành `Scope` (môn, chương, bài). Sai → 404/400.
- **L73–76**: nếu tạo từ một bài READING cụ thể và học viên đã có bài `GENERATED` (chưa nộp) cho bài đó → trả lại bài cũ, không gọi AI. Nhờ vậy F5 hay mở lại link không tạo bài mới.
- **L77**: thời gian theo múi giờ học (`StreakService.LEARNING_ZONE`).
- **L78**: `AiUsageLimitService` đếm tổng session Reading/Speaking không `FAILED` từ 00:00 hôm nay theo cấu hình Admin. Đạt giới hạn → **429**.

### 3.3. Lấy dữ liệu nguồn

```java
83          var source = new ReadingGeneratorClient.Source(scopeLabel(scope),
84              readings.findVocabulary(scope, VOCABULARY_LIMIT), readings.findGrammar(scope, GRAMMAR_LIMIT),
85              readings.findKanji(scope, KANJI_LIMIT));
86          if (source.vocabulary().isEmpty() && source.grammar().isEmpty()) {
87              throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bài này chưa có đủ dữ liệu để tạo bài đọc.");
88          }
```

- **L83**: `scopeLabel` tạo chuỗi như `"N5 · Bài 3 — Mua sắm"` để đưa vào prompt.
- **L84–85**: lấy ngẫu nhiên từ vựng, ngữ pháp, kanji (SQL `ORDER BY RAND()`), nên mỗi lần tạo nội dung khác nhau.
- **L86–88**: không có cả từ vựng lẫn ngữ pháp → **400** (thiếu kanji vẫn được).

### 3.4. Gọi Gemini tối đa 2 lần

```java
90          ReadingGeneratorClient.Reply reply = null;
91          int inputTokens = 0;
92          int outputTokens = 0;
93          for (int attempt = 0; attempt < 2; attempt++) {
94              var candidate = generator.generate(source);
95              if (candidate == null) {
96                  log.warn("AI reading attempt {}: Gemini returned no usable reply", attempt + 1);
97                  continue;
98              }
99              inputTokens += candidate.inputTokens();
100              outputTokens += candidate.outputTokens();
101              String reason = invalidReason(candidate.passage());
102              if (reason == null) {
103                  reply = candidate;
104                  break;
105              }
106              log.warn("AI reading attempt {}: passage rejected ({})", attempt + 1, reason);
107          }
```

- **L93**: thử tối đa 2 lần. Mỗi lần `generate()` bên trong lại thử nhiều model (mục 8).
- **L95–98**: `null` = mọi model đều không trả lời → ghi log, thử lần tiếp.
- **L99–100**: cộng dồn token của **mọi** lần thử (kể cả lần bị loại) để lưu chi phí thật.
- **L101** `invalidReason` (mục 7.3): kiểm tra độ dài, đủ 5 câu, đủ 4 lựa chọn… `null` = hợp lệ.
- **L102–105**: hợp lệ → giữ lại và thoát vòng lặp.
- **L106**: không hợp lệ → log lý do, thử lại.

### 3.5. Khi AI thất bại: dùng lại bài cũ

```java
108          if (reply == null) {
109              readings.createSession(studentId, scope, "FAILED", 0, "[]", null, inputTokens, outputTokens, now);
110              // Khi mọi model đều bận: giao một bài đã tạo trước đó cho cùng phạm vi thay vì báo lỗi.
111              var stored = readings.findReusablePassage(scope, studentId);
112              if (stored.isPresent()) {
113                  var copy = stored.get();
114                  long id = readings.createSession(studentId, scope, "GENERATED", copy.totalQuestions(),
115                      copy.questionsData(), write(reusablePassageData(readPassage(copy.passageData()))), 0, 0, now);
116                  return detail(readings.findSession(id).orElseThrow(), scope);
117              }
118              throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "AI đang bận, vui lòng thử lại sau.");
119          }
```

- **L109**: ghi 1 dòng `FAILED` để lưu token đã tốn và để thống kê. Dòng này không tính vào giới hạn ngày và không hiện trong lịch sử.
- **L111**: tìm bài cũ cùng môn + chương (của bất kỳ học viên nào, ưu tiên người khác).
- **L114–115**: tạo phiên **mới** cho học viên này. Copy `questions_data` (có đáp án); `passage_data` chỉ giữ `title`, `passageJp`, `translationVi` (`reusablePassageData`) — bỏ `answers` của người làm trước. Token = 0 vì không gọi AI.
- **L118**: không có bài nào để dùng lại → **503**.

### 3.6. Lưu bài mới

```java
121          var passage = reply.passage();
122          List<StoredQuestion> questions = passage.questions().stream()
123              .map(q -> new StoredQuestion(q.content(), normalizedOptions(q.options()),
124                  McqAnswerData.letter(q.correctAnswer()), q.explanation()))
125              .toList();
126          Map<String, Object> passageData = new LinkedHashMap<>();
127          passageData.put("title", passage.title());
128          passageData.put("passageJp", passage.passageJp());
129          passageData.put("translationVi", passage.translationVi());
130          long id = readings.createSession(studentId, scope, "GENERATED", questions.size(), write(questions),
131              write(passageData), inputTokens, outputTokens, now);
132          return detail(readings.findSession(id).orElseThrow(), scope);
133      }
```

- **L122–125**: đổi câu hỏi từ Gemini sang `StoredQuestion`. `normalizedOptions` sắp lại A→D và `trim()`. `letter()` chuẩn hóa `" b "` → `"B"`.
- **L126–129**: `LinkedHashMap` giữ thứ tự key khi ghi JSON.
- **L130–131**: `INSERT` với `status = GENERATED`, `write()` chuyển object thành chuỗi JSON.
- **L132**: đọc lại từ DB (để có `created_at`) rồi dựng `Detail` không kèm đáp án.

## 4. Service — xem bài `get`

```java
135      @Transactional(readOnly = true)
136      public AiReadingResponses.Detail get(long id, long studentId) {
137          var session = readings.findSession(id)
138              .filter(s -> s.userId() == studentId && !"FAILED".equals(s.status()))
139              .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, NOT_FOUND));
140          return detail(session, scopeOf(session));
141      }
```

- **L135** `readOnly = true`: transaction chỉ đọc.
- **L138**: phiên của người khác **hoặc** phiên `FAILED` đều coi như không tồn tại → 404 (không lộ là id có tồn tại).
- **L140** `scopeOf` (mục 7.2) lấy lại tên môn/chương hiện tại để hiển thị.

## 5. Service — nộp bài `submit`

### 5.1. Khóa dòng, kiểm tra trạng thái

```java
143      @Transactional
144      public AiReadingResponses.Result submit(long id, long studentId, AiReadingRequests.Submit request) {
145          var session = readings.lockSession(id)
146              .filter(s -> s.userId() == studentId && !"FAILED".equals(s.status()))
147              .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, NOT_FOUND));
148          if ("SUBMITTED".equals(session.status())) {
149              throw new ResponseStatusException(HttpStatus.CONFLICT, "Bài đọc này đã được nộp.");
150          }
151          List<StoredQuestion> questions = readQuestions(session.questionsData());
152          if (questions.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, NOT_FOUND);
153          Map<String, String> answers = request == null || request.answers() == null ? Map.of() : request.answers();
```

- **L143**: cả hàm là **một** transaction: chấm điểm, ghi kết quả, ghi ngày học, cộng xu — lỗi ở đâu thì rollback hết.
- **L145** `lockSession` = `SELECT ... FOR UPDATE`: khóa dòng; request nộp thứ 2 gửi cùng lúc phải chờ, rồi thấy `SUBMITTED` → 409. Chặn việc nhận xu 2 lần.
- **L148–150**: đã nộp → **409**.
- **L151–152**: đọc câu hỏi (có đáp án) từ JSON; rỗng → 404.
- **L153**: body thiếu `answers` → coi như map rỗng (sẽ rơi vào lỗi "trả lời tất cả" ở dưới).

### 5.2. Kiểm tra đáp án gửi lên

```java
155          Map<Integer, String> selected = new LinkedHashMap<>();
156          for (var entry : answers.entrySet()) {
157              Integer index = parseIndex(entry.getKey());
158              if (index == null || index < 0 || index >= questions.size()) {
159                  throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Câu hỏi không thuộc bài đọc.");
160              }
161              String letter = McqAnswerData.letter(entry.getValue());
162              if (letter != null) selected.put(index, letter);
163          }
164          if (selected.size() != questions.size()) {
165              throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng trả lời tất cả câu hỏi.");
166          }
```

- **L157** `parseIndex("2")` → `2`; chuỗi không phải số → `null`.
- **L158–160**: key không phải số hoặc ngoài `0..4` → **400**.
- **L161–162**: giá trị không phải A–D (ví dụ `"E"`, `""`) bị bỏ qua, không lỗi ngay.
- **L164–166**: số câu hợp lệ khác tổng số câu → **400**. Như vậy phải trả lời đủ 5 câu với chữ A–D.

### 5.3. Chấm điểm và ghi kết quả

```java
168          Map<String, String> saved = new LinkedHashMap<>();
169          int correct = 0;
170          for (int i = 0; i < questions.size(); i++) {
171              String choice = selected.get(i);
172              if (choice.equals(questions.get(i).correctAnswer())) correct++;
173              saved.put(String.valueOf(i), choice);
174          }
175          BigDecimal score = score(correct, questions.size());
176          boolean passed = score.compareTo(PASSING_SCORE) >= 0;
177
178          LocalDateTime submitted = LocalDateTime.now(StreakService.LEARNING_ZONE);
179          readings.markSubmitted(id, correct, write(saved), submitted);
180          // Khóa tài khoản và ghi nhận ngày học trước khi thưởng xu (cùng transaction).
181          activities.recordReadingCompletion(studentId, id, submitted);
```

- **L170–174**: so từng câu; `saved` = map `"0"→"B"` theo thứ tự câu để lưu.
- **L175** `score(4, 5)` = `80.00` (mục 7.6). **L176**: đạt khi ≥ 80, tức đúng ≥ 4/5.
- **L179** `markSubmitted`: `status = SUBMITTED`, `correct_count`, `submitted_at`, và chèn `answers` vào `passage_data` bằng `JSON_SET`.
- **L181** `recordReadingCompletion`: khóa tài khoản (`balances.lockAccount`) rồi ghi ngày học có hoạt động READING (dùng cho streak). Ghi cả khi không đạt.

### 5.4. Đạt thì hoàn thành bài và thưởng xu

```java
183          long coinsAwarded = 0;
184          if (passed) {
185              if (session.lessonId() != null) readings.saveLessonCompletion(studentId, session.lessonId(), score, submitted);
186              coinsAwarded = award(studentId, id);
187              if (coinsAwarded > 0) readings.saveSessionCoins(id, coinsAwarded);
188          }
189          return result(questions, saved, coinsAwarded, readPassage(session.passageData()).path("translationVi").asText(""));
190      }
```

- **L185**: chỉ khi bài tạo từ một lesson READING → đánh dấu phần READING của lesson hoàn thành (`lesson_section_progress`).
- **L186** `award` (mục 6.2) trả số xu đã cộng (0 nếu luật xu tắt hoặc đã thưởng).
- **L187**: lưu số xu vào phiên để trang lịch sử hiển thị.
- **L189**: dựng `Result` (có đáp án, giải thích, bản dịch) trả về FE.

## 6. Service — lịch sử và thưởng xu

### 6.1. `history`

```java
192      @Transactional(readOnly = true)
193      public AiReadingResponses.Page history(long studentId, int page, int size) {
194          int safeSize = Math.min(Math.max(size, 1), 50);
195          int safePage = Math.max(page, 0);
196          var items = readings.findHistory(studentId, safeSize, safePage * safeSize).stream()
197              .map(h -> new AiReadingResponses.HistoryItem(h.id(), h.title(), h.courseName(), h.chapterNo(), h.status(),
198                  h.totalQuestions(), h.correctCount(), h.coinAwarded(), h.createdAt(), h.submittedAt()))
199              .toList();
200          return new AiReadingResponses.Page(items, safePage, safeSize, readings.countHistory(studentId));
201      }
```

- **L194**: ép `size` vào khoảng 1–50 (chặn `size=100000`).
- **L195**: `page` âm → 0.
- **L196**: `OFFSET = page × size`.
- **L197–199**: đổi `HistoryRow` (repository) sang `HistoryItem` (DTO) — cùng field.
- **L200**: `total` để FE tính số trang.

### 6.2. `award`

```java
203      private long award(long studentId, long sessionId) {
204          var amount = progress.findEnabledCoinReward(COIN_RULE);
205          if (amount.isEmpty()) return 0;
206          String key = "READING:" + studentId + ":" + sessionId;
207          if (coinTransactions.findByAwardKey(key).isPresent()) return 0;
208          coins.awardCoins(studentId,
209              new CoinRewardService.ActivityRef(CoinRewardService.SourceType.PRACTICE, sessionId),
210              new CoinRewardService.RewardAllocation(amount.get(), 0), key);
211          return amount.get();
212      }
```

- **L204–205**: đọc số xu của luật `READING` đang bật; luật tắt/không có → 0.
- **L206**: khóa chống trùng `READING:{studentId}:{sessionId}` — mỗi phiên chỉ thưởng 1 lần.
- **L207**: đã có giao dịch với key này → 0.
- **L208–210**: cộng xu, loại nguồn `PRACTICE`, tham chiếu id phiên.

## 7. Service — các hàm phụ

### 7.1. `resolveScope`

```java
214      private AiReadingRepository.Scope resolveScope(AiReadingRequests.Create request) {
215          if (request != null && request.lessonId() != null) {
216              return readings.findLessonScope(request.lessonId())
217                  .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài đọc hiểu."));
218          }
219          if (request != null && request.chapterId() != null) {
220              var scope = readings.findChapterScope(request.chapterId())
221                  .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài học."));
222              if (request.courseId() != null && !request.courseId().equals(scope.courseId())) {
223                  throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bài học không thuộc môn đã chọn.");
224              }
225              return scope;
226          }
227          if (request != null && request.courseId() != null) {
228              return readings.findCourseScope(request.courseId())
229                  .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy môn học."));
230          }
231          throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn môn học hoặc bài học.");
232      }
```

- Thứ tự ưu tiên: `lessonId` → `chapterId` → `courseId`. Có `lessonId` thì 2 field kia bị bỏ qua.
- **L216–217**: lesson phải là `READING`, đã xuất bản, chương/môn đã xuất bản → nếu không 404.
- **L222–224**: gửi cả `courseId` và `chapterId` mà chương không thuộc môn → 400.
- **L231**: không gửi gì → 400.

### 7.2. `scopeOf` và `scopeLabel`

```java
235      private AiReadingRepository.Scope scopeOf(AiReadingRepository.Session session) {
236          AiReadingRepository.Scope scope = null;
237          if (session.chapterId() != null) scope = readings.findChapterScope(session.chapterId()).orElse(null);
238          if (scope == null && session.courseId() != null) scope = readings.findCourseScope(session.courseId()).orElse(null);
239          if (scope == null) return null;
240          return new AiReadingRepository.Scope(scope.courseId(), scope.courseName(), scope.chapterId(), scope.chapterNo(),
241              scope.chapterTitle(), session.lessonId());
242      }
243
244      private static String scopeLabel(AiReadingRepository.Scope scope) {
245          return scope.chapterNo() == null ? scope.courseName() + " (toàn bộ môn)"
246              : scope.courseName() + " · Bài " + scope.chapterNo() + (scope.chapterTitle() == null ? "" : " — " + scope.chapterTitle());
247      }
```

- **L237–239**: thử lấy phạm vi chương, rồi đến môn. Nếu môn/chương đã bị ẩn sau khi tạo bài → `null`; `detail()` vẫn chạy được, chỉ thiếu tên môn và số bài.
- **L240–241**: giữ `lessonId` của phiên.
- **L245–246**: nhãn phạm vi đưa vào prompt, ví dụ `"Tiếng Nhật N5 · Bài 3 — Gia đình"` hoặc `"Tiếng Nhật N5 (toàn bộ môn)"`.

### 7.3. `detail` và `result`

```java
249      private AiReadingResponses.Detail detail(AiReadingRepository.Session session, AiReadingRepository.Scope scope) {
250          List<StoredQuestion> questions = readQuestions(session.questionsData());
251          JsonNode passage = readPassage(session.passageData());
252          List<AiReadingResponses.Question> view = new ArrayList<>();
253          for (int i = 0; i < questions.size(); i++) {
254              view.add(new AiReadingResponses.Question(i, questions.get(i).content(), questions.get(i).options()));
255          }
256          AiReadingResponses.Result result = null;
257          if ("SUBMITTED".equals(session.status())) {
258              Map<String, String> answers = new LinkedHashMap<>();
259              passage.path("answers").fields().forEachRemaining(e -> answers.put(e.getKey(), e.getValue().asText()));
260              result = result(questions, answers, session.coinAwarded(), passage.path("translationVi").asText(""));
261          }
262          return new AiReadingResponses.Detail(session.id(), passage.path("title").asText(""),
263              passage.path("passageJp").asText(""), session.courseId(), scope == null ? null : scope.courseName(),
264              session.chapterId(), scope == null ? null : scope.chapterNo(), session.lessonId(), session.status(), view,
265              session.createdAt(), result);
266      }
```

- **L253–255**: tạo `Question` chỉ gồm `index`, `content`, `options` — **bỏ** `correctAnswer` và `explanation`.
- **L257–261**: đã nộp → đọc `passage_data.answers` (do `markSubmitted` ghi) và dựng `result`; nhờ vậy mở lại bài đã nộp vẫn thấy kết quả.
- **L262–265**: `path(...).asText("")`: field thiếu → chuỗi rỗng, không `NullPointerException`.

```java
268      private static AiReadingResponses.Result result(List<StoredQuestion> questions, Map<String, String> answers,
269              long coinsAwarded, String translationVi) {
270          List<AiReadingResponses.QuestionResult> results = new ArrayList<>();
271          int correct = 0;
272          for (int i = 0; i < questions.size(); i++) {
273              var q = questions.get(i);
274              String choice = answers.get(String.valueOf(i));
275              boolean ok = choice != null && choice.equals(q.correctAnswer());
276              if (ok) correct++;
277              results.add(new AiReadingResponses.QuestionResult(i, choice, q.correctAnswer(), ok, q.explanation()));
278          }
279          BigDecimal score = score(correct, questions.size());
280          return new AiReadingResponses.Result(questions.size(), correct, score, PASSING_SCORE,
281              score.compareTo(PASSING_SCORE) >= 0, coinsAwarded, translationVi, results);
282      }
```

- Dùng chung cho `submit` (L189) và `detail` (L260), nên kết quả luôn tính theo cùng một cách.
- **L274**: key là chuỗi `"0"`, `"1"`… giống `saved`.

### 7.4. Furigana và kiểm tra bài AI

```java
285      private static final java.util.regex.Pattern FURIGANA = java.util.regex.Pattern.compile("\\{([^{}|]+)(?:\\|[^{}|]*)?\\}");
288      static String stripFurigana(String value) {
289          return value == null ? null : FURIGANA.matcher(value).replaceAll("$1");
290      }
```

- Regex bắt `{漢字|かんじ}` hoặc `{ベトナム}`: nhóm 1 = phần trước `|`; phần `|cách đọc` là tùy chọn.
- `replaceAll("$1")` giữ lại chữ hiển thị: `{私|わたし}は` → `私は`. Dùng để đếm độ dài thật và kiểm tra chuỗi rỗng.

```java
301      static String invalidReason(ReadingGeneratorClient.Passage passage) {
302          if (passage == null) return "passage is null";
303          if (isBlank(passage.title())) return "title is blank";
304          if (isBlank(passage.passageJp())) return "passageJp is blank";
305          int length = stripFurigana(passage.passageJp()).strip().length();
306          if (length < ReadingGeneratorClient.MIN_PASSAGE_LENGTH) {
307              return "passage too short: " + length + " < " + ReadingGeneratorClient.MIN_PASSAGE_LENGTH;
308          }
309          if (isBlank(passage.translationVi())) return "translationVi is blank";
310          if (passage.questions() == null || passage.questions().size() != ReadingGeneratorClient.QUESTION_COUNT) {
311              return "question count is " + (passage.questions() == null ? "null" : passage.questions().size());
312          }
313          int number = 0;
314          for (var q : passage.questions()) {
315              number++;
316              if (q == null || isBlank(q.content()) || q.options() == null) return "question " + number + " is incomplete";
317              if (McqAnswerData.letter(q.correctAnswer()) == null) {
318                  return "question " + number + " has invalid correctAnswer";
319              }
320              for (String letter : McqAnswerData.LETTERS) {
321                  if (isBlank(q.options().get(letter))) return "question " + number + " is missing option " + letter;
322              }
323          }
324          return null;
325      }
```

- **L305–308**: bỏ furigana rồi đếm ký tự; dưới `MIN_PASSAGE_LENGTH` (250) → loại. Prompt yêu cầu ≥ 400 nhưng server chấp nhận từ 250 để bớt phải gọi lại.
- **L310–312**: phải đúng 5 câu.
- **L316**: câu thiếu nội dung hoặc thiếu `options` → loại.
- **L317–319**: đáp án phải là A–D.
- **L320–322**: phải đủ 4 lựa chọn A, B, C, D khác rỗng.
- Trả về **chuỗi lý do** (để log) thay vì `boolean`; `isValid()` ở L296 chỉ bọc lại để test dùng.

### 7.5. Đọc/ghi JSON

```java
327      private static Map<String, String> normalizedOptions(Map<String, String> options) {
328          Map<String, String> ordered = new LinkedHashMap<>();
329          for (String letter : McqAnswerData.LETTERS) ordered.put(letter, options.get(letter).trim());
330          return ordered;
331      }
333      private List<StoredQuestion> readQuestions(String raw) {
334          List<StoredQuestion> list = new ArrayList<>();
335          if (raw == null || raw.isBlank()) return list;
336          try {
337              for (JsonNode node : json.readTree(raw)) {
338                  Map<String, String> options = new LinkedHashMap<>();
339                  for (String letter : McqAnswerData.LETTERS) {
340                      if (node.path("options").hasNonNull(letter)) options.put(letter, node.path("options").get(letter).asText());
341                  }
342                  list.add(new StoredQuestion(node.path("content").asText(""), options,
343                      McqAnswerData.letter(node.path("correctAnswer").asText(null)), node.path("explanation").asText("")));
344              }
345          } catch (JsonProcessingException ex) {
346              throw new IllegalStateException("questions_data không hợp lệ", ex);
347          }
348          return list;
349      }
351      private JsonNode readPassage(String raw) {
352          try {
353              return raw == null || raw.isBlank() ? json.createObjectNode() : json.readTree(raw);
354          } catch (JsonProcessingException ex) {
355              throw new IllegalStateException("passage_data không hợp lệ", ex);
356          }
357      }
360      static Map<String, Object> reusablePassageData(JsonNode passage) {
361          Map<String, Object> copy = new LinkedHashMap<>();
362          for (String key : List.of("title", "passageJp", "translationVi")) copy.put(key, passage.path(key).asText(""));
363          return copy;
364      }
366      private String write(Object value) {
367          try {
368              return json.writeValueAsString(value);
369          } catch (JsonProcessingException ex) {
370              throw new IllegalStateException(ex);
371          }
372      }
```

- **L329**: `options.get(letter)` không thể `null` vì `invalidReason` đã kiểm tra đủ 4 lựa chọn.
- **L337**: `questions_data` là mảng JSON; duyệt từng phần tử.
- **L339–341**: chỉ lấy A–D theo thứ tự.
- **L345–346**: JSON hỏng trong DB → `IllegalStateException` (lỗi 500) vì đây là lỗi dữ liệu, không phải lỗi người dùng.
- **L351** `readPassage`: rỗng → object rỗng `{}` để `path()` phía sau không lỗi.
- **L360–364**: chỉ copy 3 field nội dung, bỏ `answers`.

### 7.6. `score`, `parseIndex`, `isBlank`

```java
374      private static BigDecimal score(int correct, int total) {
375          if (total == 0) return BigDecimal.ZERO.setScale(2);
376          return BigDecimal.valueOf(correct * 100L).divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
377      }
379      private static Integer parseIndex(String value) {
380          try {
381              return value == null ? null : Integer.valueOf(value.trim());
382          } catch (NumberFormatException ex) {
383              return null;
384          }
385      }
387      private static boolean isBlank(String value) {
388          return value == null || stripFurigana(value).isBlank();
389      }
```

- **L376**: `correct × 100 / total`, giữ 2 chữ số thập phân, làm tròn nửa lên. `3/5` → `60.00`.
- **L381–384**: `" 2 "` → `2`; `"abc"` → `null`.
- **L388**: chuỗi chỉ có `{}` rỗng cũng coi là trống.

## 8. Gemini client — `ReadingGeneratorClient`

File: [backend/src/main/java/com/jtech/service/ReadingGeneratorClient.java](../../backend/src/main/java/com/jtech/service/ReadingGeneratorClient.java)

### 8.1. Hằng số, record và constructor

```java
33      public static final int QUESTION_COUNT = 5;
35      public static final int MIN_PASSAGE_LENGTH = 250;
38      private static final List<String> FORMATS = List.of(
39              "nhật ký kể lại một ngày của nhân vật",
40              "thư hoặc email gửi bạn kể về cuộc sống gần đây",
41              "bài giới thiệu bản thân, gia đình hoặc thành phố nơi nhân vật sống",
42              "câu chuyện kể về một ngày cuối tuần hoặc một chuyến đi",
43              "thông báo hoặc lời nhắn của trường, câu lạc bộ, cửa hàng kèm phần nhân vật dự định tham gia");
46      private static final long RETRY_DELAY_MS = 2000;
48      private static final Duration TOTAL_BUDGET = Duration.ofSeconds(45);
50      private static final Duration MIN_REQUEST_TIME = Duration.ofSeconds(5);
53      public record Source(String scopeLabel, List<String> vocabulary, List<String> grammar, List<String> kanji) {}
55      public record Question(String content, Map<String, String> options, String correctAnswer, String explanation) {}
57      public record Passage(String title, String passageJp, String translationVi, List<Question> questions) {}
59      public record Reply(Passage passage, int inputTokens, int outputTokens) {}
...
66      private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
68      private final Set<String> rejectsThinkingConfig = ConcurrentHashMap.newKeySet();
70      public ReadingGeneratorClient(ObjectMapper json,
71              @Value("${app.speaking.gemini.api-key:}") String apiKey,
72              @Value("${app.reading.gemini.model:gemini-3.1-flash-lite}") String model,
73              @Value("${app.reading.gemini.fallback-models:${READING_GEMINI_FALLBACK_MODELS:gemini-3.5-flash-lite}}")
74              String fallbackModels,
75              @Value("${app.reading.gemini.timeout-seconds:60}") long timeoutSeconds) {
76          this.json = json;
77          this.apiKey = apiKey == null ? "" : apiKey;
78          this.models = modelOrder(model, fallbackModels);
79          this.timeout = Duration.ofSeconds(timeoutSeconds);
80      }
82      public boolean isConfigured() {
83          return !apiKey.isBlank();
84      }
```

- **L38**: 5 dạng bài (nhật ký, thư, giới thiệu, chuyện cuối tuần, thông báo); mỗi lần chọn ngẫu nhiên 1.
- **L46–50**: ngân sách thời gian. Một lần `generate` tối đa **45 giây** cho mọi model; còn dưới 5 giây thì không gửi request mới; chờ 2 giây trước khi thử lại model đang bận.
- **L53–59**: `Source` = dữ liệu vào; `Passage`/`Question` = dữ liệu Gemini trả; `Reply` = kèm token.
- **L66**: timeout kết nối TCP 10 giây.
- **L68**: tập model đã biết là không nhận `thinkingConfig` (an toàn khi nhiều thread cùng ghi).
- **L71**: dùng chung key với Speaking (`app.speaking.gemini.api-key`).
- **L73**: danh sách model dự phòng; thiếu cấu hình thì đọc biến môi trường `READING_GEMINI_FALLBACK_MODELS`, cuối cùng mặc định `gemini-3.5-flash-lite`.
- **L78** `modelOrder`: [model chính, các model dự phòng] không trùng.

### 8.2. `generate` — prompt và schema

```java
86      public Reply generate(Source source) {
87          if (!isConfigured()) return null;
88          String prompt = """
89                  Bạn là giáo viên tiếng Nhật cho người Việt mới học (trình độ N5–N4). Hãy viết một bài đọc hiểu.
90                  Phạm vi: %s
91                  Từ vựng nên dùng: %s
92                  Ngữ pháp nên dùng: %s
93                  Chữ Hán đã học: %s
94                  Dạng bài: %s
95
96                  Yêu cầu:
97                  - passageJp: bài văn tiếng Nhật thể です/ます theo đúng dạng bài ở trên, dài ÍT NHẤT 400 ký tự và nên
98                    khoảng 450–550 ký tự (không tính phần cách đọc furigana; bài dưới 400 ký tự là sai yêu cầu, hãy viết
99                    thêm chi tiết cho đến khi đủ độ dài), chia 3 đoạn bằng ký tự xuống dòng \\n, theo bố cục:
100                    1) Mở đầu: giới thiệu nhân vật (có tên riêng), thời gian, địa điểm.
101                    2) Diễn biến: 3–4 việc xảy ra theo thứ tự thời gian, mỗi việc có chi tiết cụ thể (giờ, nơi chốn,
102                       người đi cùng, lý do, cảm nhận) để làm câu hỏi.
103                    3) Kết thúc: cảm nghĩ của nhân vật hoặc dự định tiếp theo.
104                    Chỉ dùng từ vựng, ngữ pháp ở trên hoặc dễ hơn. Viết như sách giáo khoa tiếng Nhật thông thường:
105                    dùng chữ Hán cho các từ thường viết bằng chữ Hán ở trình độ N5–N4 (ưu tiên chữ Hán đã học ở trên,
106                    ví dụ 私, 学生, 日本, 行きます, 食べます, 今日, 先生), không viết toàn bộ bằng hiragana; trợ từ, đuôi động từ
107                    và từ thường viết bằng kana thì giữ kana. Không đánh số câu.
108                  - Furigana: MỌI từ có chữ Hán (trong title, passageJp, content và options) phải ghi cách đọc theo dạng
109                    {chữ Hán|cách đọc hiragana}, chỉ bọc phần chữ Hán, phần okurigana để ngoài. Ví dụ: {私|わたし}は{学生|がくせい}です。
110                    {行|い}きます。{日本語|にほんご}を{勉強|べんきょう}します。Chỉ bọc chữ Hán: KHÔNG bao giờ bọc hiragana,
111                    katakana, số hay chữ Latin (viết ベトナム, không viết {ベトナム}). Không dùng dấu ngoặc nhọn { } cho mục đích khác.
112                  - title: tiêu đề tiếng Nhật ngắn của bài.
113                  - translationVi: bản dịch tiếng Việt tự nhiên của cả đoạn (không có furigana).
114                  - questions: đúng %d câu hỏi trắc nghiệm kiểm tra việc hiểu nội dung đoạn văn (không hỏi kiến thức ngoài bài),
115                    trải đều cả mở đầu, diễn biến và kết thúc; có ít nhất 1 câu hỏi về lý do hoặc cảm nghĩ.
116                    content viết bằng tiếng Nhật đơn giản (ví dụ: {田中|たなか}さんは どこへ {行|い}きましたか。);
117                    options có đúng 4 lựa chọn A, B, C, D viết bằng tiếng Nhật, ngắn, không trùng nhau;
118                    chỉ một lựa chọn đúng (correctAnswer là A, B, C hoặc D) và vị trí đáp án đúng nên thay đổi giữa các câu;
119                    explanation: 1 câu tiếng Việt chỉ ra câu nào trong đoạn văn cho biết đáp án (trích tiếng Nhật trong 「」, không có furigana).
120                  """.formatted(source.scopeLabel(), join(source.vocabulary()), join(source.grammar()),
121                  join(source.kanji()), FORMATS.get(ThreadLocalRandom.current().nextInt(FORMATS.size())),
122                  QUESTION_COUNT);
```

- **L88–120**: text block Java (`"""`). Các `%s`/`%d` được `formatted()` điền theo thứ tự: phạm vi, từ vựng, ngữ pháp, kanji, dạng bài, số câu (5).
- **L99** `\\n`: trong text block Java, `\\n` ghi ra chuỗi `\n` (2 ký tự) để Gemini hiểu là ký tự xuống dòng.
- Tóm tắt phần yêu cầu L96–119:
  - `passageJp` thể です/ます, ≥ 400 ký tự (nên 450–550), 3 đoạn cách nhau bằng `\n`, bố cục mở đầu/diễn biến/kết thúc.
  - Dùng chữ Hán như sách giáo khoa N5–N4, mọi chữ Hán ghi furigana dạng `{漢字|かんじ}`, không bọc kana/số/Latin.
  - `translationVi` không furigana; đúng 5 câu hỏi tiếng Nhật, 4 lựa chọn, đáp án đổi vị trí, `explanation` 1 câu tiếng Việt trích 「」.
- **L121**: `ThreadLocalRandom` — random nhanh, an toàn đa luồng.
- `join()` (L243): ghép bằng `"; "`, danh sách rỗng → `"không có"`.

```java
123          Map<String, Object> options = Map.of("type", "OBJECT",
124                  "properties", Map.of(
125                          "A", Map.of("type", "STRING"), "B", Map.of("type", "STRING"),
126                          "C", Map.of("type", "STRING"), "D", Map.of("type", "STRING")),
127                  "required", List.of("A", "B", "C", "D"),
128                  "propertyOrdering", List.of("A", "B", "C", "D"));
129          Map<String, Object> question = Map.of("type", "OBJECT",
130                  "properties", Map.of(
131                          "content", Map.of("type", "STRING"),
132                          "options", options,
133                          "correctAnswer", Map.of("type", "STRING", "enum", List.of("A", "B", "C", "D")),
134                          "explanation", Map.of("type", "STRING")),
135                  "required", List.of("content", "options", "correctAnswer", "explanation"),
136                  "propertyOrdering", List.of("content", "options", "correctAnswer", "explanation"));
137          Map<String, Object> schema = Map.of("type", "OBJECT",
138                  "properties", Map.of(
139                          "title", Map.of("type", "STRING"),
140                          "passageJp", Map.of("type", "STRING"),
141                          "translationVi", Map.of("type", "STRING"),
142                          "questions", Map.of("type", "ARRAY", "items", question)),
143                  "required", List.of("title", "passageJp", "translationVi", "questions"),
144                  "propertyOrdering", List.of("title", "passageJp", "translationVi", "questions"));
```

- Đây là `responseSchema` gửi cho Gemini: ép model trả đúng cấu trúc JSON.
- **L123–128**: `options` là object có đúng 4 key A–D kiểu chuỗi.
- **L133**: `enum` buộc `correctAnswer` chỉ là A/B/C/D.
- `required`: field bắt buộc. `propertyOrdering`: thứ tự model sinh field (viết bài trước rồi mới ra câu hỏi).

### 8.3. `generate` — thử lần lượt các model

```java
145          long deadline = System.nanoTime() + TOTAL_BUDGET.toNanos();
146          for (String model : models) {
147              if (remaining(deadline).compareTo(MIN_REQUEST_TIME) < 0) {
148                  log.warn("Gemini reading generation stopped before model {}: time budget of {} s used up", model,
149                          TOTAL_BUDGET.toSeconds());
150                  break;
151              }
152              try {
153                  var response = request(model, prompt, schema, deadline);
154                  if (response.statusCode() == 200) {
155                      var reply = read(response);
156                      if (reply != null) return reply;
157                      log.warn("Gemini model {} returned no text", model);
158                  } else {
159                      log.warn("Gemini model {} failed: HTTP {} {}", model, response.statusCode(), response.body());
160                  }
161              } catch (InterruptedException e) {
162                  Thread.currentThread().interrupt();
163                  return null;
164              } catch (Exception e) {
165                  // A timeout or unreadable answer from one model must not stop the fallbacks from being tried.
166                  log.warn("Gemini model {} reading generation error: {}", model, e.toString());
167              }
168          }
169          return null;
170      }
```

- **L145**: mốc hết hạn = bây giờ + 45 giây (dùng `nanoTime` vì không bị ảnh hưởng khi đổi giờ hệ thống).
- **L147–151**: còn dưới 5 giây → dừng, không thử model tiếp.
- **L153** `request` (8.4) gửi + xử lý 400/thử lại.
- **L154–157**: 200 → `read()` lấy text; có nội dung → trả ngay.
- **L158–160**: mã lỗi khác → log rồi sang model kế.
- **L161–163**: thread bị ngắt → khôi phục cờ interrupt và dừng.
- **L164–167**: timeout, JSON hỏng… chỉ log, vẫn thử model sau.
- **L169**: hết model → `null` (service sẽ thử lại hoặc dùng bài cũ).

### 8.4. `request` — xử lý 400 và lỗi tạm thời

```java
176      private HttpResponse<String> request(String model, String prompt, Map<String, Object> schema, long deadline)
177              throws Exception {
178          boolean withThinking = !rejectsThinkingConfig.contains(model);
179          var response = send(model, prompt, schema, withThinking, deadline);
180          if (response.statusCode() == 400 && withThinking && hasTimeFor(deadline, 0)) {
181              log.info("Gemini model {} returned HTTP 400; retrying without thinkingConfig", model);
182              withThinking = false;
183              response = send(model, prompt, schema, false, deadline);
184              // Any answer other than another 400 shows the model rejects thinkingConfig, even an overload error.
185              if (response.statusCode() != 400) rejectsThinkingConfig.add(model);
186          }
187          if (isTransient(response.statusCode()) && hasTimeFor(deadline, RETRY_DELAY_MS)) {
188              log.info("Gemini model {} returned HTTP {}; retrying in {} ms", model, response.statusCode(),
189                      RETRY_DELAY_MS);
190              Thread.sleep(RETRY_DELAY_MS);
191              response = send(model, prompt, schema, withThinking, deadline);
192          }
193          return response;
194      }
```

- **L178**: model chưa bị ghi nhận là từ chối → gửi kèm `thinkingConfig` (tắt "suy nghĩ" để nhanh và rẻ).
- **L180–186**: lỗi 400 có thể do model không hỗ trợ `thinkingConfig` → gửi lại không có nó. Nếu lần 2 không còn 400 → ghi nhớ model này (L185), các lần sau bỏ luôn.
- **L187–192**: 429/500/503 (`isTransient`, L239) và còn đủ thời gian cho 2 giây chờ + 5 giây request → chờ 2 giây rồi gửi lại **một** lần.

```java
196      private static Duration remaining(long deadline) {
197          return Duration.ofNanos(Math.max(0, deadline - System.nanoTime()));
198      }
201      private static boolean hasTimeFor(long deadline, long delayMs) {
202          return remaining(deadline).minusMillis(delayMs).compareTo(MIN_REQUEST_TIME) >= 0;
203      }
```

- `remaining`: thời gian còn lại, không âm.
- `hasTimeFor`: sau khi chờ `delayMs` vẫn còn ≥ 5 giây thì mới đáng gửi.

### 8.5. `send` — gói HTTP request

```java
247      private HttpResponse<String> send(String model, String prompt, Map<String, Object> schema, boolean withThinking,
248              long deadline) throws Exception {
249          Duration left = remaining(deadline);
250          Duration requestTimeout = left.compareTo(timeout) < 0 ? left : timeout;
251          var config = new LinkedHashMap<String, Object>();
252          config.put("temperature", 0.9);
253          config.put("responseMimeType", "application/json");
254          config.put("responseSchema", schema);
255          if (withThinking) config.put("thinkingConfig", Map.of("thinkingBudget", 0));
256          var body = Map.of(
257                  "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", prompt)))),
258                  "generationConfig", config);
259          var uri = URI.create("https://generativelanguage.googleapis.com/v1beta/models/"
260                  + URLEncoder.encode(model, StandardCharsets.UTF_8) + ":generateContent");
261          var request = HttpRequest.newBuilder(uri)
262                  .timeout(requestTimeout)
263                  .header("x-goog-api-key", apiKey)
264                  .header("Content-Type", "application/json")
265                  .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body), StandardCharsets.UTF_8))
266                  .build();
267          return http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
268      }
```

- **L249–250**: timeout của request = min(thời gian còn lại của ngân sách 45s, `timeout-seconds` cấu hình).
- **L252**: `temperature 0.9` — cao để bài đọc đa dạng.
- **L253–254**: yêu cầu trả JSON đúng schema.
- **L255**: `thinkingBudget: 0` = tắt suy nghĩ.
- **L256–258**: body chuẩn của Gemini: 1 tin nhắn `user` chứa prompt.
- **L259–260**: encode tên model cho an toàn trên URL.
- **L263**: API key gửi qua header, không đặt trên URL.
- **L267**: gửi đồng bộ (thread chờ đến khi có trả lời).

### 8.6. `read`, `parse`, `modelOrder`

```java
205      private Reply read(HttpResponse<String> response) throws Exception {
206          JsonNode root = json.readTree(response.body());
207          StringBuilder text = new StringBuilder();
208          for (JsonNode part : root.path("candidates").path(0).path("content").path("parts"))
209              text.append(part.path("text").asText(""));
210          if (text.isEmpty()) return null;
211          JsonNode usage = root.path("usageMetadata");
212          return new Reply(parse(json.readTree(text.toString())), usage.path("promptTokenCount").asInt(),
213                  usage.path("candidatesTokenCount").asInt());
214      }
217      static List<String> modelOrder(String primary, String fallbacks) {
218          var order = new LinkedHashSet<String>();
219          if (primary != null && !primary.isBlank()) order.add(primary.trim());
220          if (fallbacks != null)
221              for (String name : fallbacks.split(","))
222                  if (!name.isBlank()) order.add(name.trim());
223          return List.copyOf(order);
224      }
226      private static Passage parse(JsonNode node) {
227          List<Question> questions = new ArrayList<>();
228          for (JsonNode q : node.path("questions")) {
229              Map<String, String> options = new LinkedHashMap<>();
230              q.path("options").fields().forEachRemaining(e -> options.put(e.getKey(), e.getValue().asText("")));
231              questions.add(new Question(q.path("content").asText("").trim(), options,
232                      q.path("correctAnswer").asText("").trim(), q.path("explanation").asText("").trim()));
233          }
234          return new Passage(node.path("title").asText("").trim(), node.path("passageJp").asText("").trim(),
235                  node.path("translationVi").asText("").trim(), questions);
236      }
```

- **L208–209**: câu trả lời nằm ở `candidates[0].content.parts[].text`; ghép mọi part lại.
- **L210**: không có text (bị chặn an toàn, hết token…) → `null`.
- **L212**: text là chuỗi JSON → parse lần 2 thành `Passage`. Token lấy ở `usageMetadata`.
- **L218**: `LinkedHashSet` vừa giữ thứ tự vừa bỏ trùng (model dự phòng trùng model chính bị bỏ).
- **L230**: copy mọi key của `options`; việc đủ A–D do service kiểm tra.
- **L231–235**: `trim()` mọi chuỗi; thiếu field → chuỗi rỗng (service sẽ loại).

## 9. Repository — `AiReadingRepository`

File: [backend/src/main/java/com/jtech/repository/AiReadingRepository.java](../../backend/src/main/java/com/jtech/repository/AiReadingRepository.java). Dùng `JdbcTemplate` (SQL thuần), không dùng JPA.

### 9.1. Tìm phạm vi

```java
25      private static final String COURSE_OK = "c.status='PUBLISHED' AND c.deleted_at IS NULL";
38      public Optional<Scope> findLessonScope(long lessonId) {
39          return db.query("""
40              SELECT c.id, c.name, ch.id, ch.chapter_no, ch.title, l.id FROM lesson l
41              JOIN chapter ch ON ch.id=l.chapter_id JOIN course c ON c.id=ch.course_id
42              WHERE l.id=? AND l.skill_type='READING' AND l.status='PUBLISHED' AND ch.status='PUBLISHED' AND
43              """ + COURSE_OK, (rs, row) -> new Scope(rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getInt(4),
44                  rs.getString(5), rs.getLong(6)), lessonId).stream().findFirst();
45      }
```

- **L25**: điều kiện môn hợp lệ dùng chung: đã xuất bản và chưa xóa mềm.
- **L40–42**: lesson → chapter → course; lesson phải là `READING`, cả 3 đều `PUBLISHED`.
- **L43–44**: `RowMapper` đọc cột theo vị trí (1-based) thành `Scope`. `.stream().findFirst()` đổi danh sách thành `Optional`.
- `findChapterScope` (L47–53) và `findCourseScope` (L55–59) giống vậy, chỉ ít bảng hơn; field không có → `null`.

### 9.2. Dữ liệu nguồn cho prompt

```java
62      public List<String> findVocabulary(Scope scope, int limit) {
63          return db.query("SELECT v.word, v.reading, v.meaning_vi " + sourceJoins("vocabulary v", "v") +
64                  " ORDER BY RAND() LIMIT ?",
65              (rs, row) -> rs.getString(1) + " (" + rs.getString(2) + "): " + rs.getString(3), sourceArgs(scope, limit));
66      }
83      private static String sourceJoins(String table, String alias) {
84          return "FROM " + table + " JOIN lesson l ON l.id=" + alias + ".lesson_id JOIN chapter ch ON ch.id=l.chapter_id " +
85              "WHERE " + alias + ".status='PUBLISHED' AND l.status='PUBLISHED' AND ch.status='PUBLISHED' " +
86              "AND ch.course_id=? AND (? IS NULL OR ch.id=?)";
87      }
89      private static Object[] sourceArgs(Scope scope, int limit) {
90          return new Object[] {scope.courseId(), scope.chapterId(), scope.chapterId(), limit};
91      }
```

- **L65**: mỗi từ thành chuỗi `"私 (わたし): tôi"`.
- **L86** `(? IS NULL OR ch.id=?)`: phạm vi cả môn (`chapterId = null`) → lấy mọi chương; có chương → chỉ chương đó. Vì vậy `chapterId` được truyền 2 lần ở L90.
- `findGrammar` (L68–72) cùng mẫu, mỗi dòng thành `"structure_name: meaning_vi"`.

```java
75      public List<String> findKanji(Scope scope, int limit) {
76          return db.query("SELECT k.character_text, k.meaning_vi FROM kanji k JOIN lesson l ON l.id=k.lesson_id " +
77                  "JOIN chapter ch ON ch.id=l.chapter_id WHERE k.status='PUBLISHED' AND l.status='PUBLISHED' " +
78                  "AND ch.status='PUBLISHED' AND ch.course_id=? AND (? IS NULL OR ch.chapter_no<=?) ORDER BY RAND() LIMIT ?",
79              (rs, row) -> rs.getString(1) + " (" + rs.getString(2) + ")",
80              scope.courseId(), scope.chapterNo(), scope.chapterNo(), limit);
81      }
```

- **L78** `ch.chapter_no <= ?`: kanji **tích lũy** từ chương 1 đến chương đang chọn (khác từ vựng chỉ lấy đúng chương). Phạm vi cả môn → `chapterNo = null` → lấy hết.
- **L79**: mỗi chữ thành `"私 (tôi)"`.

### 9.3. Đếm, tìm bài cũ, tạo phiên

```java
94      public int countCreatedSince(long studentId, LocalDateTime since) {
95          Integer count = db.queryForObject("""
96              SELECT COUNT(*) FROM reading_session WHERE user_id=? AND status<>'FAILED' AND created_at>=?
97              """, Integer.class, studentId, since);
98          return count == null ? 0 : count;
99      }
102      public Optional<Session> findGeneratedForLesson(long studentId, long lessonId) {
103          return db.query("SELECT " + SESSION_COLUMNS + """
104              FROM reading_session WHERE user_id=? AND lesson_id=? AND status='GENERATED'
105              ORDER BY created_at DESC, id DESC LIMIT 1
106              """, (rs, row) -> session(rs), studentId, lessonId).stream().findFirst();
107      }
113      public Optional<Session> findReusablePassage(Scope scope, long studentId) {
114          return db.query("SELECT " + SESSION_COLUMNS + """
115              FROM reading_session
116              WHERE status IN ('GENERATED','SUBMITTED') AND passage_data IS NOT NULL AND questions_data IS NOT NULL
117                  AND total_questions>0 AND course_id=? AND chapter_id <=> ?
118              ORDER BY user_id=? , RAND() LIMIT 1
119              """, (rs, row) -> session(rs), scope.courseId(), scope.chapterId(), studentId).stream().findFirst();
120      }
```

- **L96**: không tính `FAILED` → lần AI lỗi không làm mất lượt.
- **L104–105**: bài chưa nộp mới nhất của học viên cho lesson đó.
- **L117** `chapter_id <=> ?`: toán tử so sánh an toàn với NULL của MySQL — `NULL <=> NULL` là đúng, nên phạm vi cả môn tìm được bài cả môn.
- **L118** `ORDER BY user_id=?`: biểu thức trả 0/1; bài của **người khác** (0) xếp trước, sau đó ngẫu nhiên.

```java
122      public long createSession(long studentId, Scope scope, String status, int totalQuestions, String questionsJson,
123              String passageJson, int inputTokens, int outputTokens, LocalDateTime created) {
124          var key = new GeneratedKeyHolder();
125          db.update(connection -> {
126              var statement = connection.prepareStatement("""
127                  INSERT INTO reading_session(user_id,course_id,chapter_id,lesson_id,status,total_questions,
128                      questions_data,passage_data,input_tokens,output_tokens,created_at)
129                  VALUES (?,?,?,?,?,?,?,?,?,?,?)
130                  """, Statement.RETURN_GENERATED_KEYS);
131              statement.setLong(1, studentId);
132              statement.setLong(2, scope.courseId());
133              statement.setObject(3, scope.chapterId());
134              statement.setObject(4, scope.lessonId());
135              statement.setString(5, status);
136              statement.setInt(6, totalQuestions);
137              statement.setString(7, questionsJson);
138              statement.setString(8, passageJson);
139              statement.setInt(9, Math.max(0, inputTokens));
140              statement.setInt(10, Math.max(0, outputTokens));
141              statement.setObject(11, created);
142              return statement;
143          }, key);
144          return Objects.requireNonNull(key.getKey()).longValue();
145      }
```

- **L124, L130**: `GeneratedKeyHolder` + `RETURN_GENERATED_KEYS` để lấy id tự tăng vừa insert.
- **L133–134**: `setObject` cho phép ghi `NULL` (phạm vi cả môn không có chương/bài).
- **L139–140**: token không âm.

### 9.4. Khóa, nộp bài, lịch sử, hoàn thành bài

```java
153      public Optional<Session> lockSession(long id) {
154          return db.query("SELECT " + SESSION_COLUMNS + " FROM reading_session WHERE id=? FOR UPDATE",
155              (rs, row) -> session(rs), id).stream().findFirst();
156      }
158      public void markSubmitted(long id, int correctCount, String answersJson, LocalDateTime submitted) {
159          db.update("""
160              UPDATE reading_session SET status='SUBMITTED', correct_count=?, submitted_at=?,
161                  passage_data=JSON_SET(COALESCE(passage_data, JSON_OBJECT()), '$.answers', CAST(? AS JSON))
162              WHERE id=?
163              """, correctCount, submitted, answersJson, id);
164      }
```

- **L154** `FOR UPDATE`: khóa dòng đến hết transaction của `submit`.
- **L161**: `JSON_SET` thêm key `answers` vào `passage_data`; `COALESCE` phòng `passage_data` NULL; `CAST(? AS JSON)` để MySQL lưu là object chứ không phải chuỗi.

```java
170      public List<HistoryRow> findHistory(long studentId, int limit, int offset) {
171          return db.query("""
172              SELECT s.id, JSON_UNQUOTE(JSON_EXTRACT(s.passage_data,'$.title')), c.name, ch.chapter_no, s.status,
173                  s.total_questions, s.correct_count, s.coin_awarded, s.created_at, s.submitted_at
174              FROM reading_session s
175              LEFT JOIN course c ON c.id=s.course_id
176              LEFT JOIN chapter ch ON ch.id=s.chapter_id
177              WHERE s.user_id=? AND s.status<>'FAILED'
178              ORDER BY s.created_at DESC, s.id DESC LIMIT ? OFFSET ?
179              """, (rs, row) -> new HistoryRow(rs.getLong(1), rs.getString(2), rs.getString(3),
180                  (Integer) rs.getObject(4, Integer.class), rs.getString(5), rs.getInt(6), rs.getInt(7), rs.getLong(8),
181                  rs.getObject(9, LocalDateTime.class), rs.getObject(10, LocalDateTime.class)),
182              studentId, limit, offset);
183      }
185      public long countHistory(long studentId) {
186          Long count = db.queryForObject("SELECT COUNT(*) FROM reading_session WHERE user_id=? AND status<>'FAILED'",
187              Long.class, studentId);
188          return count == null ? 0 : count;
189      }
```

- **L172**: lấy `title` trong JSON và bỏ dấu ngoặc kép.
- **L175–176**: `LEFT JOIN` để bài cả môn (không có chương) vẫn hiện.
- **L180**: `rs.getObject(4, Integer.class)` để `chapter_no` NULL thành `null` thay vì `0`.

```java
199      public void saveLessonCompletion(long studentId, long lessonId, BigDecimal score, LocalDateTime time) {
200          db.update("""
201              INSERT INTO lesson_section_progress(user_id,lesson_id,section_type,exercise_completed_at,completed_at,
202                  best_exercise_score,updated_at)
203              VALUES (?,?,'READING',?,?,?,?)
204              ON DUPLICATE KEY UPDATE
205                  exercise_completed_at=COALESCE(exercise_completed_at,VALUES(exercise_completed_at)),
206                  completed_at=COALESCE(completed_at,VALUES(completed_at)),
207                  best_exercise_score=GREATEST(COALESCE(best_exercise_score,0),VALUES(best_exercise_score)),
208                  updated_at=VALUES(updated_at)
209              """, studentId, lessonId, time, time, score, time);
210      }
```

- **L204**: "upsert" — chưa có dòng thì insert, có rồi thì update.
- **L205–206**: `COALESCE` giữ thời điểm hoàn thành **đầu tiên**.
- **L207**: luôn giữ điểm **cao nhất**.

## 10. `McqAnswerData.letter`

File: [backend/src/main/java/com/jtech/service/McqAnswerData.java](../../backend/src/main/java/com/jtech/service/McqAnswerData.java)

```java
14      static final String[] LETTERS = {"A", "B", "C", "D"};
43      static String letter(String value) {
44          if (value == null) return null;
45          String upper = value.trim().toUpperCase(Locale.ROOT);
46          for (String letter : LETTERS) if (letter.equals(upper)) return letter;
47          return null;
48      }
```

- **L45**: bỏ khoảng trắng, viết hoa; `Locale.ROOT` để không bị ảnh hưởng ngôn ngữ máy (ví dụ tiếng Thổ Nhĩ Kỳ đổi `i`).
- **L46–47**: chỉ chấp nhận A–D, khác → `null`. Dùng ở 4 nơi: chuẩn hóa đáp án Gemini, kiểm tra bài, đọc DB, đọc đáp án học viên.
