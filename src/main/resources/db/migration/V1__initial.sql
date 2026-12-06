CREATE TABLE app_user (
    id UUID PRIMARY KEY,
    email VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE app_lock (id INTEGER PRIMARY KEY);
INSERT INTO app_lock(id) VALUES (1);
CREATE TABLE login_session (
    token_hash VARCHAR(64) PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX session_user_idx ON login_session(user_id);
CREATE TABLE cas_import (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    uploaded_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    source VARCHAR(30) NOT NULL,
    period_start DATE NOT NULL,
    period_end DATE NOT NULL,
    transaction_count INTEGER NOT NULL,
    added_count INTEGER NOT NULL,
    duplicate_count INTEGER NOT NULL
);
CREATE TABLE scheme (
    id VARCHAR(80) PRIMARY KEY,
    name VARCHAR(500) NOT NULL,
    amfi_code VARCHAR(30),
    plan VARCHAR(20) NOT NULL DEFAULT 'UNKNOWN',
    option_name VARCHAR(100) NOT NULL DEFAULT 'UNKNOWN',
    asset_class VARCHAR(30) NOT NULL DEFAULT 'UNKNOWN',
    category VARCHAR(300) NOT NULL DEFAULT '',
    twin_id VARCHAR(80)
);
CREATE INDEX scheme_amfi_idx ON scheme(amfi_code);
CREATE TABLE fund_transaction (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    import_id UUID NOT NULL REFERENCES cas_import(id) ON DELETE CASCADE,
    folio VARCHAR(100) NOT NULL,
    scheme_id VARCHAR(80) NOT NULL REFERENCES scheme(id),
    trade_date DATE NOT NULL,
    sequence_no INTEGER NOT NULL,
    kind VARCHAR(40) NOT NULL,
    units NUMERIC(30,10) NOT NULL,
    amount NUMERIC(30,10) NOT NULL,
    fingerprint VARCHAR(64) NOT NULL,
    occurrence_no INTEGER NOT NULL,
    UNIQUE(user_id, fingerprint, occurrence_no)
);
CREATE INDEX tx_owner_date_idx ON fund_transaction(user_id, trade_date, sequence_no);
CREATE TABLE nav_price (
    scheme_id VARCHAR(80) NOT NULL REFERENCES scheme(id),
    price_date DATE NOT NULL,
    nav NUMERIC(30,10) NOT NULL CHECK(nav > 0),
    PRIMARY KEY(scheme_id, price_date)
);
CREATE TABLE job_run (
    id UUID PRIMARY KEY,
    started_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at TIMESTAMP WITH TIME ZONE,
    status VARCHAR(20) NOT NULL,
    rows_loaded INTEGER NOT NULL DEFAULT 0,
    message VARCHAR(300) NOT NULL DEFAULT ''
);
