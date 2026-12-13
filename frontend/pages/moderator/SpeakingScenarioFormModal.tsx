import { isAxiosError } from "axios";
import { useState } from "react";
import type { FormEvent } from "react";
import {
  createModeratorSpeakingScenario,
  newSpeakingScriptLine,
  updateModeratorSpeakingScenario,
} from "../../clients/moderatorSpeakingApi";
import type {
  ModeratorSpeakingScenario,
  ModeratorSpeakingScenarioInput,
  SpeakingScenarioStatus,
} from "../../clients/moderatorSpeakingApi";
import type { SpeakingScriptLine } from "../../clients/speakingApi";
import "./ModeratorSpeakingScenarioPage.css";

interface SpeakingScenarioFormModalProps {
  chapterId: number;
  scenario?: ModeratorSpeakingScenario;
  onClose: () => void;
  onSaved: (scenario: ModeratorSpeakingScenario) => void;
}

interface FormState {
  title: string;
  situation: string;
  aiRole: string;
  studentRole: string;
  script: SpeakingScriptLine[];
  displayOrder: string;
  status: SpeakingScenarioStatus;
}

function initialForm(scenario?: ModeratorSpeakingScenario): FormState {
  return {
    title: scenario?.title ?? "",
    situation: scenario?.situation ?? "",
    aiRole: scenario?.aiRole ?? "",
    studentRole: scenario?.studentRole ?? "",
    script: scenario?.script.map((line) => ({
      ...line,
      segments: line.segments.map((segment) => ({ ...segment })),
    })) ?? [newSpeakingScriptLine("AI"), newSpeakingScriptLine("STUDENT")],
    displayOrder: scenario ? String(scenario.displayOrder) : "",
    status: scenario?.status ?? "DRAFT",
  };
}

function errorMessage(error: unknown): string {
  if (isAxiosError<{ message?: string }>(error)) {
    const message = error.response?.data?.message;
    if (typeof message === "string" && message.trim()) return message;
    if (error.response?.status)
      return `Không lưu được tình huống (HTTP ${error.response.status}).`;
  }
  return "Không lưu được tình huống. Vui lòng thử lại.";
}

