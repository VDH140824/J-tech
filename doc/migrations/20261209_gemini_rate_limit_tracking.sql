CREATE TABLE gemini_rate_limit_event (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  feature ENUM('AI_READING', 'AI_SPEAKING') NOT NULL,
  model VARCHAR(128) NOT NULL,
  occurred_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_gemini_rate_limit_event_occurred_at (occurred_at),
  KEY idx_gemini_rate_limit_event_feature_occurred (feature, occurred_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
