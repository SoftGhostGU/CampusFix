# CampusFix

校园报修课程项目。Vue 3、Vite、Pinia、Axios、Spring Boot 3.5.4、Spring Security、Spring JDBC、MySQL 8。前端采用 shadcn-vue（New York）、Tailwind CSS 4 与 Lucide，基于 tweakcn Nature 浅色主题调整品牌色与中文字体。开发环境使用 JDK 17、Maven 3.9、Node 24 和 Chrome。

## 功能与架构

- 学生与教师可以图文报修、搜索和筛选个人工单、查看处理记录、在派单前撤回、完工后评价。管理员负责审核派单，只有被指派人可接单和完工。
- 个人中心支持资料维护。最近工单按提交时间倒序显示前五条，普通用户仅看自己提交的记录，管理员仅看分给自己的记录。点击故障描述进入详情。
- 维修统计按提交日期和楼栋筛选。楼栋表中的未完结包含待派单、待接单和维修中。人员表只统计范围内有指派记录的人员，未评分显示“—”。等待派单表显示等待最久的五张工单，时长取查询时的值。

后端位于 `backend/src/main/java/campus/`。请求先经过 Spring Security 的会话、角色和 CSRF 校验，再由 Controller 接收 DTO。Service 校验工单归属和状态，Repository 负责参数化 SQL。工单状态由 `OrderStatus` 定义，修改时同时检查原状态与版本号，变更与日志在同一事务内提交。上传请求按报修人和请求标识去重。接口错误包含 `code`、`message` 和 `traceId`，服务端异常可通过编号查日志。

## Windows 本地预览

在项目目录用 PowerShell 运行 `./preview.ps1`。需要 PATH 中有 node、npm、mvn 和 MySQL 8 的 mysqld。脚本会在当前用户的 `%LOCALAPPDATA%\CampusFix` 创建独立的数据目录和 Windows 加密凭据，使用本机 3357、8717、5173 端口。首次下载依赖及启动可能稍慢，服务日志在同目录。它不修改系统 MySQL 的数据。

打开 [登录页](http://127.0.0.1:5173/login)。学生 student01、教师 teacher01、管理员 admin01（陈师傅）和 admin02（林师傅）使用本地演示密码 `CampusFix2026`。请勿把这些账号或本地服务暴露到公网。使用普通窗口和无痕窗口分别登录学生与管理员，避免共用会话。

## 手动启动

1. 新建独立的 MySQL 8 数据库 campusfix 与有建表、临时表、读写权限的专用账号。不要指向已有业务库。
2. 在 backend 设置 DB_URL、DB_USER、DB_PASSWORD 环境变量，然后运行 `mvn clean spring-boot:run`。连接串示例为 `jdbc:mysql://127.0.0.1:3306/campusfix?connectionTimeZone=%2B08:00&forceConnectionTimeZoneToSession=true`。后端每次启动读取 ../database/init.sql，自动建表并补齐缺失的演示记录。
3. 在 frontend 运行 `npm ci`、`npm run dev`。Vite 把 /api 代理给本机 8717。生产构建用 `npm run build`。

## 演示与验证

学生选择水暖、松园 3 栋、402，填写“洗手池下方漏水，排水时接口处有水滴落。”并上传 database/fixtures/sink.jpg。管理员点击工单，派给自己、接单、填写结果。学生刷新后提交星级与意见。统计按提交日期计算，点击故障类型可查看对应队列。照片由后端鉴权后读取，随工单写入 MySQL。历史列表种子只提供文本与日志。

在 backend 执行 `mvn test` 可运行独立的 Java 单元测试，无需连接数据库。使用单独的演示库启动前后端后，在 frontend 执行 `npx playwright test`。浏览器测试需要 Chrome 和初始演示账号，会创建一张真实的演示工单、完成评价并验证资料保存。设置 CAPTURE 为指定目录可保存验收截图。

校园和漏水照片由 AI 生成，其余样例为虚构数据。AI 协助完成界面设计、Vue 组件、Spring Boot 分层重构、数据库脚本、统计查询、异常处理、单元测试、浏览器回归测试及文档。实际人员分工由课程组填写。
