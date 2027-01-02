<template>
  <div class="dashboard-container">
    <!-- 宣纸柔白 × 深松石青 业务管理工作台 Hero + 光学云台双曲线仪表卡 -->
    <div class="admin-dashboard-hero">
      <div class="hero-flex">
        <div class="hero-text-wrap">
          <div class="hero-status-pill">
            <span class="pulse-dot"></span>
            <span>业务管理后台 · 8 大微服务全节点健康</span>
          </div>
          <h1 class="hero-title">智问学伴业务协同管理工作台</h1>
          <p class="hero-desc">统一管控全站课程资产、学员订单履约、多智能体推荐引擎与实时遥测指标。</p>
          <div class="hero-actions-row">
            <button type="button" class="zw-btn-primary" @click="router.push('/order/index')">查看订单履约</button>
            <button type="button" class="zw-btn-ghost" @click="router.push('/curriculum/index')">课程资产管理</button>
          </div>
        </div>
        <div class="instrument-panel admin-scope-card" @click="router.push('/order/refund')">
          <div class="scope-card-head">
            <span class="scope-chip">Ops Telemetry</span>
            <span class="scope-meta">课程 · 订单 · 导学</span>
          </div>
          <div class="scope-viewport">
            <svg viewBox="0 0 380 120" class="scope-svg" aria-label="系统延迟与吞吐参考曲线">
              <g stroke="var(--canvas-grid)" stroke-width="1">
                <line x1="0" y1="24" x2="380" y2="24" />
                <line x1="0" y1="54" x2="380" y2="54" />
                <line x1="0" y1="84" x2="380" y2="84" />
                <line x1="0" y1="108" x2="380" y2="108" />
                <line x1="76" y1="8" x2="76" y2="112" />
                <line x1="152" y1="8" x2="152" y2="112" />
                <line x1="228" y1="8" x2="228" y2="112" />
                <line x1="304" y1="8" x2="304" y2="112" />
              </g>
              <rect x="118" y="24" width="148" height="44" rx="4" fill="rgba(46, 125, 91, 0.05)" stroke="var(--signal)" stroke-width="1.2" stroke-dasharray="4 4" />
              <polygon points="10,104 70,88 122,48 190,44 266,40 318,86 370,100 370,88 318,74 266,28 190,32 122,36 70,76 10,92" fill="rgba(36, 91, 99, 0.12)" />
              <path d="M 10 82 L 70 36 L 124 34 L 274 32 L 370 68" fill="none" stroke="var(--canvas-warn)" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" class="curve-draw" />
              <path d="M 10 98 L 70 82 L 122 42 L 190 38 L 266 34 L 318 80 L 370 94" fill="none" stroke="var(--accent)" stroke-width="2.8" stroke-linecap="round" stroke-linejoin="round" class="curve-draw" />
              <circle cx="266" cy="34" r="8" fill="rgba(46, 125, 91, 0.18)" />
              <circle cx="266" cy="34" r="4.2" fill="var(--signal)" stroke="#FCFCFA" stroke-width="1.5" />
            </svg>
          </div>
          <div class="scope-status-bar">
            <span class="scope-status-text">P50 中位延迟 5.5ms</span>
            <span class="scope-status-pill">1,141 QPS</span>
          </div>
        </div>
      </div>
    </div>

    <!-- 顶部核心指标大卡片 -->
    <div class="stat-cards">
      <el-card v-for="(item, index) in statCards" :key="index" class="stat-card" shadow="hover" v-loading="loading">
        <div class="stat-card-top">
          <span class="stat-label-dot" :style="{ backgroundColor: item.accentColor }"></span>
          <span class="stat-label" style="padding-left:0;">{{ item.label }}</span>
        </div>
        <div class="stat-value tabular-nums">{{ item.value }}</div>
        <div class="stat-footer">
          <span :class="['stat-change', item.changeType === 'up' ? 'up' : 'down']">
            <el-icon v-if="item.changeType === 'up'"><Top /></el-icon>
            <el-icon v-else><Bottom /></el-icon>
            {{ item.change || '0.0%' }}
          </span>
          <span class="stat-period">{{ statDateNote ? `基准日 ${statDateNote}` : '较昨日同期' }}</span>
        </div>
      </el-card>
    </div>

    <!-- 访问趋势平滑微光折线图大屏 -->
    <div class="chart-section">
      <el-card class="chart-card" shadow="hover" v-loading="loading">
        <template #header>
          <div class="card-header">
            <div class="chart-header-left">
              <span class="chart-title">全站流量与访问趋势</span>
              <span class="chart-subtitle">实时统计全站学员端与管理端 API 吞吐热度<span v-if="chartAllZero" style="margin-left:8px;color:#A96E24;">（当前周期暂无访问埋点）</span></span>
            </div>
            <div class="chart-header-right">
              <el-radio-group v-model="chartType" size="small" @change="loadChart">
                <el-radio-button label="week">近 7 天</el-radio-button>
                <el-radio-button label="month">近 30 天</el-radio-button>
              </el-radio-group>
            </div>
          </div>
        </template>

        <!-- 科技感平滑 SVG 曲线图 -->
        <div class="svg-chart-container" v-if="chartData.length">
          <div class="chart-metrics-summary">
            <div class="summary-item">
              <span class="s-label">周期总访问量</span>
              <span class="s-val tabular-nums">{{ totalPeriodVisits }}</span>
            </div>
            <div class="summary-item">
              <span class="s-label">峰值单日流量</span>
              <span class="s-val tabular-nums">{{ peakVisits }}</span>
            </div>
            <div class="summary-item">
              <span class="s-label">平均日活 (DAU)</span>
              <span class="s-val tabular-nums">{{ avgVisits }}</span>
            </div>
          </div>

          <div class="svg-wrapper" @mousemove="handleSvgMouseMove" @mouseleave="activePoint = null">
            <svg viewBox="0 0 1000 220" class="smooth-chart-svg" preserveAspectRatio="none">
              <defs>
                <linearGradient id="chartGradient" x1="0" y1="0" x2="0" y2="1">
                  <stop offset="0%" stop-color="#245B63" stop-opacity="0.22" />
                  <stop offset="80%" stop-color="#2E7D5B" stop-opacity="0.04" />
                  <stop offset="100%" stop-color="#2E7D5B" stop-opacity="0.0" />
                </linearGradient>
              </defs>

              <!-- 参考网格线 -->
              <line x1="0" y1="40" x2="1000" y2="40" stroke="rgba(29,35,42,0.07)" stroke-dasharray="4,4" stroke-width="1" />
              <line x1="0" y1="100" x2="1000" y2="100" stroke="rgba(29,35,42,0.07)" stroke-dasharray="4,4" stroke-width="1" />
              <line x1="0" y1="160" x2="1000" y2="160" stroke="rgba(29,35,42,0.07)" stroke-dasharray="4,4" stroke-width="1" />
              <line x1="0" y1="215" x2="1000" y2="215" stroke="rgba(29,35,42,0.14)" stroke-width="1" />

              <!-- 面积渐变填充 -->
              <path :d="svgAreaPath" fill="url(#chartGradient)" />

              <!-- 平滑曲线路径 -->
              <path :d="svgLinePath" fill="none" stroke="#245B63" stroke-width="2.8" stroke-linecap="round" stroke-linejoin="round" class="curve-draw" />

              <!-- 活跃悬停十字光标线 -->
              <g v-if="activePoint">
                <line :x1="activePoint.x" y1="20" :x2="activePoint.x" y2="215" stroke="#2E7D5B" stroke-width="1.4" stroke-dasharray="4,4" opacity="0.85" />
                <circle :cx="activePoint.x" :cy="activePoint.y" r="10" fill="#2E7D5B" opacity="0.2" class="ripple-ring" />
                <circle :cx="activePoint.x" :cy="activePoint.y" r="6" fill="#2E7D5B" stroke="#FCFCFA" stroke-width="2" />
              </g>

              <!-- 普通数据圆点 -->
              <g v-for="(p, i) in svgPoints" :key="i">
                <circle
                  :cx="p.x"
                  :cy="p.y"
                  r="4.5"
                  fill="#FCFCFA"
                  stroke="#245B63"
                  stroke-width="2.4"
                  class="chart-dot"
                />
              </g>
            </svg>

            <!-- 浮空毛玻璃交互 Tooltip -->
            <div
              v-if="activePoint"
              class="chart-telemetry-tooltip"
              :style="{ left: activeTooltipLeft, top: activeTooltipTop }"
            >
              <div class="tooltip-header">
                <span class="tooltip-dot"></span>
                <span class="tooltip-date">{{ activePoint.label }} 遥测采样</span>
              </div>
              <div class="tooltip-body">
                <span class="tooltip-num tabular-nums">{{ activePoint.value }}</span>
                <span class="tooltip-unit">PV 访问</span>
              </div>
              <div class="tooltip-footer">微服务集群全双工推演正常</div>
            </div>
          </div>

          <!-- X 轴刻度标签 -->
          <div class="chart-x-labels" :class="{ 'month-labels': chartType === 'month' }">
            <span v-for="(item, index) in chartData" :key="index" class="x-label-item">
              {{ item.label }}
            </span>
          </div>
        </div>
        <el-empty v-else description="暂无趋势数据" />
      </el-card>
    </div>

    <!-- 下半区：最近订单与热门课程/实时动态 -->
    <div class="bottom-section">
      <!-- 最近订单 -->
      <el-card class="recent-orders" shadow="hover">
        <template #header>
          <div class="card-header">
            <span class="card-title">最近订单履约</span>
            <el-button type="primary" link @click="router.push('/order/index')">查看全部 ➔</el-button>
          </div>
        </template>
        <el-table :data="recentOrders" stripe style="width: 100%" empty-text="暂无订单数据">
          <el-table-column prop="id" label="订单号" min-width="140" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="tabular-nums font-mono" style="font-size: 12px; color: #3A444F;">{{ row.id }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="courseName" label="课程名称" min-width="130" show-overflow-tooltip>
            <template #default="{ row }">
              <span style="font-weight: 500; color: #1D232A;">{{ row.courseName }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="userName" label="学员" width="76" show-overflow-tooltip>
            <template #default="{ row }">
              <span style="color: #4F5965;">{{ row.userName }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="amount" label="实收金额" width="90" align="right">
            <template #default="{ row }">
              <span class="price tabular-nums">¥{{ Number(row.amount || 0).toFixed(2) }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="status" label="状态" width="80" align="center">
            <template #default="{ row }">
              <el-tag :type="getStatusType(row.status, row)" effect="light" round size="small">{{ getStatusText(row.status, row) }}</el-tag>
            </template>
          </el-table-column>
        </el-table>
      </el-card>

      <!-- 热门课程与实时业务动态切换卡 -->
      <el-card class="hot-courses" shadow="hover">
        <template #header>
          <div class="card-header">
            <div class="switch-tabs">
              <span :class="['tab-btn', rightTab === 'hot' ? 'active' : '']" @click="rightTab = 'hot'">热门课程 TOP 5</span>
              <span class="tab-divider">|</span>
              <span :class="['tab-btn', rightTab === 'live' ? 'active' : '']" @click="rightTab = 'live'">
                <span class="mini-live-dot"></span>实时业务动态
              </span>
            </div>
            <el-button v-if="rightTab === 'hot'" type="primary" link @click="router.push('/curriculum/index')">查看全部 ➔</el-button>
          </div>
        </template>

        <!-- Tab 1: 热门课程 -->
        <div v-if="rightTab === 'hot'" class="course-list">
          <div v-for="(course, index) in hotCourses.slice(0, 5)" :key="course.id || index" class="course-item">
            <div class="course-rank" :class="{ 'top-3': index < 3, [`rank-${index+1}`]: index < 3 }">{{ index + 1 }}</div>
            <div class="course-info">
              <div class="course-name">{{ course.title }}</div>
              <div class="course-meta">
                <span>{{ course.teacherName || '专业讲师' }}</span>
                <span>{{ Number(course.learners || 0).toLocaleString() }} 人在学</span>
              </div>
            </div>
            <div class="course-price">
              <span v-if="course.isFree || !course.price || course.price === 0" style="color: #2E7D5B; font-weight: 600;">免费</span>
              <span v-else class="tabular-nums" style="color: #F43F5E; font-weight: 600;">¥{{ (Number(course.price) / 100).toFixed(0) }}</span>
            </div>
          </div>
        </div>

        <!-- Tab 2: 实时业务动态流 -->
        <div v-else class="live-activity-stream">
          <div v-for="(act, idx) in activityStream" :key="idx" class="activity-item">
            <div class="activity-time-col">
              <span class="activity-dot"></span>
              <span class="activity-time">{{ act.time }}</span>
            </div>
            <div class="activity-content-col">
              <div class="activity-title">{{ act.title }}</div>
              <div class="activity-desc">{{ act.desc }}</div>
            </div>
          </div>
        </div>
      </el-card>
    </div>

    <!-- 底部：待办事项速览 -->
    <el-card class="todo-section" shadow="hover">
      <template #header>
        <div class="card-header"><span class="card-title">待处理协同事项</span></div>
      </template>
      <div class="todo-grid">
        <div v-for="(item, index) in todoItems" :key="index" class="todo-item" @click="router.push(item.path)">
          <div class="todo-count tabular-nums">{{ item.count }}</div>
          <div class="todo-label">{{ item.label }}</div>
          <el-icon class="todo-arrow"><ArrowRight /></el-icon>
        </div>
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, onUnmounted, reactive, ref, computed, nextTick } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowRight, Bottom, Top } from '@element-plus/icons-vue'
import { getGrantInfo, getToday, getTop10 } from '@/api/main'
import { getCoursesPage } from '@/api/curriculum'
import { getQuestionPage } from '@/api/question'
import { getOrderPage } from '@/api/order'
import { getRefundPage } from '@/api/refund'
import { getMarketPage } from '@/api/marketing'
import { initOpticalTilt, initMagneticButtons, initScrollReveals } from '@/utils/motion.js'

const router = useRouter()
const loading = ref(false)
const chartType = ref('week')
const chartData = ref([])
const recentOrders = ref([])
const hotCourses = ref([])
const rightTab = ref('hot')

const statCards = reactive([
  { label: '今日访问量', value: '--', accentColor: '#245B63', change: '--', changeType: 'up' },
  { label: '今日订单数', value: '--', accentColor: '#2E7D5B', change: '--', changeType: 'up' },
  { label: '今日营收 (元)', value: '--', accentColor: '#A96E24', change: '--', changeType: 'up' },
  { label: '新增学员', value: '--', accentColor: '#4A6572', change: '--', changeType: 'up' }
])
const chartAllZero = ref(false)
const statDateNote = ref('')

const todoItems = reactive([
  { label: '待处理退款申请', count: 0, path: '/order/refund' },
  { label: '优惠券待发布', count: 0, path: '/marketing/index' },
  { label: '课程待上架', count: 0, path: '/curriculum/index' },
  { label: '学员问答待回复', count: 0, path: '/interactive/index' }
])

const activityStream = reactive([
  { time: '实时', title: '等待业务动态数据', desc: '正在从订单与教学中心拉取最新业务记录…' }
])

const responseData = response => response?.data ?? response
const ensureSuccess = response => {
  if (response?.code !== 200) throw new Error(response?.msg || '请求失败')
  return responseData(response)
}
const toNumber = value => {
  const result = Number(value)
  return Number.isFinite(result) ? result : 0
}
const formatInteger = value => toNumber(value).toLocaleString('zh-CN')

// SVG 曲线计算

const activePoint = ref(null)

const activeTooltipLeft = computed(() => {
  if (!activePoint.value) return '0px'
  const pct = activePoint.value.x / 1000
  return `calc(${pct * 100}% - 70px)`
})

const activeTooltipTop = computed(() => {
  if (!activePoint.value) return '0px'
  const y = activePoint.value.y
  return `${Math.max(10, y - 65)}px`
})

const handleSvgMouseMove = (e) => {
  const rect = e.currentTarget.getBoundingClientRect()
  const mouseX = ((e.clientX - rect.left) / rect.width) * 1000
  const pts = svgPoints.value
  if (!pts.length) return
  let closest = pts[0]
  let minDist = Math.abs(pts[0].x - mouseX)
  for (let i = 1; i < pts.length; i++) {
    const dist = Math.abs(pts[i].x - mouseX)
    if (dist < minDist) {
      minDist = dist
      closest = pts[i]
    }
  }
  activePoint.value = closest
}

const svgPoints = computed(() => {
  if (!chartData.value.length) return []
  const count = chartData.value.length
  const max = Math.max(...chartData.value.map(d => toNumber(d.raw)), 1)
  const min = Math.min(...chartData.value.map(d => toNumber(d.raw)), 0)
  const range = max - min || 1
  return chartData.value.map((item, idx) => {
    const x = Math.round((idx / (count - 1 || 1)) * 960 + 20)
    const norm = (toNumber(item.raw) - min) / range
    const y = Math.round(200 - norm * 150)
    return { x, y, value: item.value, label: item.label }
  })
})

const svgLinePath = computed(() => {
  const pts = svgPoints.value
  if (!pts.length) return ''
  let d = `M ${pts[0].x} ${pts[0].y}`
  for (let i = 0; i < pts.length - 1; i++) {
    const p0 = pts[i]
    const p1 = pts[i + 1]
    const mx = (p0.x + p1.x) / 2
    d += ` C ${mx} ${p0.y}, ${mx} ${p1.y}, ${p1.x} ${p1.y}`
  }
  return d
})

const svgAreaPath = computed(() => {
  const pts = svgPoints.value
  if (!pts.length) return ''
  const line = svgLinePath.value
  return `${line} L ${pts[pts.length - 1].x} 215 L ${pts[0].x} 215 Z`
})

const totalPeriodVisits = computed(() => {
  const sum = chartData.value.reduce((acc, cur) => acc + toNumber(cur.raw), 0)
  return formatInteger(sum)
})

const peakVisits = computed(() => {
  const max = Math.max(...chartData.value.map(d => toNumber(d.raw)), 0)
  return formatInteger(max)
})

const avgVisits = computed(() => {
  if (!chartData.value.length) return '0'
  const sum = chartData.value.reduce((acc, cur) => acc + toNumber(cur.raw), 0)
  return formatInteger(Math.round(sum / chartData.value.length))
})

const getStatusType = (status, row) => {
  const text = getStatusText(status, row)
  if (['已支付', '已完成', '已报名'].includes(text)) return 'success'
  if (['待支付'].includes(text)) return 'warning'
  if (['已退款', '退款中'].includes(text)) return 'danger'
  return 'info'
}

const getStatusText = (status, row) => {
  if (row?.statusName && row.statusName !== '未知') return row.statusName
  const map = {
    1: '已完成', 2: '退款中', 3: '已关闭', 4: '已完成', 5: '已报名', 6: '已退款',
    '1': '已完成', '2': '退款中', '3': '已关闭', '4': '已完成', '5': '已报名', '6': '已退款',
    0: '待支付', '0': '待支付',
    pending: '待支付', paid: '已完成', refunded: '已退款', closed: '已关闭', completed: '已完成'
  }
  return map[status] || (status ? String(status) : '已完成')
}

const normalizeOrder = item => {
  // 后端 /ts/order-details/page 返回金额单位为分，需除以 100 转为元
  const rawCents = item.realPayAmount ?? item.realAmount ?? item.payableAmount ?? item.paidAmount ?? item.price ?? item.totalAmount ?? item.orderAmount
  const amt = rawCents != null ? Number(rawCents) / 100 : 0
  return {
    id: item.orderNo || item.id,
    courseName: item.courseName || item.name || item.details?.[0]?.courseName || item.details?.[0]?.name || '精品课程',
    userName: item.userName || `用户${item.userId || ''}`,
    amount: Number.isFinite(amt) ? amt : 0,
    status: item.status ?? item.orderStatus ?? 1,
    statusName: item.statusName
  }
}

const formatChange = (raw) => {
  if (raw == null || raw === '') return '--'
  const str = String(raw).trim()
  if (str.endsWith('%')) return str.startsWith('+') || str.startsWith('-') ? str : `+${str}`
  const num = Number(str)
  if (!Number.isFinite(num)) return str
  return `${num >= 0 ? '+' : ''}${num}%`
}

const loadToday = async () => {
  try {
    const data = ensureSuccess(await getToday()) || {}
    const today = data.today || data
    const changes = today.changes || data.changes || {}
    statDateNote.value = (today.statDate && today.date && today.statDate !== today.date) ? today.statDate : ''
    statCards[0].value = today.todayVisits != null ? formatInteger(today.todayVisits) : '--'
    statCards[1].value = today.todayOrders != null ? formatInteger(today.todayOrders) : '--'
    statCards[2].value = today.todayRevenue != null ? Number(today.todayRevenue).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 }) : '--'
    statCards[3].value = today.newStudents != null ? formatInteger(today.newStudents) : '--'
    const changeKeys = ['visits', 'orders', 'revenue', 'newStudents']
    changeKeys.forEach((k, idx) => {
      const formatted = formatChange(changes[k])
      statCards[idx].change = formatted
      statCards[idx].changeType = formatted.startsWith('-') ? 'down' : 'up'
    })
  } catch (e) {
    statCards.forEach(c => { c.value = '--'; c.change = '--' })
  }
}

