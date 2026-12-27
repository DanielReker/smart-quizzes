ALTER TABLE question RENAME COLUMN sample_correct_answer TO scoring_guidelines;

UPDATE question
SET scoring_guidelines = 'Эталонный пример правильного ответа: ' || scoring_guidelines
WHERE scoring_guidelines IS NOT NULL;
