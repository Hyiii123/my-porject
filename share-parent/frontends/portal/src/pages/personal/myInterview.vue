<template>
  <div class="my-interview-container">
    <!-- 顶部概览与入口 -->
    <header class="mi-header">
      <div class="mi-header-left">
        <div class="mi-eyebrow">
          <span class="dot"></span>
          <span>面试档案与永久录音库</span>
        </div>
        <h2 class="mi-title">我的面试</h2>
        <p class="mi-desc">
          集中管理您的模拟面试场次、综合评分、诊断报告与永久存档的面试录音，随时回听复盘。
        </p>
      </div>
      <div class="mi-header-actions">
        <button type="button" class="mi-btn-ghost" @click="goToResume">管理简历</button>
        <button type="button" class="mi-btn-primary" @click="goToLobby">
          <span>开启新面试</span>
          <span aria-hidden="true">&rarr;</span>
        </button>
      </div>
    </header>

    <!-- 四格核心统计带 -->
    <section class="mi-kpi-grid">
      <div class="mi-kpi-card">
        <div class="kpi-label">筛选匹配场次</div>
        <div class="kpi-value mono-num">{{ total }}</div>
      </div>
      <div class="mi-kpi-card">
        <div class="kpi-label">当前页已完成</div>
        <div class="kpi-value mono-num">{{ completedCount }}</div>
      </div>
      <div class="mi-kpi-card">
        <div class="kpi-label">当前页最高分</div>
        <div class="kpi-value mono-num accent">{{ bestScoreText }}</div>
      </div>
      <div class="mi-kpi-card">
        <div class="kpi-label">当前页录音存档</div>
        <div class="kpi-value mono-num">
          {{ totalRecordingsCount }}
          <span class="kpi-sub">{{ formatDuration(totalRecordingsSeconds) }}</span>
        </div>
      </div>
    </section>

    <!-- 筛选与工具栏 -->
    <section class="mi-toolbar">
      <div class="filter-tabs">
        <button
          v-for="tab in statusTabs"
          :key="tab.value"
          type="button"
          class="filter-tab"
          :class="{ active: statusFilter === tab.value }"
          @click="handleStatusTabChange(tab.value)"
        >
          {{ tab.label }}
        </button>
      </div>
      <div class="toolbar-right">
        <label class="rec-only-toggle">
          <input v-model="onlyWithRecordings" type="checkbox" @change="handleRecFilterChange" />
          <span>仅看含录音</span>
        </label>
        <button type="button" class="mi-btn-text" @click="loadList">刷新</button>
      </div>
    </section>

    <!-- 面试场次列表 -->
    <section v-loading="loading" class="mi-list">
      <div v-if="!loading && filteredList.length === 0" class="mi-empty">
        <div class="empty-title">{{ sessions.length === 0 ? '暂无面试记录' : '当前筛选条件下暂无记录' }}</div>
        <p class="empty-desc">
          {{ sessions.length === 0
            ? '完成一场 AI 模拟面试或开启录音后，所有记录与永久音频都会自动汇总到这里。'
            : '您可以切换筛选标签或开启新一场模拟面试。' }}
        </p>
        <button v-if="sessions.length === 0" type="button" class="mi-btn-primary" @click="goToLobby">
          立即进入面试大厅
        </button>
      </div>

      <article v-for="item in filteredList" :key="item.id" class="mi-card">
        <div class="mi-card-main">
          <div class="mi-card-info">
            <div class="mi-card-top">
              <span class="mi-job">{{ item.targetJob || '技术模拟面试' }}</span>
              <span class="mi-status" :class="'st-' + (item.status || 1)">
                {{ getStatusText(item.status) }}
              </span>
              <span v-if="item.recordingCount > 0" class="mi-rec-chip mono-num">
                <span class="rec-dot"></span>
                <span>{{ item.recordingCount }} 段录音 · {{ formatDuration(item.totalRecordingSeconds) }}</span>
              </span>
            </div>

            <div class="mi-meta-row">
              <span>对标：{{ item.companyTarget || '大厂通用' }}</span>
              <span class="sep">·</span>
              <span>考官：{{ getInterviewerName(item.interviewerStyle) }}</span>
              <span class="sep">·</span>
              <span class="mono-num">轮次 {{ item.currentTurn || 1 }}/{{ item.totalTurns || 20 }}</span>
              <span v-if="item.durationSeconds" class="sep">·</span>
              <span v-if="item.durationSeconds" class="mono-num">耗时 {{ formatDuration(item.durationSeconds) }}</span>
            </div>

            <div class="mi-time-row">
              <span class="mono-num">创建于 {{ formatTime(item.createTime) }}</span>
              <span v-if="item.report" class="mi-offer-chip">
                {{ item.report.offerDecision }} · {{ item.report.levelMatch }}
              </span>
            </div>
          </div>

          <div class="mi-card-score">
            <template v-if="item.score != null && item.status === 2">
              <div class="score-num mono-num">{{ item.score }}</div>
              <div class="score-lbl">综合得分</div>
            </template>
            <template v-else>
              <div class="score-dash">--</div>
              <div class="score-lbl">{{ item.status === 1 ? '作答中' : '未评分' }}</div>
            </template>
          </div>
        </div>

        <footer class="mi-card-foot">
          <div class="foot-left">
            <button
              type="button"
              class="mi-link-btn"
              :class="{ active: expandedSessionId === String(item.id) }"
              @click="toggleRecordingsPanel(item)"
            >
              <span>{{ expandedSessionId === String(item.id) ? '收起录音' : `查看录音 (${item.recordingCount || 0})` }}</span>
            </button>
          </div>
          <div class="foot-right">
            <el-dropdown
              v-if="item.status === 2"
              trigger="click"
              @command="(cmd) => handleExportSessionReport(item, cmd)"
            >
              <button type="button" class="mi-btn-ghost mini" :disabled="exportingSessionId === String(item.id)">
                {{ exportingSessionId === String(item.id) ? '导出中…' : '导出报告 ▾' }}
              </button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="html">离线 HTML 报告（含雷达图）</el-dropdown-item>
                  <el-dropdown-item command="md">Markdown 文档（.md）</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
            <button type="button" class="mi-btn-del" @click="handleDeleteSession(item)">删除</button>
            <button
              type="button"
              class="mi-btn-action"
              @click="handleOpenSession(item)"
            >
              {{ item.status === 2 ? '查看诊断报告' : (item.status === 3 ? '回顾实录' : '回到考场') }}
            </button>
          </div>
        </footer>

        <!-- 展开的永久录音列表与内联播放器 -->
        <div v-if="expandedSessionId === String(item.id)" class="mi-rec-drawer">
          <div v-if="loadingRecMap[String(item.id)]" class="rec-loading">正在加载录音列表…</div>
          <div v-else-if="!recListMap[String(item.id)] || recListMap[String(item.id)].length === 0" class="rec-empty">
            该场次暂无录音存档。进入考场后点击底部「录音」即可永久保存面试音频。
          </div>
          <div v-else class="rec-items">
            <div v-for="rec in recListMap[String(item.id)]" :key="rec.id" class="rec-item">
              <div class="rec-item-head">
                <div class="rec-item-title-wrap">
                  <span class="rec-item-title">{{ rec.title || '面试录音' }}</span>
                  <span class="rec-source-tag">{{ rec.sourceType === 'mixed' ? '混音' : '麦克风' }}</span>
                  <span class="rec-meta mono-num">
                    {{ formatDuration(rec.durationSeconds) }} · {{ formatFileSize(rec.fileSize) }} · {{ formatTime(rec.createTime) }}
                  </span>
                </div>
                <div class="rec-item-actions">
                  <button
                    type="button"
                    class="rec-act-btn primary"
                    :disabled="loadingAudioId === String(rec.id)"
                    @click="playRecording(rec)"
                  >
                    {{ loadingAudioId === String(rec.id) ? '载入中…' : (audioUrlMap[String(rec.id)] ? '重新载入' : '播放录音') }}
                  </button>
                  <button
                    type="button"
                    class="rec-act-btn"
                    @click="downloadRecording(rec)"
                  >
                    下载
                  </button>
                  <button
                    type="button"
                    class="rec-act-btn danger"
                    @click="handleDeleteRecording(item, rec)"
                  >
                    删除
                  </button>
                </div>
              </div>
              <audio
                v-if="audioUrlMap[String(rec.id)]"
                :src="audioUrlMap[String(rec.id)]"
                controls
                class="rec-audio-player"
              ></audio>
            </div>
          </div>
        </div>
      </article>
    </section>

    <!-- 分页 -->
    <div v-if="total > pageSize" class="mi-pagination">
      <el-pagination
        v-model:current-page="pageNum"
        v-model:page-size="pageSize"
        :total="total"
        layout="prev, pager, next, total"
        background
        @current-change="loadList"
      />
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, onBeforeUnmount } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  getMyInterviews,
  getInterviewDetail,
  deleteInterviewSession,
  getInterviewRecordings,
  deleteInterviewRecording,
  fetchInterviewRecordingBlob
} from '@/api/interview.js'
import { getPersonaByValue } from '@/utils/interviewPersonas.js'
import { exportReportMarkdown, exportReportHtml } from '@/utils/interviewReportExport.js'

