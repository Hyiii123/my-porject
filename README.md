# 智问学伴（Zhiwen Study Companion）

> 面向软件工程学习与求职全流程的 **AI 驱动在线教育与模拟面试平台**
>
> **双架构同仓共存 · 零代码分叉**：保留 **微服务生产版（2C8G 集群）** 持续运行于云服务器，同时内置 **2C2G 轻量模块化单体版（单 JVM 热态实测 `427 MiB`，全站 4 容器含 OS `< 1.3 GB`）**，100% 共享同一份业务源码与 5 逻辑库结构，支持随时低成本平滑迁服。
>
> 打通学员侧 **「学 → 练 → 测 → 面 → 复盘 → 投」** 完整闭环，以及机构侧 **「教研 → 督学 → 审核 → 变现 → 合规」** 全链路运营闭环。

---

## 一、系统入口与演示环境

| 端侧 | 线上地址（Cloudflare Tunnel HTTPS） | 默认宿主机端口 | 视觉与主要受众 |
| :--- | :--- | :---: | :--- |
| **学员端 Portal** | https://zhiwenedu.online | `18081` | 「宣纸柔白 × 深松石青」光学微交互体系；面向在校学生与求职开发者 |
| **业务管理端 Business Admin** | https://admin.zhiwenedu.online | `18082` | 统一宣纸柔白与深松石青后台体系；面向教研、班主任、运营与财务 |
| **基础管理端 RuoYi UI** | `http://<ECS>:18080` | `18080` | 若依 RBAC/日志/字典后台（默认 `--profile dev-tool` 按需启停） |
| **统一 API 入口（Gateway / Monolith）** | `http://<ECS>:8080` | `8080` | 前后端同源代理出口（微服务版走 Gateway，单体版直连 Monolith） |

> 安全提示：任何第三方大模型 API Key、数据库密码、邮箱授权码与私钥均仅通过 `.env` / 环境变量或安全后台配置注入，仓库内严禁提交真实凭据。

---

## 二、双架构同仓共存总览（微服务版 vs 2C2G 单体版）

本项目在同一仓库（`master`）内同时提供两套完整的打包与编排形态，通过 Maven `classifier=lib` 双打包机制共享 100% 领域业务代码，避免双分支维护漂移：

| 对比维度 | 微服务生产版（现 ECS 线上运行） | 2C2G 模块化单体版（随时可低成本切换） |
| :--- | :--- | :--- |
| **Compose 编排** | `zhiwen-parent/docker-compose.yml` | `zhiwen-parent/docker-compose.monolith.yml` |
| **后端形态** | 8 个独立 Java 容器（`gateway` / `auth` / `system` / `education` / `trade` / `customer` / `file` / `mq`） | **1 个装配容器 `zhiwen-monolith`**（单 JVM 合并 6 域 + 内置网关过滤 + 进程内事件调度） |
| **服务治理与消息队列** | Nacos 2.2 + RocketMQ 5.1.4（NameSrv + Broker）+ `zhiwen-mq` | **零 Nacos / 零 RocketMQ**（本地直调替代 Feign，`ScheduledExecutor` + DB 巡检兜底替代 MQ） |
| **数据库与缓存** | MySQL 8.0（900m 限额）+ Redis 7（256m） | **MySQL 8.0（2C2G 调优 `420m`，关 `performance_schema`）+ Redis 7（`96mb` 上限）** |
| **前端网关** | 2~3 个独立 Nginx 容器（`frontends/nginx.conf`） | **1 个合并 Nginx 容器**（`frontends/nginx.monolith.conf`，单进程托管 Portal `:18081` + Admin `:18082`） |
| **AI / OCR / 推荐侧车** | 常驻 `qdrant` + `zhiwen-embedding`（BGE + RapidOCR）+ `zhiwen-recommend`（DRAG-KP4SR） | 大模型走外部 API；默认关闭重型本地侧车 0ms 降级，提供 `--profile ai-ocr` / `ai-vector` / `ai-rec` 按需一键启停 |
| **活跃容器数** | 18 个 | **4 个核心容器**（加开轻量 RapidOCR 为 5 个） |
| **实测内存占用** | ~6.4 GB（推荐 2C8G） | **单体 JVM 实测热态 `427.2 MiB`（堆 `115 MB`）；4 容器 + OS 约 `1.05–1.25 GB`（稳跑 2C2G）** |
| **数据库兼容性** | 5 逻辑库（`zhiwen_system` / `education` / `trade` / `customer` / `file`） | **完全一致的 5 逻辑库**；支持 `migrate-from-microservices.sh` 零改造平移，亦支持空库自动跑完 `V2..V46` |

