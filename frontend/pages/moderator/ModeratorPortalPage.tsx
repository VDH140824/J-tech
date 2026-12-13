import { useEffect, useState } from "react";
import {
  useLocation,
  useNavigate,
  useMatch,
  useSearchParams,
} from "react-router-dom";
import { ModeratorCoursesTab } from "./ModeratorCoursesTab";
import { ClassListPage } from "./ClassListPage";
import { PostListPage } from "./PostListPage";
import { PostDetailPage } from "../classroom/PostDetailPage";
import { ClassStudentListPage } from "./ClassStudentListPage";
import { ModeratorChapterDetailPage } from "./ModeratorChapterDetailPage";
import { ModeratorLayout } from "../../layouts/ModeratorLayout";
import { ModeratorKanjiManagementPage } from "./kanji/ModeratorKanjiManagementPage";
import { ModeratorConjugationTab } from "./ModeratorConjugationTab";
import { QuestionBankTab } from "./QuestionBankTab";
import { TestManagementTab } from "./TestManagementTab";
import { ModeratorSpeakingPickerTab } from "./ModeratorSpeakingPickerTab";
import { FeedbackPage } from "../feedback/FeedbackPage";
import { MODERATOR_SECTIONS } from "./sectionConfig";
import type { ChapterDetail } from "../../clients/courseApi";
import { formatChapterLabel } from "../../utils/chapterLabel";
import "../admin/AdminPortalPage.css";
import "./ModeratorPortalPage.css";

export type ModeratorTab =
  | "courses"
  | "chapter-detail"
  | "kanji"
  | "classes"
  | "feedback"
  | "conjugations"
  | "question-bank"
  | "tests"
  | "speaking";

export interface ModeratorNavState {
  courseId: number;
  chapterId: number;
  courseName?: string;
  chapterNo?: number;
  chapterTitle?: string;
}