const router = useRouter()
const loading = ref(false)
const sessions = ref([])
const pageNum = ref(1)
const pageSize = ref(10)
const total = ref(0)
const statusFilter = ref('all')
const onlyWithRecordings = ref(false)

const expandedSessionId = ref('')
const exportingSessionId = ref('')
const loadingRecMap = reactive({})
const recListMap = reactive({})
const audioUrlMap = reactive({})
const loadingAudioId = ref('')

const statusTabs = [
  { label: '全部场次', value: 'all' },
  { label: '进行中', value: '1' },
  { label: '已完成', value: '2' },
  { label: '已终止', value: '3' }
]

const filteredList = computed(() => sessions.value)

const handleStatusTabChange = (val) => {
  statusFilter.value = val
  pageNum.value = 1
  loadList()
}

const handleRecFilterChange = () => {
  pageNum.value = 1
  loadList()
}

const completedCount = computed(() => sessions.value.filter(i => i.status === 2).length)

const bestScoreText = computed(() => {
  const scores = sessions.value.filter(i => i.status === 2 && i.score != null).map(i => Number(i.score))
  if (scores.length === 0) return '--'
  return String(Math.max(...scores))
})

const totalRecordingsCount = computed(() =>
  sessions.value.reduce((acc, item) => acc + (Number(item.recordingCount) || 0), 0)
)

