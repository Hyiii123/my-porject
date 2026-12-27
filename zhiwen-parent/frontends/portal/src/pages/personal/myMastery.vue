<template>
  <div class="mastery-page">
    <!-- 顶部标题栏 -->
    <header class="page-head">
      <div>
        <div class="eyebrow">EBBINGHAUS SPACED REPETITION</div>
        <h1 class="title">掌握度档案与艾宾浩斯遗忘曲线</h1>
        <p class="subtitle">
          汇总你在「面试题」与「面试经验」中的全部标记状态、每次变更的精确历史时间，以及基于遗忘曲线计算的当前记忆保持率与复习建议。
        </p>
      </div>
      <div class="head-actions">
        <button type="button" class="ghost-btn" @click="router.push('/personal/main/mistakeBook')">错题与闪卡</button>
        <button type="button" class="ghost-btn" @click="router.push('/questionBank/index')">去刷面试题</button>
        <button type="button" class="ghost-btn" @click="router.push('/interviewExp/index')">去看面经</button>
        <button type="button" class="primary-btn" :disabled="loadingAll" @click="refreshAll">
          刷新分析
        </button>
      </div>
    </header>

    <!-- 四格 KPI -->
    <section class="kpi-grid">
      <div class="kpi-card">
        <span class="kpi-label">已标记条目</span>
        <strong class="kpi-val">{{ analytics.total }}</strong>
        <span class="kpi-sub">题库 {{ analytics.questionCount }} · 面经 {{ analytics.experienceCount }}</span>
      </div>
      <div class="kpi-card">
        <span class="kpi-label">掌握度分布</span>
        <div class="dist-row">
          <span class="dist mastered">掌 {{ analytics.masteredCount }}</span>
          <span class="dist familiar">熟 {{ analytics.familiarCount }}</span>
          <span class="dist unfamiliar">弱 {{ analytics.unfamiliarCount }}</span>
        </div>
        <span class="kpi-sub">历史变更累计 {{ analytics.totalHistoryLogs }} 条</span>
      </div>
      <div class="kpi-card">
        <span class="kpi-label">平均记忆保持率 R(t)</span>
        <strong class="kpi-val accent">{{ analytics.avgRetentionPct }}%</strong>
        <span class="kpi-sub">基于 R(t) = 100·e^(-t/S)</span>
      </div>
      <div class="kpi-card">
        <span class="kpi-label">今日建议复习</span>
        <strong class="kpi-val warn">{{ analytics.dueCount }}</strong>
        <span class="kpi-sub">低于 60% 或到达复习节点</span>
      </div>
    </section>

    <!-- 艾宾浩斯遗忘曲线 SVG + 薄弱考点 -->
    <section class="analytics-grid">
      <div class="panel curve-panel">
        <div class="panel-head">
          <div>
            <h2>艾宾浩斯遗忘曲线与真实分布</h2>
            <p class="panel-desc">曲线展示三档稳定度在 0~30 天内的理论遗忘趋势；圆点为你已标记条目的当前位置</p>
          </div>
          <div class="legend">
            <span><i class="lg mastered"></i>完全掌握</span>
            <span><i class="lg familiar"></i>比较熟悉</span>
            <span><i class="lg unfamiliar"></i>不熟悉</span>
          </div>
        </div>

        <div class="svg-wrap">
          <svg viewBox="0 0 760 280" class="ebbinghaus-svg" role="img" aria-label="艾宾浩斯遗忘曲线分析图">
            <!-- 网格线 -->
            <g class="grid-lines">
              <line v-for="yVal in [100, 80, 60, 40, 20, 0]" :key="'y' + yVal"
                :x1="PAD.left" :x2="W - PAD.right" :y1="yPos(yVal)" :y2="yPos(yVal)"
                :class="{ warning: yVal === 60 }"
              />
              <text v-for="yVal in [100, 80, 60, 40, 20, 0]" :key="'yl' + yVal"
                :x="PAD.left - 8" :y="yPos(yVal) + 4" text-anchor="end" class="axis-label">
                {{ yVal }}%
              </text>
            </g>

            <!-- 60% 复习警戒标签 -->
            <text :x="W - PAD.right - 4" :y="yPos(60) - 6" text-anchor="end" class="warn-label">
              60% 建议复习警戒线
            </text>

            <!-- 经典 1 / 2 / 4 / 7 / 15 / 30 天节点 -->
            <g class="checkpoints">
              <g v-for="day in CHECKPOINTS" :key="'cp' + day">
                <line :x1="xPos(day)" :x2="xPos(day)" :y1="PAD.top" :y2="H - PAD.bottom" class="cp-line" />
                <text :x="xPos(day)" :y="H - PAD.bottom + 18" text-anchor="middle" class="axis-label">
                  {{ day }}天
                </text>
              </g>
              <text :x="xPos(0)" :y="H - PAD.bottom + 18" text-anchor="middle" class="axis-label">0</text>
            </g>

            <!-- 三条理论遗忘曲线 -->
            <path :d="buildCurvePath(16.0)" class="curve mastered" fill="none" />
            <path :d="buildCurvePath(4.2)" class="curve familiar" fill="none" />
            <path :d="buildCurvePath(1.0)" class="curve unfamiliar" fill="none" />

            <!-- 用户真实标记散点 -->
            <g class="points">
              <circle
                v-for="(pt, idx) in analytics.plottedPoints"
                :key="pt.targetType + '-' + pt.id + '-' + idx"
                :cx="xPos(pt.elapsedDays)"
                :cy="yPos(pt.retentionPct)"
                r="6"
                :class="['pt-dot', pt.status, { due: pt.dueForReview }]"
                @mouseenter="hoveredPoint = pt"
                @mouseleave="hoveredPoint = null"
                @click="openItemHistoryDrawer(pt.targetType, pt.id, pt.title)"
              />
            </g>
          </svg>

          <!-- 悬停提示 -->
          <div v-if="hoveredPoint" class="curve-tooltip">
            <div class="tt-title">{{ hoveredPoint.title }}</div>
            <div class="tt-meta">
              <span class="badge" :class="hoveredPoint.status">{{ STATUS_LABELS[hoveredPoint.status] }}</span>
              <span>已过 {{ hoveredPoint.rawElapsedDays }} 天</span>
              <span>保持率 <strong>{{ hoveredPoint.retentionPct }}%</strong></span>
            </div>
            <div class="tt-time">最近标记：{{ hoveredPoint.lastMarkedAt }}（累计 {{ hoveredPoint.markCount }} 次）</div>
          </div>

          <div v-if="!analytics.plottedPoints.length" class="curve-empty-tip">
            当前暂无已标记数据；前往「面试题」或「面试经验」打上标签后，散点将实时呈现在上方曲线中。
          </div>
        </div>
      </div>

      <!-- 右侧：薄弱分类排行 -->
      <div class="panel weak-panel">
        <div class="panel-head">
          <h2>薄弱分类排行</h2>
          <span class="panel-tag">按保持率升序</span>
        </div>
        <div v-if="!analytics.categoryWeakness.length" class="empty-mini">
          暂无分类统计数据
        </div>
        <div v-else class="weak-list">
          <div v-for="w in analytics.categoryWeakness" :key="w.category" class="weak-item">
            <div class="weak-top">
              <span class="w-name" :title="w.category">{{ w.category }}</span>
              <span class="w-pct" :class="{ low: w.avgRetentionPct < 60 }">{{ w.avgRetentionPct }}%</span>
            </div>
            <div class="weak-bar">
              <div class="weak-fill" :class="{ low: w.avgRetentionPct < 60 }" :style="{ width: Math.max(4, w.avgRetentionPct) + '%' }"></div>
            </div>
            <div class="weak-meta">
              共 {{ w.count }} 项 · 不熟 {{ w.unfamiliarCount }} / 熟悉 {{ w.familiarCount }} / 掌握 {{ w.masteredCount }}
            </div>
          </div>
        </div>
      </div>
    </section>

    <!-- 三个视图切换：历史标记时间线 / 当前标记总账 / 优先复习队列 -->
    <section class="panel records-panel">
      <div class="tabs-bar">
        <div class="tab-pills">
          <button type="button" :class="{ active: activeTab === 'history' }" @click="switchTab('history')">
            历史标记时间线 <span class="cnt">{{ historyTotal }}</span>
          </button>
          <button type="button" :class="{ active: activeTab === 'current' }" @click="switchTab('current')">
            当前标记总账 <span class="cnt">{{ listTotal }}</span>
          </button>
          <button type="button" :class="{ active: activeTab === 'due' }" @click="switchTab('due')">
            优先复习队列 <span class="cnt">{{ analytics.dueList.length }}</span>
          </button>
        </div>

        <div v-if="activeTab !== 'due'" class="filter-controls">
          <el-select v-model="filterType" size="small" placeholder="类型" clearable style="width: 112px" @change="onFilterChange">
            <el-option label="面试题" value="question" />
            <el-option label="面试经验" value="experience" />
          </el-select>
          <el-select v-model="filterStatus" size="small" placeholder="状态" clearable style="width: 112px" @change="onFilterChange">
            <el-option label="完全掌握" value="mastered" />
            <el-option label="比较熟悉" value="familiar" />
            <el-option label="不熟悉" value="unfamiliar" />
          </el-select>
          <el-input
            v-model="filterKeyword"
            size="small"
            placeholder="搜索标题或分类"
            clearable
            style="width: 180px"
            @keyup.enter="onFilterChange"
            @clear="onFilterChange"
          />
        </div>
      </div>

      <!-- Tab 1: 完整历史标记时间线（每次标记的时间与状态变迁） -->
      <div v-if="activeTab === 'history'" v-loading="historyLoading">
        <div v-if="!historyLoading && !historyRows.length" class="empty-mini pad">
          暂无历史标记记录。在「面试题」或「面试经验」中每次点击标记，都会永久追加到此时间线。
        </div>
        <div v-else class="history-table">
          <div v-for="log in historyRows" :key="log.id" class="hist-row">
            <div class="h-time">{{ log.markedAt }}</div>
            <div class="h-main">
              <div class="h-tags">
                <span class="type-badge" :class="log.targetType">{{ log.targetType === 'question' ? '面试题' : '面试经验' }}</span>
                <span v-if="log.category" class="cat-badge">{{ log.category }}</span>
              </div>
              <div class="h-title">{{ log.title }}</div>
            </div>
            <div class="h-change">
              <template v-if="log.prevStatus">
                <span class="status-badge" :class="log.prevStatus">{{ STATUS_LABELS[log.prevStatus] }}</span>
                <span class="arrow">→</span>
              </template>
              <span class="status-badge" :class="log.status">{{ STATUS_LABELS[log.status] }}</span>
            </div>
            <button type="button" class="text-btn" @click="openItemHistoryDrawer(log.targetType, log.targetId, log.title)">
              单题历史
            </button>
          </div>
        </div>
        <div v-if="historyTotal > 0" class="pager">
          <el-pagination
            v-model:current-page="historyPage"
            :page-size="20"
            layout="total, prev, pager, next"
            :total="historyTotal"
            background
            @current-change="loadHistory"
          />
        </div>
      </div>

      <!-- Tab 2: 当前标记总账 -->
      <div v-else-if="activeTab === 'current'" v-loading="listLoading">
        <div v-if="!listLoading && !listRows.length" class="empty-mini pad">
          暂无已标记条目
        </div>
        <div v-else class="ledger-table-wrap">
          <table class="ledger-table">
            <thead>
              <tr>
                <th>类型 / 分类</th>
                <th>标题</th>
                <th>当前状态</th>
                <th>保持率</th>
                <th>最近标记时间</th>
                <th>下次建议复习</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="row in listRows" :key="row.id">
                <td>
                  <span class="type-badge" :class="row.targetType">{{ row.targetType === 'question' ? '面试题' : '面经' }}</span>
                  <div class="cell-sub">{{ row.category }}</div>
                </td>
                <td class="cell-title">{{ row.title }}</td>
                <td>
                  <span class="status-badge" :class="row.status">{{ STATUS_LABELS[row.status] }}</span>
                  <div class="cell-sub">共 {{ row.markCount }} 次</div>
                </td>
                <td>
                  <span class="ret-pct" :class="{ low: row.retentionPct < 60 }">{{ row.retentionPct }}%</span>
                </td>
                <td class="mono">{{ row.lastMarkedAt }}</td>
                <td class="mono">
                  <span :class="{ 'due-text': row.dueForReview }">{{ row.nextReviewAt }}</span>
                </td>
                <td>
                  <div class="op-col">
                    <div class="quick-marks">
                      <button type="button" class="qm mastered" title="标为完全掌握" @click="quickMark(row, 'mastered')">掌</button>
                      <button type="button" class="qm familiar" title="标为比较熟悉" @click="quickMark(row, 'familiar')">熟</button>
                      <button type="button" class="qm unfamiliar" title="标为不熟悉" @click="quickMark(row, 'unfamiliar')">弱</button>
                    </div>
                    <button type="button" class="text-btn" @click="openItemHistoryDrawer(row.targetType, row.targetId, row.title)">
                      历史
                    </button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <div v-if="listTotal > 0" class="pager">
          <el-pagination
            v-model:current-page="listPage"
            :page-size="15"
            layout="total, prev, pager, next"
            :total="listTotal"
            background
            @current-change="loadList"
          />
        </div>
      </div>

      <!-- Tab 3: 今日优先复习队列 -->
      <div v-else>
        <div v-if="!analytics.dueList.length" class="empty-mini pad">
          暂无待复习条目，继续保持！
        </div>
        <div v-else class="due-list">
          <div v-for="row in analytics.dueList" :key="row.id" class="due-card">
            <div class="due-left">
              <div class="h-tags">
                <span class="type-badge" :class="row.targetType">{{ row.targetType === 'question' ? '面试题' : '面经' }}</span>
                <span class="cat-badge">{{ row.category }}</span>
                <span class="status-badge" :class="row.status">{{ STATUS_LABELS[row.status] }}</span>
                <span class="ret-pill" :class="{ low: row.retentionPct < 60 }">当前保持率 {{ row.retentionPct }}%</span>
              </div>
              <div class="due-title">{{ row.title }}</div>
              <div class="due-time">
                最近标记：{{ row.lastMarkedAt }}（累计 {{ row.markCount }} 次） · 建议复习：{{ row.nextReviewAt }}
              </div>
            </div>
            <div class="due-actions">
              <button type="button" class="qm-lg mastered" @click="quickMark(row, 'mastered')">完全掌握</button>
              <button type="button" class="qm-lg familiar" @click="quickMark(row, 'familiar')">比较熟悉</button>
              <button type="button" class="qm-lg unfamiliar" @click="quickMark(row, 'unfamiliar')">不熟悉</button>
              <button type="button" class="text-btn" @click="openItemHistoryDrawer(row.targetType, row.targetId, row.title)">
                历史
              </button>
            </div>
          </div>
        </div>
      </div>
    </section>

    <!-- 单条完整历史时间抽屉 -->
    <el-drawer
      v-model="drawerVisible"
      title="单条标记时间历史记录"
      size="460px"
      append-to-body
      :z-index="3000"
    >
      <div class="drawer-head-title">{{ drawerTitle }}</div>
      <div v-if="drawerLoading" class="empty-mini">加载中…</div>
      <div v-else-if="!drawerLogs.length" class="empty-mini">暂无历史记录</div>
      <ul v-else class="drawer-timeline">
        <li v-for="log in drawerLogs" :key="log.id">
          <span class="dt-dot" :class="log.status"></span>
          <div class="dt-body">
            <div class="dt-time">{{ log.markedAt }}</div>
            <div class="dt-change">
              <template v-if="log.prevStatus">
                <span class="status-badge" :class="log.prevStatus">{{ STATUS_LABELS[log.prevStatus] }}</span>
                <span class="arrow">→</span>
              </template>
              <span class="status-badge" :class="log.status">{{ STATUS_LABELS[log.status] }}</span>
            </div>
          </div>
        </li>
      </ul>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  getMasteryAnalytics,
  getMasteryList,
  getMasteryHistory,
  getMasteryItemHistory,
  markStudyMastery
} from '@/api/studyMastery.js'

