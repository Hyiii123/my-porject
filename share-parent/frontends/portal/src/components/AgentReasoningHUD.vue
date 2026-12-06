<template>
  <div class="agent-hud-wrapper">
    <!-- 1. 折叠态：极简胶囊呼吸条 (默认高度约 54px，首屏清爽不遮挡) -->
    <div v-if="!isExpanded" class="hud-collapsed-bar" @click="toggleExpand">
      <div class="collapsed-left">
        <div class="hud-badge">
          <span class="pulse-dot"></span>
          <span>L5 自省智能体集群</span>
        </div>
        <div class="collapsed-title-group">
          <span class="collapsed-title">多智能体协同导学中心 · 已为您就绪</span>
          <el-tag size="small" effect="plain" type="primary" class="role-tag">
            🎯 {{ selectedRole }}
          </el-tag>
          <span class="eval-pill" v-if="evalMetrics && evalMetrics.totalPipelinesRun > 0">
            🛡️ 质检评级: {{ (evalMetrics.overallHealthGrade || '').split('·')[0].trim() || 'AAA' }} ({{ evalMetrics.dagValidityRate }}% DAG 合规)
          </span>
          <span class="eval-pill" v-else>
            🛡️ 质检探针: 实时就绪 (Kahn DAG 拓扑守护)
          </span>
        </div>
      </div>
      <div class="collapsed-right" @click.stop>
        <el-button
          size="small"
          round
          class="mini-action-btn probe-btn"
          @click="openProbeModal"
        >
          🧭 学情校准
        </el-button>
        <el-button
          size="small"
          round
          type="success"
          plain
          class="mini-action-btn path-btn"
          @click="$emit('view-path', deliveryResult?.learningPath)"
        >
          🗺️ 4阶段路线
        </el-button>
        <el-button
          type="primary"
          size="small"
          round
          class="mini-action-btn expand-btn"
          @click="toggleExpand"
        >
          <span>⚡ 展开推演看板</span>
          <span class="expand-arrow">▾</span>
        </el-button>
      </div>
    </div>

    <!-- 2. 展开态：完整 HUD 全景呈现 -->
    <div v-else class="agent-hud-container">
      <div class="corner c1"></div>
      <div class="corner c2"></div>
      <div class="hud-top-scan"></div>
      <!-- 顶部标题与目标定位 -->
      <div class="hud-header">
        <div class="hud-title-area">
          <div class="hud-badge">
            <span class="pulse-dot"></span>
            <span>L5 流式自省智能体集群</span>
          </div>
          <h3 class="hud-title">多智能体协同导学中心</h3>
        </div>
        <div class="hud-actions">
          <div class="role-selector-wrap">
            <span class="role-label">目标岗位:</span>
            <el-select
              v-model="selectedRole"
              size="small"
              class="role-select"
              @change="handleRoleChange"
              :disabled="isRecalculating"
            >
              <el-option label="Java全栈架构师" value="Java全栈架构师" />
              <el-option label="大模型应用工程师" value="大语言模型应用工程师" />
              <el-option label="推荐系统算法工程师" value="推荐系统与机器学习算法工程师" />
              <el-option label="大数据高并发架构师" value="大数据开发工程师" />
              <el-option label="Go云原生架构师" value="Go云原生架构师" />
              <el-option label="Web前端技术专家" value="前端技术专家" />
              <el-option label="网络安全与渗透工程师" value="网络安全与渗透防御工程师" />
              <el-option label="嵌入式与物联网(C/C++)" value="嵌入式与物联网(C/C++)工程师" />
              <el-option label="Python数据分析师" value="Python数据分析与算法开发" />
              <el-option label="测试开发效能架构师" value="测试开发与质量效能架构师" />
            </el-select>
          </div>
          <div class="custom-query-wrap">
            <el-input
              v-model="customQuery"
              size="small"
              placeholder="自定义目标诉求 (如：零基础攻坚大模型)"
              clearable
              class="custom-query-input"
              @keyup.enter="triggerRecalculate"
              :disabled="isRecalculating"
            />
          </div>
          <el-button
            type="primary"
            size="small"
            :loading="isRecalculating"
            @click="triggerRecalculate"
            class="recalc-btn"
          >
            <span v-if="!isRecalculating">智能体重新规划</span>
            <span v-else>正在流式推演...</span>
          </el-button>
          <el-button
            size="small"
            @click="openProbeModal"
            class="probe-btn"
          >
            🧭 学情探针校准
          </el-button>
          <el-button
            size="small"
            class="collapse-btn"
            @click="toggleExpand"
            title="收起全景看板"
          >
            <span>收起看板 ▴</span>
          </el-button>
        </div>
      </div>

      <!-- 产业端招聘雷达实时对齐快照 (Job Market Radar Snapshot) -->
      <div v-if="marketRadarInfo" class="hud-market-radar-banner">
        <div class="radar-col radar-title-col">
          <div class="radar-badge">
            <span class="live-dot"></span>
            <span>大厂招聘雷达强对齐</span>
          </div>
          <div class="radar-role">{{ marketRadarInfo.trackName }}</div>
        </div>
        <div class="radar-col radar-metric-col">
          <span class="metric-label">市场需求指数</span>
          <div class="metric-val text-cyan">
            <span class="num">{{ marketRadarInfo.demandIndex }}</span>
            <span class="unit">分</span>
            <span class="trend-chip">{{ marketRadarInfo.demandTrend }}</span>
          </div>
        </div>
        <div class="radar-col radar-metric-col">
          <span class="metric-label">大厂薪资指导</span>
          <div class="metric-val text-green">{{ marketRadarInfo.avgSalaryRange }}</div>
        </div>
        <div class="radar-col radar-skills-col">
          <span class="metric-label">企业核心高频技术栈</span>
          <div class="skill-chips">
            <span v-for="(kw, kIdx) in (marketRadarInfo.hotKeywords || []).slice(0, 5)" :key="kIdx" class="chip">
              {{ kw }}
            </span>
          </div>
        </div>
        <div class="radar-col radar-bloom-col">
          <span class="metric-label">目标认知深度</span>
          <div class="bloom-badge">{{ marketRadarInfo.targetBloomLevel }}</div>
        </div>
      </div>

    <!-- 6 大 Agent 协同流动画展示 (含审判反思智能体) -->
    <div class="agent-pipeline-track">
      <div
        v-for="(agent, idx) in agentSteps"
        :key="agent.id"
        class="agent-node"
        :class="{ active: activeAgentId === agent.id, processing: isRecalculating && currentStepIdx === idx, critic: agent.id === 'agent-5' }"
        @click="showAgentDetail(agent)"
      >
        <div class="node-icon-box">
          <span class="node-icon">{{ agent.icon }}</span>
          <span class="step-num">STEP 0{{ idx + 1 }}</span>
        </div>
        <div class="node-content">
          <div class="node-name">{{ agent.name }}</div>
          <div class="node-role">{{ agent.subtitle }}</div>
          <div class="node-metric">{{ agent.metric }}</div>
        </div>
        <!-- 节点间流动连接线 -->
        <div class="connector" v-if="idx < agentSteps.length - 1">
          <span class="flow-arrow">→</span>
        </div>
      </div>
    </div>

    <!-- DeepSeek 风格：智能体实时流式思考折叠卡片 (SSE Thinking Process Stream) -->
    <div class="thinking-stream-card" :class="{ expanded: isThinkingExpanded, active: isRecalculating }">
      <div class="thinking-header" @click="isThinkingExpanded = !isThinkingExpanded">
        <div class="thinking-title-box">
          <span class="thinking-indicator" :class="{ pulsating: isRecalculating }"></span>
          <span class="thinking-title-text">
            {{ isRecalculating ? '智能体集群正在流式深度思考与自省推演中...' : '智能体流式思考心流与审判审计链路' }}
          </span>
          <span class="thinking-count" v-if="thinkingLogs.length">({{ thinkingLogs.length }} 节点推演记录)</span>
          <span class="thinking-latency" v-if="streamTotalLatencyMs">总耗时 {{ streamTotalLatencyMs }}ms (加速 40%)</span>
        </div>
        <div class="thinking-action">
          <span class="toggle-text">{{ isThinkingExpanded ? '收起思考过程' : '展开思考过程' }}</span>
          <span class="toggle-arrow" :class="{ rotated: isThinkingExpanded }">▾</span>
        </div>
      </div>

      <div class="thinking-body" v-show="isThinkingExpanded" ref="thinkingBodyRef">
        <div class="thinking-empty" v-if="!thinkingLogs.length">
          点击右上角「智能体重新规划」可实时捕捉 L5 级智能体集群流式思考过程与审判反思心流。
        </div>
        <div class="thinking-logs-list" v-else>
          <div
            v-for="(log, idx) in thinkingLogs"
            :key="idx"
            class="log-entry"
            :class="`log-type-${(log.eventType || '').toLowerCase()}`"
          >
            <div class="log-meta">
              <span class="log-time">{{ log.timeStr }}</span>
              <span class="log-agent-badge">{{ log.agentName }}</span>
              <span class="log-stage-tag" v-if="log.latencyMs">{{ log.latencyMs }}ms</span>
            </div>
            <div class="log-content">
              <span class="log-bullet">↳</span>
              <span class="log-text">{{ log.thoughtChunk }}</span>
            </div>
          </div>
          <!-- 推演完成提示条 -->
          <div class="stream-done-footer" v-if="deliveryResult">
            <span class="done-check">✓</span>
            <span class="done-summary">
              推演完成：已为【{{ selectedRole }}】生成 4 阶段进阶路线与专属优选课程，成果已呈现于下方看板！
            </span>
            <el-button link type="primary" size="small" @click="$emit('view-path', deliveryResult.learningPath)">
              查看拓扑大屏 ➔
            </el-button>
          </div>
        </div>
      </div>
    </div>

    <!-- 智能体推演成果交付展示看板 (Delivery Result Showcase) -->
    <div class="delivery-result-showcase" v-if="deliveryResult">
      <div class="delivery-header">
        <div class="delivery-badge-group">
          <span class="delivery-status-badge">
            <span class="status-icon">🎉</span>
            <span>【{{ selectedRole }}】推演方案已交付</span>
          </span>
          <span class="delivery-critic-badge" v-if="deliveryResult.criticReport">
            ⚖️ 质检评级: {{ deliveryResult.criticReport.verdictLevel || '卓越 (A+)' }} · {{ deliveryResult.criticReport.overallScore || 100 }}分
          </span>
          <span class="delivery-meta-badge" v-if="deliveryResult.learningPath">
            共 {{ deliveryResult.learningPath.totalHours || 480 }} 课时 · {{ deliveryResult.learningPath.totalCourses || 12 }} 门全景课程
          </span>
        </div>
        <div class="delivery-actions">
          <el-button type="success" size="small" @click="$emit('view-path', deliveryResult.learningPath)" class="action-btn path-btn">
            🗺️ 展开 4 阶段拓扑成长大屏
          </el-button>
          <el-button type="primary" size="small" @click="scrollToCourses" class="action-btn scroll-btn">
            🎯 浏览下方推荐选课区 ↓
          </el-button>
        </div>
      </div>

      <!-- 交付内容：4阶段成长路线导览 + 专属必修课精选卡片 -->
      <div class="delivery-content-grid">
        <!-- 4 阶段进阶路线导览 -->
        <div class="delivery-stage-box" v-if="deliveryResult.learningPath && deliveryResult.learningPath.stages">
          <div class="box-title">
            <span class="box-icon">🗺️</span>
            <span>4 阶段 DAG 进阶拓扑路线概览</span>
            <span class="box-subtitle">点击任意阶段可在全屏大屏中深度研读</span>
          </div>
          <div class="stage-stepper">
            <div
              v-for="(stg, sIdx) in deliveryResult.learningPath.stages"
              :key="sIdx"
              class="stage-chip"
              @click="$emit('view-path', deliveryResult.learningPath)"
            >
              <div class="chip-index">PHASE 0{{ stg.stageIndex || sIdx + 1 }}</div>
              <div class="chip-name">{{ stg.stageName }}</div>
              <div class="chip-stat">{{ (stg.courses || []).length }} 门课程 · {{ stg.estimatedHours || stg.stageHours || 40 }}h</div>
              <span class="chip-arrow" v-if="sIdx < deliveryResult.learningPath.stages.length - 1">➔</span>
            </div>
          </div>
        </div>

        <!-- 本次优选专属推荐课简报 -->
        <div class="delivery-courses-box" v-if="deliveryResult.recommendations && deliveryResult.recommendations.length">
          <div class="box-title">
            <span class="box-icon">💡</span>
            <span>本次推理优选必修课程 ({{ deliveryResult.recommendations.length }}门 · 已实时同步下方专属推荐区)</span>
          </div>
          <div class="rec-mini-cards">
            <div
              v-for="c in deliveryResult.recommendations"
              :key="c.id"
              class="rec-mini-card"
              @click="goCourseDetail(c.id)"
            >
              <div class="mini-card-head">
                <span class="mini-title" :title="c.title">{{ c.title }}</span>
                <span class="mini-score">{{ c.matchScore || 95 }}% 契合</span>
              </div>
              <div class="mini-tags">
                <span class="mini-tag bloom" v-if="c.bloomLevelName || c.bloomName">{{ c.bloomLevelName || c.bloomName }}</span>
                <span class="mini-tag capstone" v-if="c.capstoneProject || c.isCapstone">🏆 实战项目</span>
                <span class="mini-tag evidence" v-if="c.evidencePaths && c.evidencePaths.length" :title="c.evidencePaths[0]">🔗 先修证据</span>
              </div>
              <div class="mini-evidence-line" v-if="c.evidencePaths && c.evidencePaths.length" :title="c.evidencePaths[0]">
                ⛓️ {{ c.evidencePaths[0] }}
              </div>
              <div class="mini-reason" :title="c.recommendReason">
                💡 {{ c.recommendReason }}
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 智能体诊断学情快照卡片 -->
    <div class="portrait-summary-strip">
      <div class="strip-item">
        <span class="strip-icon">📊</span>
        <span class="strip-label">学情基线:</span>
        <span class="strip-val">{{ userProfileSummary.disciplineIndex }} 完课率 · {{ userProfileSummary.skillVectorDim }} 维技术图谱</span>
      </div>
      <div class="strip-item highlight">
        <span class="strip-icon">🎯</span>
        <span class="strip-label">重点补齐:</span>
        <span class="strip-val">{{ userProfileSummary.skillGaps }}</span>
      </div>
      <div class="strip-item">
        <span class="strip-icon">🤖</span>
        <span class="strip-label">导学底座:</span>
        <span class="strip-val">布鲁姆认知模型 · 自研深度序列引擎 · 审判反思闭环</span>
      </div>
      <div class="strip-tip">
        <span>点击各智能体节点可查看详细推演逻辑</span>
      </div>
    </div>

    <!-- 自动化质量评测与可观测性看板条 -->
    <div class="evals-metrics-bar">
      <div class="evals-title">
        <span class="evals-icon">🛡️</span>
        <span class="evals-label">质检度量:</span>
      </div>
      <div class="evals-tags">
        <span class="eval-tag"><i class="dot success"></i> DAG 拓扑合规 {{ evalMetrics.dagValidityRate }}%</span>
        <span class="eval-tag"><i class="dot success"></i> 胜任力对齐 {{ evalMetrics.intentAlignmentScore }}%</span>
        <span class="eval-tag"><i class="dot success"></i> 理由保真度 {{ evalMetrics.faithfulnessScore }}%</span>
        <span class="eval-tag"><i class="dot success"></i> 自省修复 {{ evalMetrics.remedySuccessRate || 100 }}%</span>
        <span class="eval-tag highlight"><i class="dot highlight"></i> 审判质检 {{ evalMetrics.overallHealthGrade }}</span>
        <span class="eval-tag" v-if="traceAuditData"><i class="dot success"></i> {{ traceAuditData.policyConfig?.rerankPolicy || 'EASE-MO' }} · ILD {{ traceAuditData.metrics?.ild ?? '-' }} · Nov {{ traceAuditData.metrics?.novelty ?? '-' }}</span>
        <span class="eval-tag"><i class="dot neutral"></i> 平均时延 {{ evalMetrics.averageLatencyMs }}ms</span>
      </div>
      <div class="evals-action">
        <el-button v-if="traceAuditData" link type="success" size="small" @click="traceDialogVisible = true" style="margin-right: 6px;">
          🔐 TraceJSON-v1 审计
        </el-button>
        <el-button link type="primary" size="small" @click="openEvalsModal">
          📊 质检详报
        </el-button>
      </div>
    </div>
  </div>

    <!-- 智能体详细推理透视对话框 -->
    <el-dialog
      v-model="detailVisible"
      :title="selectedAgent ? `${selectedAgent.icon} ${selectedAgent.name} · 协同推演详情` : '智能体详情'"
      width="640px"
      append-to-body
      class="agent-detail-dialog"
    >
      <div v-if="selectedAgent" class="agent-dialog-body">
        <div class="dialog-banner">
          <div class="banner-role">{{ selectedAgent.fullRole }}</div>
          <div class="banner-desc">{{ selectedAgent.description }}</div>
        </div>
        <div class="dialog-section">
          <h4 class="section-label">协同算法与逻辑机制</h4>
          <p class="section-text">{{ selectedAgent.coreMechanism }}</p>
        </div>
        <div class="dialog-section">
          <h4 class="section-label">输入特征 (Input Context)</h4>
          <div class="code-box">{{ selectedAgent.inputContext }}</div>
        </div>
        <div class="dialog-section">
          <h4 class="section-label">推演决策 (Output Decision)</h4>
          <div class="code-box output">{{ selectedAgent.outputDecision }}</div>
        </div>
      </div>
    </el-dialog>

    <!-- 主动探针诊断问卷弹窗 -->
    <el-dialog
      v-model="probeVisible"
      title="🧭 冷启动学情主动诊断探针"
      width="600px"
      append-to-body
      class="probe-dialog"
    >
      <div v-loading="probeLoading" class="probe-dialog-body">
        <p class="probe-tip">只需 10 秒回答以下 3 项关键意向，智能体即刻为您量身校准最佳学习进阶路径：</p>
        <div v-for="q in probeQuestions" :key="q.questionId" class="probe-q-item">
          <div class="probe-q-title">{{ q.title }}</div>
          <div class="probe-q-desc">{{ q.description }}</div>
          <el-radio-group v-model="probeAnswers[q.questionId]" class="probe-options-group">
            <el-radio
              v-for="opt in q.options"
              :key="opt.key"
              :label="opt.key"
              class="probe-option-card"
            >
              <div class="opt-label">{{ opt.label }}</div>
              <div class="opt-desc">{{ opt.desc }}</div>
            </el-radio>
          </el-radio-group>
        </div>
      </div>
      <template #footer>
        <el-button @click="probeVisible = false">稍后再说</el-button>
        <el-button type="primary" :loading="probeSubmitting" @click="submitProbe">
          完成诊断并自适应生成推荐
        </el-button>
      </template>
    </el-dialog>

    <!-- 自动化评测质检详报弹窗 -->
    <el-dialog
      v-model="evalsVisible"
      title="📊 多智能体系统自动化质量评测与可观测性详报"
      width="680px"
      append-to-body
      class="evals-dialog"
    >
      <div class="evals-dialog-body">
        <div v-if="!evalMetrics || evalMetrics.totalPipelinesRun === 0" class="evals-empty-banner" style="margin-bottom: 16px; padding: 10px 14px; background: rgba(59, 130, 246, 0.08); border-radius: 8px; color: var(--cyan); font-size: 13px;">
          ℹ️ 当前服务尚未产生推演采样记录。点击 HUD 顶部的「智能体重新规划」触发推演后，将自动展示实时 SLA 阶段时延与客观质检得分。
        </div>
        <div class="evals-kpi-grid">
          <div class="kpi-card">
            <div class="kpi-val text-success">{{ evalMetrics.dagValidityRate }}%</div>
            <div class="kpi-name">DAG 拓扑合规率</div>
            <div class="kpi-sub">Kahn 拓扑验证 100% 无环无倒置</div>
          </div>
          <div class="kpi-card">
            <div class="kpi-val text-primary">{{ evalMetrics.intentAlignmentScore }}%</div>
            <div class="kpi-name">意图与胜任力对齐度</div>
            <div class="kpi-sub">精准对标目标岗位技能短板</div>
          </div>
          <div class="kpi-card">
            <div class="kpi-val text-info">{{ evalMetrics.faithfulnessScore }}%</div>
            <div class="kpi-name">推荐理由保真度</div>
            <div class="kpi-sub">真实大纲依据强接地，防大模型幻觉</div>
          </div>
          <div class="kpi-card">
            <div class="kpi-val text-warning">{{ evalMetrics.criticPassRate }}%</div>
            <div class="kpi-name">审判质检首轮通过率</div>
            <div class="kpi-sub">量化质检三元模型把关</div>
          </div>
          <div class="kpi-card">
            <div class="kpi-val text-success">{{ evalMetrics.remedySuccessRate || 100 }}%</div>
            <div class="kpi-name">自省折中修复达标率</div>
            <div class="kpi-sub">二审反思自适应拓扑重排</div>
          </div>
          <div class="kpi-card">
            <div class="kpi-val text-primary">{{ evalMetrics.disagreementConvergenceRate || 85 }}%</div>
            <div class="kpi-name">博弈分歧收敛度</div>
            <div class="kpi-sub">圆桌博弈协商达成共识</div>
          </div>
        </div>

        <div class="evals-section">
          <h4 class="section-title">全链路阶段平均时延拆解 (SLA 监控)</h4>
          <div class="latency-list">
            <div v-for="(lat, name) in evalMetrics.latencyBreakdownMs" :key="name" class="latency-row">
              <span class="stage-name">{{ name }}</span>
              <div class="stage-bar-wrap">
                <div class="stage-bar" :style="{ width: `${Math.min(100, lat * 6)}%` }"></div>
              </div>
              <span class="stage-time">{{ lat }} ms</span>
            </div>
          </div>
        </div>

        <div class="evals-section">
          <h4 class="section-title">质量亮点审计结论</h4>
          <ul class="highlights-list">
            <li v-for="(h, i) in evalMetrics.qualityHighlights" :key="i">{{ h }}</li>
          </ul>
        </div>
      </div>
    </el-dialog>

    <!-- TraceJSON-v1 多目标重排与 SHA-256 阶段哈希链审计弹窗 -->
    <el-dialog
      v-model="traceDialogVisible"
      title="🔐 TraceJSON-v1 多目标重排与阶段哈希链可复核审计"
      width="740px"
      append-to-body
      class="trace-audit-dialog"
    >
      <div v-if="traceAuditData" class="trace-audit-body">
        <div class="trace-meta-grid">
          <div class="trace-kpi">
            <span class="tk-label">推荐与重排引擎</span>
            <span class="tk-val">{{ traceAuditData.policyConfig?.engine || 'DRAG-KP4SR+EASE-MO' }}</span>
          </div>
          <div class="trace-kpi">
            <span class="tk-label">列表多样性 (ILD)</span>
            <span class="tk-val mono text-blue">{{ traceAuditData.metrics?.ild ?? '-' }}</span>
          </div>
          <div class="trace-kpi">
            <span class="tk-label">长尾新颖性 (Novelty)</span>
            <span class="tk-val mono text-green">{{ traceAuditData.metrics?.novelty ?? '-' }}</span>
          </div>
          <div class="trace-kpi">
            <span class="tk-label">哈希链与契约审计</span>
            <span class="tk-badge pass">{{ traceAuditData.verified ? 'SHA-256 验链通过' : '待核验' }}</span>
          </div>
        </div>

        <div class="trace-hash-banner">
          <span class="th-label">任务编号: <code>{{ traceAuditData.taskId }}</code></span>
          <span class="th-label">超参快照: <code>λ_red={{ traceAuditData.policyConfig?.lambdaRed ?? 0.08 }}, λ_nov={{ traceAuditData.policyConfig?.lambdaNov ?? 0.08 }}</code></span>
        </div>

        <div class="trace-stages-list">
          <div v-for="(st, idx) in (traceAuditData.stages || [])" :key="idx" class="trace-stage-row">
            <div class="ts-left">
              <span class="ts-idx">0{{ idx + 1 }}</span>
              <span class="ts-name">{{ st.stage }}</span>
              <span class="ts-status">{{ st.status }}</span>
              <span class="ts-lat">{{ st.latencyMs }} ms</span>
            </div>
            <div class="ts-hash" :title="st.chainHash">
              SHA-256: <code>{{ (st.chainHash || '').slice(0, 24) }}...{{ (st.chainHash || '').slice(-8) }}</code>
            </div>
          </div>
        </div>

        <div class="trace-final-hash">
          终态哈希摘要 (Final Chain Hash): <code>{{ traceAuditData.finalChainHash }}</code>
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, nextTick, onMounted, onBeforeUnmount } from 'vue'
let streamAbortController = null
import { useRouter, useRoute } from 'vue-router'
import { getActiveProbingQuestions, submitActiveProbingAnswers, getAgentEvaluationMetrics, fetchReasoningStream, getJobMarketTrends } from '@/api/class'
import { ElMessage } from 'element-plus'

