import { useEffect, useRef, useState, type FormEvent } from "react";
import { isAxiosError } from "axios";
import type { JlptLevel } from "../../clients/courseApi";
import {
  getCourseForEdit,
  saveCourse,
  type CourseInput,
  type CourseStatus,
} from "../../clients/moderatorCourseApi";

export function courseError(error: unknown) {
  if (isAxiosError(error))
    return (
      error.response?.data?.message ||
      error.response?.data?.detail ||
      "Không thể thực hiện thao tác. Vui lòng thử lại."
    );
  return "Không thể thực hiện thao tác. Vui lòng thử lại.";
}
type FieldErrors = Partial<Record<keyof CourseInput, string>>;
export function validateCourse(
  form: Omit<CourseInput, "displayOrder"> & { displayOrder: number | string },
): FieldErrors {
  const errors: FieldErrors = {};
  if (!form.code.trim()) errors.code = "Vui lòng nhập mã khóa học.";
  else if (form.code.length > 20) errors.code = "Mã khóa học tối đa 20 ký tự.";
  else if (!/^ *(?:\p{L}\p{M}*|[0-9])+ *(?![\s\S])/u.test(form.code))
    errors.code =
      "Mã khóa học chỉ được chứa chữ và số, không có khoảng trắng hoặc ký tự đặc biệt.";
  if (!form.name.trim()) errors.name = "Vui lòng nhập tên khóa học.";
  else if (form.name.length > 150)
    errors.name = "Tên khóa học tối đa 150 ký tự.";
  else if (!/^(?:\p{L}\p{M}*|[0-9]| )+(?![\s\S])/u.test(form.name))
    errors.name =
      "Tên khóa học chỉ được chứa chữ, số và khoảng trắng, không có ký tự đặc biệt.";
  if (form.description.length > 10000)
    errors.description = "Mô tả tối đa 10.000 ký tự.";
  const image = form.thumbnailUrl.trim();
  if (form.thumbnailUrl.length > 500)
    errors.thumbnailUrl = "Đường dẫn ảnh tối đa 500 ký tự.";
  else if (image) {
    try {
      const url = new URL(image);
      if (
        !/^https?:$/i.test(url.protocol) ||
        !url.hostname ||
        /\s/.test(image) ||
        !/^https?:\/\/[^/]/i.test(image)
      )
        throw new Error();
    } catch {
      errors.thumbnailUrl =
        "Vui lòng nhập đường dẫn ảnh HTTP hoặc HTTPS hợp lệ.";
    }
  }
  const order = Number(form.displayOrder);
  if (
    String(form.displayOrder).trim() === "" ||
    !Number.isInteger(order) ||
    order < 0 ||
    order > 2147483647
  )
    errors.displayOrder =
      "Thứ tự hiển thị phải là số nguyên từ 0 đến 2.147.483.647.";
  if (!["DRAFT", "PUBLISHED", "HIDDEN", "ARCHIVED"].includes(form.status))
    errors.status = "Vui lòng chọn trạng thái hợp lệ.";
  if (
    form.jlptLevel !== null &&
    !["N5", "N4", "N3", "N2", "N1"].includes(form.jlptLevel)
  )
    errors.jlptLevel = "Vui lòng chọn cấp JLPT hợp lệ.";
  return errors;
}
export function CourseFormModal({
  id,
  onClose,
  onSaved,
}: {
  id: number | null;
  onClose: () => void;
  onSaved: () => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const savingRef = useRef(false);
  const [form, setForm] = useState<CourseInput>({
    jlptLevel: null,
    code: "",
    name: "",
    description: "",
    thumbnailUrl: "",
    displayOrder: 0,
    status: "DRAFT",
  });
  const [orderInput, setOrderInput] = useState("0");
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({});
  const [loaded, setLoaded] = useState(id === null);
  const [loading, setLoading] = useState(id !== null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [retry, setRetry] = useState(0);
  useEffect(() => {
    dialog.current?.showModal();
  }, []);
  useEffect(() => {
    if (id === null) return;
    let active = true;
    setLoading(true);
    setLoaded(false);
    setError("");
    getCourseForEdit(id)
      .then((data) => {
        if (active) {
          setForm({
            ...data,
            jlptLevel: data.jlptLevel ?? null,
            description: data.description || "",
            thumbnailUrl: data.thumbnailUrl || "",
          });
          setOrderInput(String(data.displayOrder));
          setLoaded(true);
        }
      })
      .catch((e) => {
        if (active) setError(courseError(e));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [id, retry]);
  function update<K extends keyof CourseInput>(
    field: K,
    value: CourseInput[K],
  ) {
    setForm((current) => ({ ...current, [field]: value }));
    setFieldErrors((current) => ({ ...current, [field]: undefined }));
  }
  const fieldProps = (field: keyof CourseInput) => ({
    "aria-invalid": !!fieldErrors[field],
    "aria-describedby": fieldErrors[field]
      ? `course-${field}-error`
      : undefined,
  });
  const fieldError = (field: keyof CourseInput) =>
    fieldErrors[field] && (
      <span
        className="course-field-error"
        id={`course-${field}-error`}
        role="alert"
      >
        {fieldErrors[field]}
      </span>
    );
  async function submit(event: FormEvent) {
    event.preventDefault();
    if (savingRef.current || !loaded) return;
    const errors = validateCourse({ ...form, displayOrder: orderInput });
    setFieldErrors(errors);
    setError("");
    if (Object.keys(errors).length) return;
    savingRef.current = true;
    setSaving(true);
    try {
      await saveCourse(id, {
        ...form,
        code: form.code.trim(),
        name: form.name.trim(),
        description: form.description.trim(),
        thumbnailUrl: form.thumbnailUrl.trim(),
        displayOrder: Number(orderInput),
      });
      onSaved();
    } catch (e) {
      if (isAxiosError(e) && e.response?.data?.errors)
        setFieldErrors(e.response.data.errors);
      else setError(courseError(e));
    } finally {
      savingRef.current = false;
      setSaving(false);
    }
  }
  return (
    <dialog
      ref={dialog}
      className="course-form-dialog course-editor-dialog"
      aria-labelledby="course-form-title"
      onCancel={(e) => {
        e.preventDefault();
        if (!savingRef.current) onClose();
      }}
    >
      <form noValidate onSubmit={submit}>
        <h2 id="course-form-title">
          {id === null ? "Thêm khóa học" : "Sửa khóa học"}
        </h2>
        {error && (
          <p role="alert">
            {error}{" "}
            {!loaded && (
              <button type="button" onClick={() => setRetry((n) => n + 1)}>
                Thử lại
              </button>
            )}
          </p>
        )}
        {loading ? (
          <p role="status">Đang tải khóa học…</p>
        ) : (
          <fieldset disabled={saving || !loaded}>
            <label>
              Mã khóa học
              <input
                {...fieldProps("code")}
                autoFocus
                required
                maxLength={20}
                value={form.code}
                onChange={(e) => update("code", e.target.value)}
              />
              {fieldError("code")}
            </label>
            <label>
              Tên khóa học
              <input
                {...fieldProps("name")}
                required
                maxLength={150}
                value={form.name}
                onChange={(e) => update("name", e.target.value)}
              />
              {fieldError("name")}
            </label>
            <label>
              Cấp JLPT
              <select
                {...fieldProps("jlptLevel")}
                value={form.jlptLevel ?? ""}
                onChange={(e) =>
                  update(
                    "jlptLevel",
                    (e.target.value || null) as JlptLevel | null,
                  )
                }
              >
                <option value="">Chưa gán cấp tham chiếu</option>
                {["N5", "N4", "N3", "N2", "N1"].map((level) => (
                  <option key={level} value={level}>
                    {level}
                  </option>
                ))}
              </select>
              {fieldError("jlptLevel")}
              <small className="course-editor-hint">
                Cấp mục tiêu tham chiếu; hoàn thành khóa không đồng nghĩa đạt
                JLPT.
              </small>
            </label>
            <label>
              Thứ tự hiển thị
              <input
                {...fieldProps("displayOrder")}
                type="number"
                min={0}
                max={2147483647}
                step={1}
                required
                value={orderInput}
                onChange={(e) => {
                  setOrderInput(e.target.value);
                  setFieldErrors((current) => ({
                    ...current,
                    displayOrder: undefined,
                  }));
                }}
              />
              {fieldError("displayOrder")}
            </label>
            <label>
              Trạng thái
              <select
                {...fieldProps("status")}
                value={form.status}
                onChange={(e) =>
                  update("status", e.target.value as CourseStatus)
                }
              >
                <option value="DRAFT">Bản nháp</option>
                <option value="PUBLISHED">Đã xuất bản</option>
                <option value="HIDDEN">Đã ẩn</option>
                <option value="ARCHIVED">Đã lưu trữ</option>
              </select>
              {fieldError("status")}
            </label>
            <label>
              Đường dẫn ảnh
              <input
                {...fieldProps("thumbnailUrl")}
                type="url"
                maxLength={500}
                value={form.thumbnailUrl}
                onChange={(e) => update("thumbnailUrl", e.target.value)}
              />
              {fieldError("thumbnailUrl")}
            </label>
            <label className="course-editor-description">
              Mô tả
              <textarea
                {...fieldProps("description")}
                rows={2}
                maxLength={10000}
                value={form.description}
                onChange={(e) => update("description", e.target.value)}
              />
              {fieldError("description")}
            </label>
          </fieldset>
        )}
        <div className="course-list-pagination">
          <button type="button" disabled={saving} onClick={onClose}>
            Hủy
          </button>
          <button disabled={loading || saving || !loaded}>
            {saving ? "Đang lưu…" : "Lưu khóa học"}
          </button>
        </div>
      </form>
    </dialog>
  );
}
