import { apiClient } from "../services/api";

export type StudentGameType = "VOCABULARY_RAIN" | "KANJI_FRUIT";

export interface StudentGameResultRequest {
  sessionId: string;
  gameType: StudentGameType;
  title: string;
  correctCount: number;
  totalCount: number;
  score: number;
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
  return (await apiClient.post<StudentGameResult>("/student/games/results", result)).data;
}

export async function getGameLeaderboard(gameType: StudentGameType, limit: 10 | 100, signal?: AbortSignal): Promise<GameLeaderboard> {
  return (await apiClient.get<GameLeaderboard>("/student/games/leaderboard", {
    params: { gameType, limit },
    signal,
  })).data;
}

export function createGameSessionId() {
  return crypto.randomUUID();
}
