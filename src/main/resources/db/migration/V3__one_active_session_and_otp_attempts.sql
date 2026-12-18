-- Wrong guesses for the current verification code. Reset when a new code is sent.
ALTER TABLE users ADD COLUMN otp_attempts INTEGER NOT NULL DEFAULT 0;

-- Two simultaneous "start" requests could create several active sessions for one user.
-- Keep the newest, close the others, then let the database prevent it.
UPDATE sessions s
SET status = 'COMPLETED',
    completed_at = now() AT TIME ZONE 'UTC',
    updated_at = now() AT TIME ZONE 'UTC'
WHERE s.status = 'ACTIVE'
  AND EXISTS (SELECT 1 FROM sessions newer
              WHERE newer.user_id = s.user_id AND newer.status = 'ACTIVE' AND newer.id > s.id);

CREATE UNIQUE INDEX uk_sessions_one_active_per_user ON sessions (user_id) WHERE status = 'ACTIVE';
