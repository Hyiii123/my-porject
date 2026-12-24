<template>
  <div class="home-page">
    <!-- 1. 宣纸柔白 × 深松石青 精密编辑感 Hero（光学云台双曲线仪表面板 + 精密滚数） -->
    <section class="pragmatic-hero-section">
      <div class="home-wrap">
        <div class="hero-bento-split">
          <!-- 左主栏 -->
          <div class="hero-main-card">
            <div class="main-card-top">
              <div class="hero-status-pill">
                <span class="zw-signal-dot"></span>
                <span>320 门实战课 · 多智能体导学已在线</span>
              </div>

              <h1 class="hero-main-title">
                从高并发微服务与大模型，到全真 AI 模拟面试与导学。
              </h1>
              <p class="hero-main-desc">
                把知识图谱先修推荐、动态贝叶斯掌握度追踪与全双工语音考场做进同一套稳定运行的系统里。
              </p>

              <div class="action-buttons-group">
                <button class="btn-cta-primary" @click="$router.push('/interview')">
                  进入 AI 模拟考场
                </button>
                <button class="btn-cta-secondary" @click="$router.push('/classList/index')">
                  浏览课程体系
                </button>
              </div>
            </div>
          </div>

          <!-- 右主栏：光学云台倾斜双曲线仪表卡（对标设计图） -->
          <div class="instrument-panel hero-scope-card" @click="$router.push('/customer-service/index')">
            <div class="scope-card-head">
              <span class="scope-chip">DRAG-KP4SR</span>
              <span class="scope-meta">BKT · 面试 · 导学</span>
            </div>

            <div class="scope-viewport">
              <svg viewBox="0 0 420 156" class="scope-svg" aria-label="知识掌握度收敛曲线">
                <!-- 参考网格 -->
                <g stroke="var(--canvas-grid)" stroke-width="1">
                  <line x1="0" y1="30" x2="420" y2="30" />
                  <line x1="0" y1="68" x2="420" y2="68" />
                  <line x1="0" y1="106" x2="420" y2="106" />
                  <line x1="0" y1="138" x2="420" y2="138" />
                  <line x1="70" y1="10" x2="70" y2="148" />
                  <line x1="150" y1="10" x2="150" y2="148" />
                  <line x1="230" y1="10" x2="230" y2="148" />
                  <line x1="310" y1="10" x2="310" y2="148" />
                </g>

                <!-- 目标掌握区间（虚线框） -->
                <rect x="132" y="28" width="166" height="58" rx="4" fill="rgba(46, 125, 91, 0.05)" stroke="var(--signal)" stroke-width="1.3" stroke-dasharray="4 4" />

                <!-- 误差/置信带 -->
                <polygon points="10,136 74,116 132,68 206,63 298,58 352,118 410,132 410,118 352,102 298,42 206,47 132,52 74,102 10,122" fill="rgba(36, 91, 99, 0.12)" />

                <!-- 基线参考曲线（琥珀赭石） -->
                <path d="M 10 106 L 78 44 L 136 42 L 306 40 L 410 88" fill="none" stroke="var(--canvas-warn)" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" class="curve-draw-delay" />

                <!-- 主强调曲线（深松石青） -->
                <path d="M 10 130 L 74 110 L 132 60 L 206 55 L 298 51 L 352 110 L 410 125" fill="none" stroke="var(--accent)" stroke-width="3.2" stroke-linecap="round" stroke-linejoin="round" class="curve-draw" />

                <!-- 实时采样点 -->
                <circle cx="298" cy="51" r="9" fill="rgba(46, 125, 91, 0.18)" />
                <circle cx="298" cy="51" r="4.8" fill="var(--signal)" stroke="#FCFCFA" stroke-width="1.6" />
              </svg>
            </div>

            <div class="scope-status-bar">
              <span class="scope-status-text">推荐引擎在线 · 实时召回</span>
              <span class="scope-status-pill">冷启 1.82s / 热态 27ms</span>
            </div>
          </div>
        </div>

        <!-- 底部 hairline 三列精密指标带 -->
        <div class="metrics-strip-hero">
          <div class="metric-item">
            <div class="metric-number js-count-up">320 门</div>
            <div class="metric-caption">10 大计算机研发方向课程</div>
          </div>
          <div class="metric-item">
            <div class="metric-number js-count-up">5.5 ms</div>
            <div class="metric-caption">55 接口服务端 P50 中位数</div>
          </div>
          <div class="metric-item">
            <div class="metric-number js-count-up">1,141 QPS</div>
            <div class="metric-caption">2C8G 纯动态微服务压测吞吐</div>
          </div>
        </div>
      </div>
    </section>

    <!-- 2. 10 大专业方向课程体系与学情认知中枢 (Bento 3 卡等高饱满排版) -->
    <section class="home-section tracks-bento-section">
      <div class="home-wrap">
        <div class="section-h2-row">
          <div>
            <h2 class="section-title-clean">10 大专业方向课程体系</h2>
            <p class="section-sub-clean">按计算机研发核心领域与大厂招聘要求划分，拒绝中二修辞</p>
          </div>
          <el-button type="primary" link @click="$router.push('/classList/index')" class="all-courses-link">
            全部 320 门课程 ➔
          </el-button>
        </div>

        <div class="bento-pragmatic-grid">
          <!-- 真实专业分类导航卡片 -->
          <div class="pragmatic-card">
            <div class="card-h3-title">
              <span>🧭 核心研发技术领域分类</span>
            </div>
            <div class="card-p-desc">点击可快速筛选对应技术栈方向实战课</div>
            <div class="tracks-real-grid">
              <div class="track-row-item active" @click="handleTrackClick('Java')">
                <div class="track-name-top">
                  <span>后端与微服务架构</span>
                  <span class="track-count-badge">62 门</span>
                </div>
                <div class="track-tech-stack">Java / Spring Cloud / Seata / Go</div>
              </div>

              <div class="track-row-item" @click="handleTrackClick('大模型')">
                <div class="track-name-top">
                  <span>AI 大模型与智能体工程</span>
                  <span class="track-count-badge">38 门</span>
                </div>
                <div class="track-tech-stack">LLM / RAG / LangChain / Agent</div>
              </div>

              <div class="track-row-item" @click="handleTrackClick('前端')">
                <div class="track-name-top">
                  <span>现代前端与全栈开发</span>
                  <span class="track-count-badge">45 门</span>
                </div>
                <div class="track-tech-stack">Vue3 / React / TypeScript / Node.js</div>
              </div>

              <div class="track-row-item" @click="handleTrackClick('数据库')">
                <div class="track-name-top">
                  <span>数据库内核与高可用缓存</span>
                  <span class="track-count-badge">32 门</span>
                </div>
                <div class="track-tech-stack">MySQL / Redis / 分布式存储</div>
              </div>

              <div class="track-row-item" @click="handleTrackClick('云原生')">
                <div class="track-name-top">
                  <span>云原生与 DevOps 运维</span>
                  <span class="track-count-badge">28 门</span>
                </div>
                <div class="track-tech-stack">Docker / K8s / CI/CD / Prometheus</div>
              </div>

              <div class="track-row-item" @click="handleTrackClick('Rust')">
                <div class="track-name-top">
                  <span>系统底层与高性能编程</span>
                  <span class="track-count-badge">35 门</span>
                </div>
                <div class="track-tech-stack">Rust / C++ / Linux 网络 / 并发模型</div>
              </div>

              <div class="track-row-item" @click="handleTrackClick('安全')">
                <div class="track-name-top">
                  <span>网络安全与逆向工程</span>
                  <span class="track-count-badge">24 门</span>
                </div>
                <div class="track-tech-stack">Web 安全 / 渗透测试 / 逆向分析</div>
              </div>

              <div class="track-row-item" @click="handleTrackClick('算法')">
                <div class="track-name-top">
                  <span>算法通关与数据结构</span>
                  <span class="track-count-badge">56 门</span>
                </div>
                <div class="track-tech-stack">大厂高频面试题集 / 动态规划 / 图论</div>
              </div>
            </div>
          </div>

          <!-- 知识点掌握度 (BKT) 卡片 -->
          <div class="pragmatic-card">
            <div class="card-h3-title">
              <span>📊 知识点掌握度画像 (BKT)</span>
            </div>
            <div class="card-p-desc">基于动态贝叶斯追踪算法，做题结果实时后验修正</div>

            <!-- 总体态势摘要行 (结构化三格网格，杜绝任何换行错位) -->
            <div class="bkt-summary-grid">
              <div class="bkt-sum-cell">
                <span class="sum-lbl">综合评估</span>
                <span class="sum-val good">82分 · 良好</span>
              </div>
              <div class="bkt-sum-cell">
                <span class="sum-lbl">已测考点</span>
                <span class="sum-val">142 项</span>
              </div>
              <div class="bkt-sum-cell">
                <span class="sum-lbl">薄弱卡点</span>
                <span class="sum-val warn">12 项</span>
              </div>
            </div>

            <!-- 严格 3 列网格排版：名称 1fr 截断 + 进度条固定 84px + 状态固定 62px 右对齐 -->
            <div class="mastery-list-box">
              <div class="mastery-item-row">
                <span class="mastery-name" title="分布式事务 (Seata AT 模式)">分布式事务 (Seata AT)</span>
                <div class="progress-bg-track"><div class="progress-fill-val" style="width: 78%; background: #2E7D5B;"></div></div>
                <span class="mastery-status-text" style="color: #2E7D5B;">78% 熟练</span>
              </div>
              <div class="mastery-item-row">
                <span class="mastery-name" title="MySQL B+ 树与聚簇索引覆盖">MySQL B+ 树索引底层</span>
                <div class="progress-bg-track"><div class="progress-fill-val" style="width: 82%; background: #245B63;"></div></div>
                <span class="mastery-status-text" style="color: #245B63;">82% 掌握</span>
              </div>
              <div class="mastery-item-row">
                <span class="mastery-name" title="Redis 双写一致性与 Redisson 锁">Redis 一致性与分布式锁</span>
                <div class="progress-bg-track"><div class="progress-fill-val" style="width: 88%; background: #2E7D5B;"></div></div>
                <span class="mastery-status-text" style="color: #2E7D5B;">88% 精通</span>
              </div>
              <div class="mastery-item-row">
                <span class="mastery-name" title="Sentinel 流量熔断降级">Sentinel 流量熔断降级</span>
                <div class="progress-bg-track"><div class="progress-fill-val" style="width: 72%; background: #245B63;"></div></div>
                <span class="mastery-status-text" style="color: #245B63;">72% 熟练</span>
              </div>
              <div class="mastery-item-row">
                <span class="mastery-name" title="RAG 向量混合检索与重排算法">RAG 混合检索与重排</span>
                <div class="progress-bg-track"><div class="progress-fill-val" style="width: 45%; background: #A96E24;"></div></div>
                <span class="mastery-status-text" style="color: #A96E24;">45% 待巩固</span>
              </div>
              <div class="mastery-item-row">
                <span class="mastery-name" title="K8s Pod 资源调度机制">K8s Pod 资源调度</span>
                <div class="progress-bg-track"><div class="progress-fill-val" style="width: 32%; background: #B4413C;"></div></div>
                <span class="mastery-status-text" style="color: #B4413C;">32% 薄弱</span>
              </div>
            </div>

            <!-- 底部智能导学诊断建议 -->
            <div class="mastery-bottom-diag">
              <span>🎯 优先建议: <strong style="color: var(--azure);">云原生与分布式容灾</strong></span>
              <span style="color: #2E7D5B; font-family: var(--mono);">预计提分 +12%</span>
            </div>
          </div>

          <!-- 艾宾浩斯复习计划卡片 -->
          <div class="pragmatic-card">
            <div class="card-h3-title">
              <span>📅 艾宾浩斯复习提醒</span>
            </div>
            <div class="card-p-desc">根据遗忘曲线动态推演，精准阻断记忆遗忘点</div>

            <!-- 今日待复习清单 -->
            <div class="review-plan-box">
              <div class="review-line-item">
                <div>
                  <div class="review-title-bold">1. Seata undo_log 回滚机制</div>
                  <div class="review-meta-sub">留存率: 9.4% · 迫切度: 29.0</div>
                </div>
                <span class="review-tag-urgent">需今日复习</span>
              </div>

              <div class="review-line-item">
                <div>
                  <div class="review-title-bold">2. MySQL MVCC ReadView 机制</div>
                  <div class="review-meta-sub">留存率: 28.5% · 迫切度: 18.2</div>
                </div>
                <span class="review-tag-warning">临界预警</span>
              </div>

              <div class="review-line-item no-border">
                <div>
                  <div class="review-title-bold">3. TCP 三次握手与 TIME_WAIT</div>
                  <div class="review-meta-sub">留存率: 54.0% · 下次计划: 明日</div>
                </div>
                <span class="review-tag-good">状态良好</span>
              </div>
            </div>

            <!-- 周期进度步进器 -->
            <div class="ebbinghaus-stepper-bar">
              <span style="color: var(--slate-2);">周期:</span>
              <span style="color: #2E7D5B;">1天 ✓</span>
              <span style="color: #2E7D5B;">2天 ✓</span>
              <span style="color: var(--azure); font-weight: 700;">4天 (当前)</span>
              <span style="color: var(--slate-2);">7天</span>
              <span style="color: var(--slate-2);">15天</span>
            </div>

            <div class="review-bottom-action">
              <span>评检验收: RAGAS 0.811</span>
              <span class="quick-quiz-btn" @click="$router.push('/personal/main/myExam')">开始错题速练 (5题) ➔</span>
            </div>
          </div>
        </div>
      </div>
    </section>

    <!-- 3. 悬浮式公告通知条 (Floating Notice Bar) -->
    <div class="home-wrap home-notice">
      <div class="home-notice-bar">
        <div class="home-notice-chip">📢 平台公告</div>
        <div class="txt">2026 年度高校人工智能与全栈开发协同培养计划已全面启动，欢迎体验多智能体导学推演！</div>
        <div class="date">2026.09.21</div>
        <div class="more" @click="$router.push('/classList/index')">
          <span>选课中心</span>
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5">
            <path d="M5 12h14M12 5l7 7-7 7"/>
          </svg>
        </div>
      </div>
    </div>

    <!-- 3. 多智能体协同导学中心核心交互区 (HUD) -->
    <section class="home-section" id="hud-section">
      <div class="home-wrap">
        <div class="home-s-head">
          <div class="home-eyebrow">
            <span class="idx">01</span>
            <span class="bar"></span>
            <span>AI AGENT ROUNDTABLE DELIBERATION</span>
          </div>
          <h2>L5 级多智能体协同导学中心</h2>
          <p>基于学情自适应建模、大模型专家圆桌辩论与客观 Kahn DAG 数学质检闭环。</p>
        </div>

        <!-- 嵌入多智能体流式推理看板 -->
        <AgentReasoningHUD
          @recalculate="handleRecalculateRecommendations"
          @calibrated="handleProbingCalibrated"
          @view-path="openLearningPathModal"
        />
      </div>
    </section>

    <!-- 4. 专属个性化推荐课程区 (1:1 IAIC Track Cards Grid) -->
    <section class="home-section track-section" v-if="personalizedCourses.length">
      <div class="home-wrap">
        <div class="home-s-head flex-head">
          <div>
            <div class="home-eyebrow">
              <span class="idx">02</span>
              <span class="bar"></span>
              <span>PERSONALIZED CURRICULUM TRACKS</span>
            </div>
            <h2>🎯 为您专属推荐的硬核必修课</h2>
            <p>精准对标目标岗位技能短板，依托真实大纲知识点与证据链强接地。</p>
          </div>
          <div class="head-actions">
            <el-button type="success" plain round size="small" @click="openLearningPathModal" class="iaic-sub-btn">
              🗺️ 查看完整 4 阶段路线
            </el-button>
            <el-button type="primary" link @click="$router.push('/classList/index')" class="iaic-all-btn">
              全部课程 ➔
            </el-button>
          </div>
        </div>

        <div class="home-track-grid">
          <div
            v-for="(course, idx) in personalizedCourses"
            :key="course.id"
            class="home-track"
            @click="$router.push(`/details?id=${course.id}`)"
          >
            <!-- 科技直角括号光效 (Hover 时点亮) -->
            <div class="corner c1"></div>
            <div class="corner c2"></div>

            <div class="home-track-top">
              <span class="home-track-code">TRACK 0{{ idx + 1 }} · {{ course.difficulty === 1 ? 'BEGINNER' : course.difficulty === 3 ? 'ADVANCED' : 'CORE' }}</span>
              <div class="home-track-icon">
                <svg viewBox="0 0 24 24" fill="none" stroke-width="2">
                  <path d="M12 2L2 7l10 5 10-5-10-5zM2 17l10 5 10-5M2 12l10 5 10-5"/>
                </svg>
              </div>
            </div>

            <div class="track-body">
              <div class="track-header-row">
                <h3>{{ course.title }}</h3>
                <span class="match-pill" v-if="course.matchScore">{{ course.matchScore }}% 契合</span>
              </div>

              <!-- 布鲁姆认知标签 & 实战项目 -->
              <div class="track-tags-row">
                <span class="track-tag bloom" v-if="course.bloomLevelName || course.bloomName">
                  🎓 {{ course.bloomLevelName || course.bloomName }}
                </span>
                <span class="track-tag capstone" v-if="course.capstoneProject || course.isCapstone">
                  🏆 综合实战大项目
                </span>
                <span class="track-tag stage-tag" v-if="course.learningStage">
                  📍 {{ course.learningStage.split('：')[0] }}
                </span>
              </div>

              <!-- 可解释性推荐理由 -->
              <p class="track-reason" v-if="course.recommendReason">
                <span class="bulb">💡</span> {{ course.recommendReason }}
              </p>
            </div>

            <div class="home-track-foot">
              <div class="open">
                <span>开课中 · {{ course.learners || 1000 }}+ 学员在学</span>
              </div>
              <div class="home-track-link">
                <span v-if="course.price > 0" class="track-price">¥{{ (course.price / 100).toFixed(2) }}</span>
                <span v-else class="track-price-free">免费学习</span>
                <span class="arrow">➔</span>
              </div>
            </div>
          </div>
        </div>
      </div>
    </section>

    <!-- 5. 持续学习快捷进度卡片 (登录态) -->
    <div v-if="recentLearning && (recentLearning.courseName || recentLearning.title)" class="home-wrap continue-wrap">
      <div class="continue-iaic-card">
        <div class="c-left">
          <div class="c-icon-badge">
            <el-icon :size="24"><Reading /></el-icon>
          </div>
          <div class="c-text">
            <span class="c-label">您上次正在研习</span>
            <h4>{{ recentLearning.courseName || recentLearning.title }}</h4>
            <span class="c-sub">已掌握 {{ recentLearning.completedLessons ?? 0 }} / {{ recentLearning.totalLessons ?? 10 }} 课时</span>
          </div>
        </div>
        <div class="c-right">
          <div class="c-progress">
            <el-progress
              :percentage="calcProgress(recentLearning)"
              :stroke-width="8"
              color="var(--azure)"
            />
          </div>
          <button class="home-btn home-btn-primary mini-btn" @click="goLearning(recentLearning)">
            继续研习 ➔
          </button>
        </div>
      </div>
    </div>

    <!-- 6. 逆向 1:1 IAIC 四维一体导学流程 (Workflow Steps) -->
    <section class="home-section flow-section">
      <div class="home-wrap">
        <div class="home-s-head">
          <div class="home-eyebrow">
            <span class="idx">03</span>
            <span class="bar"></span>
            <span>PEDAGOGICAL PROGRESSION PIPELINE</span>
          </div>
          <h2>四维一体智能协同导学全流程</h2>
          <p>从多维学情摸底到拓扑反思重排，打造最严谨的自适应工程培养闭环。</p>
        </div>

        <div class="home-flow-grid">
          <div class="home-step">
            <div class="home-step-num">01</div>
            <h4>深度学情诊断</h4>
            <p>完备度模型自动识别冷启动访客，触发 3 项主动探针，建立真实技能基线。</p>
          </div>
          <div class="home-step">
            <div class="home-step-num">02</div>
            <h4>专家圆桌博弈</h4>
            <p>大厂总监立足岗位硬指标提案，学情导师基于 ZPD 教学法模型提出防劝退抗辩。</p>
          </div>
          <div class="home-step">
            <div class="home-step-num">03</div>
            <h4>审判法官质检</h4>
            <p>Kahn DAG 算法审计先修时序无环，布鲁姆难度方差把控梯级平滑，低于 80 分打回。</p>
          </div>
          <div class="home-step">
            <div class="home-step-num">04</div>
            <h4>闭环方案交付</h4>
            <p>Spring AI + RAG 胜任力知识切片强接地，生成 4 阶段个性化成长进阶图谱。</p>
          </div>
        </div>
      </div>
    </section>

    <!-- 学习路径弹窗 -->
    <el-dialog
      v-model="learningPathModalVisible"
      title="🗺️ AI 学习成长路径全景图"
      width="820px"
      append-to-body
      class="learning-path-dialog"
    >
      <div v-if="activeLearningPath" class="path-modal-body">
        <div class="path-modal-header">
          <div class="role-badge">🎯 {{ activeLearningPath.intendedRole }}</div>
          <p class="goal-text">{{ activeLearningPath.overallGoal }}</p>
          <div class="stats-row">
            <span>📚 规划课程: {{ activeLearningPath.totalCourses }} 门</span>
            <span>⏱️ 预估总学时: {{ activeLearningPath.totalEstimatedHours }} 小时</span>
          </div>
        </div>

        <div class="stages-timeline">
          <div
            v-for="stage in activeLearningPath.stages"
            :key="stage.stageIndex"
            class="timeline-stage-item"
          >
            <div class="stage-badge-circle">{{ stage.stageIndex }}</div>
            <div class="stage-card">
              <div class="stage-card-title-row">
                <h4 class="stg-name">{{ stage.stageName }}</h4>
                <span class="stg-hours">{{ stage.estimatedHours }} 小时</span>
              </div>
              <p class="stg-goal">{{ stage.stageGoal }}</p>
              <div class="stg-courses-chips" v-if="stage.courses && stage.courses.length">
                <span
                  v-for="c in stage.courses"
                  :key="c.courseId"
                  class="course-chip"
                  @click="$router.push(`/details?id=${c.courseId}`)"
                >
                  📖 {{ c.courseName }}
                </span>
              </div>
            </div>
          </div>
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, onMounted, onUnmounted, nextTick } from 'vue'
import { useRouter } from 'vue-router'
import { Reading } from '@element-plus/icons-vue'
import AgentReasoningHUD from '@/components/AgentReasoningHUD.vue'
import { getRecommendClassList, getMyLearning } from '@/api/class.js'
import { initOpticalTilt, initMagneticButtons, initMetricCounters, initScrollReveals } from '@/utils/motion.js'