const router = useRouter()

const STATUS_LABELS = {
  mastered: '完全掌握',
  familiar: '比较熟悉',
  unfamiliar: '不熟悉'
}

const CHECKPOINTS = [1, 2, 4, 7, 15, 30]
const W = 760
const H = 280
const PAD = { top: 20, right: 24, bottom: 34, left: 46 }

const xPos = (day) => PAD.left + (Math.max(0, Math.min(30, Number(day || 0))) / 30) * (W - PAD.left - PAD.right)
const yPos = (pct) => PAD.top + ((100 - Math.max(0, Math.min(100, Number(pct || 0)))) / 100) * (H - PAD.top - PAD.bottom)

const buildCurvePath = (stabilityDays) => {
  const pts = []
  for (let d = 0; d <= 30; d += 0.5) {
    const r = 100 * Math.exp(-d / stabilityDays)
    pts.push(`${d === 0 ? 'M' : 'L'}${xPos(d).toFixed(1)},${yPos(r).toFixed(1)}`)
  }
  return pts.join(' ')
}

const loadingAll = ref(false)
const activeTab = ref('history')
const hoveredPoint = ref(null)

const analytics = reactive({
  total: 0,
  totalHistoryLogs: 0,
  masteredCount: 0,
  familiarCount: 0,
  unfamiliarCount: 0,
  dueCount: 0,
  questionCount: 0,
  experienceCount: 0,
  avgRetentionPct: 0,
  plottedPoints: [],
  dueList: [],
  categoryWeakness: []
})