const loadChart = async () => {
  const days = chartType.value === 'month' ? 30 : 7
  let values = []
  let labels = []
  try {
    const data = ensureSuccess(await getGrantInfo({ days, types: '1' })) || {}
    values = Array.isArray(data.series?.[0]?.data) ? data.series[0].data.map(toNumber) : []
    labels = Array.isArray(data.xaxis?.[0]?.data) ? data.xaxis[0].data : []
  } catch (e) {}

  // 严格展示后端真实日期与数值，绝不伪造 10-08..10-14 模拟流量
  chartAllZero.value = !values.length || values.every(v => v === 0)
  chartData.value = labels.length
    ? labels.map((label, idx) => ({
        label,
        value: formatInteger(values[idx] ?? 0),
        raw: values[idx] ?? 0
      }))
    : values.map((val, idx) => ({
        label: `${idx + 1}日`,
        value: formatInteger(val),
        raw: val
      }))
}

const loadOrders = async () => {
  try {
    const data = ensureSuccess(await getOrderPage({ pageNo: 1, pageSize: 5 })) || {}
    const rows = Array.isArray(data.list) ? data.list : (data.rows || [])
    const normalized = (Array.isArray(rows) ? rows : []).map(normalizeOrder)
    recentOrders.value = normalized
    const rawRows = Array.isArray(rows) ? rows : []
    if (normalized.length) {
      activityStream.splice(
        0,
        activityStream.length,
        ...normalized.map((order, idx) => {
          const rawTime = rawRows[idx]?.createTime || rawRows[idx]?.payTime || ''
          const timeText = typeof rawTime === 'string' && rawTime.length >= 16
            ? rawTime.slice(5, 16)
            : '近期'
          return {
            time: timeText,
            title: `${getStatusText(order.status, order)} · ${order.userName}`,
            desc: `${order.courseName}（¥${Number(order.amount || 0).toFixed(2)}，订单 ${order.id}）`
          }
        })
      )
    } else {
      activityStream.splice(0, activityStream.length, {
        time: '实时',
        title: '暂无近期业务动态',
        desc: '当前尚未拉取到新的课程订单记录。'
      })
    }
  } catch (e) {
    recentOrders.value = []
    activityStream.splice(0, activityStream.length, {
      time: '实时',
      title: '业务动态暂不可用',
      desc: '拉取最近订单动态失败，请稍后刷新重试。'
    })
  }
}

