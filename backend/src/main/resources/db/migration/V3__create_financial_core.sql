CREATE TABLE lumora.wallets (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES lumora.users(id),
    name VARCHAR(80) NOT NULL CHECK (length(btrim(name)) > 0),
    balance NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (balance >= 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'BRL' CHECK (currency = 'BRL'),
    created_at TIMESTAMPTZ NOT NULL,
    UNIQUE (id, user_id)
);
CREATE INDEX ix_wallets_owner_created ON lumora.wallets(user_id, created_at DESC, id DESC);

CREATE TABLE lumora.categories (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES lumora.users(id),
    name VARCHAR(80) NOT NULL CHECK (length(btrim(name)) > 0),
    type VARCHAR(7) NOT NULL CHECK (type IN ('INCOME', 'EXPENSE')),
    created_at TIMESTAMPTZ NOT NULL,
    UNIQUE (id, user_id, type)
);
CREATE INDEX ix_categories_owner_created ON lumora.categories(user_id, created_at DESC, id DESC);
CREATE INDEX ix_categories_owner_type_created ON lumora.categories(user_id, type, created_at DESC, id DESC);

CREATE TABLE lumora.transactions (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES lumora.users(id),
    wallet_id UUID NOT NULL,
    category_id UUID NOT NULL,
    type VARCHAR(7) NOT NULL CHECK (type IN ('INCOME', 'EXPENSE')),
    amount NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'BRL' CHECK (currency = 'BRL'),
    occurred_at TIMESTAMPTZ NOT NULL,
    description VARCHAR(280) NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL,
    UNIQUE (id, user_id),
    FOREIGN KEY (wallet_id, user_id) REFERENCES lumora.wallets(id, user_id),
    FOREIGN KEY (category_id, user_id, type) REFERENCES lumora.categories(id, user_id, type)
);
CREATE INDEX ix_transactions_owner_date ON lumora.transactions(user_id, occurred_at DESC, id DESC);
CREATE INDEX ix_transactions_owner_wallet_date ON lumora.transactions(user_id, wallet_id, occurred_at DESC, id DESC);
CREATE INDEX ix_transactions_owner_category_date ON lumora.transactions(user_id, category_id, occurred_at DESC, id DESC);

-- Reservation, wallet update and ledger entry commit together. A deferred FK prevents
-- committing an incomplete reservation; ON CONFLICT serializes concurrent retries.
CREATE TABLE lumora.transaction_requests (
    user_id UUID NOT NULL REFERENCES lumora.users(id),
    request_key UUID NOT NULL,
    transaction_id UUID NOT NULL,
    PRIMARY KEY (user_id, request_key),
    UNIQUE (transaction_id),
    FOREIGN KEY (transaction_id, user_id) REFERENCES lumora.transactions(id, user_id)
        DEFERRABLE INITIALLY DEFERRED
);
