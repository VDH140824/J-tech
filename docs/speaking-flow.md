# Luồng Speaking (Luyện nói hội thoại với AI)

Tài liệu mô tả chi tiết dữ liệu đi qua từng tham số (path/query/multipart/response) của luồng luyện nói, cả frontend (React) và backend (Spring Boot), kèm payload gửi sang Azure Speech và Gemini.

> Mô tả theo code hiện tại của branch `An`. Không chứa API key/secret.

## 1. Tổng quan

Mỗi chương có các **tình huống** (`speaking_scenario`) gồm một kịch bản hội thoại mẫu giữa vai AI và vai học viên. Học viên mở tình huống → server tạo **phiên** (`speaking_session`) → trình duyệt đọc câu AI bằng TTS, học viên bấm mic nói câu của mình → FE ghi âm, chuyển sang WAV 16 kHz và gửi lên → BE dùng Azure nhận dạng + chấm phát âm, Gemini nhận xét nội dung → trả điểm từng từ + nhận xét. Kết thúc phiên → Gemini viết nhận xét tổng → trang kết quả.

### File liên quan

| Tầng | File |
|---|---|
| FE – API | `frontend/api/speakingApi.ts` |
| FE – Ghi âm | `frontend/hooks/useAudioRecorder.ts` |
| FE – Trang | `frontend/pages/speaking/SpeakingIndexPage.tsx`, `SpeakingScenarioListPage.tsx`, `SpeakingSessionPage.tsx`, `SpeakingResultPage.tsx` |
| FE – Demo | `frontend/pages/speaking/speakingDemoData.ts` |
| FE – Router | `frontend/router/AppRouter.tsx` |
| BE – Controller | `backend/src/main/java/com/jtech/controller/StudentSpeakingController.java` |
| BE – DTO | `dto/response/SpeakingResponses.java` |
| BE – Service | `service/SpeakingService.java`, `service/AzurePronunciationClient.java`, `service/SpeakingFeedbackClient.java` |
| DB | `doc/migrations/20261112_speaking_seed.sql`, `20261112_speaking_session_swapped.sql` |

### Sơ đồ tuần tự

```mermaid
sequenceDiagram
  participant U as Học viên
  participant FE as Speaking pages
  participant BE as StudentSpeakingController / SpeakingService
  participant AZ as Azure Speech
  participant G as Gemini
  participant DB as MySQL

  FE->>BE: GET /student/chapters/{chapterId}/speaking-scenarios
  BE->>DB: scenario PUBLISHED + completedCount
  BE-->>FE: Scenario[]
  U->>FE: Bấm "Bắt đầu" (có thể ?role=swap)
  FE->>BE: POST /student/speaking-scenarios/{id}/sessions?swapped=false
  BE->>DB: INSERT speaking_session (IN_PROGRESS)
  BE-->>FE: {id}
  loop Mỗi câu của học viên
    FE->>FE: TTS đọc câu AI, ghi âm mic → WAV 16kHz mono 16-bit
    FE->>BE: POST /student/speaking-sessions/{sid}/turns (multipart lineIndex, audio)
    BE->>AZ: recognize (không reference)
    BE->>AZ: assess (reference = script hoặc câu đã nói)
    BE->>G: reviewTurn → verdict, comment, suggestion, tips
    BE->>DB: SELECT ... FOR UPDATE, ghi turns_data
    BE-->>FE: TurnResult
  end
  U->>FE: Kết thúc
  FE->>BE: POST /student/speaking-sessions/{sid}/finish
  BE->>G: reviewSession → nhận xét 3 dòng
  BE->>DB: status=COMPLETED, overall_feedback
  BE-->>FE: SessionResult → điều hướng trang kết quả
  FE->>BE: GET /student/speaking-sessions/{sid} (khi tải lại trang kết quả)
```

## 2. API backend

Base path: `/student`. Yêu cầu JWT role `STUDENT`. User được xác định bằng `principal.getName()` (email) → `SELECT id FROM user_account WHERE email = ?`; không thấy → **401** `"Không tìm thấy tài khoản."`. Mọi phiên chỉ truy cập được bởi chủ phiên; phiên của người khác trả **404**.

