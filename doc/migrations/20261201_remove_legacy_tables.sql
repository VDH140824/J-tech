-- MySQL 8.0+. Run with the mysql client against the existing J-Tech schema.
-- Stop the old backend before applying this migration. MySQL DDL commits implicitly.
DROP PROCEDURE IF EXISTS jtech_remove_legacy_tables_v20261201;
DELIMITER $$

CREATE PROCEDURE jtech_remove_legacy_tables_v20261201()
BEGIN
    DECLARE legacy_fk VARCHAR(64);

    IF EXISTS(SELECT 1 FROM information_schema.TABLES
              WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='game') THEN
        IF EXISTS(SELECT 1 FROM game) THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='The legacy game table still has data';
        END IF;
    END IF;

    IF EXISTS(SELECT 1 FROM information_schema.TABLES
              WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='game_session') THEN
        IF EXISTS(SELECT 1 FROM game_session) THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='The legacy game_session table still has data';
        END IF;
    END IF;

    IF EXISTS(SELECT 1 FROM information_schema.TABLES
              WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='reading_passage') THEN
        IF EXISTS(SELECT 1 FROM reading_passage) THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='The legacy reading_passage table still has data';
        END IF;
    END IF;

    IF EXISTS(SELECT 1 FROM information_schema.COLUMNS
              WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='study_session' AND COLUMN_NAME='game_session_id') THEN
        IF EXISTS(SELECT 1 FROM study_session WHERE game_session_id IS NOT NULL) THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='study_session still has legacy game references';
        END IF;
    END IF;

    IF EXISTS(SELECT 1 FROM information_schema.COLUMNS
              WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='reading_session' AND COLUMN_NAME='reading_passage_id') THEN
        IF EXISTS(SELECT 1 FROM reading_session WHERE reading_passage_id IS NOT NULL) THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='reading_session still has legacy passage references';
        END IF;
    END IF;

    IF EXISTS(SELECT 1 FROM information_schema.TABLES
              WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='coin_reward_rule') THEN
        IF EXISTS(SELECT 1 FROM coin_reward_rule AS rule JOIN system_setting AS setting
                  ON setting.setting_key=CONCAT('reward.coin.', rule.activity_type)
                  WHERE setting.is_secret=TRUE) THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='A legacy coin rule conflicts with a secret system setting';
        END IF;

        INSERT INTO system_setting(setting_key, setting_value, is_secret, description, updated_at)
        SELECT CONCAT('reward.coin.', rule.activity_type),
               JSON_OBJECT('coinAmount',rule.coin_amount,'enabled',IF(rule.enabled=TRUE,1,0)),
               FALSE,'Quy tắc thưởng coin',rule.updated_at
        FROM coin_reward_rule AS rule
        WHERE NOT EXISTS(SELECT 1 FROM system_setting AS setting
                         WHERE setting.setting_key=CONCAT('reward.coin.', rule.activity_type));
    END IF;

    IF NOT EXISTS(SELECT 1 FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='user_account'
                    AND COLUMN_NAME='last_learning_reminder_date') THEN
        ALTER TABLE user_account ADD COLUMN last_learning_reminder_date DATE NULL AFTER reminder_time;
    END IF;

    IF EXISTS(SELECT 1 FROM information_schema.TABLES
              WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='learning_reminder_sent') THEN
        UPDATE user_account AS users
        JOIN (SELECT user_id, MAX(reminder_date) AS latest_date
              FROM learning_reminder_sent GROUP BY user_id) AS reminders ON reminders.user_id=users.id
        SET users.last_learning_reminder_date=reminders.latest_date
        WHERE users.last_learning_reminder_date IS NULL OR users.last_learning_reminder_date < reminders.latest_date;
    END IF;

    IF EXISTS(SELECT 1 FROM information_schema.COLUMNS
              WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='study_session' AND COLUMN_NAME='game_session_id') THEN
        SELECT MAX(CONSTRAINT_NAME) INTO legacy_fk FROM information_schema.KEY_COLUMN_USAGE
        WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='study_session' AND COLUMN_NAME='game_session_id'
          AND REFERENCED_TABLE_SCHEMA=DATABASE() AND REFERENCED_TABLE_NAME='game_session';
        SET @legacy_ddl=CONCAT('ALTER TABLE study_session ',
            IF(legacy_fk IS NULL,'',CONCAT('DROP FOREIGN KEY `',REPLACE(legacy_fk,'`','``'),'`, ')),
            'DROP COLUMN game_session_id');
        PREPARE legacy_stmt FROM @legacy_ddl;
        EXECUTE legacy_stmt;
        DEALLOCATE PREPARE legacy_stmt;
    END IF;

    IF EXISTS(SELECT 1 FROM information_schema.COLUMNS
              WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='reading_session' AND COLUMN_NAME='reading_passage_id') THEN
        SELECT MAX(CONSTRAINT_NAME) INTO legacy_fk FROM information_schema.KEY_COLUMN_USAGE
        WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='reading_session' AND COLUMN_NAME='reading_passage_id'
          AND REFERENCED_TABLE_SCHEMA=DATABASE() AND REFERENCED_TABLE_NAME='reading_passage';
        SET @legacy_ddl=CONCAT('ALTER TABLE reading_session ',
            IF(legacy_fk IS NULL,'',CONCAT('DROP FOREIGN KEY `',REPLACE(legacy_fk,'`','``'),'`, ')),
            'DROP COLUMN reading_passage_id');
        PREPARE legacy_stmt FROM @legacy_ddl;
        EXECUTE legacy_stmt;
        DEALLOCATE PREPARE legacy_stmt;
    END IF;

    DROP TABLE IF EXISTS game_session, game, reading_passage, coin_reward_rule, learning_reminder_sent;
END$$

DELIMITER ;
CALL jtech_remove_legacy_tables_v20261201();
DROP PROCEDURE jtech_remove_legacy_tables_v20261201;
