# Luồng AI Reading (Đọc hiểu do AI tạo)

Tài liệu mô tả chi tiết dữ liệu đi qua từng tham số (param/body/response) của luồng AI Reading, cả frontend (React) và backend (Spring Boot).

> Mô tả theo code hiện tại của branch `An` (gồm thay đổi chưa commit trong `ReadingGeneratorClient.java`). Không chứa API key/secret.

## 1. Tổng quan

Học viên chọn phạm vi (bài học / chương / môn) → backend lấy từ vựng, ngữ pháp, kanji trong phạm vi → gọi Gemini sinh 1 đoạn văn tiếng Nhật + 5 câu hỏi trắc nghiệm → lưu vào `reading_session` → học viên làm bài và nộp → backend chấm, ghi nhận streak, đánh dấu hoàn thành bài học và thưởng xu nếu đạt ≥ 80 điểm.

### File liên quan

| Tầng | File |
|---|---|
| FE – API | `frontend/api/aiReadingApi.ts` |
| FE – Trang | `frontend/pages/reading/AiReadingPage.tsx`, `ReadingQuestionList.tsx`, `AiReadingHistoryPage.tsx` |
| FE – Điểm vào | `pages/.../CoursePage.tsx`, `StudentHomeDashboard.tsx`, `MainSidebar.tsx`, `LastLessonTracker.tsx` |
| BE – Controller | `backend/src/main/java/com/jtech/controller/StudentAiReadingController.java` |
| BE – DTO | `dto/request/AiReadingRequests.java`, `dto/response/AiReadingResponses.java` |
| BE – Service | `service/AiReadingService.java`, `service/ReadingGeneratorClient.java` |
| BE – Repository | `repository/AiReadingRepository.java` |
| DB | `doc/migrations/20261122_listening_reading_schema.sql` |

### Sơ đồ tuần tự

```mermaid
sequenceDiagram
  participant U as Học viên
  participant FE as AiReadingPage
  participant BE as StudentAiReadingController / AiReadingService
  participant DB as MySQL
  participant G as Gemini API

  U->>FE: Mở /ai-reading?lessonId=12 (hoặc chọn chương/môn)
  FE->>BE: POST /student/ai-reading {lessonId:12}
  BE->>DB: resolve scope, tìm session GENERATED cũ, đếm số bài hôm nay
  BE->>DB: lấy vocabulary(40) / grammar(10) / kanji(30)
  BE->>G: generateContent (prompt + responseSchema), tối đa 2 lần
  G-->>BE: {title, passageJp, translationVi, questions[5]}
  BE->>DB: INSERT reading_session (GENERATED)
  BE-->>FE: Detail (không có đáp án)
  FE->>FE: setQueryData(["ai-reading", id]), URL ?session=id
  U->>FE: Chọn đáp án, nhấn Nộp bài
  FE->>BE: POST /student/ai-reading/{id}/submit {answers:{"0":"A",...}}
  BE->>DB: SELECT ... FOR UPDATE, chấm điểm, UPDATE SUBMITTED
  BE->>DB: streak, lesson_section_progress (READING), coin
  BE-->>FE: Result (đáp án đúng + giải thích + bản dịch)
  FE->>FE: invalidate streak, coin-history, store-catalog, ai-reading-history
```

## 2. API backend

Base path: `/student/ai-reading`. Tất cả endpoint yêu cầu JWT và role `STUDENT` (`@PreAuthorize`). `studentId` không truyền từ client mà lấy từ token: `FeedbackService.actor(principal, "STUDENT").getUserId()`.

### 2.1. `POST /student/ai-reading` — Tạo bài đọc

**Body** (`AiReadingRequests.Create`, có thể bỏ trống):

| Field | Kiểu | Bắt buộc | Ý nghĩa |
|---|---|---|---|
| `lessonId` | Long | không | ID bài học (lesson). Ưu tiên cao nhất |
| `chapterId` | Long | không | ID chương. Dùng khi không có `lessonId` |
| `courseId` | Long | không | ID môn học. Dùng khi không có `lessonId` và `chapterId`; nếu đi kèm `chapterId` thì dùng để kiểm tra chương thuộc môn |