### 2.1. `GET /student/chapters/{chapterId}/speaking-scenarios`

| Param | Vị trí | Kiểu | Ý nghĩa |
|---|---|---|---|
| `chapterId` | path | long | ID chương |

**Xử lý**:
- Chương phải `PUBLISHED` và thuộc khóa học `PUBLISHED` chưa bị xóa (`course.deleted_at IS NULL`); sai → **404** `"Không tìm thấy chương học."`
- Lấy `speaking_scenario` `status = 'PUBLISHED'` của chương, sắp theo `display_order, id`.
- `completedCount` = số `speaking_session` `COMPLETED` của học viên với tình huống đó.
- Bỏ các dòng script không có `segments`; bỏ tình huống không có dòng `STUDENT` nào.

**Response 200**: `List<Scenario>` (mục 2.6).

### 2.2. `POST /student/speaking-scenarios/{scenarioId}/sessions`

| Param | Vị trí | Kiểu | Mặc định | Ý nghĩa |
|---|---|---|---|---|
| `scenarioId` | path | long | — | tình huống |
| `swapped` | query | boolean | `false` | `true` = học viên đóng vai AI (đổi vai) |

Không có body. FE gọi `POST .../sessions?swapped=true` với body `null`.

**Xử lý**:
- Tình huống phải `PUBLISHED` trong chương `PUBLISHED`, và script phải có ít nhất một dòng của vai học viên (`STUDENT`, hoặc `AI` nếu `swapped`); sai → **404** `"Không tìm thấy tình huống luyện nói."`
- `INSERT INTO speaking_session (user_id, scenario_id, swapped)`; các cột còn lại dùng default (`status = 'IN_PROGRESS'`).

**Response 200**: `SessionStarted`:

```json
{ "id": 341 }
```

### 2.3. `POST /student/speaking-sessions/{sessionId}/turns` — Gửi 1 câu nói

`Content-Type: multipart/form-data`

| Field | Vị trí | Kiểu | Bắt buộc | Ràng buộc |
|---|---|---|---|---|
| `sessionId` | path | long | ✓ | phiên của học viên, `IN_PROGRESS` |
| `lineIndex` | form field | int | ✓ | chỉ số dòng trong `script` (0-based), phải là dòng của học viên (sau khi đổi vai nếu `swapped`) |
| `audio` | form file | `MultipartFile` | ✓ | WAV PCM 16 kHz, mono, 16-bit; 1 024 B ≤ size ≤ 4 MB |

Giới hạn Spring multipart là 500 MB (`application.yml`), nhưng service tự chặn ở 4 MB (`MAX_AUDIO_BYTES`).

**Xử lý trong `SpeakingService.submitTurn`** (theo thứ tự):

1. Nạp phiên + script (đã đổi vai nếu `swapped`). Phiên không `IN_PROGRESS` → **409** `"Phiên luyện nói này đã kết thúc."`
2. `lineIndex` ngoài khoảng hoặc không phải dòng `STUDENT` → **400** `"Dòng này không phải lượt nói của bạn."`
3. `audio` rỗng hoặc < 1024 byte → **400** `"Không nhận được âm thanh. Hãy nói lại."`; > 4 MB → **413** `"Đoạn ghi âm quá dài, hãy nói ngắn hơn."`
4. `azure.recognize(wav)` — nhận dạng tự do, **không** reference (để không "bẻ" câu học viên về câu mẫu). Rỗng → **422** `"Chưa nghe rõ câu bạn nói. Hãy nói to, rõ hơn rồi thử lại."`
5. Chọn reference text: nếu `normalize(spoken) == normalize(line.text())` (bỏ dấu câu, ký hiệu, khoảng trắng) → dùng câu mẫu; ngược lại dùng chính câu đã nhận dạng.
6. `azure.assess(wav, reference)` → điểm tổng + điểm từng từ. Không có từ nào → **422** (cùng thông báo bước 4).
7. Đánh dấu `free`: nếu dòng có segment `free = true`, từ nào **không** nằm trong `line.fixedText()` (ghép các segment không free) được gán `free = true`; ngược lại `free = null` (không xuất hiện trong JSON).
8. `feedback.reviewTurn(context, lineIndex, scored)` (Gemini). Nếu verdict = `INAPPROPRIATE`:
   - chỉ cộng `input_tokens`/`output_tokens` vào phiên, **không lưu turn**
   - **422** `"Câu vừa nói có từ ngữ không phù hợp với tình huống. Hãy nói lại một cách lịch sự."`
