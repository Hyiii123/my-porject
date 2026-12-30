# 智问学伴（Zhiwen Study Companion）

> 面向软件工程学习与求职全流程的 **AI 驱动在线教育与模拟面试平台**  
> **双架构同仓共存**：默认保留 **微服务生产版（2C8G 集群）**，并内置 **2C2G 轻量模块化单体版（总内存 < 1.3 GB）**，共享 100% 领域业务源码与 5 逻辑库结构，零代码分叉。  
> 打通 **「学 → 练 → 测 → 面 → 投」** 学员闭环，以及 **「教研 → 督学 → 审核 → 变现 → 合规」** 机构闭环。

---

## 一、系统入口

| 端侧 | 线上地址 | 默认端口（容器宿主机） | 主要受众 |
| :--- | :--- | :---: | :--- |
| **学员端 Portal** | https://zhiwenedu.online | `18081` | 在校学生、求职开发者 |
| **业务管理端 Business Admin** | https://admin.zhiwenedu.online | `18082` | 教研、班主任、运营、财务 |
| **基础管理端 RuoYi UI** | `http://<ECS>:18080` | `18080` | 系统管理员（RBAC/日志/字典） |
| **统一 API 网关 Gateway** | `http://<ECS>:8080` | `8080` | 全部前后端统一入口 |

> 注：演示账号与第三方 AI API Key 仅通过环境配置与安全管理后台注入，仓库内严禁提交任何真实密钥或私钥。

---

## 二、总体架构

系统基于 **Java 17 + Spring Boot 3 / Spring Cloud Alibaba（Nacos）+ Vue 3 + Vite + Element Plus** 构建，采用独立轻量 Python 推荐推理服务与向量检索引擎协同运行：

```text
                    Cloudflare Tunnel / HTTPS
                               │
       ┌───────────────────────┼───────────────────────┐
       ▼                       ▼                       ▼
  zhiwen-portal-ui    zhiwen-business-admin-ui    zhiwen-ruoyi-ui
    (Nginx + Dist)         (Nginx + Dist)         (Nginx + Dist)
       └───────────────────────┼───────────────────────┘
                               ▼
                    zhiwen-gateway (18080)
          [JWT 鉴权 · 原始 Token 原子单飞 L1 · Redis 驱逐]
                               │
   ┌──────────┬───────────┬────┴─────┬───────────┬──────────┐
   ▼          ▼           ▼          ▼           ▼          ▼
zhiwen-auth zhiwen-system zhiwen-file zhiwen-edu  zhiwen-trade zhiwen-customer
  (9200)     (9201)     (9300)    (9210)      (9211)       (9206)
                                     │                      │
                          ┌──────────┼──────────┐      ┌────┴─────┐
                          ▼          ▼          ▼      ▼          ▼
                     recommend   zhiwen-mq   RocketMQ  Qdrant   embedding
                      (5000)      (9215)     (9876)   (6333)
                  DRAG-KP4SR + EASE-MO                10k 向量知识库
```

### 双架构共存矩阵（同仓共享 100% 业务源码）

| 对比维度 | 微服务生产版（当前云服务器线上运行） | 2C2G 模块化单体版（随时可低成本迁移） |
| :--- | :--- | :--- |
| **Compose 编排** | `zhiwen-parent/docker-compose.yml` | `zhiwen-parent/docker-compose.monolith.yml` |
| **后端形态** | 8 个独立 Java 微服务容器（Gateway / Auth / System / Edu / Trade / Customer / File / MQ） | **1 个装配容器 `zhiwen-monolith`**（合并 6 域 + 内置网关过滤 + 进程内事件调度） |
| **中间件与 AI 侧车** | MySQL + Redis + Nacos + RocketMQ(2) + Qdrant + Embedding/RapidOCR + Recommend | **MySQL 8（2C2G 调优）+ Redis 7（96MB 上限）**；大模型走外置 API，OCR 可通过 `--profile ai-ocr` 按需启停 |
| **前端网关** | 2~3 个 Nginx 容器（`frontends/nginx.conf`） | **1 个合并 Nginx 容器**（`frontends/nginx.monolith.conf`，同时托管 Portal `:18081` + Admin `:18082`） |
| **活跃容器总数** | 18 个 | **4 个** |
| **实测内存占用** | ~6.4 GB（推荐 2C8G） | **单体 JVM 实测热态 `427 MiB`；全站 4 容器 + OS 合计 ~`1.05–1.25 GB`（稳跑 2C2G）** |
| **数据库结构** | 5 逻辑库（`zhiwen_system` / `education` / `trade` / `customer` / `file`） | **完全一致的 5 逻辑库**，通过 `deploy/monolith/migrate-from-microservices.sh` 零改造迁移 |

