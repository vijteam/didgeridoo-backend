ALTER TABLE users ADD COLUMN has_avatar BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE users u
SET has_avatar = EXISTS (SELECT 1 FROM user_avatars a WHERE a.user_id = u.id);

ALTER TABLE users DROP COLUMN avatar_storage_key;
