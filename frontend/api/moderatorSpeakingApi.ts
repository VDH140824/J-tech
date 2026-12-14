import { apiClient } from "../services/api";
import type { SpeakingScriptLine, SpeakingScriptSegment } from "./speakingApi";

export type SpeakingScenarioStatus =
  "DRAFT" | "PUBLISHED" | "HIDDEN" | "ARCHIVED";

export interface ModeratorSpeakingScenario {
  id: number;
  chapterId: number;
  title: string;
  situation: string;
  aiRole: string;
  studentRole: string;
  script: SpeakingScriptLine[];
  displayOrder: number;
  status: SpeakingScenarioStatus;
  sessionCount: number;
  createdAt: string;
  updatedAt: string | null;
}

export interface ModeratorSpeakingScenarioInput {
  title: string;
  situation: string;
  aiRole: string;
  studentRole: string;
  script: SpeakingScriptLine[];
  displayOrder?: number;
  status: SpeakingScenarioStatus;
}

export interface DeleteSpeakingScenarioResult {
  id: number;
  archived: boolean;
}

export async function listModeratorSpeakingScenarios(
  chapterId: number,
): Promise<ModeratorSpeakingScenario[]> {
  const { data } = await apiClient.get<ModeratorSpeakingScenario[]>(
    `/moderator/chapters/${chapterId}/speaking-scenarios`,
  );
  return data;
}

export async function createModeratorSpeakingScenario(
  chapterId: number,
  payload: ModeratorSpeakingScenarioInput,
): Promise<ModeratorSpeakingScenario> {
  const { data } = await apiClient.post<ModeratorSpeakingScenario>(
    `/moderator/chapters/${chapterId}/speaking-scenarios`,
    payload,
  );
  return data;
}

export async function updateModeratorSpeakingScenario(
  id: number,
  payload: ModeratorSpeakingScenarioInput,
): Promise<ModeratorSpeakingScenario> {
  const { data } = await apiClient.put<ModeratorSpeakingScenario>(
    `/moderator/speaking-scenarios/${id}`,
    payload,
  );
  return data;
}

export async function deleteModeratorSpeakingScenario(
  id: number,
): Promise<DeleteSpeakingScenarioResult> {
  const { data } = await apiClient.delete<DeleteSpeakingScenarioResult>(
    `/moderator/speaking-scenarios/${id}`,
  );
  return data;
}

export function newSpeakingScriptLine(
  speaker: "AI" | "STUDENT",
): SpeakingScriptLine {
  const segment: SpeakingScriptSegment = { text: "" };
  return {
    speaker,
    segments: [segment],
    translation: "",
  };
}