const filterType = ref('')
const filterStatus = ref('')
const filterKeyword = ref('')

const historyRows = ref([])
const historyTotal = ref(0)
const historyPage = ref(1)
const historyLoading = ref(false)

const listRows = ref([])
const listTotal = ref(0)
const listPage = ref(1)
const listLoading = ref(false)

const drawerVisible = ref(false)
const drawerTitle = ref('')
const drawerLogs = ref([])
const drawerLoading = ref(false)

const loadAnalytics = async () => {
  const res = await getMasteryAnalytics()
  if (res && res.code === 200 && res.data) {
    Object.assign(analytics, res.data)
  }
}

const loadHistory = async () => {
  historyLoading.value = true
  try {
    const res = await getMasteryHistory({
      targetType: filterType.value || undefined,
      status: filterStatus.value || undefined,
      keyword: filterKeyword.value.trim() || undefined,
      pageNum: historyPage.value,
      pageSize: 20
    })
    if (res && res.code === 200) {
      historyRows.value = Array.isArray(res.rows) ? res.rows : []
      historyTotal.value = Number(res.total || 0)
    }
  } finally {
    historyLoading.value = false
  }
}

const loadList = async () => {
  listLoading.value = true
  try {
    const res = await getMasteryList({
      targetType: filterType.value || undefined,
      status: filterStatus.value || undefined,
      keyword: filterKeyword.value.trim() || undefined,
      pageNum: listPage.value,
      pageSize: 15
    })
    if (res && res.code === 200) {
      listRows.value = Array.isArray(res.rows) ? res.rows : []
      listTotal.value = Number(res.total || 0)
    }
  } finally {
    listLoading.value = false
  }
}

