import { isAxiosError } from "axios";
import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { createStudyTimer } from "../../clients/gameApi";
import {
  getStudentVocabularyExercise,
  exerciseError,
  submitStudentVocabularyExercise,
  type StudentVocabularyExercise,
} from "../../clients/vocabularyExerciseApi";
import { VocabularyExerciseSheet } from "../moderator/vocabulary/VocabularyExerciseTab";
import "../moderator/vocabulary/VocabularyExercises.css";

export function StudentVocabularyExerciseTab({ lessonId, onBack }: {
  lessonId: number;
  onBack: () => void;
}) {
  const queryClient = useQueryClient();
  const [exercise, setExercise] = useState<StudentVocabularyExercise | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [reload, setReload] = useState(0);
  const finishTiming = useRef<ReturnType<typeof createStudyTimer>>();

  useEffect(() => {
    const request = new AbortController();
    setLoading(true);
    setError("");
    getStudentVocabularyExercise(lessonId, request.signal)
      .then(data => {
        if (request.signal.aborted) return;
        finishTiming.current = createStudyTimer();
        setExercise(data);
      })
      .catch((failure) => {
        if (request.signal.aborted) return;
        setExercise(null);
        if (!isAxiosError(failure) || failure.response?.status !== 404) {
          setError(exerciseError(failure));
        }
      })
      .finally(() => {
        if (!request.signal.aborted) setLoading(false);
      });
    return () => request.abort();
  }, [lessonId, reload]);

  if (loading) return <div className="admin-loading-state" role="status">Đang tải bài tập...</div>;
  if (error) return (
    <div className="admin-empty-state" role="alert">
      <p>{error}</p>
      <button className="mod-btn-back" onClick={() => setReload((value) => value + 1)}>Thử lại</button>
    </div>
  );
  if (!exercise?.questions.length) return (
    <div className="admin-empty-state">Bài học này chưa có bài tập.</div>
  );
  return (
    <VocabularyExerciseSheet
      key={exercise.questions.map((question) => question.id).join("-")}
      sheet={{ lessonId: exercise.id, title: exercise.title, questions: exercise.questions }}
      student
      onBack={onBack}
      onRestart={() => setReload((value) => value + 1)}
      grade={async (answers) => {
        const result = await submitStudentVocabularyExercise(exercise, answers, finishTiming.current?.());
        void queryClient.invalidateQueries({ queryKey: ["streak"] });
        return result;
      }}
    />
  );
}