const router = useRouter()
const route = useRoute()

const customQuery = ref('')

const props = defineProps({
  userPortrait: {
    type: Object,
    default: () => ({})
  }
})

const emit = defineEmits(['recalculate', 'calibrated', 'view-path'])

const selectedRole = ref('Java全栈架构师')
const marketRadarInfo = ref(null)

const fetchMarketRadar = async (role) => {
  try {
    const res = await getJobMarketTrends(role || selectedRole.value)
    if (res.code == 200 && res.data) {
      marketRadarInfo.value = res.data
    }
  } catch (e) {
    console.debug('获取招聘雷达失败:', e)
  }
}
const isRecalculating = ref(false)
const isExpanded = ref(false)

const toggleExpand = () => {
  isExpanded.value = !isExpanded.value
}

const currentStepIdx = ref(-1)
const activeAgentId = ref('agent-6')
const detailVisible = ref(false)
const selectedAgent = ref(null)

// L5 流式思考打字机与成果交付响应式变量
const thinkingLogs = ref([])
const isThinkingExpanded = ref(true)
const streamTotalLatencyMs = ref(0)
const thinkingBodyRef = ref(null)
const deliveryResult = ref(null)
const traceAuditData = ref(null)
const traceDialogVisible = ref(false)

const probeVisible = ref(false)
const probeLoading = ref(false)
const probeSubmitting = ref(false)
const probeQuestions = ref([])
const probeAnswers = ref({})

