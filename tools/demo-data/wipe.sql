-- Removes everything the demo-data profile created, and nothing else: its users are the
-- only ones with an @example.invalid address. Real accounts, cars and the admin stay.
BEGIN;
DELETE FROM suggestions    WHERE session_id IN (SELECT s.id FROM sessions s JOIN users u ON u.id = s.user_id WHERE u.email LIKE '%@example.invalid');
DELETE FROM swipes         WHERE session_id IN (SELECT s.id FROM sessions s JOIN users u ON u.id = s.user_id WHERE u.email LIKE '%@example.invalid');
DELETE FROM user_responses WHERE session_id IN (SELECT s.id FROM sessions s JOIN users u ON u.id = s.user_id WHERE u.email LIKE '%@example.invalid');
DELETE FROM sessions       WHERE user_id IN (SELECT id FROM users WHERE email LIKE '%@example.invalid');
DELETE FROM refresh_tokens WHERE user_id IN (SELECT id FROM users WHERE email LIKE '%@example.invalid');
DELETE FROM users          WHERE email LIKE '%@example.invalid';
COMMIT;
