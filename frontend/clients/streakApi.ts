import { apiClient } from "../services/api";
import { studyTimingRequest } from "./gameApi";

type Milestone = { id: number; targetDays: number; coinAmount: number };
export type StreakLeaderboardEntry = {
  rank: number;
  userId: number;
  fullName: string;
  avatarUrl: string | null;
  currentStreak: number;
  totalLearningDays: number;
  activeSeconds: number;
};

export type StreakSummary = {
  currentStreak: number;
  longestStreak: number;
  nextMilestone: Milestone | null;
  learningDays: string[];
  today: string;
  streakStart: string | null;
  milestones: Milestone[];
};
export async function getStreakSummary() {
  return (await apiClient.get<StreakSummary>("/streak")).data;
}
export async function getStreakLeaderboard() {
  return (await apiClient.get<StreakLeaderboardEntry[]>("/streak/leaderboard")).data;
}

type ReminderPreference = { enabled: boolean };

export async function getStreakReminder() {
  return (await apiClient.get<ReminderPreference>("/streak/reminder")).data;
}

export async function updateStreakReminder(enabled: boolean) {
  return (await apiClient.patch<ReminderPreference>("/streak/reminder", { enabled })).data;
}

export async function recordKanjiWritingDuration(timing: string) {
  await apiClient.post("/streak/kanji-writing/duration", null, studyTimingRequest(timing));
}
