CREATE TABLE user_sessions (
    token_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    user_id BIGINT NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX ix_user_sessions_expiry (expires_at),
    FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE TABLE operation_requests (
    user_id BIGINT NOT NULL,
    request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    action_code VARCHAR(80) NOT NULL,
    payload_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    result_json JSON,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (user_id, request_id),
    FOREIGN KEY (user_id) REFERENCES users (id)
);

ALTER TABLE stock_movements
    ADD CONSTRAINT uq_stock_single_reversal UNIQUE (reversal_of_id);

INSERT INTO stock_locations (code, name) VALUES ('UTAMA', 'Gudang utama');
INSERT INTO workshop_bays (code, name) VALUES ('BAY-01', 'Area servis 1');
