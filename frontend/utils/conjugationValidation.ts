// Kiểm tra loại ký tự cho màn Quản lý thể chia. Giữ giống hằng số trong ConjugationFormServiceImpl.java
// (backend kiểm tra lại, câu báo lỗi giống nhau).

/** Chữ Nhật: Hiragana, Katakana, Kanji và dấu lặp 々. */
const JP = "\\u3040-\\u30FF\\u3400-\\u4DBF\\u4E00-\\u9FFF\\u3005";

const CODE = /^[A-Z0-9_]+$/;
const NAME_VI = /^(?=.*\p{L})[\p{L}\p{M}\p{N} ().,\-/]+$/u;
const NAME_JP = new RegExp(`^(?=.*[${JP}])[${JP}0-9０-９ ()（）・]+$`, "u");
const HAS_JP = new RegExp(`[${JP}]`, "u");
const VERB = new RegExp(`^[${JP}]*[うくぐすつぬぶむる]$`, "u");
const READING = /^[ぁ-ゟ]+$/u;
const JP_ONLY = new RegExp(`^[${JP}]+$`, "u");
const MEANING = /^(?=.*\p{L})[\p{L}\p{M}\p{N} ().,;\-/]+$/u;

export const VALIDATION_MESSAGES = {
  code: "Mã thể chia chỉ gồm chữ in hoa không dấu, số và dấu gạch dưới (ví dụ TE_FORM).",
  nameVi: "Tên tiếng Việt chỉ gồm chữ, số, dấu cách và các dấu ( ) . , - /.",
  nameJp: "Tên tiếng Nhật phải viết bằng chữ Nhật (Hiragana, Katakana hoặc Kanji), ví dụ て形.",
  verb: "Động từ phải viết bằng chữ Nhật ở thể từ điển (kết thúc bằng う, く, ぐ, す, つ, ぬ, ぶ, む, る), ví dụ 書く.",
  reading: "Cách đọc chỉ gồm chữ Hiragana, ví dụ かく.",
  meaningVi: "Nghĩa tiếng Việt chỉ gồm chữ, số, dấu cách và các dấu ( ) . , ; - /.",
  correctAnswer: "Đáp án đúng chỉ gồm chữ Nhật, ví dụ 書いて.",
  acceptedAnswers: "Cách viết khác chỉ gồm chữ Nhật, ví dụ かいて.",
  options: "Phương án nhiễu chỉ gồm chữ Nhật, ví dụ 書きて.",
} as const;

export const isValidCode = (v: string) => CODE.test(v.trim());
export const isValidNameVi = (v: string) => NAME_VI.test(v.trim());
export const isValidNameJp = (v: string) => NAME_JP.test(v.trim());
export const isValidVerb = (v: string) => VERB.test(v.trim());
export const isValidReading = (v: string) => READING.test(v.trim());
export const isValidMeaning = (v: string) => MEANING.test(v.trim());
export const isJapaneseOnly = (v: string) => JP_ONLY.test(v.trim());
export const hasJapanese = (v: string) => HAS_JP.test(v);

/** Quy tắc một nhóm phải có ví dụ bằng chữ Nhật (ví dụ 書く → 書きます). */
export const ruleMessage = (groupLabel: string) =>
  `Quy tắc ${groupLabel} phải có ví dụ bằng chữ Nhật, ví dụ 書く → 書きます.`;
