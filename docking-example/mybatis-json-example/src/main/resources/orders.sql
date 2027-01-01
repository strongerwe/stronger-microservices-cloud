CREATE TABLE demo_order (
    id BIGINT PRIMARY KEY,
    scope_id BIGINT NOT NULL,
    status VARCHAR(2) NOT NULL,
    tags VARCHAR(4096),
    reviewer_ids VARCHAR(4096),
    note VARCHAR(256),
    host_tags VARCHAR(4096)
);

CREATE TABLE demo_status (
    scope_id BIGINT NOT NULL,
    code VARCHAR(2) NOT NULL,
    title VARCHAR(64) NOT NULL,
    PRIMARY KEY (scope_id, code)
);

CREATE TABLE mapping_probe (
    id BIGINT PRIMARY KEY,
    state_code VARCHAR(8),
    event_at TIMESTAMP(6) WITH TIME ZONE,
    local_time TIMESTAMP(6)
);

INSERT INTO demo_status VALUES
    (1, '01', '待支付'), (1, '02', '已支付'), (1, '03', '已发货'),
    (1, '04', '已完成'), (1, '05', '已取消'), (2, '01', '其他范围');

-- 同一列的字符串和数字分别保留原始类型。范围 2 的行排在所有可见订单之前。
INSERT INTO demo_order (id, scope_id, status, tags, reviewer_ids, note, host_tags)
SELECT X, 1, '0' || (MOD(X - 1, 5) + 1), '["01","a,b","01",""]',
       '[' || X || ',7]', '[7]', 'host:internal'
FROM SYSTEM_RANGE(1, 100);
INSERT INTO demo_order (id, scope_id, status, tags, reviewer_ids)
VALUES (101, 2, '01', '["hidden"]', '[101]');

INSERT INTO mapping_probe VALUES
    (1, 'MONDAY', TIMESTAMP WITH TIME ZONE '2027-01-01 08:00:00.123456+08:00',
     TIMESTAMP '2027-01-01 08:00:00.123456'),
    (2, 'UNKNOWN', NULL, NULL),
    (3, NULL, NULL, NULL);
