-- Flashcard Kanji, JPD113, chương 1. Chạy sau khi đã nạp jtech.sql.
USE jtech;
SET NAMES utf8mb4;

SET @kanji_previous_safe_updates = @@SESSION.sql_safe_updates;
SET SESSION sql_safe_updates = 0;

UPDATE kanji AS k
JOIN lesson AS l ON l.id = k.lesson_id
JOIN chapter AS ch ON ch.id = l.chapter_id
JOIN course AS c ON c.id = ch.course_id
JOIN (
    SELECT 1 AS lesson_no, '私' AS character_text,
           'Tôi dùng cánh tay ôm bó lúa của riêng mình.' AS mnemonic_story,
           'https://res.cloudinary.com/keticbsk/image/upload/v1795626562/Jtech/Moderator/Kanji/dk9ypgrgxvt3qeqd05ob.png' AS image_url,
           'Jtech/Moderator/Kanji/dk9ypgrgxvt3qeqd05ob' AS image_public_id
    UNION ALL
    SELECT 1, '人',
           'Hình dáng một người đứng trên hai chân tạo thành chữ Nhân.',
           'https://res.cloudinary.com/keticbsk/image/upload/v1795626649/Jtech/Moderator/Kanji/mvtqsmciysrcsqrjdf45.png',
           'Jtech/Moderator/Kanji/mvtqsmciysrcsqrjdf45'
    UNION ALL
    SELECT 1, '才',
           'Tài năng của một đứa trẻ giống như mầm cây đang phát triển.',
           'https://res.cloudinary.com/keticbsk/image/upload/v1795626679/Jtech/Moderator/Kanji/zja5go4slfg9epjnwuhb.png',
           'Jtech/Moderator/Kanji/zja5go4slfg9epjnwuhb'
    UNION ALL
    SELECT 1, '学',
           'Một đứa trẻ ngồi dưới mái nhà chăm chỉ học bài.',
           'https://res.cloudinary.com/keticbsk/image/upload/v1795626708/Jtech/Moderator/Kanji/gqqudu9pfgnekqibeb07.png',
           'Jtech/Moderator/Kanji/gqqudu9pfgnekqibeb07'
    UNION ALL
    SELECT 1, '生',
           'Mầm cây vươn lên khỏi mặt đất, tượng trưng cho sự sống.',
           'https://res.cloudinary.com/keticbsk/image/upload/v1795626737/Jtech/Moderator/Kanji/xs2axosckvlmfjxjv0up.png',
           'Jtech/Moderator/Kanji/xs2axosckvlmfjxjv0up'
    UNION ALL
    SELECT 1, '校',
           'Dưới gốc cây, các học sinh gặp nhau khi đến trường.',
           'https://res.cloudinary.com/keticbsk/image/upload/v1795626770/Jtech/Moderator/Kanji/q359e6xo9u0nxt7ypflw.png',
           'Jtech/Moderator/Kanji/q359e6xo9u0nxt7ypflw'
    UNION ALL
    SELECT 1, '日',
           'Mặt trời mọc, báo hiệu một ngày mới.',
           'https://res.cloudinary.com/keticbsk/image/upload/v1795626800/Jtech/Moderator/Kanji/pmrjqxgkhik00hhzhd8q.png',
           'Jtech/Moderator/Kanji/pmrjqxgkhik00hhzhd8q'
    UNION ALL
    SELECT 1, '本',
           'Một nét đánh dấu phần gốc của cây, tượng trưng cho nguồn gốc.',
           'https://res.cloudinary.com/keticbsk/image/upload/v1795626832/Jtech/Moderator/Kanji/tedwjuczp7txtm6kwf3x.png',
           'Jtech/Moderator/Kanji/tedwjuczp7txtm6kwf3x'
    UNION ALL
    SELECT 1, '語',
           'Dùng lời nói (言) và năm (五) cái miệng (口) để liên tưởng đến ngôn ngữ.',
           'https://res.cloudinary.com/keticbsk/image/upload/v1795626865/Jtech/Moderator/Kanji/ujp2brxgraclils882k7.png',
           'Jtech/Moderator/Kanji/ujp2brxgraclils882k7'
) AS src ON src.lesson_no = l.lesson_no AND BINARY src.character_text = BINARY k.character_text
SET k.mnemonic_story = src.mnemonic_story,
    k.image_url = src.image_url,
    k.image_public_id = src.image_public_id
WHERE c.code = 'JPD113' AND ch.chapter_no = 1 AND l.skill_type = 'KANJI';

SET SESSION sql_safe_updates = @kanji_previous_safe_updates;

SELECT k.character_text, k.mnemonic_story, k.image_url
FROM kanji AS k
JOIN lesson AS l ON l.id = k.lesson_id
JOIN chapter AS ch ON ch.id = l.chapter_id
JOIN course AS c ON c.id = ch.course_id
WHERE c.code = 'JPD113' AND ch.chapter_no = 1 AND l.skill_type = 'KANJI'
  AND l.lesson_no = 1 AND k.character_text IN ('私', '人', '才', '学', '生', '校', '日', '本', '語')
ORDER BY k.display_order, k.id;