> 完整 2C2G 单体部署与无损迁移手册见：[zhiwen-parent/deploy/monolith/MONOLITH_2C2G_DEPLOY.md](zhiwen-parent/deploy/monolith/MONOLITH_2C2G_DEPLOY.md)

### 技术栈概览
- **后端微服务**：Spring Boot 3、Spring Cloud 2022、Spring Cloud Alibaba、Nacos、MyBatis-Plus、Caffeine L1 + Redis L2 双层缓存、RocketMQ 5.1.4。
- **AI 与推荐算法**：Spring AI / OpenAI 兼容协议、Qdrant 向量数据库、`DRAG-KP4SR` + `EASE-MO` 多目标重排、`TraceJSON-v1` SHA-256 可复核哈希链、BKT-Forget 知识追踪、Kahn DAG 拓扑排序与环路检测。
- **前端工程**：Vue 3（Composition API）、Vite、Element Plus、Pinia、PWA（`manifest.webmanifest` + `sw.js`）、Web Worker 浏览器代码沙箱。
- **基础设施**：MySQL 8.0（慢查询与覆盖索引调优）、Redis 7、Docker Compose（严格 2C8G 内存限额与日志轮转）。

---

## 三、核心模块功能全景

### （一）学员端（Portal · `frontends/portal`）

| 模块 | 路由 | 核心功能 |
| :--- | :--- | :--- |
| **首页与 AI 多智能体导学** | `/#/main/index` | `DRAG-KP4SR` + `EASE-MO` 个性化课程推荐、SSE 真逐字 Token 流式推演看板、4 阶段 DAG 成长路线与 `TraceJSON-v1` 审计弹窗 |
| **课程中心与统一搜索** | `/#/classList/index`、`/search/index` | 10 大方向 320 门课程、多维筛选、跨「课程 + 面试题库 + 2026 面经 + 社区问答」统一聚合检索 |
| **课程详情、播放与笔记** | `/#/details/index`、`/learning/index`、`/notes/index` | 章节目录、防录屏动态数字水印、倍速/清晰度切换、**真实学员星级评价**（内置敏感词初审）、公开/私密笔记与 **Markdown 导出** |
| **技术面试题库（9,920 题）** | `/#/questionBank/index` | 全量技术题按 9 大域 / 35 细分分类归档（已剥离平台 FAQ），关键词直达解析、三档掌握度标记、一键转模拟面试 |
| **2026 多平台面试经验（802 份）** | `/#/interviewExp/index` | 聚合牛客网 / CSDN / 掘金 12 大方向真实面经（按方向+作者去重、标注公司/岗位/日期/原帖出处），抽屉支持**一键「复刻本场模拟面试」** |
| **AI 全真模拟面试** | `/#/interview/index`、`/room/:id`、`/report/:id` | 5 种考官人设、简历深度定制、复刻真题与薄弱项专项突击、剥洋葱连环追问、Java 代码沙箱手撕、**永久录音归档**（HTTP 206 流式回放/下载）、多格式报告导出（PDF/HTML/MD） |
| **多语言编程训练场（OJ）** | `/#/oj/index` | 内置算法 / SQL / 前端经典题；**JavaScript** 采用浏览器隔离 Web Worker（2s 超时强杀）实跑公开/隐藏用例，其余语言诚实标注「AI 用例干跑评审」 |
| **复习曲线（艾宾浩斯）** | `/#/personal/main/myMastery` | 「完全掌握 / 比较熟悉 / 不熟悉」三档标记 + 不可变历史变更时间线 + 交互式 SVG 艾宾浩斯曲线、薄弱分类排行与优先复习队列 |
| **错题本与翻转闪卡** | `/#/personal/main/mistakeBook` | 汇聚题库/面经「不熟悉」项与面试低分追问，3D 翻转闪卡速刷回写艾宾浩斯间隔，支持主动生成今日站内复习提醒 |
| **求职实战中枢** | `/#/personal/main/careerHub` | 7 阶段投递看板（Kanban）、基于真实简历的 **JD 人岗匹配与缺口补学**、不虚构数据的 **STAR 简历润色 Diff** |
| **备考计划、周报与证书** | `/#/personal/main/studyPlan`、`/verify/:certNo` | Offer 倒排计划、真实 7 天学习周报、基于真实记录签发防伪电子证书（支持公开核验链接） |
| **学习小组与打卡** | `/#/personal/main/studyGroups` | 赛道学习营创建/加入、每日打卡连续天数与真人互面状态 |
| **交易、发票、会员与隐私** | `/#/personal/main/myOrder`、`/membership`、`/mySet` | 购物车/订单/优惠券/退款、**电子发票申请**、AI 每日配额可视化与演示订阅、**简历与全部录音一键永久销毁审计** |
| **消息中心与智能客服** | `/#/personal/main/myMessage`、`/customer-service/index` | 站内通知/艾宾浩斯提醒/班主任督学通知中心；FAQ + Qdrant RAG 向量检索智能客服（无 Key 自动降级本地知识库） |