### 架构拓扑对比

#### 1. 微服务生产版（2C8G 集群）

```text
                    Cloudflare Tunnel / HTTPS
                               │
       ┌───────────────────────┼───────────────────────┐
       ▼                       ▼                       ▼
  zhiwen-portal-ui    zhiwen-business-admin-ui    zhiwen-ruoyi-ui (dev-tool)
   (Nginx + Dist)         (Nginx + Dist)          (Nginx + Dist)
       └───────────────────────┼───────────────────────┘
                               ▼
                    zhiwen-gateway (18080)
          [JWT 鉴权 · 原始 Token 原子单飞 L1 · Redis 驱逐]
                               │  (Nacos 服务发现与动态配置)
   ┌──────────┬───────────┬────┴─────┬───────────┬──────────┐
   ▼          ▼           ▼          ▼           ▼          ▼
zhiwen-auth zhiwen-system zhiwen-file zhiwen-edu  zhiwen-trade zhiwen-customer
  (9200)     (9201)     (9300)    (9210)      (9211)       (9206)
                                     │                      │
                          ┌──────────┼──────────┐      ┌────┴─────┐
                          ▼          ▼          ▼      ▼          ▼
                     recommend   zhiwen-mq   RocketMQ  Qdrant   embedding
                      (5000)      (9215)     (9876)   (6333)     (8000)
                  DRAG-KP4SR + EASE-MO                10k向量  BGE + RapidOCR
```

#### 2. 2C2G 轻量模块化单体版（4 容器 `< 1.3 GB`）

```text
                    Cloudflare Tunnel / HTTPS
                               │
                               ▼
                  zhiwen-mono-web (单 Nginx · 64m)
               ├── :18081 ──▶ portal/dist
               └── :18082 ──▶ business-admin/dist
                               │
                               ▼
                zhiwen-monolith (单 JVM · 实测 427MiB)
       ┌───────────────────────────────────────────────────┐
       │ MonolithGatewayFilter (白名单 / JWT+L1 / 防伪头)   │
       │   └── /__mod/{auth,system,edu,trade,customer,file}│
       │ 5x LocalRemote*Service (零网络进程内直调)          │
       │ MonolithInProcessRocketMQTemplate + 超时关单巡检   │
       │ 5x 轻量 Hikari 池 (minIdle=1) + 自动按包路由事务    │
       └───────────────┬───────────────────┬───────────────┘
                       ▼                   ▼
           zhiwen-mono-mysql (420m)   zhiwen-mono-redis (128m)
           [5 逻辑库零改造兼容]        [96MB LRU 缓存与会话]

   可选按需侧车（默认不启）：
   ├── --profile ai-ocr    ▶ zhiwen-mono-ocr (纯 RapidOCR, 空闲 ~45MB, 5 分钟自动卸载)
   ├── --profile ai-vector ▶ qdrant + embedding (完整 BGE 向量检索, 推荐 2C4G+)
   └── --profile ai-rec    ▶ recommend (PyTorch DRAG-KP4SR, 推荐 2C4G+)
```

---

## 三、技术栈与工程亮点