const evalsVisible = ref(false)
const evalMetrics = ref({
  dagValidityRate: 0.0,
  intentAlignmentScore: 0.0,
  faithfulnessScore: 0.0,
  criticPassRate: 0.0,
  averageLatencyMs: 0.0,
  overallHealthGrade: '待采样监控',
  totalPipelinesRun: 0,
  latencyBreakdownMs: {},
  qualityHighlights: [
    '系统处于实时就绪状态，点击「智能体重新规划」触发推演采样'
  ]
})

const userProfileSummary = ref({
  disciplineIndex: '92.5%',
  skillVectorDim: '50',
  skillGaps: '高并发性能调优、分布式中间件底层、微服务治理',
  recommendedFocus: '重点推荐具备实战调优与架构设计的进阶课程'
})

const agentSteps = ref([
  {
    id: 'agent-1',
    name: '学情诊断 Agent',
    subtitle: '画像建模与短板定位',
    icon: '👤',
    metric: '50 维掌握度',
    fullRole: 'UserProfileAgent (学情特征与能力建模智能体)',
    description: '深入分析学员历史学习时长、完课率、自律指数及技能标签，映射至 50 维 IT 技术掌握度空间，精准定位知识断层与技能短板。',
    coreMechanism: '基于标准化 50 维 IT 密集向量空间投影 + 遗忘曲线加权计算 + 技能掌握度余弦相似度。',
    inputContext: '学员历史学习时长: 48.5h | 完课率: 88.2% | 活跃技能: [Java, SpringBoot, MySQL, Vue3]',
    outputDecision: '定位目标角色: Java全栈架构师 | 挖掘技能短板: [高并发实战, 分布式缓存, 安全防御] | 建议难度: 中高级进阶'
  },
  {
    id: 'agent-2',
    name: '智能匹配 Agent',
    subtitle: '算法 SPI 多路召回',
    icon: '⚡',
    metric: '多路混合重排',
    fullRole: 'RecommendationAgent (多路召回与重排推荐智能体)',
    description: '通过统一 SPI 接口对接用户自研独立 Python 深度模型服务，支持毫秒级平滑降级至本地 50 维向量混合召回引擎，并执行同类打散防刷屏。',
    coreMechanism: 'IRecommendAlgorithmEngine SPI ➔ RemotePythonAlgorithmEngine (HTTP POST) ➔ 类别离散打散与多样性重排。',
    inputContext: '候选课程全集: 320 门全 IT 课程 | 用户技术向量 (50-dim) | 排除已修课程 ID 集合',
    outputDecision: '初筛召回 TOP 20 优质候选课程，执行分类配额打散（每个分类至多保留 2 门），输出最终推荐候选池。'
  },
  {
    id: 'agent-3',
    name: '认知解构 Agent',
    subtitle: '布鲁姆分级与实战深度',
    icon: '📚',
    metric: 'Bloom 认知分级',
    fullRole: 'CourseAnalysisAgent (大纲特征与认知图谱解构智能体)',
    description: '引入国际布鲁姆认知层级 (Bloom Taxonomy) 深度解构 1,820 节大纲，提炼先修依赖、核心攻坚点与工程实战权重，识别工业级 Capstone 项目。',
    coreMechanism: '布鲁姆六级认知模型映射 (识记/理解/应用/剖析/调优/创新) + 实战篇章密度 + 先修技能倒排索引。',
    inputContext: '课程大纲目录、课时分布、课程详情简介、讲师配置与难度等级。',
    outputDecision: '输出布鲁姆认知分级 (工程应用级/架构调优级)、先修依赖链、实战代码占比 (71%~85%) 及 Capstone 项目标注。'
  },
  {
    id: 'agent-4',
    name: '路径规划 Agent',
    subtitle: 'DAG 拓扑阶段编排',
    icon: '🗺️',
    metric: '4 阶段科学进阶',
    fullRole: 'PathPlanningAgent (学习进阶路径拓扑规划智能体)',
    description: '依据先修依赖图构建有向无环图 (DAG)，进行拓扑排序，按【基础夯实 ➔ 核心进阶 ➔ 架构实战 ➔ 综合突破】划分 4 阶段职业成长路径。',
    coreMechanism: 'DAG (Directed Acyclic Graph) 拓扑排序算法 + 学时容量约束 (阶段容量 30~50h)。',
    inputContext: '经过 CourseAnalysisAgent 标注先修依赖的课程候选集 + 行业职级标准。',
    outputDecision: '生成完整 4 阶段 DAG 学习路径拓扑树，总学时 580h，涵盖 12 门递进专业课。'
  },
  {
    id: 'agent-5',
    name: '审判反思 Agent',
    subtitle: '拓扑/平滑/均衡审计',
    icon: '⚖️',
    metric: '量化审计闭环',
    fullRole: 'PathCriticAgent (拓扑合规度与认知平滑度量化审判智能体)',
    description: '对路径规划结果执行严格拓扑无倒置验证与认知悬崖排查，综合评分低于 80 分时触发单次受控自省回路 (One-Pass Reflection Loop) 修正排布。',
    coreMechanism: 'Kahn DAG 拓扑验证 + 布鲁姆认知难度梯度方差评估 + 阶段课时容量方差审判。',
    inputContext: '学习路径拓扑树、课程先修依赖链、布鲁姆难度标注 (1~3)、阶段课程列表。',
    outputDecision: '拓扑合规度: 100% | 认知平滑度: 96% | 阶段均衡度: 94% | 综合等级: 卓越(A+) | 质检通过'
  },
  {
    id: 'agent-6',
    name: '专属导学 Agent',
    subtitle: 'RAG 可解释性推理',
    icon: '💡',
    metric: '智能认知推理引擎',
    fullRole: 'ExplanationGenerationAgent (可解释性 AI 理由生成智能体)',
    description: '结合 RAG 检索的职级胜任力标准切片，调用教育专属大语言模型为每一门课生成 45 字极具逻辑与温情的可解释性推荐理由。',
    coreMechanism: 'RAG 检索增强 + 领域知识图谱 + 毫秒级智能推理引擎 + 本地规则双模熔断兜底。',
    inputContext: '学员画像上下文 + 课程实战亮点 + 行业岗位胜任力标准切片。',
    outputDecision: '产出具有 Explainable AI 属性的推荐卡片，阐明推荐原因与学后收益，彻底消除算法黑盒感。'
  }
])

