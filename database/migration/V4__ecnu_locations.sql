-- Curriculum demo. The room numbers, equipment, issues and resolutions are fictional.
-- Keep IDs, enabled flags, timestamps, QR links, reviews, materials and timelines.
CREATE TEMPORARY TABLE ecnu_labels(old_label VARCHAR(32) PRIMARY KEY, new_label VARCHAR(32) NOT NULL);
INSERT INTO ecnu_labels VALUES
 ('松园 1 栋','普陀·中北7舍'),('松园 3 栋','闵行·剑川路6号楼'),
 ('竹园 1 栋','闵行·剑川路15号楼'),('竹园 2 栋','普陀·中北18舍'),('明德楼','闵行·第四教学楼');
UPDATE repair_dictionary d JOIN ecnu_labels m ON d.label=m.old_label
 LEFT JOIN repair_dictionary existing ON existing.kind='building' AND existing.label=m.new_label
 SET d.label=m.new_label WHERE d.kind='building' AND existing.id IS NULL;
UPDATE repair_dictionary d JOIN ecnu_labels m ON d.label=m.old_label SET d.enabled=0 WHERE d.kind='building';
UPDATE repair_orders o JOIN ecnu_labels m ON o.building=m.old_label SET o.building=m.new_label,o.updated_time=o.updated_time;
UPDATE assets a JOIN ecnu_labels m ON a.building=m.old_label SET a.building=m.new_label;
DROP TEMPORARY TABLE ecnu_labels;

INSERT IGNORE INTO repair_dictionary(kind,label) VALUES
 ('building','闵行·剑川路9号楼'),('building','闵行·第二教学楼'),('building','闵行·化学楼'),
 ('building','闵行·人文楼'),('building','普陀·中北4舍'),('building','普陀·中北16舍'),
 ('building','普陀·中北17舍'),('building','普陀·田家炳教学楼'),('building','普陀·物理楼'),
 ('category','空调'),('category','门禁'),('category','多媒体');

