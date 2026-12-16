-- Existing file-backed avatars must be removed using the old application before migrating.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM users WHERE avatar_storage_key IS NOT NULL) THEN
        RAISE EXCEPTION 'Remove existing file-backed avatars before migrating to database storage';
    END IF;
END
$$;

ALTER TABLE users DROP COLUMN session_version;

CREATE TABLE user_avatars (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    png BYTEA NOT NULL
);