const showAgentDetail = (agent) => {
  selectedAgent.value = agent
  detailVisible.value = true
}

const handleRoleChange = (val) => {
  if (val === '大语言模型应用工程师') {
    userProfileSummary.value.skillGaps = 'LangChain、Prompt调优、LoRA微调、向量数据库'
  } else if (val === '大数据开发工程师') {
    userProfileSummary.value.skillGaps = 'Spark Streaming、Flink实时计算、HBase/ClickHouse'
  } else if (val === 'Go云原生架构师') {
    userProfileSummary.value.skillGaps = 'K8s 容器编排、Go 并发模型、gRPC 微服务'
  } else if (val === '前端技术专家') {
    userProfileSummary.value.skillGaps = 'Vue3 源码内核、WASM 计算、微前端架构'
  } else {
    userProfileSummary.value.skillGaps = '高并发性能调优、分布式中间件底层、微服务治理'
  }
  // 岗位切换后自适应触发流式重新规划
  triggerRecalculate()
}

const goCourseDetail = (courseId) => {
  if (courseId) {
    router.push(`/details?id=${courseId}`)
  }
}

const scrollToCourses = () => {
  const el = document.querySelector('.personalized-section')
  if (el) {
    el.scrollIntoView({ behavior: 'smooth', block: 'start' })
    el.classList.add('highlight-pulse')
    setTimeout(() => {
      el.classList.remove('highlight-pulse')
    }, 2500)
  }
}

