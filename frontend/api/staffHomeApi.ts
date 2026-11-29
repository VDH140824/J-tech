import { apiClient } from "../services/api";

// ===== Trang chủ Admin (GET /api/admin/home) =====
export interface AdminHomeFeedback {
  id: number;
  title: string;
  status: "PENDING" | "IN_PROGRESS";
  fullName: string | null;
  email: string;
  createdAt: string;
}

export interface AdminHomeLog {
  id: number;
  action: string;
  level: "INFO" | "WARNING" | "ERROR";
  fullName: string | null;
  createdAt: string;
}

export interface AdminHome {
  newUsersThisMonth: number;
  pendingFeedback: number;
  newFeedback: AdminHomeFeedback[];
  recentLogs: AdminHomeLog[];
}

export async function getAdminHome(signal?: AbortSignal) {
  return (await apiClient.get<AdminHome>("/admin/home", { signal })).data;
}

// ===== Trang chủ Moderator (GET /api/moderator/home) =====
export interface ModeratorHome {
  counts: {
    courses: number;
    chapters: number;
    lessons: number;
    questions: number;
    publishedTests: number;
    draftTests: number;
    weeklyAttempts: number;
    weeklyPassRate: number | null;
  };
  feedback: { count: number; oldestTitle: string | null; oldestAt: string | null };
  draftTests: { id: number; title: string }[];
  chapters: {
    courseId: number;
    courseName: string;
    chapterId: number;
    chapterNo: number;
    chapterTitle: string;
    unpublishedLessons: number;
    lessonTitles: string;
  }[];
  recentTests: {
    id: number;
    title: string;
    testType: "MINI_TEST" | "CHAPTER_TEST";
    status: "DRAFT" | "PUBLISHED";
    attempts: number;
    passRate: number | null;
    changedAt: string;
  }[];
  classes: { id: number; code: string; description: string | null; studentCount: number }[];
}

export async function getModeratorHome(signal?: AbortSignal) {
  return (await apiClient.get<ModeratorHome>("/moderator/home", { signal })).data;
}

/** "35 phút trước", "2 giờ trước", "hôm qua", "3 ngày trước", hoặc ngày dd/MM. */
export function timeAgo(value: string | null | undefined) {
  if (!value) return "";
  const date = new Date(value);
  const diff = Date.now() - date.getTime();
  if (Number.isNaN(diff)) return "";
  const minutes = Math.floor(diff / 60000);
  if (minutes < 1) return "vừa xong";
  if (minutes < 60) return `${minutes} phút trước`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours} giờ trước`;
  const days = Math.floor(hours / 24);
  if (days === 1) return "hôm qua";
  if (days < 7) return `${days} ngày trước`;
  return date.toLocaleDateString("vi-VN", { day: "2-digit", month: "2-digit" });
}