const loadCourses = async () => {
  try {
    const data = ensureSuccess(await getTop10()) || {}
    const rows = Array.isArray(data.list) ? data.list : (data.rows || data.courses || [])
    hotCourses.value = Array.isArray(rows) ? rows : []
  } catch (e) {
    hotCourses.value = []
  }
}

const loadTodos = async () => {
  try {
    const [qRes, rRes] = await Promise.allSettled([
      getQuestionPage({ pageNum: 1, pageSize: 1, status: 0 }),
      getRefundPage({ pageNum: 1, pageSize: 1, status: 0 })
    ])
    const rTotal = rRes.status === 'fulfilled' ? (rRes.value?.data?.total ?? rRes.value?.total) : null
    const qTotal = qRes.status === 'fulfilled' ? (qRes.value?.data?.total ?? qRes.value?.total) : null
    if (rTotal != null) todoItems[0].count = Number(rTotal)
    if (qTotal != null) todoItems[3].count = Number(qTotal)
  } catch (e) {}
}

let motionCleanups = []

onMounted(async () => {
  loading.value = true
  await Promise.allSettled([loadToday(), loadChart(), loadOrders(), loadCourses(), loadTodos()])
  loading.value = false
  nextTick(() => {
    motionCleanups = [
      initOpticalTilt('.instrument-panel'),
      initMagneticButtons('.zw-btn-primary'),
      initScrollReveals('.stat-card, .chart-card, .recent-orders, .hot-courses, .todo-section')
    ]
  })
})

