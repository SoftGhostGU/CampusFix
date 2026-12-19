CREATE TABLE IF NOT EXISTS assets (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,
 code VARCHAR(24) NOT NULL UNIQUE, name VARCHAR(48) NOT NULL,
 building VARCHAR(32) NOT NULL, room VARCHAR(20) NOT NULL, category VARCHAR(20) NOT NULL,
 state VARCHAR(12) NOT NULL DEFAULT 'ACTIVE' CHECK (state IN ('ACTIVE','PAUSED','RETIRED')),
 version INT NOT NULL DEFAULT 0,
 created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, INDEX(building,room)
);
CREATE TABLE IF NOT EXISTS order_assets (
 order_id BIGINT PRIMARY KEY, asset_id BIGINT NOT NULL,
 FOREIGN KEY(order_id) REFERENCES repair_orders(id), FOREIGN KEY(asset_id) REFERENCES assets(id)
);
INSERT IGNORE INTO assets(code,name,building,room,category) VALUES
 ('WT-001','淋浴花洒','竹园 1 栋','102','水暖'),
 ('EL-002','走廊感应灯','竹园 2 栋','305','电气'),
 ('AV-003','教室投影仪','明德楼','315','其他'),
 ('DR-004','阳台推拉门','松园 1 栋','206','门窗'),
 ('WT-005','实验室水槽','明德楼','103','水暖'),
 ('AC-006','壁挂空调','松园 3 栋','402','其他'),
 ('FR-007','书桌','松园 3 栋','523','家具'),
 ('EL-008','卫生间排气扇','松园 3 栋','607','电气');
INSERT IGNORE INTO order_assets(order_id,asset_id)
 SELECT o.id,a.id FROM repair_orders o JOIN assets a
 ON o.category=a.category AND o.building=a.building AND o.room=a.room
 WHERE o.request_id=concat('demo-',o.id) AND o.id IN (1,2,3,5,6,9,22);