- **后端体系**：Java 17、Spring Boot 3.2 / 3.0、Spring Cloud 2022、Spring Cloud Alibaba（Nacos）、**MyBatis-Plus 3.5.6（全仓 ABI 统一）**、PageHelper、Caffeine L1 + Redis L2 双层缓存、RocketMQ 5.1.4（单体版进程内事件调度）。
- **AI、OCR 与推荐算法**：
  - **大模型与多智能体**：Spring AI / OpenAI 兼容协议、多智能体 Actor-Critic 辩论引擎、Hybrid BM25 + Dense 检索、Kahn DAG 先修拓扑排序与环路检测、BKT-Forget 知识追踪、`DRAG-KP4SR` + `EASE-MO` 多目标重排、`TraceJSON-v1` SHA-256 审计哈希链；
  - **文档与图像解析**：Apache PDFBox 2.0 + Word `.docx` 解析 + **`RapidAI/RapidOCR`（`PP-OCRv4 mobile` ONNX）**，支持扫描版 PDF 与图片截图识字（低内存 ONNX Runtime 调优，无 GPU 依赖）；
  - **3D 实时数字人**：Blender 5.3.1 绑定 GLB（`1.47 MB`，含真实切唇/口腔/牙齿/舌体与 `A/E/O` 多口型形态键）+ Three.js WebGL + 自托管 `/draco/` WASM 解码器（纯客户端浏览器渲染，零服务端算力开销）。
- **前端工程**：Vue 3（Composition API）、Vite、Element Plus、Pinia、共享工作区包 `@zhiwen/shared`、PWA（`manifest.webmanifest` + `sw.js`）、Web Worker 浏览器隔离代码沙箱、Web Speech API 实时中文听写。
- **架构与设计模式治理**：全栈系统性落地 Template Method（`AbstractL1HttpCacheConfig`、`AbstractJsonMqConsumer`、`AbstractCourseFulfillmentConsumer`）、Strategy + OCP Registry（19 类客服动作卡片、支付/优惠券/判卷策略）、Observer（`WorkflowEventSink` 统一同步与 SSE）、Facade/Resilience（`SsrfGuard` + `AiResilienceExecutor`），重构净减 `22,754` 行冗余代码。
- **数据库与运维**：MySQL 8.0（5 逻辑库 112+ 活跃表 100% 统一 `utf8mb4_0900_ai_ci`、零冗余索引、42+ 外键/关联索引补齐、全库金额单位规范化为元 `DECIMAL(12,2)`、增量迁移演进至 `V46`）、Redis 7、Docker Compose 严格限额与日志轮转。

---

## 四、核心功能模块全景

### （一）学员端（Portal · `frontends/portal`，顶栏 9 项单行导航）