export function SpeakingScenarioFormModal({
  chapterId,
  scenario,
  onClose,
  onSaved,
}: SpeakingScenarioFormModalProps) {
  const [form, setForm] = useState<FormState>(() => initialForm(scenario));
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  // Learners' practice history is tied to the script's line order, so the backend rejects
  // script edits once a scenario has sessions; only the other fields stay editable.
  const sessionCount = scenario?.sessionCount ?? 0;
  const scriptLocked = sessionCount > 0;

  const setLine = (
    index: number,
    update: (line: SpeakingScriptLine) => SpeakingScriptLine,
  ) => {
    setForm((current) => ({
      ...current,
      script: current.script.map((line, lineIndex) =>
        lineIndex === index ? update(line) : line,
      ),
    }));
  };

  const handleSubmit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (saving) return;
    const title = form.title.trim();
    const situation = form.situation.trim();
    const aiRole = form.aiRole.trim();
    const studentRole = form.studentRole.trim();
    if (!title || !situation || !aiRole || !studentRole) {
      setError("Vui lòng nhập tiêu đề, tình huống và cả hai vai.");
      return;
    }
    if (
      form.script.some(
        (line) =>
          !line.translation.trim() ||
          line.segments.length === 0 ||
          line.segments.some((segment) => !segment.text.trim()),
      )
    ) {
      setError("Mỗi lượt thoại cần có nội dung và bản dịch.");
      return;
    }
    if (
      !form.script.some((line) => line.speaker === "AI") ||
      !form.script.some((line) => line.speaker === "STUDENT")
    ) {
      setError("Kịch bản cần có ít nhất một lượt thoại của AI và học viên.");
      return;
    }
    const displayOrder = form.displayOrder.trim()
      ? Number(form.displayOrder)
      : undefined;
    if (
      displayOrder !== undefined &&
      (!Number.isInteger(displayOrder) || displayOrder < 0)
    ) {
      setError("Thứ tự hiển thị phải là số nguyên từ 0 trở lên.");
      return;
    }

    const payload: ModeratorSpeakingScenarioInput = {
      title,
      situation,
      aiRole,
      studentRole,
      script: scriptLocked && scenario ? scenario.script : form.script.map((line) => ({
        ...line,
        translation: line.translation.trim(),
        hint: line.hint?.trim() || undefined,
        segments: line.segments.map((segment) => ({
          ...segment,
          text: segment.text.trim(),
        })),
      })),
      ...(displayOrder === undefined ? {} : { displayOrder }),
      status: form.status,
    };

    setError(null);
    setSaving(true);
    try {
      const saved = scenario
        ? await updateModeratorSpeakingScenario(scenario.id, payload)
        : await createModeratorSpeakingScenario(chapterId, payload);
      onSaved(saved);
    } catch (caughtError) {
      setError(errorMessage(caughtError));
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="modal-overlay" role="presentation">
      <div
        className="modal-card mod-speaking-form"
        role="dialog"
        aria-modal="true"
        aria-labelledby="speaking-scenario-form-title"
      >
        <div className="modal-header">
          <h3 className="modal-title" id="speaking-scenario-form-title">
            {scenario
              ? "Chỉnh sửa tình huống Speaking"
              : "Thêm tình huống Speaking"}
          </h3>
          <button
            type="button"
            className="modal-btn-close"
            onClick={onClose}
            disabled={saving}
            aria-label="Đóng"
          >
            ✕
          </button>
        </div>
        <form className="modal-form-body" onSubmit={handleSubmit}>
          <div className="modal-grid-2">
            <div className="modal-field-group">
              <label className="modal-label" htmlFor="speaking-title">
                Tiêu đề *
              </label>
              <input
                id="speaking-title"
                className="modal-input"
                maxLength={200}
                required
                value={form.title}
                onChange={(event) =>
                  setForm({ ...form, title: event.target.value })
                }
              />
            </div>
            <div className="modal-field-group">
              <label className="modal-label" htmlFor="speaking-status">
                Trạng thái
              </label>
              <select
                id="speaking-status"
                className="modal-input"
                value={form.status}
                onChange={(event) =>
                  setForm({
                    ...form,
                    status: event.target.value as SpeakingScenarioStatus,
                  })
                }
              >
                <option value="DRAFT">Bản nháp</option>
                <option value="PUBLISHED">Đã xuất bản</option>
                <option value="HIDDEN">Ẩn</option>
                <option value="ARCHIVED">Lưu trữ</option>
              </select>
            </div>
          </div>
          <div className="modal-field-group">
            <label className="modal-label" htmlFor="speaking-situation">
              Bối cảnh *
            </label>
            <textarea
              id="speaking-situation"
              className="modal-textarea"
              rows={3}
              required
              value={form.situation}
              onChange={(event) =>
                setForm({ ...form, situation: event.target.value })
              }
            />
          </div>
          <div className="modal-grid-2">
            <div className="modal-field-group">
              <label className="modal-label" htmlFor="speaking-ai-role">
                Vai AI *
              </label>
              <input
                id="speaking-ai-role"
                className="modal-input"
                maxLength={100}
                required
                value={form.aiRole}
                onChange={(event) =>
                  setForm({ ...form, aiRole: event.target.value })
                }
              />
            </div>
            <div className="modal-field-group">
              <label className="modal-label" htmlFor="speaking-student-role">
                Vai học viên *
              </label>
              <input
                id="speaking-student-role"
                className="modal-input"
                maxLength={100}
                required
                value={form.studentRole}
                onChange={(event) =>
                  setForm({ ...form, studentRole: event.target.value })
                }
              />
            </div>
          </div>
          <div className="modal-grid-2">
            <div className="modal-field-group">
              <label className="modal-label" htmlFor="speaking-order">
                Thứ tự hiển thị
              </label>
              <input
                id="speaking-order"
                className="modal-input"
                type="number"
                min={0}
                step={1}
                value={form.displayOrder}
                onChange={(event) =>
                  setForm({ ...form, displayOrder: event.target.value })
                }
              />
            </div>
          </div>

          {scriptLocked && (
            <p className="mod-speaking-notice" role="status">
              Tình huống đã có {sessionCount} phiên luyện tập. Kịch bản bị khóa
              để giữ đúng lịch sử; hãy tạo tình huống mới nếu cần đổi kịch bản.
            </p>
          )}
          <fieldset
            disabled={scriptLocked}
            style={{ border: 0, padding: 0, margin: 0, minWidth: 0 }}
          >
          <div className="mod-speaking-script-heading">
            <div>
              <h4>Kịch bản hội thoại</h4>
              <p>
                Thêm các lượt AI/học viên theo thứ tự. Đánh dấu phần học viên có
                thể tự thay đổi.
              </p>
            </div>
            <button
              type="button"
              className="mod-btn-add mod-speaking-add-line"
              onClick={() =>
                setForm({
                  ...form,
                  script: [...form.script, newSpeakingScriptLine("STUDENT")],
                })
              }
            >
              + Thêm lượt
            </button>
          </div>
          <div className="mod-speaking-script-lines">
            {form.script.map((line, lineIndex) => (
              <section className="mod-speaking-script-line" key={lineIndex}>
                <div className="mod-speaking-line-heading">
                  <strong>Lượt {lineIndex + 1}</strong>
                  <div className="mod-speaking-line-controls">
                    <select
                      className="modal-input"
                      aria-label={`Người nói lượt ${lineIndex + 1}`}
                      value={line.speaker}
                      onChange={(event) =>
                        setLine(lineIndex, (current) => ({
                          ...current,
                          speaker: event.target
                            .value as SpeakingScriptLine["speaker"],
                        }))
                      }
                    >
                      <option value="AI">AI</option>
                      <option value="STUDENT">Học viên</option>
                    </select>
                    <button
                      type="button"
                      className="mod-speaking-text-button"
                      disabled={lineIndex === 0}
                      onClick={() =>
                        setForm((current) => {
                          const script = [...current.script];
                          [script[lineIndex - 1], script[lineIndex]] = [
                            script[lineIndex],
                            script[lineIndex - 1],
                          ];
                          return { ...current, script };
                        })
                      }
                      aria-label={`Chuyển lượt ${lineIndex + 1} lên`}
                    >
                      ↑
                    </button>
                    <button
                      type="button"
                      className="mod-speaking-text-button"
                      disabled={lineIndex === form.script.length - 1}
                      onClick={() =>
                        setForm((current) => {
                          const script = [...current.script];
                          [script[lineIndex], script[lineIndex + 1]] = [
                            script[lineIndex + 1],
                            script[lineIndex],
                          ];
                          return { ...current, script };
                        })
                      }
                      aria-label={`Chuyển lượt ${lineIndex + 1} xuống`}
                    >
                      ↓
                    </button>
                    <button
                      type="button"
                      className="mod-speaking-remove-button"
                      disabled={form.script.length <= 2}
                      onClick={() =>
                        setForm((current) => ({
                          ...current,
                          script: current.script.filter(
                            (_, index) => index !== lineIndex,
                          ),
                        }))
                      }
                    >
                      Xóa lượt
                    </button>
                  </div>
                </div>
                <div className="mod-speaking-segments">
                  {line.segments.map((segment, segmentIndex) => (
                    <div className="mod-speaking-segment" key={segmentIndex}>
                      <input
                        className="modal-input"
                        aria-label={`Đoạn ${segmentIndex + 1}, lượt ${lineIndex + 1}`}
                        placeholder="Nhập nội dung tiếng Nhật"
                        value={segment.text}
                        onChange={(event) =>
                          setLine(lineIndex, (current) => ({
                            ...current,
                            segments: current.segments.map((item, index) =>
                              index === segmentIndex
                                ? { ...item, text: event.target.value }
                                : item,
                            ),
                          }))
                        }
                      />
                      {line.speaker === "STUDENT" && (
                        <label className="mod-speaking-free-label">
                          <input
                            type="checkbox"
                            checked={Boolean(segment.free)}
                            onChange={(event) =>
                              setLine(lineIndex, (current) => ({
                                ...current,
                                segments: current.segments.map((item, index) =>
                                  index === segmentIndex
                                    ? {
                                        ...item,
                                        free: event.target.checked || undefined,
                                      }
                                    : item,
                                ),
                              }))
                            }
                          />
                          Tự thay đổi
                        </label>
                      )}
                      <button
                        type="button"
                        className="mod-speaking-remove-button"
                        disabled={line.segments.length <= 1}
                        onClick={() =>
                          setLine(lineIndex, (current) => ({
                            ...current,
                            segments: current.segments.filter(
                              (_, index) => index !== segmentIndex,
                            ),
                          }))
                        }
                      >
                        Xóa đoạn
                      </button>
                    </div>
                  ))}
                  <button
                    type="button"
                    className="mod-speaking-add-segment"
                    onClick={() =>
                      setLine(lineIndex, (current) => ({
                        ...current,
                        segments: [...current.segments, { text: "" }],
                      }))
                    }
                  >
                    + Thêm đoạn văn bản
                  </button>
                </div>
                <div className="modal-grid-2">
                  <div className="modal-field-group">
                    <label
                      className="modal-label"
                      htmlFor={`speaking-translation-${lineIndex}`}
                    >
                      Bản dịch tiếng Việt *
                    </label>
                    <textarea
                      id={`speaking-translation-${lineIndex}`}
                      className="modal-textarea"
                      rows={2}
                      value={line.translation}
                      onChange={(event) =>
                        setLine(lineIndex, (current) => ({
                          ...current,
                          translation: event.target.value,
                        }))
                      }
                    />
                  </div>
                  <div className="modal-field-group">
                    <label
                      className="modal-label"
                      htmlFor={`speaking-hint-${lineIndex}`}
                    >
                      Gợi ý (không bắt buộc)
                    </label>
                    <textarea
                      id={`speaking-hint-${lineIndex}`}
                      className="modal-textarea"
                      rows={2}
                      value={line.hint ?? ""}
                      onChange={(event) =>
                        setLine(lineIndex, (current) => ({
                          ...current,
                          hint: event.target.value,
                        }))
                      }
                    />
                  </div>
                </div>
              </section>
            ))}
          </div>
          </fieldset>

          {error && (
            <p className="mod-speaking-error" role="alert">
              {error}
            </p>
          )}
          <div className="modal-actions-row">
            <button
              type="button"
              className="btn-modal-cancel"
              onClick={onClose}
              disabled={saving}
            >
              Hủy
            </button>
            <button
              type="submit"
              className="btn-modal-submit"
              disabled={saving}
            >
              {saving
                ? "Đang lưu..."
                : scenario
                  ? "Lưu thay đổi"
                  : "Tạo tình huống"}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