const router = useRouter()

const handleTrackClick = (keyword) => {
  router.push({
    path: '/classList/index',
    query: { keyword }
  })
}

const personalizedCourses = ref([])
const recentLearning = ref(null)
const learningPathModalVisible = ref(false)
const activeLearningPath = ref(null)

const scrollToHUD = () => {
  const el = document.getElementById('hud-section')
  if (el) {
    el.scrollIntoView({ behavior: 'smooth', block: 'start' })
  }
}

const handleRecalculateRecommendations = (data) => {
  if (data && data.recommendations) {
    personalizedCourses.value = data.recommendations
  }
  if (data && data.learningPath) {
    activeLearningPath.value = data.learningPath
  }
}

const handleProbingCalibrated = (data) => {
  if (data && data.recommendations) {
    personalizedCourses.value = data.recommendations
  }
  if (data && data.learningPath) {
    activeLearningPath.value = data.learningPath
  }
}

const openLearningPathModal = (path) => {
  if (path) {
    activeLearningPath.value = path
  }
  learningPathModalVisible.value = true
}

const calcProgress = (record) => {
  if (!record) return 0
  if (record.progressPercent != null) return Number(record.progressPercent)
  const c = record.completedLessons ?? record.learnedSections ?? 0
  const t = record.totalLessons ?? record.sections ?? record.totalSections ?? 10
  return Math.min(100, Math.round((c / Math.max(1, t)) * 100))
}

