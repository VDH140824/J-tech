import { apiClient } from "../services/api";

export interface GrammarQuestionImportResult {
  grammarId: number;
  importedCount: number;
  message: string;
  skippedRows: { row: number; content: string; reason: string }[];
}

export interface GrammarQuestionImportError {
  row: number;
  column: string;
  message: string;
}

export async function importGrammarQuestions(grammarId: number, file: File): Promise<GrammarQuestionImportResult> {
  const form = new FormData();
  form.append("grammarId", String(grammarId));
  form.append("file", file);
  const { data } = await apiClient.post<GrammarQuestionImportResult>("/grammar-questions/import", form);
  return data;
}

export interface GrammarQuestion {
  id: number;
  skill: "GRAMMAR";
  questionType: "MCQ" | "FILL_IN" | "MATCHING";
  lessonId: number | null;
  grammarId: number | null;
  content: string;
  mediaUrl: string | null;
  explanation: string | null;
  answerData: string;
  difficulty: "EASY" | "MEDIUM" | "HARD";
  isExerciseQuestion: boolean;
  displayOrder: number;
  status: "ACTIVE";
  createdBy: number | null;
  updatedBy: number | null;
  createdAt: string;
  updatedAt: string | null;
}

export interface GrammarQuestionUpdateInput {
  questionType: GrammarQuestion["questionType"];
  content: string;
  explanation: string | null;
  answerData: string;
  difficulty: GrammarQuestion["difficulty"];
  displayOrder: number;
}

export interface GrammarQuestionCreateInput {
  questionType: GrammarQuestion["questionType"];
  lessonId: number;
  grammarId: number;
  content: string;
  explanation: string | null;
  answerData: string;
  difficulty: GrammarQuestion["difficulty"];
  isExerciseQuestion: boolean;
  displayOrder: number;
}

export async function getAllGrammarQuestions(grammarId: number): Promise<GrammarQuestion[]> {
  const { data } = await apiClient.get<GrammarQuestion[]>("/grammar-questions", { params: { grammarId } });
  return data;
}

export async function updateQuestionGrammar(id: number, payload: GrammarQuestionUpdateInput): Promise<GrammarQuestion> {
  const { data } = await apiClient.put<GrammarQuestion>(`/questions/${id}`, payload);
  return data;
}

export async function createQuestionGrammar(payload: GrammarQuestionCreateInput): Promise<GrammarQuestion> {
  const { data } = await apiClient.post<GrammarQuestion>("/questions", payload);
  return data;
}

export async function deleteQuestionGrammar(id: number): Promise<void> {
  await apiClient.delete(`/questions/${id}`);
}
