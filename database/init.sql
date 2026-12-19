SET NAMES utf8mb4;
CREATE TABLE IF NOT EXISTS users (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,username VARCHAR(50) UNIQUE NOT NULL,password_hash VARCHAR(100) NOT NULL,
 name VARCHAR(40) NOT NULL,role VARCHAR(10) NOT NULL,phone VARCHAR(11),email VARCHAR(120)
);
CREATE TABLE IF NOT EXISTS repair_orders (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, reporter_id BIGINT NOT NULL, assignee_id BIGINT, request_id VARCHAR(64) NOT NULL,
 category VARCHAR(20) NOT NULL,building VARCHAR(32) NOT NULL,room VARCHAR(20) NOT NULL,description VARCHAR(500) NOT NULL,
 status VARCHAR(20) NOT NULL, result_desc VARCHAR(500), created_time DATETIME DEFAULT CURRENT_TIMESTAMP,
 updated_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,completed_at DATETIME,version INT DEFAULT 0,
 FOREIGN KEY(reporter_id) REFERENCES users(id), FOREIGN KEY(assignee_id) REFERENCES users(id),
 UNIQUE(reporter_id,request_id),INDEX(status,created_time),INDEX(assignee_id,status),INDEX(reporter_id,created_time)
);
CREATE TABLE IF NOT EXISTS order_images(order_id BIGINT PRIMARY KEY, mime VARCHAR(30),content MEDIUMBLOB NOT NULL, FOREIGN KEY(order_id) REFERENCES repair_orders(id));
-- Keep the first report photo in order_images for compatibility with existing installations.
CREATE TABLE IF NOT EXISTS order_photos (
 order_id BIGINT NOT NULL, stage VARCHAR(8) NOT NULL, position_no TINYINT NOT NULL,
 mime VARCHAR(30) NOT NULL, content MEDIUMBLOB NOT NULL,
 PRIMARY KEY(order_id,stage,position_no), FOREIGN KEY(order_id) REFERENCES repair_orders(id)
);
CREATE TABLE IF NOT EXISTS order_targets (
 order_id BIGINT PRIMARY KEY, priority CHAR(2) NOT NULL, response_minutes INT NOT NULL,
 completion_minutes INT NOT NULL, FOREIGN KEY(order_id) REFERENCES repair_orders(id)
);
CREATE TABLE IF NOT EXISTS order_notices (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, order_id BIGINT NOT NULL, kind VARCHAR(24) NOT NULL,
 actor_id BIGINT, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(order_id) REFERENCES repair_orders(id), FOREIGN KEY(actor_id) REFERENCES users(id),
 UNIQUE(order_id,kind)
);
CREATE TABLE IF NOT EXISTS order_logs(id BIGINT PRIMARY KEY AUTO_INCREMENT,order_id BIGINT NOT NULL,operator_id BIGINT NOT NULL,
 action VARCHAR(20),note VARCHAR(550),created_at DATETIME DEFAULT CURRENT_TIMESTAMP,FOREIGN KEY(order_id) REFERENCES repair_orders(id),FOREIGN KEY(operator_id) REFERENCES users(id));
CREATE TABLE IF NOT EXISTS order_reviews(order_id BIGINT PRIMARY KEY,reviewer_id BIGINT NOT NULL,rating INT NOT NULL CHECK(rating between 1 and 5),
 content VARCHAR(300),created_at DATETIME DEFAULT CURRENT_TIMESTAMP, FOREIGN KEY(order_id) REFERENCES repair_orders(id),FOREIGN KEY(reviewer_id) REFERENCES users(id));
CREATE TABLE IF NOT EXISTS repair_links (
 parent_id BIGINT PRIMARY KEY,child_id BIGINT NOT NULL UNIQUE,
 FOREIGN KEY(parent_id) REFERENCES repair_orders(id),FOREIGN KEY(child_id) REFERENCES repair_orders(id)
);
CREATE TABLE IF NOT EXISTS repair_dictionary (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,kind VARCHAR(12) NOT NULL,label VARCHAR(32) NOT NULL,
 enabled BOOLEAN NOT NULL DEFAULT TRUE,UNIQUE(kind,label)
);
INSERT IGNORE INTO repair_dictionary(kind,label) VALUES
 ('category','水暖'),('category','电气'),('category','门窗'),('category','家具'),('category','其他'),
 ('building','松园 1 栋'),('building','松园 3 栋'),('building','竹园 1 栋'),('building','竹园 2 栋'),('building','明德楼');
