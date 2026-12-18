# CampusFix 1.4.0

校园报修课程项目。Vue 3、Vite、Pinia、Axios、Spring Boot 3.5.4、Spring Security、Spring JDBC、MySQL 8。前端采用 shadcn-vue（New York）、Tailwind CSS 4 与 Lucide，基于 tweakcn Nature 浅色主题调整品牌色与中文字体。开发环境使用 JDK 17、Maven 3.9、Node 24 和 Chrome。

## 功能与架构

- 学生与教师可以图文报修、搜索和筛选个人工单、查看处理记录、在派单前撤回、完工后评价。管理员负责审核派单，只有被指派人可接单和完工。
- 个人中心支持资料维护。最近工单按提交时间倒序显示前五条，普通用户仅看自己提交的记录，管理员仅看分给自己的记录。点击故障描述进入详情。
- 维修统计按提交日期和楼栋筛选。楼栋表中的未完结包含待派单、待接单和维修中。人员表只统计范围内有指派记录的人员，未评分显示“—”。等待派单表显示等待最久的五张工单，时长取查询时的值。
- 报修上传 1–5 张 JPG 或 PNG，完工可选 0–5 张，每张上限 5 MB、2500 万像素。支持拖动或用箭头排序，查看原图时可用左右键切换。已有单图仍从原表读取，新增照片按阶段和序号保存。填写相同楼栋、房间和故障类型时，仅提示本人未结工单，允许继续提交。
- 点击铃铛查看最近 30 条通知，或切换深浅主题。角色可见范围由后端校验，通知列表排除本人操作，已读进度按账号保存在当前浏览器。工单、图片、日志和通知一同提交，事务成功后通过 SSE 推送变更，页面重新读取有权查看的数据。连接断开后每 15 秒尝试重新连接和同步。当前推送适用于单实例部署。
- 管理员可从时限预警进入待处理队列。热力图按楼栋、故障类型统计提交量，点击非零单元格查看工单。Excel 按当前日期和楼栋筛选导出统计概览、每日提交量、楼栋明细、人员工作量和楼栋故障分布。

### 时限口径

以下是演示配置，接单、完工期限均从提交时刻开始，按自然时间计算。新工单在创建时保存时限，未记录时限的历史工单按普通处理。

| 紧急程度 | 接单期限 | 完工期限 |
| --- | --- | --- |
| P0 紧急 | 15 分钟 | 2 小时 |
| P1 较高 | 2 小时 | 8 小时 |
| P2 普通 | 24 小时 | 48 小时 |
| P3 较低 | 48 小时 | 96 小时 |

待派单与待接单看接单期限，维修中看完工期限。剩余时间不超过该期限的 20% 时预警，达到期限时显示超时。定时任务每分钟检查一次，每张工单每类提醒仅发送一次，已完成和已撤回不再触发。平均接单用时与按时接单率按有接单日志的工单计算，按时完工率按已完成工单计算。

### 后端结构

后端位于 `backend/src/main/java/campus/`。请求先经过 Spring Security 的会话、角色和 CSRF 校验，再由 Controller 接收 DTO。Service 校验工单归属和状态，Repository 负责参数化 SQL。工单状态由 `OrderStatus` 定义，修改时同时检查原状态与版本号，变更与日志在同一事务内提交。上传请求按报修人和请求标识去重。接口错误包含 `code`、`message` 和 `traceId`，服务端异常可通过编号查日志。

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

