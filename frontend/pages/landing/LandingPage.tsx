import { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import "./LandingPage.css";

/* ─── Data ─────────────────────────────────────────────────────────────── */

const navLinks = [
  { label: "Trang chủ", href: "#top" },
  { label: "Kỹ năng", href: "#skills" },
  { label: "Cách học", href: "#how" },
  { label: "Tiến độ", href: "#progress" },
  { label: "Luyện nói AI", href: "#speaking" },
];

const skills = [
  {
    glyph: "あ",
    title: "Từ vựng",
    desc: "Học từ theo chương, kèm ví dụ trong ngữ cảnh IT.",
  },
  {
    glyph: "文",
    title: "Ngữ pháp",
    desc: "Mẫu câu rõ ràng, bài tập và mini test sau mỗi bài.",
  },
  {
    glyph: "漢",
    title: "Kanji",
    desc: "Ghi nhớ Kanji theo nghĩa, âm đọc và nét viết.",
  },
  {
    glyph: "変",
    title: "Chia thể",
    desc: "Luyện chia động từ: thể ます, て, ば và nhiều thể khác.",
  },
  {
    glyph: "聞",
    title: "Luyện nghe",
    desc: "Nghe hội thoại họp dự án và đời sống hằng ngày.",
  },
  {
    glyph: "読",
    title: "Luyện đọc",
    desc: "Đọc hiểu đoạn văn, tài liệu và câu hỏi theo bài.",
  },
  {
    glyph: "話",
    title: "Luyện nói với AI",
    desc: "Hội thoại với trợ lý AI và nhận nhận xét phát âm.",
  },
  {
    glyph: "か",
    title: "Bảng chữ cái",
    desc: "Hiragana, Katakana cho người mới bắt đầu.",
  },
];

const steps = [
  {
    n: "一",
    title: "Học lý thuyết",
    desc: "Đọc tài liệu từ vựng, ngữ pháp, cách chia thể của từng bài trong chương.",
    tag: "Tài liệu theo bài",
  },
  {
    n: "二",
    title: "Luyện tập",
    desc: "Làm bài tập ngắn, xem đáp án và giải thích ngay sau khi nộp.",
    tag: "Bài tập · Chia thể",
  },
  {
    n: "三",
    title: "Kiểm tra",
    desc: "Làm mini test và bài kiểm tra chương có giới hạn thời gian để đánh giá lại.",
    tag: "Mini test · Kiểm tra chương",
  },
];

const sectionIds = ["#skills", "#how", "#progress", "#speaking"];

/* ─── Main Landing Page ─────────────────────────────────────────────────── */

export function LandingPage() {
  const navigate = useNavigate();
  const [scrolled, setScrolled] = useState(false);
  const [activeTab, setActiveTab] = useState("#top");
  const [menuOpen, setMenuOpen] = useState(false);

  useEffect(() => {
    const onScroll = () => {
      setScrolled(window.scrollY > 10);
      const pos = window.scrollY + 160;
      let current = "#top";
      for (const id of sectionIds) {
        const el = document.querySelector(id);
        if (el instanceof HTMLElement && pos >= el.offsetTop) current = id;
      }
      setActiveTab(current);
    };
    onScroll();
    window.addEventListener("scroll", onScroll, { passive: true });
    return () => window.removeEventListener("scroll", onScroll);
  }, []);

  const scrollTo = (href: string) => {
    setMenuOpen(false);
    setActiveTab(href);
    if (href === "#top") {
      window.scrollTo({ top: 0, behavior: "smooth" });
      return;
    }
    document.querySelector(href)?.scrollIntoView({ behavior: "smooth" });
  };

  const goLogin = () => navigate("/login");

  return (
    <div className="lp-root" id="top">
      {/* ── Navbar ── */}
      <header className={`lp-nav${scrolled ? " lp-nav--scrolled" : ""}`}>
        <div className="lp-wrap lp-nav-inner">
          <button
            className="lp-logo"
            onClick={() => scrollTo("#top")}
            type="button"
          >
            <span className="lp-seal">技</span>
            J-Tech
          </button>

          <nav className="lp-nav-links" aria-label="Điều hướng chính">
            {navLinks.map((l) => (
              <button
                key={l.href}
                className={`lp-nav-link${activeTab === l.href ? " lp-nav-link--active" : ""}`}
                onClick={() => scrollTo(l.href)}
                type="button"
              >
                {l.label}
              </button>
            ))}
          </nav>

          <button
            className="lp-btn lp-btn--primary lp-nav-login"
            onClick={goLogin}
            type="button"
          >
            Đăng nhập
          </button>

          <button
            className="lp-hamburger"
            onClick={() => setMenuOpen((v) => !v)}
            type="button"
            aria-label="Mở menu"
            aria-expanded={menuOpen}
          >
            <span />
            <span />
            <span />
          </button>
        </div>

        {menuOpen && (
          <div className="lp-mobile-menu">
            {navLinks.map((l) => (
              <button
                key={l.href}
                className={`lp-mobile-link${activeTab === l.href ? " lp-mobile-link--active" : ""}`}
                onClick={() => scrollTo(l.href)}
                type="button"
              >
                {l.label}
              </button>
            ))}
            <button
              className="lp-btn lp-btn--primary"
              onClick={goLogin}
              type="button"
            >
              Đăng nhập
            </button>
          </div>
        )}
      </header>

      {/* ── Hero ── */}
      <section className="lp-hero" aria-label="Giới thiệu J-Tech">
        <div className="lp-wrap lp-hero-grid">
          <div>
            <span className="lp-pill">
              <b>FPT University</b>Dành cho sinh viên IT
            </span>
            <h1 className="lp-hero-title">
              Luyện tiếng Nhật
              <br />
              <span className="lp-jp">mỗi ngày</span>,
              <br />
              <span className="lp-mark">vững vàng</span> cho nghề IT
            </h1>
            <p className="lp-lead">
              Từ vựng, ngữ pháp, Kanji, nghe, đọc và nói được chia theo từng
              chương của khóa học. Học lý thuyết, làm bài tập, kiểm tra và xem
              tiến độ của bạn ở cùng một nơi.
            </p>
            <div className="lp-cta">
              <button
                className="lp-btn lp-btn--primary lp-btn--lg"
                onClick={goLogin}
                type="button"
              >
                Bắt đầu học ngay →
              </button>
              <button
                className="lp-btn lp-btn--ghost lp-btn--lg"
                onClick={() => scrollTo("#skills")}
                type="button"
              >
                Xem các kỹ năng
              </button>
            </div>
            <div className="lp-trust">
              <span>8 kỹ năng luyện tập</span>
              <span>Luyện nói với AI</span>
              <span>Theo dõi tiến độ</span>
            </div>
          </div>

          <div className="lp-stage" aria-hidden="true">
            <div className="lp-card lp-app">
              <div className="lp-app-head">
                <div>
                  <div className="lp-app-label">Trang chủ học viên</div>
                  <div className="lp-app-hi">Chào bạn, học tiếp nhé!</div>
                </div>
                <div className="lp-streak">🔥 7 ngày liên tiếp</div>
              </div>
              <div className="lp-courses">
                <div className="lp-course">
                  <div className="lp-course-top">
                    Nhật 1 <span>3 chương</span>
                  </div>
                  <div className="lp-bar">
                    <i style={{ width: "68%" }} />
                  </div>
                  <small>Hoàn thành 68%</small>
                </div>
                <div className="lp-course">
                  <div className="lp-course-top">
                    Nhật 2 <span>3 chương</span>
                  </div>
                  <div className="lp-bar lp-bar--gold">
                    <i style={{ width: "24%" }} />
                  </div>
                  <small>Hoàn thành 24%</small>
                </div>
              </div>
              <div className="lp-next">
                <div className="lp-next-icon">文</div>
                <div>
                  <b>Bài tiếp theo: Ngữ pháp · Chương 2</b>
                  <span>Bài tập 5 câu · khoảng 5 phút</span>
                </div>
                <div className="lp-next-go">→</div>
              </div>
            </div>

            <div className="lp-card lp-quiz">
              <div className="lp-quiz-label">
                Luyện tập chia thể · Thể て · Chọn cách chia đúng
              </div>
              <div className="lp-quiz-word">食べる →</div>
              <div className="lp-quiz-opts">
                <div className="lp-opt">食べって</div>
                <div className="lp-opt lp-opt--ok">食べて ✓</div>
                <div className="lp-opt">食べいて</div>
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* ── Skills ── */}
      <section className="lp-section lp-section--white" id="skills">
        <div className="lp-wrap">
          <div className="lp-head">
            <div className="lp-kicker">Kỹ năng</div>
            <h2 className="lp-h2">Đủ 8 kỹ năng trong một nền tảng</h2>
            <p className="lp-sub">
              Mỗi kỹ năng có lý thuyết, bài tập và bài kiểm tra riêng, gắn với
              chương bạn đang học.
            </p>
          </div>
          <div className="lp-skills">
            {skills.map((s) => (
              <div className="lp-skill" key={s.title}>
                <div className="lp-glyph">{s.glyph}</div>
                <h3>{s.title}</h3>
                <p>{s.desc}</p>
              </div>
            ))}
          </div>
        </div>
      </section>

      {/* ── How it works ── */}
      <section className="lp-section" id="how">
        <div className="lp-wrap">
          <div className="lp-head">
            <div className="lp-kicker">Cách học</div>
            <h2 className="lp-h2">Ba bước cho mỗi bài học</h2>
            <p className="lp-sub">
              Không cần tự lên kế hoạch. Mở chương, làm theo thứ tự và hệ thống
              ghi lại tiến độ cho bạn.
            </p>
          </div>
          <div className="lp-steps">
            {steps.map((s) => (
              <div className="lp-step" key={s.title}>
                <div className="lp-step-n">{s.n}</div>
                <h3>{s.title}</h3>
                <p>{s.desc}</p>
                <span className="lp-tag">{s.tag}</span>
              </div>
            ))}
          </div>
        </div>
      </section>

      {/* ── Progress ── */}
      <section className="lp-section lp-section--white" id="progress">
        <div className="lp-wrap lp-split">
          <div className="lp-card lp-result" aria-hidden="true">
            <div className="lp-result-top">
              <div>
                <div className="lp-kicker lp-kicker--accent">
                  Kết quả bài kiểm tra
                </div>
                <h3>Nhật 1 · Chương 2</h3>
              </div>
              <div className="lp-score">
                <div>85</div>
              </div>
            </div>
            <div className="lp-row">
              <span>Mini test Ngữ pháp · Bài 4</span>
              <span className="lp-badge lp-badge--ok">Đạt</span>
            </div>
            <div className="lp-row">
              <span>Mini test Từ vựng · Bài 5</span>
              <span className="lp-badge lp-badge--ok">Đạt</span>
            </div>
            <div className="lp-row">
              <span>Kiểm tra chương 2</span>
              <span className="lp-badge lp-badge--warn">Làm lại</span>
            </div>
          </div>
          <div>
            <div className="lp-kicker">Tiến độ</div>
            <h2 className="lp-h2">Biết rõ mình đang ở đâu</h2>
            <p className="lp-sub">
              Trang chủ hiển thị tiến độ từng khóa, bài vừa học và chuỗi ngày
              luyện tập. Sau mỗi bài kiểm tra, bạn xem lại điểm và câu sai.
            </p>
            <ul className="lp-checks">
              <li>Tiến độ theo khóa Nhật 1, Nhật 2 và từng chương</li>
              <li>Tiếp tục ngay bài đang học dở</li>
              <li>Lịch sử điểm các bài kiểm tra</li>
            </ul>
          </div>
        </div>
      </section>

      {/* ── AI speaking ── */}
      <section className="lp-section" id="speaking">
        <div className="lp-wrap lp-split">
          <div>
            <div className="lp-kicker">Luyện nói AI</div>
            <h2 className="lp-h2">Dám nói tiếng Nhật, kể cả khi chưa tự tin</h2>
            <p className="lp-sub">
              Trò chuyện với trợ lý AI theo tình huống công việc IT. AI lắng
              nghe, nhận xét phát âm và gợi ý câu đúng hơn.
            </p>
            <ul className="lp-checks">
              <li>Tình huống họp dự án, phỏng vấn, giao tiếp hằng ngày</li>
              <li>Nhận xét phát âm sau mỗi câu</li>
            </ul>
          </div>
          <div className="lp-card lp-chat" aria-hidden="true">
            <div className="lp-bubble lp-bubble--ai">
              おはようございます！今日の練習を始めましょうか？
            </div>
            <div className="lp-bubble lp-bubble--me">
              はい、よろしくお願いします。
            </div>
            <div className="lp-feedback">
              🎙️ Phát âm tốt · Chú ý trường âm ở 「よろしく」
            </div>
          </div>
        </div>
      </section>

      {/* ── Final CTA ── */}
      <section className="lp-final">
        <div className="lp-wrap">
          <div className="lp-band">
            <div className="lp-band-kanji" aria-hidden="true">
              始
            </div>
            <div>
              <h2 className="lp-h2">Sẵn sàng bắt đầu chưa?</h2>
              <p>Đăng nhập bằng tài khoản của bạn và bắt đầu từ Nhật 1.</p>
            </div>
            <button
              className="lp-btn lp-btn--primary lp-btn--lg"
              onClick={goLogin}
              type="button"
            >
              Bắt đầu học ngay →
            </button>
          </div>
        </div>
      </section>

      {/* ── Footer ── */}
      <footer className="lp-footer">
        <div className="lp-wrap lp-footer-inner">
          <div className="lp-logo lp-logo--small">
            <span className="lp-seal">技</span>
            J-Tech
          </div>
          <span>
            Nền tảng luyện tập tiếng Nhật cho sinh viên IT · FPT University
          </span>
        </div>
      </footer>
    </div>
  );
}