const refreshAll = async () => {
  loadingAll.value = true
  try {
    await Promise.all([loadAnalytics(), loadHistory(), loadList()])
  } catch (e) {
    ElMessage.error('加载掌握度分析失败，请稍后重试')
  } finally {
    loadingAll.value = false
  }
}

const switchTab = (tab) => {
  activeTab.value = tab
}

const onFilterChange = () => {
  historyPage.value = 1
  listPage.value = 1
  loadHistory()
  loadList()
}

const quickMark = async (row, status) => {
  try {
    const res = await markStudyMastery({
      targetType: row.targetType,
      targetId: String(row.targetId),
      status,
      title: row.title,
      category: row.category
    })
    if (!res || res.code !== 200) {
      throw new Error(res?.msg || '更新失败')
    }
    ElMessage.success(`已重新标记为「${STATUS_LABELS[status]}」，并记录新复习时间`)
    refreshAll()
  } catch (e) {
    ElMessage.error(e.message || '更新标记失败')
  }
}

const openItemHistoryDrawer = async (targetType, targetId, title) => {
  drawerTitle.value = title || ''
  drawerVisible.value = true
  drawerLoading.value = true
  drawerLogs.value = []
  try {
    const res = await getMasteryItemHistory(targetType, targetId)
    if (res && res.code === 200 && Array.isArray(res.data)) {
      drawerLogs.value = res.data
    }
  } finally {
    drawerLoading.value = false
  }
}