9. Gemini lỗi/không cấu hình → `feedback = null`, điểm vẫn được lưu.
10. Transaction: `SELECT status, turns_data ... FOR UPDATE` → nếu không còn `IN_PROGRESS` → **409**; xóa turn cũ cùng `lineIndex`, thêm turn mới, sắp theo `lineIndex`; `UPDATE speaking_session SET turns_data, turn_count, input_tokens += , output_tokens +=`.

→ Gửi lại cùng `lineIndex` (thử lại) **ghi đè** kết quả cũ của dòng đó.

**Response 200**: `TurnResult` (mục 2.6). Ví dụ:

```json
{
  "lineIndex": 3,
  "recognizedText": "すみません。うどんを二つお願いします。",
  "words": [
    { "text": "すみません", "accuracy": 96.0 },
    { "text": "うどん", "accuracy": 78.0, "free": true },
    { "text": "二つ", "accuracy": 88.0, "free": true },
    { "text": "お願いします", "accuracy": 92.0 }
  ],
  "accuracy": 89.0, "fluency": 84.0, "completeness": 100.0, "pronScore": 88.6,
  "feedback": {
    "verdict": "FOLLOWS_SCRIPT",
    "comment": "Thay ラーメン bằng うどん và 一つ bằng 二つ là hợp tình huống...",
    "suggestion": null,
    "tips": [ { "word": "うどん", "issue": "うどん (うどん): ...", "fix": "..." } ]
  }
}
```

### 2.4. `POST /student/speaking-sessions/{sessionId}/finish` — Kết thúc phiên

| Param | Vị trí | Kiểu |
|---|---|---|
| `sessionId` | path | long |

Không có body.

**Xử lý**:
- Phiên đã `COMPLETED` → trả lại kết quả cũ (**idempotent**, không gọi Gemini lại).
- Trạng thái khác `IN_PROGRESS` → **409**.
- Chưa có turn nào → **400** `"Bạn cần nói ít nhất một câu trước khi kết thúc."`
- `feedback.reviewSession(context, turns, avgPronScore)` → chuỗi nhận xét (có thể `null`).
- `UPDATE speaking_session SET status = 'COMPLETED', ended_at = NOW(), overall_feedback = ?, input_tokens +=, output_tokens += WHERE id = ? AND status = 'IN_PROGRESS'`.

**Response 200**: `SessionResult`.

### 2.5. `GET /student/speaking-sessions/{sessionId}` — Xem kết quả

Path `sessionId`. Trả `SessionResult` của phiên (kể cả khi còn `IN_PROGRESS`; khi đó `overallFeedback = null`). Không thấy → **404** `"Không tìm thấy phiên luyện nói."`

**Cách tính `SessionResult`**:
- `turnCount` = số turn đã lưu.
- `pronScore`, `accuracy`, `fluency`, `completeness` = trung bình các turn, làm tròn 1 chữ số thập phân.
- `weakWords` = mọi từ của mọi turn có `accuracy < 85`, sắp tăng dần theo điểm, tối đa 12 từ.

### 2.6. DTO (`SpeakingResponses`)

**`ScriptSegment`**: `text: String`, `free: Boolean?` — `true` = phần tô vàng học viên được thay bằng từ khác.

**`ScriptLine`**

| Field | Kiểu | Ý nghĩa |
|---|---|---|
| `speaker` | `"AI"` \| `"STUDENT"` | người nói (đã đảo nếu phiên `swapped`, chỉ ở phía service) |
| `segments` | `ScriptSegment[]` | các đoạn của câu |
| `translation` | String | bản dịch tiếng Việt |
| `hint` | String? | gợi ý thay phần free |

