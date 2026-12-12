-- Run against the existing J-Tech schema if question.status does not include DRAFT.
ALTER TABLE question
    MODIFY COLUMN status ENUM('ACTIVE', 'ARCHIVED', 'DRAFT')
    NOT NULL DEFAULT 'ACTIVE';
