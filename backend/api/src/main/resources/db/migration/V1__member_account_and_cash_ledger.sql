CREATE TABLE `member` (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    email VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    `role` VARCHAR(10) NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT uk_member_email UNIQUE (email),
    CONSTRAINT ck_member_role CHECK (`role` IN ('USER', 'ADMIN')),
    CONSTRAINT ck_member_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
) ENGINE=InnoDB;

CREATE TABLE account (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    member_id BIGINT,
    plant_id BIGINT,
    kind VARCHAR(20) NOT NULL,
    initial_cash_krw BIGINT NOT NULL,
    balance_krw BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT uk_account_member UNIQUE (member_id),
    CONSTRAINT uk_account_plant_kind UNIQUE (plant_id, kind),
    CONSTRAINT uk_account_member_id UNIQUE (member_id, id),
    CONSTRAINT fk_account_member FOREIGN KEY (member_id) REFERENCES `member` (id),
    CONSTRAINT ck_account_owner CHECK (
        (kind = 'USER' AND member_id IS NOT NULL AND plant_id IS NULL)
        OR (kind IN ('TRADING', 'BUSINESS') AND plant_id IS NOT NULL AND member_id IS NULL)
    ),
    CONSTRAINT ck_account_initial_cash CHECK (initial_cash_krw >= 0),
    CONSTRAINT ck_account_balance CHECK (balance_krw >= 0)
) ENGINE=InnoDB;

CREATE TABLE ledger_event (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    kind VARCHAR(30) NOT NULL,
    trade_id BIGINT,
    dividend_id BIGINT,
    settlement_id BIGINT,
    funded_account_id BIGINT,
    issued_plant_id BIGINT,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT uk_ledger_event_trade UNIQUE (trade_id),
    CONSTRAINT uk_ledger_event_dividend UNIQUE (dividend_id),
    CONSTRAINT uk_ledger_event_settlement UNIQUE (settlement_id),
    CONSTRAINT uk_ledger_event_funded_account UNIQUE (funded_account_id),
    CONSTRAINT uk_ledger_event_issued_plant UNIQUE (issued_plant_id),
    CONSTRAINT fk_ledger_event_funded_account FOREIGN KEY (funded_account_id) REFERENCES account (id),
    CONSTRAINT ck_ledger_event_reference CHECK (
        ((CASE WHEN trade_id IS NULL THEN 0 ELSE 1 END)
         + (CASE WHEN dividend_id IS NULL THEN 0 ELSE 1 END)
         + (CASE WHEN settlement_id IS NULL THEN 0 ELSE 1 END)
         + (CASE WHEN funded_account_id IS NULL THEN 0 ELSE 1 END)
         + (CASE WHEN issued_plant_id IS NULL THEN 0 ELSE 1 END)) = 1
        AND (
            (kind IN ('INITIAL_CREDIT', 'TRADING_FUNDING') AND funded_account_id IS NOT NULL)
            OR (kind = 'ISSUE' AND issued_plant_id IS NOT NULL)
            OR (kind IN ('BUY', 'REDEEM') AND trade_id IS NOT NULL)
            OR (kind = 'GENERATION_REVENUE' AND settlement_id IS NOT NULL)
            OR (kind = 'DIVIDEND' AND dividend_id IS NOT NULL)
        )
    )
) ENGINE=InnoDB;

-- 발전소·거래·배당·정산 참조의 외래 키는 해당 테이블을 도입하는 마이그레이션에서 추가한다.

CREATE TABLE cash_entry (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    event_id BIGINT NOT NULL,
    account_id BIGINT NOT NULL,
    delta_krw BIGINT NOT NULL,
    balance_after_krw BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT uk_cash_entry_event_account UNIQUE (event_id, account_id),
    CONSTRAINT fk_cash_entry_event FOREIGN KEY (event_id) REFERENCES ledger_event (id),
    CONSTRAINT fk_cash_entry_account FOREIGN KEY (account_id) REFERENCES account (id),
    CONSTRAINT ck_cash_entry_delta CHECK (delta_krw <> 0),
    CONSTRAINT ck_cash_entry_balance CHECK (balance_after_krw >= 0)
) ENGINE=InnoDB;

CREATE INDEX ix_cash_entry_account_id ON cash_entry (account_id, id);
