CREATE TABLE demo_order (
    id BIGINT PRIMARY KEY,
    scope_id BIGINT NOT NULL,
    status VARCHAR(2) NOT NULL,
    create_time TIMESTAMP NOT NULL,
    amount DECIMAL(12, 2) NOT NULL
);
CREATE TABLE demo_order_item (
    id BIGINT PRIMARY KEY,
    order_id BIGINT NOT NULL REFERENCES demo_order(id)
);

-- 106 属于其他范围，107 的状态不匹配。前五笔同一时刻创建。
INSERT INTO demo_order (id, scope_id, status, create_time, amount) VALUES
    (103, 1, '01', '2027-01-01 10:00:00', 30),
    (105, 1, '01', '2027-01-01 10:00:00', 50),
    (101, 1, '01', '2027-01-01 10:00:00', 10),
    (104, 1, '01', '2027-01-01 10:00:00', 40),
    (102, 1, '01', '2027-01-01 10:00:00', 20),
    (106, 2, '01', '2027-01-01 10:00:00', 60),
    (107, 1, '02', '2027-01-01 10:00:00', 70);

INSERT INTO demo_order_item (id, order_id) VALUES
    (11, 101), (21, 102), (31, 103), (32, 103),
    (41, 104), (51, 105), (61, 106), (71, 107);