const goLearning = (record) => {
  if (record && record.courseId) {
    router.push(`/learning/index?id=${record.courseId}`)
  }
}

const loadInitialData = async () => {
  try {
    const recRes = await getRecommendClassList('home')
    if (recRes && recRes.code === 200 && Array.isArray(recRes.data)) {
      personalizedCourses.value = recRes.data
    }
  } catch (e) {
    console.debug('Failed to load recommended courses:', e)
  }

  const token = sessionStorage.getItem('token')
  if (token) {
    try {
      const learnRes = await getMyLearning()
      if (learnRes && learnRes.code === 200 && learnRes.data) {
        recentLearning.value = learnRes.data
      }
    } catch (e) {
      console.debug('Failed to load recent learning:', e)
    }
  }
}

let motionCleanups = []

onMounted(() => {
  loadInitialData()
  nextTick(() => {
    motionCleanups = [
      initOpticalTilt('.instrument-panel'),
      initMagneticButtons('.btn-cta-primary'),
      initMetricCounters('.js-count-up'),
      initScrollReveals('.home-section .pragmatic-card')
    ]
  })
})

onUnmounted(() => {
  motionCleanups.forEach((fn) => fn && fn())
  motionCleanups = []
})
</script>

<style lang="scss" scoped>

/* --- B · 宣纸柔白 × 深松石青 精密编辑感 Hero 与双曲线仪表面板 --- */
.pragmatic-hero-section {
  position: relative;
  padding: 36px 0 28px;
  background: transparent;
}