Cần ít nhất một trong ba field. Ví dụ:

```json
{ "lessonId": 12 }
{ "chapterId": 5 }
{ "courseId": 2 }
{ "courseId": 2, "chapterId": 5 }
```

**Response 200**: `Detail` (xem mục 2.6). Lúc mới tạo, `status = "GENERATED"`, `result = null`, các câu hỏi không chứa đáp án.

**Xử lý trong `AiReadingService.create`** (theo thứ tự):

1. Gemini chưa cấu hình API key → **503** `"Tính năng AI chưa được cấu hình."`
2. `resolveScope(request)`:
   - có `lessonId` → `findLessonScope`; không thấy → **404** `"Không tìm thấy bài đọc hiểu."`
   - có `chapterId` → `findChapterScope`; không thấy → **404** `"Không tìm thấy bài học."`; `courseId` khác môn của chương → **400** `"Bài học không thuộc môn đã chọn."`
   - có `courseId` → `findCourseScope`; không thấy → **404** `"Không tìm thấy môn học."`
   - không có gì → **400** `"Vui lòng chọn môn học hoặc bài học."`
   - Các query scope chỉ lấy course/chapter/lesson ở trạng thái `PUBLISHED`.
3. Nếu scope có `lessonId` và học viên đã có session `GENERATED` (chưa nộp) cho bài đó → trả lại session đó, **không gọi Gemini, không tính vào giới hạn ngày**.
4. Gọi `AiUsageLimitService.checkLimit(studentId)` để kiểm tra giới hạn AI dùng chung của Admin: tổng session Reading/Speaking không `FAILED` từ 00:00 hôm nay ≥ `maxDailyAiUsage` (mặc định 20) → **429** `"Hôm nay bạn đã sử dụng AI {used}/{limit} lượt. Hãy quay lại vào ngày mai."`
5. Lấy nguồn: vocabulary (tối đa 40), grammar (tối đa 10), kanji (tối đa 30, cộng dồn các chương có `chapter_no` ≤ chương hiện tại). Không có cả vocabulary lẫn grammar → **400** `"Bài này chưa có đủ dữ liệu để tạo bài đọc."`
6. Gọi `ReadingGeneratorClient.generate(source)` tối đa **2 lần**. Mỗi lần kiểm tra `invalidReason(passage)`:
   - `title`, `translationVi` không rỗng
   - `passageJp` sau khi bỏ cú pháp furigana `{漢字|かんじ}` dài ≥ 250 ký tự
   - đúng 5 câu hỏi, mỗi câu có đủ options `A`–`D`, `correctAnswer` ∈ `A`–`D`
7. Cả 2 lần đều lỗi:
   - INSERT 1 dòng `status = 'FAILED'` (để ghi lại token đã dùng)
   - `findReusablePassage(scope, studentId)` tìm 1 bài đã tạo trước cho cùng phạm vi → copy thành session `GENERATED` mới (token = 0) và trả về
   - không có bài để dùng lại → **503** `"AI đang bận, vui lòng thử lại sau."`
8. Thành công: INSERT `reading_session` với `questions_data`, `passage_data`, `input_tokens`, `output_tokens` (cộng dồn qua các lần thử).

### 2.2. `GET /student/ai-reading` — Lịch sử

**Query param**:

| Param | Kiểu | Mặc định | Ràng buộc |
|---|---|---|---|
| `page` | int | 0 | < 0 thì về 0 |
| `size` | int | 10 | kẹp trong [1, 50] |

**Response 200**: `Page` (mục 2.6). `page`/`size` trả về là giá trị sau khi kẹp. `total` là tổng số session (không tính FAILED, theo `countHistory`).

### 2.3. `GET /student/ai-reading/{id}` — Xem chi tiết

| Path param | Kiểu | Ý nghĩa |
|---|---|---|
| `id` | long | `reading_session.id` |

**Response 200**: `Detail`. Nếu đã nộp (`status = "SUBMITTED"`), `result` chứa kết quả chấm. Không phải của học viên hoặc `FAILED` → **404** `"Không tìm thấy bài đọc."`

Khi xem lại, scope được dựng lại từ `chapter_id`/`course_id` của session (môn/chương có thể đã bị ẩn sau khi tạo; khi đó `courseName`/`chapterNo` có thể null).