### （二）机构端（Business Admin · `frontends/business-admin`）

| 模块 | 路由 | 核心功能 |
| :--- | :--- | :--- |
| **工作台大盘** | `/#/main/index` | PV 曲线、订单/退款/待办指标卡、实时动态流、`⌘K` 全局快捷指令检索 |
| **课程 / 媒资 / 题目管理** | `/#/curriculum`、`/title` | 课程上下架、分类管理、媒资管理、**Kahn DAG 先修图谱环路校验与可视化**、考试题库 |
| **互动问答与笔记管理** | `/#/interactive` | 问答与笔记检索、隐藏/显示处置与详情审阅 |
| **订单 / 退款 / 营销优惠券** | `/#/order`、`/marketing` | 订单分段计数过滤、金融级金额排版、退款审批、优惠券与兑换码管理 |
| **面试与题库运营台** | `/#/interview-ops/index` | `9,920` 技术题与 `802` 面经治理、一键清洗原始表情符号、模拟面试审计、OJ 题库上下架、**教研知识盲区自动扫描与待办闭环**、UTF-8 CSV 导出 |
| **机构空间与督学工作台** | `/#/institution/index` | 多租户机构空间与 SSO（CAS/OIDC/SAML2）/ Webhook 配置、班级/训练营建班与学员管理、**流失风险分级预警**、一键站内督学提醒、学情报表 CSV 导出 |
| **内容审核与合规中心** | `/#/governance/index` | 评价/问答审核队列、敏感词库配置（拦截/转人工审）、AI 每日调用配额动态调整、隐私授权与销毁审计、**考试切屏监考事件与人工复核**、**教研 AI 大纲与测验草稿助手** |
| **商业化 BI 与财务** | `/#/commerce-bi/index` | 真实订单转化/复购率/GMV/课程 ROI 排行、电子发票审核开具/驳回、讲师分润结算单、拼团促销活动与订单 CSV 导出 |
| **AI 客服管理台** | `/#/customer-service/index` | 知识库 CRUD、FAQ 管理、会话审阅与过期清理、第三方 AI 模型配置 |

### （三）后端微服务与工程目录

