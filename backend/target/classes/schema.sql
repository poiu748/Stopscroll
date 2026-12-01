CREATE TABLE IF NOT EXISTS app_user (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    email VARCHAR(254) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL,
    family_code CHAR(6) NULL,
    parent_id BIGINT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_app_user_email (email),
    UNIQUE KEY uk_app_user_family_code (family_code),
    CONSTRAINT fk_app_user_parent FOREIGN KEY (parent_id) REFERENCES app_user(id),
    CONSTRAINT chk_app_user_role CHECK (role IN ('NORMAL_USER', 'PARENT', 'CHILD'))
);

CREATE TABLE IF NOT EXISTS auth_session (
    token_hash CHAR(64) NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_auth_session_expiry (expires_at),
    CONSTRAINT fk_auth_session_user FOREIGN KEY (user_id) REFERENCES app_user(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS app_limit (
    parent_id BIGINT NOT NULL,
    child_id BIGINT NOT NULL,
    package_name VARCHAR(255) NOT NULL,
    app_name VARCHAR(255) NOT NULL,
    limit_minutes INT NOT NULL,
    limited BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (child_id, package_name),
    CONSTRAINT fk_app_limit_parent FOREIGN KEY (parent_id) REFERENCES app_user(id) ON DELETE CASCADE,
    CONSTRAINT fk_app_limit_child FOREIGN KEY (child_id) REFERENCES app_user(id) ON DELETE CASCADE,
    CONSTRAINT chk_app_limit_minutes CHECK (limit_minutes BETWEEN 1 AND 1440)
);

CREATE TABLE IF NOT EXISTS child_daily_score (
    child_id BIGINT NOT NULL,
    score_date DATE NOT NULL,
    points INT NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (child_id, score_date),
    CONSTRAINT fk_child_daily_score_user FOREIGN KEY (child_id) REFERENCES app_user(id) ON DELETE CASCADE,
    CONSTRAINT chk_child_daily_score_points CHECK (points BETWEEN 0 AND 1)
);

CREATE TABLE IF NOT EXISTS child_app_daily_usage (
    child_id BIGINT NOT NULL,
    usage_date DATE NOT NULL,
    package_name VARCHAR(255) NOT NULL,
    app_name VARCHAR(255) NOT NULL,
    usage_millis BIGINT NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (child_id, usage_date, package_name),
    CONSTRAINT fk_child_app_daily_usage_user FOREIGN KEY (child_id) REFERENCES app_user(id) ON DELETE CASCADE,
    CONSTRAINT chk_child_app_daily_usage_millis CHECK (usage_millis BETWEEN 0 AND 86400000)
);
