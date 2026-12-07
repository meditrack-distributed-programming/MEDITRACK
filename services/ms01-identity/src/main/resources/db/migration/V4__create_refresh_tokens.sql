-- Refresh tokens that keep a session alive across page reloads (US-35).
-- Only the SHA-256 of each token is stored, so a copy of the database cannot be used to sign in.
-- Every refresh replaces the token with a new one of the same family; a used token that comes back
-- means it was copied, and the whole family is closed.

CREATE TABLE refresh_tokens (
    token_hash      char(64)     PRIMARY KEY,
    family_id       uuid         NOT NULL,
    username        varchar(104) NOT NULL REFERENCES app_accounts (username) ON DELETE CASCADE,
    -- End of this token: 30 minutes without use, never later than the end of the session
    expires_at      timestamptz  NOT NULL,
    -- End of the whole session: 8 hours after the sign-in
    session_ends_at timestamptz  NOT NULL,
    used            boolean      NOT NULL DEFAULT false,
    created_at      timestamptz  NOT NULL DEFAULT now()
);

CREATE INDEX refresh_tokens_family ON refresh_tokens (family_id);
