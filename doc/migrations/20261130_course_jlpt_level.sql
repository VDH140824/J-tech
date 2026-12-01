-- Apply manually before deploying the backend that maps course.jlpt_level.
-- A reference target only: course completion does not certify JLPT proficiency.
ALTER TABLE course
  ADD COLUMN jlpt_level ENUM('N5','N4','N3','N2','N1') NULL DEFAULT NULL;

UPDATE course SET jlpt_level = 'N5'
WHERE code IN ('JPD113', 'JPD123') AND jlpt_level IS NULL;