.hero-bento-split {
  display: grid;
  grid-template-columns: minmax(0, 1.12fr) minmax(0, 1fr);
  gap: 32px;
  align-items: center;
}

.hero-main-card {
  background: transparent;
  padding: 10px 4px;
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.hero-status-pill {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 5px 14px;
  border-radius: 999px;
  background: var(--surface);
  border: 1px solid var(--line);
  box-shadow: inset 0 1px 0 var(--specular);
  font-size: 12.5px;
  color: var(--ink-muted);
  font-weight: 500;
  margin-bottom: 18px;
}

.hero-main-title {
  font-size: clamp(28px, 3.2vw, 40px);
  font-weight: 700;
  line-height: 1.24;
  letter-spacing: -0.025em;
  color: var(--ink);
  margin-bottom: 16px;
}

.hero-main-desc {
  font-size: 15px;
  color: var(--ink-muted);
  line-height: 1.68;
  max-width: 520px;
  margin-bottom: 26px;
}

.action-buttons-group {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  button {
    cursor: pointer;
    font-family: inherit;
    transition: transform 0.24s cubic-bezier(0.22, 1, 0.36, 1), background-color 0.2s ease, border-color 0.2s ease, color 0.2s ease;
  }
  .btn-cta-primary {
    display: inline-flex;
    align-items: center;
    gap: 8px;
    background: var(--accent);
    color: #F8F7F3;
    font-size: 14px;
    font-weight: 600;
    padding: 11px 24px;
    border-radius: 999px;
    border: 1px solid var(--accent);
    box-shadow: 0 6px 18px -6px rgba(36, 91, 99, 0.42);
    &:hover {
      background: var(--accent-hover);
      border-color: var(--accent-hover);
    }
  }
  .btn-cta-secondary {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    background: var(--surface);
    color: var(--ink);
    font-size: 14px;
    font-weight: 500;
    padding: 11px 22px;
    border-radius: 999px;
    border: 1px solid var(--line-strong);
    box-shadow: inset 0 1px 0 var(--specular);
    &:hover {
      background: var(--surface-2);
      color: var(--accent);
      border-color: var(--accent-line);
    }
  }
}

.hero-scope-card {
  background: var(--surface);
  border: 1px solid var(--line-strong);
  border-radius: 18px;
  overflow: hidden;
  box-shadow: inset 0 1px 0 var(--specular), 0 12px 32px -18px rgba(24, 28, 32, 0.16);
  cursor: pointer;
}

.scope-card-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 12px 16px;
  background: var(--surface-2);
  border-bottom: 1px solid var(--line);
  .scope-chip {
    font-family: var(--mono);
    font-size: 12px;
    font-weight: 700;
    color: var(--accent);
    background: var(--surface);
    border: 1px solid var(--accent-line);
    padding: 3px 12px;
    border-radius: 999px;
  }
  .scope-meta {
    font-size: 12.5px;
    color: var(--ink-muted);
    font-weight: 500;
  }
}