onMounted(() => {
  refreshAll()
})
</script>

<style scoped lang="scss">
.mastery-page {
  display: flex;
  flex-direction: column;
  gap: 20px;
  color: #1D232A;
}

.page-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-end;
  gap: 20px;
  flex-wrap: wrap;
  background: #FCFCFA;
  border: 1px solid rgba(29, 35, 42, 0.08);
  border-radius: 16px;
  padding: 22px 24px;

  .eyebrow {
    font-family: var(--mono, monospace);
    font-size: 11px;
    font-weight: 700;
    letter-spacing: 0.08em;
    color: #245B63;
    margin-bottom: 6px;
  }

  .title {
    margin: 0 0 6px;
    font-size: 22px;
    font-weight: 700;
  }

  .subtitle {
    margin: 0;
    font-size: 13px;
    line-height: 1.6;
    color: #525E69;
    max-width: 640px;
  }

  .head-actions {
    display: flex;
    gap: 8px;
    flex-wrap: wrap;
  }
}

.primary-btn,
.ghost-btn {
  padding: 8px 16px;
  border-radius: 999px;
  font-size: 12.5px;
  font-weight: 600;
  cursor: pointer;
}

.primary-btn {
  border: none;
  background: #245B63;
  color: #FCFCFA;
}

.ghost-btn {
  border: 1px solid rgba(29, 35, 42, 0.14);
  background: #F4F3EF;
  color: #1D232A;

  &:hover {
    border-color: #245B63;
    color: #245B63;
  }
}