### 2.4. `POST /student/ai-reading/{id}/submit` — Nộp bài

**Body** (`AiReadingRequests.Submit`):

| Field | Kiểu | Ý nghĩa |
|---|---|---|
| `answers` | `Map<String, String>` | key = chỉ số câu hỏi dạng chuỗi `"0"`..`"4"`, value = chữ cái `"A"`..`"D"` |

```json
{ "answers": { "0": "B", "1": "A", "2": "D", "3": "C", "4": "A" } }
```

**Xử lý** (`@Transactional`):

1. `lockSession(id)` → `SELECT ... FOR UPDATE`. Không phải của học viên hoặc `FAILED` → **404**.
2. Đã `SUBMITTED` → **409** `"Bài đọc này đã được nộp."`
3. Key không phải số hoặc ngoài [0, số câu) → **400** `"Câu hỏi không thuộc bài đọc."`
4. Value được chuẩn hóa bằng `McqAnswerData.letter` (không hợp lệ thì bỏ qua). Số câu có đáp án hợp lệ ≠ tổng số câu → **400** `"Vui lòng trả lời tất cả câu hỏi."`
5. `score = correct * 100 / total` (BigDecimal), `passed = score >= 80`.
6. `markSubmitted(id, correct, answersJson, submittedAt)`: cập nhật `status = 'SUBMITTED'`, `correct_count`, `submitted_at`, lưu đáp án đã chọn vào `passage_data.answers`.
7. `activities.recordReadingCompletion(studentId, id, submittedAt)`: ghi nhận ngày học (streak).
8. Nếu `passed`:
   - có `lesson_id` → `saveLessonCompletion` (upsert `lesson_section_progress` với `section_type = 'READING'`, điểm, thời gian)
   - thưởng xu: `progress.findEnabledCoinReward("READING")` (rule coin đang bật). Chống thưởng trùng bằng award key `READING:{studentId}:{sessionId}`. Thưởng xong ghi `reading_session.coin_awarded`.

**Response 200**: `Result` (mục 2.6).

### 2.5. Bảng mã lỗi

| HTTP | Endpoint | Điều kiện |
|---|---|---|
| 400 | create | thiếu scope / chương không thuộc môn / phạm vi không có vocab + grammar |
| 400 | submit | index câu hỏi sai / chưa trả lời đủ |
| 404 | create | lesson/chapter/course không tồn tại hoặc chưa PUBLISHED |
| 404 | get, submit | session không thuộc học viên, `FAILED`, hoặc không có câu hỏi |
| 409 | submit | đã nộp |
| 429 | create | vượt giới hạn bài/ngày |
| 503 | create | chưa cấu hình Gemini / Gemini lỗi và không có bài để dùng lại |

Body lỗi do `GlobalExceptionHandler` trả, FE đọc `error.response.data.message`.

### 2.6. DTO response (`AiReadingResponses`)

**`Question`**

| Field | Kiểu | Ý nghĩa |
|---|---|---|
| `index` | int | 0..4 |
| `content` | String | nội dung câu hỏi (tiếng Nhật, có thể có furigana `{漢字|かんじ}`) |
| `options` | `Map<String,String>` | `{"A": "...", "B": "...", "C": "...", "D": "..."}` |

**`Detail`**

| Field | Kiểu | Ý nghĩa |
|---|---|---|
| `id` | long | session id |
| `title` | String | tiêu đề bài đọc |
| `passageJp` | String | đoạn văn tiếng Nhật, có cú pháp furigana |
| `courseId`, `courseName` | Long, String | môn học |
| `chapterId`, `chapterNo` | Long, Integer | chương (null nếu scope là môn) |
| `lessonId` | Long | bài học (null nếu scope là chương/môn) |
| `status` | String | `GENERATED` \| `SUBMITTED` |
| `questions` | `List<Question>` | không có đáp án |
| `createdAt` | LocalDateTime | |
| `result` | `Result` \| null | chỉ có khi `SUBMITTED` |

**`QuestionResult`**

