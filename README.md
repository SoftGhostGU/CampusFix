# CampusFix 2.2.0

华东师范大学闵行、普陀两校区的报修课程演示项目。Vue 3、Vite、Pinia、Axios、Spring Boot 3.5.4、Spring Security、Spring JDBC、MySQL 8。前端采用 shadcn-vue（New York）、Tailwind CSS 4 与 Lucide，基于 tweakcn Nature 浅色主题调整品牌色与中文字体。开发环境使用 JDK 17、Maven 3.9、Node 24 和 Chrome。

[双校区报修](#华东师范大学报修场景) · [7 分钟汇报](#课程汇报速查) · [性能与验证](#v22-后端验证与性能) · [新版工作区](#新版工作区) · [跨页面助手](#跨页面助手) · [设备与扫码](#设备档案与扫码报修) · [工程化演示](#工程化演示) · [本地启动](#windows-本地预览) · [Docker 启动](#docker-整套运行)

## 华东师范大学报修场景

这是 JavaEE 课程演示系统，使用本项目的测试账号。提交只写入演示数据库，学校后勤不会收到工单。校区与楼宇名称参考学校公开资料，具体房间、设备、人员、故障和处理结果均为虚构。按两校区带注记地图及公开资料整理了 [209 条楼宇和服务点记录](docs/ecnu-buildings.md)，其中闵行 92 处、普陀 103 处开放演示报修，另有 14 处旧址或使用情况待核实，默认停用。地点数包含分区与服务点，不能当作学校实际楼栋总数。

| 校区 | 宿舍示例 | 教学办公楼示例 | 可演示的报修 |
| --- | --- | --- | --- |
| 闵行校区 · 东川路 500 号 | 剑川路 6 号楼、虹梅南路 12 号楼 | 第四教学楼、化学楼、实验楼 A 座、光学大楼 | 6 号楼 3 层东盥洗室水龙头滴水、第四教学楼 315 投影无信号 |
| 普陀校区 · 中山北路 3663 号 | 中北 18 舍、同普路 12 号楼、白玉路研究生公寓 | 田家炳教学楼、文史楼、格致楼（原物理楼） | 中北 18 舍走廊感应灯不亮、中北 17 舍入口门禁刷卡无响应 |

- [学生报修表单](docs/assets/ecnu-form.png) 可选校区、楼栋，填写房间号或公共区域。切换校区会清除旧楼栋与房间。选择水暖、电气、门窗、家具、空调、门禁、多媒体或其他后，可点选常见维修项目再补充描述。扫码时以设备档案为准。
- 管理端在「楼栋」下拉框选「闵行校区全部楼栋」或「普陀校区全部楼栋」，也可精确到一栋楼。工单队列、设备台账、统计、热力图和 Excel 使用同一范围。新增楼栋时选择所属校区，填写楼名即可。
- 报修助手可输入“闵行校区剑川路6号楼3层东盥洗室，靠窗水龙头关紧后仍然漏水”。管理员可问“普陀校区的维修周报”或“闵行校区待派单工单”。统计页的周报快捷按钮默认查全校。
- [Flyway V4](database/migration/V4__ecnu_locations.sql) 将原有五个预置楼名统一映射为带校区前缀的楼名，保留自定义地点。只重写未流转的预置样例内容和未编辑的预置设备。[Flyway V5](database/migration/V5__ecnu_buildings.sql) 扩充楼宇和分组，保留 24 张样例工单、12 台设备和已有业务数据。历史迁移文件保留原样，单独执行 `init.sql` 只有初始基线，启动后端后才会应用全部迁移。
- 楼名与分组保存在 MySQL 的 `repair_dictionary` 表。前端通过 `GET /api/options` 读取并按校区、分组、楼号展示。管理员可在「系统管理 → 基础字典」搜索楼名或别名、添加或停用楼栋。输入“闵行 6 号楼”时助手会提示补充剑川路或虹梅南路。
- API 保持 `building` 字段。报修提交完整名称，例如 `普陀·中北18舍`。工单和统计查询也可传 `闵行校区` 或 `普陀校区`。校区范围只用于查询，不能代替具体报修位置。

校区和生活场景参考[华东师大后勤保障部](https://houqin.ecnu.edu.cn/)、[学生公寓介绍](https://houqin.ecnu.edu.cn/10852/)及[剑川路学生公寓报道](https://www.ecnu.edu.cn/info/1094/60119.htm)。教学楼名称参考[学生自修教室说明](https://xxgk.ecnu.edu.cn/_upload/article/files/5b/d8/5b5065094d2fa501bfca80f44fdb/0ec5f06f-9eb5-43fe-bd52-abe5c5208487.pdf#page=88)和[校园服务点列表](https://eoffice.ecnu.edu.cn/cardpost/)。需要实际报修时请使用学校公布的[修缮管理渠道](https://houqin.ecnu.edu.cn/28805/list.htm)或[教室维护渠道](https://houqin.ecnu.edu.cn/jsgl/list.htm)。

## 手机报修与管理端连续处理

- [手机表单](docs/assets/ecnu-form.png)将校区、楼栋和房间放在一起。8 种默认类型先显示水暖、电气、门窗，其他从「更多」选择。扫码可直接带入位置和类型。错误摘要中的每项都可以定位到对应字段。
- [照片暂存](database/migration/V6__report_uploads.sql)支持按张重试。选图后先在浏览器预览，点提交后逐张调用 `POST /api/repair_orders/photos`，成功的照片在当前页面重试时跳过。每人最多暂存 15 个不同文件，30 分钟失效，每 5 分钟清理过期记录。刷新或关闭页面会丢失本地草稿。
- 最终提交按顺序传 `photoToken`，同一事务内保存工单、照片与日志，并删除已使用的暂存记录。旧客户端仍可直接传 `image`。若成功响应丢失，重复提交会按报修人、`requestId` 和实际内容核对，避免重复建单。
- [完工评价](docs/assets/ecnu-review.png)紧跟维修结果。管理员可在「排序」菜单切换时间顺序，单独移除筛选条件。完工后若不再符合筛选，保留当前详情，点击「查看下一单」才切换。统计的类型链接沿用日期和楼栋。

## 课程汇报速查

本项目对应 JavaEE 课程 B 题。用一张漏水报修单串起用户提交、审核派单、维修领料、完工评价和返修。普通用户包括学生和教师，管理员兼维修人员。现场建议使用两个独立的浏览器会话，分别登录 student01、admin01。并发演示另用 admin02。

### 7 分钟演示顺序

| 时间 | 屏幕操作 | 要讲清的技术点 |
| --- | --- | --- |
| 0:00–0:40 | 展示下方架构图，说明成员分工 | Vue 通过 REST API 访问 Spring Boot，数据保存在 MySQL。权限、状态和事务由后端控制 |
| 0:40–2:00 | 学生通过设备编号 WT-005 带入位置，上传漏水照片，核对 AI 草稿后提交。管理员打开智能调度查看推荐 | 模型协助识图和选择只读工具。后端计算工作量，人确认后才写入 |
| 2:00–3:10 | 先退回补充，再重新提交。展示双管理员并发派单测试及审计记录 | 同一版本只允许一次有效派单。失败方收到 409，刷新即可查看最新处理人 |
| 3:10–4:50 | 把演示单派给自己并接单，先尝试超量领用，再按实际数量完工 | 工单、材料、流水、日志共享事务。失败时全部回滚，成功后才推送 SSE |
| 4:50–5:40 | 学生评价并申请返修，点击关联工单往返查看 | 保留原单、维修结果与评价，返修通过独立工单继续流转 |
| 5:40–6:30 | 打开设备履历，对照领用流水、维修时限和操作审计 | 成本按领用时单价计算，工单时限有快照，AOP 记录操作结果 |
| 6:30–7:00 | 回到统计页，点「助手 → 维修周报」，对照提交数、查看楼栋排名并下载报告 | 说明测试范围、AI 的使用边界与成员贡献 |

### 三个可以复现的答辩场景

**一、两名管理员同时派同一张工单**

1. 在独立演示库启动前后端，在 `frontend` 执行 `npx playwright test management.spec.js -g "并发派单" --reporter=list`。脚本会创建测试工单和测试物资，建议提前运行，保留终端输出。SSE 会自动刷新页面，手动同时点击难以稳定重现。
2. 脚本在两个独立会话中携带相同的 `version` 派给不同的人。预期一个 HTTP 200、一个 409，版本号只增加一次，时间线中只有一条成功派单记录。到「系统管理 → 操作审计」搜索终端输出的工单编号，例如 `#29`，可看到两次尝试。
3. 对照 [OrderRepository.update](backend/src/main/java/campus/repository/OrderRepository.java) 讲解 SQL 的条件更新。数据库同时匹配工单 ID、原状态和版本号，受影响行数为零时拒绝过期操作。脚本还让两张工单争用最后一件物资，验证仅一张完工，另一张保留在维修中。

**二、库存不足时验证事务回滚**

1. 打开「物资库存」，记下水龙头和密封胶带的库存及流水。用自己已接单的工单填写维修结果，展开「领用物资」，先选水龙头 1 个，再填一个超过当前库存的密封胶带数量。
2. 提交后核对库存不足提示。工单仍为维修中，第一项库存不变，没有新增领用流水、完工记录或完工通知。审计页仍能看到这次失败。输入的维修结果保留，可直接修改数量。
3. 默认单价下，水龙头 1 个、密封胶带 2 卷、连接软管 1 根合计 **35 + 2 × 3 + 12 = 53 元**。确认三项都有库存后提交，查看完工明细、流水及累计材料费。修改单价后，历史费用不变。无耗材时可直接完工。
4. 打开 [OrderService](backend/src/main/java/campus/service/OrderService.java) 和 [InventoryRepository](backend/src/main/java/campus/repository/InventoryRepository.java)。同一事务先校验并更新工单，再按物资编号升序扣减库存。每次扣减都由数据库检查余额并写入价格快照。任一项失败会抛出业务异常，回滚此前写入。固定加锁顺序减少多种物资交叉领用时的死锁风险。

**三、从 AI 识图到人工确认派单**

1. 确认后端已读取本机密钥。学生选择「我要报修」，上传 [示例照片](database/fixtures/sink.jpg)，点击「AI 识别并拟写报修单」。核对故障类型和描述，填写位置。若要演示紧急筛选，可在演示库手动选择 P0。
2. 管理员打开「智能调度」，输入“把今天紧急的水暖工单分给负载最低的师傅”。展示当前负载和推荐理由，只勾选自己的演示单，确认后由对应人员接单。也可只预览方案，再手动派给自己。
3. 解释推荐依据、权限边界及确认时的版本校验。网络或模型不可用时，手动填写报修单，点击「推荐派单方案」直接查询本地数据库。该快捷操作不需要模型，汇报时请明确说明。

### 业务架构与代码定位

```mermaid
flowchart LR
  UI[Vue 3 / Pinia] --> SEC[Spring Security 会话与 CSRF]
  SEC --> API[REST Controller]
  API --> ORD[OrderService 工单事务]
  API --> INV[InventoryService 库存]
  API --> CFG[字典与时限配置]
  ORD --> ASSET[AssetService 设备校验与关联]
  ASSET --> REPO
  ORD --> INV
  ORD --> REPO[Spring JDBC Repository]
  INV --> REPO
  CFG --> REPO
  REPO --> DB[(MySQL 8)]
  ORD --> EVT[Spring 事件]
  EVT -->|提交后| SSE[SSE 刷新列表和通知]
  EVT -. 提交后可选 .-> REDIS[Redis Pub/Sub]
  REDIS --> PEER[其他实例按角色与账号推送]
  REPO -. AOP 计时 .-> MET[Micrometer / Actuator]
  API -. 注解拦截 .-> LOG[Spring AOP 操作审计]
  LOG --> DB
```

```mermaid
stateDiagram-v2
  [*] --> 待派单
  待派单 --> 待补充: 退回并说明原因
  待补充 --> 待派单: 补充说明和可选照片
  待补充 --> 已撤回
  待派单 --> 已撤回
  待派单 --> 待接单: 审核派单
  待接单 --> 待接单: 改派并说明原因
  待接单 --> 维修中: 仅当前处理人
  维修中 --> 已完成: 完工和可选领用
  已完成 --> [*]
  已撤回 --> [*]
  note right of 已完成
    原单可评价一次
    返修另建关联新单
  end note
```

| 版本与入口 | 实现与边界 | 代码与表 |
| --- | --- | --- |
| v1.5 工单详情 | 待补充可重新提交或撤回，补充说明进入时间线，现场照片合计最多 5 张。只允许待接单改派，原处理人失去接单权限。每张完工单可申请一次直接返修，新单继承位置、类型及优先级，使用本次原因和新时限 | [OrderStatus](backend/src/main/java/campus/domain/OrderStatus.java)、[Detail.vue](frontend/src/Detail.vue)、`repair_links`、`order_logs` |
| v1.6 物资库存 | 物资新增与停用、采购入库、预警线、流水、工单领用和按物资汇总的历史费用。预置库存为期初余额，流水从实际入库和领用开始。低库存按可用物资的库存 ≤ 预警线判断 | [InventoryService](backend/src/main/java/campus/service/InventoryService.java)、`materials`、`inventory_records`、`order_materials` |
| v1.7 系统管理 | 可新增、停用和恢复楼栋与分类。名称变更可新增正确名称后停用旧项，历史筛选保留。派单暂停同时影响手动与智能派单，账号仍能处理已有任务。每类配置至少保留一个可用选项 | [SettingsRepository](backend/src/main/java/campus/repository/SettingsRepository.java)、`repair_dictionary`、`staff_availability`、`priority_rules` |
| v1.7 操作审计 | 记录有注解的工单操作、智能派单确认、物资和配置变更。查询支持人员、模块、操作、对象编号与结果。切面在业务事务外记录成功或失败及耗时，不保存请求正文、图片、密码或密钥。进入控制器前被拦截的请求不在此表 | [AuditAspect](backend/src/main/java/campus/controller/AuditAspect.java)、`operation_logs` |

## 新版工作区

v2.1 可以在汇报时用同一张水槽漏水工单演示两种角色。以下截图来自独立演示库，实际账号的工单数量、时限和费用会随业务数据变化。

![管理员对照工单列表、时限、现场照片和人员负载派单](docs/assets/workspace-dispatch.png)

| 入口 | 演示操作 | 对应技术 |
| --- | --- | --- |
| [我的报修](docs/assets/workspace-student.png) | 首页优先提示待补充的工单，否则展示最近一张未结工单。点「待评价」查看已完成且未评分的本人记录 | 在服务端先绑定当前用户，再按状态和评分筛选、统计及分页。待评价是已结束的一部分 |
| [设备报修](docs/assets/asset-report.png) | 桌面点「输入设备编号」并查询 WT-005，手机可扫码进入。试着切换紧急程度，查看对应的接单时限 | 设备带入位置和故障类型。接单时限取自系统管理中的优先级规则 |
| [维修工单](docs/assets/workspace-dispatch.png) | 按 `/` 聚焦搜索，点首行审核。用详情栏的上下箭头切换本页工单，选择处理人后核对在手数量 | 选中行与路由同步，未提交内容受离开确认保护。在手数量合计待接单与维修中 |
| [工单详情](docs/assets/workspace-detail.png) | 接单后回到手机查看进度、通知和处理记录 | 工单变更经 SSE 通知，状态和期限来自后端。预警数量随列表筛选变化 |
| [维修统计](docs/assets/workspace-stats.png) | 选择楼栋和日期，对照两期折线。悬停或用左右方向键看对应日期。点热力图跳回工单，导出 Excel 核对明细 | 上期为紧邻所选区间、天数相同的时间段，沿用同一楼栋条件。材料费只统计所选工单，按领用时数量和历史单价计算 |

桌面管理表格正文 13 px，辅助信息 12 px。宽度超过 1150 px 时可并排显示队列和 420 px 详情栏。窗口至少 1260 px 时，助手占用右侧 430 px，主页面可继续操作。剩余空间较小时优先保留详情。手机助手全屏打开，关闭后回到原页面。周报固定为全校最近 7 个自然日，统计页采用其他筛选时入口会明确显示「全校近 7 天周报」。

[查询及统计 SQL](backend/src/main/java/campus/repository/OrderQueryRepository.java) · [趋势图](frontend/src/TrendChart.vue) · [响应式布局](frontend/src/workspace.css) · [工作区回归测试](frontend/tests/workspace.spec.js)

## 设备档案与扫码报修

v1.8 将一台设备与历次报修关联起来。管理员在「设备档案」中搜索编号、名称或房间，查看维修履历、未结工单数、累计完工次数与材料费。设备编号创建后固定，可调整位置、修改名称、暂停和恢复报修。报废需二次确认，报废后保留履历，不能再编辑。

![管理员查看实验室清洗水槽的维修记录及领料成本](docs/assets/asset-register.png)

**课上可用同一张标签演示两种权限。**

1. 以管理员打开 [设备档案](http://127.0.0.1:5173/admin/assets)，选择实验室清洗水槽 `WT-005`。标签可单独打印，或下载 PNG 二维码。二维码由浏览器本地生成，只含报修地址和设备编号。
2. 在学生会话打开 [模拟扫码链接](http://127.0.0.1:5173/my/orders/new?asset=WT-005)，即使先登录，也会回到对应表单。另一个入口是「我要报修 → 关联设备编号」。核对闵行校区化学楼 103、水暖和设备名称，填写描述、上传照片。解绑后可继续普通报修。管理员打开同一链接会定位到设备档案。
3. 管理员接单后领用 1 根连接软管和 2 卷密封胶带。按初始单价，本次材料费为 12 + 2 × 3 = 18 元。完工后从工单跳回档案，核对新增的记录、完工次数和材料费。返修新单也会继承设备关联。
4. 可暂停设备，验证旧标签无法再用于新报修，已有工单仍可查看和处理。演示后恢复启用。

[查看学生端扫码表单](docs/assets/asset-report.png) · [设备服务](backend/src/main/java/campus/service/AssetService.java) · [履历及成本 SQL](backend/src/main/java/campus/repository/AssetRepository.java) · [扫码端到端测试](frontend/tests/assets.spec.js)

**手机扫码的地址要求**　标签使用当前浏览器的站点地址。默认预览只监听本机，手机上的 127.0.0.1 指向手机自身。真机演示时，请从手机可访问的受信任站点打开管理员页面并重新打印。不要直接使用文档截图里的测试二维码。没有可访问的演示站点时，可在同一台电脑上用两个浏览器会话打开上述模拟链接。

**数据口径**　`assets` 保存设备，`order_assets` 用工单主键限制每单至多关联一台设备。新报修在事务内再次查询可用设备，核对楼栋、房间和分类，避免篡改表单。工单保留提交时的位置，后续调整设备位置不会改写旧记录。累计次数只计完工单，未结数排除完工与撤回。费用使用领用单价快照，不含人工费。先按工单汇总耗材，再按设备统计，避免同一张工单领用多项物资造成重复计数。

## v2.2 后端验证与性能

**答辩时选讲 30 秒**　管理员先按楼栋和待派单状态过滤，打开[运行摘要](http://127.0.0.1:5173/api/ops/campus)，说明慢的是哪类数据库操作。再用下表解释为何先分页再查详情。有时间时，用同一管理员账号打开两个独立浏览器会话，在一个窗口点击「全部标为已读」，另一个窗口会同步清除角标。

### 工单列表为什么更快

[查询代码](backend/src/main/java/campus/repository/OrderQueryRepository.java) 在同一个只读事务里计算各状态数量，直接合计出当前筛选总数。列表先取本页 ID，再关联设备、人员及照片标记。多状态用参数化的 `IN` 条件，提交时间相同时按工单 ID 稳定排序。关键词、预警和待评价仍在分页前筛选，普通账号始终只查本人。

| 本机 MySQL 8.4 测量 | 优化前 | v2.2 |
| --- | ---: | ---: |
| 工单列表数据访问耗时中位数 | 70.895 ms | 19.809 ms |
| 仅取首页 10 个 ID 时索引实际读取行数 | 378 | 10 |
| 该 ID 查询所用索引 | `status`，读取后再筛楼栋 | `idx_queue_building_status_time`，覆盖楼栋、状态和时间 |

- 第一行来自两次独立容器运行，分别使用改造前和当前的列表代码。在 24 张种子单之外追加 30,000 张模拟单，40 栋，T1 楼待派单命中 250 张，每页 10 张。预热 2 次后取 7 次的中位数，包含分组和列表查询，不含 HTTP 与浏览器渲染。该场景耗时约降低 72%，其他筛选和机器上可能不同。
- 后两行在同一测试库刷新统计信息后，对同一条 ID 查询分别忽略和启用 V3 新索引，用 `EXPLAIN ANALYZE` 对比。这里只比较取 ID 时的索引读数，列表整体仍需统计所有命中的工单。另有时间索引用于日期范围、日志组合索引用于按工单聚合接单时间。
- 在项目根目录启动 Docker 后运行 `mvn -B -f backend/pom.xml -Pintegration verify`。搜索输出中的 `CF_BENCH` 可查看当前版本的 7 个样本、中位数和两份执行计划。旧版整体耗时为改造前留存的基线。测试在 [CampusFixIT](backend/src/test/java/campus/CampusFixIT.java) 中用 Testcontainers 1.21.4 创建并销毁专用 MySQL，不向预览库写入样本。首次运行需下载镜像。
- 同一命令还验证越权读写、并发派单只成功一次、第二项物资不足时整单回滚、筛选与分页、通知权限和已读进度、接口文档与监控权限。默认 `mvn test` 无需 Docker，CI 另跑集成测试和双实例浏览器测试。

### 管理员接口与监控

| 入口 | 读法 |
| --- | --- |
| [Swagger UI](http://127.0.0.1:5173/api/swagger-ui.html) | 41 项业务操作按职责分组，列出工单筛选字段、图片表单、版本冲突与错误结构。文档仅供查看。登录与退出由 Spring Security 处理，流程见文档顶部 |
| [运行摘要](http://127.0.0.1:5173/api/ops/campus) | [CampusEndpoint](backend/src/main/java/campus/config/CampusEndpoint.java) 按当前实例启动后的 HTTP 计时数据汇总匹配到的业务 API。排除文档、监控和通知长连接。4xx 单列，5xx 占比为 `serverErrorPercent`，`meanMs` 是平均耗时 |
| [数据访问计时](http://127.0.0.1:5173/api/ops/metrics/campus.repository.duration) | [RepositoryMetrics](backend/src/main/java/campus/config/RepositoryMetrics.java) 统计一次 Repository 方法调用，可能包含多条 SQL。运行摘要按平均耗时列出前十项，`maxMs` 为 Micrometer 时间窗口内最大值。达到 300 ms 时累加 `slowCalls` 并记录方法名和耗时，可用 `CAMPUS_SLOW_QUERY_MS` 调整阈值。定位具体语句再看执行计划 |
| [服务健康](http://127.0.0.1:5173/api/ops/health) | 查看数据库和已启用的 Redis 健康状态。运行指标按实例统计，重启后重新累计 |

### 跨实例通知

[已读接口](backend/src/main/java/campus/controller/NoticeController.java) 用 `PUT /api/notices/read?through=通知编号` 保存当前账号已看到的位置。服务端只接受该账号可见的编号，用 `GREATEST` 避免旧设备覆盖新进度。旧浏览器首次读取通知时会尝试迁移本地记录。

工单和通知在同一事务中落库。提交后，单机直接通过 SSE 刷新。开启 Redis 时，[消息转发](backend/src/main/java/campus/config/RedisNoticeRelay.java) 还会把工单变动或已读进度发往其他实例。接收端排除自身来源，按角色与账号筛选连接。Redis Pub/Sub 不重放离线消息，通知以 MySQL 为准，重连、返回页面或打开铃铛时重新读取。可在有转发活动后查看 [转发计数](http://127.0.0.1:5173/api/ops/metrics/campus.notice.relay)。

[双实例回归](.github/workflows/verify.yml) 在独立 Compose 环境内额外启动一个共享 MySQL 与 Redis 的后端。设置 `CAMPUS_PEER_URL` 后，[通知测试](frontend/tests/management.spec.js) 将创建和已读请求送到第二个后端，两个浏览器的 SSE 都连接第一个后端。两个地址使用相同主机名和不同端口，验证跨实例会话、已读同步及后续新单仍为未读。

## 工程化演示

v1.9 保留单机预览，另提供带 Redis 和 Qdrant 的 Docker 运行方式。以下链接以本地预览为例，登录管理员账号后可从「系统管理」进入。

| 技术 | 可展示的行为 | 代码与入口 |
| --- | --- | --- |
| Flyway | 新库按顺序执行基线、设备、索引与通知、华师大校区数据迁移，旧版库首次接管后补齐结构。重启只执行未应用的迁移 | [接管逻辑](backend/src/main/java/campus/config/MigrationConfig.java)、[V2 迁移](database/migration/V2__asset_register.sql)、[V3 迁移](database/migration/V3__queue_and_notice_reads.sql) |
| Spring Session 与 Redis | 登录会话有效期 8 小时。重启后端后，登录态与未过期调度方案仍可用 | [RedisConfig](backend/src/main/java/campus/config/RedisConfig.java) |
| Spring Cache | 楼栋与分类字典按类型及启用范围缓存 5 分钟，新增或切换状态会清除字典缓存 | [SettingsRepository](backend/src/main/java/campus/repository/SettingsRepository.java) |
| 方案一次性确认 | Redis 保存方案 5 分钟。后端核对所有者和所选工单后，原子读取并删除方案，防止重复执行 | [DispatchPlans](backend/src/main/java/campus/ai/DispatchPlans.java) |
| 请求限流 | Redis 模式用 Lua 对同一账号的 AI 查询与生成请求计数，60 秒内最多 30 次，超限返回 429。派单确认不占额度 | [RedisConfig](backend/src/main/java/campus/config/RedisConfig.java) |
| Springdoc 与 Actuator | 演示接口分组、请求参数、依赖健康度和 JVM 指标，普通账号不能访问 | [Swagger UI](http://127.0.0.1:5173/api/swagger-ui.html)、[OpenAPI JSON](http://127.0.0.1:5173/api/docs)、[健康检查](http://127.0.0.1:5173/api/ops/health)、[指标列表](http://127.0.0.1:5173/api/ops/metrics) |
| MockMvc 与 GitHub Actions | 匿名访问返回 401，角色不足或缺失 CSRF 令牌返回 403。推送与合并请求触发构建及隔离环境回归 | [权限测试](backend/src/test/java/campus/controller/AssetControllerTest.java)、[工作流](.github/workflows/verify.yml) |

### 可选加分演示

在 Docker 版用管理员生成「推荐派单方案」，暂不点击确认。保持页面打开，运行 `docker restart campusfix-app-backend-1`，等待服务恢复后，在 5 分钟内只确认演示工单。Redis 保留会话与待确认方案，实际派单仍受 MySQL 工单版本和人员状态校验。若选中的工单已被别人处理，整批回滚且需要重新生成方案。SSE 断开后客户端会自动重连。

## 功能与架构

- 学生与教师可以图文报修、搜索和筛选个人工单、查看处理记录、在派单前撤回、完工后评价。管理员负责审核派单，只有被指派人可接单和完工。
- 个人中心支持资料维护。最近工单按提交时间倒序显示前五条，普通用户仅看自己提交的记录，管理员仅看分给自己的记录。点击故障描述进入详情。
- 维修统计按提交日期和楼栋筛选。楼栋表中的未完结包含待派单、待补充、待接单和维修中。人员表只统计范围内有指派记录的人员，未评分显示“—”。等待派单表显示等待最久的五张工单，时长取查询时的值。
- 报修上传 1–5 张 JPG 或 PNG，完工可选 0–5 张，每张上限 5 MiB、2500 万像素。支持拖动或用箭头排序，查看原图时可用左右键切换。已有单图仍从原表读取，新增照片按阶段和序号保存。填写相同楼栋、房间和故障类型时，仅提示本人未结工单，允许继续提交。
- 点击铃铛查看最近 30 条通知，或切换深浅主题。角色可见范围由后端校验，通知列表排除本人操作，已读进度按账号保存在 MySQL。工单、图片、日志和通知一同提交，事务成功后通过 SSE 推送变更，页面重新读取有权查看的数据。连接断开后每 15 秒尝试重新连接和同步。启用 Redis 后可跨后端实例同步。
- 管理员可从时限预警进入待处理队列。热力图按楼栋、故障类型统计提交量，点击非零单元格查看工单。Excel 按当前日期和楼栋筛选导出统计概览、每日提交量、楼栋明细、人员工作量和楼栋故障分布。

### 时限口径

以下是初始配置，可在「系统管理 → 维修时限」按分钟调整，接单、完工期限均从提交时刻开始，按自然时间计算。新工单在创建时保存时限，未记录时限的历史工单按普通处理。

| 紧急程度 | 接单期限 | 完工期限 |
| --- | --- | --- |
| P0 紧急 | 15 分钟 | 2 小时 |
| P1 较高 | 2 小时 | 8 小时 |
| P2 普通 | 24 小时 | 48 小时 |
| P3 较低 | 48 小时 | 96 小时 |

待补充期间不产生时限提醒，重新提交沿用原始提交时间。待派单与待接单看接单期限，维修中看完工期限。剩余时间不超过该期限的 20% 时预警，达到期限时显示超时。定时任务每分钟检查一次，每张工单每类时限提醒仅发送一次，退回、补充和改派通知按工单版本去重，已完成和已撤回不再触发。平均接单用时与按时接单率按有接单日志的工单计算，按时完工率按已完成工单计算。

### 后端结构

后端位于 `backend/src/main/java/campus/`。请求先经过 Spring Security 的会话、角色和 CSRF 校验，再由 Controller 接收 DTO。Service 校验工单归属和状态，Repository 负责参数化 SQL。工单状态由 `OrderStatus` 定义，修改时同时检查原状态与版本号，变更与日志在同一事务内提交。上传请求按报修人和请求标识去重。接口错误包含 `code`、`message` 和 `traceId`，服务端异常可通过编号查日志。

## 跨页面助手

管理员从侧栏打开「助手」，学生和教师从顶栏打开。宽屏下可并排核对数据，窄屏使用弹窗，手机全屏显示。管理员工单页原有的「智能调度」也能打开同一个面板。关闭再打开、从结果进入详情后再打开，都可以继续问。

![管理端统计页与助手周报对照](docs/assets/assistant-week.png)

[查看手机端分步报修截图](docs/assets/assistant-report.png) · [对话服务](backend/src/main/java/campus/ai/AssistantChat.java) · [报修人助手](backend/src/main/java/campus/ai/StudentAssistant.java) · [只读查询](backend/src/main/java/campus/repository/AssistantRepository.java) · [浏览器回归](frontend/tests/assistant.spec.js)

### 现场演示

| 场景 | 可以直接照着操作 | 重点说明 |
| --- | --- | --- |
| 报修人分步填表 | 先发“洗手池接口漏水，放水时水滴到地面”，再发“闵行校区剑川路6号楼3层东盥洗室”，点「带入报修表单」 | 助手保留故障描述和分类。关联设备时沿用设备的位置和类型。核对后补图并亲自提交 |
| 查询进度 | 点「我的报修记录」，有多条时问“第二张进度如何”，点工单进入详情，再打开助手点「当前工单」 | 只查当前登录人名下的记录。前端传入其他人的工单编号，后端也会按报修人过滤 |
| 设备和备料 | 管理员发“查看 WT-005 的维修记录和备料”，再问“它的耗材充足吗”。点设备或物资名称打开对应档案 | 最多展示最近 4 单。优先参考本设备领用记录，缺少记录时明确标出同类工单来源。可用「低库存」核对预警，不会自动采购或扣料 |
| 维修周报 | 在统计页把楼栋设为全部、日期设为最近 7 天。打开「维修周报」对照总数，追问“那水暖呢”，点「AI 解读报告」，结束后下载 Markdown | 展示提交、完工、未结、待派、当前超时、返修和材料费。报告使用最后一次查询的数据，解读完成后才会附入下载文件 |

**统计口径**　默认按上海时区最近 7 个自然日的提交时间筛选，含今天。追问可切换到今天或近 30 天。完工量指这批工单中已经完成的数量，未结排除撤回单。材料费按领用时单价计算，物资余量是查询时库存。楼栋和类型各列前 8，领用物资列前 10。没有领用记录时不能据此判断需要哪些配件。

### 答辩时怎样解释 Agent

1. Spring Security 确认身份，后端从当前账号读取角色。学生进度查询始终带报修人条件。管理员可以查工单、人员、设备、物资和报告，模型只能选择预定义的只读工具。实际 SQL 在 Repository 中使用参数绑定。
2. 每次请求通过 `POST /api/ai/chat` 获取结构化结果。服务端用 HttpSession 保存上一轮条件、草稿、可见编号及解读所需的摘要数据，返回随机上下文标识。每轮成功后更换标识，15 分钟内可继续。启用 Spring Session 后由 Redis 承载会话。多标签页共享同一轮上下文，过期或被替换后可点「新对话」重查。
3. 面板在当前页面会话保留最近 6 轮摘要和当前结果，刷新页面后不恢复聊天记录。点「新对话」调用 `DELETE /api/ai/chat` 清除当前会话的助手上下文。推荐派单仍需勾选并确认，只有原有的事务接口可以实际执行派单。
4. 快捷查询无需模型。自然语言查询遇到模型不可用时，支持按本地规则处理常见设备、工单、库存、报表和分步填表请求。无法识别时可直接选择快捷查询。模型繁忙时可能提示稍后再试。
5. 周报和设备履历按需调用 `POST /api/ai/chat/interpret`，通过 SSE 逐段显示。后端校验管理员身份和快照标识，只把统计值、分类及材料参考等摘要交给模型，排除工单原文、照片、房间号和人员字段。解读供人工复核。

## 智能助手

| 入口 | 使用方法 | 数据和权限 |
| --- | --- | --- |
| 学生或教师提交报修 | 添加照片后点「AI 识别并拟写报修单」，核对草稿，再填入表单 | 只发送第一张照片和描述。用户自己选择位置并提交 |
| 管理员维修工单 | 点「智能调度」，输入“把今天紧急的水暖工单分给负载最低的师傅”，核对条件并勾选工单后确认 | 模型只选查询工具。后端核对角色、方案所有者、工单范围、状态和版本 |
| 当前处理人接单后 | 在工单详情展开「AI 维修建议」。填写实际处理情况后可点「AI 整理维修记录」 | 同类案例供现场核查，完工说明仅依据输入的处理记录生成，仍由处理人确认完工 |

### 服务调用

```mermaid
flowchart LR
  UI[Vue] --> Auth[Spring Security]
  Auth --> Chat[ChatController]
  Chat --> C[AssistantChat]
  C <--> H[HttpSession / Redis]
  C --> U[StudentAssistant]
  C --> B
  C --> Q[AssistantRepository]
  U --> Q
  Q --> DB
  C --> M
  U --> M
  Auth --> API[AssistantController]
  API --> A[RepairAssistant]
  API --> B[DispatchService]
  A --> R[CaseSearch]
  R --> V[Qdrant 或本机余弦检索]
  R --> E[ChatECNU 向量与重排]
  A --> M[Spring AI ChatClient]
  B --> M
  M --> L[ecnu-plus / ecnu-max]
  B --> T[查询工具与人员负载计算]
  T --> DB[(MySQL)]
  B -->|管理员确认| S[OrderService 事务]
  S --> DB
  S -->|提交后| N[SSE 工单通知]
```

- 学校模型通过后端调用。报修和完工草稿采用 ecnu-plus 结构化输出。调度用 ecnu-max 选择工单、人员、设备、物资或统计工具，数据库返回真实记录。统计结果可点「AI 解读统计」通过 SSE 逐段查看摘要。
- 自然语言工单查询支持今天、近 7 天、近 30 天或全部日期，以及已有楼栋、类型、优先级、状态和超时风险。按优先级、期限、编号显示前 20 张。模型可能误解条件，请核对屏幕中的查询范围。快捷按钮直接查询数据库，无需模型。
- 推荐方案按当前待接单和维修中总数从少到多分配，每选一单即更新模拟负载。并列时优先处理过更多同类工单者，再按人员编号排序。清单有效期 5 分钟。默认使用进程内存，重启后失效。Redis 模式支持跨后端重启保留未过期方案。确认时仅接收方案标识和选中的工单编号。方案不可重放，任一冲突整批回滚，需重新生成。
- 检索范围为同类最近 20 张完工单。默认仅使用文本，勾选图文比对后会发送本单首图及最多 4 张历史首图。取相似度最高的 6 个候选再重排，展示最多 3 个可打开的来源。向量服务不可用时改用本机余弦检索，模型不可用时退回同类历史记录与内置核对要点。
- 发送管理员自然语言问题、整理报修描述、主动请求 AI 生成或解读均可能调用校方模型。文本会过滤常见长号码、邮箱、密钥及部分带标签的身份信息，图片会重新编码去除元数据。无法保证清除自由文本或图片内的全部隐私，请使用无个人信息的演示素材。根据[校方数据安全说明](https://developer.ecnu.edu.cn/vitepress/llm/security.html)，请求可能调度至云端。

### 密钥与向量服务

将项目根目录的 [配置示例](.env.example) 复制为同目录下的 `.env`（已有文件请保留），写入一行 `ECNU_API_KEY=你的个人令牌`，无需引号。后端从 `backend` 目录启动时自动读取该文件，同名环境变量优先。修改后重启后端。未配置时仍可使用普通工单功能。

`.env` 保存明文密钥，已由 Git 忽略。请勿将它放入前端、共享压缩包或提交材料。个人令牌仅供本人开发和演示，详见[校方开发者协议](https://developer.ecnu.edu.cn/vitepress/llm/tos.html)。

要启用 Qdrant，先启动 Docker Desktop，运行 `./vectors.ps1`，再启动后端。服务只向本机开放 6333，凭据保存在同目录的 vector.xml。向量存储在独立 Docker 卷中，检索时仅匹配当前候选集。手动启动后端可设置 `CAMPUS_QDRANT=true` 和 `CAMPUS_VECTOR_KEY`。未配置 Qdrant 时无需 Docker。

## Windows 本地预览

在项目目录用 PowerShell 运行 `./preview.ps1`。需要 PATH 中有 node、npm、mvn 和 MySQL 8 的 mysqld。脚本会在当前用户的 `%LOCALAPPDATA%\CampusFix` 创建独立的数据目录和 Windows 加密凭据，使用本机 3357、8717、5173 端口。首次下载依赖及启动可能稍慢，服务日志在同目录。它不修改系统 MySQL 的数据。

打开 [登录页](http://127.0.0.1:5173/login)。学生 student01、教师 teacher01、管理员 admin01（陈师傅）和 admin02（林师傅）使用本地演示密码 `CampusFix2026`。请勿把这些账号或本地服务暴露到公网。使用普通窗口和无痕窗口分别登录学生与管理员，避免共用会话。

## Docker 整套运行

Windows 需有 Docker Desktop、JDK 17、Maven、Node 和 npm。先在项目根目录运行 `./stack.ps1`。脚本会在宿主机执行 Maven 打包和前端构建，再用 [Compose](compose.app.yaml) 启动 Nginx、Spring Boot、MySQL 8.4、Redis 7 和 Qdrant。首次启动会下载镜像。[访问 Docker 版](http://127.0.0.1:8080/login)，演示账号与本地预览相同，数据卷独立。

- 使用 `./stack.ps1 -Down` 停止服务，保留数据库和其他卷。端口冲突时可先设置 `$env:CAMPUS_WEB_PORT='8088'`。
- 本地生成的数据库和向量服务口令由 Windows 加密保存在 `%LOCALAPPDATA%/CampusFix/compose.xml`。已有数据卷时请保留该文件。Compose 从本机环境或项目根目录 `.env` 接收可选的 `ECNU_API_KEY`。请勿分享容器环境、完整 Compose 展开结果或个人密钥。
- 只有 Nginx 对本机开放端口，各依赖通过容器网络访问。前后端使用只读构建产物挂载。切换启动模式前先停止 Docker 版，以免清理构建目录时影响正在运行的容器。
- 只接入自备 Redis 时，可在本地后端环境设置 `CAMPUS_REDIS=true`、`CAMPUS_REDIS_HOST`、`CAMPUS_REDIS_PORT` 和可选的 `CAMPUS_REDIS_PASSWORD`。请使用专用的可信 Redis 7 实例。启用后会话依赖该服务，关闭此开关并重启可恢复单机模式，需要重新登录。

## 手动启动

1. 新建独立的 MySQL 8 数据库 campusfix 与有建表、创建索引、临时表、读写权限的专用账号。不要指向已有业务库。
2. 在 backend 设置 DB_URL、DB_USER、DB_PASSWORD 环境变量，然后运行 `mvn clean spring-boot:run`。连接串示例为 `jdbc:mysql://127.0.0.1:3306/campusfix?connectionTimeZone=%2B08:00&forceConnectionTimeZoneToSession=true`。首次启动由 Flyway 执行打包后的 `database/init.sql`、`database/migration/V2__asset_register.sql`、`database/migration/V3__queue_and_notice_reads.sql`、`database/migration/V4__ecnu_locations.sql`、`database/migration/V5__ecnu_buildings.sql` 和 `database/migration/V6__report_uploads.sql`。已有 CampusFix 库建议先备份，首次接管会登记版本 0 并执行兼容旧库的迁移。可查询 `flyway_schema_history` 查看结果。后续变更请新增版本脚本。
3. 在 frontend 运行 `npm ci`、`npm run dev`。Vite 把 /api 代理给本机 8717。生产构建用 `npm run build`。

## 演示与验证

学生选择水暖、闵行校区、剑川路6号楼、3层东盥洗室，填写“洗手池下方漏水，排水时接口处有水滴落。”并上传 database/fixtures/sink.jpg。管理员点击新工单通知，派给自己、接单、填写结果并按需附完工照片。学生在自动更新的详情页对照照片并提交星级与意见。管理员在统计页点选楼栋和故障类型即可回到对应队列。照片由后端鉴权后读取，随工单写入 MySQL。历史列表种子只提供文本与日志。

在 backend 执行 `mvn test` 可运行独立的 Java 单元测试，无需连接数据库。使用单独的演示库启动前后端后，在 frontend 执行 `npx playwright test`。浏览器测试需要 Chrome 和初始演示账号，会真实创建工单、撤回、评价、保存资料、新建并停用字典项、采购和领用物资。请使用隔离库。若后端使用非默认端口，启动 Vite 前将 CAMPUS_API 设为后端地址，运行测试前将 CAMPUS_URL 设为前端地址。设置 CAPTURE 为指定目录可保存验收截图和导出样本。

浏览器测试默认跳过真实模型调用。仅当后端已配置密钥、数据库为隔离演示库时，在 frontend 中设置 `$env:CAMPUS_AI_TEST='true'` 后运行 `npx playwright test` 以验证识图、工具调用、统计解读、图文检索、完工说明、跨页助手、设备履历和周报解读。真实模型测试会使用校方额度。单独验证助手可执行 `npx playwright test assistant.spec.js --reporter=list`。离线规则测试仅在未配置模型时运行。

校园和漏水照片由 AI 生成，并非华师大实景。校区楼宇参考前述公开资料，业务样例均为虚构。AI 也协助整理双校区字典、模拟维修项目和联动筛选测试。AI 协助完成界面设计、Vue 组件、Spring Boot 分层重构、数据库脚本、统计查询、智能助手、异常处理、单元测试、浏览器回归测试及文档。库存事务、工单扩展、数据字典、审计、设备档案、扫码、部署脚本、数据库迁移与自动化测试也使用了 AI 辅助开发。v2.2 中 AI 协助分析 SQL 执行计划、改写分页查询、补充 OpenAPI 和运行指标、实现跨实例通知并编写 Testcontainers 与浏览器回归测试。

### 提交前核对

- 填入真实组员姓名、学号及各自负责的开发、测试和汇报内容。
- 在新演示库验证初始化和重启，保留整个 `database` 目录、`docs/assets` 演示截图、配置示例及 README。
- 排除 `.env`、本机加密凭据、日志、构建产物及操作截图中的敏感信息。