export function ModeratorPortalPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const [searchParams] = useSearchParams();

  // Match clean URL pattern: /moderator/courses/:courseId/chapters/:chapterId
  const matchChapter = useMatch(
    "/moderator/courses/:courseId/chapters/:chapterId",
  );
  const matchClasses = useMatch("/moderator/classes");
  const matchClassPosts = useMatch("/moderator/classes/:classId/posts");
  const matchPostDetail = useMatch("/moderator/classes/:classId/posts/:postId");
  const matchClassStudents = useMatch("/moderator/classes/:classId/students");
  const matchConjugations = useMatch("/moderator/conjugation-forms");
  const matchQuestionBank = useMatch("/moderator/question-bank");
  const matchTests = useMatch("/moderator/tests");
  const matchSpeaking = useMatch("/moderator/speaking");

  const [chapterInfo, setChapterInfo] = useState<ChapterDetail | null>(null);

  // Backward-compatibility: Redirect old query parameter URL to new clean URL
  useEffect(() => {
    const isRoot =
      location.pathname === "/moderator" || location.pathname === "/moderator/";
    const oldCourseId = searchParams.get("courseId");
    const oldChapterId = searchParams.get("chapterId");
    const oldSkill = searchParams.get("skill");

    if (isRoot && oldCourseId && oldChapterId) {
      const cleanPath = `/moderator/courses/${oldCourseId}/chapters/${oldChapterId}${oldSkill ? `?skill=${oldSkill}` : ""}`;
      navigate(cleanPath, { replace: true });
    }
  }, [location.pathname, searchParams, navigate]);

  const activeTab: ModeratorTab =
    location.pathname.replace(/\/$/, "") === "/moderator/kanji"
      ? "kanji"
      : matchClasses || matchClassPosts || matchPostDetail || matchClassStudents
        ? "classes"
        : location.pathname === "/moderator/feedback"
          ? "feedback"
          : matchChapter
            ? "chapter-detail"
            : matchConjugations
              ? "conjugations"
              : matchQuestionBank
                ? "question-bank"
                : matchTests
                  ? "tests"
                  : matchSpeaking
                    ? "speaking"
                    : "courses";

  const handleSelectTab = (tab: string) => {
    if (tab === "kanji") {
      setChapterInfo(null);
      navigate("/moderator/kanji");
      return;
    }
    if (tab === "classes") {
      setChapterInfo(null);
      navigate("/moderator/classes");
      return;
    }
    if (tab === "conjugations") {
      setChapterInfo(null);
      navigate("/moderator/conjugation-forms");
      return;
    }
    if (tab === "question-bank") {
      setChapterInfo(null);
      navigate("/moderator/question-bank");
      return;
    }
    if (tab === "tests") {
      setChapterInfo(null);
      navigate("/moderator/tests");
      return;
    }
    if (tab === "speaking") {
      setChapterInfo(null);
      navigate("/moderator/speaking");
      return;
    }
    if (tab === "feedback") navigate("/moderator/feedback");
    if (tab === "courses") {
      setChapterInfo(null);
      navigate("/moderator");
    }
  };

  const handleViewChapter = (state: {
    courseId: number;
    chapterId: number;
  }) => {
    navigate(
      `/moderator/courses/${state.courseId}/chapters/${state.chapterId}`,
    );
  };

  const handleBackToCourses = () => {
    setChapterInfo(null);
    navigate("/moderator");
  };

  // Build clean breadcrumb based on loaded chapter data and optional skill query
  const skillParam = searchParams.get("skill");
  const skillConfig = MODERATOR_SECTIONS.find((s) => s.key === skillParam);

  let breadcrumb = "Trang chủ / Danh sách môn học";
  if (activeTab === "classes") breadcrumb = "Trang chủ / Quản lý lớp học";
  if (matchClassPosts) breadcrumb = "Trang chủ / Quản lý lớp học / Bài đăng";
  if (matchPostDetail)
    breadcrumb = "Trang chủ / Quản lý lớp học / Chi tiết bài đăng";
  if (matchClassStudents)
    breadcrumb = "Trang chủ / Quản lý lớp học / Danh sách học viên";
  if (activeTab === "chapter-detail") {
    if (chapterInfo && chapterInfo.courseName) {
      breadcrumb = `Trang chủ / ${chapterInfo.courseName} / ${formatChapterLabel(chapterInfo.chapterNo, chapterInfo.title)}`;
    } else {
      breadcrumb = `Trang chủ / Danh sách môn học / Chi tiết chương`;
    }
    if (skillConfig) {
      breadcrumb += ` / ${skillConfig.label}`;
    }
  }

  const courseId = matchChapter?.params.courseId
    ? Number(matchChapter.params.courseId)
    : null;
  if (activeTab === "kanji") breadcrumb = "Trang chủ / Quản lý Kanji";
  if (activeTab === "conjugations") breadcrumb = "Trang chủ / Quản lý thể chia";
  if (activeTab === "question-bank")
    breadcrumb = "Trang chủ / Ngân hàng câu hỏi";
  if (activeTab === "tests") breadcrumb = "Trang chủ / Bài kiểm tra";
  if (activeTab === "speaking") breadcrumb = "Trang chủ / Luyện nói";
  const chapterId = matchChapter?.params.chapterId
    ? Number(matchChapter.params.chapterId)
    : null;

  return (
    <ModeratorLayout
      activeTab={activeTab === "chapter-detail" ? "courses" : activeTab}
      onSelectTab={handleSelectTab}
      title="Quản trị nội dung"
      breadcrumb={breadcrumb}
    >
      {activeTab === "kanji" && <ModeratorKanjiManagementPage />}
      {matchClasses && <ClassListPage />}
      {matchClassPosts && (
        <PostListPage classId={Number(matchClassPosts.params.classId)} />
      )}
      {matchPostDetail && (
        <PostDetailPage
          classId={Number(matchPostDetail.params.classId)}
          postId={Number(matchPostDetail.params.postId)}
          portal="moderator"
        />
      )}
      {matchClassStudents && (
        <ClassStudentListPage
          classId={Number(matchClassStudents.params.classId)}
        />
      )}
      {activeTab === "conjugations" && <ModeratorConjugationTab />}
      {activeTab === "question-bank" && <QuestionBankTab />}
      {activeTab === "tests" && <TestManagementTab />}
      {activeTab === "speaking" && <ModeratorSpeakingPickerTab />}
      {activeTab === "feedback" && <FeedbackPage portal="moderator" />}
      {activeTab === "courses" && (
        <ModeratorCoursesTab
          onViewChapter={handleViewChapter}
          initialCourseId={Number(searchParams.get("courseId")) || undefined}
        />
      )}
      {activeTab === "chapter-detail" && courseId && chapterId && (
        <ModeratorChapterDetailPage
          key={`${courseId}-${chapterId}`}
          courseId={courseId}
          chapterId={chapterId}
          onBack={handleBackToCourses}
          onChapterLoaded={(detail) => setChapterInfo(detail)}
        />
      )}
    </ModeratorLayout>
  );
}