| 模块 | 路由 | 核心能力详解 |
| :--- | :--- | :--- |
| **首页与 AI 多智能体导学** | `/#/main/index` | 个性化课程推荐（微服务 `DRAG-KP4SR` / 单体 `DefaultHybridAlgorithmEngine`）、SSE 逐字流式推演看板、自定义自然语言学习目标、4 阶段 DAG 成长路线与人机协同微调 |
| **课程中心与统一搜索** | `/#/classList/index`、`/search/index` | 10 大技术方向 320 门课程多维筛选；跨「课程 + 9,920 面试题 + 802 面经 + 社区问答」统一聚合检索 |
| **课程详情、播放与笔记** | `/#/details/index`、`/learning/index`、`/notes/index` | 章节目录、防录屏动态数字水印、倍速/清晰度切换、真实学员星级评价（敏感词过滤）、公开/私密笔记与 **Markdown 导出** |
| **技术面试题库（9,920 题）** | `/#/questionBank/index` | 全量技术面试题按 9 大域 / 35 细分分类归档（已剥离平台 FAQ）、关键词直达解析、三档掌握度标记、一键跳转模拟面试 |
| **2026 多平台面试经验（802 份）** | `/#/interviewExp/index` | 聚合牛客网（718）/ CSDN（82）/ 掘金（2）12 大方向 2026 年真实面经（按方向+作者去重，标明公司/岗位/轮次/日期/原帖外链），抽屉支持**一键「复刻本场模拟面试」** |
| **面试宝典（全新上线）** | `/#/interviewBible/index` | 个人真实与模拟面试复盘中枢：**「真实面试 / 模拟面试」双分类**，完整承接考场评测档案且**全链路禁用自动超时删除（永久留存）**；支持原声录音持久化绑定 + **HTTP 206 Range 分段回放/倍速/时间点锚点跳转**；支持录音+字幕/逐字稿一键 AI 拆题、**图片/PDF RapidOCR 识字导入**；醒目「AI 分析」调用大模型进行 **十分制（`0.0~10.0`）** 整场总分 + 逐题打分/等级/亮点/不足/改进解析；一键「去模拟面试」直达考场 |
| **AI 全真模拟面试** | `/#/interview/index`、`/room/:id`、`/report/:id` | 2×2 四位主考官（含 Three.js 3D 实时开口数字人「陈明远 · P7 架构师」及永雏塔菲等）；简历 PDF/Word/图片 OCR 深度解析；**用户自定义八股文知识题库（`.md/.pdf/.docx/.txt` 及图片/扫描件，环节二硬锁定仅从用户勾选题库抽题并禁用内部题库与向量检索）**；三级剥洋葱追问、Java 代码沙箱手撕、**永久录音归档（HTTP 206）**、PDF/HTML/MD 多格式报告导出 |
| **智能客服 Copilot** | `/#/customer-service/index` | **19 类全端操作代办卡片** + 25 路由穿梭 + 12 项「⚡ 一键代办」（签到、领券/兑券、记笔记、订单查付取消、购物车管理、错题同步等）；支持 **Web Speech 实时中文语音听写**与**图片上传/`Ctrl+V` 粘贴/拖拽多模态识图**；3 级安全防御链与无 Key 自动降级本地知识库 |
| **多语言编程训练场（OJ）** | `/#/oj/index` | 内置算法 / SQL / 前端经典题；JavaScript 采用浏览器隔离 Web Worker（2s 超时强杀）实跑公开/隐藏用例，其余语言提供诚实标注的 AI 用例干跑评审 |
| **复习曲线（艾宾浩斯）** | `/#/personal/main/myMastery` | 「完全掌握 / 比较熟悉 / 不熟悉」三档标记 + 不可变标记时间历史时间线 + 交互式 SVG 艾宾浩斯遗忘曲线、薄弱分类排行与优先复习队列 |
| **错题本与翻转闪卡** | `/#/personal/main/mistakeBook` | 自动汇聚题库/面经「不熟悉」项与面试低分追问，3D 翻转闪卡速刷回写间隔并生成今日复习提醒 |
| **求职实战中枢** | `/#/personal/main/careerHub` | 7 阶段自适应 Kanban 看板（`已投递 / 笔试 / 一面 / 二面 / HR面 / Offer / 面试挂`）、右上角常驻删除、**「面试挂」细分淘汰环节标记与筛选**（`简历挂 / 笔试挂 / 一面挂 / 二面挂 / 三面挂 / HR面挂 / OC/毁约`）；基于真实简历的 JD 人岗匹配与 STAR 润色 Diff |
| **备考计划、周报、小组与证书** | `/#/personal/main/studyPlan`、`/studyGroups`、`/verify/:certNo` | Offer 倒排计划、真实 7 天学习周报、赛道学习营打卡、基于真实学情签发可公开核验的防伪电子证书 |
| **交易、发票、会员与隐私** | `/#/personal/main/myOrder`、`/membership`、`/mySet`、`/myMessage` | 购物车/订单/优惠券/退款、电子发票申请、AI 每日配额与会员订阅、**敏感数据（简历/录音）一键永久销毁审计**、站内消息中心 |

### （二）机构端（Business Admin · `frontends/business-admin`）

