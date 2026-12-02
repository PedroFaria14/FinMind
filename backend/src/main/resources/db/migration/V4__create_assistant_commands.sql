CREATE TABLE lumora.assistant_commands (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES lumora.users(id),
    intent VARCHAR(20) NOT NULL CHECK (intent IN ('BALANCE','TRANSACTIONS','SUMMARY','PROPOSE_INCOME','PROPOSE_EXPENSE','CLARIFY')),
    status VARCHAR(24) NOT NULL CHECK (status IN ('ANSWERED','NEEDS_CLARIFICATION','PENDING','CONFIRMED')),
    mode VARCHAR(6) NOT NULL CHECK (mode IN ('MOCK','OPENAI')),
    time_zone VARCHAR(80) NOT NULL,
    message_key VARCHAR(80) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ,
    wallet_id UUID,
    wallet_name VARCHAR(80),
    category_id UUID,
    category_name VARCHAR(80),
    type VARCHAR(7),
    amount NUMERIC(19,2),
    reference_date DATE,
    occurred_at TIMESTAMPTZ,
    transaction_id UUID,
    UNIQUE (id,user_id),
    FOREIGN KEY (wallet_id,user_id) REFERENCES lumora.wallets(id,user_id),
    FOREIGN KEY (category_id,user_id,type) REFERENCES lumora.categories(id,user_id,type),
    FOREIGN KEY (transaction_id,user_id) REFERENCES lumora.transactions(id,user_id),
    CHECK ((status IN ('PENDING','CONFIRMED') AND intent IN ('PROPOSE_INCOME','PROPOSE_EXPENSE')
            AND wallet_id IS NOT NULL AND wallet_name IS NOT NULL AND category_id IS NOT NULL AND category_name IS NOT NULL
            AND type IS NOT NULL AND type IN ('INCOME','EXPENSE') AND amount IS NOT NULL AND amount > 0 AND reference_date IS NOT NULL AND occurred_at IS NOT NULL
            AND expires_at IS NOT NULL AND expires_at > created_at)
        OR (status IN ('ANSWERED','NEEDS_CLARIFICATION') AND wallet_id IS NULL AND wallet_name IS NULL
            AND category_id IS NULL AND category_name IS NULL AND type IS NULL AND amount IS NULL
            AND reference_date IS NULL AND occurred_at IS NULL AND expires_at IS NULL)),
    CHECK ((status = 'CONFIRMED' AND transaction_id IS NOT NULL) OR (status <> 'CONFIRMED' AND transaction_id IS NULL))
);
CREATE INDEX ix_assistant_owner_created ON lumora.assistant_commands(user_id,created_at DESC,id DESC);

CREATE TABLE lumora.assistant_audit_events (
    command_id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    transaction_id UUID NOT NULL,
    action VARCHAR(16) NOT NULL CHECK (action = 'CONFIRMED'),
    correlation_id VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    FOREIGN KEY (command_id,user_id) REFERENCES lumora.assistant_commands(id,user_id),
    FOREIGN KEY (transaction_id,user_id) REFERENCES lumora.transactions(id,user_id)
);
