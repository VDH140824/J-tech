# Đọc code từng dòng — Luyện nói AI (Frontend)

Tài liệu đi theo đường người dùng đi trong frontend React:
`speakingApi.ts` → `useAudioRecorder` → 4 trang (Index → Danh sách tình huống → **Phiên hội thoại** → Kết quả).

Mỗi phần có link tới file kèm số dòng, đoạn code chép nguyên văn, rồi giải thích theo số dòng (`L391` = dòng 391 của file đó). Logic được chép đầy đủ; JSX và CSS chỉ tóm tắt.

> Tài liệu tổng quan về tham số và response: [../speaking-flow.md](../speaking-flow.md). Phần backend: [speaking-backend.md](speaking-backend.md).
>
> Code chép theo trạng thái branch `An` ngày 01/12/2026. Đường dẫn trong tài liệu tính từ thư mục `frontend/`.

## Mục lục

1. [Route và lối vào](#1-route-và-lối-vào)
2. [`speakingApi.ts` — kiểu dữ liệu và hàm gọi API](#2-speakingapits--kiểu-dữ-liệu-và-hàm-gọi-api)
3. [`useAudioRecorder` — thu âm và chuyển sang WAV](#3-useaudiorecorder--thu-âm-và-chuyển-sang-wav)
4. [`SpeakingIndexPage` — chọn khóa học, chương](#4-speakingindexpage--chọn-khóa-học-chương)
5. [`SpeakingScenarioListPage` — danh sách tình huống](#5-speakingscenariolistpage--danh-sách-tình-huống)
6. [`SpeakingSessionPage` — hằng số và component nhỏ](#6-speakingsessionpage--hằng-số-và-component-nhỏ)
7. [`SpeakingSessionPage` — mở phiên](#7-speakingsessionpage--mở-phiên)
8. [`Conversation` — trạng thái hội thoại](#8-conversation--trạng-thái-hội-thoại)
9. [`Conversation` — gửi lượt, kết thúc, nút micro](#9-conversation--gửi-lượt-kết-thúc-nút-micro)
10. [`Conversation` — giao diện](#10-conversation--giao-diện)
11. [`SpeakingResultPage` — trang kết quả](#11-speakingresultpage--trang-kết-quả)
12. [Tóm tắt luồng một lượt nói](#12-tóm-tắt-luồng-một-lượt-nói)

---

## 1. Route và lối vào

File: [frontend/router/AppRouter.tsx:108](../../frontend/router/AppRouter.tsx:108)

```tsx
108              path="/speaking"
109              element={
110                <StudentProtectedRoute>
111                  <SpeakingIndexPage />
112                </StudentProtectedRoute>
113              }
114            />
115            <Route
116              path="/courses/:courseId/chapters/:chapterId/speaking"
117              element={<SpeakingScenarioListPage />}
118            />
119            <Route
120              path="/courses/:courseId/chapters/:chapterId/speaking/:scenarioId"
121              element={<SpeakingSessionPage />}
122            />
123            <Route
124              path="/courses/:courseId/chapters/:chapterId/speaking/:scenarioId/result/:sessionId"
125              element={<SpeakingResultPage />}
126            />
```

- **L108–114** `/speaking`: trang tổng hợp, bọc trong `StudentProtectedRoute` (chỉ học viên vào được).
- **L116–126**: ba trang còn lại nằm dưới chương học. Các tham số `:courseId`, `:chapterId`, `:scenarioId`, `:sessionId` được đọc bằng `useParams()`. Các route này không bọc `StudentProtectedRoute` riêng; backend vẫn chặn bằng `@PreAuthorize` (403).
- Trang phiên hội thoại có thêm query `?role=swap` để đổi vai (phần 7).

Hai lối vào:

- **Sidebar**: [MainSidebar.tsx:119](../../frontend/components/layout/MainSidebar.tsx:119) có mục "Luyện nói AI" → `/speaking`.
- **Trang khóa học**: [CoursePage.tsx:123](../../frontend/pages/home/CoursePage.tsx:123) gọi `getSpeakingScenarios(chapter.id)` cho mỗi chương để hiện trạng thái "Hoàn thành". Link dòng 231 dẫn tới `/courses/${courseId}/chapters/${chapter.id}/speaking`.

---

## 2. `speakingApi.ts` — kiểu dữ liệu và hàm gọi API

File: [frontend/api/speakingApi.ts](../../frontend/api/speakingApi.ts)

Mọi request đi qua `apiClient` (axios). `apiClient` tự gắn `Authorization: Bearer <token>`, tự làm mới token khi gặp 401, và xoá `Content-Type` khi body là `FormData` để trình duyệt tự đặt `multipart/form-data; boundary=…`. Chi tiết `apiClient`: xem [ai-reading-frontend.md](ai-reading-frontend.md) phần 2.

### 2.1 Chế độ demo

```ts
 3  /**
 4   * AI speaking practice.
 5   *
 6   * The backend endpoints below do not exist yet: this file is the contract the
 7   * frontend is built against. Setting VITE_SPEAKING_DEMO=true swaps every call
 8   * for the sample dialogue in pages/speaking/speakingDemoData.ts so the screens
 9   * can be viewed before the backend is ready.
10   */
11  export const SPEAKING_DEMO = import.meta.env.VITE_SPEAKING_DEMO === "true";
12
13  const loadDemo = () => import("../pages/speaking/speakingDemoData");
```

- **L6**: comment này **đã cũ**. Backend đã có đủ endpoint (xem [speaking-backend.md](speaking-backend.md) phần 1).
- **L11**: bật chế độ demo bằng biến môi trường `VITE_SPEAKING_DEMO=true` trong `.env`. Khi bật, mọi hàm bên dưới trả dữ liệu mẫu mà không gọi server.
- **L13**: `import()` động, nên file dữ liệu mẫu chỉ được tải khi thực sự cần và không nằm trong bundle chính.

### 2.2 Kiểu dữ liệu

```ts
15  export type SpeakingSpeaker = "AI" | "STUDENT";
16
17  /** A piece of one script line. `free` marks the yellow part the learner may replace. */
18  export interface SpeakingScriptSegment {
19    text: string;
20    free?: boolean;
21  }
22
23  export interface SpeakingScriptLine {
24    speaker: SpeakingSpeaker;
25    segments: SpeakingScriptSegment[];
26    translation: string;
27    /** Replacement ideas for the free parts of a learner line. */
28    hint?: string;
29  }
```

- **L18–21**: khớp với `ScriptSegment` của backend. `free?: boolean` là tuỳ chọn vì backend trả `null` hoặc bỏ trống. Mảnh `free` được tô vàng.
- **L23–29**: khớp với `ScriptLine`. Getter `text()`/`fixedText()` của Java không có ở đây, nên frontend có hàm `scriptLineText` riêng (L162).

```ts
31  export interface SpeakingScenario {
32    id: number;
33    chapterId: number;
34    title: string;
35    situation: string;
36    aiRole: string;
37    studentRole: string;
38    /** The full textbook dialogue (speaking_scenario.sample_script). */
39    script: SpeakingScriptLine[];
40    /** How many sessions the current learner has completed for this scenario. */
41    completedCount: number;
42  }
43
44  export interface SpeakingWordScore {
45    text: string;
46    accuracy: number;
47    /** True when the word was spoken inside a free (yellow) part. */
48    free?: boolean;
49  }
50
51  export type SpeakingVerdict = "FOLLOWS_SCRIPT" | "FITS_SITUATION" | "UNNATURAL" | "OFF_TOPIC" | "IMPOLITE";
```

- **L31–42**: response của `GET /student/chapters/{id}/speaking-scenarios`.
- **L44–49**: điểm từng từ.
- **L51**: 5 mức `verdict`. Thiếu `INAPPROPRIATE` là **đúng**, vì backend không bao giờ trả mức này trong `TurnResult`; nó ném lỗi 422.

```ts
53  /** One concrete correction for a word the learner said. */
54  export interface SpeakingTip {
55    word: string;
56    issue: string;
57    fix: string;
58  }
59
60  /** The language model's review of one learner sentence. */
61  export interface SpeakingTurnFeedback {
62    verdict: SpeakingVerdict;
63    comment: string;
64    /** A better Japanese sentence; null when the learner's sentence is already right. Missing on older results. */
65    suggestion?: string | null;
66    /** Missing on older results. */
67    tips?: SpeakingTip[] | null;
68  }
69
70  export interface SpeakingTurnResult {
71    lineIndex: number;
72    recognizedText: string;
73    words: SpeakingWordScore[];
74    accuracy: number;
75    fluency: number;
76    completeness: number;
77    pronScore: number;
78    /** Null while the language model is not connected or could not answer. */
79    feedback: SpeakingTurnFeedback | null;
80  }
81
82  export interface SpeakingSessionResult {
83    id: number;
84    scenarioId: number;
85    scenarioTitle: string;
86    turnCount: number;
87    pronScore: number;
88    accuracy: number;
89    fluency: number;
90    completeness: number;
91    overallFeedback: string | null;
92    /** Words worth practising again, weakest first. */
93    weakWords: SpeakingWordScore[];
94  }
```

- **L64–67**: `suggestion` và `tips` là tuỳ chọn, vì các lượt lưu trong DB trước khi backend thêm hai trường này không có chúng.
- **L70–80**: response của `POST …/turns`. `feedback = null` khi Gemini không trả lời.
- **L82–94**: response của `POST …/finish` và `GET …/{sessionId}`.

### 2.3 Các hàm gọi API

```ts
 96  export async function getSpeakingScenarios(chapterId: number): Promise<SpeakingScenario[]> {
 97    if (SPEAKING_DEMO) return (await loadDemo()).demoScenarios(chapterId);
 98    return (
 99      await apiClient.get<SpeakingScenario[]>(`/student/chapters/${chapterId}/speaking-scenarios`)
100    ).data;
101  }
102
103  /** `swapped` lets the learner play the AI role; the server keeps that choice for the whole session. */
104  export async function startSpeakingSession(
105    scenarioId: number,
106    swapped = false,
107  ): Promise<{ id: number }> {
108    if (SPEAKING_DEMO) return (await loadDemo()).demoStartSession(scenarioId);
109    return (
110      await apiClient.post<{ id: number }>(
111        `/student/speaking-scenarios/${scenarioId}/sessions`,
112        null,
113        { params: { swapped } },
114      )
115    ).data;
116  }
```

- **L96–101**: `GET /student/chapters/{chapterId}/speaking-scenarios`. `chapterId` nằm trong đường dẫn.
- **L104–116**: `POST /student/speaking-scenarios/{scenarioId}/sessions?swapped=false`.
  - **L112** `null`: request không có body.
  - **L113** `params`: axios tự biến thành query string `?swapped=true|false`, khớp `@RequestParam boolean swapped` ở backend.

```ts
122  export function swapScenarioRoles(scenario: SpeakingScenario): SpeakingScenario {
123    return {
124      ...scenario,
125      aiRole: scenario.studentRole,
126      studentRole: scenario.aiRole,
127      script: scenario.script.map((line) => ({
128        ...line,
129        speaker: line.speaker === "AI" ? "STUDENT" : "AI",
130      })),
131    };
132  }
```

- **L122–132**: bản sao **phía frontend** của `swapSpeakers` + đổi `aiRole/studentRole` ở backend (`SpeakingService` L209–225). Hai phía phải đổi giống hệt nhau, vì `lineIndex` frontend gửi lên phải trỏ đúng dòng mà backend coi là lượt `STUDENT`.

```ts
135  export async function submitSpeakingTurn(
136    sessionId: number,
137    lineIndex: number,
138    audio: Blob,
139  ): Promise<SpeakingTurnResult> {
140    if (SPEAKING_DEMO) return (await loadDemo()).demoSubmitTurn(sessionId, lineIndex);
141    const form = new FormData();
142    form.append("lineIndex", String(lineIndex));
143    form.append("audio", audio);
144    return (
145      await apiClient.post<SpeakingTurnResult>(`/student/speaking-sessions/${sessionId}/turns`, form)
146    ).data;
147  }
```

- **L141–143**: tạo body `multipart/form-data` gồm 2 phần:
  - `lineIndex`: phải là chuỗi, vì `FormData` chỉ nhận chuỗi hoặc Blob. Spring tự đổi lại thành `int`.
  - `audio`: Blob WAV từ `useAudioRecorder`. Tên phần (`"audio"`) phải khớp `@RequestParam MultipartFile audio`.
- **L145**: `POST /student/speaking-sessions/{sessionId}/turns`.

```ts
149  export async function finishSpeakingSession(sessionId: number): Promise<SpeakingSessionResult> {
150    if (SPEAKING_DEMO) return (await loadDemo()).demoFinishSession(sessionId);
151    return (
152      await apiClient.post<SpeakingSessionResult>(`/student/speaking-sessions/${sessionId}/finish`)
153    ).data;
154  }
155
156  export async function getSpeakingSession(sessionId: number): Promise<SpeakingSessionResult> {
157    if (SPEAKING_DEMO) return (await loadDemo()).demoGetSession(sessionId);
158    return (await apiClient.get<SpeakingSessionResult>(`/student/speaking-sessions/${sessionId}`))
159      .data;
160  }
```

- **L149–154**: `POST …/finish`, không có body.
- **L156–160**: `GET …/{sessionId}`, dùng ở trang kết quả.

### 2.4 Hàm tiện ích

```ts
162  export function scriptLineText(line: SpeakingScriptLine): string {
163    return line.segments.map((segment) => segment.text).join("");
164  }
165
166  /** Colour band for a 0-100 pronunciation score. */
167  export function scoreLevel(score: number): "good" | "mid" | "low" {
168    if (score >= 85) return "good";
169    return score >= 60 ? "mid" : "low";
170  }
171
172  export function formatScore(score: number): string {
173    return Number.isInteger(score) ? String(score) : score.toFixed(1);
174  }
```

- **L162–164**: nối các mảnh thành câu đầy đủ (giống `text()` bên Java). Dùng để đọc câu bằng giọng máy.
- **L167–170**: phân màu theo điểm: ≥ 85 xanh (`good`), ≥ 60 vàng (`mid`), còn lại đỏ (`low`). Ngưỡng 85 trùng `WEAK_WORD_SCORE` của backend.
- **L172–174**: `87` → `"87"`, `87.25` → `"87.3"`.

---

## 3. `useAudioRecorder` — thu âm và chuyển sang WAV

File: [frontend/hooks/useAudioRecorder.ts](../../frontend/hooks/useAudioRecorder.ts)

Trình duyệt thu âm ra webm/opus, còn Azure chỉ nhận WAV PCM 16 kHz mono 16-bit. Hook này lo cả hai việc.

### 3.1 `toWav` — chuyển định dạng

```ts
 3  export type RecorderError = "unsupported" | "denied" | "failed";
 4
 5  const WAV_SAMPLE_RATE = 16000;
...
11  async function toWav(recording: Blob): Promise<Blob> {
12    const context = new AudioContext();
13    let decoded: AudioBuffer;
14    try {
15      decoded = await context.decodeAudioData(await recording.arrayBuffer());
16    } finally {
17      void context.close();
18    }
19    const length = Math.max(1, Math.ceil(decoded.duration * WAV_SAMPLE_RATE));
20    const offline = new OfflineAudioContext(1, length, WAV_SAMPLE_RATE);
21    const source = offline.createBufferSource();
22    source.buffer = decoded;
23    source.connect(offline.destination);
24    source.start();
25    const samples = (await offline.startRendering()).getChannelData(0);
```

- **L3**: 3 loại lỗi: trình duyệt không hỗ trợ, người dùng chặn micro, hoặc lỗi khác.
- **L12–18**: giải mã file webm thành dữ liệu âm thanh thô (`AudioBuffer`) bằng Web Audio API, rồi đóng `AudioContext` ngay để giải phóng tài nguyên, kể cả khi giải mã lỗi (`finally`).
- **L19**: số mẫu cần có = thời lượng (giây) × 16000. Tối thiểu 1 mẫu.
- **L20**: `OfflineAudioContext(1 kênh, length mẫu, 16000 Hz)`: "phát" âm thanh vào bộ nhớ thay vì ra loa.
- **L21–24**: nối âm thanh gốc vào context đó. Trình duyệt tự **resample** về 16 kHz và **trộn thành mono**.
- **L25**: lấy mảng mẫu `Float32` (giá trị từ −1 đến 1) của kênh duy nhất.

```ts
27    const view = new DataView(new ArrayBuffer(44 + samples.length * 2));
28    const ascii = (offset: number, text: string) =>
29      [...text].forEach((char, index) => view.setUint8(offset + index, char.charCodeAt(0)));
30    ascii(0, "RIFF");
31    view.setUint32(4, 36 + samples.length * 2, true);
32    ascii(8, "WAVE");
33    ascii(12, "fmt ");
34    view.setUint32(16, 16, true); // PCM header size
35    view.setUint16(20, 1, true); // PCM format
36    view.setUint16(22, 1, true); // mono
37    view.setUint32(24, WAV_SAMPLE_RATE, true);
38    view.setUint32(28, WAV_SAMPLE_RATE * 2, true); // byte rate
39    view.setUint16(32, 2, true); // block align
40    view.setUint16(34, 16, true); // bits per sample
41    ascii(36, "data");
42    view.setUint32(40, samples.length * 2, true);
43    samples.forEach((sample, index) => {
44      const clamped = Math.max(-1, Math.min(1, sample));
45      view.setInt16(44 + index * 2, clamped < 0 ? clamped * 0x8000 : clamped * 0x7fff, true);
46    });
47    return new Blob([view], { type: "audio/wav" });
48  }
```

- **L27**: bộ đệm = 44 byte header WAV + 2 byte cho mỗi mẫu (16-bit).
- **L28–29**: hàm phụ ghi chuỗi ASCII vào vị trí `offset`.
- **L30–42**: ghi **header WAV chuẩn** (44 byte). `true` ở cuối mỗi lệnh nghĩa là little-endian, đúng định dạng WAV.

  | Offset | Giá trị | Ý nghĩa |
  |---|---|---|
  | 0 | `RIFF` | Định danh file |
  | 4 | 36 + dữ liệu | Kích thước file trừ 8 byte |
  | 8 / 12 | `WAVE` / `fmt ` | Loại file / bắt đầu khối định dạng |
  | 16 | 16 | Kích thước khối `fmt` |
  | 20 | 1 | PCM không nén |
  | 22 | 1 | Mono |
  | 24 | 16000 | Tần số lấy mẫu |
  | 28 | 32000 | Byte/giây = 16000 × 2 |
  | 32 | 2 | Byte mỗi khung |
  | 34 | 16 | Bit mỗi mẫu |
  | 36 / 40 | `data` / kích thước | Bắt đầu dữ liệu âm thanh |

- **L43–46**: đổi mỗi mẫu `Float32` (−1…1) thành số nguyên 16-bit (−32768…32767). Giá trị âm nhân `0x8000`, giá trị dương nhân `0x7fff`, để không bị tràn số. `clamped` cắt các giá trị vượt ngưỡng.
- **L47**: trả Blob `audio/wav`, khớp header `Content-Type: audio/wav; codecs=audio/pcm; samplerate=16000` mà backend gửi Azure.

### 3.2 Hook `useAudioRecorder`

```ts
51  export function useAudioRecorder() {
52    const [recording, setRecording] = useState(false);
53    const [seconds, setSeconds] = useState(0);
54    const [error, setError] = useState<RecorderError | null>(null);
55    const recorderRef = useRef<MediaRecorder | null>(null);
56    const chunksRef = useRef<Blob[]>([]);
57    const timerRef = useRef<number>();
58
59    // Stops the timer and hands the microphone back so the browser's recording indicator goes away.
60    const release = useCallback(() => {
61      window.clearInterval(timerRef.current);
62      recorderRef.current?.stream.getTracks().forEach((track) => track.stop());
63      recorderRef.current = null;
64    }, []);
65
66    useEffect(() => release, [release]);
```

- **L52–54**: state hiển thị ra giao diện: đang thu hay không, số giây đã thu, lỗi.
- **L55–57**: `useRef` cho những thứ không cần render lại: đối tượng `MediaRecorder`, các mảnh dữ liệu thu được, id của bộ đếm giờ.
- **L60–64** `release`: dừng đồng hồ và tắt micro (`track.stop()`), để biểu tượng "đang ghi âm" của trình duyệt biến mất.
- **L66**: khi component bị gỡ (người dùng rời trang), tự gọi `release`.

```ts
68    const start = useCallback(async () => {
69      setError(null);
70      if (!navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === "undefined") {
71        setError("unsupported");
72        return;
73      }
74      try {
75        const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
76        const recorder = new MediaRecorder(stream);
77        chunksRef.current = [];
78        recorder.ondataavailable = (event) => {
79          if (event.data.size) chunksRef.current.push(event.data);
80        };
81        recorder.start();
82        recorderRef.current = recorder;
83        setSeconds(0);
84        setRecording(true);
85        timerRef.current = window.setInterval(() => setSeconds((value) => value + 1), 1000);
86      } catch (cause) {
87        const denied =
88          cause instanceof DOMException &&
89          (cause.name === "NotAllowedError" || cause.name === "SecurityError");
90        setError(denied ? "denied" : "failed");
91      }
92    }, []);
```

- **L70–73**: trình duyệt cũ, hoặc trang không chạy qua HTTPS/localhost, thì không có `getUserMedia`.
- **L75**: xin quyền micro. Lần đầu trình duyệt hiện hộp thoại hỏi người dùng.
- **L76–80**: tạo `MediaRecorder` và gom từng mảnh dữ liệu vào `chunksRef`.
- **L81–85**: bắt đầu thu, đặt đồng hồ về 0, rồi mỗi giây cộng thêm 1.
- **L86–90**: người dùng bấm "Chặn" sẽ ra `NotAllowedError` → `"denied"`. Lỗi khác (không có micro…) → `"failed"`.

```ts
 95    const stop = useCallback(
 96      () =>
 97        new Promise<Blob | null>((resolve) => {
 98          const recorder = recorderRef.current;
 99          if (!recorder) {
100            resolve(null);
101            return;
102          }
103          recorder.onstop = async () => {
104            const recorded = new Blob(chunksRef.current, { type: recorder.mimeType });
105            release();
106            setRecording(false);
107            const audio = recorded.size ? await toWav(recorded).catch(() => null) : null;
108            if (!audio) setError("failed");
109            resolve(audio);
110          };
111          recorder.stop();
112        }),
113      [release],
114    );
115
116    return { recording, seconds, error, start, stop };
```

- **L97**: `stop()` trả một Promise. `MediaRecorder` dừng **bất đồng bộ** (qua sự kiện `onstop`), nên phải bọc lại để phía gọi có thể `await`.
- **L99–102**: không đang thu thì trả `null`.
- **L103–110**: khi recorder dừng hẳn:
  - Ghép các mảnh thành một Blob webm (L104).
  - Tắt micro và đồng hồ (L105–106).
  - Chuyển sang WAV; lỗi thì ra `null` (L107).
  - Không có âm thanh thì báo `"failed"` (L108).
  - Trả Blob WAV cho phía gọi (L109).
- **L116**: API của hook: `recording`, `seconds`, `error`, `start()`, `stop()`.

---

## 4. `SpeakingIndexPage` — chọn khóa học, chương

File: [frontend/pages/speaking/SpeakingIndexPage.tsx](../../frontend/pages/speaking/SpeakingIndexPage.tsx)

```tsx
11  export function SpeakingIndexPage() {
12    const courses = useQuery({ queryKey: ["courses"], queryFn: getCourses });
13    const [tab, setTab] = useState<number>();
14    const courseId = tab ?? courses.data?.[0]?.id;
15    const chapters = useQuery({
16      queryKey: ["student-chapters", courseId],
17      queryFn: ({ signal }) => getStudentChapters(courseId!, signal),
18      enabled: courseId !== undefined,
19    });
20    const chapterList = chapters.data?.chapters ?? [];
21    // Cùng query key với trang khóa học nên dùng chung cache.
22    const scenarioQueries = useQueries({
23      queries: chapterList.map((chapter) => ({
24        queryKey: ["speaking-scenarios", chapter.id],
25        queryFn: () => getSpeakingScenarios(chapter.id),
26      })),
27    });
28    const rows = chapterList
29      .map((chapter, i) => ({ chapter, scenarios: scenarioQueries[i]?.data ?? [] }))
30      .filter((row) => row.scenarios.length > 0);
31    const loading =
32      courses.isLoading || chapters.isLoading || scenarioQueries.some((q) => q.isLoading);
33    const failed = courses.isError || chapters.isError;
```

- **L12**: tải danh sách khóa học.
- **L13–14**: tab đang chọn. Chưa chọn thì lấy khóa học đầu tiên.
- **L15–19**: tải các chương của khóa học. `enabled` chờ đến khi có `courseId`. `signal` cho phép huỷ request cũ khi đổi tab.
- **L22–27** `useQueries`: gọi `getSpeakingScenarios` **song song** cho mọi chương. Key `["speaking-scenarios", chapterId]` trùng với `CoursePage` và trang danh sách, nên dữ liệu được dùng chung cache.
- **L28–30**: chỉ giữ chương có ít nhất một tình huống.
- **L31–33**: đang tải nếu bất kỳ query nào đang tải. Chỉ báo lỗi khi lỗi ở khóa học hoặc chương; lỗi tình huống của một chương thì chương đó bị ẩn.

**JSX (L35–115), tóm tắt:**

- Hàng tab khóa học; bấm tab gọi `setTab(course.id)`.
- Mỗi chương là một thẻ hiện "N tình huống · đã luyện X/N". X đếm số tình huống có `completedCount > 0` (L89).
- Link "Vào luyện nói →" tới `/courses/${courseId}/chapters/${chapter.id}/speaking` kèm `state={{ from: "/speaking" }}` (L102), để trang sau biết quay về đâu.

---

## 5. `SpeakingScenarioListPage` — danh sách tình huống

File: [frontend/pages/speaking/SpeakingScenarioListPage.tsx](../../frontend/pages/speaking/SpeakingScenarioListPage.tsx)

```tsx
44  export function SpeakingScenarioListPage() {
45    const { courseId, chapterId } = useParams();
46    const navigate = useNavigate();
47    const valid = [courseId, chapterId].every(
48      (value) => Number.isSafeInteger(Number(value)) && Number(value) > 0,
49    );
50    const chapter = useQuery({
51      queryKey: ["chapter-study", Number(courseId), Number(chapterId)],
52      queryFn: () => getChapterStudy(Number(courseId), Number(chapterId)),
53      enabled: valid,
54    });
55    const scenarios = useQuery({
56      queryKey: ["speaking-scenarios", Number(chapterId)],
57      queryFn: () => getSpeakingScenarios(Number(chapterId)),
58      enabled: valid,
59    });
60    const chapterPath = `/courses/${courseId}/chapters/${chapterId}`;
61    // Quay về đúng trang người dùng đã vào (trang Luyện nói hoặc chương trong khóa học);
62    // mở trực tiếp bằng link thì mặc định về chương trong trang khóa học.
63    const { state } = useLocation();
64    const from: string =
65      typeof state?.from === "string" ? state.from : `/courses/${courseId}#chapter-${chapterId}`;
66    const backLabel = from === "/speaking" ? "Quay lại luyện nói" : "Quay lại chương";
67    const back = () => navigate(from);
```

- **L47–49**: kiểm tra tham số URL là số nguyên dương. URL kiểu `/courses/abc/...` thì không gọi API.
- **L50–54**: tải thông tin chương, chỉ để hiện breadcrumb "Khóa / Chương N / Luyện nói".
- **L55–59**: tải tình huống của chương (cùng cache với trang Index).
- **L63–67**: quay lại đúng nơi người dùng đã đến: `/speaking` nếu đi từ trang Index, ngược lại về trang khóa học, cuộn tới chương (`#chapter-N`).

```tsx
148              {scenarios.data.map((scenario) => (
149                <ScenarioCard
150                  key={scenario.id}
151                  scenario={scenario}
152                  onStart={() => navigate(`${chapterPath}/speaking/${scenario.id}`, { state: { from } })}
153                />
154              ))}
```

- **L152**: bấm "Bắt đầu →" sẽ chuyển tới trang phiên hội thoại và **chuyển tiếp** `from`, để các trang sau vẫn quay về đúng chỗ.

**Phần còn lại, tóm tắt:**

- **L9–42** `ScenarioCard`: thẻ gồm tên, tình huống, và hai vai `roleKanji(aiRole) ↔ roleKanji(studentRole)` (phần 6).
- **L69–104**: các trạng thái: URL sai, đang tải, lỗi (có nút "Thử lại" gọi lại cả hai query).
- **L133** `<DemoBanner />`: chỉ hiện khi bật chế độ demo.

---

## 6. `SpeakingSessionPage` — hằng số và component nhỏ

File: [frontend/pages/speaking/SpeakingSessionPage.tsx](../../frontend/pages/speaking/SpeakingSessionPage.tsx)

### 6.1 Xử lý lỗi 422 và thông báo

```tsx
30  function rejection(error: unknown): string | null {
31    if (!axios.isAxiosError(error) || error.response?.status !== 422) return null;
32    const message = error.response.data?.message;
33    return typeof message === "string" && message ? message : null;
34  }
```

- **L30–34**: lấy thông báo lỗi của backend khi bị **422**: không nghe rõ, hoặc câu thô tục (`INAPPROPRIATE`). Lỗi khác trả `null`. Lý do tách riêng (comment L26–29): gửi lại **cùng bản ghi** sẽ ra cùng kết quả, nên với 422 giao diện không hiện nút "Gửi lại"; học viên phải ghi âm lại.

```tsx
39  const RECORDER_MESSAGES: Record<RecorderError, string> = {
40    unsupported: "Trình duyệt này không hỗ trợ thu âm. Hãy dùng Chrome hoặc Edge bản mới.",
41    denied: "Trình duyệt đang chặn micro. Hãy cho phép dùng micro ở thanh địa chỉ rồi nhấn nói lại.",
42    failed: "Không thu được âm thanh. Kiểm tra micro rồi nhấn nói lại.",
43  };
44
45  const VERDICTS: Record<SpeakingVerdict, { label: string; tone: string }> = {
46    FOLLOWS_SCRIPT: { label: "✓ Đúng theo bài", tone: "" },
47    FITS_SITUATION: { label: "✓ Hợp tình huống", tone: "" },
48    UNNATURAL: { label: "△ Chưa tự nhiên", tone: " warn" },
49    OFF_TOPIC: { label: "↺ Chưa đúng ý câu hỏi", tone: " warn" },
50    IMPOLITE: { label: "✕ Thiếu lịch sự", tone: " rude" },
51  };
52
53  /** Verdicts that hold the conversation until the learner says the line again. */
54  const HOLDING_VERDICTS: SpeakingVerdict[] = ["IMPOLITE", "OFF_TOPIC"];
55  const holds = (verdict?: SpeakingVerdict) => !!verdict && HOLDING_VERDICTS.includes(verdict);
```

- **L39–43**: thông báo tiếng Việt cho 3 loại lỗi micro.
- **L45–51**: nhãn và lớp màu CSS cho từng `verdict`. `tone` có dấu cách ở đầu để nối thẳng vào `className`.
- **L54–55**: `IMPOLITE` và `OFF_TOPIC` là hai mức **giữ hội thoại lại**: AI không đáp tiếp cho tới khi học viên nói lại đạt yêu cầu (phần 8).

### 6.2 Component dùng chung

```tsx
74  export function roleKanji(role: string) {
75    const japanese = role.match(/[぀-ヿ㐀-鿿々]+/g)?.join("");
76    return japanese || role;
77  }
```

- **L75**: lấy phần tiếng Nhật trong tên vai, gồm hiragana, katakana (`぀-ヿ`), chữ Hán (`㐀-鿿`) và `々`. Ví dụ `"nhân viên 店員"` → `"店員"`.
- **L76**: không có chữ Nhật thì giữ nguyên tên.

```tsx
80  export function ScriptText({ line }: { line: SpeakingScriptLine }) {
...
83        {line.segments.map((segment, index) =>
84          segment.free ? (
85            <span
86              key={index}
87              className="speaking-slot"
88            >
89              {segment.text}
90            </span>
91          ) : (
92            <Fragment key={index}>{segment.text}</Fragment>
```

- **L80–97**: in một dòng kịch bản. Mảnh `free` bọc trong `.speaking-slot` (tô vàng); mảnh thường in thẳng.

```tsx
 99  export function WordScores({ words }: { words: SpeakingWordScore[] }) {
...
105            className={`speaking-w ${scoreLevel(word.accuracy)}${word.free ? " free" : ""}`}
...
107            <em>{Math.round(word.accuracy)}</em>
108            <span>{word.text}</span>
```

- **L99–113**: mỗi từ học viên nói là một ô, gồm điểm (trên) và từ (dưới). Màu theo `scoreLevel`; thêm lớp `free` nếu là từ tự thay.

### 6.3 `useJapaneseSpeech` — đọc câu bằng giọng máy

```tsx
116  export function useJapaneseSpeech() {
117    const [voiceMissing, setVoiceMissing] = useState(false);
118
119    useEffect(() => {
120      if (!("speechSynthesis" in window)) return;
121      // Browsers load voices lazily; asking once makes them ready for the first click.
122      window.speechSynthesis.getVoices();
123      return () => window.speechSynthesis.cancel();
124    }, []);
125
126    const cancel = useCallback(() => {
127      if ("speechSynthesis" in window) window.speechSynthesis.cancel();
128    }, []);
129
130    /** `reportMissing` is off for automatic playback so it never raises an error unprompted. */
131    const speak = useCallback((text: string, reportMissing = true) => {
132      const supported = "speechSynthesis" in window && "SpeechSynthesisUtterance" in window;
133      const voices = supported
134        ? window.speechSynthesis.getVoices().filter((voice) => /^ja(?:[-_]|$)/i.test(voice.lang))
135        : [];
136      if (!voices.length) {
137        if (reportMissing) setVoiceMissing(true);
138        return;
139      }
140      setVoiceMissing(false);
141      const utterance = new SpeechSynthesisUtterance(text);
142      utterance.lang = "ja-JP";
143      utterance.voice = voices.find((voice) => voice.localService) ?? voices[0];
144      window.speechSynthesis.cancel();
145      window.speechSynthesis.speak(utterance);
146    }, []);
147
148    return { speak, cancel, voiceMissing };
149  }
```

- Câu của AI được đọc bằng **Web Speech API** có sẵn trong trình duyệt, không gọi server.
- **L122**: gọi `getVoices()` một lần ngay khi mở trang, vì trình duyệt tải danh sách giọng chậm.
- **L123**: rời trang thì dừng đọc.
- **L134**: chỉ lấy giọng tiếng Nhật (`ja`, `ja-JP`, `ja_JP`…).
- **L136–139**: máy không có giọng Nhật thì bật cờ `voiceMissing` để hiện hướng dẫn cài. Khi AI tự đọc câu trả lời, `reportMissing = false` nên không hiện lỗi bất ngờ.
- **L143**: ưu tiên giọng cài trên máy (`localService`), vì chạy offline và nhanh hơn.
- **L144–145**: dừng câu đang đọc, rồi đọc câu mới.

### 6.4 `RevealRow`, `TurnScores`, `TurnFeedback`

```tsx
194    const shown = items.filter((item) => item.text);
195    const [open, setOpen] = useState<Record<number, boolean>>(() =>
196      openAll ? Object.fromEntries(shown.map((_, index) => [index, true])) : {},
197    );
```

- **L182–231** `RevealRow`: hàng nút nhỏ "Dịch" / "💡 Gợi ý". Bấm nút nào thì hiện nội dung của nút đó.
  - **L194**: bỏ mục không có nội dung (ví dụ dòng không có `hint`).
  - **L195–197**: `openAll = true` thì mở sẵn mọi mục. Dùng khi học viên trả lời lạc đề lần thứ 2 (phần 8).

```tsx
254  function TurnFeedback({ feedback }: { feedback: SpeakingTurnFeedback | null }) {
255    // Without a review the pronunciation scores above already say enough.
256    if (!feedback) return null;
257    const verdict = VERDICTS[feedback.verdict];
258    const hasDetail = Boolean(feedback.comment) || !!feedback.tips?.length;
```

- **L233–252** `TurnScores`: 3 ô điểm "Tổng / Chính xác / Trôi chảy". `completeness` không hiện ở đây, chỉ hiện ở trang kết quả.
- **L254–288** `TurnFeedback`:
  - Không có nhận xét (Gemini lỗi) thì không hiện gì.
  - Có nhận xét: hiện nhãn `verdict` và `suggestion` (✍️ câu nên nói).
  - `comment` và `tips` nằm trong `<details>` "Chi tiết", gập sẵn.

---

## 7. `SpeakingSessionPage` — mở phiên

```tsx
782  export function SpeakingSessionPage() {
783    const { courseId, chapterId, scenarioId } = useParams();
784    const navigate = useNavigate();
785    const { state } = useLocation();
786    const valid = [courseId, chapterId, scenarioId].every(
787      (value) => Number.isSafeInteger(Number(value)) && Number(value) > 0,
788    );
789    const listPath = `/courses/${courseId}/chapters/${chapterId}/speaking`;
790    const scenarios = useQuery({
791      queryKey: ["speaking-scenarios", Number(chapterId)],
792      queryFn: () => getSpeakingScenarios(Number(chapterId)),
793      enabled: valid,
794    });
795    const [params] = useSearchParams();
796    const swapped = params.get("role") === "swap";
797    const original = scenarios.data?.find((item) => item.id === Number(scenarioId));
798    // The swapped view matches the script the server validates a swapped session against.
799    const scenario = original && swapped ? swapScenarioRoles(original) : original;
```

- **L790–794**: không có API lấy riêng một tình huống, nên trang tải cả danh sách của chương (thường đã có sẵn trong cache) rồi tìm theo id (L797).
- **L795–796**: `?role=swap` trên URL nghĩa là đổi vai.
- **L799**: đổi vai thì dùng bản kịch bản đã đổi (`swapScenarioRoles`, phần 2.3), giống hệt bản backend dùng để kiểm tra.

```tsx
800    // Opening the page starts one session. A query (not an effect) keeps React's
801    // development double-mount from creating two, and gcTime 0 makes every visit a new session.
802    const session = useQuery({
803      queryKey: ["speaking-session-start", Number(scenarioId), swapped],
804      queryFn: () => startSpeakingSession(Number(scenarioId), swapped),
805      enabled: Boolean(scenario),
806      staleTime: Infinity,
807      gcTime: 0,
808      retry: false,
809      refetchOnWindowFocus: false,
810      refetchOnReconnect: false,
811    });
```

Mở phiên bằng `useQuery` chứ không phải `useEffect` + `useMutation`. Đây là một mẹo:

- **L803**: key có `swapped`, nên đổi vai sẽ tạo **phiên mới** (`POST` lần nữa với `swapped=true`).
- **L805**: chỉ mở phiên khi tìm thấy tình huống.
- **L806** `staleTime: Infinity`: không bao giờ tự gọi lại khi đang ở trang.
- **L807** `gcTime: 0`: rời trang là xoá cache ngay, nên lần sau vào lại sẽ mở phiên mới.
- **L808–810**: không tự thử lại khi lỗi, khi quay lại tab, hay khi có mạng lại. Mỗi lần gọi là một dòng `INSERT` trong DB.
- Ở chế độ dev, React (StrictMode) mount component hai lần. Với `useEffect`, việc này sẽ tạo 2 phiên; `useQuery` gộp hai lần gọi trùng key thành một request.

```tsx
859    else
860      content = (
861        <Conversation
862          key={session.data.id}
863          scenario={scenario}
864          sessionId={session.data.id}
865          listPath={listPath}
866        />
867      );
```

- **L822–858**: các trạng thái: URL sai, "Đang chuẩn bị phiên…", lỗi (có nút "Thử lại"), tình huống không tồn tại.
- **L862** `key={session.data.id}`: phiên mới (ví dụ sau khi đổi vai) thì React **dựng lại `Conversation` từ đầu**, xoá sạch mọi state của phiên cũ.

---

## 8. `Conversation` — trạng thái hội thoại

Component chính của trang. Mọi giá trị dưới đây được **tính lại** ở mỗi lần render từ 3 state gốc: `results`, `attempts` và `retryIndex`.

```tsx
340  const MAX_ATTEMPTS = 3;
341
342  function Conversation({ scenario, sessionId, listPath }: ConversationProps) {
343    const navigate = useNavigate();
344    const { state } = useLocation();
345    const queryClient = useQueryClient();
346    const recorder = useAudioRecorder();
347    const speech = useJapaneseSpeech();
348    const [results, setResults] = useState<Record<number, SpeakingTurnResult>>({});
349    const logEndRef = useRef<HTMLDivElement>(null);
350    const [params, setParams] = useSearchParams();
```

- **L340**: mỗi dòng được gửi tối đa 3 lần. Mỗi lần gửi tốn 2 lần gọi Azure và 1 lần gọi Gemini ở server.
- **L348** `results`: kết quả đã chấm, theo `lineIndex`, ví dụ `{ 1: TurnResult, 3: TurnResult }`.
- **L349**: phần tử cuối khung chat, dùng để tự cuộn xuống.

```tsx
352    const { script } = scenario;
353    // Swapping is meaningful only when the AI has lines the learner could take over.
354    const canSwap = script.some((line) => line.speaker === "AI");
355    // Toggling ?role=swap starts a fresh session with the roles reversed.
356    const swapRole = () => {
357      const next = new URLSearchParams(params);
358      if (next.get("role") === "swap") next.delete("role");
359      else next.set("role", "swap");
360      setParams(next, { replace: true });
361    };
```

- **L354**: chỉ hiện nút đổi vai khi kịch bản có dòng của AI.
- **L356–361**: bật/tắt `?role=swap` trên URL. `replace: true` không thêm mục mới vào lịch sử trình duyệt. URL đổi → `swapped` đổi → query key đổi → phiên mới (phần 7).

```tsx
362    const learnerTotal = script.filter((line) => line.speaker === "STUDENT").length;
363    const turnsDone = Object.keys(results).length;
364    // The learner's next line; -1 once every learner line has been spoken.
365    const currentIndex = script.findIndex(
366      (line, index) => line.speaker === "STUDENT" && !results[index],
367    );
368    const done = currentIndex === -1;
```

- **L362–363**: tổng số lượt của học viên và số lượt đã chấm, cho thanh tiến độ "Lượt X/Y".
- **L365–367**: dòng **tiếp theo** học viên phải nói là dòng `STUDENT` đầu tiên chưa có kết quả.
- **L368**: không còn dòng nào thì hội thoại đã xong.

```tsx
371    const [retryIndex, setRetryIndex] = useState<number | null>(null);
372    const [attempts, setAttempts] = useState<Record<number, number>>({});
373    const scoredIndexes = Object.keys(results).map(Number);
374    const lastScored = scoredIndexes.length ? Math.max(...scoredIndexes) : -1;
375    // An impolite or off-topic line holds the conversation: the other side does not answer until
376    // the learner says it again acceptably, or the attempts run out.
377    const heldIndex =
378      lastScored >= 0 &&
379      holds(results[lastScored].feedback?.verdict) &&
380      (attempts[lastScored] ?? 1) < MAX_ATTEMPTS
381        ? lastScored
382        : null;
383    const heldOffTopic = heldIndex !== null && results[heldIndex].feedback?.verdict === "OFF_TOPIC";
384    // Missed the question twice: the translation and hint of the line open by themselves.
385    const revealHelp = heldOffTopic && (attempts[heldIndex] ?? 1) >= 2;
386    const retrying = retryIndex !== null || heldIndex !== null;
387    const shownCount = heldIndex !== null ? heldIndex + 1 : done ? script.length : currentIndex;
388    const targetIndex = retryIndex ?? heldIndex ?? currentIndex;
389    const targetLine = targetIndex >= 0 ? script[targetIndex] : null;
```

Đây là phần logic khó nhất:

- **L371** `retryIndex`: dòng học viên **tự chọn** nói lại (bấm "⟳ Nói lại"). `null` nếu không có.
- **L372** `attempts`: số lần đã gửi của từng dòng.
- **L374** `lastScored`: dòng lớn nhất đã chấm. Chỉ dòng này được nói lại.
- **L377–382** `heldIndex`: dòng đang **bị giữ**. Ba điều kiện phải cùng đúng:
  1. có dòng đã chấm;
  2. `verdict` của dòng đó là `IMPOLITE` hoặc `OFF_TOPIC`;
  3. vẫn còn lượt thử (dưới 3).

  Hết lượt thì không giữ nữa và hội thoại đi tiếp.
- **L383**: dòng bị giữ vì lạc đề (khác với thiếu lịch sự, nên thông báo khác nhau).
- **L385**: lạc đề lần thứ 2 thì tự mở "Dịch" và "Gợi ý" để giúp học viên.
- **L386** `retrying`: đang nói lại, do tự chọn hoặc do bị giữ.
- **L387** `shownCount`: số dòng kịch bản hiện trong khung chat:
  - Bị giữ: hiện tới dòng bị giữ, nên câu trả lời của AI **chưa hiện**.
  - Xong hội thoại: hiện tất cả.
  - Bình thường: hiện tới **trước** dòng học viên cần nói, nên mọi câu AI trước đó đều đã hiện.
- **L388** `targetIndex`: dòng mà lần bấm micro tiếp theo sẽ gửi. Thứ tự ưu tiên: tự nói lại → bị giữ → dòng tiếp theo.
- **L389**: dòng đó được hiện trong ô "Câu mẫu" phía dưới khung chat.

---

## 9. `Conversation` — gửi lượt, kết thúc, nút micro

### 9.1 Mutation gửi lượt

```tsx
391    const submit = useMutation({
392      mutationFn: (turn: { lineIndex: number; audio: Blob; retry: boolean }) =>
393        submitSpeakingTurn(sessionId, turn.lineIndex, turn.audio),
394      onSuccess: (result, turn) => {
395        const attempt = (attempts[result.lineIndex] ?? 0) + 1;
396        setResults((previous) => ({ ...previous, [result.lineIndex]: result }));
397        setAttempts((previous) => ({ ...previous, [result.lineIndex]: attempt }));
398        // Still impolite or off-topic with attempts left: stay on this line, the reply waits.
399        if (holds(result.feedback?.verdict) && attempt < MAX_ATTEMPTS) {
400          setRetryIndex(null);
401          // Off-topic: the other side asks its question again.
402          const asked = script[result.lineIndex - 1];
403          if (result.feedback?.verdict === "OFF_TOPIC" && asked?.speaker === "AI")
404            speech.speak(scriptLineText(asked), false);
405          return;
406        }
407        // A voluntary retry of an accepted line does not replay the reply; leaving a held line does.
408        if (turn.retry && turn.lineIndex !== heldIndex) {
409          setRetryIndex(null);
410          return;
411        }
412        const reply = script[result.lineIndex + 1];
413        if (reply?.speaker === "AI") speech.speak(scriptLineText(reply), false);
414      },
415    });
```

- **L392–393**: biến `turn` chứa `lineIndex`, `audio` (WAV) và cờ `retry`. Chỉ `lineIndex` và `audio` được gửi lên server; `retry` chỉ dùng ở frontend.
- **L395–397**: lưu kết quả, **ghi đè** kết quả cũ của dòng đó (giống backend), và tăng số lần thử.
- **L399–406**: vẫn `IMPOLITE`/`OFF_TOPIC` và còn lượt thì **giữ nguyên dòng này**. Nếu lạc đề, AI đọc lại câu hỏi ngay trước đó (L402–404). Dừng ở đây, AI không đáp tiếp.
- **L408–411**: học viên **tự chọn** nói lại một dòng đã đạt thì không đọc lại câu trả lời của AI, vì câu đó đã hiện từ trước. Riêng trường hợp thoát khỏi dòng bị giữ (`lineIndex === heldIndex`) thì vẫn đi tiếp xuống L412.
- **L412–413**: dòng tiếp theo của AI được đọc lên. Đồng thời `results` đổi → `currentIndex` và `shownCount` tăng → câu AI hiện trong khung chat.

Lỗi (`submit.isError`) không xử lý trong `onError`; phần JSX tự hiện thông báo (phần 10).

### 9.2 Kết thúc phiên

```tsx
417    const finish = useMutation({
418      mutationFn: () => finishSpeakingSession(sessionId),
419      onSuccess: (result) => {
420        queryClient.setQueryData(["speaking-session", result.id], result);
421        queryClient.invalidateQueries({ queryKey: ["speaking-scenarios"] });
422        navigate(`${listPath}/${scenario.id}/result/${result.id}`, { state });
423      },
424    });
```

- **L420**: đưa kết quả vào cache với **đúng key** mà trang kết quả dùng (`["speaking-session", id]`), nên trang đó hiện ngay mà không phải gọi `GET` lần nữa.
- **L421**: đánh dấu danh sách tình huống là cũ, vì `completedCount` đã tăng. Trang danh sách và trang khóa học sẽ tự tải lại.
- **L422**: chuyển sang trang kết quả, chuyển tiếp `state` để vẫn quay về đúng chỗ.

### 9.3 Các hành động của người dùng

```tsx
426    useEffect(() => {
427      logEndRef.current?.scrollIntoView({ behavior: "smooth", block: "nearest" });
428    }, [turnsDone]);
429
430    const toggleMic = async () => {
431      if (recorder.recording) {
432        const audio = await recorder.stop();
433        if (audio && targetIndex >= 0)
434          submit.mutate({ lineIndex: targetIndex, audio, retry: retrying });
435        return;
436      }
437      speech.cancel();
438      submit.reset();
439      await recorder.start();
440    };
```

- **L426–428**: mỗi khi có thêm lượt được chấm, cuộn khung chat xuống cuối.
- **L430–440**: nút micro hoạt động kiểu **bấm để bật / bấm để tắt**:
  - Đang thu: dừng, lấy WAV, rồi gửi cho dòng `targetIndex` (L431–435).
  - Chưa thu: dừng giọng máy đang đọc (để micro không thu tiếng loa), xoá lỗi cũ, rồi bắt đầu thu (L437–439).

```tsx
443    const cancelTake = async () => {
444      if (recorder.recording) await recorder.stop();
445      else setRetryIndex(null);
446    };
447
448    const startRetry = (index: number) => {
449      speech.cancel();
450      submit.reset();
451      setRetryIndex(index);
452    };
453
454    const endSession = () => {
455      if (turnsDone === 0) navigate(listPath, { state });
456      else finish.mutate();
457    };
```

- **L443–446** "✕ Huỷ": đang thu thì dừng và **bỏ** bản thu (không gửi). Không thu thì thoát chế độ nói lại.
- **L448–452** "⟳ Nói lại": chọn dòng cần nói lại. Ô "Câu mẫu" chuyển sang dòng đó.
- **L454–457** "Kết thúc": chưa nói câu nào thì chỉ quay về danh sách, không gọi `finish` (backend sẽ trả 400). Có lượt rồi thì gọi `finish`.

### 9.4 Nhãn của nút micro

```tsx
459    const busy = submit.isPending || finish.isPending;
460    let micTitle = "Nhấn để nói";
461    let micHint = "";
462    if (submit.isPending) {
463      micTitle = "Đang chấm…";
464    } else if (heldIndex !== null && retryIndex === null && !recorder.recording) {
465      micTitle = heldOffTopic ? "Trả lời đúng câu hỏi" : "Nói lại lịch sự hơn";
466    } else if (retryIndex !== null && !recorder.recording) {
467      micTitle = "Nói lại câu đã chấm";
468    } else if (done && !retrying) {
469      micTitle = "Đã xong hội thoại";
470    } else if (recorder.recording) {
471      const clock = `${Math.floor(recorder.seconds / 60)}:${String(recorder.seconds % 60).padStart(2, "0")}`;
472      micTitle = `Đang nghe… ${clock}`;
473      micHint = "Nhấn lần nữa để dừng";
474    }
```

- **L459** `busy`: đang gửi lượt hoặc đang kết thúc. Lúc này các nút bị khoá.
- **L462–474**: chọn nhãn theo thứ tự ưu tiên. Khi đang thu, nhãn hiện đồng hồ `m:ss` (ví dụ `0:07`).

---

## 10. `Conversation` — giao diện

JSX từ L476 đến L779. Phần này chỉ tóm tắt và chép các biểu thức có logic.

**Đầu khung chat (L495–520):**

- Tên tình huống.
- Nút đổi vai, chỉ hiện khi `canSwap`; khoá khi `busy || recorder.recording`.
- Thanh tiến độ `Lượt {turnsDone}/{learnerTotal}`, độ rộng = `turnsDone / learnerTotal × 100%`.

**Khung chat (L522–602):**

```tsx
526              {script.slice(0, shownCount).map((line, index) => {
527                if (line.speaker === "AI")
...
559                const result = results[index];
```

- **L526**: chỉ hiện `shownCount` dòng đầu (phần 8).
- **L527–558**: dòng AI là bong bóng 🤖 gồm tên vai, câu tiếng Nhật (`ScriptText`), nút 🔊 nghe lại và nút "Dịch".
- **L559–599**: dòng học viên. Dòng nào đã hiện thì chắc chắn đã có `result`.
  - Các ô điểm từng từ (`WordScores`). Nếu không có từ nào thì hiện `recognizedText`.
  - `TurnScores` và `TurnFeedback`.
  - **L584–588**: nút "⟳ Nói lại" chỉ hiện khi đủ 5 điều kiện:
    - đây là dòng chấm gần nhất (`lastScored`);
    - không đang nói lại;
    - còn lượt thử;
    - không bận;
    - không đang thu.

    Tooltip ghi "Còn N lần nói lại".

**Ô "Câu mẫu" (L604–630):**

- Hiện `targetLine`. Tiêu đề là "Trả lời đúng câu hỏi", "Nói lại lịch sự hơn", "Nói lại câu" hoặc "Câu mẫu", tuỳ trạng thái.
- **L622** `key={`${targetIndex}-${revealHelp}`}`: đổi dòng hoặc đổi `revealHelp` thì `RevealRow` được tạo lại, nên state đóng/mở của nó reset và `openAll` có tác dụng.

**Thông báo lỗi (L632–672):**

```tsx
653                {rejection(submit.error) ?? "Chưa gửi được câu vừa nói."}
654                {!rejection(submit.error) && (
...
658                    onClick={() => submit.variables && submit.mutate(submit.variables)}
```

- Thiếu giọng tiếng Nhật, hoặc lỗi micro (`RECORDER_MESSAGES`).
- **L653**: gửi lượt lỗi 422 thì hiện thông báo của server; lỗi khác hiện "Chưa gửi được câu vừa nói."
- **L654–662**: chỉ lỗi **không phải 422** (mạng, 502, 503…) mới có nút "Gửi lại". Nút gửi lại **đúng bản ghi cũ** (`submit.variables`), không bắt thu lại.
- `finish` lỗi: "Chưa lưu được kết quả. Thử lại sau."

**Thanh điều khiển dưới cùng (L674–710):**

- Nút micro: `disabled={(done && !retrying) || busy}` (L680). Lớp `rec` làm nút nhấp nháy khi đang thu.
- Nhãn `micTitle` / `micHint`.
- Nút "✕ Huỷ": hiện khi đang thu, hoặc khi đang tự nói lại mà không bận (L692).
- Nút kết thúc: thành "Xem kết quả →" (nút chính) khi `done && heldIndex === null`, còn lại là "Kết thúc". Khi đang lưu thì hiện "Đang lưu…".

**Khung bên phải (L713–776):** mô tả tình huống, hai vai, toàn bộ kịch bản (dòng `currentIndex` được tô bằng lớp `cur`), và chú thích màu điểm 85+ / 60+ / <60.

---

## 11. `SpeakingResultPage` — trang kết quả

File: [frontend/pages/speaking/SpeakingResultPage.tsx](../../frontend/pages/speaking/SpeakingResultPage.tsx)

### 11.1 Tách nhận xét tổng kết

Backend yêu cầu Gemini viết 3 dòng bắt đầu bằng ✓, △ và 💡 (xem [speaking-backend.md](speaking-backend.md) phần 10.3). Trang này tách chúng ra để hiện có nhãn.

```tsx
13  const FEEDBACK_KINDS = [
14    { mark: "✓", label: "Làm tốt", tone: "good" },
15    { mark: "△", label: "Cần cải thiện", tone: "mid" },
16    { mark: "💡", label: "Lời khuyên", tone: "tip" },
17  ];
...
22  function stripEchoedLabel(text: string) {
23    const rest = text.replace(/^[^:：「"“]{1,40}[:：]\s*/, "");
24    return rest ? rest.charAt(0).toUpperCase() + rest.slice(1) : text;
25  }
```

- **L13–17**: ký hiệu đầu dòng → nhãn và màu.
- **L22–25**: Gemini đôi khi chép lại tiêu đề trong prompt, ví dụ `"✓ điểm làm tốt: Bạn phát âm…"`. Regex xoá phần trước dấu `:` (tối đa 40 ký tự, không chứa dấu ngoặc trích dẫn) vì nhãn đã nói điều đó, rồi viết hoa chữ đầu.

```tsx
28  function parseFeedback(feedback: string): FeedbackItem[] {
29    const lines = feedback.split(/\n+/).map((line) => line.trim()).filter(Boolean);
30    const tagged = lines.map((line) => {
31      const kind = FEEDBACK_KINDS.find((candidate) => line.startsWith(candidate.mark));
32      return kind ? { ...kind, text: stripEchoedLabel(line.slice(kind.mark.length).trim()) } : null;
33    });
34    if (tagged.length > 0 && tagged.every((item) => item !== null)) return tagged as FeedbackItem[];
35    return lines
36      .flatMap((line) => line.split(/(?<=[.!?])\s+/))
37      .map((sentence) => sentence.trim())
38      .filter(Boolean)
39      .map((text) => ({ text }));
40  }
```

- **L29**: tách theo dòng và bỏ dòng trống.
- **L30–33**: dòng nào bắt đầu bằng một ký hiệu thì gắn nhãn; dòng không có ký hiệu thành `null`.
- **L34**: **mọi** dòng đều có ký hiệu thì dùng kết quả đã gắn nhãn.
- **L35–39**: nếu không (nhận xét kiểu cũ, viết thành đoạn văn), tách theo câu và không gắn nhãn. `(?<=[.!?])` là lookbehind: cắt sau dấu chấm/than/hỏi nhưng giữ dấu đó lại trong câu.

```tsx
42  const JAPANESE = /[぀-ヿ一-龯]/;
43
44  /** Marks quoted Japanese as chips and NN/100 scores as bold inside one feedback line. */
45  function highlightFeedback(text: string) {
46    return text.split(/(「[^」]+」|"[^"]+"|“[^”]+”|\d+(?:[.,]\d+)?\/100)/g).map((part, index) => {
47      if (/^\d/.test(part)) return <strong key={index}>{part}</strong>;
48      const quoted = part.slice(1, -1);
49      if (/^[「"“]/.test(part) && JAPANESE.test(quoted))
50        return (
51          <span
52            key={index}
53            className="speaking-review-ja"
54            lang="ja"
55          >
56            {quoted}
57          </span>
58        );
59      return part;
60    });
61  }
```

- **L46**: `split` với **nhóm bắt** `( … )` vẫn giữ phần khớp trong mảng kết quả. Có ba loại phần được tách riêng:
  - chữ trong `「」` hoặc trong dấu ngoặc kép;
  - điểm dạng `85/100` hoặc `85.5/100`.
- **L47**: điểm được in đậm.
- **L48–58**: phần trong ngoặc có chữ Nhật thì bỏ dấu ngoặc và hiện thành "chip" tiếng Nhật.
- **L59**: phần còn lại giữ nguyên văn bản.

### 11.2 Tải và hiện kết quả

```tsx
63  export function SpeakingResultPage() {
64    const { courseId, chapterId, scenarioId, sessionId } = useParams();
...
73    const session = useQuery({
74      queryKey: ["speaking-session", Number(sessionId)],
75      queryFn: () => getSpeakingSession(Number(sessionId)),
76      enabled: valid,
77      retry: false,
78    });
```

- **L73–78**: key `["speaking-session", id]` trùng với key `finish` đã ghi cache (phần 9.2), nên vừa kết thúc phiên là có dữ liệu ngay. Mở trang bằng link (F5, bookmark) thì gọi `GET /student/speaking-sessions/{id}`.
- **L77** `retry: false`: phiên không tồn tại hoặc của người khác (404) thì báo lỗi ngay, không thử lại.

**JSX (L114–222), tóm tắt:**

- **L116–121, L143–150**: 4 ô điểm lớn: Điểm phát âm, Chính xác, Trôi chảy, Đầy đủ (`completeness` chỉ xuất hiện ở trang này).
- **L155–173**: nhận xét AI đi qua `parseFeedback` → `highlightFeedback`. `overallFeedback = null` (Gemini lỗi) thì hiện "Chưa có nhận xét tổng kết."
- **L175–188**: "Luyện lại" mở lại trang phiên → `gcTime: 0` nên tạo **phiên mới**. "Tình huống khác" quay về danh sách.
- **L194–217**: "Từ cần luyện lại" là `weakWords` (đã lọc dưới 85 và sắp sẵn ở backend). Mỗi từ có nút 🔊 đọc mẫu bằng `useJapaneseSpeech`. Danh sách rỗng thì hiện "Không có từ nào dưới 85 điểm 🎉".

---

## 12. Tóm tắt luồng một lượt nói

```text
[Bấm micro]  toggleMic()
  ├─ speech.cancel(), submit.reset()
  └─ recorder.start() → getUserMedia → MediaRecorder.start()  (đồng hồ chạy)

[Bấm micro lần nữa]  toggleMic()
  ├─ recorder.stop() → Blob webm → toWav() → Blob WAV 16 kHz mono 16-bit
  └─ submit.mutate({ lineIndex: targetIndex, audio, retry })
        └─ submitSpeakingTurn → FormData { lineIndex, audio }
              POST /student/speaking-sessions/{sessionId}/turns
              ├─ 200 TurnResult → onSuccess
              │    ├─ results[lineIndex] = result, attempts[lineIndex]++
              │    ├─ IMPOLITE/OFF_TOPIC & attempt < 3 → giữ dòng (heldIndex), AI hỏi lại nếu lạc đề
              │    ├─ tự nói lại dòng đã đạt     → không đọc lại câu AI
              │    └─ còn lại                    → speech.speak(câu AI kế tiếp)
              ├─ 422 → hiện message của server, phải thu lại
              └─ lỗi khác → "Chưa gửi được…" + nút "Gửi lại" (cùng bản ghi)

[Xem kết quả →]  endSession() → finish.mutate()
  POST …/finish → setQueryData(["speaking-session", id]) → invalidate ["speaking-scenarios"]
  → navigate(.../result/{id}) → SpeakingResultPage dùng cache
```

Xem thêm:

- [../speaking-flow.md](../speaking-flow.md): bảng tham số, mã lỗi và cấu trúc JSON.
- [speaking-backend.md](speaking-backend.md): backend kiểm tra, chấm Azure, nhận xét Gemini và lưu DB thế nào.
