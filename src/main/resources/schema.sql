CREATE TABLE IF NOT EXISTS members (
    member_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    phone VARCHAR(32) NOT NULL,
    phone_key VARCHAR(20) NOT NULL UNIQUE,
    first_name VARCHAR(100) NOT NULL,
    last_name VARCHAR(100) NOT NULL,
    sex VARCHAR(10),
    birth_year SMALLINT,
    preferred_language VARCHAR(12),
    phone VARCHAR(32),
    care_manager VARCHAR(100),
    risk_score DECIMAL(6, 3),
    open_gaps JSON NOT NULL,
    last_contact_at VARCHAR(30),
    last_contact_outcome VARCHAR(50),
    outreach_consent VARCHAR(32),
    enrollment_status VARCHAR(32)
);

CREATE TABLE IF NOT EXISTS member_keys (
    member_key VARCHAR(32) PRIMARY KEY,
    member_id BIGINT NOT NULL,
    UNIQUE KEY uq_member_key_owner (member_key, member_id),
    CONSTRAINT fk_member_keys_member
        FOREIGN KEY (member_id) REFERENCES members (member_id)
        ON UPDATE CASCADE ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS claims (
    claim_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    member_key VARCHAR(32) NOT NULL,
    member_id BIGINT NOT NULL,
    code VARCHAR(50) NOT NULL,
    service_date CHAR(10) NOT NULL,
    received_date CHAR(10) NOT NULL,
    note VARCHAR(255),
    UNIQUE KEY uq_claim_identity (member_key, code, service_date, received_date),
    CONSTRAINT fk_claim_member_key
        FOREIGN KEY (member_key, member_id) REFERENCES member_keys (member_key, member_id)
        ON UPDATE CASCADE ON DELETE CASCADE
);