| Field | Kiểu | Ý nghĩa |
|---|---|---|
| `index` | int | |
| `selected` | String | đáp án học viên chọn |
| `correctAnswer` | String | đáp án đúng |
| `correct` | boolean | |
| `explanation` | String | giải thích (tiếng Việt) |

**`Result`**

| Field | Kiểu | Ý nghĩa |
|---|---|---|
| `total` | int | số câu |
| `correct` | int | số câu đúng |
| `score` | BigDecimal | 0–100 |
| `passingScore` | BigDecimal | 80 |
| `passed` | boolean | |
| `coinsAwarded` | long | xu nhận được lần nộp này (0 nếu không đạt / rule tắt / đã thưởng) |
| `translationVi` | String | bản dịch tiếng Việt, chỉ trả sau khi nộp |
| `results` | `List<QuestionResult>` | |

**`HistoryItem`**: `id`, `title`, `courseName`, `chapterNo`, `status`, `totalQuestions`, `correctCount`, `coinsAwarded`, `createdAt`, `submittedAt`.

**`Page`**: `items: List<HistoryItem>`, `page`, `size`, `total`.

Ví dụ `Detail` sau khi tạo:

```json
{
  "id": 81, "title": "{週末|しゅうまつ}の{買|か}い{物|もの}",
  "passageJp": "わたしは{日曜日|にちようび}に...",
  "courseId": 2, "courseName": "N5", "chapterId": 5, "chapterNo": 3, "lessonId": 12,
  "status": "GENERATED",
  "questions": [
    { "index": 0, "content": "だれと{行|い}きましたか。", "options": {"A":"...","B":"...","C":"...","D":"..."} }
  ],
  "createdAt": "2026-12-01T09:10:00", "result": null
}
```

## 3. Gọi Gemini (`ReadingGeneratorClient`)

### 3.1. Đầu vào từ service

`Source(scopeLabel, vocabulary, grammar, kanji)`:
- `scopeLabel`: chuỗi mô tả phạm vi (tên môn / chương / bài) để đưa vào prompt.
- `vocabulary`, `grammar`, `kanji`: danh sách lấy từ DB theo scope (giới hạn 40 / 10 / 30).

Prompt được điền: phạm vi, danh sách từ vựng, ngữ pháp, kanji, một **FORMAT** chọn ngẫu nhiên trong `FORMATS` (nhật ký, thư/email, bài tự giới thiệu, chuyện cuối tuần/chuyến đi, thông báo/lời nhắn) và `QUESTION_COUNT = 5`. Prompt yêu cầu mọi từ có chữ Hán (title, passageJp, content, options) ghi furigana dạng `{漢字|かんじ}`.

### 3.2. HTTP request

```
POST https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent
Header: x-goog-api-key: <app.speaking.gemini.api-key>
Content-Type: application/json
```

```json
{
  "contents": [{ "role": "user", "parts": [{ "text": "<prompt>" }] }],
  "generationConfig": {
    "temperature": 0.9,
    "responseMimeType": "application/json",
    "responseSchema": {
      "type": "OBJECT",
      "properties": {
        "title": { "type": "STRING" },
        "passageJp": { "type": "STRING" },
        "translationVi": { "type": "STRING" },
        "questions": {
          "type": "ARRAY",
          "items": {
            "type": "OBJECT",
            "properties": {
              "content": { "type": "STRING" },
              "options": { "type": "OBJECT", "properties": { "A": {"type": "STRING"}, "B": {"type": "STRING"}, "C": {"type": "STRING"}, "D": {"type": "STRING"} } },
              "correctAnswer": { "type": "STRING", "enum": ["A", "B", "C", "D"] },
              "explanation": { "type": "STRING" }
            },
            "required": ["content", "options", "correctAnswer", "explanation"],
            "propertyOrdering": ["content", "options", "correctAnswer", "explanation"]
          }
        }
      }
    },
    "thinkingConfig": { "thinkingBudget": 0 }
  }
}
```

### 3.3. Retry / fallback