onUnmounted(() => {
  motionCleanups.forEach((fn) => fn && fn())
  motionCleanups = []
})
</script>

<style scoped lang="scss">
.dashboard-container { padding: 18px 20px 28px; min-height: 100%; }

.admin-dashboard-hero {
  margin-bottom: 22px;
  padding: 26px 28px;
  background: var(--surface);
  border: 1px solid var(--line-strong);
  border-radius: 18px;
  box-shadow: inset 0 1px 0 var(--specular), 0 10px 28px -18px rgba(24, 28, 32, 0.14);

  .hero-flex {
    display: grid;
    grid-template-columns: minmax(0, 1.15fr) minmax(0, 0.95fr);
    align-items: center;
    gap: 28px;
  }

  .hero-status-pill {
    display: inline-flex;
    align-items: center;
    gap: 8px;
    padding: 5px 13px;
    border-radius: 999px;
    background: var(--bg);
    border: 1px solid var(--line);
    font-size: 12px;
    color: var(--ink-muted);
    font-weight: 500;
    margin-bottom: 14px;
  }

  .hero-title {
    font-size: 26px;
    font-weight: 700;
    color: var(--ink);
    margin: 0 0 8px;
    letter-spacing: -0.025em;
    line-height: 1.25;
  }

  .hero-desc {
    font-size: 13.5px;
    color: var(--ink-muted);
    margin: 0 0 18px;
    line-height: 1.6;
  }

  .hero-actions-row {
    display: flex;
    gap: 10px;
    flex-wrap: wrap;
  }

  .zw-btn-primary {
    background: var(--accent);
    color: #F8F7F3;
    border: 1px solid var(--accent);
    padding: 9px 20px;
    border-radius: 999px;
    font-size: 13px;
    font-weight: 600;
    cursor: pointer;
    box-shadow: 0 5px 14px -5px rgba(36, 91, 99, 0.42);
    transition: transform 0.22s cubic-bezier(0.22, 1, 0.36, 1), background-color 0.2s ease;
    &:hover { background: var(--accent-hover); }
  }

  .zw-btn-ghost {
    background: var(--surface);
    color: var(--ink);
    border: 1px solid var(--line-strong);
    padding: 9px 18px;
    border-radius: 999px;
    font-size: 13px;
    font-weight: 500;
    cursor: pointer;
    transition: background-color 0.2s ease, border-color 0.2s ease, color 0.2s ease;
    &:hover { background: var(--surface-2); color: var(--accent); border-color: var(--accent-line); }
  }

  .admin-scope-card {
    background: var(--surface);
    border: 1px solid var(--line-strong);
    border-radius: 16px;
    overflow: hidden;
    box-shadow: inset 0 1px 0 var(--specular), 0 8px 20px -14px rgba(24, 28, 32, 0.14);
    cursor: pointer;
  }

  .scope-card-head {
    display: flex;
    justify-content: space-between;
    align-items: center;
    padding: 9px 14px;
    background: var(--surface-2);
    border-bottom: 1px solid var(--line);
    .scope-chip {
      font-family: var(--mono);
      font-size: 11.5px;
      font-weight: 700;
      color: var(--accent);
      background: var(--surface);
      border: 1px solid var(--accent-line);
      padding: 2px 10px;
      border-radius: 999px;
    }
    .scope-meta {
      font-size: 12px;
      color: var(--ink-muted);
    }
  }

  .scope-viewport {
    padding: 8px 12px 4px;
    background: var(--canvas-bg);
    .scope-svg { width: 100%; height: auto; display: block; }
  }

  .scope-status-bar {
    display: flex;
    justify-content: space-between;
    align-items: center;
    padding: 8px 14px;
    background: var(--signal-soft);
    border-top: 1px solid rgba(46, 125, 91, 0.16);
    .scope-status-text { font-size: 12px; font-weight: 600; color: var(--signal); }
    .scope-status-pill {
      font-family: var(--mono);
      font-size: 11px;
      font-weight: 600;
      color: var(--ink);
      background: var(--surface);
      border: 1px solid var(--line-strong);
      padding: 2px 9px;
      border-radius: 999px;
    }
  }
}