| 模块 | 路由 | 核心能力详解 |
| :--- | :--- | :--- |
| **工作台大盘** | `/#/main/index` | 真实周期访问曲线、订单/退款/待办指标卡、实时动态流、`⌘K` 全局快捷指令检索 |
| **课程 / 媒资 / 题目管理** | `/#/curriculum`、`/title` | 课程上下架、分类管理、媒资库管理、**Kahn DAG 先修图谱环路校验与可视化**、考试题库 |
| **互动问答与笔记管理** | `/#/interactive` | 问答与笔记检索、隐藏/显示处置与详情审阅 |
| **订单 / 退款 / 营销优惠券** | `/#/order`、`/marketing` | 订单分段过滤、退款审批、优惠券与兑换码管理 |
| **面试与题库运营台** | `/#/interview-ops/index` | `9,920` 技术题与 `802` 面经治理、一键清洗表情符号、模拟面试审计、OJ 题库上下架、**教研知识盲区自动扫描与待办闭环**、CSV 导出 |
| **机构空间与督学工作台** | `/#/institution/index` | 多租户机构空间与 SSO（CAS/OIDC/SAML2）/ Webhook 配置、建班/入班管理、**流失风险分级预警**、一键站内督学提醒与学情 CSV 导出 |
| **内容审核与合规中心** | `/#/governance/index` | 评价/问答审核队列、敏感词库配置、AI 每日配额动态调节、隐私授权与销毁审计、**考试切屏监考事件人工复核**、教研 AI 大纲助手 |
| **商业化 BI 与财务** | `/#/commerce-bi/index` | 真实订单转化/复购/GMV/课程 ROI 排行、电子发票审核开具、讲师分润结算、拼团活动与 CSV 导出 |
| **AI 客服管理台** | `/#/customer-service/index` | 知识库 CRUD、FAQ 管理、会话审阅与过期清理、第三方大模型配置 |

---

## 五、工程目录结构

```text
my-porject/
├── README.md                                  # 项目全景说明（本文档）
├── AGENTS.md                                  # 工程与运维协作红线准则
├── AGENT_MILESTONES.md                        # 重大工程里程碑与演进记录
├── AGENT_WORKLOG.md                           # 环境资产索引与核心避坑手册
├── .gitattributes                             # 强制 *.sh 为 LF 换行符防 Linux 报错
└── zhiwen-parent/
    ├── pom.xml                                # 统一 JDK 17 / MyBatis-Plus 3.5.6 根 POM
    ├── Dockerfile                             # 通用 Java 17 JRE 容器镜像模板
    ├── docker-compose.yml                     # 【微服务版】2C8G 生产编排（当前 ECS 运行版）
    ├── docker-compose.monolith.yml            # 【2C2G 单体版】4 容器编排 + 3 组可选 AI Profiles
    ├── zhiwen-monolith/                       # 【2C2G 单体装配模块】合并 6 域 + 网关 + 进程内 MQ
    │   ├── src/main/java/com/zhiwen/monolith/
    │   │   ├── ZhiwenMonolithApplication.java # 单体启动主类（零 Nacos/RocketMQ/OpenAI 强依赖）
    │   │   ├── config/                        # 五库多数据源、自动分域注入/事务、网关过滤、统一 L1 缓存
    │   │   ├── feign/                         # 5 个 LocalRemote*Service 进程内零网络实现
    │   │   ├── mq/                            # 进程内轻量事件调度器 + 超时未支付订单定时巡检
    │   │   └── controller/                    # /health 与 /monolith/info 探针
    │   └── src/main/resources/application.yml # 单体统一配置（支持全环境变量覆盖）
    ├── zhiwen-gateway/                        # 微服务 API 网关（JWT + L1 令牌单飞缓存 + 路由）
    ├── zhiwen-auth/                           # 认证中心（账号 / QQ 邮箱验证码 / 手机登录）
    ├── zhiwen-api/                            # 跨服务 Feign / DTO 契约
    ├── zhiwen-common/                         # 公共基座（core / security / redis / log / datascope）
    ├── zhiwen-modules/
    │   ├── zhiwen-system/                     # 若依基础管理（用户 / 角色 / 菜单 / 字典 / 日志）
    │   ├── zhiwen-file/                       # 文件上传与媒资元数据（本地磁盘持久化）
    │   ├── zhiwen-agent/                      # 多智能体核心引擎（Spring AI / Graph RAG / BKT / 沙箱）
    │   ├── zhiwen-education/                  # 课程 / 学习 / 考试 / 评价 / 证书 / 小组 / 机构督学
    │   ├── zhiwen-trade/                      # 购物车 / 订单 / 优惠券 / 退款 / 发票 / 会员 / BI
    │   ├── zhiwen-customer/                   # 客服 Copilot / 题库 / 面经 / 模拟面试 / 面试宝典 / OJ / 求职看板
    │   │   └── embedding-service/             # FastEmbed + RapidOCR（含 2C2G 纯 OCR Dockerfile.ocr）
    │   └── zhiwen-mq/                         # 微服务版 RocketMQ 消息中枢
    ├── recommend-service/                     # Python DRAG-KP4SR + EASE-MO 推荐推理服务
    ├── frontends/
    │   ├── shared/                            # @zhiwen/shared 双端共享工具包
    │   ├── portal/                            # 学员端 Vue 3 + Vite（含 3D 数字人 GLB 与 Draco WASM）
    │   ├── business-admin/                    # 业务管理端 Vue 3 + Vite
    │   ├── nginx.conf / nginx-main.conf       # 微服务版高并发 Nginx 配置
    │   └── nginx.monolith.conf / nginx-main.monolith.conf # 单体版合并双端 Nginx 配置
    ├── sql/                                   # 5 逻辑库基础 DDL + migrations/V2..V46 全部 46 份增量迁移
    ├── deploy/
    │   ├── nacos/                             # 微服务版 Nacos 配置基线
    │   └── monolith/                          # 单体版全套运维工具
    │       ├── mysql-2c2g.cnf                 # MySQL 8 极限省内存调优配置
    │       ├── .env.monolith.example          # 环境变量模板
    │       ├── init-fresh-db.sh               # 全新空库自动跑完 5 基础库 + V2..V46（幂等）
    │       ├── start-monolith.sh              # 2C2G 顺序启动 + 健康体检 + 内存表脚本
    │       ├── migrate-from-microservices.sh  # 微服务 5 库 + 上传文件 + 录音一键导出迁服脚本
    │       └── MONOLITH_2C2G_DEPLOY.md        # 2C2G 单体详细部署与迁服手册
    └── docs/AGENT_HANDOFF.md                  # 架构边界、端口与发布交接手册
```