const totalRecordingsSeconds = computed(() =>
  sessions.value.reduce((acc, item) => acc + (Number(item.totalRecordingSeconds) || 0), 0)
)

const getStatusText = (status) => {
  if (status === 2) return '已完成'
  if (status === 3) return '已终止'
  return '进行中'
}

const getInterviewerName = (style) => {
  return getPersonaByValue(style)?.shortName || 'AI 主考官'
}

const formatTime = (str) => {
  if (!str) return '--'
  return String(str).replace('T', ' ').slice(0, 16)
}

const formatDuration = (sec) => {
  const s = Math.max(0, Math.round(Number(sec) || 0))
  const m = Math.floor(s / 60)
  const r = s % 60
  return `${String(m).padStart(2, '0')}:${String(r).padStart(2, '0')}`
}

const formatFileSize = (bytes) => {
  const b = Number(bytes) || 0
  if (b < 1024) return `${b} B`
  if (b < 1024 * 1024) return `${(b / 1024).toFixed(1)} KB`
  return `${(b / (1024 * 1024)).toFixed(2)} MB`
}

const loadList = async () => {
  if (!sessionStorage.getItem('token')) return
  loading.value = true
  try {
    const params = { pageNum: pageNum.value, pageSize: pageSize.value }
    if (statusFilter.value !== 'all') {
      params.status = Number(statusFilter.value)
    }
    if (onlyWithRecordings.value) {
      params.hasRecording = true
    }
    const res = await getMyInterviews(params)
    if (res && res.code === 200) {
      sessions.value = res.rows || []
      total.value = Number(res.total || sessions.value.length)
    }
  } catch (err) {
    ElMessage.error(err.message || '加载面试档案失败')
  } finally {
    loading.value = false
  }
}

const toggleRecordingsPanel = async (session) => {
  const sid = String(session.id)
  if (expandedSessionId.value === sid) {
    expandedSessionId.value = ''
    return
  }
  expandedSessionId.value = sid
  loadingRecMap[sid] = true
  try {
    const res = await getInterviewRecordings(session.id)
    if (res && res.code === 200) {
      recListMap[sid] = Array.isArray(res.data) ? res.data : []
    }
  } catch (err) {
    ElMessage.error(err.message || '获取录音列表失败')
  } finally {
    loadingRecMap[sid] = false
  }
}