CREATE TEMPORARY TABLE ecnu_demo(
 id BIGINT PRIMARY KEY, building VARCHAR(32), room VARCHAR(20), category VARCHAR(20),
 fault VARCHAR(500), resolution VARCHAR(500), asset_code VARCHAR(24), asset_name VARCHAR(48)
);
INSERT INTO ecnu_demo VALUES
 (1,'普陀·中北18舍','3层东走廊','电气','靠近305室的感应灯不亮，晚上经过时整段走廊较暗',NULL,'EL-002','走廊感应灯'),
 (2,'普陀·中北7舍','206','门窗','阳台推拉门卡在轨道中间，关门时下沿摩擦严重',NULL,'DR-004','阳台推拉门'),
 (3,'闵行·剑川路6号楼','523','家具','靠窗床位的书桌抽屉滑轨脱落，抽屉无法推回',NULL,'FR-007','寝室书桌'),
 (4,'闵行·人文楼','201','空调','研讨室空调启动后持续异响，出风量很小','清洁滤网并固定松动面板，试机后出风正常。',NULL,NULL),
 (5,'闵行·剑川路15号楼','1层公共浴室','水暖','靠门第二个淋浴位的花洒软管接口渗水',NULL,'WT-001','公共浴室花洒'),
 (6,'闵行·第四教学楼','315','多媒体','教室投影一直显示无信号，讲台电脑能正常显示课件','更换讲台视频连接线，复测课件投影正常。','AV-003','教室投影仪'),
 (7,'普陀·中北18舍','511','门窗','寝室门锁反锁旋钮转不动，门从里面无法反锁',NULL,NULL,NULL),
 (8,'普陀·中北4舍','320','家具','进门左侧衣柜合页松脱，柜门向外倾斜',NULL,NULL,NULL),
 (9,'闵行·剑川路6号楼','4层卫生间','电气','西侧公共卫生间排气扇不转，开启后有嗡鸣声',NULL,'EL-008','卫生间排气扇'),
 (10,'普陀·田家炳教学楼','103','门窗','教室后排靠走廊的窗户锁扣松动，关不严',NULL,NULL,NULL),
 (11,'闵行·剑川路15号楼','1层洗衣房','水暖','洗衣房地漏堵塞，洗衣机排水时地面出现积水','清理地漏滤网与排水口，连续放水测试无积水。',NULL,NULL),
 (12,'闵行·第二教学楼','203','电气','自习教室第三排靠窗插座面板松动','已由电工更换面板，检查固定及供电正常。',NULL,NULL),
 (13,'普陀·中北16舍','305','家具','上铺床板固定螺丝松动，翻身时床板晃动',NULL,NULL,NULL),
 (14,'普陀·中北17舍','1层入口','门禁','宿舍门禁刷校园卡后无提示，多名同学遇到相同情况',NULL,NULL,NULL),
 (15,'闵行·剑川路9号楼','3层楼梯间','门窗','楼梯间防火门把手断裂，开门困难',NULL,NULL,NULL),
 (16,'普陀·物理楼','2层茶水间','其他','饮水机常温出水口水流很小，接水耗时较长','更换出水阀并复测，流量已恢复。',NULL,NULL),
 (17,'闵行·剑川路6号楼','3层东盥洗室','水暖','靠窗洗手池水龙头关紧后仍持续滴水',NULL,NULL,NULL),
 (18,'闵行·第四教学楼','211','门窗','讲台旁的窗户限位器脱落，窗扇无法固定','更换限位器并复核各档开合情况。',NULL,NULL),
 (19,'普陀·田家炳教学楼','511','多媒体','讲台无线话筒声音断续，后排听不清',NULL,NULL,NULL),
 (20,'普陀·中北7舍','320','家具','上铺护栏连接处松动，晃动幅度较大',NULL,NULL,NULL),
 (21,'闵行·剑川路6号楼','402','空调','寝室空调制冷时室内机滴水，靠墙桌面被打湿',NULL,'AC-006','寝室壁挂空调'),
 (22,'闵行·化学楼','103','水暖','实验室清洗水槽排水缓慢，排水管接头有水滴',NULL,'WT-005','实验室清洗水槽'),
 (23,'普陀·中北18舍','2层自习室','电气','靠门一排灯管频繁闪烁，影响晚自习','更换故障灯管，复测照明稳定。',NULL,NULL),
 (24,'闵行·人文楼','203','家具','研讨室后排课桌桌腿松动，书写时桌面晃动','更换紧固件并调平桌脚，课桌已稳固。',NULL,NULL);

-- Only enrich original, untouched demo rows. Submitted descriptions and staff results are retained.
UPDATE repair_orders o JOIN ecnu_demo d ON d.id=o.id AND o.request_id=concat('demo-',d.id)
 SET o.building=d.building,o.room=d.room,o.category=d.category,o.description=d.fault,
     o.result_desc=coalesce(d.resolution,o.result_desc),o.updated_time=o.updated_time
 WHERE o.version=0;
UPDATE assets a JOIN ecnu_demo d ON d.asset_code=a.code
 SET a.name=d.asset_name,a.building=d.building,a.room=d.room,a.category=d.category WHERE a.version=0;
INSERT IGNORE INTO assets(code,name,building,room,category) VALUES
 ('AC-009','研讨室空调','闵行·人文楼','201','空调'),
 ('IC-010','入口读卡器','普陀·中北17舍','1层入口','门禁'),
 ('AV-011','讲台无线话筒','普陀·田家炳教学楼','511','多媒体'),
 ('WT-012','洗衣房地漏','闵行·剑川路15号楼','1层洗衣房','水暖');
INSERT IGNORE INTO order_assets(order_id,asset_id)
 SELECT o.id,a.id FROM repair_orders o JOIN ecnu_demo d ON d.id=o.id
 JOIN assets a ON a.building=o.building AND a.room=o.room AND a.category=o.category
 WHERE o.request_id=concat('demo-',d.id) AND o.version=0
 AND a.code IN ('AC-006','AC-009','IC-010','AV-011','WT-012');
DROP TEMPORARY TABLE ecnu_demo;
