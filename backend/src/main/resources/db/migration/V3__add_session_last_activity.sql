-- TNB-6: idle timeout. last_activity_at moves forward on every request; expires_at stays the absolute limit.

ALTER TABLE user_sessions
    ADD COLUMN last_activity_at TIMESTAMPTZ;

UPDATE user_sessions
SET last_activity_at = created_at;

ALTER TABLE user_sessions
    ALTER COLUMN last_activity_at SET NOT NULL,
    ALTER COLUMN last_activity_at SET DEFAULT NOW();
