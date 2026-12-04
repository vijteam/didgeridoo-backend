CREATE TYPE account_token_kind AS ENUM ('VERIFY_EMAIL', 'RESET_PASSWORD', 'CHANGE_EMAIL', 'CHANGE_PASSWORD');

ALTER TABLE users ADD COLUMN session_version bigint NOT NULL DEFAULT 0;

CREATE TABLE account_tokens (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    kind account_token_kind NOT NULL,
    token_hash varchar(255) NOT NULL UNIQUE,
    proposed_email citext,
    expires_at timestamptz NOT NULL,
    consumed_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    attempts smallint NOT NULL DEFAULT 0 CHECK (attempts BETWEEN 0 AND 5)
);

CREATE INDEX account_tokens_user_kind_created_idx ON account_tokens (user_id, kind, created_at DESC);

CREATE TABLE account_mail_ip_windows (
    window_start timestamptz NOT NULL,
    ip_hash char(64) NOT NULL,
    requests smallint NOT NULL CHECK (requests BETWEEN 1 AND 20),
    PRIMARY KEY (window_start, ip_hash)
);
