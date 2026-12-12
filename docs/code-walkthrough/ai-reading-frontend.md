# Đọc code từng dòng — AI Reading (Frontend)

Tài liệu đi theo đường chạy trong frontend React: router → `AiReadingPage` → các hàm API → `ReadingExercise` / `ReadingQuestionList` → trang lịch sử. Mỗi phần có link tới file kèm số dòng, đoạn code chép nguyên văn, rồi giải thích theo số dòng (`L75` = dòng 75 của file đó). Phần JSX, `className` và CSS chỉ tóm tắt; logic (state, hook, gọi API, xử lý lỗi) được chép đầy đủ.

> Tài liệu tổng quan về tham số và response: [../ai-reading-flow.md](../ai-reading-flow.md). Phần backend: [ai-reading-backend.md](ai-reading-backend.md).
>
> Code chép theo trạng thái branch `An` ngày 01/12/2026.

## Mục lục

1. [Điểm vào: route và link](#1-điểm-vào-route-và-link)
2. [`apiClient` — axios dùng chung](#2-apiclient--axios-dùng-chung)
3. [`aiReadingApi.ts` — kiểu dữ liệu và hàm gọi API](#3-aireadingapits--kiểu-dữ-liệu-và-hàm-gọi-api)
4. [`AiReadingPage` — component trang](#4-aireadingpage--component-trang)
5. [`ScopePicker` — chọn môn/bài](#5-scopepicker--chọn-mônbài)
6. [`ReadingExercise` — làm bài và nộp](#6-readingexercise--làm-bài-và-nộp)
7. [`ReadingQuestionList` — danh sách câu hỏi](#7-readingquestionlist--danh-sách-câu-hỏi)
8. [Furigana: `parseFurigana`, `stripFurigana`, `FuriganaText`](#8-furigana-parsefurigana-stripfurigana-furiganatext)
9. [`AiReadingHistoryPage` — lịch sử](#9-aireadinghistorypage--lịch-sử)
10. [Tóm tắt luồng dữ liệu](#10-tóm-tắt-luồng-dữ-liệu)

---

## 1. Điểm vào: route và link

File: [frontend/router/AppRouter.tsx:209](../../frontend/router/AppRouter.tsx:209)

```tsx
209            <Route
210              path="/ai-reading"
211              element={
212                <StudentProtectedRoute>
213                  <AiReadingPage />
214                </StudentProtectedRoute>
215              }
216            />
217            <Route
218              path="/ai-reading/history"
219              element={
220                <StudentProtectedRoute>
221                  <AiReadingHistoryPage />
222                </StudentProtectedRoute>
223              }
224            />
```

- **L210, L218**: có 2 trang, `/ai-reading` để làm bài và `/ai-reading/history` để xem lịch sử.
- **L212, L220** `StudentProtectedRoute`: chỉ học viên đã đăng nhập mới vào được. Backend kiểm tra quyền thêm lần nữa bằng `@PreAuthorize`.

Có 3 cách mở trang `/ai-reading`, khác nhau ở query string:

| URL | Ai tạo link | Trang làm gì |
|---|---|---|
| `/ai-reading` | menu | Hiện `ScopePicker` và màn hình trống |
| `/ai-reading?lessonId=12` | [CoursePage.tsx:182](../../frontend/pages/home/CoursePage.tsx:182), [StudentHomeDashboard.tsx:64](../../frontend/pages/home/StudentHomeDashboard.tsx:64) | Tự gọi `createAiReading({ lessonId: 12 })` một lần |
| `/ai-reading?session=34` | trang lịch sử, hoặc chính trang sau khi tạo bài | Gọi `getAiReading(34)` và hiển thị bài |

---

## 2. `apiClient` — axios dùng chung

File: [frontend/services/api.ts](../../frontend/services/api.ts)

```ts
 4  const baseURL = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080/api";
 5
 6  export const apiClient = axios.create({
 7    baseURL,
 8    headers: {
 9      "Content-Type": "application/json",
10    },
11    withCredentials: true,
12  });
13
14  // ─── Request interceptor: attach access token ─────────────────────────────────
15  apiClient.interceptors.request.use((config) => {
16    const token = useAuthStore.getState().accessToken;
17
18    if (token) {
19      config.headers.Authorization = `Bearer ${token}`;
20    }
21
22    if (config.data instanceof FormData) {
23      delete config.headers["Content-Type"];
24    }
25
26    return config;
27  });
```

- **L4**: mọi URL trong `aiReadingApi.ts` (ví dụ `/student/ai-reading`) được nối sau `baseURL`, nên URL thật là `http://localhost:8080/api/student/ai-reading`.
- **L9**: body được gửi dưới dạng JSON.
- **L11** `withCredentials`: gửi kèm cookie, dùng cho refresh token.
- **L15–20**: trước mỗi request, lấy `accessToken` từ store Zustand rồi gắn header `Authorization: Bearer …`. Backend đọc email trong JWT này để biết `studentId`.
- **L22–24**: khi gửi `FormData`, xoá `Content-Type` để trình duyệt tự đặt `multipart/form-data`. Reading không dùng nhánh này; speaking thì có (upload audio).

```ts
47  apiClient.interceptors.response.use(
48    (response) => response,
49    async (error) => {
50      const originalRequest = error.config as typeof error.config & {
51        _retry?: boolean;
52      };
...
56      if (
57        error.response?.status !== 401 ||
58        originalRequest._retry ||
59        originalRequest.url?.includes("/auth/refresh") ||
60        originalRequest.url?.includes("/auth/logout")
61      ) {
62        return Promise.reject(error);
63      }
```

- **L48**: response thành công thì trả nguyên.
- **L56–63**: lỗi khác 401 (ví dụ 400, 429, 502 của AI Reading) bị reject ngay. Lỗi này rơi vào `create.error` / `submit.error` của React Query và được `ErrorBox` hiển thị (xem phần 4).
- **L65–94** (không chép lại): khi gặp 401, gọi `/auth/refresh` lấy token mới rồi gửi lại request gốc một lần. Trong lúc đang refresh, các request 401 khác được xếp vào `failedQueue`.

---

## 3. `aiReadingApi.ts` — kiểu dữ liệu và hàm gọi API

File: [frontend/api/aiReadingApi.ts](../../frontend/api/aiReadingApi.ts)

### 3.1 Kiểu dữ liệu

```ts
 1  import { apiClient } from "../services/api";
 2
 3  export interface AiReadingQuestion {
 4    index: number;
 5    content: string;
 6    options: Partial<Record<string, string>>;
 7  }
 8
 9  export interface AiReadingQuestionResult {
10    index: number;
11    selected: string | null;
12    correctAnswer: string;
13    correct: boolean;
14    explanation: string | null;
15  }
16
17  export interface AiReadingResult {
18    total: number;
19    correct: number;
20    score: number;
21    passingScore: number;
22    passed: boolean;
23    coinsAwarded: number;
24    translationVi: string | null;
25    results: AiReadingQuestionResult[];
26  }
```

- **L3–7** `AiReadingQuestion`: một câu hỏi lúc chưa chấm. `index` là số thứ tự backend gán (bắt đầu từ 0) và được dùng làm khoá khi gửi đáp án. `options` có dạng `{ A: "…", B: "…", C: "…", D: "…" }`. Kiểu `Partial` cho biết có thể thiếu chữ cái, nên phải kiểm tra trước khi dùng. **Không có đáp án đúng**: backend cố ý giấu cho tới khi nộp bài.
- **L9–15** `AiReadingQuestionResult`: kết quả từng câu sau khi chấm. `selected` là chữ cái học viên chọn (có thể `null`), `correctAnswer` là đáp án đúng, `explanation` là lời giải thích tiếng Việt.
- **L17–26** `AiReadingResult`: kết quả cả bài. `score` có thang 0–100, `passed = score >= passingScore`. `coinsAwarded` > 0 chỉ ở lần đầu đạt của một lesson. `translationVi` là bản dịch, chỉ trả về sau khi nộp.

```ts
28  export interface AiReadingDetail {
29    id: number;
30    title: string;
31    passageJp: string;
32    courseId: number;
33    courseName: string;
34    chapterId: number | null;
35    chapterNo: number | null;
36    lessonId: number | null;
37    status: "GENERATED" | "SUBMITTED";
38    questions: AiReadingQuestion[];
39    createdAt: string;
40    /** null khi chưa nộp. */
41    result: AiReadingResult | null;
42  }
```

- **L28–42**: response của cả `POST /student/ai-reading` và `GET /student/ai-reading/{id}`.
- **L30–31** `title`, `passageJp`: có cú pháp furigana `{漢字|かんじ}`, cần qua `FuriganaText` trước khi hiển thị (phần 8).
- **L32–36**: phạm vi của bài. `lessonId`/`chapterId` có thể `null` khi bài được tạo theo cả môn. Phần 4 dùng các trường này để tạo lại bài cùng phạm vi.
- **L37** `status`: `"GENERATED"` nghĩa là chưa nộp, `"SUBMITTED"` nghĩa là đã nộp.
- **L41** `result`: bằng `null` khi chưa nộp. Khi đã nộp, đây là kết quả đầy đủ, nhờ vậy mở lại bài cũ vẫn thấy đáp án.

```ts
44  export interface AiReadingHistoryItem {
45    id: number;
46    title: string;
47    courseName: string;
48    chapterNo: number | null;
49    status: "GENERATED" | "SUBMITTED";
50    totalQuestions: number;
51    correctCount: number;
52    coinsAwarded: number;
53    createdAt: string;
54    submittedAt: string | null;
55  }
56
57  export interface AiReadingPage {
58    items: AiReadingHistoryItem[];
59    page: number;
60    size: number;
61    total: number;
62  }
63
64  /** Ưu tiên lessonId (bài READING), sau đó chapterId, cuối cùng courseId. */
65  export interface AiReadingScope {
66    lessonId?: number;
67    courseId?: number;
68    chapterId?: number;
69  }
```

- **L44–55**: một dòng lịch sử. Không có đoạn văn và câu hỏi, chỉ có tiêu đề, điểm (`correctCount/totalQuestions`) và số xu nhận được.
- **L57–62**: kết quả phân trang. `total` là tổng số bài, dùng để tính số trang.
- **L65–69** `AiReadingScope`: **body của request tạo bài**. Chỉ cần gửi 1 trong 3 trường. Backend ưu tiên `lessonId`, rồi `chapterId`, cuối cùng `courseId` (xem `resolveScope` ở tài liệu backend).

### 3.2 Hàm gọi API

```ts
71  export async function createAiReading(scope: AiReadingScope): Promise<AiReadingDetail> {
72    return (await apiClient.post<AiReadingDetail>("/student/ai-reading", scope)).data;
73  }
74
75  export async function getAiReading(id: number): Promise<AiReadingDetail> {
76    return (await apiClient.get<AiReadingDetail>(`/student/ai-reading/${id}`)).data;
77  }
78
79  /** answers: chỉ số câu ("0", "1", ...) → chữ cái A–D. */
80  export async function submitAiReading(
81    id: number,
82    answers: Record<string, string>,
83  ): Promise<AiReadingResult> {
84    return (await apiClient.post<AiReadingResult>(`/student/ai-reading/${id}/submit`, { answers })).data;
85  }
86
87  export async function getAiReadingHistory(page = 0, size = 10): Promise<AiReadingPage> {
88    return (await apiClient.get<AiReadingPage>("/student/ai-reading", { params: { page, size } })).data;
89  }
```

- **L71–73**: `POST /student/ai-reading`, body chính là `scope`, ví dụ `{"lessonId":12}` hoặc `{"chapterId":5}`. `.data` lấy phần body của response axios.
- **L75–77**: `GET /student/ai-reading/34`. `id` nằm trong path.
- **L80–85**: `POST /student/ai-reading/34/submit`, body là `{"answers":{"0":"A","1":"C",…}}`. Khoá là `index` của câu dưới dạng chuỗi, giá trị là chữ cái đã chọn.
- **L87–89**: `GET /student/ai-reading?page=0&size=10`. Cùng đường dẫn với `POST` tạo bài nhưng khác method (backend: `@GetMapping` không có path). Axios tự biến `params` thành query string. Đừng nhầm với route **frontend** `/ai-reading/history` (trang lịch sử).

---

## 4. `AiReadingPage` — component trang

File: [frontend/pages/reading/AiReadingPage.tsx](../../frontend/pages/reading/AiReadingPage.tsx)

### 4.1 Các hàm phụ ở đầu file

```tsx
18  const FURIGANA_KEY = "ai-reading-furigana";
19
20  function readFuriganaPreference(): boolean {
21    try {
22      return window.localStorage.getItem(FURIGANA_KEY) === "1";
23    } catch {
24      return false;
25    }
26  }
27
28  function saveFuriganaPreference(show: boolean) {
29    try {
30      window.localStorage.setItem(FURIGANA_KEY, show ? "1" : "0");
31    } catch {
32      // Trình duyệt chặn lưu trữ: chỉ giữ lựa chọn trong phiên hiện tại.
33    }
34  }
```

- **L18**: khoá trong `localStorage` lưu lựa chọn bật/tắt furigana, để lần sau mở trang vẫn giữ lựa chọn đó.
- **L20–26**: đọc lựa chọn. Chỉ `"1"` mới là bật, nên mặc định là tắt. `try/catch` phòng trường hợp trình duyệt chặn `localStorage` (chế độ riêng tư) và ném lỗi.
- **L28–34**: ghi lựa chọn. Nếu lỗi thì bỏ qua, lựa chọn chỉ còn trong state.

```tsx
36  function positiveId(value: string | null): number | undefined {
37    const id = Number(value);
38    return value && Number.isSafeInteger(id) && id > 0 ? id : undefined;
39  }
```

- **L36–39**: đổi chuỗi trên URL (`?session=34`) thành số. Chuỗi rỗng, `"abc"`, `"-1"`, `"1.5"` hay số quá lớn đều trả về `undefined`, nhờ vậy không gọi API với id sai.

```tsx
41  function apiError(error: unknown): { status?: number; message?: string } {
42    const response = (error as { response?: { status?: number; data?: { message?: string } } })?.response;
43    return { status: response?.status, message: response?.data?.message };
44  }
45
46  function ErrorBox({ error, fallback }: { error: unknown; fallback: string }) {
47    const { status, message } = apiError(error);
48    return (
49      <div className="reading-error" role="alert">
50        <p>{message || fallback}</p>
51        {status === 429 && (
52          <Link to="/ai-reading/history">Xem lại các bài đã tạo trong Lịch sử →</Link>
53        )}
54      </div>
55    );
56  }
```

- **L41–44**: lấy mã HTTP và `message` từ lỗi axios. Backend trả lỗi dạng `{"message":"…"}` qua `GlobalExceptionHandler`.
- **L50**: ưu tiên hiện thông báo tiếng Việt của server, ví dụ `"Hôm nay bạn đã sử dụng AI 20/20 lượt..."` từ cấu hình Admin. Không có thì dùng câu `fallback`.
- **L51–53**: chỉ với **429** (đã đạt giới hạn tạo bài trong ngày) mới hiện thêm link sang trang lịch sử để làm lại bài cũ.

```tsx
58  /** Phạm vi tạo bài mới giống bài đang mở: theo bài học nếu có, nếu không theo chương, cuối cùng theo môn. */
59  function scopeOf(detail: AiReadingDetail): AiReadingScope {
60    if (detail.lessonId) return { lessonId: detail.lessonId };
61    if (detail.chapterId) return { chapterId: detail.chapterId };
62    return { courseId: detail.courseId };
63  }
```

- **L59–63**: dựng lại body `AiReadingScope` từ bài đang mở để nút "Tạo bài mới" (phần 6) tạo bài cùng phạm vi. Thứ tự ưu tiên giống backend: lesson → chapter → course.

### 4.2 State, query và mutation của trang

```tsx
253  export function AiReadingPage() {
254    const cache = useQueryClient();
255    const [params, setParams] = useSearchParams();
256    const sessionId = positiveId(params.get("session"));
257    const lessonId = positiveId(params.get("lessonId"));
258    const autoCreated = useRef<number>();
```

- **L254**: `cache` là QueryClient của React Query, dùng để ghi hoặc xoá dữ liệu cache.
- **L255**: đọc và ghi query string trên URL.
- **L256–257**: hai tham số điều khiển trang (bảng ở phần 1).
- **L258** `autoCreated`: ghi nhớ `lessonId` đã tự tạo bài, tránh gọi API hai lần (xem L278–282). Dùng `useRef` vì thay đổi giá trị không cần render lại.

```tsx
260    const reading = useQuery({
261      queryKey: ["ai-reading", sessionId],
262      queryFn: () => getAiReading(sessionId as number),
263      enabled: sessionId !== undefined,
264      retry: false,
265    });
```

- **L261**: khoá cache `["ai-reading", 34]`. Mỗi bài đọc có một ô cache riêng.
- **L262**: gọi `GET /student/ai-reading/{sessionId}`.
- **L263** `enabled`: chỉ gọi khi URL có `session`. Không có thì query nằm yên.
- **L264** `retry: false`: lỗi 403/404 (bài của người khác hoặc không tồn tại) thì báo ngay, không thử lại 3 lần như mặc định.

```tsx
266    const create = useMutation({
267      mutationFn: createAiReading,
268      retry: false,
269      onSuccess: (data) => {
270        cache.setQueryData(["ai-reading", data.id], data);
271        void cache.invalidateQueries({ queryKey: ["ai-reading-history"] });
272        // Ghi session lên URL để tải lại trang không mất bài.
273        setParams({ session: String(data.id) }, { replace: true });
274      },
275    });
```

- **L267**: `create.mutate(scope)` sẽ gọi `createAiReading(scope)`, tức `POST /student/ai-reading`.
- **L268** `retry: false`: tạo bài tốn quota Gemini và giới hạn trong ngày, nên không tự thử lại.
- **L270**: đưa response vào cache với khoá `["ai-reading", id]`. Khi URL đổi sang `?session=id` ở L273, `useQuery` L260 lấy ngay từ cache và **không** gọi GET lần nữa.
- **L271**: đánh dấu cache lịch sử là cũ, để lần sau mở trang lịch sử sẽ tải lại và thấy bài mới.
- **L273**: thay URL thành `?session=id`. `replace: true` ghi đè mục hiện tại trong lịch sử trình duyệt thay vì thêm mục mới, nên nút Back không quay về `?lessonId=` (tránh tạo bài lần nữa). Đồng thời `lessonId` biến mất khỏi URL.

```tsx
277    // Mở từ bài học: tạo ngay một lần (StrictMode chạy effect 2 lần; server cũng dùng lại bài chưa nộp).
278    useEffect(() => {
279      if (sessionId !== undefined || lessonId === undefined || autoCreated.current === lessonId) return;
280      autoCreated.current = lessonId;
281      create.mutate({ lessonId });
282    }, [sessionId, lessonId, create]);
283
284    const detail = sessionId !== undefined ? reading.data : undefined;
```

- **L279**: chỉ tự tạo bài khi **cả ba** điều kiện đúng: URL chưa có `session`, URL có `lessonId`, và lesson này chưa được tự tạo.
- **L280**: ghi nhớ trước khi gọi. Ở dev, React StrictMode chạy effect hai lần; lần thứ hai thấy `autoCreated.current === lessonId` nên dừng lại.
- **L281**: gửi `{"lessonId":12}`. Nếu học viên đã có bài chưa nộp của lesson này, backend trả lại bài đó thay vì gọi Gemini (`findGeneratedForLesson`).
- **L282**: `create` nằm trong dependency array. Object này đổi theo mỗi lần render, nhưng điều kiện ở L279 giữ cho API chỉ được gọi một lần.
- **L284** `detail`: bài đang hiển thị. Chỉ có khi URL có `session` và GET (hoặc cache) đã có dữ liệu.

### 4.3 JSX của trang (tóm tắt)

```tsx
294        <ScopePicker
295          key={`picker-${detail?.id ?? "new"}`}
296          initialCourseId={detail?.courseId}
297          initialChapterId={detail?.chapterId}
298          disabled={create.isPending}
299          onCreate={(scope) => create.mutate(scope)}
300        />
...
315        {create.isError && <ErrorBox error={create.error} fallback="Không tạo được bài đọc. Vui lòng thử lại." />}
...
324        {detail ? (
325          <ReadingExercise
326            key={`exercise-${detail.id}`}
327            detail={detail}
328            creating={create.isPending}
329            onCreateAgain={() => create.mutate(scopeOf(detail))}
330          />
331        ) : (
```

- **L295** `key`: khi đổi sang bài khác, `key` đổi nên React huỷ `ScopePicker` cũ và tạo mới. Lựa chọn tạm thời của người dùng bị xoá, picker lấy lại môn/bài từ `initial…` của bài mới.
- **L296–297**: picker mặc định chọn môn và chương của bài đang mở.
- **L298**: khoá nút trong lúc AI đang soạn.
- **L299**: picker trả về `scope`, trang gọi `create.mutate(scope)`.
- **L301–314** (tóm tắt): khi `create.isPending`, hiện spinner, câu "AI đang soạn bài đọc, thường mất khoảng 10–30 giây…" và khung skeleton.
- **L315**: tạo bài lỗi thì hiện `ErrorBox`, trong đó 429 có thêm link lịch sử.
- **L316–323** (tóm tắt): khi có `session`, hiện "Đang tải bài đọc…" trong lúc chờ GET và `ErrorBox` nếu GET lỗi.
- **L326** `key`: mỗi bài có `ReadingExercise` riêng. Sang bài mới thì state `answers`/`result` bắt đầu lại từ đầu, không lẫn đáp án của bài cũ.
- **L329**: "Tạo bài mới" dùng `scopeOf(detail)` (L59) để tạo bài cùng phạm vi.
- **L331–357** (tóm tắt): nếu chưa có bài, không có `session`/`lessonId` và không đang tạo, hiện màn hình trống với 3 bước hướng dẫn.

---

## 5. `ScopePicker` — chọn môn/bài

File: [AiReadingPage.tsx:174](../../frontend/pages/reading/AiReadingPage.tsx:174)

```tsx
174  function ScopePicker({
175    initialCourseId,
176    initialChapterId,
177    disabled,
178    onCreate,
179  }: {
180    initialCourseId?: number;
181    initialChapterId?: number | null;
182    disabled: boolean;
183    onCreate: (scope: AiReadingScope) => void;
184  }) {
185    const courses = useQuery({ queryKey: ["courses"], queryFn: getCourses });
186    const [pickedCourse, setPickedCourse] = useState<number>();
187    const [pickedChapter, setPickedChapter] = useState<number | "">();
188    const courseId = pickedCourse ?? initialCourseId ?? courses.data?.[0]?.id;
189    const course = useQuery({
190      queryKey: ["course", courseId],
191      queryFn: () => getCourse(courseId as number),
192      enabled: courseId !== undefined,
193    });
```

- **L185**: lấy danh sách môn từ `courseApi`. Cache `["courses"]` dùng chung với các trang khác.
- **L186–187**: lựa chọn **người dùng bấm**. `undefined` nghĩa là chưa bấm. `pickedChapter = ""` nghĩa là đã chọn "Tất cả các bài".
- **L188**: môn đang chọn được tính theo thứ tự ưu tiên: môn người dùng bấm → môn của bài đang mở → môn đầu tiên trong danh sách.
- **L189–193**: tải chi tiết môn để lấy danh sách chương. Chỉ gọi khi đã biết `courseId`.

```tsx
194    const chapterId =
195      pickedChapter !== undefined
196        ? pickedChapter
197        : pickedCourse === undefined && initialChapterId
198          ? initialChapterId
199          : "";
200    const chapters = [...(course.data?.chapters ?? [])].sort((a, b) => a.chapterNo - b.chapterNo);
```

- **L194–199**: chương đang chọn:
  - Nếu người dùng đã chọn trong `<select>` thì dùng lựa chọn đó.
  - Nếu người dùng chưa đổi môn và bài đang mở có chương thì dùng chương của bài.
  - Còn lại là `""` (tất cả các bài).
  - Điều kiện `pickedCourse === undefined` cần thiết vì khi người dùng đổi sang môn khác, chương cũ không còn thuộc môn mới.
- **L200**: sao chép rồi sắp xếp chương theo `chapterNo`. Dùng `[...]` để không sửa mảng nằm trong cache React Query.

```tsx
206            {(courses.data ?? []).map((c) => (
207              <button
208                key={c.id}
209                type="button"
210                aria-pressed={c.id === courseId}
211                onClick={() => {
212                  setPickedCourse(c.id);
213                  setPickedChapter("");
214                }}
215              >
...
222            <select
223              value={chapterId}
224              disabled={!chapters.length}
225              onChange={(event) => setPickedChapter(event.target.value ? Number(event.target.value) : "")}
226            >
...
240          <button
241            type="button"
242            className="reading-create"
243            disabled={disabled || courseId === undefined}
244            onClick={() => onCreate(chapterId ? { chapterId } : { courseId })}
245          >
246            {disabled ? "AI đang soạn…" : "Tạo bài đọc"}
247          </button>
```

- **L206–215**: mỗi môn là một nút. `aria-pressed` đánh dấu môn đang chọn. Bấm môn thì chọn môn đó và đưa chương về "Tất cả các bài" (L213).
- **L222–226**: `<select>` chọn chương. `option` đầu (L227) có `value=""` là "Tất cả các bài". Giá trị chọn được đổi thành số, chuỗi rỗng giữ là `""`.
- **L243**: khoá nút khi AI đang soạn hoặc chưa tải xong danh sách môn.
- **L244**: **chỗ quyết định body gửi đi**. Có chọn chương thì gửi `{ chapterId }`, không thì gửi `{ courseId }`. Picker không bao giờ gửi `lessonId`; `lessonId` chỉ đến từ URL (L281).

---

## 6. `ReadingExercise` — làm bài và nộp

File: [AiReadingPage.tsx:65](../../frontend/pages/reading/AiReadingPage.tsx:65)

```tsx
65  function ReadingExercise({
66    detail,
67    onCreateAgain,
68    creating,
69  }: {
70    detail: AiReadingDetail;
71    onCreateAgain: () => void;
72    creating: boolean;
73  }) {
74    const cache = useQueryClient();
75    const [answers, setAnswers] = useState<Record<string, string>>(() =>
76      Object.fromEntries(
77        (detail.result?.results ?? [])
78          .filter((r) => r.selected)
79          .map((r) => [String(r.index), r.selected as string]),
80      ),
81    );
82    const [result, setResult] = useState<AiReadingResult | null>(detail.result);
83    const [showTranslation, setShowTranslation] = useState(false);
84    const [showFurigana, setShowFurigana] = useState(readFuriganaPreference);
85    const toggleFurigana = () =>
86      setShowFurigana((value) => {
87        saveFuriganaPreference(!value);
88        return !value;
89      });
```

- **L75–81** `answers`: đáp án đang chọn, dạng `{ "0": "A", "1": "C" }`. Đây cũng chính là body sẽ gửi khi nộp. Giá trị khởi tạo:
  - Bài chưa nộp (`result = null`): `{}`.
  - Bài đã nộp: dựng lại từ `result.results`, bỏ những câu không chọn (`selected = null`), để radio hiện đúng lựa chọn cũ.
  - Truyền hàm vào `useState` để phần tính toán chỉ chạy ở lần render đầu.
- **L82** `result`: kết quả chấm. Bắt đầu bằng `detail.result` (`null` nếu chưa nộp).
- **L83**: ẩn/hiện bản dịch tiếng Việt.
- **L84**: furigana bật hay tắt, khởi tạo từ `localStorage` (L20).
- **L85–89**: đảo trạng thái furigana và lưu luôn vào `localStorage`.

```tsx
 90    const submit = useMutation({
 91      mutationFn: () => submitAiReading(detail.id, answers),
 92      retry: false,
 93      onSuccess: (data) => {
 94        setResult(data);
 95        cache.setQueryData<AiReadingDetail>(["ai-reading", detail.id], (old) =>
 96          old ? { ...old, status: "SUBMITTED", result: data } : old,
 97        );
 98        for (const key of ["streak", "coin-history", "store-catalog", "ai-reading-history"])
 99          void cache.invalidateQueries({ queryKey: [key] });
100      },
101    });
```

- **L91**: gọi `POST /student/ai-reading/{id}/submit` với `{"answers": answers}`.
- **L92** `retry: false`: nộp bài không được lặp. Nếu bài đã nộp, server trả 409.
- **L94**: lưu kết quả vào state, giao diện chuyển sang chế độ "đã chấm".
- **L95–97**: cập nhật cache của bài này thành `SUBMITTED` kèm `result`, để quay lại trang (cùng `session`) vẫn thấy kết quả mà không phải gọi GET.
- **L98–99**: đánh dấu cũ 4 cache bị ảnh hưởng khi nộp bài:
  - `streak`: chuỗi ngày học, vì hoàn thành lesson được tính.
  - `coin-history` và `store-catalog`: số xu vừa thưởng.
  - `ai-reading-history`: điểm hiện trong lịch sử.

```tsx
102    const answeredAll = detail.questions.every((q) => answers[String(q.index)]);
103    const results = result
104      ? Object.fromEntries(result.results.map((r): [string, ReadingItemResult] => [String(r.index), r]))
105      : undefined;
```

- **L102** `answeredAll`: `true` khi mọi câu đều có đáp án. Nút "Nộp bài" chỉ bấm được khi giá trị này đúng (L165). Backend cũng chấp nhận bài thiếu đáp án; câu bỏ trống bị tính sai.
- **L103–105**: đổi mảng kết quả thành object có khoá là `index` (`{ "0": {...}, "1": {...} }`) để `ReadingQuestionList` tra theo `item.key`. Chưa chấm thì là `undefined`.

JSX (L107–171), tóm tắt:

- **L110**: dòng phụ "ĐỌC HIỂU AI · Nhật 1 · Bài 2". `scopeLabel` (`utils/scopeLabel.ts`) ghép tên môn với "Bài N", bỏ qua phần bị null.
- **L112, L126**: tiêu đề và đoạn văn đều đi qua `FuriganaText`.
- **L116–123**: nút "ふりがな Ẩn/Hiện" gọi `toggleFurigana`.
- **L128–135**: nút ẩn/hiện bản dịch chỉ xuất hiện khi đã có `result` và có `translationVi`. Trước khi nộp, frontend không nhận được bản dịch.
- **L137–144**: render `ReadingQuestionList` với các props:
  - `items`: `detail.questions` đổi sang dạng `{ key, content, options }`, trong đó `key = String(index)`.
  - `answers`.
  - `onAnswer`: thêm hoặc ghi đè một khoá trong `answers` bằng cú pháp spread (L141).
  - `results`.
  - `showReading`.
  - `name`: `reading-<id>`, làm tiền tố cho `name` của radio.
- **L146–161**: sau khi chấm, hiện khung kết quả:
  - "Đúng x/y câu · z điểm".
  - "Đạt yêu cầu." hoặc "Cần đạt N điểm…".
  - "Nhận N coin." khi `coinsAwarded > 0`.
  - Nút "Tạo bài mới" gọi `onCreateAgain` và link "Lịch sử".
  - `Number(...)` được dùng vì `score`/`passingScore` có thể là số thập phân từ `BigDecimal`.
- **L163–168**: trước khi chấm, hiện `ErrorBox` nếu nộp lỗi và nút "Nộp bài" (`disabled` khi chưa trả lời hết hoặc đang gửi). Bấm nút gọi `submit.mutate()`.

---

## 7. `ReadingQuestionList` — danh sách câu hỏi

File: [frontend/pages/reading/ReadingQuestionList.tsx](../../frontend/pages/reading/ReadingQuestionList.tsx)

```tsx
 4  const LETTERS = ["A", "B", "C", "D"] as const;
 5
 6  export interface ReadingItem {
 7    /** Chỉ số câu trong bài đọc, dùng làm khóa gửi lên server. */
 8    key: string;
 9    content: string;
10    options: Partial<Record<string, string>>;
11  }
12
13  export interface ReadingItemResult {
14    correctAnswer: string;
15    correct: boolean;
16    explanation?: string | null;
17  }
```

- **L4**: các chữ cái được hiển thị đúng thứ tự A→D, không phụ thuộc thứ tự khoá trong JSON.
- **L6–11**: một câu hỏi ở dạng component cần. `key` là `index` dưới dạng chuỗi.
- **L13–17**: phần kết quả mà component cần. `AiReadingQuestionResult` có đủ các trường này nên truyền thẳng được (L104 của AiReadingPage).

```tsx
35    const graded = Boolean(results);
36    return (
37      <ol className="reading-q-list">
38        {items.map((item, index) => {
39          const result = results?.[item.key];
40          return (
41            <li key={item.key} className="reading-q-item">
42              <fieldset disabled={graded}>
```

- **L35** `graded`: có `results` nghĩa là đã chấm.
- **L39**: kết quả của câu này, tra theo `key`.
- **L42** `fieldset disabled`: sau khi chấm, mọi radio bên trong bị khoá cùng lúc, không đổi được đáp án nữa.
- **L44** (tóm tắt): số câu hiển thị là `index + 1` (vị trí trong mảng), không phải `item.key`.

```tsx
50                  {LETTERS.filter((letter) => item.options[letter]).map((letter) => {
51                    const chosen = answers[item.key] === letter;
52                    const state = result
53                      ? letter === result.correctAnswer
54                        ? "correct"
55                        : chosen
56                          ? "wrong"
57                          : ""
58                      : chosen
59                        ? "chosen"
60                        : "";
61                    return (
62                      <label key={letter} className={`reading-q-option ${state}`}>
63                        <input
64                          type="radio"
65                          name={`${name}-${item.key}`}
66                          value={letter}
67                          checked={chosen}
68                          onChange={() => onAnswer(item.key, letter)}
69                        />
```

- **L50**: chỉ hiển thị những chữ cái có nội dung, nên phương án thiếu bị bỏ qua.
- **L51** `chosen`: phương án này có đang được chọn không.
- **L52–60**: class CSS của từng phương án:
  - Đã chấm và là đáp án đúng → `correct` (tô xanh), dù học viên có chọn hay không.
  - Đã chấm, học viên chọn nhưng sai → `wrong` (tô đỏ).
  - Chưa chấm và đang chọn → `chosen`.
  - Còn lại → không có class.
- **L65** `name`: mỗi câu là một nhóm radio riêng, ví dụ `reading-34-0`. Có `id` bài trong tên nên hai bài khác nhau không đụng nhau.
- **L67**: radio là controlled input; giá trị lấy từ `answers` của component cha.
- **L68**: chọn phương án thì báo lên component cha bằng `onAnswer("0", "B")`, và `answers` được cập nhật ở L141 của AiReadingPage.
- **L78–83** (tóm tắt): sau khi chấm, mỗi câu có dòng "✓ Đúng" hoặc "✗ Sai — đáp án đúng: X", kèm `explanation` nếu có.

---

## 8. Furigana: `parseFurigana`, `stripFurigana`, `FuriganaText`

AI viết chữ Hán theo cú pháp `{漢字|かんじ}`. Backend đã kiểm tra cú pháp (`invalidReason`). Frontend có nhiệm vụ đổi cú pháp này thành thẻ `<ruby>`.

File: [frontend/utils/furigana.ts](../../frontend/utils/furigana.ts)

```ts
 1  /** Một đoạn chữ: chữ thường, hoặc chữ Hán kèm cách đọc (từ cú pháp {漢字|かんじ}). */
 2  export type FuriganaSegment = { text: string; reading?: string };
 3
 4  // {漢字|かんじ}; {ベトナム} (không có "|") là chữ AI bọc nhầm, chỉ hiển thị phần chữ bên trong.
 5  const MARKUP = /\{([^{}|]+)(?:\|([^{}|]*))?\}/g;
 6
 7  export function parseFurigana(value: string | null | undefined): FuriganaSegment[] {
 8    if (!value) return [];
 9    const segments: FuriganaSegment[] = [];
10    let last = 0;
11    for (const match of value.matchAll(MARKUP)) {
12      const start = match.index ?? 0;
13      if (start > last) segments.push({ text: value.slice(last, start) });
14      const reading = (match[2] ?? "").trim();
15      segments.push(reading ? { text: match[1], reading } : { text: match[1] });
16      last = start + match[0].length;
17    }
18    if (last < value.length) segments.push({ text: value.slice(last) });
19    return segments;
20  }
21
22  /** Chữ hiển thị khi không cần furigana (đọc to, tiêu đề lịch sử…). */
23  export function stripFurigana(value: string | null | undefined): string {
24    return value ? value.replace(MARKUP, "$1") : "";
25  }
```

- **L2**: kiểu của một đoạn chữ. Đoạn có `reading` là chữ Hán kèm cách đọc.
- **L5** regex `MARKUP`, đọc từng phần:
  - `\{ … \}`: nằm trong cặp ngoặc nhọn.
  - `([^{}|]+)`: nhóm 1 là phần chữ, không chứa `{`, `}`, `|`.
  - `(?:\|([^{}|]*))?`: tuỳ chọn có `|`, và nhóm 2 là cách đọc. Không có `|` thì nhóm 2 là `undefined`.
  - Cờ `g` cho phép tìm mọi chỗ khớp.
- **L8**: chuỗi rỗng hoặc `null` thì trả về mảng rỗng.
- **L10** `last`: vị trí kết thúc của lần khớp trước.
- **L13**: phần chữ thường nằm giữa hai lần khớp được thêm thành một đoạn không có `reading`.
- **L14–15**: thêm đoạn chữ Hán. Nếu cách đọc rỗng (ví dụ `{ベトナム}`), chỉ thêm phần chữ, coi như AI bọc nhầm.
- **L16**: dời `last` tới sau chỗ vừa khớp.
- **L18**: thêm phần chữ thường còn lại ở cuối chuỗi.
- Ví dụ: `"私は{学生|がくせい}です"` → `[{text:"私は"},{text:"学生",reading:"がくせい"},{text:"です"}]`.
- **L23–25** `stripFurigana`: thay mỗi chỗ khớp bằng nhóm 1 (`$1`), nên `{学生|がくせい}` → `学生`. Trang lịch sử dùng hàm này cho tiêu đề.

File: [frontend/components/learning/FuriganaText.tsx](../../frontend/components/learning/FuriganaText.tsx)

```tsx
 4  /** Hiển thị chữ có cú pháp {漢字|かんじ}; chỉ hiện cách đọc trên chữ Hán khi showReading bật. */
 5  export function FuriganaText({ text, showReading }: { text: string; showReading: boolean }) {
 6    return (
 7      <>
 8        {parseFurigana(text).map((segment, i) =>
 9          segment.reading && showReading ? (
10            <ruby key={i}>
11              {segment.text}
12              <rp>(</rp>
13              <rt>{segment.reading}</rt>
14              <rp>)</rp>
15            </ruby>
16          ) : (
17            <Fragment key={i}>{segment.text}</Fragment>
18          ),
19        )}
20      </>
21    );
22  }
```

- **L8**: tách chuỗi thành các đoạn.
- **L9**: chỉ render `<ruby>` khi đoạn có cách đọc **và** người dùng đang bật furigana.
- **L10–15**: `<ruby>学生<rt>がくせい</rt></ruby>` hiển thị cách đọc nhỏ phía trên chữ Hán. `<rp>(</rp>` và `<rp>)</rp>` là ngoặc dự phòng cho trình duyệt không hỗ trợ ruby, khi đó hiện `学生(がくせい)`.
- **L17**: còn lại chỉ in phần chữ; cú pháp `{…|…}` không bao giờ lộ ra màn hình.
- Key dùng chỉ số `i` là an toàn vì danh sách đoạn chỉ đổi khi `text` đổi.

---

## 9. `AiReadingHistoryPage` — lịch sử

File: [frontend/pages/reading/AiReadingHistoryPage.tsx](../../frontend/pages/reading/AiReadingHistoryPage.tsx)

```tsx
 9  const PAGE_SIZE = 10;
10
11  function formatDate(value: string): string {
12    const date = new Date(value);
13    return Number.isNaN(date.getTime()) ? value : date.toLocaleString("vi-VN");
14  }
15
16  export function AiReadingHistoryPage() {
17    const [page, setPage] = useState(0);
18    const history = useQuery({
19      queryKey: ["ai-reading-history", page],
20      queryFn: () => getAiReadingHistory(page, PAGE_SIZE),
21      placeholderData: keepPreviousData,
22    });
23    const totalPages = Math.max(1, Math.ceil((history.data?.total ?? 0) / PAGE_SIZE));
```

- **L9**: mỗi trang 10 bài, gửi lên server dưới dạng `size=10`.
- **L11–14**: đổi chuỗi thời gian ISO của server thành định dạng Việt Nam. Chuỗi không hợp lệ thì giữ nguyên.
- **L17** `page`: trang hiện tại, bắt đầu từ 0 giống backend.
- **L19**: khoá cache `["ai-reading-history", page]`. Khi `invalidateQueries({queryKey:["ai-reading-history"]})` được gọi (L271 và L98 của AiReadingPage), mọi trang lịch sử đều bị đánh dấu cũ, vì React Query so khớp theo tiền tố khoá.
- **L20**: gọi `GET /student/ai-reading?page=…&size=10`.
- **L21** `keepPreviousData`: trong lúc tải trang mới, vẫn hiển thị dữ liệu trang cũ thay vì nháy sang "Đang tải…".
- **L23**: tổng số trang, ít nhất là 1.

JSX (L25–78), tóm tắt:

- **L31–40**: ba trạng thái: đang tải, lỗi, danh sách rỗng ("Bạn chưa tạo bài đọc nào.").
- **L44–60**: mỗi dòng lịch sử là một link tới `/ai-reading?session=<id>`. Bấm vào thì `AiReadingPage` tải bài qua GET (phần 4.2). Trong dòng có:
  - Tiêu đề đã bỏ furigana (`stripFurigana`).
  - "Nhật 1 · Bài 2 · ngày giờ".
  - Bên phải: "x/y câu đúng" nếu `SUBMITTED`, hoặc "Chưa nộp".
- **L62–74**: phân trang chỉ hiện khi có hơn 1 trang. "← Trước" bị khoá ở trang đầu, "Sau →" bị khoá ở trang cuối. Bấm nút thì đổi `page`, `queryKey` đổi theo và query mới chạy.

---

## 10. Tóm tắt luồng dữ liệu

```text
[CoursePage] /ai-reading?lessonId=12
   └─ useEffect L278 → create.mutate({lessonId:12})
        └─ POST /student/ai-reading  body {"lessonId":12}
             └─ onSuccess L269: cache["ai-reading",34] = data; URL → ?session=34
                  └─ useQuery L260 đọc cache → detail → <ReadingExercise>

[ScopePicker] bấm "Tạo bài đọc"
   └─ onCreate({chapterId:5}) hoặc onCreate({courseId:1})  → như trên

[ReadingExercise] chọn đáp án → answers {"0":"A","1":"C",...}
   └─ "Nộp bài" → POST /student/ai-reading/34/submit  body {"answers":{...}}
        └─ onSuccess L93: setResult; cache → SUBMITTED; invalidate streak/coin/store/history
             └─ ReadingQuestionList tô đúng/sai + hiện giải thích; hiện nút bản dịch

[AiReadingHistoryPage] GET /student/ai-reading?page=0&size=10
   └─ bấm 1 dòng → /ai-reading?session=34 → GET /student/ai-reading/34
```

Xem thêm:

- [../ai-reading-flow.md](../ai-reading-flow.md): bảng tham số request/response và mã lỗi.
- [ai-reading-backend.md](ai-reading-backend.md): backend xử lý `create`/`submit` như thế nào, bao gồm giới hạn 10 bài/ngày, dùng lại bài cũ, gọi Gemini và chấm điểm.