| Quy tắc | Giá trị |
|---|---|
| Model chính | `app.reading.gemini.model` (mặc định `gemini-3.1-flash-lite`) |
| Model dự phòng | `app.reading.gemini.fallback-models` (mặc định `gemini-3.5-flash-lite`) |
| Tổng thời gian cho 1 lần `generate` | 45 giây |
| Thời gian tối thiểu còn lại để gửi 1 request | 5 giây |
| Timeout từng request | `app.reading.gemini.timeout-seconds` (60) |
| HTTP 429 / 500 / 503 | chờ 2 giây rồi thử lại / chuyển model kế |
| HTTP 400 | gửi lại không có `thinkingConfig` (model không hỗ trợ) |

### 3.4. Response dùng được

- Text JSON trong `candidates[0].content.parts[].text` → parse thành `Passage{title, passageJp, translationVi, questions[]}`.
- Token: `usageMetadata.promptTokenCount` → `inputTokens`, `usageMetadata.candidatesTokenCount` → `outputTokens`.
- Lỗi mạng/parse → trả `null` (service coi như 1 lần thử thất bại).

## 4. Database

### 4.1. Bảng `reading_session`

| Cột | Ý nghĩa |
|---|---|
| `id` | PK |
| `user_id` | học viên |
| `reading_passage_id` | NULL với bài AI (cột cũ, đã chuyển thành nullable) |
| `course_id`, `chapter_id`, `lesson_id` | phạm vi tạo bài (FK, nullable) |
| `status` | `GENERATED` \| `SUBMITTED` \| `FAILED` |
| `total_questions`, `correct_count` | |
| `questions_data` | JSON câu hỏi (có đáp án) |
| `passage_data` | JSON đoạn văn + bản dịch + đáp án đã chọn |
| `coin_awarded` | xu đã thưởng |
| `input_tokens`, `output_tokens` | token Gemini |
| `created_at`, `submitted_at` | |

Index `idx_reading_session_user_created (user_id, created_at)` phục vụ đếm giới hạn ngày và lịch sử.

### 4.2. Hình dạng JSON

`questions_data`:

```json
[
  { "content": "...", "options": {"A":"...","B":"...","C":"...","D":"..."}, "correctAnswer": "B", "explanation": "..." }
]
```

`passage_data` (trước khi nộp / sau khi nộp có thêm `answers`):

```json
{ "title": "...", "passageJp": "...", "translationVi": "...", "answers": { "0": "B", "1": "A" } }
```

### 4.3. Bảng liên quan khi nộp

- `lesson_section_progress` — `section_type = 'READING'` (enum đã thêm READING trong migration 20261122).
- Bảng giao dịch xu — qua `CoinRewardService.awardCoins`, `SourceType.PRACTICE`, award key `READING:{studentId}:{sessionId}`.
- Rule xu: `findEnabledCoinReward("READING")`.

## 5. Frontend

### 5.1. `frontend/api/aiReadingApi.ts`

| Hàm | HTTP | Tham số gửi đi |
|---|---|---|
| `createAiReading(scope)` | `POST /student/ai-reading` | body = `scope`: `{lessonId?, courseId?, chapterId?}` |
| `getAiReading(id)` | `GET /student/ai-reading/{id}` | path `id` |
| `submitAiReading(id, answers)` | `POST /student/ai-reading/{id}/submit` | body `{ answers }` (`Record<string, string>`) |
| `getAiReadingHistory(page = 0, size = 10)` | `GET /student/ai-reading` | query `{ page, size }` |

Các interface TypeScript (`AiReadingDetail`, `AiReadingResult`, `AiReadingHistoryPage`, ...) có cùng field với DTO ở mục 2.6. Gọi qua `apiClient` (axios, tự gắn JWT).

### 5.2. Route

| Route | Trang |
|---|---|
| `/ai-reading` | `AiReadingPage` |
| `/ai-reading/history` | `AiReadingHistoryPage` |

### 5.3. `AiReadingPage.tsx`

**URL search param**:

| Param | Ý nghĩa |
|---|---|
| `session` | id bài đang mở → `useQuery(["ai-reading", id], getAiReading)` |
| `lessonId` | mở từ bài học → tự gọi `createAiReading({lessonId})` **một lần** (chặn bằng `useRef` để không tạo 2 bài khi React mount 2 lần) |