**`Scenario`**: `id`, `chapterId`, `title`, `situation`, `aiRole`, `studentRole`, `script: ScriptLine[]`, `completedCount: int`. API danh sách luôn trả script **gốc** (chưa đổi vai); FE tự đổi vai bằng `swapScenarioRoles`.

**`SessionStarted`**: `id: long`.

**`WordScore`**: `text`, `accuracy: double (0–100)`, `free: Boolean?`.

**`Tip`**: `word` (từ học viên đã nói), `issue` (vấn đề, tiếng Việt kèm kana), `fix` (cách sửa).

**`TurnFeedback`**

| Field | Kiểu | Ý nghĩa |
|---|---|---|
| `verdict` | String | `FOLLOWS_SCRIPT` \| `FITS_SITUATION` \| `UNNATURAL` \| `OFF_TOPIC` \| `IMPOLITE` (không bao giờ trả `INAPPROPRIATE` vì đã thành 422) |
| `comment` | String | 1–2 câu nhận xét tiếng Việt |
| `suggestion` | String? | câu tiếng Nhật tốt hơn; `null` nếu câu đã ổn hoặc trùng câu đã nói |
| `tips` | `Tip[]` | 0–3 mục |

**`TurnResult`**: `lineIndex`, `recognizedText`, `words: WordScore[]`, `accuracy`, `fluency`, `completeness`, `pronScore`, `feedback: TurnFeedback?`.

**`SessionResult`**: `id`, `scenarioId`, `scenarioTitle`, `turnCount`, `pronScore`, `accuracy`, `fluency`, `completeness`, `overallFeedback: String?`, `weakWords: WordScore[]`.

### 2.7. Bảng mã lỗi

| HTTP | Endpoint | Điều kiện |
|---|---|---|
| 400 | turns | `lineIndex` không phải lượt học viên / audio < 1 KB |
| 400 | finish | chưa nói câu nào |
| 401 | tất cả | email trong token không có trong `user_account` |
| 404 | scenarios | chương không tồn tại / chưa xuất bản |
| 404 | sessions (start) | tình huống không tồn tại / không có dòng cho vai học viên |
| 404 | turns, finish, get | phiên không tồn tại hoặc của người khác |
| 409 | turns, finish | phiên đã kết thúc |
| 413 | turns | audio > 4 MB |
| 422 | turns | Azure không nghe rõ / câu nói thô tục (`INAPPROPRIATE`) |
| 502 | turns | Azure trả lỗi HTTP hoặc lỗi mạng |
| 503 | turns | Azure chưa cấu hình key/region, hoặc request bị gián đoạn |

## 3. Azure Speech (`AzurePronunciationClient`)

### 3.1. HTTP request

```
POST https://{region}.stt.speech.microsoft.com/speech/recognition/conversation/cognitiveservices/v1
     ?format=detailed&profanity=raw&language=ja-JP
Headers:
  Ocp-Apim-Subscription-Key: <app.speaking.azure.key>
  Content-Type: audio/wav; codecs=audio/pcm; samplerate=16000
  Pronunciation-Assessment: <base64 JSON>   (chỉ khi assess)
Body: bytes WAV
```

JSON trước khi base64 (khi `assess`):

```json
{
  "ReferenceText": "<câu mẫu hoặc câu đã nhận dạng>",
  "GradingSystem": "HundredMark",
  "Granularity": "Word",
  "Dimension": "Comprehensive"
}
```

### 3.2. `recognize(wav)` → `String`

- Không gửi header `Pronunciation-Assessment`.
- `RecognitionStatus != "Success"` → `null`.
- Lấy `DisplayText`. Nếu có chữ số (Azure đổi ふたり → 2人, làm mất cách đọc), dùng `NBest[0].Lexical` (bỏ khoảng trắng) thay thế.

### 3.3. `assess(wav, referenceText)` → `Assessment`