const playRecording = async (rec) => {
  const rid = String(rec.id)
  loadingAudioId.value = rid
  try {
    if (audioUrlMap[rid]) {
      URL.revokeObjectURL(audioUrlMap[rid])
      delete audioUrlMap[rid]
    }
    const blob = await fetchInterviewRecordingBlob(rec.id)
    audioUrlMap[rid] = URL.createObjectURL(blob)
  } catch (err) {
    ElMessage.error(err.message || '加载音频失败')
  } finally {
    loadingAudioId.value = ''
  }
}

const downloadRecording = async (rec) => {
  try {
    const blob = await fetchInterviewRecordingBlob(rec.id, { download: true })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    const ext = (rec.fileName && rec.fileName.includes('.'))
      ? rec.fileName.slice(rec.fileName.lastIndexOf('.'))
      : '.webm'
    a.href = url
    a.download = `${(rec.title || '面试录音').replace(/[\\/:*?"<>|]+/g, '_')}${ext}`
    document.body.appendChild(a)
    a.click()
    a.remove()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  } catch (err) {
    ElMessage.error(err.message || '下载录音失败')
  }
}

const handleDeleteRecording = async (session, rec) => {
  try {
    await ElMessageBox.confirm(`确定删除录音「${rec.title || '面试录音'}」吗？删除后无法恢复。`, '删除录音', {
      confirmButtonText: '确认删除',
      cancelButtonText: '取消',
      type: 'warning'
    })
    const res = await deleteInterviewRecording(rec.id)
    if (res && res.code === 200) {
      const rid = String(rec.id)
      if (audioUrlMap[rid]) {
        URL.revokeObjectURL(audioUrlMap[rid])
        delete audioUrlMap[rid]
      }
      const sid = String(session.id)
      recListMap[sid] = (recListMap[sid] || []).filter(r => String(r.id) !== rid)
      session.recordingCount = Math.max(0, (Number(session.recordingCount) || 1) - 1)
      session.totalRecordingSeconds = Math.max(0, (Number(session.totalRecordingSeconds) || 0) - (Number(rec.durationSeconds) || 0))
      ElMessage.success('录音已删除')
    } else {
      ElMessage.error(res?.msg || '删除录音失败')
    }
  } catch (e) {}
}

const handleDeleteSession = async (session) => {
  const recHint = session.recordingCount > 0 ? `该场次关联的 ${session.recordingCount} 段永久录音也会一并删除。` : ''
  try {
    await ElMessageBox.confirm(`确定删除「${session.targetJob}」这场面试记录吗？${recHint}`, '删除面试记录', {
      confirmButtonText: '确认删除',
      cancelButtonText: '取消',
      type: 'warning'
    })
    const res = await deleteInterviewSession(session.id)
    if (res && res.code === 200) {
      ElMessage.success('面试记录已删除')
      await loadList()
    } else {
      ElMessage.error(res?.msg || '删除失败')
    }
  } catch (e) {}
}

const handleExportSessionReport = async (item, cmd) => {
  exportingSessionId.value = String(item.id)
  try {
    const res = await getInterviewDetail(item.id)
    if (!res || res.code !== 200 || !res.data || !res.data.report) {
      ElMessage.warning(res?.msg || '该场次暂无可导出的诊断报告')
      return
    }
    const fn = cmd === 'md' ? exportReportMarkdown(res.data) : exportReportHtml(res.data)
    ElMessage.success(`已导出报告：${fn}`)
  } catch (err) {
    ElMessage.error(err.message || '导出报告失败')
  } finally {
    exportingSessionId.value = ''
  }
}

const handleOpenSession = (item) => {
  if (item.status === 2) {
    router.push({ name: 'interviewReport', params: { id: item.id } })
  } else if (item.status === 3) {
    router.push({ name: 'interviewReport', params: { id: item.id } })
  } else {
    router.push({ name: 'interviewRoom', params: { id: item.id } })
  }
}

const goToLobby = () => router.push({ name: 'interviewIndex' })
const goToResume = () => router.push('/personal/main/myResume')

onMounted(() => {
  loadList()
})

onBeforeUnmount(() => {
  Object.values(audioUrlMap).forEach(url => {
    try { URL.revokeObjectURL(url) } catch (e) {}
  })
})
</script>