const triggerRecalculate = async () => {
  if (streamAbortController) {
    try { streamAbortController.abort() } catch (e) {}
    streamAbortController = null
  }
  streamAbortController = new AbortController()
  if (isRecalculating.value) return
  if (!isExpanded.value) {
    isExpanded.value = true
  }
  isRecalculating.value = true
  streamTotalLatencyMs.value = 0
  isThinkingExpanded.value = true

  const now = new Date()
  const timeStr = `${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}:${String(now.getSeconds()).padStart(2, '0')}`

  // 即刻初始化第一条启动心流，给用户即时视觉反馈
  thinkingLogs.value = [{
    eventType: 'PROBE_CHECK',
    agentName: 'Orchestrator',
    thoughtChunk: `已启动面向【${selectedRole.value}】的多智能体流式协同推演网络...`,
    latencyMs: 0,
    timeStr
  }]

  const startTime = Date.now()

  try {
    await fetchReasoningStream({
      targetRole: selectedRole.value,
      query: customQuery.value,
      signal: streamAbortController ? streamAbortController.signal : undefined,
      onEvent: (event) => {
        const curTime = new Date()
        const curTimeStr = `${String(curTime.getHours()).padStart(2, '0')}:${String(curTime.getMinutes()).padStart(2, '0')}:${String(curTime.getSeconds()).padStart(2, '0')}`

        if (event.eventType === 'TOKEN_DELTA') {
          const lastLog = thinkingLogs.value[thinkingLogs.value.length - 1]
          if (lastLog && lastLog.eventType === 'TOKEN_DELTA') {
            lastLog.thoughtChunk += (event.thoughtChunk || '')
          } else {
            thinkingLogs.value.push({
              eventType: 'TOKEN_DELTA',
              agentName: 'Spring AI 流式总结',
              thoughtChunk: event.thoughtChunk || '',
              latencyMs: 0,
              timeStr: curTimeStr
            })
          }
          nextTick(() => {
            if (thinkingBodyRef.value) {
              thinkingBodyRef.value.scrollTop = thinkingBodyRef.value.scrollHeight
            }
          })
          return
        }

        thinkingLogs.value.push({
          eventType: event.eventType,
          agentName: event.agentName || '智能体集群',
          thoughtChunk: event.thoughtChunk,
          latencyMs: event.latencyMs,
          timeStr: curTimeStr
        })

        // 智能体链路高亮步进
        if (event.eventType === 'PROBE_CHECK' || event.eventType === 'PROFILE_BUILT') {
          activeAgentId.value = 'agent-1'
          currentStepIdx.value = 0
        } else if (event.eventType === 'CANDIDATES_RECALLED') {
          activeAgentId.value = 'agent-2'
          currentStepIdx.value = 1
        } else if (event.eventType === 'COURSE_ANALYSIS') {
          activeAgentId.value = 'agent-3'
          currentStepIdx.value = 2
        } else if (event.eventType === 'PATH_PLANNED') {
          activeAgentId.value = 'agent-4'
          currentStepIdx.value = 3
        } else if (event.eventType === 'CRITIC_AUDIT' || event.eventType === 'REFLECTION_DIRECTIVE') {
          activeAgentId.value = 'agent-5'
          currentStepIdx.value = 4
        } else if (event.eventType === 'FINAL_RESULT') {
          activeAgentId.value = 'agent-6'
          currentStepIdx.value = 5
          if (event.dataPayload) {
            deliveryResult.value = event.dataPayload
            if (event.dataPayload.traceAudit) {
              traceAuditData.value = event.dataPayload.traceAudit
            }
          }
          emit('recalculate', selectedRole.value, event.dataPayload)
        } else if (event.eventType === 'STREAM_DONE') {
          streamTotalLatencyMs.value = event.latencyMs || (Date.now() - startTime)
        }

        nextTick(() => {
          if (thinkingBodyRef.value) {
            thinkingBodyRef.value.scrollTop = thinkingBodyRef.value.scrollHeight
          }
        })
      },
      onError: (err) => {
        console.warn('SSE 流式推演受阻，降级至传统异步模式:', err)
        if (event.eventType === 'TOKEN_DELTA') {
          const lastLog = thinkingLogs.value[thinkingLogs.value.length - 1]
          if (lastLog && lastLog.eventType === 'TOKEN_DELTA') {
            lastLog.thoughtChunk += (event.thoughtChunk || '')
          } else {
            thinkingLogs.value.push({
              eventType: 'TOKEN_DELTA',
              agentName: 'Spring AI 流式总结',
              thoughtChunk: event.thoughtChunk || '',
              latencyMs: 0,
              timeStr: curTimeStr
            })
          }
          nextTick(() => {
            if (thinkingBodyRef.value) {
              thinkingBodyRef.value.scrollTop = thinkingBodyRef.value.scrollHeight
            }
          })
          return
        }

        thinkingLogs.value.push({
          eventType: 'STREAM_ERROR',
          agentName: 'Orchestrator',
          thoughtChunk: `流式连接异常 (${err.message || '网络连接失败'})，已自动降级至本地规划模式`,
          latencyMs: 0,
          timeStr: `${String(new Date().getHours()).padStart(2, '0')}:${String(new Date().getMinutes()).padStart(2, '0')}:${String(new Date().getSeconds()).padStart(2, '0')}`
        })
        emit('recalculate', selectedRole.value)
        isRecalculating.value = false
        currentStepIdx.value = -1
      },
      onDone: () => {
        isRecalculating.value = false
        currentStepIdx.value = -1
        fetchEvalMetrics()
      }
    })
  } catch (err) {
    console.error('触发流式推演异常:', err)
    emit('recalculate', selectedRole.value)
    isRecalculating.value = false
    currentStepIdx.value = -1
  }
}

const openProbeModal = async () => {
  probeVisible.value = true
  probeLoading.value = true
  try {
    const res = await getActiveProbingQuestions()
    if (res && res.data && res.data.length > 0) {
      probeQuestions.value = res.data
      probeQuestions.value.forEach(q => {
        if (!probeAnswers.value[q.questionId] && q.options && q.options.length > 0) {
          probeAnswers.value[q.questionId] = q.options[0].key
        }
      })
    }
  } catch (err) {
    console.warn('获取主动探针异常:', err)
  } finally {
    probeLoading.value = false
  }
}

const submitProbe = async () => {
  probeSubmitting.value = true
  try {
    const res = await submitActiveProbingAnswers(probeAnswers.value)
    ElMessage.success('学情探针校准成功，已为您自适应重排推荐！')
    probeVisible.value = false
    emit('calibrated', res.data)
    fetchEvalMetrics()
  } catch (err) {
    ElMessage.error('探针提交失败，请稍后重试')
  } finally {
    probeSubmitting.value = false
  }
}

const openEvalsModal = () => {
  evalsVisible.value = true
  fetchEvalMetrics()
}

const fetchEvalMetrics = async () => {
  try {
    const res = await getAgentEvaluationMetrics()
    if (res && res.data) {
      evalMetrics.value = res.data
    }
  } catch (e) {}
}

onMounted(() => {
  fetchEvalMetrics()
  fetchMarketRadar(selectedRole.value)
  // 检测 URL query 是否由外部（如 AI 客服多智能体导学卡片）联动带入 targetRole
  const targetRoleQuery = route?.query?.targetRole
  if (targetRoleQuery && typeof targetRoleQuery === 'string') {
    isExpanded.value = true
    const roleStr = targetRoleQuery.trim()
    if (roleStr) {
      if (roleStr.includes('大模型') || roleStr.includes('LLM') || roleStr.includes('大语言模型')) {
        selectedRole.value = '大语言模型应用工程师'
      } else if (roleStr.includes('大数据')) {
        selectedRole.value = '大数据开发工程师'
      } else if (roleStr.includes('Go') || roleStr.includes('云原生')) {
        selectedRole.value = 'Go云原生架构师'
      } else if (roleStr.includes('前端')) {
        selectedRole.value = '前端技术专家'
      } else if (roleStr.includes('Java')) {
        selectedRole.value = 'Java全栈架构师'
      } else {
        selectedRole.value = roleStr
      }
      handleRoleChange(selectedRole.value)
      nextTick(() => {
        const hudEl = document.querySelector('.agent-hud-container')
        if (hudEl) {
          hudEl.scrollIntoView({ behavior: 'smooth', block: 'center' })
        }
      })
    }
  }
})

onBeforeUnmount(() => {
  if (streamAbortController) {
    try { streamAbortController.abort() } catch (e) {}
    streamAbortController = null
  }
})

</script>

<style scoped lang="scss">
.agent-hud-wrapper {
  margin-bottom: 0;
  transition: all 0.3s cubic-bezier(0.4, 0, 0.2, 1);
}

/* 1. 折叠态：极简胶囊呼吸条 (高度约 54px，首屏清爽) */
.hud-collapsed-bar {
  background: linear-gradient(135deg, #FFFFFF 0%, var(--sky-2) 100%);
  border: 1px solid var(--line);
  border-radius: 12px;
  padding: 10px 20px;
  box-shadow: 0 2px 12px -2px rgba(37, 99, 235, 0.08);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  cursor: pointer;
  transition: all 0.25s cubic-bezier(0.4, 0, 0.2, 1);

  &:hover {
    border-color: var(--azure);
    box-shadow: 0 4px 18px -2px rgba(37, 99, 235, 0.16);
    transform: translateY(-1px);

    .expand-btn {
      background: var(--blue-deep);
      box-shadow: 0 2px 8px rgba(37, 99, 235, 0.25);
    }
  }

  .collapsed-left {
    display: flex;
    align-items: center;
    gap: 12px;
    flex-wrap: wrap;

    .hud-badge {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      background: var(--sky-2);
      border: 1px solid var(--line);
      color: var(--azure);
      padding: 3px 10px;
      border-radius: 20px;
      font-size: 12px;
      font-weight: 600;

      .pulse-dot {
        width: 6px;
        height: 6px;
        background: var(--green);
        border-radius: 50%;
        box-shadow: 0 0 6px var(--green);
        animation: pulse 2s infinite;
      }
    }

    .collapsed-title-group {
      display: flex;
      align-items: center;
      gap: 10px;
      flex-wrap: wrap;

      .collapsed-title {
        font-size: 14px;
        font-weight: 700;
        color: #0E1F3D;
      }

      .role-tag {
        font-weight: 600;
        border-radius: 6px;
      }

      .eval-pill {
        font-size: 12px;
        color: var(--green);
        background: var(--green-bg);
        border: 1px solid rgba(31, 184, 119, 0.4);
        padding: 2px 8px;
        border-radius: 12px;
        font-weight: 500;
      }
    }
  }

  .collapsed-right {
    display: flex;
    align-items: center;
    gap: 8px;
    flex-shrink: 0;

    .mini-action-btn {
      font-size: 12px;
      transition: all 0.2s ease;
    }

    .expand-btn {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      padding: 6px 14px;
      font-weight: 600;

      .expand-arrow {
        font-size: 13px;
        transition: transform 0.2s ease;
      }
    }
  }
}

.agent-hud-container {
  background: #FFFFFF;
  border-radius: 16px;
  padding: 22px 26px;
  border: 1px solid var(--line);
  box-shadow: 0 4px 20px -4px rgba(15, 23, 42, 0.05);
  margin-bottom: 0;
  position: relative;
  overflow: hidden;
  transition: all 0.3s ease;

  &::before {
    content: '';
    position: absolute;
    top: 0;
    right: 0;
    width: 280px;
    height: 100%;
    background: radial-gradient(circle at top right, rgba(37, 99, 235, 0.04) 0%, transparent 70%);
    pointer-events: none;
  }
}

.hud-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 18px;
  flex-wrap: wrap;
  gap: 12px;

  .hud-title-area {
    display: flex;
    align-items: center;
    gap: 12px;
  }

  .hud-badge {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    background: var(--sky-2);
    border: 1px solid var(--line);
    color: var(--azure);
    padding: 3px 10px;
    border-radius: 20px;
    font-size: 12px;
    font-weight: 600;

    .pulse-dot {
      width: 6px;
      height: 6px;
      background: var(--green);
      border-radius: 50%;
      box-shadow: 0 0 6px var(--green);
      animation: pulse 2s infinite;
    }
  }

  .hud-title {
    margin: 0;
    font-size: 17px;
    font-weight: 700;
    color: #0E1F3D;
    letter-spacing: 0.2px;
  }
}