- `Assessment(recognizedText, words[], accuracy, fluency, completeness, pronScore)` lấy từ `NBest[0]` (`AccuracyScore`, `FluencyScore`, `CompletenessScore`, `PronScore`).
- Bỏ các từ có `ErrorType = "Insertion"` (từ thừa so với reference, không có điểm).
- `RecognitionStatus != "Success"` hoặc không có `NBest` → `null` (service trả 422).

### 3.4. Lỗi

| Trường hợp | Kết quả |
|---|---|
| Thiếu `key` hoặc `region` | 503 |
| HTTP status lỗi từ Azure | 502 |
| `IOException` | 502 `"Không kết nối được dịch vụ chấm phát âm."` |
| Bị interrupt | 503 `"Yêu cầu chấm phát âm bị gián đoạn."` |

## 4. Gemini (`SpeakingFeedbackClient`)

### 4.1. Request chung

```
POST https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent
Header: x-goog-api-key: <app.speaking.gemini.api-key>
```

```json
{
  "contents": [{ "role": "user", "parts": [{ "text": "<prompt>" }] }],
  "generationConfig": {
    "temperature": 0.3,
    "responseMimeType": "application/json",
    "responseSchema": { ... },
    "thinkingConfig": { "thinkingBudget": 0 }
  }
}
```

- HTTP 429/503 → chờ 1,5 giây, thử lại 1 lần.
- HTTP 400 → gửi lại không có `thinkingConfig` và tắt hẳn `thinkingConfig` cho các lần sau (`sendThinkingConfig = false`).
- Mọi lỗi → trả `null`, **không ném exception** (điểm phát âm vẫn được lưu).
- Token lấy từ `usageMetadata.promptTokenCount` / `candidatesTokenCount`.

### 4.2. Ngữ cảnh chung trong prompt (`describe(context)`)

`Context(title, situation, aiRole, studentRole, script)` — với phiên `swapped`, `aiRole`/`studentRole` đã đổi chỗ và speaker trong script đã đảo. Prompt in:

```
Tình huống: {title}
{situation}
Vai AI: {aiRole}. Vai học viên: {studentRole}.
Kịch bản mẫu:
0. {aiRole}: いらっしゃいませ。... — Xin chào quý khách...
1. {studentRole} (học viên): [一人]です。 — Tôi đi một mình.
...
```

Phần `free` được bọc trong `[ ]` (`marked(line)`).

### 4.3. `reviewTurn(context, lineIndex, turn)`

**Dữ liệu điền vào prompt**:

| Dữ liệu | Nguồn |
|---|---|
| ngữ cảnh | `describe(context)` |
| câu người đối thoại vừa nói | `previousLine(context, lineIndex)` — dòng AI ngay trước |
| câu học viên cần nói | `marked(line)` + `lineIndex` |
| gợi ý | `line.hint` hoặc "không có" |
| câu thực tế nói | `turn.recognizedText` |
| điểm | accuracy, fluency, completeness (làm tròn) |
| điểm từng từ | `"すみません 96, うどん 78, ..."` |

Prompt kèm định nghĩa từng verdict và thứ tự ưu tiên khi nhiều lỗi: `INAPPROPRIATE > IMPOLITE > OFF_TOPIC > UNNATURAL`. Verdict chỉ chấm **nội dung**, không chấm phát âm.

**responseSchema**:

```json
{
  "type": "OBJECT",
  "properties": {
    "verdict": { "type": "STRING", "enum": ["FOLLOWS_SCRIPT","FITS_SITUATION","UNNATURAL","OFF_TOPIC","IMPOLITE","INAPPROPRIATE"] },
    "comment": { "type": "STRING" },
    "suggestion": { "type": "STRING" },
    "tips": { "type": "ARRAY", "items": {
      "type": "OBJECT",
      "properties": { "word": {"type":"STRING"}, "issue": {"type":"STRING"}, "fix": {"type":"STRING"} },
      "required": ["word","issue","fix"] } }
  },
  "required": ["verdict","comment","suggestion","tips"],
  "propertyOrdering": ["comment","suggestion","tips","verdict"]
}
```

