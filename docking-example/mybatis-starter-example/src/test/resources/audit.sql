CREATE TABLE demo_audit (
    id BIGINT PRIMARY KEY,
    title VARCHAR(64) NOT NULL,
    create_time TIMESTAMP(6) WITH TIME ZONE,
    update_time TIMESTAMP(6) WITH TIME ZONE,
    is_delete TINYINT DEFAULT 0 NOT NULL
);