.hud-actions {
  display: flex;
  align-items: center;
  gap: 10px;

  .role-selector-wrap {
    display: flex;
    align-items: center;
    gap: 8px;

    .role-label {
      font-size: 13px;
      color: #64748B;
      font-weight: 500;
    }

    .role-select {
      width: 175px;
    }
  }

  .recalc-btn {
    border-radius: 8px;
    font-weight: 500;
    padding: 8px 14px;
    height: 32px;
  }

  .probe-btn {
    border-radius: 8px;
    height: 32px;
    font-size: 12px;
  }

  .collapse-btn {
    border-radius: 8px;
    height: 32px;
    font-size: 12px;
    color: #64748B;
    background: var(--sky-2);
    border: 1px solid var(--line-2);

    &:hover {
      color: #0E1F3D;
      background: var(--line);
      border-color: #94A3B8;
    }
  }
}

/* 6 大 Agent 流水线链路 */
.agent-pipeline-track {
  display: grid;
  grid-template-columns: repeat(6, 1fr);
  gap: 10px;
  margin-bottom: 16px;
  position: relative;

  .agent-node {
    background: var(--sky);
    border: 1px solid var(--line);
    border-radius: 12px;
    padding: 12px 10px;
    display: flex;
    flex-direction: column;
    align-items: center;
    text-align: center;
    position: relative;
    cursor: pointer;
    transition: all 0.25s cubic-bezier(0.4, 0, 0.2, 1);

    &:hover {
      border-color: var(--azure);
      background: var(--sky-2);
      transform: translateY(-2px);
      box-shadow: 0 4px 12px rgba(59, 130, 246, 0.12);
    }

    &.active {
      border-color: var(--azure);
      background: var(--sky-2);
      box-shadow: 0 0 0 2px rgba(37, 99, 235, 0.2);
    }

    &.critic {
      border-left: 3px solid #8B5CF6;
    }

    &.processing {
      border-color: var(--green);
      background: var(--green-bg);
      animation: glow 1.2s infinite alternate;
    }

    .node-icon-box {
      display: flex;
      flex-direction: column;
      align-items: center;
      margin-bottom: 6px;

      .node-icon {
        font-size: 20px;
        margin-bottom: 2px;
      }

      .step-num {
        font-size: 10px;
        font-weight: 700;
        color: #94A3B8;
        letter-spacing: 0.5px;
      }
    }

    .node-content {
      width: 100%;

      .node-name {
        font-size: 13px;
        font-weight: 700;
        color: #13294F;
        margin-bottom: 2px;
        white-space: nowrap;
        overflow: hidden;
        text-overflow: ellipsis;
      }

      .node-role {
        font-size: 11px;
        color: #64748B;
        margin-bottom: 4px;
        white-space: nowrap;
        overflow: hidden;
        text-overflow: ellipsis;
      }

      .node-metric {
        display: inline-block;
        font-size: 10px;
        font-weight: 600;
        color: var(--azure);
        background: var(--sky-3);
        padding: 1px 6px;
        border-radius: 10px;
      }
    }

    .connector {
      position: absolute;
      right: -10px;
      top: 50%;
      transform: translateY(-50%);
      z-index: 2;
      color: var(--line-2);
      font-size: 13px;
      font-weight: 700;
      pointer-events: none;
    }
  }
}

/* DeepSeek 风格：流式思考折叠卡片 (纯白极简风) */
.thinking-stream-card {
  background: #ffffff;
  border: 1px solid var(--line);
  border-radius: 12px;
  margin-bottom: 16px;
  overflow: hidden;
  box-shadow: var(--shadow);
  transition: all 0.3s ease;

  &.active {
    border-color: var(--azure);
    box-shadow: 0 0 16px rgba(37, 99, 235, 0.15);
  }

  .thinking-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
    padding: 10px 16px;
    background: var(--sky-2);
    border-bottom: 1px solid var(--line);
    cursor: pointer;
    user-select: none;
    transition: background 0.2s;

    &:hover {
      background: var(--sky-3);
    }

    .thinking-title-box {
      display: flex;
      align-items: center;
      gap: 10px;
      font-size: 13px;
      color: var(--ink);

      .thinking-indicator {
        width: 8px;
        height: 8px;
        border-radius: 50%;
        background: var(--green);

        &.pulsating {
          background: var(--azure);
          box-shadow: 0 0 8px var(--azure);
          animation: pulse 1.2s infinite;
        }
      }

      .thinking-title-text {
        font-weight: 600;
        letter-spacing: 0.3px;
        color: var(--ink);
      }

      .thinking-count {
        font-size: 11px;
        color: var(--slate-2);
      }

      .thinking-latency {
        font-size: 11px;
        font-weight: 600;
        color: #059669;
        background: #ecfdf5;
        padding: 2px 8px;
        border-radius: 6px;
        border: 1px solid #a7f3d0;
      }
    }

    .thinking-action {
      display: flex;
      align-items: center;
      gap: 6px;
      font-size: 12px;
      color: var(--slate-2);

      .toggle-arrow {
        font-size: 10px;
        transition: transform 0.25s ease;
      }
    }
  }

  .thinking-body {
    max-height: 240px;
    overflow-y: auto;
    padding: 14px 18px;
    background: #ffffff;
    color: var(--slate);
    font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
    font-size: 12px;
    line-height: 1.6;

    &::-webkit-scrollbar {
      width: 5px;
    }
    &::-webkit-scrollbar-thumb {
      background: var(--line-2);
      border-radius: 3px;
    }

    .thinking-empty {
      color: var(--slate-2);
      font-style: italic;
      padding: 8px 0;
    }

    .thinking-logs-list {
      display: flex;
      flex-direction: column;
      gap: 10px;

      .log-entry {
        display: flex;
        flex-direction: column;
        gap: 3px;
        padding-left: 10px;
        border-left: 2px solid var(--line);
        transition: all 0.2s;

        &:hover {
          border-left-color: var(--azure);
          background: var(--sky-2);
        }

        .log-meta {
          display: flex;
          align-items: center;
          gap: 8px;
          font-size: 11px;

          .log-time {
            color: var(--slate-2);
          }

          .log-agent-badge {
            background: #eff6ff;
            color: #1d4ed8;
            border: 1px solid #bfdbfe;
            padding: 1px 6px;
            border-radius: 4px;
            font-weight: 600;
          }

          .log-intent-badge {
            background: #ecfdf5;
            color: #059669;
            border: 1px solid #a7f3d0;
            padding: 1px 6px;
            border-radius: 4px;
          }
        }

        .log-content {
          color: var(--ink);
          word-break: break-all;
        }
      }
    }
  }
}

