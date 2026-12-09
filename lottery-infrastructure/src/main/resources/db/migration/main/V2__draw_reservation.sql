-- One row per participation (take id): the draw decision and the prize stock it reserved.
CREATE TABLE IF NOT EXISTS draw_reservation (
    id BIGINT NOT NULL AUTO_INCREMENT,
    take_id BIGINT NOT NULL,
    user_id VARCHAR(64) NOT NULL,
    strategy_id BIGINT NOT NULL,
    award_id VARCHAR(64) NULL,
    reservation_state VARCHAR(12) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_draw_reservation_take (take_id),
    KEY idx_draw_reservation_expiry (reservation_state, created_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
