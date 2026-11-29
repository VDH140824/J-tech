/**
 * Dữ liệu tĩnh cho màn Bảng chữ cái (Hiragana / Katakana).
 * Chỉ lưu Hiragana; Katakana suy ra bằng cách cộng 0x60 vào mã Unicode.
 */
export type KanaScript = "hiragana" | "katakana";
export type KanaGroup = "basic" | "dakuten" | "yoon";

export interface KanaItem {
  id: string;
  romaji: string;
  hiragana: string;
  row: number;
  /** Số nét (chỉ có ở nhóm cơ bản). */
  strokesHiragana?: number;
  strokesKatakana?: number;
  isYoon?: boolean;
}

export interface KanaGroupInfo {
  key: KanaGroup;
  name: string;
  columns: number;
  headers: string[];
  /** null = ô trống trong bảng (vd. yi, ye, wu). */
  cells: (KanaItem | null)[];
}

export interface KanaExample {
  word: string;
  meaning: string;
}

export function toKatakana(text: string): string {
  return [...text]
    .map((c) => {
      const code = c.charCodeAt(0);
      return code >= 0x3041 && code <= 0x3096 ? String.fromCharCode(code + 0x60) : c;
    })
    .join("");
}

export function displayKana(item: KanaItem, script: KanaScript): string {
  return script === "hiragana" ? item.hiragana : toKatakana(item.hiragana);
}

const BASIC_ROMAJI = [
  ["a", "i", "u", "e", "o"],
  ["ka", "ki", "ku", "ke", "ko"],
  ["sa", "shi", "su", "se", "so"],
  ["ta", "chi", "tsu", "te", "to"],
  ["na", "ni", "nu", "ne", "no"],
  ["ha", "hi", "fu", "he", "ho"],
  ["ma", "mi", "mu", "me", "mo"],
  ["ya", "", "yu", "", "yo"],
  ["ra", "ri", "ru", "re", "ro"],
  ["wa", "", "", "", "wo"],
  ["n", "", "", "", ""],
];
const BASIC_HIRAGANA = "あいうえおかきくけこさしすせそたちつてとなにぬねのはひふへほまみむめもや ゆ よらりるれろわ   をん    ";
const STROKES_H = [3,2,2,2,3,3,4,1,3,2,3,1,2,3,1,4,2,1,1,2,4,3,2,2,1,3,1,4,1,4,3,2,3,2,3,3,2,2,2,2,1,2,1,2,3,1];
const STROKES_K = [2,2,3,3,3,2,3,2,3,2,3,3,2,2,2,3,3,3,3,2,2,2,2,4,1,2,2,1,1,4,2,3,2,2,3,2,2,3,2,2,2,1,3,2,3,2];

export const ROW_NAMES = ["あ", "か", "さ", "た", "な", "は", "ま", "や", "ら", "わ", "ん"];

const DAKUTEN_ROMAJI = [
  ["ga", "gi", "gu", "ge", "go"],
  ["za", "ji", "zu", "ze", "zo"],
  ["da", "ji", "zu", "de", "do"],
  ["ba", "bi", "bu", "be", "bo"],
  ["pa", "pi", "pu", "pe", "po"],
];
const DAKUTEN_HIRAGANA = "がぎぐげござじずぜぞだぢづでどばびぶべぼぱぴぷぺぽ";

const YOON_ROMAJI = [
  ["kya", "kyu", "kyo"], ["sha", "shu", "sho"], ["cha", "chu", "cho"], ["nya", "nyu", "nyo"],
  ["hya", "hyu", "hyo"], ["mya", "myu", "myo"], ["rya", "ryu", "ryo"], ["gya", "gyu", "gyo"],
  ["ja", "ju", "jo"], ["bya", "byu", "byo"], ["pya", "pyu", "pyo"],
];
const YOON_BASE = "きしちにひみりぎじびぴ";
const SMALL_Y = ["ゃ", "ゅ", "ょ"];

function buildBasic(): (KanaItem | null)[] {
  const cells: (KanaItem | null)[] = [];
  let index = 0;
  let strokeIndex = 0;
  BASIC_ROMAJI.forEach((row, rowIndex) =>
    row.forEach((romaji) => {
      const char = BASIC_HIRAGANA[index++];
      if (romaji && char.trim()) {
        cells.push({
          id: `basic-${romaji}`,
          romaji,
          hiragana: char,
          row: rowIndex,
          strokesHiragana: STROKES_H[strokeIndex],
          strokesKatakana: STROKES_K[strokeIndex],
        });
        strokeIndex++;
      } else {
        cells.push(null);
      }
    }),
  );
  return cells;
}