---

## 六、构建、部署与迁服指南

> 遵循本仓库黄金规范：**所有编译打包均在本地开发机离线完成（需 JDK 17 + Node.js）**，严禁在低 IOPS 云服务器并发跑 Maven / Vite 构建，严禁执行 `docker compose down -v`。

### 1. 本地离线构建

```powershell
Set-Location 'zhiwen-parent'
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"

# 【构建微服务版】按需定向打包目标服务（同时自动产出 classifier=lib）
mvn -pl zhiwen-modules/zhiwen-customer,zhiwen-modules/zhiwen-education,zhiwen-modules/zhiwen-trade -am -DskipTests package

# 【构建 2C2G 单体版】一键安装 6 域 lib 类库并打包单个 zhiwen-monolith/target/zhiwen-monolith.jar
mvn -pl zhiwen-monolith -am -DskipTests install

# 【构建双端静态产物】
Set-Location 'frontends\portal'; npm run build
Set-Location '..\business-admin'; npm run build
```

### 2. 部署 2C2G 单体版（新服务器或迁服）

```bash
# 推荐在 2C2G 云主机预先开启 2GB Swap 安全垫
fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile && swapon /swapfile

# 准备环境变量
cp deploy/monolith/.env.monolith.example .env.monolith
vim .env.monolith

# 场景 A：全新空服务器一键初始化（自动建 5 库并按序跑完 V2..V46 全部 46 份迁移）
INIT_FRESH_DB=true bash deploy/monolith/start-monolith.sh

# 场景 B：从现有微服务 ECS 迁服（先在旧服务器执行导出，再在新服务器导入后启动）
# 旧服务器导出：ZW_MYSQL_ROOT_PASSWORD='<密码>' bash deploy/monolith/migrate-from-microservices.sh
bash deploy/monolith/start-monolith.sh
```