`verdict` đặt cuối để model quyết định sau khi viết nhận xét.

**Hậu xử lý**:
- verdict không hợp lệ hoặc `comment` rỗng → `null`.
- `suggestion` trùng câu đã nói (sau `normalize`) → bỏ (thành `null`).
- `tips` chỉ giữ mục có `word` nằm trong câu đã nói, có đủ `issue` và `fix`; tối đa 3.

### 4.4. `reviewSession(context, turns, pronScore)`

Prompt gồm `describe(context)`, danh sách các câu đã nói dạng `- Dòng {i}: "{recognizedText}" (phát âm {score}/100, {verdict})`, điểm trung bình; yêu cầu đúng 3 dòng tiếng Việt bắt đầu bằng `✓` (làm tốt), `△` (cần cải thiện), `💡` (lời khuyên); trích tiếng Nhật trong 「」.

**responseSchema**: `{ "type": "OBJECT", "properties": { "feedback": { "type": "STRING" } }, "required": ["feedback"] }`. Rỗng → `null`.

## 5. Database

### 5.1. `speaking_scenario`

| Cột | Ý nghĩa |
|---|---|
| `id`, `chapter_id` | |
| `title`, `situation` | tên và mô tả tình huống |
| `ai_role`, `student_role` | tên vai (ví dụ `nhân viên 店員`, `khách 客`) |
| `max_turns` | (seed = 20, chưa dùng trong service) |
| `sample_script` | JSON kịch bản |
| `display_order`, `status` | thứ tự, `PUBLISHED` |

`sample_script`:

```json
[
  { "speaker": "AI", "segments": [{ "text": "いらっしゃいませ。何名様ですか？" }], "translation": "Xin chào quý khách..." },
  { "speaker": "STUDENT",
    "segments": [{ "text": "一人", "free": true }, { "text": "です。" }],
    "translation": "Tôi đi một mình.",
    "hint": "Có thể thay: 二人 (hai người), 三人 (ba người)." }
]
```

### 5.2. `speaking_session`

| Cột | Ý nghĩa |
|---|---|
| `id`, `user_id`, `scenario_id` | |
| `swapped` | `TINYINT(1)`, 1 = học viên đóng vai AI (migration 20261112) |
| `status` | `IN_PROGRESS` → `COMPLETED` |
| `turns_data` | JSON mảng `TurnResult` (sắp theo `lineIndex`, mỗi dòng 1 bản ghi mới nhất) |
| `turn_count` | số phần tử `turns_data` |
| `overall_feedback` | nhận xét tổng từ Gemini |
| `input_tokens`, `output_tokens` | tổng token Gemini (kể cả lượt bị 422 INAPPROPRIATE) |
| `ended_at` | thời điểm kết thúc |

`turns_data` có cùng cấu trúc với ví dụ `TurnResult` ở mục 2.3.

## 6. Frontend

### 6.1. `frontend/api/speakingApi.ts`

| Hàm | HTTP | Tham số gửi đi |
|---|---|---|
| `getSpeakingScenarios(chapterId)` | `GET /student/chapters/{chapterId}/speaking-scenarios` | path |
| `startSpeakingSession(scenarioId, swapped = false)` | `POST /student/speaking-scenarios/{scenarioId}/sessions` | body `null`, `params: { swapped }` |
| `submitSpeakingTurn(sessionId, lineIndex, audio)` | `POST /student/speaking-sessions/{sessionId}/turns` | `FormData`: `lineIndex` = `String(lineIndex)`, `audio` = Blob WAV |
| `finishSpeakingSession(sessionId)` | `POST /student/speaking-sessions/{sessionId}/finish` | không body |
| `getSpeakingSession(sessionId)` | `GET /student/speaking-sessions/{sessionId}` | path |

Hàm tiện ích:
- `swapScenarioRoles(scenario)` — đổi `aiRole`↔`studentRole`, đảo `speaker` của từng dòng (khớp logic server).
- `scriptLineText(line)` — nối `segments[].text`.
- `scoreLevel(score)` — `≥ 85` good, `≥ 60` mid, còn lại low.
- `formatScore(score)` — số nguyên giữ nguyên, ngược lại 1 chữ số thập phân.

