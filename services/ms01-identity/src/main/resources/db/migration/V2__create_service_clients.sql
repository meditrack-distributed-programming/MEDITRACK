-- Machine clients that obtain service tokens, such as the n8n automation.
-- Only a BCrypt hash of each secret is stored: the plain value stays in the client and in a secret store.

CREATE TABLE service_clients (
    client_id   varchar(64)  PRIMARY KEY,
    secret_hash varchar(100) NOT NULL,
    -- Permissions separated by spaces, as in the scope claim of the token
    scopes      varchar(255) NOT NULL,
    status      varchar(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    -- A plain secret is refused by the database itself
    CONSTRAINT service_clients_secret_hashed CHECK (secret_hash ~ '^\$2[aby]\$[0-9]{2}\$'),
    CONSTRAINT service_clients_scopes_present CHECK (scopes <> ''),
    CONSTRAINT service_clients_status_known CHECK (status IN ('ACTIVE', 'DISABLED'))
);