<style scoped lang="scss">
.my-interview-container {
  color: #1D232A;
}

.mono-num {
  font-family: ui-monospace, SFMono-Regular, "JetBrains Mono", Menlo, Consolas, monospace;
  font-variant-numeric: tabular-nums;
}

.mi-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-end;
  gap: 20px;
  padding: 24px 26px;
  background: #FCFCFA;
  border: 1px solid #DDD8CD;
  border-radius: 14px;
  margin-bottom: 16px;
}

.mi-eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  font-weight: 600;
  color: #245B63;
  margin-bottom: 6px;
  .dot {
    width: 7px;
    height: 7px;
    border-radius: 50%;
    background: #2E7D5B;
  }
}

.mi-title {
  margin: 0 0 6px;
  font-size: 24px;
  font-weight: 800;
  letter-spacing: -0.02em;
  color: #1D232A;
}

.mi-desc {
  margin: 0;
  font-size: 13px;
  color: #646C75;
  line-height: 1.55;
}

.mi-header-actions {
  display: flex;
  gap: 10px;
  flex-shrink: 0;
}

.mi-btn-primary {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 9px 18px;
  border-radius: 9px;
  border: 1px solid #245B63;
  background: #245B63;
  color: #FFFFFF;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  transition: background 0.16s ease;
  &:hover { background: #1B464D; }
}

.mi-btn-ghost {
  padding: 9px 15px;
  border-radius: 9px;
  border: 1px solid #DDD8CD;
  background: #FCFCFA;
  color: #1D232A;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  &:hover { border-color: #245B63; color: #245B63; }
  &.mini {
    padding: 6px 11px;
    font-size: 12px;
    border-radius: 8px;
  }
}

.mi-kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 16px;
}

.mi-kpi-card {
  background: #FCFCFA;
  border: 1px solid #DDD8CD;
  border-radius: 12px;
  padding: 16px 18px;
  .kpi-label {
    font-size: 12px;
    color: #646C75;
    margin-bottom: 8px;
  }
  .kpi-value {
    font-size: 24px;
    font-weight: 800;
    color: #1D232A;
    line-height: 1.1;
    display: flex;
    align-items: baseline;
    gap: 8px;
    &.accent { color: #245B63; }
  }
  .kpi-sub {
    font-size: 12px;
    font-weight: 500;
    color: #646C75;
  }
}

.mi-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}

.filter-tabs {
  display: inline-flex;
  gap: 6px;
  background: #ECE9E1;
  padding: 4px;
  border-radius: 10px;
}

.filter-tab {
  border: none;
  background: transparent;
  padding: 6px 14px;
  border-radius: 7px;
  font-size: 13px;
  color: #555E68;
  cursor: pointer;
  font-weight: 500;
  &.active {
    background: #FCFCFA;
    color: #245B63;
    font-weight: 600;
    box-shadow: 0 1px 2px rgba(29, 35, 42, 0.08);
  }
}

.toolbar-right {
  display: flex;
  align-items: center;
  gap: 14px;
}

.rec-only-toggle {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: #555E68;
  cursor: pointer;
}

.mi-btn-text {
  border: none;
  background: transparent;
  color: #245B63;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  &:hover { text-decoration: underline; }
}

.mi-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 180px;
}

.mi-empty {
  background: #FCFCFA;
  border: 1px dashed #D3CCC0;
  border-radius: 14px;
  padding: 48px 24px;
  text-align: center;
  .empty-title {
    font-size: 16px;
    font-weight: 700;
    color: #1D232A;
    margin-bottom: 8px;
  }
  .empty-desc {
    font-size: 13px;
    color: #646C75;
    max-width: 440px;
    margin: 0 auto 18px;
    line-height: 1.6;
  }
}