**Chế độ demo**: `VITE_SPEAKING_DEMO=true` → mọi hàm trên trả dữ liệu mẫu từ `speakingDemoData.ts`, không gọi API; trang hiện `DemoBanner`.

### 6.2. Route

| Route | Trang |
|---|---|
| `/speaking` | `SpeakingIndexPage` |
| `/courses/:courseId/chapters/:chapterId/speaking` | `SpeakingScenarioListPage` |
| `/courses/:courseId/chapters/:chapterId/speaking/:scenarioId` | `SpeakingSessionPage` (query `?role=swap` để đổi vai) |
| `/courses/:courseId/chapters/:chapterId/speaking/:scenarioId/result/:sessionId` | `SpeakingResultPage` |

`location.state.from` được chuyền qua các trang để nút "Quay lại" về đúng nơi đã vào (`/speaking` hoặc `/courses/{courseId}#chapter-{chapterId}`).

### 6.3. `SpeakingIndexPage`

- `useQuery(["courses"], getCourses)` → tab môn học; mặc định môn đầu tiên.
- `useQuery(["student-chapters", courseId], getStudentChapters)`.
- `useQueries` mỗi chương: `["speaking-scenarios", chapter.id]` → `getSpeakingScenarios(chapter.id)` (dùng chung cache với trang danh sách).
- Chỉ hiện chương có ≥ 1 tình huống; "đã luyện x/y" = số tình huống có `completedCount > 0`.
- Link: `/courses/{courseId}/chapters/{chapterId}/speaking`, `state: { from: "/speaking" }`.

### 6.4. `SpeakingScenarioListPage`

- Kiểm tra `courseId`, `chapterId` là số nguyên dương.
- `useQuery(["chapter-study", courseId, chapterId], getChapterStudy)` để lấy breadcrumb.
- `useQuery(["speaking-scenarios", chapterId], getSpeakingScenarios)`.
- Nút "Bắt đầu" → `navigate(".../speaking/{scenario.id}", { state: { from } })`.

### 6.5. `SpeakingSessionPage`

**Khởi tạo phiên**:
- `useQuery(["speaking-scenarios", chapterId])` → tìm tình huống theo `scenarioId`.
- `swapped = searchParams.get("role") === "swap"` → nếu đúng, `scenario = swapScenarioRoles(original)`.
- Tạo phiên bằng **query** (không dùng effect để React dev mount 2 lần không tạo 2 phiên):

  ```ts
  useQuery({
    queryKey: ["speaking-session-start", scenarioId, swapped],
    queryFn: () => startSpeakingSession(scenarioId, swapped),
    staleTime: Infinity, gcTime: 0, retry: false,
    refetchOnWindowFocus: false, refetchOnReconnect: false,
  })
  ```

  `gcTime: 0` → mỗi lần vào trang là một phiên mới. Bấm "Đổi vai" (chỉ hiện khi script có dòng AI) bật/tắt `?role=swap` → queryKey đổi → tạo phiên mới.

**Ghi âm (`useAudioRecorder`)**:
1. `navigator.mediaDevices.getUserMedia({ audio: true })` + `MediaRecorder` (thường ra webm/opus). Lỗi: `unsupported`, `denied`, `failed` → thông báo tiếng Việt tương ứng.
2. `stop()` → gộp chunk thành Blob → `toWav(blob)`:
   - `AudioContext.decodeAudioData` giải mã
   - `OfflineAudioContext(1 kênh, duration × 16000, 16000)` resample về 16 kHz mono
   - ghi header RIFF/WAVE 44 byte (PCM format 1, mono, 16000 Hz, byte rate 32000, block align 2, 16 bit) + mẫu Int16 little-endian
   - trả `Blob([...], { type: "audio/wav" })`