### 3. 单体版按需启停可选 AI 侧车

```bash
# ① 极轻量纯 RapidOCR 扫描件/截图识字（空闲 ~45MB，5 分钟无请求自动卸载，2C2G+Swap 亦可启用）
docker compose --env-file .env.monolith -f docker-compose.monolith.yml -p zhiwen-monolith --profile ai-ocr up -d --build ocr

# ② Qdrant + FastEmbed BGE 语义向量检索（推荐 2C4G+；在 .env.monolith 开启 ZW_EMBEDDING_ENABLED=true）
docker compose --env-file .env.monolith -f docker-compose.monolith.yml -p zhiwen-monolith --profile ai-vector up -d --build qdrant embedding

# ③ Python DRAG-KP4SR 深度推荐推理（推荐 2C4G+；在 .env.monolith 开启 ZW_PYTHON_REC_ENABLED=true）
docker compose --env-file .env.monolith -f docker-compose.monolith.yml -p zhiwen-monolith --profile ai-rec up -d --build recommend
```

---

## 七、实测性能、内存与安全指标

- **微服务版（2C8G 阿里云 ECS 实测）**：
  - 网关与公共鉴权原始 Token 原子单飞 L1 缓存，Auth Redis `EXISTS` 回源压降 **99.88%**；
  - 订单分页 N+1 消除 + Nginx `epoll + worker_connections 8192 + access_log off`，纯动态微服务 200 并发吞吐 **1,141 QPS**；
  - 55 个核心只读接口 ECS 服务端 P50 中位数 **5.5 ms**（全量 `< 100 ms`），多智能体同步推荐冷启动由 `54.4s` 优化至 **`1.82s`**；
  - `RapidOCR`（`PP-OCRv4 mobile`）在 `zhiwen-embedding` `512 MiB` 限额下热态稳控 **`241.4 MiB`**（`0.32%` CPU）。
- **2C2G 单体版（ECS 隔离端口 `127.0.0.1:18090` 实机实测）**：
  - 零 Nacos / 零 RocketMQ / 零本地 Python 侧车，**54s** 启动完成，启动与压测期间 **`0 ERROR`**；
  - 全 6 域路由、跨库 `JdbcTemplate`、L1 `HIT-L1`、未登录 `401`、伪造 `from-source: inner` 拦截、外部访问 `/__mod` `404` 封锁与 CORS 预检 **26/26 项全绿**；
  - 单体容器热态物理内存仅 **`427.2 MiB / 720 MiB`**（堆 `115 MB` / 非堆 `117 MB`，CPU `0.16%`），整站 4 容器 + 操作系统稳控在 **`~1.05–1.25 GB`（充裕运行于 2核2G）**。
- **安全与隐私防线**：
  - 全面防 IDOR 越权校验（订单、学习计划、简历、面试录音、面试宝典、用户知识题库、求职看板均严格绑定 `user_id`）；
  - 全站 L1 缓存对高敏/私密路由按用户强隔离或直通绕过；
  - 512 位高熵 JWT 密钥、SSRF 私网/元数据拦截、沙箱环境变量清空与 Python/Node 逃逸拦截、SVG 上传阻断防存储型 XSS、录音与简历支持一键永久销毁审计。

---

## 八、相关工程文档

- 2C2G 单体部署与迁服手册：[zhiwen-parent/deploy/monolith/MONOLITH_2C2G_DEPLOY.md](zhiwen-parent/deploy/monolith/MONOLITH_2C2G_DEPLOY.md)
- 重大里程碑与技术演进：[AGENT_MILESTONES.md](AGENT_MILESTONES.md)
- 运维资产索引与踩坑手册：[AGENT_WORKLOG.md](AGENT_WORKLOG.md)
- 架构边界与发布交接手册：[zhiwen-parent/docs/AGENT_HANDOFF.md](zhiwen-parent/docs/AGENT_HANDOFF.md)