- 学校模型通过后端调用。报修和完工草稿采用 ecnu-plus 结构化输出。调度用 ecnu-max 选择工单、人员或统计工具，数据库返回真实记录。统计结果可点「AI 解读统计」通过 SSE 逐段查看摘要。
- 自然语言工单查询支持今天、近 7 天或全部日期，以及已有楼栋、类型、优先级、状态和超时风险。按优先级、期限、编号显示前 20 张。模型可能误解条件，请核对屏幕中的查询范围。快捷按钮直接查询数据库，无需模型。
- 推荐方案按当前待接单和维修中总数从少到多分配，每选一单即更新模拟负载。并列时优先处理过更多同类工单者，再按人员编号排序。清单有效期 5 分钟，存于单个后端实例，重启后失效。确认时仅接收方案标识和选中的工单编号。方案不可重放，任一冲突整批回滚，需重新生成。
- 检索范围为同类最近 20 张完工单。默认仅使用文本，勾选图文比对后会发送本单首图及最多 4 张历史首图。取相似度最高的 6 个候选再重排，展示最多 3 个可打开的来源。向量服务不可用时改用本机余弦检索，模型不可用时退回同类历史记录与内置核对要点。
- 点击生成才会发起相应请求。文本会过滤常见长号码、邮箱、密钥及部分带标签的身份信息，图片会重新编码去除元数据。无法保证清除自由文本或图片内的全部隐私，请使用无个人信息的演示素材。根据[校方数据安全说明](https://developer.ecnu.edu.cn/vitepress/llm/security.html)，请求可能调度至云端。

### 密钥与向量服务

Windows 预览从当前用户的 `%LOCALAPPDATA%\CampusFix\ecnu.xml` 读取 DPAPI 加密的 SecureString，也可以仅向后端提供环境变量 `ECNU_API_KEY`。更换或续期时，在当前用户的 PowerShell 中执行下列命令后重启后端。个人令牌仅供本人开发和演示，勿共享或提交。详见[校方开发者协议](https://developer.ecnu.edu.cn/vitepress/llm/tos.html)。

```powershell
New-Item -ItemType Directory -Force -Path "$env:LOCALAPPDATA\CampusFix" | Out-Null
Read-Host 'ChatECNU API Key' -AsSecureString | Export-Clixml -LiteralPath "$env:LOCALAPPDATA\CampusFix\ecnu.xml"
```

要启用 Qdrant，先启动 Docker Desktop，运行 `./vectors.ps1`，再启动后端。服务只向本机开放 6333，凭据保存在同目录的 vector.xml。向量存储在独立 Docker 卷中，检索时仅匹配当前候选集。手动启动后端可设置 `CAMPUS_QDRANT=true` 和 `CAMPUS_VECTOR_KEY`。未配置 Qdrant 时无需 Docker。

## Windows 本地预览

在项目目录用 PowerShell 运行 `./preview.ps1`。需要 PATH 中有 node、npm、mvn 和 MySQL 8 的 mysqld。脚本会在当前用户的 `%LOCALAPPDATA%\CampusFix` 创建独立的数据目录和 Windows 加密凭据，使用本机 3357、8717、5173 端口。首次下载依赖及启动可能稍慢，服务日志在同目录。它不修改系统 MySQL 的数据。

打开 [登录页](http://127.0.0.1:5173/login)。学生 student01、教师 teacher01、管理员 admin01（陈师傅）和 admin02（林师傅）使用本地演示密码 `CampusFix2026`。请勿把这些账号或本地服务暴露到公网。使用普通窗口和无痕窗口分别登录学生与管理员，避免共用会话。

## 手动启动

1. 新建独立的 MySQL 8 数据库 campusfix 与有建表、临时表、读写权限的专用账号。不要指向已有业务库。
2. 在 backend 设置 DB_URL、DB_USER、DB_PASSWORD 环境变量，然后运行 `mvn clean spring-boot:run`。连接串示例为 `jdbc:mysql://127.0.0.1:3306/campusfix?connectionTimeZone=%2B08:00&forceConnectionTimeZoneToSession=true`。后端每次启动读取 ../database/init.sql，自动建表并补齐缺失的演示记录。
3. 在 frontend 运行 `npm ci`、`npm run dev`。Vite 把 /api 代理给本机 8717。生产构建用 `npm run build`。

## 演示与验证

学生选择水暖、松园 3 栋、402，填写“洗手池下方漏水，排水时接口处有水滴落。”并上传 database/fixtures/sink.jpg。管理员点击新工单通知，派给自己、接单、填写结果并按需附完工照片。学生在自动更新的详情页对照照片并提交星级与意见。管理员在统计页点选楼栋和故障类型即可回到对应队列。照片由后端鉴权后读取，随工单写入 MySQL。历史列表种子只提供文本与日志。

在 backend 执行 `mvn test` 可运行独立的 Java 单元测试，无需连接数据库。使用单独的演示库启动前后端后，在 frontend 执行 `npx playwright test`。浏览器测试需要 Chrome 和初始演示账号，会真实创建工单、撤回、评价并保存资料。设置 CAPTURE 为指定目录可保存验收截图和导出样本。

浏览器测试默认跳过真实模型调用。仅当后端已配置密钥、数据库为隔离演示库时，在 frontend 中设置 `$env:CAMPUS_AI_TEST='true'` 后运行 `npx playwright test` 以验证识图、工具调用、统计解读、图文检索和完工说明。此测试会使用校方额度。

校园和漏水照片由 AI 生成，其余样例为虚构数据。AI 协助完成界面设计、Vue 组件、Spring Boot 分层重构、数据库脚本、统计查询、智能助手、异常处理、单元测试、浏览器回归测试及文档。实际人员分工由课程组填写。