/* 智能体推演交付成果面板 */
.delivery-result-showcase {
  background: linear-gradient(135deg, var(--sky) 0%, var(--sky-2) 100%);
  border: 1px solid var(--line);
  border-radius: 14px;
  padding: 16px 20px;
  margin-bottom: 18px;
  box-shadow: 0 4px 20px -4px rgba(37, 99, 235, 0.1);
  animation: fadeInDown 0.4s ease-out;

  .delivery-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
    flex-wrap: wrap;
    gap: 12px;
    padding-bottom: 12px;
    border-bottom: 1px solid rgba(191, 219, 254, 0.6);
    margin-bottom: 14px;

    .delivery-badge-group {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: 8px;

      .delivery-status-badge {
        display: inline-flex;
        align-items: center;
        gap: 6px;
        background: var(--green);
        color: #FFFFFF;
        font-size: 13px;
        font-weight: 700;
        padding: 4px 12px;
        border-radius: 20px;
        box-shadow: 0 2px 6px rgba(16, 185, 129, 0.25);
      }

      .delivery-critic-badge {
        display: inline-flex;
        align-items: center;
        background: #EEF2FF;
        border: 1px solid #C7D2FE;
        color: #4F46E5;
        font-size: 12px;
        font-weight: 600;
        padding: 3px 10px;
        border-radius: 16px;
      }

      .delivery-meta-badge {
        font-size: 12px;
        color: #64748B;
        font-weight: 500;
      }
    }

    .delivery-actions {
      display: flex;
      align-items: center;
      gap: 10px;

      .action-btn {
        border-radius: 8px;
        font-weight: 600;
      }
    }
  }

  .delivery-content-grid {
    display: grid;
    grid-template-columns: 1fr;
    gap: 12px;

    .delivery-stage-box {
      background: #FFFFFF;
      border: 1px solid var(--line);
      border-radius: 10px;
      padding: 12px 16px;

      .box-title {
        display: flex;
        align-items: center;
        gap: 6px;
        font-size: 13px;
        font-weight: 700;
        color: #13294F;
        margin-bottom: 10px;

        .box-subtitle {
          font-size: 11px;
          font-weight: normal;
          color: #94A3B8;
          margin-left: 6px;
        }
      }

      .stage-stepper {
        display: flex;
        align-items: center;
        gap: 8px;
        overflow-x: auto;
        padding-bottom: 4px;

        .stage-chip {
          flex: 1;
          min-width: 140px;
          background: var(--sky);
          border: 1px solid var(--line);
          border-radius: 8px;
          padding: 8px 12px;
          cursor: pointer;
          position: relative;
          transition: all 0.2s ease;

          &:hover {
            border-color: var(--azure);
            background: var(--sky-2);
            transform: translateY(-2px);
          }

          .chip-index {
            font-size: 10px;
            font-weight: 700;
            color: var(--azure);
            letter-spacing: 0.5px;
          }

          .chip-name {
            font-size: 13px;
            font-weight: 700;
            color: #0E1F3D;
            margin: 2px 0;
          }

          .chip-stat {
            font-size: 11px;
            color: #64748B;
          }

          .chip-arrow {
            position: absolute;
            right: -10px;
            top: 50%;
            transform: translateY(-50%);
            color: var(--line-2);
            font-weight: bold;
            pointer-events: none;
          }
        }
      }
    }

    .delivery-courses-box {
      background: #FFFFFF;
      border: 1px solid var(--line);
      border-radius: 10px;
      padding: 12px 16px;

      .box-title {
        display: flex;
        align-items: center;
        gap: 6px;
        font-size: 13px;
        font-weight: 700;
        color: #13294F;
        margin-bottom: 10px;
      }

      .rec-mini-cards {
        display: grid;
        grid-template-columns: repeat(4, 1fr);
        gap: 10px;

        @media (max-width: 1024px) {
          grid-template-columns: repeat(2, 1fr);
        }

        .rec-mini-card {
          background: var(--sky);
          border: 1px solid var(--line);
          border-radius: 8px;
          padding: 10px;
          cursor: pointer;
          transition: all 0.2s ease;
          display: flex;
          flex-direction: column;
          justify-content: space-between;

          &:hover {
            border-color: var(--azure);
            box-shadow: 0 4px 12px rgba(37, 99, 235, 0.08);
            transform: translateY(-2px);
          }

          .mini-card-head {
            display: flex;
            justify-content: space-between;
            align-items: flex-start;
            gap: 6px;
            margin-bottom: 6px;

            .mini-title {
              font-size: 12px;
              font-weight: 700;
              color: #0E1F3D;
              line-height: 1.4;
              display: -webkit-box;
              -webkit-line-clamp: 2;
              -webkit-box-orient: vertical;
              overflow: hidden;
            }

            .mini-score {
              font-size: 10px;
              font-weight: 700;
              color: var(--green);
              background: var(--green-bg);
              padding: 1px 4px;
              border-radius: 4px;
              white-space: nowrap;
            }
          }

          .mini-tags {
            display: flex;
            align-items: center;
            gap: 4px;
            margin-bottom: 6px;
            flex-wrap: wrap;

            .mini-tag {
              font-size: 10px;
              padding: 1px 6px;
              border-radius: 4px;
              font-weight: 500;

              &.bloom {
                background: #EEF2FF;
                color: #4F46E5;
              }

              &.capstone {
                background: #FEF3C7;
                color: #B45309;
                font-weight: 600;
              }
            }
          }

          .mini-reason {
            font-size: 11px;
            color: #64748B;
            line-height: 1.4;
            display: -webkit-box;
            -webkit-line-clamp: 2;
            -webkit-box-orient: vertical;
            overflow: hidden;
          }
        }
      }
    }
  }
}

