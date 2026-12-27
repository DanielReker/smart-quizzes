ALTER TABLE choice
    RENAME COLUMN name TO value;

ALTER TABLE choice
    ALTER COLUMN value TYPE text;