function buildDakuten(): KanaItem[] {
  return DAKUTEN_ROMAJI.flatMap((row, rowIndex) =>
    row.map((romaji, col) => ({
      id: `dakuten-${rowIndex}-${col}`,
      romaji,
      hiragana: DAKUTEN_HIRAGANA[rowIndex * 5 + col],
      row: rowIndex,
    })),
  );
}

function buildYoon(): KanaItem[] {
  return YOON_ROMAJI.flatMap((row, rowIndex) =>
    row.map((romaji, col) => ({
      id: `yoon-${rowIndex}-${col}`,
      romaji,
      hiragana: YOON_BASE[rowIndex] + SMALL_Y[col],
      row: rowIndex,
      isYoon: true,
    })),
  );
}

export const KANA_GROUPS: KanaGroupInfo[] = [
  { key: "basic", name: "Cơ bản", columns: 5, headers: ["a", "i", "u", "e", "o"], cells: buildBasic() },
  { key: "dakuten", name: "Biến âm", columns: 5, headers: ["a", "i", "u", "e", "o"], cells: buildDakuten() },
  { key: "yoon", name: "Âm ghép", columns: 3, headers: ["ya", "yu", "yo"], cells: buildYoon() },
];

export const EXAMPLES: Record<KanaScript, Record<string, KanaExample>> = {
  hiragana: {
    a: { word: "あめ", meaning: "mưa" }, i: { word: "いぬ", meaning: "con chó" }, u: { word: "うみ", meaning: "biển" },
    e: { word: "えき", meaning: "nhà ga" }, o: { word: "おちゃ", meaning: "trà" },
    ka: { word: "かさ", meaning: "cái ô" }, ki: { word: "きって", meaning: "tem thư" }, ku: { word: "くつ", meaning: "giày" },
    ke: { word: "けいたい", meaning: "điện thoại di động" }, ko: { word: "こども", meaning: "trẻ em" },
    sa: { word: "さかな", meaning: "con cá" }, shi: { word: "しお", meaning: "muối" }, su: { word: "すし", meaning: "sushi" },
    se: { word: "せんせい", meaning: "giáo viên" }, so: { word: "そら", meaning: "bầu trời" },
    ta: { word: "たまご", meaning: "trứng" }, chi: { word: "ちず", meaning: "bản đồ" }, tsu: { word: "つくえ", meaning: "bàn học" },
    te: { word: "てがみ", meaning: "lá thư" }, to: { word: "とけい", meaning: "đồng hồ" },
    na: { word: "なつ", meaning: "mùa hè" }, ni: { word: "にく", meaning: "thịt" }, nu: { word: "ぬの", meaning: "vải" },
    ne: { word: "ねこ", meaning: "con mèo" }, no: { word: "のみもの", meaning: "đồ uống" },
    ha: { word: "はな", meaning: "bông hoa" }, hi: { word: "ひと", meaning: "người" }, fu: { word: "ふね", meaning: "con thuyền" },
    he: { word: "へや", meaning: "căn phòng" }, ho: { word: "ほん", meaning: "quyển sách" },
    ma: { word: "まど", meaning: "cửa sổ" }, mi: { word: "みず", meaning: "nước" }, mu: { word: "むし", meaning: "côn trùng" },
    me: { word: "めがね", meaning: "kính mắt" }, mo: { word: "もり", meaning: "khu rừng" },
    ya: { word: "やま", meaning: "núi" }, yu: { word: "ゆき", meaning: "tuyết" }, yo: { word: "よる", meaning: "buổi tối" },
    ra: { word: "らいねん", meaning: "năm sau" }, ri: { word: "りんご", meaning: "quả táo" }, ru: { word: "るす", meaning: "vắng nhà" },
    re: { word: "れきし", meaning: "lịch sử" }, ro: { word: "ろうか", meaning: "hành lang" },
    wa: { word: "わたし", meaning: "tôi" }, wo: { word: "ほんをよむ", meaning: "đọc sách (trợ từ を)" }, n: { word: "みかん", meaning: "quả quýt" },
  },
  katakana: {
    a: { word: "アイス", meaning: "kem" }, i: { word: "インク", meaning: "mực" }, u: { word: "ウイルス", meaning: "vi-rút" },
    e: { word: "エアコン", meaning: "điều hòa" }, o: { word: "オレンジ", meaning: "quả cam" },
    ka: { word: "カメラ", meaning: "máy ảnh" }, ki: { word: "キロ", meaning: "ki-lô" }, ku: { word: "クラス", meaning: "lớp học" },
    ke: { word: "ケーキ", meaning: "bánh kem" }, ko: { word: "コーヒー", meaning: "cà phê" },
    sa: { word: "サラダ", meaning: "salad" }, shi: { word: "シャツ", meaning: "áo sơ mi" }, su: { word: "スキー", meaning: "trượt tuyết" },
    se: { word: "セーター", meaning: "áo len" }, so: { word: "ソファ", meaning: "ghế sofa" },
    ta: { word: "タクシー", meaning: "taxi" }, chi: { word: "チーズ", meaning: "phô mai" }, tsu: { word: "ツアー", meaning: "chuyến du lịch" },
    te: { word: "テレビ", meaning: "tivi" }, to: { word: "トマト", meaning: "cà chua" },
    na: { word: "ナイフ", meaning: "con dao" }, ni: { word: "ニュース", meaning: "tin tức" }, nu: { word: "ヌードル", meaning: "mì sợi" },
    ne: { word: "ネクタイ", meaning: "cà vạt" }, no: { word: "ノート", meaning: "quyển vở" },
    ha: { word: "ハンバーガー", meaning: "hamburger" }, hi: { word: "ヒーター", meaning: "máy sưởi" }, fu: { word: "フォーク", meaning: "cái nĩa" },
    he: { word: "ヘリコプター", meaning: "trực thăng" }, ho: { word: "ホテル", meaning: "khách sạn" },
    ma: { word: "マスク", meaning: "khẩu trang" }, mi: { word: "ミルク", meaning: "sữa" }, mu: { word: "ムード", meaning: "tâm trạng" },
    me: { word: "メール", meaning: "email" }, mo: { word: "モデル", meaning: "người mẫu" },
    ya: { word: "タイヤ", meaning: "lốp xe" }, yu: { word: "ユニフォーム", meaning: "đồng phục" }, yo: { word: "ヨーグルト", meaning: "sữa chua" },
    ra: { word: "ラジオ", meaning: "radio" }, ri: { word: "リボン", meaning: "ruy băng" }, ru: { word: "ルール", meaning: "luật lệ" },
    re: { word: "レモン", meaning: "quả chanh" }, ro: { word: "ロボット", meaning: "rô-bốt" },
    wa: { word: "ワイン", meaning: "rượu vang" }, wo: { word: "ヲ", meaning: "gần như không dùng" }, n: { word: "パン", meaning: "bánh mì" },
  },
};

