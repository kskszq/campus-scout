CREATE TABLE IF NOT EXISTS tb_visit_appointment (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    shop_id BIGINT UNSIGNED NOT NULL,
    shop_name VARCHAR(128) NOT NULL,
    visit_at DATETIME NOT NULL,
    request_id CHAR(36) CHARACTER SET ascii NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_visit_user_request (user_id, request_id),
    KEY idx_visit_user_time (user_id, visit_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