CREATE TABLE IF NOT EXISTS priority_rules (
 priority CHAR(2) PRIMARY KEY,response_minutes INT NOT NULL,completion_minutes INT NOT NULL
);
INSERT IGNORE INTO priority_rules VALUES ('P0',15,120),('P1',120,480),('P2',1440,2880),('P3',2880,5760);
CREATE TABLE IF NOT EXISTS staff_availability (
 user_id BIGINT PRIMARY KEY,enabled BOOLEAN NOT NULL DEFAULT TRUE,FOREIGN KEY(user_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS materials (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,name VARCHAR(40) UNIQUE NOT NULL,unit VARCHAR(8) NOT NULL,
 price DECIMAL(10,2) NOT NULL CHECK(price>=0),stock INT NOT NULL DEFAULT 0 CHECK(stock>=0),
 threshold INT NOT NULL DEFAULT 0,enabled BOOLEAN NOT NULL DEFAULT TRUE
);
CREATE TABLE IF NOT EXISTS inventory_records (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,material_id BIGINT NOT NULL,order_id BIGINT,operator_id BIGINT NOT NULL,
 delta INT NOT NULL,balance INT NOT NULL,price DECIMAL(10,2) NOT NULL,created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(material_id) REFERENCES materials(id),FOREIGN KEY(order_id) REFERENCES repair_orders(id),
 FOREIGN KEY(operator_id) REFERENCES users(id),UNIQUE(order_id,material_id)
);
CREATE TABLE IF NOT EXISTS order_materials (
 order_id BIGINT NOT NULL,material_id BIGINT NOT NULL,quantity INT NOT NULL,price DECIMAL(10,2) NOT NULL,
 PRIMARY KEY(order_id,material_id),FOREIGN KEY(material_id) REFERENCES materials(id),
 FOREIGN KEY(order_id) REFERENCES repair_orders(id)
);
CREATE TABLE IF NOT EXISTS operation_logs (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,operator_id BIGINT NOT NULL,module VARCHAR(24) NOT NULL,
 action VARCHAR(32) NOT NULL,target VARCHAR(64),outcome VARCHAR(16) NOT NULL,duration_ms BIGINT NOT NULL,
 created_at DATETIME DEFAULT CURRENT_TIMESTAMP,FOREIGN KEY(operator_id) REFERENCES users(id)
);
SET @hash='$2a$10$r.aMnRiU5JK6pjQND.dnsuKNCvX9xR8lSW.3L0zVGlQyHvLW9h/.K';
INSERT IGNORE INTO users(id,username,password_hash,name,role) VALUES (1,'student01',@hash,'周同学','USER'),(2,'teacher01',@hash,'李老师','USER'),(3,'admin01',@hash,'陈师傅','ADMIN'),(4,'admin02',@hash,'林师傅','ADMIN');
INSERT IGNORE INTO staff_availability(user_id) SELECT id FROM users WHERE role='ADMIN';
INSERT IGNORE INTO materials(name,unit,price,stock,threshold) VALUES
 ('水龙头','个',35,25,5),('密封胶带','卷',3,42,10),('连接软管','根',12,18,5),
 ('LED 灯管','支',18,4,5),('门锁','套',68,9,3),('合页','副',8,16,5);
CREATE TEMPORARY TABLE demo(id BIGINT,uid BIGINT,cat VARCHAR(20),building VARCHAR(32),room VARCHAR(20),descr VARCHAR(500),state VARCHAR(20),assignee BIGINT,dt DATETIME);
INSERT INTO demo VALUES
(1,1,'电气','竹园 2 栋','305','走廊感应灯不亮','PENDING',3,now() - interval 24 minute),
(2,2,'门窗','松园 1 栋','206','阳台推拉门卡住','ASSIGNED',4,now() - interval 42 minute),
(3,1,'家具','松园 3 栋','523','书桌抽屉滑轨脱落','IN_PROGRESS',4,now() - interval 65 minute),
(4,1,'其他','明德楼','201','空调开机后有异响','COMPLETED',4,now() - interval 93 minute),
(5,1,'水暖','竹园 1 栋','102','淋浴花洒接口渗水','PENDING',4,now() - interval 135 minute),
(6,2,'其他','明德楼','315','教室投影仪无信号','COMPLETED',4,now() - interval 172 minute),
(7,1,'门窗','竹园 2 栋','511','宿舍门锁无法反锁','CANCELED',4,now() - interval 204 minute),
(8,1,'家具','松园 1 栋','320','衣柜合页松动','IN_PROGRESS',4,now() - interval 241 minute),
(9,1,'电气','松园 3 栋','607','卫生间排气扇停转','ASSIGNED',4,now() - interval 294 minute),
(10,2,'门窗','明德楼','103','窗户关不严','PENDING',4,now() - interval 320 minute),
(11,1,'水暖','竹园 1 栋','101','洗衣房地漏堵塞','COMPLETED',4,now() - interval 920 minute),
(12,1,'电气','明德楼','203','自习室插座松动','COMPLETED',4,now() - interval 1840 minute),
(13,1,'家具','竹园 2 栋','305','床板固定螺丝脱落','PENDING',4,now() - interval 2760 minute),
(14,2,'电气','松园 1 栋','206','过道应急灯闪烁','ASSIGNED',3,now() - interval 3680 minute),
(15,1,'门窗','松园 3 栋','523','楼梯间门把手断裂','IN_PROGRESS',3,now() - interval 4600 minute),
(16,1,'其他','明德楼','201','饮水机出水量小','COMPLETED',3,now() - interval 5520 minute),
(17,1,'水暖','竹园 1 栋','102','洗手间水龙头滴水','PENDING',3,now() - interval 6440 minute),
(18,2,'门窗','明德楼','315','纱窗需要更换','COMPLETED',3,now() - interval 7360 minute),
(19,1,'电气','竹园 2 栋','511','会议室灯带故障','CANCELED',3,now() - interval 8280 minute),
(20,1,'家具','松园 1 栋','320','上铺护栏松动','IN_PROGRESS',3,now() - interval 9200 minute),
(21,1,'门窗','松园 3 栋','607','窗帘轨道损坏','ASSIGNED',3,now() - interval 10120 minute),
(22,2,'水暖','明德楼','103','实验室排水缓慢','PENDING',3,now() - interval 11040 minute),
(23,1,'其他','竹园 1 栋','101','空调遥控器失灵','COMPLETED',3,now() - interval 11960 minute),
(24,1,'家具','明德楼','203','公共区长椅损坏','COMPLETED',3,now() - interval 12880 minute);
DELETE d FROM demo d JOIN repair_orders o ON o.id=d.id;
INSERT INTO repair_orders(id,reporter_id,request_id,category,building,room,description,status,assignee_id,created_time,updated_time,completed_at,result_desc)
 SELECT id,uid,concat('demo-',id),cat,building,room,descr,state,if(state IN ('PENDING','CANCELED'),null,assignee),dt,dt+interval 15 minute,
 if(state='COMPLETED',dt+interval 15 minute,null),if(state='COMPLETED','已完成现场检修，测试后可正常使用。',null) FROM demo;
INSERT INTO order_logs(order_id,operator_id,action,note,created_at) SELECT id,uid,'create','已提交报修',dt FROM demo;
INSERT INTO order_logs(order_id,operator_id,action,note,created_at) SELECT d.id,3,'assign',concat('已派给',u.name),dt+interval 3 minute FROM demo d JOIN users u ON d.assignee=u.id WHERE state NOT IN ('PENDING','CANCELED');
INSERT INTO order_logs(order_id,operator_id,action,note,created_at) SELECT id,assignee,'accept','已接单',dt+interval 6 minute FROM demo WHERE state IN ('IN_PROGRESS','COMPLETED');
INSERT INTO order_logs(order_id,operator_id,action,note,created_at) SELECT id,assignee,'complete','已完成维修',dt+interval 15 minute FROM demo WHERE state='COMPLETED';
INSERT INTO order_logs(order_id,operator_id,action,note,created_at) SELECT id,uid,'cancel','已撤回报修',dt+interval 5 minute FROM demo WHERE state='CANCELED';
DROP TEMPORARY TABLE demo;