.mi-card {
  background: #FCFCFA;
  border: 1px solid #DDD8CD;
  border-radius: 14px;
  overflow: hidden;
  transition: border-color 0.16s ease;
  &:hover { border-color: #B9C8CA; }
}

.mi-card-main {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 18px;
  padding: 18px 22px 14px;
}

.mi-card-info {
  flex: 1;
  min-width: 0;
}

.mi-card-top {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 8px;
}

.mi-job {
  font-size: 16px;
  font-weight: 700;
  color: #1D232A;
}

.mi-status {
  font-size: 11px;
  font-weight: 600;
  padding: 2px 9px;
  border-radius: 999px;
  &.st-1 { background: #F7EFE2; color: #A96E24; }
  &.st-2 { background: #E5F2EC; color: #2E7D5B; }
  &.st-3 { background: #ECEAE4; color: #646C75; }
}

.mi-rec-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 11px;
  font-weight: 600;
  padding: 2px 9px;
  border-radius: 999px;
  background: #FBECEB;
  color: #B4413C;
  .rec-dot {
    width: 6px;
    height: 6px;
    border-radius: 50%;
    background: #B4413C;
  }
}

.mi-meta-row,
.mi-time-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 12px;
  color: #646C75;
}

.mi-time-row {
  margin-top: 6px;
  .mi-offer-chip {
    background: #E3EFEF;
    color: #245B63;
    font-weight: 600;
    padding: 1px 8px;
    border-radius: 6px;
  }
}

.sep { color: #C9C2B4; }

.mi-card-score {
  min-width: 82px;
  text-align: center;
  padding: 10px 12px;
  border-radius: 10px;
  background: #F4F3EF;
  .score-num {
    font-size: 26px;
    font-weight: 800;
    color: #245B63;
    line-height: 1.05;
  }
  .score-dash {
    font-size: 20px;
    font-weight: 700;
    color: #A0A6AD;
    line-height: 1.15;
  }
  .score-lbl {
    font-size: 11px;
    color: #646C75;
    margin-top: 3px;
  }
}

.mi-card-foot {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding: 10px 22px;
  background: #F8F6F1;
  border-top: 1px solid #EAE6DC;
}

.foot-right {
  display: flex;
  align-items: center;
  gap: 10px;
}

.mi-link-btn {
  border: none;
  background: transparent;
  color: #245B63;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  padding: 4px 2px;
  &:hover, &.active { text-decoration: underline; }
}

.mi-btn-del {
  border: 1px solid transparent;
  background: transparent;
  color: #8A9099;
  font-size: 12px;
  cursor: pointer;
  padding: 5px 10px;
  border-radius: 7px;
  &:hover { color: #B4413C; background: #FBECEB; }
}

.mi-btn-action {
  padding: 6px 14px;
  border-radius: 8px;
  border: 1px solid #245B63;
  background: #FCFCFA;
  color: #245B63;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  &:hover { background: #245B63; color: #FFFFFF; }
}

.mi-rec-drawer {
  padding: 14px 22px 18px;
  background: #F4F3EF;
  border-top: 1px solid #E5E0D5;
}

.rec-loading,
.rec-empty {
  font-size: 13px;
  color: #646C75;
  padding: 6px 0;
}

.rec-items {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.rec-item {
  background: #FCFCFA;
  border: 1px solid #DDD8CD;
  border-radius: 10px;
  padding: 12px 14px;
}

.rec-item-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.rec-item-title-wrap {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  min-width: 0;
}

.rec-item-title {
  font-size: 13px;
  font-weight: 700;
  color: #1D232A;
}

.rec-source-tag {
  font-size: 11px;
  padding: 1px 7px;
  border-radius: 5px;
  background: #E3EFEF;
  color: #245B63;
  font-weight: 600;
}

.rec-meta {
  font-size: 12px;
  color: #646C75;
}

.rec-item-actions {
  display: flex;
  gap: 8px;
}

.rec-act-btn {
  padding: 4px 10px;
  border-radius: 6px;
  border: 1px solid #DDD8CD;
  background: #FCFCFA;
  color: #1D232A;
  font-size: 12px;
  cursor: pointer;
  &:hover { border-color: #245B63; color: #245B63; }
  &.primary {
    border-color: #245B63;
    background: #245B63;
    color: #FFFFFF;
    &:hover { background: #1B464D; }
  }
  &.danger:hover {
    border-color: #B4413C;
    color: #B4413C;
    background: #FBECEB;
  }
}

.rec-audio-player {
  width: 100%;
  height: 36px;
  margin-top: 10px;
}

.mi-pagination {
  margin-top: 18px;
  display: flex;
  justify-content: flex-end;
}

@media (max-width: 900px) {
  .mi-header { flex-direction: column; align-items: flex-start; }
  .mi-kpi-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
</style>