.scope-viewport {
  padding: 12px 16px 8px;
  background: var(--canvas-bg);
  .scope-svg {
    width: 100%;
    height: auto;
    display: block;
  }
}

.scope-status-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 11px 16px;
  background: var(--signal-soft);
  border-top: 1px solid rgba(46, 125, 91, 0.16);
  .scope-status-text {
    font-size: 12.5px;
    font-weight: 600;
    color: var(--signal);
  }
  .scope-status-pill {
    font-family: var(--mono);
    font-size: 11.5px;
    font-weight: 600;
    color: var(--ink);
    background: var(--surface);
    border: 1px solid var(--line-strong);
    padding: 3px 10px;
    border-radius: 999px;
  }
}

.metrics-strip-hero {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 24px;
  margin-top: 30px;
  padding-top: 22px;
  border-top: 1px solid var(--line);
  .metric-number {
    font-family: var(--mono);
    font-size: 26px;
    font-weight: 700;
    letter-spacing: -0.02em;
    color: var(--ink);
    margin-bottom: 2px;
    font-variant-numeric: tabular-nums;
  }
  .metric-caption {
    font-size: 13px;
    color: var(--ink-muted);
  }
}

@media (max-width: 960px) {
  .hero-bento-split { grid-template-columns: 1fr; }
  .metrics-strip-hero { grid-template-columns: repeat(3, 1fr); gap: 12px; }
}

.interview-hud-card {
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 16px;
  padding: 24px;
  box-shadow: var(--shadow);
  display: flex;
  flex-direction: column;
  justify-content: space-between;
}

.hud-top-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--line);
}

.hud-examiner-label {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  font-weight: 600;
  color: var(--ink);
  .status-live-dot {
    width: 6px;
    height: 6px;
    border-radius: 50%;
    background: var(--green);
  }
}

.audio-fft-bars {
  display: flex;
  align-items: flex-end;
  gap: 3px;
  height: 18px;
  .fft-bar-item {
    width: 3px;
    border-radius: 1px;
    background: var(--ink);
  }
}

.stage-viewport {
  background: var(--sky-2);
  border: 1px solid var(--line);
  border-radius: 10px;
  height: 148px;
  margin: 14px 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  transition: all 0.2s;
  &:hover {
    border-color: var(--azure);
  }
  .examiner-avatar-box {
    width: 54px;
    height: 54px;
    border-radius: 50%;
    background: #fff;
    border: 1px solid var(--line);
    display: flex;
    align-items: center;
    justify-content: center;
    font-size: 24px;
    margin-bottom: 8px;
    box-shadow: 0 2px 6px rgba(0,0,0,0.04);
  }
  .barge-in-badge-pragmatic {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    background: #F5EDE0;
    border: 1px solid #fcd34d;
    color: #92400e;
    font-size: 11px;
    font-weight: 600;
    padding: 3px 10px;
    border-radius: 6px;
  }
}

.question-card-box {
  background: var(--sky-2);
  border: 1px solid var(--line);
  border-left: 3px solid var(--azure);
  border-radius: 6px;
  padding: 12px 14px;
  font-size: 12.5px;
  color: var(--slate);
  line-height: 1.55;
  margin-bottom: 12px;
  .question-meta-type {
    font-family: var(--mono);
    font-size: 10px;
    font-weight: 700;
    color: var(--azure);
    margin-bottom: 3px;
    display: block;
    text-transform: uppercase;
  }
}

.candidate-dock-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 6px;
  padding: 8px 12px;
  font-size: 11.5px;
  font-family: var(--mono);
  color: var(--slate);
  .wpm-reading {
    color: var(--green);
    font-weight: 600;
  }
}

/* --- 2. 10 大专业方向与认知中枢 Bento --- */
.tracks-bento-section {
  padding-top: 24px;
  padding-bottom: 40px;
}

.section-h2-row {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  margin-bottom: 18px;
  .section-title-clean {
    font-size: 22px;
    font-weight: 700;
    color: var(--ink);
    letter-spacing: -0.4px;
  }
  .section-sub-clean {
    font-size: 12.5px;
    color: var(--slate-2);
  }
  .all-courses-link {
    font-size: 13.5px;
  }
}

.bento-pragmatic-grid {
  display: grid;
  grid-template-columns: 1.5fr 1fr 1fr;
  gap: 20px;
}

.pragmatic-card {
  background: #ffffff;
  border: 1px solid var(--line);
  border-radius: 14px;
  padding: 22px 24px;
  box-shadow: var(--shadow);
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  .card-h3-title {
    font-size: 15px;
    font-weight: 700;
    color: var(--ink);
    margin-bottom: 3px;
  }
  .card-p-desc {
    font-size: 11.5px;
    color: var(--slate-2);
    margin-bottom: 14px;
  }
}

.tracks-real-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 9px;
  .track-row-item {
    background: var(--sky-2);
    border: 1px solid var(--line);
    border-radius: 8px;
    padding: 8px 10px;
    cursor: pointer;
    transition: all 0.15s ease;
    &:hover {
      border-color: var(--line-2);
      background: var(--sky-3);
    }
    &.active {
      background: var(--accent-soft);
      border-color: #9DB6B9;
    }
    .track-name-top {
      font-size: 12.5px;
      font-weight: 600;
      color: var(--ink);
      display: flex;
      justify-content: space-between;
      align-items: center;
      margin-bottom: 2px;
    }
    .track-tech-stack {
      font-size: 10.5px;
      color: var(--slate-2);
      font-family: var(--mono);
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }
    .track-count-badge {
      font-size: 10px;
      font-family: var(--mono);
      font-weight: 600;
      color: var(--azure);
      background: #E6EFEF;
      padding: 1px 5px;
      border-radius: 4px;
    }
  }
}

.bkt-summary-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  background: var(--sky-2);
  border: 1px solid var(--line);
  border-radius: 8px;
  padding: 7px 4px;
  margin-bottom: 13px;
  text-align: center;
  .bkt-sum-cell {
    display: flex;
    flex-direction: column;
    gap: 2px;
    &:not(:last-child) {
      border-right: 1px solid var(--line);
    }
  }
  .sum-lbl {
    font-size: 10px;
    color: var(--slate-2);
  }
  .sum-val {
    font-size: 11.5px;
    font-weight: 700;
    font-family: var(--mono);
    color: var(--ink);
    &.good { color: var(--green); }
    &.warn { color: #B4413C; }
  }
}

.mastery-list-box {
  display: flex;
  flex-direction: column;
  gap: 9px;
  .mastery-item-row {
    display: grid;
    grid-template-columns: 1fr 84px 62px;
    align-items: center;
    gap: 10px;
    font-size: 11.5px;
    color: var(--slate);
    .mastery-name {
      font-size: 11.5px;
      color: var(--slate);
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }
    .progress-bg-track {
      width: 84px;
      height: 6px;
      background: #E0DDD5;
      border-radius: 999px;
      overflow: hidden;
      flex-shrink: 0;
      .progress-fill-val {
        height: 100%;
        border-radius: 999px;
      }
    }
    .mastery-status-text {
      font-family: var(--mono);
      font-size: 11px;
      font-weight: 600;
      text-align: right;
      white-space: nowrap;
      flex-shrink: 0;
    }
  }
}

