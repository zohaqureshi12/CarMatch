-- Flyway runs this after every migrate. It turns on row level security for Flyway's own
-- history table (see V1 for why). It cannot be done inside a migration: Flyway holds a
-- lock on that table while migrations run, so the ALTER would wait forever.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_class
               WHERE oid = 'flyway_schema_history'::regclass AND NOT relrowsecurity) THEN
        ALTER TABLE flyway_schema_history ENABLE ROW LEVEL SECURITY;
    END IF;
END $$;
