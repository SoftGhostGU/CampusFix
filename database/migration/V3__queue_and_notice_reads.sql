-- MySQL appends the primary key to secondary indexes, including the time sort tie-breaker.
CREATE INDEX idx_queue_building_status_time ON repair_orders(building,status,created_time);
CREATE INDEX idx_queue_created ON repair_orders(created_time);
CREATE INDEX idx_logs_action_order_time ON order_logs(action,order_id,created_at);

CREATE TABLE notice_reads (
    user_id BIGINT PRIMARY KEY,
    through_id BIGINT NOT NULL,
    FOREIGN KEY (user_id) REFERENCES users(id),
    FOREIGN KEY (through_id) REFERENCES order_notices(id)
);
