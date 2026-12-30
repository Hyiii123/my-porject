# 智问学伴 2C2G 轻量模块化单体版部署与迁移手册

本项目在同一个 Git 仓库内**双版共存、共享 100% 领域业务源码**（后续修复 Bug 或迭代新功能时，微服务版与单体版自动同步，零代码分叉）：

| 维度 | 微服务生产版（当前线上 ECS） | 2C2G 模块化单体版（本目录方案） |
| :--- | :--- | :--- |
| **编排文件** | `zhiwen-parent/docker-compose.yml` | `zhiwen-parent/docker-compose.monolith.yml` |
| **后端形态** | 8 个 Java 容器（Gateway/Auth/System/Edu/Trade/Customer/File/MQ） | **1 个 Java 容器**（`zhiwen-monolith.jar`） |
| **中间件** | MySQL + Redis + Nacos + RocketMQ(2) + Qdrant + Embedding + Recommend | **MySQL(调优) + Redis(调优)** |
| **前端网关** | 2~3 个 Nginx 容器 | **1 个合并 Nginx 容器**（同时托管 Portal `:18081` + Admin `:18082`） |
| **容器总数** | 15+ 个活跃容器 | **4 个核心容器** |
| **总内存占用** | ~6.4 GB（推荐 2C8G） | **~1.05–1.30 GB 含 OS（稳跑 2C2G）** |
| **数据库兼容** | 5 逻辑库（`zhiwen_system`/`education`/`trade`/`customer`/`file`） | **完全一致的 5 逻辑库**，支持 `mysqldump` 零改造平移 |

---

## 一、单体架构核心设计亮点

1. **零代码分叉双打包**：`zhiwen-auth` / `system` / `education` / `trade` / `customer` / `file` 六个模块同时输出可执行微服务 Fat JAR（`target/zhiwen-*.jar`，微服务构建 100% 不变）与纯类库 JAR（`classifier=lib`，排除各模块 `bootstrap.yml`），由 `zhiwen-monolith` 统一装配。
2. **零改造路由隔离与内置网关**：`MonolithWebConfig` 按包自动隔离内部前缀 `/__mod/{domain}`（彻底消除 3 个 `/admin` 与 2 个 `/internal` 冲突）；`MonolithGatewayFilter` 100% 复刻 `zhiwen-gateway` 的白名单、JWT+Redis L1 鉴权、伪造头清洗与路由优先级（含 `/as/roles` 与 `/cs/customer-service/**` 特例）。
3. **五逻辑库无侵入自动路由**：`MonolithDataSourceConfig` + `MonolithDomainRoutingConfig` 为 5 个逻辑库分别绑定超轻量 Hikari 池（`minIdle=1`，空闲仅 5 连接）、独立 `SqlSessionFactory`、按包自动注入对应 `JdbcTemplate` 并为 `@Transactional` 自动匹配领域 `DataSourceTransactionManager`。
4. **进程内事件调度替代 RocketMQ**：`MonolithInProcessRocketMQTemplate` + `MonolithOrderTimeoutSweeper` 完整接管支付开课、退款撤课、15 分钟延时关单、催付预警与重启兜底巡检，直接省下 ~1.1 GB RocketMQ 三容器内存。
5. **AI 算力外置与零超时降级**：大模型调用继续走外部 API；2C2G 默认关闭常驻 Python Embedding/Recommend 容器（`ZW_EMBEDDING_ENABLED=false`、`ZW_PYTHON_REC_ENABLED=false`），自动 0ms 切换至纯 Java `DefaultHybridAlgorithmEngine` 与规则意图路由；如需 RapidOCR 扫描件识字，可通过 `--profile ai-ocr` 或外置 OCR URL 按需接入。

---

## 二、本地离线构建步骤（严禁在 2C2G 云服务器跑编译）

```powershell
# 1. 构建单体 JAR（约 20~40 秒，自动产出全部 6 域 lib 包并装配 zhiwen-monolith.jar）
Set-Location 'D:\education system\my-porject\zhiwen-parent'
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
mvn -pl zhiwen-monolith -am -DskipTests package

# 2. 构建双端静态包（若本地 dist/ 尚未更新）
Set-Location .\frontends\portal; npm run build
Set-Location ..\business-admin; npm run build
```

---

## 三、2C2G 新服务器一键部署

1. **配置 2GB Swap 安全垫**（推荐所有 2C2G 云主机执行一次）：
   ```bash
   fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile && swapon /swapfile
   echo '/swapfile none swap sw 0 0' >> /etc/fstab
   ```
2. **上传精简产物**（仅需上传 `docker-compose.monolith.yml`、`Dockerfile`、`zhiwen-monolith/target/zhiwen-monolith.jar`、`frontends/{portal,business-admin}/dist`、`frontends/nginx*.monolith.conf`、`deploy/monolith/`、`sql/`）。
3. **准备环境变量并启动**：
   ```bash
   cp deploy/monolith/.env.monolith.example .env.monolith
   vim .env.monolith   # 填入数据库密码与大模型 API Key

   # 场景 A：全新空白服务器从零初始化（自动补全 5 基础库 + V2..V46 全部 46 份增量迁移）
   INIT_FRESH_DB=true bash deploy/monolith/start-monolith.sh

   # 场景 B：已通过 migrate-from-microservices.sh 导入旧库数据，直接启动
   bash deploy/monolith/start-monolith.sh
   ```
4. **按需开启可选 AI 侧车（默认全部关闭以保持 < 1.3GB 内存）**：
   ```bash
   # ① 极轻量纯 RapidOCR（OCR_ONLY_MODE=true，空闲 ~45MB、5 分钟无请求自动卸载，2C2G+Swap 可用）
   docker compose --env-file .env.monolith -f docker-compose.monolith.yml -p zhiwen-monolith --profile ai-ocr up -d --build ocr

   # ② 全量 Qdrant + FastEmbed 语义向量检索（推荐 2C4G+；并在 .env.monolith 设 ZW_EMBEDDING_ENABLED=true）
   docker compose --env-file .env.monolith -f docker-compose.monolith.yml -p zhiwen-monolith --profile ai-vector up -d --build qdrant embedding

   # ③ Python DRAG-KP4SR 深度推荐推理服务（推荐 2C4G+；并在 .env.monolith 设 ZW_PYTHON_REC_ENABLED=true）
   docker compose --env-file .env.monolith -f docker-compose.monolith.yml -p zhiwen-monolith --profile ai-rec up -d --build recommend
   ```
5. **验证入口**：
   - 单体健康与堆内存探针：`http://<IP>:8080/health`、`http://<IP>:8080/monolith/info`
   - 学员门户端：`http://<IP>:18081`（Cloudflare Tunnel 指向 `http://127.0.0.1:18081`）
   - 业务管理端：`http://<IP>:18082`（Cloudflare Tunnel 指向 `http://127.0.0.1:18082`）

---

## 四、后续从当前微服务版无缝迁移数据

当决定从当前 2C8G 微服务 ECS 切换到 2C2G 单体服务器时：

```bash
# 1. 在旧微服务 ECS 上一键导出 5 业务库 + 上传文件 + 面试录音
ZW_MYSQL_ROOT_PASSWORD='<线上密码>' bash /opt/zhiwen/zhiwen-parent/deploy/monolith/migrate-from-microservices.sh

# 2. 将生成的备份目录 scp 到新 2C2G 服务器，按脚本末尾提示导入 MySQL 与数据卷
# 3. 将 Cloudflare Tunnel 指向新服务器的 18081 / 18082 即可零停机切流
```
