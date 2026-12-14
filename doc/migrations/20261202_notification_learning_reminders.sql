-- Store daily learning reminder deduplication in the existing notification table.
-- Apply against the existing J-Tech schema. This migration does not create any table.
DROP PROCEDURE IF EXISTS jtech_notification_learning_reminders_v20261202;
DELIMITER $$

CREATE PROCEDURE jtech_notification_learning_reminders_v20261202()
BEGIN
    IF NOT EXISTS(SELECT 1 FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='notification'
                    AND COLUMN_NAME='reminder_date') THEN
        ALTER TABLE notification ADD COLUMN reminder_date DATE NULL DEFAULT NULL AFTER type;
    END IF;

    IF NOT EXISTS(SELECT 1 FROM information_schema.STATISTICS
                  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='notification'
                    AND INDEX_NAME='uq_notification_reminder_day') THEN
        ALTER TABLE notification
            ADD UNIQUE KEY uq_notification_reminder_day (user_id, type, reminder_date);
    END IF;

    IF EXISTS(SELECT 1 FROM information_schema.COLUMNS
              WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='user_account'
                AND COLUMN_NAME='last_learning_reminder_date') THEN
        INSERT IGNORE INTO notification(user_id,type,reminder_date,title,content)
        SELECT id,'LEARNING_REMINDER',last_learning_reminder_date,'Nhắc học hôm nay',
            'Hôm nay bạn chưa có hoạt động học được ghi nhận. Hãy học tiếng Nhật để duy trì chuỗi ngày học nhé!'
        FROM user_account
        WHERE last_learning_reminder_date IS NOT NULL;

        ALTER TABLE user_account DROP COLUMN last_learning_reminder_date;
    END IF;
END$$

DELIMITER ;
CALL jtech_notification_learning_reminders_v20261202();
DROP PROCEDURE jtech_notification_learning_reminders_v20261202;
