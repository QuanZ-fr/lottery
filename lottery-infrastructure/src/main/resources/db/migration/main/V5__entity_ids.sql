CREATE TABLE lottery_id_sequence (
    sequence_name VARCHAR(32) NOT NULL PRIMARY KEY,
    next_id BIGINT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Start above the IDs produced by the retired Snowflake generators in existing deployments.
INSERT INTO lottery_id_sequence (sequence_name, next_id) VALUES ('participation_and_order', 4611686018427387904);
