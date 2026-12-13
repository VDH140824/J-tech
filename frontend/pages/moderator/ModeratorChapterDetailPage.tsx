import { useEffect, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { getLessonById, type LessonSummary } from "../../clients/lessonApi";
import { getChapter, getCourse, type ChapterDetail } from "../../clients/courseApi";
import { MODERATOR_SECTIONS, SECTIONS, type LessonSection, type SectionConfig } from "./sectionConfig";
import { ModeratorChapterSkillsOverview } from "./ModeratorChapterSkillsOverview";
import { ModeratorLessonListTab } from "./ModeratorLessonListTab";
import { ModeratorGrammarDetailPage } from "./grammar/ModeratorGrammarDetailPage";
import { GrammarQuestionListPage } from "./grammar/GrammarQuestionListPage";
import { ModeratorGrammarListPage } from "./ModeratorGrammarListPage";
import { ModeratorVocabularyLessonPage } from "./vocabulary/ModeratorVocabularyLessonPage";
import { VocabularyChapterFlashcards } from "./vocabulary/VocabularyChapterFlashcards";
import { VocabularyChapterTestPage } from "./vocabulary/VocabularyChapterTestPage";
import { ModeratorSkillItemListPage } from "./ModeratorSkillItemListPage";
import { ModeratorKanjiPage } from "./kanji/ModeratorKanjiPage";
import { ModeratorKanjiTestPage } from "./kanji/ModeratorKanjiTestPage";
import { StudentKanjiFlashcardPage } from "../home/StudentKanjiFlashcardPage";
import { ModeratorSpeakingScenarioPage } from "./ModeratorSpeakingScenarioPage";

// Re-export for external consumers
export { SECTIONS, type LessonSection, type SectionConfig };

export interface ModeratorChapterDetailPageProps {
  courseId: number;
  chapterId: number;
  initialCourseName?: string;
  initialChapterNo?: number;
  initialChapterTitle?: string;
  onBack: () => void;
  onChapterLoaded?: (chapter: ChapterDetail) => void;
}

export function ModeratorChapterDetailPage({
  courseId,
  chapterId,
  initialCourseName,
  initialChapterNo,
  initialChapterTitle,
  onBack,
  onChapterLoaded,
}: ModeratorChapterDetailPageProps) {
  const [searchParams, setSearchParams] = useSearchParams();

  // State to hold chapter and course information
  const [chapterDetail, setChapterDetail] = useState<ChapterDetail | null>(null);

  useEffect(() => {
    let isMounted = true;

    // Try getChapter first, fallback to getCourse, then default fallback
    getChapter(courseId, chapterId)
      .then((data) => {
        if (!isMounted) return;
        setChapterDetail(data);
        onChapterLoaded?.(data);
      })
      .catch(() => {
        return getCourse(courseId)
          .then((course) => {
            const ch = course?.chapters?.find((c) => c.id === chapterId);
            const fallback: ChapterDetail = {
              id: chapterId,
              chapterNo: ch?.chapterNo || chapterId,
              title: ch?.title || `Chương ${chapterId}`,
              description: ch?.description,
              courseId: courseId,
              courseName: course?.name || `Nhật ${courseId}`,
              courseCode: course?.code || "JPD",
            };
            if (!isMounted) return;
            setChapterDetail(fallback);
            onChapterLoaded?.(fallback);
          })
          .catch(() => {
            const safeDefault: ChapterDetail = {
              id: chapterId,
              chapterNo: chapterId,
              title: `Chương ${chapterId}`,
              courseId: courseId,
              courseName: `Nhật ${courseId}`,
              courseCode: `JPD11${courseId}`,
            };
            if (!isMounted) return;
            setChapterDetail(safeDefault);
            onChapterLoaded?.(safeDefault);
          });
      });

    return () => {
      isMounted = false;
    };
  }, [courseId, chapterId]);

  const showingSpeaking = searchParams.get("speakingView") === "1";
  const skillFromUrl = searchParams.get("skill");
  const activeConfig = showingSpeaking
    ? undefined
    : MODERATOR_SECTIONS.find((section) => section.key === skillFromUrl);
  const selectedSection = activeConfig?.key;

  const handleSelectSection = (sec: LessonSection | null) => {
    if (sec) {
      setSearchParams(
        (prev) => {
          const next = new URLSearchParams(prev);
          next.set("skill", sec);
          next.delete("kanjiChapterView");
          next.delete("lessonId");
          next.delete("grammarId");
          next.delete("questionList");
          next.delete("speakingView");
          return next;
        },
        { replace: true },
      );
    } else {
      setSearchParams(
        (prev) => {
          const next = new URLSearchParams(prev);
          next.delete("skill");
          next.delete("kanjiChapterView");
          next.delete("lessonId");
          next.delete("grammarId");
          next.delete("questionList");
          next.delete("speakingView");
          return next;
        },
        { replace: true },
      );
    }
  };

  // Only show lesson sub-items if lessonId is explicitly in URL query
  const lessonIdParam = skillFromUrl === "reading" ? null : searchParams.get("lessonId");
  const [activeLessonForItems, setActiveLessonForItemsState] = useState<LessonSummary | null>(
    () => {
      if (!lessonIdParam) return null;
      const saved = sessionStorage.getItem("moderator-active-lesson");
      if (saved) {
        try {
          const item = JSON.parse(saved) as LessonSummary;
          if (String(item.id) === lessonIdParam) return item;
        } catch {
          return null;
        }
      }
      return null;
    },
  );

  const [lessonLoading, setLessonLoading] = useState(false);
  const [lessonError, setLessonError] = useState("");
  const [lessonRetry, setLessonRetry] = useState(0);
  useEffect(() => {
    let active = true;
    setLessonError("");
    setActiveLessonForItemsState(null);
    if (!lessonIdParam || activeConfig?.key === "kanji") { setLessonLoading(false); return; }
    const id = Number(lessonIdParam);
    if (!Number.isSafeInteger(id) || id <= 0) { setLessonError("Bài học không hợp lệ."); return; }
    setLessonLoading(true);
    getLessonById(id).then(lesson => {
      if (!active) return;
      if (lesson.chapterId !== chapterId || (activeConfig && lesson.skillType !== activeConfig.skillType)) {
        setLessonError("Bài học không thuộc chương hoặc kỹ năng đã chọn."); return;
      }
      setActiveLessonForItemsState(lesson);
    }).catch(() => { if (active) setLessonError("Không thể tải bài học. Vui lòng thử lại."); })
      .finally(() => { if (active) setLessonLoading(false); });
    return () => { active = false; };
  }, [lessonIdParam, chapterId, activeConfig, lessonRetry]);

  // Sync if lessonId in URL is removed (e.g. user pressed back)
  useEffect(() => {
    if (!lessonIdParam) {
      setActiveLessonForItemsState(null);
    }
  }, [lessonIdParam]);

  const handleViewLessonItems = (lesson: LessonSummary | null) => {
    setActiveLessonForItemsState(lesson);
    if (lesson) {
      sessionStorage.setItem("moderator-active-lesson", JSON.stringify(lesson));
      setSearchParams(
        (prev) => {
          const next = new URLSearchParams(prev);
          next.set("lessonId", String(lesson.id));
          next.delete("kanjiChapterView");
          next.delete("grammarId");
          next.delete("questionList");
          next.delete("vocabTab");
          return next;
        },
        { replace: true },
      );
    } else {
      sessionStorage.removeItem("moderator-active-lesson");
      setSearchParams(
        (prev) => {
          const next = new URLSearchParams(prev);
          next.delete("lessonId");
          next.delete("grammarId");
          next.delete("questionList");
          next.delete("vocabTab");
          return next;
        },
        { replace: true },
      );
    }
  };

  const courseName = chapterDetail?.courseName || initialCourseName || `Nhật ${courseId}`;
  const chapterNo = chapterDetail?.chapterNo || initialChapterNo || chapterId;
  const chapterTitle = chapterDetail?.title || initialChapterTitle || `Chương ${chapterNo}`;
  const grammarIdParam = searchParams.get("grammarId");
  const grammarId = grammarIdParam && /^\d+$/.test(grammarIdParam) ? Number(grammarIdParam) : null;

  if (showingSpeaking) {
    return (
      <ModeratorSpeakingScenarioPage
        key={chapterId}
        chapterId={chapterId}
        courseName={courseName}
        chapterNo={chapterNo}
        chapterTitle={chapterTitle}
        onBack={() => {
          setSearchParams((previous) => {
            const next = new URLSearchParams(previous);
            next.delete("speakingView");
            return next;
          }, { replace: true });
        }}
      />
    );
  }

  // Show the selected lesson's grammar detail directly.
  if (selectedSection !== "kanji" && lessonIdParam && (lessonLoading || lessonError)) {
    return <div className="admin-page-container">
      <button className="mod-btn-back" onClick={() => handleViewLessonItems(null)}>← Danh sách bài học</button>
      {lessonLoading ? <p role="status">Đang tải bài học…</p> : <p role="alert">{lessonError} <button onClick={() => setLessonRetry(n => n + 1)}>Thử lại</button></p>}
    </div>;
  }
  const setChapterView = (view: string | null) =>
    setSearchParams(
      (previous) => {
        const next = new URLSearchParams(previous);
        next.delete("lessonId");
        next.delete("vocabTab");
        next.delete("speakingView");
        const key=activeConfig?.key==="kanji" ? "kanjiChapterView" : "vocabChapterView";
        next.delete("kanjiChapterView");next.delete("vocabChapterView");
        if (view) next.set(key, view);
        return next;
      },
      { replace: true },
    );
  if(activeConfig?.key==="kanji" && searchParams.get("kanjiChapterView")==="flashcards")
    return <StudentKanjiFlashcardPage key={chapterId} chapterId={chapterId} chapterNo={chapterNo} readOnly onBack={()=>setChapterView(null)}/>;
  if(activeConfig?.key==="kanji" && searchParams.get("kanjiChapterView")==="test")
    return <ModeratorKanjiTestPage key={chapterId} chapterId={chapterId} chapterNo={chapterNo} onBack={()=>setChapterView(null)}/>;
  if (activeConfig?.key === "kanji") {
    return <ModeratorKanjiPage key={chapterId} chapterId={chapterId} courseName={courseName} chapterNo={chapterNo} chapterTitle={chapterTitle}
      onBack={() => handleSelectSection(null)} onSelectSection={handleSelectSection} />;
  }
  if (activeConfig?.key === "vocabulary" && searchParams.get("vocabChapterView") === "flashcards") {
    return (
      <VocabularyChapterFlashcards
        chapterId={chapterId}
        chapterNo={chapterNo}
        courseName={courseName}
        onBack={() => setChapterView(null)}
      />
    );
  }
  if (activeConfig?.key === "vocabulary" && searchParams.get("vocabChapterView") === "test") {
    return (
      <VocabularyChapterTestPage
        chapterId={chapterId}
        chapterNo={chapterNo}
        courseName={courseName}
        onBack={() => setChapterView(null)}
      />
    );
  }

  if (lessonIdParam && activeConfig?.key === "vocabulary") {
    return (
      <ModeratorVocabularyLessonPage
        key={lessonIdParam}
        lessonId={Number(lessonIdParam)}
        chapterId={chapterId}
        courseName={courseName}
        chapterNo={chapterNo}
        chapterTitle={chapterTitle}
        onBack={() => handleViewLessonItems(null)}
      />
    );
  }

  // 1. SUB-PAGE: LIST OF ITEMS FOR A SPECIFIC LESSON (e.g. list_grammar)
  // ONLY render when lessonId is in URL and activeLessonForItems exists
  if (lessonIdParam && activeLessonForItems && activeConfig) {
    if (activeConfig.key === "grammar") {
      if (searchParams.get("questionList") === "1" && grammarId != null && grammarId > 0) {
        return (
          <GrammarQuestionListPage
            key={grammarId}
            grammarId={grammarId}
            courseName={courseName}
            chapterNo={chapterNo}
            lessonTitle={activeLessonForItems.title}
            lessonId={activeLessonForItems.id}
            onBack={() => {
              setSearchParams((prev) => {
                const next = new URLSearchParams(prev);
                next.delete("questionList");
                return next;
              });
            }}
          />
        );
      }
      return (
        <ModeratorGrammarDetailPage
          grammarId={grammarId}
          courseName={courseName}
          chapterNo={chapterNo}
          lesson={activeLessonForItems}
          onSelectGrammar={(id) => setSearchParams((prev) => {
            const next = new URLSearchParams(prev);
            if (id == null) next.delete("grammarId");
            else next.set("grammarId", String(id));
            return next;
          }, { replace: true })}
          onViewQuestions={(selectedGrammarId) => {
            setSearchParams((prev) => {
              const next = new URLSearchParams(prev);
              next.set("grammarId", String(selectedGrammarId));
              next.set("questionList", "1");
              return next;
            });
          }}
          onBack={() => handleViewLessonItems(null)}
        />
      );
    } else {
      return (
        <ModeratorSkillItemListPage
          skillType={activeConfig.skillType}
          skillLabel={activeConfig.label}
          skillIcon={activeConfig.icon}
          skillColor={activeConfig.color}
          courseName={courseName}
          chapterNo={chapterNo}
          chapterTitle={chapterTitle}
          lesson={activeLessonForItems}
          onBack={() => handleViewLessonItems(null)}
        />
      );
    }
  }

  // 2. VIEW 1 (Ảnh 2): SKILL OVERVIEW
  if (!selectedSection) {
    return (
      <ModeratorChapterSkillsOverview
        courseName={courseName}
        chapterNo={chapterNo}
        chapterTitle={chapterTitle}
        onSelectSkill={(secKey) => handleSelectSection(secKey)}
        onBack={onBack}
        onManageSpeaking={() => {
          setSearchParams((previous) => {
            const next = new URLSearchParams(previous);
            next.delete("skill");
            next.delete("lessonId");
            next.delete("grammarId");
            next.delete("questionList");
            next.set("speakingView", "1");
            return next;
          }, { replace: true });
        }}
      />
    );
  }

  // 3. VIEW 2 (Ảnh 3): LESSON MANAGEMENT TABLE & CRUD (Bảng bài học trong database)
  return (
    <ModeratorLessonListTab
      courseId={courseId}
      courseName={courseName}
      chapterId={chapterId}
      chapterNo={chapterNo}
      chapterTitle={chapterTitle}
      selectedSection={selectedSection}
      onSelectSection={(secKey) => handleSelectSection(secKey)}
      onBackToOverview={() => handleSelectSection(null)}
      onViewLessonItems={(lesson) => handleViewLessonItems(lesson)}
      onOpenChapterFlashcards={() => setChapterView("flashcards")}
      onOpenChapterTest={() => setChapterView("test")}
    />
  );
}