**Gửi câu nói**:
- `targetIndex` = dòng đang thử lại (`retryIndex`) ?? dòng bị giữ (`heldIndex`) ?? dòng học viên kế tiếp chưa có kết quả (`currentIndex`).
- Bấm mic lần 2 → `recorder.stop()` → `submit.mutate({ lineIndex: targetIndex, audio, retry })` → `submitSpeakingTurn(sessionId, lineIndex, audio)`.
- State `results: Record<lineIndex, TurnResult>`, `attempts: Record<lineIndex, number>`.

**Quy tắc hội thoại (chỉ ở FE)**:

| Quy tắc | Chi tiết |
|---|---|
| `MAX_ATTEMPTS = 3` | mỗi dòng gửi tối đa 3 lần (mỗi lần tốn 2 call Azure + 1 call Gemini) |
| Verdict giữ hội thoại | `HOLDING_VERDICTS = ["IMPOLITE", "OFF_TOPIC"]`: AI không đáp câu tiếp cho tới khi học viên nói lại đạt hoặc hết lượt |
| OFF_TOPIC | TTS đọc lại câu hỏi AI ngay trước; sai lần 2 → tự mở bản dịch + gợi ý |
| Câu đạt | TTS đọc câu AI kế tiếp (`script[lineIndex + 1]`) |
| Thử lại tự nguyện | chỉ dòng đã chấm gần nhất; không đọc lại câu AI kế tiếp |
| Lỗi 422 | hiện `error.response.data.message`; phải ghi âm lại (gửi lại bản cũ cho cùng kết quả) |

**Kết thúc**:
- Chưa nói câu nào → quay về danh sách, không gọi API.
- Ngược lại `finish.mutate()` → `finishSpeakingSession(sessionId)` → `onSuccess`:
  - `setQueryData(["speaking-session", result.id], result)`
  - `invalidateQueries(["speaking-scenarios"])` (cập nhật `completedCount`)
  - `navigate(".../speaking/{scenarioId}/result/{result.id}", { state })`

**TTS**: `useJapaneseSpeech` dùng giọng tiếng Nhật của trình duyệt (Web Speech API) đọc câu AI; thiết bị không có giọng ja-JP → hiện hướng dẫn cài giọng.

### 6.6. `SpeakingResultPage`

- `useQuery({ queryKey: ["speaking-session", sessionId], queryFn: getSpeakingSession, retry: false })` — dùng cache do `finish` đặt sẵn; tải lại trang thì gọi `GET`.
- Hiện điểm tổng (`pronScore`, `accuracy`, `fluency`, `completeness`), `overallFeedback` (3 dòng ✓ △ 💡), `weakWords` (bấm để nghe TTS).
- Nút "Luyện lại" → về trang phiên của tình huống (tạo phiên mới); nút về danh sách.

## 7. Cấu hình

| Key | Biến môi trường | Mặc định | Ý nghĩa |
|---|---|---|---|
| `app.speaking.azure.key` | `AZURE_SPEECH_KEY` | trống | key Azure Speech; trống → 503 khi gửi câu |
| `app.speaking.azure.region` | `AZURE_SPEECH_REGION` | trống | region Azure |
| `app.speaking.azure.language` | — | `ja-JP` | ngôn ngữ nhận dạng |
| `app.speaking.gemini.api-key` | `GEMINI_API_KEY` | trống | key Gemini; trống → `feedback = null` |
| `app.speaking.gemini.model` | `GEMINI_MODEL` | `gemini-3.1-flash-lite` (yml); code mặc định `gemini-3.8-flash` nếu yml thiếu | model nhận xét |
| `app.speaking.gemini.timeout-seconds` | `GEMINI_TIMEOUT_SECONDS` | 60 | timeout 1 request |

## 8. Ghi chú / điểm lệch hiện có

- Comment đầu `speakingApi.ts` ghi "The backend endpoints below do not exist yet" — đã lỗi thời, backend đã có đủ endpoint.
- Type `SpeakingVerdict` ở FE không có `INAPPROPRIATE`. Không gây lỗi vì server đổi verdict này thành 422 và không trả về.
- `max_turns` trong `speaking_scenario` chưa được service sử dụng.
- Điểm số và kết quả phiên không cộng xu / streak (khác AI Reading).