.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
}

.kpi-card {
  background: #FCFCFA;
  border: 1px solid rgba(29, 35, 42, 0.08);
  border-radius: 14px;
  padding: 16px 18px;
  display: flex;
  flex-direction: column;
  gap: 6px;

  .kpi-label {
    font-size: 12px;
    color: #525E69;
  }

  .kpi-val {
    font-family: var(--mono, monospace);
    font-size: 26px;
    font-weight: 700;

    &.accent { color: #245B63; }
    &.warn { color: #B44C3E; }
  }

  .kpi-sub {
    font-size: 11.5px;
    color: #7B858F;
  }
}

.dist-row {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  padding: 4px 0;

  .dist {
    font-family: var(--mono, monospace);
    font-size: 12.5px;
    font-weight: 700;
    padding: 2px 8px;
    border-radius: 999px;

    &.mastered { background: rgba(46, 125, 91, 0.12); color: #24684B; }
    &.familiar { background: rgba(169, 110, 36, 0.12); color: #8E5B1C; }
    &.unfamiliar { background: rgba(180, 76, 62, 0.12); color: #9C3E31; }
  }
}

.analytics-grid {
  display: grid;
  grid-template-columns: 1.75fr 1fr;
  gap: 16px;
}

.panel {
  background: #FCFCFA;
  border: 1px solid rgba(29, 35, 42, 0.08);
  border-radius: 16px;
  padding: 20px;
}

.panel-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  margin-bottom: 14px;

  h2 {
    margin: 0;
    font-size: 15.5px;
    font-weight: 700;
  }

  .panel-desc {
    margin: 4px 0 0;
    font-size: 12px;
    color: #7B858F;
  }

  .panel-tag {
    font-size: 11px;
    color: #245B63;
    background: rgba(36, 91, 99, 0.09);
    padding: 2px 8px;
    border-radius: 999px;
    white-space: nowrap;
  }
}

.legend {
  display: flex;
  gap: 12px;
  font-size: 11.5px;
  color: #525E69;
  flex-shrink: 0;

  span {
    display: inline-flex;
    align-items: center;
    gap: 5px;
  }

  .lg {
    display: inline-block;
    width: 12px;
    height: 3px;
    border-radius: 2px;

    &.mastered { background: #2E7D5B; }
    &.familiar { background: #A96E24; }
    &.unfamiliar { background: #B44C3E; }
  }
}

.svg-wrap {
  position: relative;
}

.ebbinghaus-svg {
  width: 100%;
  height: auto;
  display: block;

  .grid-lines line {
    stroke: rgba(29, 35, 42, 0.08);
    stroke-width: 1;

    &.warning {
      stroke: rgba(180, 76, 62, 0.45);
      stroke-dasharray: 5 4;
    }
  }

  .cp-line {
    stroke: rgba(36, 91, 99, 0.14);
    stroke-dasharray: 3 4;
  }

  .axis-label {
    font-family: var(--mono, monospace);
    font-size: 10.5px;
    fill: #7B858F;
  }

  .warn-label {
    font-size: 10.5px;
    fill: #B44C3E;
    font-weight: 600;
  }

  .curve {
    stroke-width: 2.4;
    stroke-linecap: round;
    opacity: 0.9;

    &.mastered { stroke: #2E7D5B; }
    &.familiar { stroke: #A96E24; }
    &.unfamiliar { stroke: #B44C3E; }
  }

  .pt-dot {
    stroke: #FCFCFA;
    stroke-width: 1.8;
    cursor: pointer;
    transition: r 0.15s ease;

    &.mastered { fill: #2E7D5B; }
    &.familiar { fill: #A96E24; }
    &.unfamiliar { fill: #B44C3E; }

    &.due {
      stroke: #1D232A;
      stroke-width: 2;
    }
  }
}

.curve-tooltip {
  position: absolute;
  top: 12px;
  right: 16px;
  background: rgba(29, 35, 42, 0.94);
  color: #FCFCFA;
  border-radius: 10px;
  padding: 10px 12px;
  font-size: 12px;
  max-width: 280px;
  pointer-events: none;

  .tt-title {
    font-weight: 600;
    margin-bottom: 6px;
    line-height: 1.4;
  }

  .tt-meta {
    display: flex;
    align-items: center;
    gap: 8px;
    margin-bottom: 4px;
    font-size: 11px;
    opacity: 0.92;
  }

  .tt-time {
    font-family: var(--mono, monospace);
    font-size: 10.5px;
    opacity: 0.8;
  }
}

.curve-empty-tip {
  margin-top: 8px;
  font-size: 12px;
  color: #7B858F;
  text-align: center;
}

.weak-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  max-height: 290px;
  overflow-y: auto;
}

.weak-item {
  .weak-top {
    display: flex;
    justify-content: space-between;
    font-size: 12.5px;
    margin-bottom: 4px;
    gap: 8px;

    .w-name {
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
      font-weight: 600;
    }

    .w-pct {
      font-family: var(--mono, monospace);
      font-weight: 700;
      color: #2E7D5B;

      &.low { color: #B44C3E; }
    }
  }

  .weak-bar {
    height: 6px;
    border-radius: 999px;
    background: #F4F3EF;
    overflow: hidden;
    margin-bottom: 3px;

    .weak-fill {
      height: 100%;
      background: #245B63;
      border-radius: 999px;

      &.low { background: #B44C3E; }
    }
  }

  .weak-meta {
    font-size: 11px;
    color: #7B858F;
  }
}

.tabs-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 16px;
}

.tab-pills {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;

  button {
    padding: 7px 14px;
    border-radius: 999px;
    border: 1px solid rgba(29, 35, 42, 0.12);
    background: #F4F3EF;
    color: #525E69;
    font-size: 13px;
    font-weight: 600;
    cursor: pointer;

    .cnt {
      font-family: var(--mono, monospace);
      font-size: 11.5px;
      margin-left: 4px;
      opacity: 0.78;
    }

    &.active {
      background: #245B63;
      border-color: #245B63;
      color: #FCFCFA;
    }
  }
}

.filter-controls {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.history-table {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.hist-row {
  display: grid;
  grid-template-columns: 155px 1fr 185px 68px;
  gap: 12px;
  align-items: center;
  padding: 12px 14px;
  border-radius: 12px;
  background: #F4F3EF;
  border: 1px solid rgba(29, 35, 42, 0.06);

  .h-time {
    font-family: var(--mono, monospace);
    font-size: 12px;
    color: #525E69;
  }

  .h-title {
    font-size: 13.5px;
    font-weight: 600;
    margin-top: 4px;
    line-height: 1.4;
  }

  .h-change {
    display: flex;
    align-items: center;
    gap: 6px;
    justify-content: flex-end;
    flex-wrap: wrap;

    .arrow { color: #7B858F; }
  }
}

.h-tags {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.type-badge {
  font-size: 11px;
  font-weight: 700;
  padding: 2px 7px;
  border-radius: 6px;

  &.question { background: rgba(36, 91, 99, 0.12); color: #245B63; }
  &.experience { background: rgba(169, 110, 36, 0.12); color: #8E5B1C; }
}

.cat-badge {
  font-size: 11px;
  color: #525E69;
  background: rgba(29, 35, 42, 0.06);
  padding: 2px 7px;
  border-radius: 6px;
}

.status-badge {
  font-size: 11px;
  font-weight: 700;
  padding: 2px 8px;
  border-radius: 999px;

  &.mastered { background: rgba(46, 125, 91, 0.13); color: #24684B; }
  &.familiar { background: rgba(169, 110, 36, 0.13); color: #8E5B1C; }
  &.unfamiliar { background: rgba(180, 76, 62, 0.13); color: #9C3E31; }
}

.text-btn {
  border: none;
  background: transparent;
  color: #245B63;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  white-space: nowrap;

  &:hover { text-decoration: underline; }
}

.ledger-table-wrap {
  overflow-x: auto;
}

.ledger-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12.5px;

  th {
    text-align: left;
    padding: 10px 8px;
    background: #F4F3EF;
    color: #525E69;
    font-weight: 600;
    border-bottom: 1px solid rgba(29, 35, 42, 0.08);
    white-space: nowrap;
  }

  td {
    padding: 10px 8px;
    border-bottom: 1px solid rgba(29, 35, 42, 0.06);
    vertical-align: middle;
  }

  .cell-title {
    max-width: 280px;
    font-weight: 600;
    line-height: 1.45;
  }

  .cell-sub {
    font-size: 11px;
    color: #7B858F;
    margin-top: 2px;
  }

  .mono {
    font-family: var(--mono, monospace);
    font-size: 11.5px;
    white-space: nowrap;
  }

  .due-text {
    color: #B44C3E;
    font-weight: 600;
  }

  .ret-pct {
    font-family: var(--mono, monospace);
    font-weight: 700;
    color: #2E7D5B;

    &.low { color: #B44C3E; }
  }
}

.op-col {
  display: flex;
  align-items: center;
  gap: 8px;
}

.quick-marks {
  display: inline-flex;
  gap: 4px;
}

.qm {
  width: 24px;
  height: 24px;
  border-radius: 6px;
  border: 1px solid rgba(29, 35, 42, 0.14);
  background: #FCFCFA;
  font-size: 11px;
  font-weight: 700;
  cursor: pointer;

  &.mastered { color: #24684B; &:hover { background: rgba(46, 125, 91, 0.14); } }
  &.familiar { color: #8E5B1C; &:hover { background: rgba(169, 110, 36, 0.14); } }
  &.unfamiliar { color: #9C3E31; &:hover { background: rgba(180, 76, 62, 0.14); } }
}

.due-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.due-card {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
  padding: 14px 16px;
  border-radius: 12px;
  background: #F4F3EF;
  border: 1px solid rgba(29, 35, 42, 0.08);

  .due-title {
    font-size: 14px;
    font-weight: 600;
    margin: 6px 0 4px;
  }

  .due-time {
    font-family: var(--mono, monospace);
    font-size: 11.5px;
    color: #7B858F;
  }

  .ret-pill {
    font-family: var(--mono, monospace);
    font-size: 11px;
    font-weight: 600;
    color: #2E7D5B;

    &.low { color: #B44C3E; }
  }

  .due-actions {
    display: flex;
    align-items: center;
    gap: 6px;
    flex-wrap: wrap;
  }
}

.qm-lg {
  padding: 5px 10px;
  border-radius: 999px;
  border: 1px solid rgba(29, 35, 42, 0.14);
  background: #FCFCFA;
  font-size: 11.5px;
  font-weight: 600;
  cursor: pointer;

  &.mastered { color: #24684B; &:hover { background: rgba(46, 125, 91, 0.12); border-color: #2E7D5B; } }
  &.familiar { color: #8E5B1C; &:hover { background: rgba(169, 110, 36, 0.12); border-color: #A96E24; } }
  &.unfamiliar { color: #9C3E31; &:hover { background: rgba(180, 76, 62, 0.12); border-color: #B44C3E; } }
}

.empty-mini {
  font-size: 13px;
  color: #7B858F;

  &.pad {
    padding: 36px 12px;
    text-align: center;
  }
}

.pager {
  margin-top: 18px;
  display: flex;
  justify-content: center;
}

.drawer-head-title {
  font-size: 14px;
  font-weight: 700;
  margin-bottom: 16px;
  line-height: 1.5;
  color: #1D232A;
  padding-bottom: 12px;
  border-bottom: 1px solid rgba(29, 35, 42, 0.08);
}

.drawer-timeline {
  list-style: none;
  margin: 0;
  padding: 0 0 0 8px;
  display: flex;
  flex-direction: column;
  gap: 14px;
  border-left: 2px solid rgba(36, 91, 99, 0.18);

  li {
    display: flex;
    align-items: flex-start;
    gap: 12px;
    margin-left: -13px;
  }

  .dt-dot {
    width: 10px;
    height: 10px;
    border-radius: 50%;
    margin-top: 4px;
    flex-shrink: 0;
    background: #245B63;
    border: 2px solid #FCFCFA;

    &.mastered { background: #2E7D5B; }
    &.familiar { background: #A96E24; }
    &.unfamiliar { background: #B44C3E; }
  }

  .dt-time {
    font-family: var(--mono, monospace);
    font-size: 12px;
    color: #525E69;
    margin-bottom: 4px;
  }

  .dt-change {
    display: flex;
    align-items: center;
    gap: 6px;
  }
}

@media (max-width: 1100px) {
  .kpi-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .analytics-grid {
    grid-template-columns: 1fr;
  }
  .hist-row {
    grid-template-columns: 1fr;
    gap: 6px;

    .h-change { justify-content: flex-start; }
  }
}
</style>