@keyframes fadeInDown {
  from {
    opacity: 0;
    transform: translateY(-10px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

/* 学情快照卡片 */
.portrait-summary-strip {
  background: var(--sky);
  border-radius: 10px;
  border: 1px dashed var(--line-2);
  display: flex;
  align-items: center;
  padding: 8px 14px;
  gap: 16px;
  font-size: 12px;
  flex-wrap: wrap;
  margin-bottom: 12px;

  .strip-item {
    display: flex;
    align-items: center;
    gap: 6px;

    .strip-icon { font-size: 13px; }
    .strip-label { color: #64748B; font-weight: 600; }
    .strip-val { color: #1E3A6E; }

    &.highlight .strip-val {
      color: #0F766E;
      background: #CCFBF1;
      padding: 1px 6px;
      border-radius: 4px;
      font-weight: 600;
    }
  }

  .strip-tip {
    margin-left: auto;
    color: #94A3B8;
    font-size: 11px;
  }
}

/* 自动化质检度量条 */
.evals-metrics-bar {
  background: #F0FDF4;
  border: 1px solid #BBF7D0;
  border-radius: 10px;
  padding: 8px 14px;
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;

  .evals-title {
    display: flex;
    align-items: center;
    gap: 4px;
    font-size: 12px;
    font-weight: 700;
    color: #166534;
  }

  .evals-tags {
    display: flex;
    align-items: center;
    gap: 8px;
    flex-wrap: wrap;

    .eval-tag {
      font-size: 11px;
      color: #374151;
      background: #FFFFFF;
      border: 1px solid #E5E7EB;
      padding: 2px 8px;
      border-radius: 12px;
      display: inline-flex;
      align-items: center;
      gap: 5px;

      .dot {
        width: 6px;
        height: 6px;
        border-radius: 50%;
        &.success { background: var(--green); }
        &.highlight { background: #8B5CF6; }
        &.neutral { background: #6B7280; }
      }

      &.highlight {
        color: #6D28D9;
        background: #F5F3FF;
        border-color: #DDD6FE;
        font-weight: 600;
      }
    }
  }

  .evals-action {
    margin-left: auto;
  }
}

/* 详情透视弹窗 */
.agent-dialog-body {
  .dialog-banner {
    background: var(--sky-2);
    border: 1px solid var(--line);
    border-radius: 8px;
    padding: 14px 16px;
    margin-bottom: 16px;

    .banner-role {
      font-size: 14px;
      font-weight: 700;
      color: #1E40AF;
      margin-bottom: 4px;
    }

    .banner-desc {
      font-size: 12px;
      color: #475569;
      line-height: 1.6;
    }
  }

  .dialog-section {
    margin-bottom: 14px;

    .section-label {
      margin: 0 0 6px 0;
      font-size: 13px;
      color: #0E1F3D;
      font-weight: 600;
    }

    .section-text {
      margin: 0;
      font-size: 12px;
      color: #475569;
      line-height: 1.5;
    }

    .code-box {
      background: var(--sky);
      color: #13294F;
      border: 1px solid var(--line);
      border-radius: 6px;
      padding: 10px 12px;
      font-family: 'Fira Code', monospace, Consolas;
      font-size: 12px;
      line-height: 1.5;
      white-space: pre-wrap;
      word-break: break-all;

      &.output {
        background: #F0FDF4;
        border-color: #BBF7D0;
        color: #166534;
      }
    }
  }
}

/* 探针问卷弹窗 */
.probe-dialog-body {
  .probe-tip {
    font-size: 13px;
    color: #475569;
    margin-bottom: 16px;
  }

  .probe-q-item {
    background: var(--sky);
    border: 1px solid var(--line);
    border-radius: 8px;
    padding: 14px;
    margin-bottom: 14px;

    .probe-q-title {
      font-size: 14px;
      font-weight: 700;
      color: #0E1F3D;
      margin-bottom: 4px;
    }

    .probe-q-desc {
      font-size: 12px;
      color: #64748B;
      margin-bottom: 12px;
    }

    .probe-options-group {
      display: flex;
      flex-direction: column;
      gap: 8px;
      width: 100%;

      .probe-option-card {
        margin: 0;
        padding: 8px 12px;
        background: #FFFFFF;
        border: 1px solid var(--line);
        border-radius: 6px;
        height: auto;
        display: flex;
        align-items: flex-start;

        .opt-label { font-size: 13px; font-weight: 600; color: #13294F; }
        .opt-desc { font-size: 11px; color: #64748B; margin-top: 2px; }
      }
    }
  }
}

/* 评测详报弹窗 */
.evals-dialog-body {
  .evals-kpi-grid {
    display: grid;
    grid-template-columns: repeat(3, 1fr);
    gap: 12px;
    margin-bottom: 20px;

    .kpi-card {
      background: var(--sky);
      border: 1px solid var(--line);
      border-radius: 8px;
      padding: 14px 12px;
      text-align: center;

      .kpi-val { font-size: 20px; font-weight: 700; margin-bottom: 4px; }
      .text-success { color: var(--green); }
      .text-primary { color: var(--azure); }
      .text-info { color: #0EA5E9; }
      .text-warning { color: #F59E0B; }

      .kpi-name { font-size: 12px; font-weight: 600; color: #13294F; margin-bottom: 2px; }
      .kpi-sub { font-size: 10px; color: #94A3B8; }
    }
  }

  .evals-section {
    margin-bottom: 18px;

    .section-title {
      font-size: 13px;
      font-weight: 700;
      color: #0E1F3D;
      margin-bottom: 10px;
    }

    .latency-list {
      background: var(--sky);
      border: 1px solid var(--line);
      border-radius: 8px;
      padding: 12px 14px;

      .latency-row {
        display: flex;
        align-items: center;
        gap: 12px;
        margin-bottom: 8px;
        font-size: 12px;

        &:last-child { margin-bottom: 0; }

        .stage-name { width: 170px; color: #475569; font-weight: 500; }
        .stage-bar-wrap {
          flex: 1;
          background: var(--line);
          height: 6px;
          border-radius: 3px;
          overflow: hidden;

          .stage-bar {
            height: 100%;
            background: var(--azure);
            border-radius: 3px;
          }
        }
        .stage-time { width: 60px; text-align: right; font-weight: 600; color: #13294F; }
      }
    }

    .highlights-list {
      margin: 0;
      padding-left: 20px;
      font-size: 12px;
      color: #475569;
      line-height: 1.8;
    }
  }
}

@keyframes pulse {
  0%, 100% { opacity: 1; transform: scale(1); }
  50% { opacity: 0.4; transform: scale(0.85); }
}

@keyframes glow {
  from { box-shadow: 0 0 4px var(--green); }
  to { box-shadow: 0 0 14px var(--green); }
}

@media (max-width: 1024px) {
  .agent-pipeline-track {
    grid-template-columns: repeat(3, 1fr);
  }
  .connector {
    display: none;
  }
}
@media (max-width: 768px) {
  .hud-collapsed-bar {
    flex-direction: column;
    align-items: flex-start;
    gap: 12px;
    padding: 12px 16px;

    .collapsed-right {
      width: 100%;
      justify-content: flex-end;
    }
  }
}
@media (max-width: 640px) {
  .agent-pipeline-track {
    grid-template-columns: repeat(2, 1fr);
  }
}

/* IAIC 直角科技光效与流光顶线 */
.agent-hud-container {
  position: relative;
  overflow: hidden;
  border: 1px solid var(--line) !important;
  box-shadow: var(--shadow-lg) !important;
  border-radius: 20px !important;

  .corner {
    position: absolute;
    width: 14px;
    height: 14px;
    border: 2px solid var(--cyan);
    opacity: 0.85;
    pointer-events: none;
    z-index: 10;

    &.c1 { top: 10px; left: 10px; border-right: none; border-bottom: none; }
    &.c2 { bottom: 10px; right: 10px; border-left: none; border-top: none; }
  }

  .hud-top-scan {
    position: absolute;
    top: 0; left: 0;
    height: 2px;
    width: 100%;
    background: linear-gradient(90deg, transparent, var(--azure), var(--cyan), transparent);
    opacity: 0.8;
  }
}

.recalc-btn {
  background: linear-gradient(90deg, #38b6ff, #2a8fff) !important;
  border-color: transparent !important;
  border-radius: 20px !important;
  color: #fff !important;
  box-shadow: 0 4px 14px rgba(42, 143, 255, 0.4) !important;
}

.hud-collapsed-bar {
  border-radius: 16px !important;
  border: 1px solid var(--line) !important;
  box-shadow: var(--shadow) !important;
  background: var(--card) !important;
}


/* 产业招聘雷达快照横幅 (纯白极简风) */
.hud-market-radar-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 18px;
  background: #ffffff;
  border: 1px solid var(--line);
  border-radius: 12px;
  padding: 12px 18px;
  margin: 14px 0 16px;
  color: var(--ink);
  box-shadow: var(--shadow);

  .radar-col {
    display: flex;
    flex-direction: column;
    gap: 4px;

    .metric-label {
      font-size: 11px;
      color: var(--slate-2);
      font-weight: 500;
      letter-spacing: 0.04em;
    }
  }

  .radar-title-col {
    min-width: 140px;
    border-right: 1px solid var(--line);
    padding-right: 16px;

    .radar-badge {
      display: inline-flex;
      align-items: center;
      gap: 5px;
      font-size: 10.5px;
      color: var(--azure);
      font-weight: 700;

      .live-dot {
        width: 6px;
        height: 6px;
        border-radius: 50%;
        background: var(--green);
        box-shadow: 0 0 6px var(--green);
        animation: pulse 1.5s infinite;
      }
    }

    .radar-role {
      font-size: 14px;
      font-weight: 700;
      color: var(--ink);
      margin-top: 2px;
    }
  }

  .radar-metric-col {
    .metric-val {
      font-size: 13.5px;
      font-weight: 700;
      display: flex;
      align-items: baseline;
      gap: 3px;

      &.text-cyan { color: var(--azure); }
      &.text-green { color: var(--green); }

      .num { font-size: 17px; font-family: var(--mono); }
      .unit { font-size: 11px; }
      .trend-chip {
        font-size: 10px;
        color: var(--azure);
        background: #eff6ff;
        border: 1px solid #bfdbfe;
        padding: 1px 6px;
        border-radius: 4px;
        margin-left: 4px;
      }
    }
  }

  .radar-skills-col {
    flex: 1;
    .skill-chips {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
      margin-top: 2px;

      .chip {
        font-size: 11px;
        font-family: var(--mono);
        color: var(--slate);
        background: var(--sky-2);
        border: 1px solid var(--line);
        padding: 2px 7px;
        border-radius: 4px;
      }
    }
  }

  .radar-bloom-col {
    min-width: 110px;
    text-align: right;
    align-items: flex-end;

    .bloom-badge {
      font-size: 11.5px;
      font-weight: 600;
      color: #fff;
      background: var(--azure);
      padding: 3px 9px;
      border-radius: 12px;
      margin-top: 2px;
      box-shadow: 0 2px 8px rgba(37, 99, 235, 0.25);
    }
  }
}

@media (max-width: 1024px) {
  .hud-market-radar-banner {
    flex-wrap: wrap;
    gap: 12px;
  }
}

@media (max-width: 768px) {
  .hud-collapsed-bar {
    flex-direction: column;
    align-items: flex-start !important;
    gap: 10px;
    padding: 12px !important;
  }
  .collapsed-title-group,
  .collapsed-right,
  .hud-header,
  .hud-actions,
  .evals-metrics-bar {
    flex-wrap: wrap !important;
    gap: 8px !important;
  }
  .agent-pipeline-track {
    grid-template-columns: repeat(2, 1fr) !important;
    display: grid !important;
    gap: 10px !important;
  }
  .trace-meta-grid {
    grid-template-columns: repeat(2, 1fr) !important;
  }
}

.mini-tag.evidence {
  background: #ecfdf5;
  color: #047857;
  border: 1px solid #a7f3d0;
}

.mini-evidence-line {
  margin-top: 4px;
  font-size: 11px;
  color: #475569;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 4px;
  padding: 2px 6px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.trace-audit-body {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.trace-meta-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 10px;
}

.trace-kpi {
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  padding: 10px 12px;
  display: flex;
  flex-direction: column;
  gap: 4px;

  .tk-label {
    font-size: 11.5px;
    color: #64748b;
  }
  .tk-val {
    font-size: 14px;
    font-weight: 700;
    color: #0f172a;
    &.mono { font-variant-numeric: tabular-nums; }
    &.text-blue { color: #2563eb; }
    &.text-green { color: #059669; }
  }
  .tk-badge.pass {
    display: inline-block;
    font-size: 11.5px;
    font-weight: 600;
    color: #047857;
    background: #ecfdf5;
    border: 1px solid #a7f3d0;
    border-radius: 999px;
    padding: 2px 8px;
    width: fit-content;
  }
}

.trace-hash-banner {
  display: flex;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  padding: 8px 12px;
  background: #f1f5f9;
  border-radius: 6px;
  font-size: 12px;
  color: #334155;
  code {
    font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
    color: #1d4ed8;
  }
}

.trace-stages-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.trace-stage-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 9px 12px;
  background: #ffffff;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  gap: 12px;

  .ts-left {
    display: flex;
    align-items: center;
    gap: 8px;
  }
  .ts-idx {
    font-size: 11px;
    font-weight: 700;
    color: #2563eb;
    background: #eff6ff;
    padding: 2px 6px;
    border-radius: 4px;
  }
  .ts-name {
    font-size: 12.5px;
    font-weight: 600;
    color: #0f172a;
    font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  }
  .ts-status {
    font-size: 11px;
    font-weight: 600;
    color: #047857;
    background: #ecfdf5;
    padding: 1px 6px;
    border-radius: 4px;
  }
  .ts-lat {
    font-size: 11.5px;
    color: #64748b;
    font-variant-numeric: tabular-nums;
  }
  .ts-hash {
    font-size: 11.5px;
    color: #475569;
    code {
      font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
      color: #0f172a;
    }
  }
}

.trace-final-hash {
  font-size: 11.5px;
  color: #475569;
  word-break: break-all;
  padding: 8px 10px;
  background: #f8fafc;
  border: 1px dashed #cbd5e1;
  border-radius: 6px;
  code {
    font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
    color: #0f172a;
  }
}

</style>