.stat-cards { display: grid; grid-template-columns: repeat(4, 1fr); gap: 18px; margin-bottom: 20px; }
.stat-card {
  border-radius: 14px;
  border: 1px solid var(--line);
  background: var(--surface);
  box-shadow: var(--shadow);
  transition: transform 0.25s cubic-bezier(0.22, 1, 0.36, 1), border-color 0.25s ease, box-shadow 0.25s ease;
  overflow: hidden;
  position: relative;
}
.stat-card::before {
  content: '';
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  height: 2.5px;
  background: var(--accent);
}
.stat-card:nth-child(1)::before { background: #245B63; }
.stat-card:nth-child(2)::before { background: #2E7D5B; }
.stat-card:nth-child(3)::before { background: #A96E24; }
.stat-card:nth-child(4)::before { background: #4A6572; }

.stat-card:hover {
  transform: translateY(-2px);
  box-shadow: var(--shadow-lg);
  border-color: var(--accent-line);
}
.stat-card :deep(.el-card__body) { padding: 18px 22px; }
.stat-card-top { display: flex; align-items: center; gap: 8px; margin-bottom: 8px; }
.stat-label-dot { width: 6px; height: 6px; border-radius: 50%; }
.stat-label { font-size: 13px; color: var(--ink-muted); font-weight: 500; }
.stat-value { font-size: 26px; font-weight: 700; color: var(--ink); line-height: 1.2; letter-spacing: -0.02em; margin-bottom: 10px; }
.stat-footer { display: flex; align-items: center; gap: 8px; padding-top: 10px; border-top: 1px solid var(--line); }
.stat-change { font-size: 12.5px; display: flex; align-items: center; gap: 3px; font-weight: 600; font-variant-numeric: tabular-nums; }
.stat-change.up { color: var(--signal); }
.stat-change.down { color: #B4413C; }
.stat-period { font-size: 11.5px; color: var(--ink-soft); }

.chart-section { margin-bottom: 20px; }
.chart-card {
  border-radius: 14px;
  border: 1px solid var(--line);
  background: var(--surface);
  box-shadow: var(--shadow);
}
.card-header { display: flex; justify-content: space-between; align-items: center; }
.chart-header-left { display: flex; flex-direction: column; gap: 2px; }
.chart-title { font-size: 15.5px; font-weight: 700; color: var(--ink); }
.chart-subtitle { font-size: 12.5px; color: var(--ink-muted); }

.svg-chart-container { padding: 12px 10px 6px; }
.chart-metrics-summary { display: flex; gap: 40px; margin-bottom: 16px; padding-bottom: 12px; border-bottom: 1px solid var(--line); }
.summary-item { display: flex; flex-direction: column; gap: 3px; }
.s-label { font-size: 12px; color: var(--ink-muted); font-weight: 500; }
.s-val { font-size: 18px; font-weight: 700; color: var(--ink); }

.svg-wrapper { width: 100%; height: 210px; }
.smooth-chart-svg { width: 100%; height: 100%; overflow: visible; }
.chart-dot {
  transition: all 0.2s;
  cursor: pointer;
  &:hover { r: 7; fill: #245B63; stroke: #FCFCFA; }
}

.chart-x-labels { display: flex; justify-content: space-between; padding: 10px 10px 0; font-size: 11.5px; color: var(--ink-muted); }
.chart-x-labels.month-labels .x-label-item:nth-child(even) { opacity: 0.5; }

.bottom-section { display: grid; grid-template-columns: minmax(0, 1.25fr) minmax(0, 0.75fr); gap: 20px; margin-bottom: 20px; }
.recent-orders, .hot-courses {
  min-width: 0;
  overflow: hidden;
  border-radius: 14px;
  border: 1px solid var(--line);
  background: var(--surface);
  box-shadow: var(--shadow);
}
.card-title { font-size: 15.5px; font-weight: 700; color: var(--ink); }
.price { color: var(--ink); font-weight: 600; font-size: 13.5px; }

.switch-tabs { display: flex; align-items: center; gap: 10px; }
.tab-btn { font-size: 14.5px; color: var(--ink-muted); font-weight: 500; cursor: pointer; transition: color 0.2s; }
.tab-btn.active { color: var(--ink); font-weight: 700; }
.tab-divider { color: var(--line-strong); }
.mini-live-dot { display: inline-block; width: 6px; height: 6px; border-radius: 50%; background: var(--signal); margin-right: 6px; }

.course-list { display: flex; flex-direction: column; gap: 10px; }
.course-item { display: flex; align-items: center; gap: 12px; padding: 10px 14px; background: var(--bg); border: 1px solid var(--line); border-radius: 10px; transition: background-color 0.2s, border-color 0.2s, transform 0.2s; }
.course-item:hover { background: var(--accent-soft); border-color: var(--accent-line); transform: translateX(2px); }
.course-rank { width: 24px; height: 24px; border-radius: 999px; background: var(--surface-2); color: var(--ink-muted); display: flex; align-items: center; justify-content: center; font-size: 12px; font-weight: 700; }
.course-rank.rank-1 { background: #A96E24; color: #FCFCFA; }
.course-rank.rank-2 { background: #245B63; color: #FCFCFA; }
.course-rank.rank-3 { background: #2E7D5B; color: #FCFCFA; }
.course-info { flex: 1; min-width: 0; }
.course-name { font-size: 13px; font-weight: 600; color: var(--ink); margin-bottom: 2px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.course-meta { display: flex; gap: 12px; font-size: 11.5px; color: var(--ink-soft); }
.course-price { font-size: 13.5px; }

.live-activity-stream { display: flex; flex-direction: column; gap: 12px; }
.activity-item { display: flex; gap: 12px; padding: 10px 14px; background: var(--bg); border: 1px solid var(--line); border-radius: 10px; }
.activity-time-col { display: flex; align-items: center; gap: 6px; width: 80px; flex-shrink: 0; }
.activity-dot { width: 6px; height: 6px; border-radius: 50%; background: var(--signal); }
.activity-time { font-size: 11.5px; color: var(--ink-muted); font-weight: 500; }
.activity-content-col { flex: 1; min-width: 0; }
.activity-title { font-size: 12.5px; font-weight: 600; color: var(--ink); margin-bottom: 2px; }
.activity-desc { font-size: 11.5px; color: var(--ink-muted); line-height: 1.4; }

.todo-section { border-radius: 14px; border: 1px solid var(--line); background: var(--surface); box-shadow: var(--shadow); }
.todo-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 16px; }
.todo-item { display: flex; align-items: center; gap: 12px; padding: 16px 20px; background: var(--bg); border: 1px solid var(--line); border-radius: 12px; cursor: pointer; transition: transform 0.22s cubic-bezier(0.22, 1, 0.36, 1), border-color 0.2s, background-color 0.2s; }
.todo-item:hover { background: var(--surface); border-color: var(--accent-line); transform: translateY(-2px); }
.todo-count { font-size: 24px; font-weight: 700; color: var(--accent); font-family: var(--mono); }
.todo-label { flex: 1; font-size: 13px; color: var(--ink); font-weight: 500; }
.todo-arrow { color: var(--ink-soft); font-size: 14px; }

.svg-wrapper {
  position: relative;
  width: 100%;
  height: 210px;
  cursor: crosshair;
}

.chart-telemetry-tooltip {
  position: absolute;
  pointer-events: none;
  background: rgba(29, 35, 42, 0.94);
  border: 1px solid rgba(255, 255, 255, 0.12);
  box-shadow: 0 10px 24px -6px rgba(24, 28, 32, 0.28);
  border-radius: 10px;
  padding: 8px 12px;
  color: #F8F7F3;
  z-index: 10;
  transition: left 0.08s ease-out, top 0.08s ease-out;

  .tooltip-header {
    display: flex;
    align-items: center;
    gap: 6px;
    font-size: 11px;
    color: #B4BCC6;
    margin-bottom: 3px;

    .tooltip-dot {
      width: 6px;
      height: 6px;
      border-radius: 50%;
      background: #6BB39B;
    }
  }

  .tooltip-body {
    display: flex;
    align-items: baseline;
    gap: 4px;

    .tooltip-num {
      font-size: 16px;
      font-weight: 700;
      color: #F8F7F3;
    }

    .tooltip-unit {
      font-size: 11px;
      color: #B4BCC6;
    }
  }

  .tooltip-footer {
    font-size: 10px;
    color: #6BB39B;
    margin-top: 2px;
  }
}

.ripple-ring {
  animation: pulse-ring 1.5s cubic-bezier(0.215, 0.61, 0.355, 1) infinite;
}

@keyframes pulse-ring {
  0% { r: 5; opacity: 0.8; }
  50% { r: 12; opacity: 0.2; }
  100% { r: 5; opacity: 0.8; }
}

</style>
