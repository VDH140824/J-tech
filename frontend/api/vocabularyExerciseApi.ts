import { apiClient } from "../services/api";
import { studyTimingRequest } from "./gameApi";
import { isAxiosError } from "axios";
import type { GrammarAttempt, GrammarAttemptResult, GrammarMiniTestInfo } from "./studentGrammarApi";

/**
 * Bài tập Từ vựng: không có đề, chỉ là các câu bài tập (is_exercise_question = TRUE) của bài học,
 * không có thời gian và điểm đạt (giống Bài tập Ngữ pháp).
 */
export type QuestionType = "MCQ" | "FILL_IN" | "MATCHING";
export interface ExerciseQuestionInput {
  sourceVocabularyId?: number | null;
  questionType: QuestionType;
  content: string;
  explanation: string;
  difficulty: "EASY" | "MEDIUM" | "HARD";
  options: string[];
  correctAnswer: string;
  matches: Record<string, string>;
}
export interface ExerciseQuestion extends ExerciseQuestionInput {
  id: number;
}
/** Đề test chương Từ vựng (VocabularyChapterTestPage, vocabularyChapterTestApi). */
export type ExerciseStatus = "DRAFT" | "PUBLISHED" | "ARCHIVED";
export interface ExerciseInput {
  title: string;
  description: string;
  durationMinutes: number;
  passingScore: number;
  status: ExerciseStatus;
  questions: ExerciseQuestionInput[];
}
export interface VocabularyExercise extends Omit<ExerciseInput, "questions"> {
  id: number;
  lessonId: number | null;
  chapterId: number | null;
  questionCount: number;
  attemptCount: number;
  questions: ExerciseQuestion[];
}
export interface ExerciseResult {
  score: number;
  correctCount: number;
  totalQuestions: number;
  passed: boolean;
  questions: {
    questionId: number;
    correct: boolean;
    correctAnswer: string;
    matches: Record<string, string>;
    explanation: string;
  }[];
}
/** Bài tập của học viên: id = mã bài học (không có đề, không thời gian, không điểm đạt). */
export interface StudentVocabularyExercise
  extends Pick<VocabularyExercise, "id" | "title" | "description" | "durationMinutes" | "passingScore"> {
  questions: (Pick<ExerciseQuestion, "id" | "questionType" | "content" | "options"> & {
    matchingPrompts: string[];
    matchingOptions: string[];
  })[];
}
/** Bộ câu hiển thị ở màn làm bài: của học viên, hoặc của Moderator khi làm thử. */
export interface ExerciseSheet {
  lessonId: number;
  title: string;
  questions: (ExerciseQuestion | StudentVocabularyExercise["questions"][number])[];
}

export async function getStudentVocabularyExercise(lessonId: number, signal: AbortSignal) {
  return (await apiClient.get<StudentVocabularyExercise>(`/lessons/${lessonId}/vocabulary-exercise`, { signal })).data;
}

export async function submitStudentVocabularyExercise(
  exercise: StudentVocabularyExercise,
  answers: Record<string, string>,
  timing?: string,
) {
  return (await apiClient.post<ExerciseResult>(`/lessons/${exercise.id}/vocabulary-exercise/submit`, {
    questionIds: exercise.questions.map((question) => question.id),
    answers,
  }, studyTimingRequest(timing))).data;
}

const base = "/moderator/vocabulary";
export async function getExerciseQuestions(lessonId: number, signal?: AbortSignal) {
  return (await apiClient.get<ExerciseQuestion[]>(`${base}/lessons/${lessonId}/exercise-questions`, { signal })).data;
}
export async function createExerciseQuestion(lessonId: number, input: ExerciseQuestionInput) {
  return (await apiClient.post<ExerciseQuestion>(`${base}/lessons/${lessonId}/exercise-questions`, input)).data;
}
export async function updateExerciseQuestion(id: number, input: ExerciseQuestionInput) {
  return (await apiClient.put<ExerciseQuestion>(`${base}/exercise-questions/${id}`, input)).data;
}
export async function archiveExerciseQuestion(id: number) {
  await apiClient.delete(`${base}/exercise-questions/${id}`);
}
export async function importExerciseQuestions(lessonId: number, file: File) {
  const form = new FormData();
  form.append("file", file);
  return (await apiClient.post<ExerciseQuestion[]>(`${base}/lessons/${lessonId}/exercise-questions/import`, form)).data;
}
export async function gradeExercisePreview(lessonId: number, answers: Record<string, string>) {
  return (await apiClient.post<ExerciseResult>(`${base}/lessons/${lessonId}/exercise-questions/preview`, answers)).data;
}
export function exerciseError(error: unknown): string {
  if (isAxiosError(error)) {
    if (error.response?.status === 404 && typeof error.response?.data?.message !== "string")
      return "Không tìm thấy API bài tập. Hãy khởi động lại backend bản code mới và kiểm tra địa chỉ API.";
    if (typeof error.response?.data?.message === "string") return error.response.data.message;
  }
  return "Không thể tải hoặc lưu dữ liệu. Vui lòng thử lại.";
}

// ===== Mini test Từ vựng của học viên (giống Mini test Ngữ pháp) =====
export interface StudentVocabularyLesson {
  id: number;
  chapterId: number;
  chapterNo: number;
  courseName: string;
  lessonNo: number;
  title: string;
  description: string | null;
  /** Số câu bài tập Từ vựng của bài. */
  exerciseCount: number;
  miniTest: GrammarMiniTestInfo | null;
  /** Đã hoàn thành bài (đã nộp bài tập). */
  completed: boolean;
  bestExerciseScore: number | null;
}
const studentBase = "/student/vocabulary";
export async function getVocabularyMiniTest(lessonId: number, signal?: AbortSignal) {
  return (await apiClient.get<StudentVocabularyLesson>(`${studentBase}/lessons/${lessonId}/mini-test`, { signal })).data;
}
export async function startVocabularyMiniTest(testId: number) {
  return (await apiClient.post<GrammarAttempt>(`${studentBase}/mini-tests/${testId}/start`)).data;
}
export async function saveVocabularyMiniTestAnswers(attemptId: number, answers: Record<string, string>) {
  await apiClient.put(`${studentBase}/attempts/${attemptId}/answers`, { answers });
}
export async function submitVocabularyMiniTest(attemptId: number, answers: Record<string, string>) {
  return (await apiClient.post<GrammarAttemptResult>(`${studentBase}/attempts/${attemptId}/submit`, { answers })).data;
}
export async function getVocabularyMiniTestResult(attemptId: number, signal?: AbortSignal) {
  return (await apiClient.get<GrammarAttemptResult>(`${studentBase}/attempts/${attemptId}/result`, { signal })).data;
}
