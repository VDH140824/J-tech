package com.jtech.integration.support;

import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;

public abstract class IntegrationTestData {
    @Autowired protected JdbcTemplate db;
    @Autowired protected EntityManager em;
    protected final String key = "IT9" + UUID.randomUUID().toString().substring(0, 8);
    protected final String student = key + "@example.test";
    protected final String other = "other" + student;
    protected final String moderator = "mod" + student;
    protected final String admin = "admin" + student;
    protected long uid, course, chapter;

    @BeforeEach
    void fixtures() {
        assertEquals("jtech_test", db.queryForObject("select database()", String.class));
        uid = account(student, "STUDENT", "ACTIVE");
        account(other, "STUDENT", "ACTIVE");
        account(moderator, "MODERATOR", "ACTIVE");
        account(admin, "ADMIN", "ACTIVE");
        course = insert("insert into course(code,name,status) values(?,?,'PUBLISHED')", key, key);
        chapter = insert("insert into chapter(course_id,chapter_no,title,status) values(?,1,?,'PUBLISHED')", course, key);
    }

    protected long account(String email, String role, String status) {
        return insert("insert into user_account(email,full_name,role_id,status) select ?,?,id,? from role where code=?",
            email, key, status, role);
    }

    protected long lesson(String skill) {
        return insert("insert into lesson(chapter_id,lesson_no,skill_type,title,status) values(?,1,?,?,'PUBLISHED')",
            chapter, skill, key);
    }

    protected long insert(String sql, Object... args) {
        assertEquals(1, db.update(sql, args), "Check test schema and seeded roles");
        return number("select last_insert_id()");
    }

    protected long number(String sql, Object... args) {
        return db.queryForObject(sql, Long.class, args);
    }

    protected long balance() {
        return number("select coin_balance from user_account where id=?", uid);
    }

    protected long transactions() {
        return number("select count(*) from coin_transaction where user_id=?", uid);
    }

    protected long sessions() {
        return number("select count(*) from study_session where user_id=? and is_qualified=true", uid);
    }

    protected long word(long lesson) {
        return insert("insert into vocabulary(lesson_id,word,reading,meaning_vi,status) values(?,'猫','ねこ',?,'PUBLISHED')",
            lesson, key);
    }

    protected long character(long lesson) {
        return insert("insert into kanji(lesson_id,character_text,meaning_vi,status) values(?,'木',?,'PUBLISHED')",
            lesson, key);
    }

    protected long grammar(long lesson) {
        return insert("""
            insert into grammar(lesson_id,structure_name,meaning_vi,usage_explanation,example_jp,example_vi,status)
            values(?,?,'là','description','学生です','học sinh','PUBLISHED')
            """, lesson, key);
    }
}
