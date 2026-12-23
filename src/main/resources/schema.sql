CREATE TABLE IF NOT EXISTS tenants (
    tenant_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tenant_name VARCHAR(100) NOT NULL UNIQUE
);

INSERT INTO tenants (tenant_name)
VALUES ('Cascadia')
ON DUPLICATE KEY UPDATE tenant_name = VALUES(tenant_name);

CREATE TABLE IF NOT EXISTS members (
    member_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    phone VARCHAR(32) NOT NULL,
    phone_key VARCHAR(20) NOT NULL UNIQUE,
    first_name VARCHAR(100) NOT NULL,
    last_name VARCHAR(100) NOT NULL,
    sex VARCHAR(10),
    birth_year SMALLINT,
    preferred_language VARCHAR(12),
    care_manager VARCHAR(100),
    risk_score DECIMAL(6, 3),
    open_gaps JSON NOT NULL,
    last_contact_at VARCHAR(30),
    last_contact_outcome VARCHAR(50),
    outreach_consent VARCHAR(32),
    enrollment_status VARCHAR(32),
    weeks_since_last_contact DECIMAL(18, 6) NOT NULL,
    ranking_key DECIMAL(24, 12) NOT NULL,
    INDEX idx_members_tenant_care_manager_ranking (tenant_id, care_manager, ranking_key DESC, member_id),
    CONSTRAINT fk_members_tenant
        FOREIGN KEY (tenant_id) REFERENCES tenants (tenant_id)
        ON UPDATE CASCADE ON DELETE RESTRICT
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

CREATE TABLE IF NOT EXISTS ingestion_failures (
    failure_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    ingestion_run_id CHAR(36) NOT NULL,
    record_type ENUM('member', 'claim') NOT NULL,
    source_resource VARCHAR(255) NOT NULL,
    record_index INT,
    payload LONGTEXT NOT NULL,
    failure_reason TEXT NOT NULL,
    failed_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX idx_ingestion_failures_run (ingestion_run_id),
    INDEX idx_ingestion_failures_type_time (record_type, failed_at)
);

