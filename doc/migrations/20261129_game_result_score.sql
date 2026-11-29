ALTER TABLE game_result
  ADD COLUMN score BIGINT UNSIGNED NOT NULL DEFAULT 0 AFTER total_count,
  ADD KEY idx_game_result_type_score (game_type, score, created_at, user_id);
