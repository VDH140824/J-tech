import { apiClient } from "../services/api";

export type StudentGameType = "VOCABULARY_RAIN" | "KANJI_FRUIT";

export interface StudentGameResultRequest {
  sessionId: string;
  gameType: StudentGameType;
  title: string;
  correctCount: number;
  totalCount: number;
  score: number;
  studyTiming?: string;
}

export interface StudentGameResult {
  id: number;
  sessionId: string;
  gameType: StudentGameType;
  title: string;
  correctCount: number;
  totalCount: number;
  score: number;
  coinAwarded: number;
}

export interface GameLeaderboardEntry {
  rank: number;
  name: string;
  avatarUrl: string | null;
  score: number;
  correctCount: number;
  totalCount: number;
  currentUser: boolean;
}

export interface GameLeaderboard {
  entries: GameLeaderboardEntry[];
  currentUser: GameLeaderboardEntry | null;
  limit: 10 | 100;
}

export async function submitStudentGameResult(result: StudentGameResultRequest): Promise<StudentGameResult> {
  const { studyTiming, ...body } = result;
  return (await apiClient.post<StudentGameResult>("/student/games/results", body, studyTimingRequest(studyTiming))).data;
}

export async function getGameLeaderboard(gameType: StudentGameType, limit: 10 | 100, signal?: AbortSignal): Promise<GameLeaderboard> {
  return (await apiClient.get<GameLeaderboard>("/student/games/leaderboard", {
    params: { gameType, limit },
    signal,
  })).data;
}

export function studyTimingRequest(timing?: string) {
  return timing ? { headers: { "X-Study-Timing": timing } } : undefined;
}

export function createStudyTimer() {
  const startedAt = performance.now();
  const id = crypto.randomUUID?.() ??
    Array.from(crypto.getRandomValues(new Uint32Array(4)), value => value.toString(16).padStart(8, "0"))
      .join("").replace(/^(.{8})(.{4})(.{4})(.{4})(.{12})$/, "$1-$2-$3-$4-$5");
  let finished: string | undefined;
  return () => finished ??= `${id}:${Math.floor((performance.now() - startedAt) / 1000)}`;
}

export function createGameSessionId() {
  return crypto.randomUUID();
}