**Luồng tạo bài**:
- Không có `session`/`lessonId` → hiện `ScopePicker`: chọn môn + chương → gửi `{chapterId}`; chọn "Tất cả các bài" → gửi `{courseId}`.
- Nút "Tạo bài mới" khi đang xem một bài: dùng `scopeOf(detail)` → ưu tiên `{lessonId}`, rồi `{chapterId}`, rồi `{courseId}` của bài hiện tại.
- `onSuccess` của create: `setQueryData(["ai-reading", data.id], data)`, invalidate `["ai-reading-history"]`, rồi `setParams({ session: id }, { replace: true })` (URL chỉ còn `?session`, bỏ `lessonId`).
- Mutation create và submit đều đặt `retry: false`.
- Lỗi 429: hiện thông báo + link sang `/ai-reading/history`.

**Luồng nộp bài**:
- State `answers: Record<string, string>` — key là index dạng chuỗi, value là chữ cái.
- Nút Nộp chỉ bật khi `answeredAll` (mọi câu đều có đáp án) và không đang gửi.
- `submitAiReading(id, answers)` → `onSuccess`: cập nhật cache `["ai-reading", id]` thành `{...old, status: "SUBMITTED", result}` và invalidate các query: `["streak"]`, `["coin-history"]`, `["store-catalog"]`, `["ai-reading-history"]`.

**Furigana**: bật/tắt hiển thị cách đọc, lưu ở `localStorage["ai-reading-furigana"]`. Văn bản `{漢字|かんじ}` được render thành `<ruby>` bởi `components/learning/FuriganaText.tsx`.

### 5.4. `ReadingQuestionList.tsx`

| Prop | Kiểu | Ý nghĩa |
|---|---|---|
| `items` | `Question[]` | câu hỏi |
| `answers` | `Record<string,string>` | đáp án đang chọn |
| `onAnswer` | `(index, letter) => void` | chọn đáp án |
| `results` | `QuestionResult[]?` | có sau khi nộp → tô đúng/sai, hiện giải thích |
| `name` | string | prefix cho `name` của radio group |
| `showReading` | boolean | hiện furigana |

### 5.5. `AiReadingHistoryPage.tsx`

- `useQuery({ queryKey: ["ai-reading-history", page], queryFn: () => getAiReadingHistory(page, 10) })`, `PAGE_SIZE = 10`.
- Mỗi dòng link tới `/ai-reading?session={id}`.

### 5.6. Điểm vào luồng

| Nơi | Link |
|---|---|
| `CoursePage.tsx` (bài READING trong chương) | `/ai-reading?lessonId={lessonId}` |
| `StudentHomeDashboard.tsx` | `/ai-reading?lessonId={lessonId}` |
| `MainSidebar.tsx` | `/ai-reading` |
| `LastLessonTracker.tsx` | ghi nhớ bài học gần nhất để mở lại |

## 6. Cấu hình

| Key | Biến môi trường | Mặc định | Ý nghĩa |
|---|---|---|---|
| `app.speaking.gemini.api-key` | `GEMINI_API_KEY` | trống | API key Gemini (dùng chung với Speaking). Trống → tính năng trả 503 |
| `app.reading.gemini.model` | `READING_GEMINI_MODEL`, rồi `GEMINI_MODEL` | `gemini-3.1-flash-lite` | model chính |
| `app.reading.gemini.fallback-models` | — (không khai báo trong yml) | `gemini-3.5-flash-lite` (mặc định trong code) | model dự phòng (danh sách, phân cách dấu phẩy) |
| `app.reading.gemini.timeout-seconds` | `READING_GEMINI_TIMEOUT_SECONDS` | 60 | timeout 1 request |
| `maxDailyAiUsage` trong cấu hình Admin | — | 20 | tổng lượt AI Reading + Speaking tối đa/ngày/học viên |

## 7. Ghi chú

- `create` không chạy trong transaction vì phải chờ Gemini (có thể tới 45 giây); mỗi lệnh ghi DB là một câu lệnh độc lập.
- Đáp án đúng và bản dịch không bao giờ trả về trước khi nộp.
- Session `FAILED` chỉ để ghi lại token đã tốn; không hiện trong lịch sử và không xem được.
- Một bài dùng lại (khi Gemini lỗi) là bản copy sang session mới; học viên làm lại không ảnh hưởng bài gốc.