.mastery-bottom-diag {
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px solid var(--line);
  font-size: 11px;
  color: var(--slate-2);
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.review-plan-box {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-bottom: 10px;
  background: var(--sky-2);
  border: 1px solid var(--line);
  border-radius: 8px;
  padding: 10px 12px;
  .review-line-item {
    display: flex;
    justify-content: space-between;
    align-items: center;
    border-bottom: 1px dashed var(--line);
    padding-bottom: 6px;
    &.no-border {
      border-bottom: none;
      padding-bottom: 0;
    }
    .review-title-bold {
      font-size: 12px;
      font-weight: 600;
      color: var(--ink);
    }
    .review-meta-sub {
      font-size: 10.5px;
      color: var(--slate-2);
      font-family: var(--mono);
    }
  }
  .review-tag-urgent {
    color: #B4413C;
    font-weight: 600;
    background: #fef2f2;
    border: 1px solid #fecaca;
    padding: 2px 5px;
    border-radius: 4px;
    font-size: 10px;
  }
  .review-tag-warning {
    color: #A96E24;
    font-weight: 600;
    background: #F5EDE0;
    border: 1px solid #fde68a;
    padding: 2px 5px;
    border-radius: 4px;
    font-size: 10px;
  }
  .review-tag-good {
    color: var(--signal);
    font-weight: 600;
    background: #E8F2ED;
    border: 1px solid #a7f3d0;
    padding: 2px 5px;
    border-radius: 4px;
    font-size: 10px;
  }
}

.ebbinghaus-stepper-bar {
  background: var(--sky-2);
  border: 1px solid var(--line);
  border-radius: 6px;
  padding: 7px 10px;
  font-size: 10.5px;
  font-family: var(--mono);
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.review-bottom-action {
  margin-top: 10px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 11px;
  color: var(--slate-2);
  .quick-quiz-btn {
    color: var(--azure);
    font-weight: 600;
    cursor: pointer;
    &:hover {
      text-decoration: underline;
    }
  }
}

.home-page {
  font-family: var(--cn);
  background: var(--sky);
  color: var(--navy);
  -webkit-font-smoothing: antialiased;
  line-height: 1.6;
  overflow-x: hidden;
  min-height: 100vh;
}

.home-wrap {
  max-width: 1280px;
  margin: 0 auto;
  padding: 0 28px;
}

/* --- 1. IAIC 签名 Hero Banner --- */
.home-banner {
  position: relative;
  width: 100%;
  min-height: 520px;
  padding: 72px 24px 110px;
  background: radial-gradient(60% 80% at 50% 0%, rgba(36, 91, 99, 0.14), transparent 60%),
              radial-gradient(50% 70% at 5% 100%, rgba(36, 91, 99, 0.12), transparent 60%),
              linear-gradient(135deg, #ECEAE3, #ECEAE3 55%, #E5E2D9);
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;
  text-align: center;

  &:before {
    content: "";
    position: absolute;
    top: 0; right: 0; bottom: 0; left: 0;
    background-image: linear-gradient(rgba(36, 91, 99, 0.07) 1px, transparent 1px),
                      linear-gradient(90deg, rgba(36, 91, 99, 0.07) 1px, transparent 1px);
    background-size: 44px 44px;
    mask-image: radial-gradient(ellipse at center, #000 35%, transparent 85%);
    -webkit-mask-image: radial-gradient(ellipse at center, #000 35%, transparent 85%);
    pointer-events: none;
  }
}

.home-banner-glow {
  position: absolute;
  width: 900px;
  height: 500px;
  background: radial-gradient(ellipse, rgba(36, 91, 99, 0.35), transparent 65%);
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%);
  pointer-events: none;
  animation: pulseGlow 5s ease-in-out infinite;
}

.home-banner-particles {
  position: absolute;
  top: 0; right: 0; bottom: 0; left: 0;
  pointer-events: none;
  overflow: hidden;

  span {
    position: absolute;
    bottom: -10px;
    background: #2E7D5B;
    border-radius: 50%;
    box-shadow: 0 0 10px #2E7D5B, 0 0 18px rgba(36, 91, 99, 0.6);
    animation: floatUp linear infinite;
    opacity: 0.7;

    &:nth-child(1) { left: 8%; width: 5px; height: 5px; animation-duration: 11s; animation-delay: 0s; }
    &:nth-child(2) { left: 18%; width: 6px; height: 6px; animation-duration: 14s; animation-delay: 2s; }
    &:nth-child(3) { left: 28%; width: 4px; height: 4px; animation-duration: 12s; animation-delay: 4s; }
    &:nth-child(4) { left: 40%; width: 6px; height: 6px; animation-duration: 16s; animation-delay: 1s; }
    &:nth-child(5) { left: 52%; width: 4px; height: 4px; animation-duration: 10s; animation-delay: 3s; }
    &:nth-child(6) { left: 64%; width: 5px; height: 5px; animation-duration: 13s; animation-delay: 5s; }
    &:nth-child(7) { left: 76%; width: 6px; height: 6px; animation-duration: 15s; animation-delay: 2s; }
    &:nth-child(8) { left: 88%; width: 4px; height: 4px; animation-duration: 12s; animation-delay: 6s; }
    &:nth-child(9) { left: 34%; width: 5px; height: 5px; animation-duration: 9s; animation-delay: 7s; }
    &:nth-child(10) { left: 70%; width: 4px; height: 4px; animation-duration: 17s; animation-delay: 0s; }
  }
}

.home-banner-content {
  position: relative;
  z-index: 2;
  width: 100%;
  max-width: 1100px;
}

.home-banner-tag {
  display: inline-flex;
  align-items: center;
  gap: 9px;
  font-family: var(--mono);
  font-size: 12px;
  letter-spacing: 0.16em;
  text-transform: uppercase;
  color: var(--blue-deep);
  background: rgba(36, 91, 99, 0.1);
  border: 1px solid rgba(36, 91, 99, 0.25);
  border-radius: 100px;
  padding: 6px 16px;
  margin-bottom: 20px;

  .dot {
    width: 8px;
    height: 8px;
    border-radius: 50%;
    background: var(--cyan);
    box-shadow: 0 0 8px rgba(36, 91, 99, 0.8);
    animation: pulse 2.2s infinite;
  }
}

.home-banner-title {
  font-size: clamp(34px, 4.8vw, 62px);
  font-weight: 800;
  color: var(--ink);
  letter-spacing: 0.005em;
  line-height: 1.15;
  margin-bottom: 12px;

  .accent {
    background: var(--grad);
    -webkit-background-clip: text;
    background-clip: text;
    color: transparent;
  }
}

.home-banner-subtitle {
  font-size: 20px;
  font-weight: 700;
  color: var(--navy);
  margin-bottom: 6px;
}

.home-banner-subtitle-en {
  font-family: var(--display);
  font-size: 11.5px;
  font-weight: 600;
  letter-spacing: 0.16em;
  color: var(--slate-2);
  text-transform: uppercase;
  margin-bottom: 14px;
}

.home-banner-desc {
  font-size: 15.5px;
  color: var(--slate);
  line-height: 1.75;
  max-width: 720px;
  margin: 0 auto 22px;
}

.home-banner-btns {
  display: flex;
  justify-content: center;
  gap: 14px;
  margin-bottom: 20px;
}

.home-btn {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 11px 26px;
  border-radius: 24px;
  font-size: 14.5px;
  font-weight: 600;
  cursor: pointer;
  border: none;
  text-decoration: none;
  transition: transform 0.25s ease, box-shadow 0.25s ease, background 0.2s;
}

.home-btn-primary {
  background: linear-gradient(90deg, #2E7D5B, #245B63);
  color: #fff;
  box-shadow: 0 6px 18px rgba(36, 91, 99, 0.4);
  position: relative;
  overflow: hidden;

  &:after {
    content: "";
    position: absolute;
    top: 0; left: -75%;
    width: 50%; height: 100%;
    background: linear-gradient(120deg, transparent, rgba(255, 255, 255, 0.55), transparent);
    transform: skew(-20deg);
    animation: shine 3s infinite;
  }

  &:hover {
    transform: translateY(-2px);
    box-shadow: 0 10px 22px rgba(36, 91, 99, 0.55);
  }
}

.home-btn-ghost {
  background: rgba(255, 255, 255, 0.85);
  color: var(--navy);
  border: 1px solid rgba(36, 91, 99, 0.35);
  backdrop-filter: blur(4px);

  &:hover {
    transform: translateY(-2px);
    background: #fff;
    color: var(--blue-deep);
  }
}

.home-banner-features {
  display: flex;
  justify-content: center;
  gap: 28px;
  color: #245B63;
  font-size: 13.5px;
  font-weight: 500;
  flex-wrap: wrap;

  span {
    position: relative;
    display: inline-flex;
    align-items: center;
    gap: 6px;

    &:before {
      content: "";
      display: inline-block;
      width: 7px;
      height: 7px;
      border-radius: 50%;
      background: #2E7D5B;
      box-shadow: 0 0 8px #2E7D5B;
      animation: blink 1.6s ease-in-out infinite;
    }
    &:nth-child(2):before { animation-delay: 0.4s; }
    &:nth-child(3):before { animation-delay: 0.8s; }
  }
}

.home-banner-fade {
  position: absolute;
  bottom: 0; left: 0; right: 0;
  height: 90px;
  background: linear-gradient(to bottom, transparent 0%, rgba(242, 248, 254, 0.85) 70%, var(--sky) 100%);
  z-index: 0;
  pointer-events: none;
}

/* --- 2. 悬浮公告栏 --- */
.home-notice {
  position: relative;
  z-index: 10;
  margin-top: 8px;
  margin-bottom: 18px;
}

.home-notice-bar {
  position: relative;
  overflow: hidden;
  border-radius: 16px;
  background: linear-gradient(115deg, #1B3A40 0%, #245B63 62%, #2B6D68 100%);
  display: flex;
  align-items: center;
  gap: 18px;
  padding: 16px 24px;
  border: 1px solid rgba(255, 255, 255, 0.08);
  box-shadow: 0 14px 32px -18px rgba(24, 28, 32, 0.34);

  &:after {
    content: "";
    position: absolute;
    top: 0; right: 0; bottom: 0; left: 0;
    background-image: radial-gradient(rgba(255, 255, 255, 0.16) 1px, transparent 1px);
    background-size: 18px 18px;
    opacity: 0.5;
    pointer-events: none;
  }
}

.home-notice-chip {
  position: relative;
  z-index: 1;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  font-size: 12.5px;
  font-weight: 700;
  color: #fff;
  background: rgba(255, 255, 255, 0.22);
  border: 1px solid rgba(255, 255, 255, 0.35);
  border-radius: 6px;
  padding: 6px 12px;
}

.home-notice-bar .txt {
  position: relative;
  z-index: 1;
  flex: 1;
  font-size: 14.5px;
  font-weight: 600;
  color: #fff;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.home-notice-bar .date {
  position: relative;
  z-index: 1;
  font-family: var(--mono);
  font-size: 12.5px;
  color: rgba(255, 255, 255, 0.8);
}

.home-notice-bar .more {
  position: relative;
  z-index: 1;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13.5px;
  font-weight: 600;
  color: var(--blue-deep);
  background: #fff;
  padding: 7px 16px;
  border-radius: 8px;
  cursor: pointer;
  transition: all 0.2s;

  svg {
    width: 14px;
    height: 14px;
    transition: transform 0.2s;
  }

  &:hover {
    background: #ECEAE3;
    svg { transform: translateX(3px); }
  }
}

/* --- 通用 Section & 标题 --- */
.home-section {
  padding: 56px 0;
  position: relative;
}

.home-eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  font-family: var(--mono);
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.2em;
  text-transform: uppercase;
  color: var(--azure);

  .idx {
    color: var(--cyan);
    font-weight: 800;
  }
  .bar {
    width: 24px;
    height: 2px;
    background: var(--grad);
    border-radius: 2px;
  }
}

.home-s-head {
  margin-bottom: 32px;
  h2 {
    font-size: clamp(26px, 3.2vw, 36px);
    font-weight: 800;
    color: var(--ink);
    letter-spacing: -0.01em;
    line-height: 1.15;
    margin-top: 10px;
  }
  p {
    margin-top: 8px;
    color: var(--slate);
    max-width: 600px;
    font-size: 15px;
  }

  &.flex-head {
    display: flex;
    justify-content: space-between;
    align-items: flex-end;
    flex-wrap: wrap;
    gap: 16px;
  }
}

.head-actions {
  display: flex;
  align-items: center;
  gap: 12px;
}

/* --- 4. 1:1 IAIC Track Cards Grid --- */
.home-track-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 22px;
}

.home-track {
  position: relative;
  background: var(--card);
  border-radius: 18px;
  border: 1px solid var(--line);
  padding: 26px 28px 22px;
  box-shadow: 0 1px 3px rgba(19, 41, 79, 0.05);
  overflow: hidden;
  transition: transform 0.22s, box-shadow 0.22s, border-color 0.22s;
  display: flex;
  flex-direction: column;
  cursor: pointer;

  &:after {
    content: "";
    position: absolute;
    top: 0; left: -60%;
    width: 50%; height: 100%;
    background: linear-gradient(100deg, transparent, rgba(36, 91, 99, 0.16), transparent);
    transform: skew(-18deg);
    transition: left 0.55s ease;
    pointer-events: none;
  }

  &:hover {
    transform: translateY(-5px);
    box-shadow: var(--shadow);
    border-color: rgba(36, 91, 99, 0.4);

    &:after {
      left: 130%;
    }
    .corner {
      opacity: 0.75;
    }
    .home-track-icon {
      background: var(--grad);
      border-color: transparent;
      svg { stroke: #fff; }
    }
  }

  .corner {
    position: absolute;
    width: 14px;
    height: 14px;
    border: 2px solid var(--cyan);
    opacity: 0;
    transition: opacity 0.25s;
    pointer-events: none;

    &.c1 { top: 10px; left: 10px; border-right: none; border-bottom: none; }
    &.c2 { bottom: 10px; right: 10px; border-left: none; border-top: none; }
  }
}

.home-track-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  margin-bottom: 14px;
}

.home-track-code {
  font-family: var(--mono);
  font-size: 11.5px;
  font-weight: 700;
  letter-spacing: 0.12em;
  color: var(--azure);
  background: var(--sky-2);
  padding: 4px 10px;
  border-radius: 6px;
}

.home-track-icon {
  width: 44px;
  height: 44px;
  border-radius: 12px;
  background: var(--grad-soft);
  border: 1px solid var(--line);
  display: flex;
  align-items: center;
  justify-content: center;
  transition: background 0.25s, border-color 0.25s;

  svg {
    width: 22px;
    height: 22px;
    stroke: var(--azure);
    transition: stroke 0.25s;
  }
}

.track-body {
  flex: 1;

  .track-header-row {
    display: flex;
    justify-content: space-between;
    align-items: center;
    gap: 12px;
    margin-bottom: 10px;

    h3 {
      font-size: 18px;
      font-weight: 800;
      color: var(--ink);
      line-height: 1.3;
      margin: 0;
    }
  }

  .match-pill {
    font-size: 12px;
    font-weight: 700;
    color: var(--green);
    background: var(--green-bg);
    padding: 3px 8px;
    border-radius: 6px;
    flex-shrink: 0;
  }

  .track-tags-row {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    margin-bottom: 12px;

    .track-tag {
      font-size: 11.5px;
      font-weight: 600;
      padding: 3px 8px;
      border-radius: 6px;

      &.bloom {
        background: #ede9fe;
        color: #4A6572;
      }
      &.capstone {
        background: #fef3c7;
        color: #A96E24;
      }
      &.stage-tag {
        background: var(--sky-2);
        color: var(--azure);
      }
    }
  }

  .track-reason {
    font-size: 13.5px;
    color: var(--slate);
    line-height: 1.6;
    margin-bottom: 16px;
    background: var(--sky);
    padding: 8px 12px;
    border-radius: 8px;
    border: 1px dashed var(--line);

    .bulb {
      font-size: 14px;
    }
  }
}

.home-track-foot {
  margin-top: auto;
  padding-top: 14px;
  border-top: 1px dashed var(--line-2);
  display: flex;
  align-items: center;
  justify-content: space-between;

  .open {
    font-family: var(--mono);
    font-size: 12px;
    color: var(--green);
    display: flex;
    align-items: center;
    gap: 6px;

    &:before {
      content: "";
      width: 7px;
      height: 7px;
      border-radius: 50%;
      background: var(--green);
      box-shadow: 0 0 6px var(--green);
      animation: pulse 2s infinite;
    }
  }

  .home-track-link {
    font-size: 14px;
    font-weight: 700;
    color: var(--azure);
    display: inline-flex;
    align-items: center;
    gap: 6px;

    .track-price {
      color: #B4413C;
      font-size: 16px;
    }
    .track-price-free {
      color: var(--green);
      font-size: 14px;
    }
    .arrow {
      transition: transform 0.2s;
    }
  }

  &:hover .arrow {
    transform: translateX(3px);
  }
}

/* --- 5. 继续学习卡片 --- */
.continue-wrap {
  margin-bottom: 24px;
}

.continue-iaic-card {
  background: var(--card);
  border: 1px solid var(--line);
  border-radius: 16px;
  padding: 20px 28px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  box-shadow: 0 1px 3px rgba(19, 41, 79, 0.04);

  .c-left {
    display: flex;
    align-items: center;
    gap: 16px;
  }
  .c-icon-badge {
    width: 48px;
    height: 48px;
    border-radius: 12px;
    background: var(--grad-soft);
    color: var(--azure);
    display: flex;
    align-items: center;
    justify-content: center;
  }
  .c-text {
    .c-label { font-size: 11.5px; color: var(--slate); font-weight: 500; }
    h4 { font-size: 16px; font-weight: 800; color: var(--ink); margin: 3px 0; }
    .c-sub { font-size: 12px; color: var(--slate-2); }
  }
  .c-right {
    display: flex;
    align-items: center;
    gap: 20px;
  }
  .c-progress {
    width: 160px;
  }
  .mini-btn {
    padding: 8px 18px;
    font-size: 13px;
  }
}

/* --- 6. 1:1 IAIC 四维一体导学流程 --- */
.home-flow-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 20px;
}

.home-step {
  position: relative;
  background: var(--card);
  border-radius: 16px;
  border: 1px solid var(--line);
  padding: 28px 24px;
  box-shadow: 0 1px 2px rgba(19, 41, 79, 0.04);
  transition: transform 0.2s, border-color 0.2s;

  &:hover {
    transform: translateY(-4px);
    border-color: rgba(36, 91, 99, 0.4);
    box-shadow: var(--shadow);
  }

  .home-step-num {
    width: 42px;
    height: 42px;
    border-radius: 10px;
    background: var(--accent-soft);
    border: 1.5px solid var(--accent-line);
    color: var(--accent);
    font-family: var(--mono);
    font-weight: 800;
    font-size: 16px;
    display: flex;
    align-items: center;
    justify-content: center;
    margin-bottom: 16px;
    box-shadow: 0 2px 8px rgba(36, 91, 99, 0.12);
  }

  h4 {
    font-size: 16.5px;
    font-weight: 800;
    color: var(--ink);
    margin-bottom: 8px;
  }

  p {
    font-size: 13px;
    color: var(--slate);
    line-height: 1.65;
    margin: 0;
  }
}

/* 学习路径弹窗 */
.learning-path-dialog {
  .path-modal-header {
    background: var(--sky-2);
    border-radius: 12px;
    padding: 16px 20px;
    margin-bottom: 20px;

    .role-badge {
      font-size: 15px;
      font-weight: 800;
      color: var(--azure);
    }
    .goal-text {
      font-size: 13.5px;
      color: var(--navy);
      margin: 6px 0;
    }
    .stats-row {
      display: flex;
      gap: 16px;
      font-size: 12px;
      color: var(--slate);
      font-family: var(--mono);
    }
  }

  .timeline-stage-item {
    display: flex;
    gap: 16px;
    margin-bottom: 16px;

    .stage-badge-circle {
      width: 32px;
      height: 32px;
      border-radius: 50%;
      background: var(--azure);
      color: #fff;
      font-weight: 800;
      font-size: 14px;
      display: flex;
      align-items: center;
      justify-content: center;
      flex-shrink: 0;
    }

    .stage-card {
      flex: 1;
      background: var(--sky);
      border: 1px solid var(--line);
      border-radius: 10px;
      padding: 12px 16px;

      .stage-card-title-row {
        display: flex;
        justify-content: space-between;
        align-items: center;
        .stg-name { font-size: 14.5px; font-weight: 700; color: var(--ink); margin: 0; }
        .stg-hours { font-family: var(--mono); font-size: 12px; color: var(--azure); font-weight: 600; }
      }

      .stg-goal { font-size: 12.5px; color: var(--slate); margin: 4px 0 8px; }

      .stg-courses-chips {
        display: flex;
        flex-wrap: wrap;
        gap: 6px;
        .course-chip {
          font-size: 11.5px;
          background: #fff;
          border: 1px solid var(--line);
          padding: 3px 8px;
          border-radius: 6px;
          cursor: pointer;
          color: var(--navy);
          &:hover { color: var(--azure); border-color: var(--azure); }
        }
      }
    }
  }
}

@media (max-width: 992px) {
  .home-track-grid {
    grid-template-columns: 1fr;
  }
  .home-flow-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