/** Ví dụ cho Biến âm và Âm ghép, khóa theo chữ Hiragana (ji/zu có 2 chữ nên không khóa theo romaji). */
export const EXTRA_EXAMPLES: Record<KanaScript, Record<string, KanaExample>> = {
  hiragana: {
    "が": { word: "がっこう", meaning: "trường học" },
    "ぎ": { word: "ぎんこう", meaning: "ngân hàng" },
    "ぐ": { word: "かぐ", meaning: "đồ nội thất" },
    "げ": { word: "げんき", meaning: "khỏe mạnh" },
    "ご": { word: "ごはん", meaning: "cơm" },
    "ざ": { word: "ざっし", meaning: "tạp chí" },
    "じ": { word: "じしょ", meaning: "từ điển" },
    "ず": { word: "すずしい", meaning: "mát mẻ" },
    "ぜ": { word: "ぜんぶ", meaning: "tất cả" },
    "ぞ": { word: "ぞう", meaning: "con voi" },
    "だ": { word: "だいがく", meaning: "đại học" },
    "ぢ": { word: "はなぢ", meaning: "chảy máu cam" },
    "づ": { word: "つづく", meaning: "tiếp tục" },
    "で": { word: "でんわ", meaning: "điện thoại" },
    "ど": { word: "どようび", meaning: "thứ Bảy" },
    "ば": { word: "ばんごはん", meaning: "bữa tối" },
    "び": { word: "びょういん", meaning: "bệnh viện" },
    "ぶ": { word: "ぶたにく", meaning: "thịt lợn" },
    "べ": { word: "べんきょう", meaning: "học tập" },
    "ぼ": { word: "ぼうし", meaning: "cái mũ" },
    "ぱ": { word: "かんぱい", meaning: "cạn ly" },
    "ぴ": { word: "えんぴつ", meaning: "bút chì" },
    "ぷ": { word: "てんぷら", meaning: "tempura" },
    "ぺ": { word: "ぺらぺら", meaning: "nói trôi chảy" },
    "ぽ": { word: "さんぽ", meaning: "đi dạo" },
    "きゃ": { word: "おきゃくさん", meaning: "khách hàng" },
    "きゅ": { word: "きゅうり", meaning: "dưa chuột" },
    "きょ": { word: "きょう", meaning: "hôm nay" },
    "しゃ": { word: "しゃしん", meaning: "bức ảnh" },
    "しゅ": { word: "しゅくだい", meaning: "bài tập về nhà" },
    "しょ": { word: "としょかん", meaning: "thư viện" },
    "ちゃ": { word: "おちゃ", meaning: "trà" },
    "ちゅ": { word: "ちゅうごく", meaning: "Trung Quốc" },
    "ちょ": { word: "ちょっと", meaning: "một chút" },
    "にゃ": { word: "こんにゃく", meaning: "khoai nưa (konnyaku)" },
    "にゅ": { word: "ぎゅうにゅう", meaning: "sữa bò" },
    "にょ": { word: "にょうぼう", meaning: "vợ (cách nói cũ)" },
    "ひゃ": { word: "ひゃく", meaning: "một trăm" },
    "ひゅ": { word: "ひゅうひゅう", meaning: "tiếng gió rít" },
    "ひょ": { word: "ひょう", meaning: "bảng biểu" },
    "みゃ": { word: "みゃく", meaning: "mạch (máu)" },
    "みゅ": { word: "みゅ", meaning: "hiếm gặp trong từ vựng thường dùng" },
    "みょ": { word: "みょうじ", meaning: "họ (tên họ)" },
    "りゃ": { word: "しょうりゃく", meaning: "lược bớt" },
    "りゅ": { word: "りゅうがくせい", meaning: "du học sinh" },
    "りょ": { word: "りょこう", meaning: "du lịch" },
    "ぎゃ": { word: "ぎゃく", meaning: "ngược lại" },
    "ぎゅ": { word: "ぎゅうにく", meaning: "thịt bò" },
    "ぎょ": { word: "きんぎょ", meaning: "cá vàng" },
    "じゃ": { word: "じゃがいも", meaning: "khoai tây" },
    "じゅ": { word: "じゅぎょう", meaning: "giờ học" },
    "じょ": { word: "じょせい", meaning: "phụ nữ" },
    "びゃ": { word: "さんびゃく", meaning: "ba trăm" },
    "びゅ": { word: "びゅうびゅう", meaning: "tiếng gió vù vù" },
    "びょ": { word: "びょういん", meaning: "bệnh viện" },
    "ぴゃ": { word: "はっぴゃく", meaning: "tám trăm" },
    "ぴゅ": { word: "ぴゅ", meaning: "hiếm gặp trong từ vựng thường dùng" },
    "ぴょ": { word: "ぴょんぴょん", meaning: "nhảy tưng tưng" },
  },
  katakana: {
    "が": { word: "ガラス", meaning: "kính thủy tinh" },
    "ぎ": { word: "ギター", meaning: "đàn guitar" },
    "ぐ": { word: "グラス", meaning: "cái ly" },
    "げ": { word: "ゲーム", meaning: "trò chơi" },
    "ご": { word: "ゴルフ", meaning: "golf" },
    "ざ": { word: "デザート", meaning: "món tráng miệng" },
    "じ": { word: "ジュース", meaning: "nước ép" },
    "ず": { word: "チーズ", meaning: "phô mai" },
    "ぜ": { word: "ゼロ", meaning: "số 0" },
    "ぞ": { word: "ゾーン", meaning: "khu vực" },
    "だ": { word: "ダンス", meaning: "nhảy múa" },
    "ぢ": { word: "ヂ", meaning: "hầu như không dùng (thay bằng ジ)" },
    "づ": { word: "ヅ", meaning: "hầu như không dùng (thay bằng ズ)" },
    "で": { word: "デパート", meaning: "trung tâm thương mại" },
    "ど": { word: "ドア", meaning: "cửa" },
    "ば": { word: "バス", meaning: "xe buýt" },
    "び": { word: "ビール", meaning: "bia" },
    "ぶ": { word: "ブログ", meaning: "blog" },
    "べ": { word: "ベッド", meaning: "giường" },
    "ぼ": { word: "ボール", meaning: "quả bóng" },
    "ぱ": { word: "パン", meaning: "bánh mì" },
    "ぴ": { word: "ピアノ", meaning: "đàn piano" },
    "ぷ": { word: "プール", meaning: "bể bơi" },
    "ぺ": { word: "ペン", meaning: "bút" },
    "ぽ": { word: "ポスト", meaning: "hòm thư" },
    "きゃ": { word: "キャンプ", meaning: "cắm trại" },
    "きゅ": { word: "キュート", meaning: "dễ thương" },
    "きょ": { word: "トーキョー", meaning: "Tokyo" },
    "しゃ": { word: "シャツ", meaning: "áo sơ mi" },
    "しゅ": { word: "シューズ", meaning: "giày" },
    "しょ": { word: "ショッピング", meaning: "mua sắm" },
    "ちゃ": { word: "チャンス", meaning: "cơ hội" },
    "ちゅ": { word: "チューリップ", meaning: "hoa tulip" },
    "ちょ": { word: "チョコレート", meaning: "sô-cô-la" },
    "にゃ": { word: "ニャー", meaning: "tiếng mèo kêu" },
    "にゅ": { word: "ニュース", meaning: "tin tức" },
    "にょ": { word: "ニョッキ", meaning: "bánh gnocchi" },
    "ひゃ": { word: "ヒャ", meaning: "hiếm gặp trong từ vựng thường dùng" },
    "ひゅ": { word: "ヒューズ", meaning: "cầu chì" },
    "ひょ": { word: "ヒョウ", meaning: "con báo" },
    "みゃ": { word: "ミャンマー", meaning: "Myanmar" },
    "みゅ": { word: "ミュージック", meaning: "âm nhạc" },
    "みょ": { word: "ミョ", meaning: "hiếm gặp trong từ vựng thường dùng" },
    "りゃ": { word: "リャ", meaning: "hiếm gặp trong từ vựng thường dùng" },
    "りゅ": { word: "リュック", meaning: "ba lô" },
    "りょ": { word: "リョ", meaning: "hiếm gặp trong từ vựng thường dùng" },
    "ぎゃ": { word: "ギャラリー", meaning: "phòng tranh" },
    "ぎゅ": { word: "ギュ", meaning: "hiếm gặp trong từ vựng thường dùng" },
    "ぎょ": { word: "ギョーザ", meaning: "bánh gyoza" },
    "じゃ": { word: "ジャケット", meaning: "áo khoác" },
    "じゅ": { word: "ジュース", meaning: "nước ép" },
    "じょ": { word: "ジョギング", meaning: "chạy bộ" },
    "びゃ": { word: "ビャ", meaning: "hiếm gặp trong từ vựng thường dùng" },
    "びゅ": { word: "ビュッフェ", meaning: "tiệc buffet" },
    "びょ": { word: "ビョ", meaning: "hiếm gặp trong từ vựng thường dùng" },
    "ぴゃ": { word: "ピャ", meaning: "hiếm gặp trong từ vựng thường dùng" },
    "ぴゅ": { word: "コンピューター", meaning: "máy tính" },
    "ぴょ": { word: "ピョ", meaning: "hiếm gặp trong từ vựng thường dùng" },
  },
};

/** Cặp chữ dễ nhầm, ghi bằng Hiragana; Katakana chuyển bằng toKatakana khi hiển thị. */
export const CONFUSING_PAIRS: Record<KanaScript, [string, string][]> = {
  hiragana: [["さ", "ち"], ["ぬ", "め"], ["る", "ろ"], ["わ", "れ"], ["は", "ほ"], ["い", "り"]],
  katakana: [["し", "つ"], ["そ", "ん"], ["く", "た"], ["う", "わ"], ["こ", "ゆ"], ["あ", "ま"]],
};
