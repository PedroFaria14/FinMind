CREATE TABLE lumora.users (
    id UUID PRIMARY KEY,
    email VARCHAR(254) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    role VARCHAR(16) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_users_email UNIQUE (email),
    CONSTRAINT ck_users_normalized_email CHECK (email = lower(btrim(email))),
    CONSTRAINT ck_users_role CHECK (role = 'USER')
);
