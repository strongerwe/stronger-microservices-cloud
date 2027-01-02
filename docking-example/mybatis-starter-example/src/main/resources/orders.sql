CREATE TABLE demo_order (
    id BIGINT PRIMARY KEY,
    scope_id BIGINT NOT NULL,
    status VARCHAR(2) NOT NULL
);

-- 106 属于另一可见范围，107 状态不同。预期范围 1 的第二页为 103、102。
INSERT INTO demo_order (id, scope_id, status) VALUES
    (103, 1, '01'), (105, 1, '01'), (101, 1, '01'), (104, 1, '01'),
    (102, 1, '01'), (106, 2, '01'), (107, 1, '02');