```text
zhiwen-parent/
├── zhiwen-gateway/                  # API 网关（鉴权、路由转发、CORS、Token L1 缓存与驱逐）
├── zhiwen-monolith/                 # 2C2G 轻量模块化单体装配模块（单 JVM 合并 6 域 + 网关 + 进程内 MQ）
├── zhiwen-auth/                     # 认证服务（账号/邮箱验证码登录、异步登录日志、BCrypt 摘要 L1）
├── zhiwen-api/                      # 跨服务 Feign / DTO 契约
├── zhiwen-common/                   # 公共核心（core / security / redis / log / datasource / seata）
├── zhiwen-modules/
│   ├── zhiwen-system/               # 若依基础管理（用户、角色、菜单、字典、日志、参数）
│   ├── zhiwen-file/                 # 文件与视频媒资元数据（含 L1 缓存）
│   ├── zhiwen-agent/                # 多智能体核心引擎（Spring AI、Graph RAG、BKT、沙箱隔离）
│   ├── zhiwen-education/            # 课程、学习、考试、问答、评价、证书、小组、机构督学、审核监考
│   ├── zhiwen-trade/                # 购物车、订单、优惠券、退款、电子发票、会员、分润、BI
│   ├── zhiwen-customer/             # 智能客服、9,920 题库、802 面经、AI 面试与录音、OJ、求职看板、掌握度与配额
│   └── zhiwen-mq/                   # RocketMQ 消息中枢（关单、异步开课、退课撤销等跨领域事件）
├── recommend-service/              # Python 推荐服务（DRAG-KP4SR + EASE-MO + TraceJSON-v1 验链）
├── frontends/
│   ├── portal/                     # 学员端 Vue 3 工程
│   ├── business-admin/             # 业务管理端 Vue 3 工程
│   ├── nginx.conf / nginx-main.conf# 反向代理与微缓存隔离配置
├── sql/migrations/                 # Flyway 增量迁移脚本（V*.sql，含 V34 慢 SQL 索引与 V35–V40 业务表）
├── deploy/nacos/                   # 微服务版 Nacos 配置基线
├── deploy/monolith/                # 2C2G 单体版 MySQL 调优、启动脚本、数据迁移与部署手册
├── docker-compose.yml              # 微服务版编排（当前 ECS 线上版本）
├── docker-compose.monolith.yml     # 2C2G 单体版编排（4 容器 < 1.3GB 内存）
└── docs/AGENT_HANDOFF.md           # 架构边界、端口与发布交接手册
```

---

## 四、性能、安全与运维亮点

- **高并发与低延迟**（2C8G 阿里云 ECS 实测）：网关/公共鉴权原始 Token 原子单飞 L1 缓存（Auth Redis 回源压降 99.88%）、订单 N+1 消除、Nginx `epoll + worker_connections 8192 + access_log off`；纯动态微服务 200 并发吞吐 **1,141 QPS**，55 核心只读接口服务端 P50 中位数 **5.5 ms**（全量 < 100 ms）。
- **安全与隐私合规**：`CustomerL1HttpCacheConfig` 按登录态严格隔离私有缓存（绕过 `/mastery`、`/recordings`、`/study-hub`、`/career`）；录音与简历属于强敏感数据，支持归属权防 IDOR 校验与用户一键永久销毁审计；内网中间件端口收敛至 `127.0.0.1`。
- **数据库可靠性**：增量迁移统一存放 `zhiwen-parent/sql/migrations/`，通过 Flyway 追踪；每日自动备份覆盖业务库与 Qdrant 快照。

---

## 五、本地构建与运维规范

> 详细规范见根目录 `AGENTS.md` 与 `zhiwen-parent/docs/AGENT_HANDOFF.md`。

1. **后端构建（需 JDK 17）**：
   ```powershell
   Set-Location 'zhiwen-parent'
   $env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
   $env:Path = "$env:JAVA_HOME\bin;$env:Path"

   # 微服务版：按需定向打包目标服务
   mvn -pl zhiwen-modules/zhiwen-customer,zhiwen-modules/zhiwen-education,zhiwen-modules/zhiwen-trade -am -DskipTests package

   # 2C2G 单体版：一键产出 6 域 lib 类库并装配单 JAR (zhiwen-monolith/target/zhiwen-monolith.jar)
   mvn -pl zhiwen-monolith -am -DskipTests install
   ```
2. **前端构建**：
   ```powershell
   Set-Location 'zhiwen-parent\frontends\portal'
   npm run build
   Set-Location '..\business-admin'
   npm run build
   ```
3. **发布与运维原则**：
   - 严禁在低 IOPS 云盘服务器上并发构建多个容器，建议本地打包产物后串行上传与滚动替换。
   - 严禁执行 `docker compose down -v` 删除数据卷。
   - 仅将已通过线上定向验证的代码同步提交至仓库。

---

## 六、相关文档

- 2C2G 单体部署与迁移手册：[zhiwen-parent/deploy/monolith/MONOLITH_2C2G_DEPLOY.md](zhiwen-parent/deploy/monolith/MONOLITH_2C2G_DEPLOY.md)
- 工程里程碑演进：[AGENT_MILESTONES.md](AGENT_MILESTONES.md)
- 运维索引与踩坑手册：[AGENT_WORKLOG.md](AGENT_WORKLOG.md)
- 架构与发布交接手册：[zhiwen-parent/docs/AGENT_HANDOFF.md](zhiwen-parent/docs/AGENT_HANDOFF.md)
