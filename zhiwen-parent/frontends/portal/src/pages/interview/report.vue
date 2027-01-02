<template>
  <div class="interview-report-container" v-loading="loading">
    <!-- 顶部操作栏 -->
    <div class="report-top-bar">
      <button type="button" class="back-btn" @click="handleBack">
        &larr; 返回模拟面试大厅
      </button>
      <div class="report-actions">
        <el-dropdown trigger="click" @command="handleExportCommand">
          <button type="button" class="outline-btn">
            <span>导出报告 ▾</span>
          </button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="pdf">导出 PDF（打印级排版）</el-dropdown-item>
              <el-dropdown-item command="html">导出离线 HTML 报告（含雷达图）</el-dropdown-item>
              <el-dropdown-item command="md">导出 Markdown 文档（.md）</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
        <button type="button" class="primary-btn" @click="handleRestart">
          再来一场挑战
        </button>
      </div>
    </div>

    <div v-if="!loading && (reportData || sessionData.id)" class="report-content">
      <!-- 终局裁决书院级头卡（已完成展示终局裁决；已终止/未完成展示实录回顾卡片，杜绝白屏） -->
      <section v-if="reportData" class="decision-card" :class="getOfferClass(reportData.offerDecision)">
        <div class="decision-left">
          <div class="decision-meta-line">
            <span class="meta-job">{{ sessionData.targetJob }}</span>
            <span class="meta-dot">·</span>
            <span>{{ sessionData.companyTarget }}</span>
            <span class="meta-dot">·</span>
            <span class="mono-num">耗时 {{ formatDuration(sessionData.durationSeconds) }}</span>
          </div>
          <div class="decision-headline-row">
            <h1 class="decision-title">{{ reportData.offerDecision }}</h1>
            <span class="level-badge">{{ reportData.levelMatch }}</span>
          </div>
          <p class="decision-summary">{{ reportData.overallSummary }}</p>
        </div>

        <div class="decision-score-box">
          <div class="score-num mono-num">{{ sessionData.score !== undefined && sessionData.score !== null ? sessionData.score : 0 }}</div>
          <div class="score-label">综合得分</div>
        </div>
      </section>

      <section v-else class="decision-card offer-weak">
        <div class="decision-left">
          <div class="decision-meta-line">
            <span class="meta-job">{{ sessionData.targetJob || '技术模拟面试' }}</span>
            <span class="meta-dot">·</span>
            <span>{{ sessionData.companyTarget || '大厂通用' }}</span>
            <span class="meta-dot">·</span>
            <span class="mono-num">耗时 {{ formatDuration(sessionData.durationSeconds) }}</span>
          </div>
          <div class="decision-headline-row">
            <h1 class="decision-title">{{ sessionData.status === 3 ? '场次已提前终止' : '面试尚未交卷' }}</h1>
            <span class="level-badge">问答与录音实录</span>
          </div>
          <p class="decision-summary">
            {{ sessionData.status === 3
              ? '本场面试尚未生成终局 Offer 诊断报告，但已保留全部逐轮问答实录与永久录音存档，可随时回听复盘。'
              : '该场次仍处于进行中，可返回考场继续作答并生成完整诊断报告。' }}
          </p>
        </div>
        <button
          v-if="sessionData.status === 1"
          type="button"
          class="primary-btn"
          @click="router.push({ name: 'interviewRoom', params: { id: sessionData.id } })"
        >
          回到考场继续作答
        </button>
      </section>

      <!-- 主考官终局寄语条（按真实出题考官匹配头像、称谓与音色） -->
      <section v-if="reportData" class="taffy-note-strip">
        <div class="taffy-avatar-wrap">
          <img
            :src="reportPersonaAvatar"
            class="taffy-img"
            :alt="reportPersonaMeta.shortName"
          />
        </div>
        <div class="taffy-message-wrap">
          <div class="taffy-header">
            <div class="taffy-name-row">
              <span class="name">{{ reportPersonaMeta.shortName }} · 终局诊断寄语</span>
              <span class="role-pill">{{ reportPersonaMeta.role }}</span>
            </div>
            <button type="button" class="voice-btn" :class="{ playing: isPlayingTaffyVoice }" @click="toggleTaffyReportVoice">
              <span>{{ isPlayingTaffyVoice ? '暂停朗读' : '朗读寄语' }}</span>
            </button>
          </div>
          <div class="taffy-quote">“{{ taffyQuoteText }}”</div>
        </div>
      </section>

      <!-- 本场面试永久录音回放 -->
      <section class="arch-card section-spacer rec-archive-card">
        <header class="card-head">
          <div style="display:flex;align-items:center;gap:10px;">
            <h2 class="head-title">本场面试永久录音</h2>
            <span class="head-badge mono-num">{{ savedRecordings.length }} 段存档</span>
          </div>
          <span class="head-sub">音频永久归档至服务器存储卷，支持在线拖动回放与本地下载</span>
        </header>

        <div v-if="savedRecordings.length === 0" class="rec-archive-empty">
          本场面试未录制音频。下次进入考场时，点击底部「录音」即可自动永久存档。
        </div>
        <div v-else class="rec-archive-list">
          <div v-for="rec in savedRecordings" :key="rec.id" class="rec-archive-item">
            <div class="rec-archive-row">
              <div class="rec-archive-meta">
                <span class="rec-title">{{ rec.title || '面试录音' }}</span>
                <span class="rec-tag">{{ rec.sourceType === 'mixed' ? '混音' : '麦克风' }}</span>
                <span class="mono-num rec-sub">
                  {{ formatRecDuration(rec.durationSeconds) }} · {{ formatFileSize(rec.fileSize) }} · {{ formatRecTime(rec.createTime) }}
                </span>
              </div>
              <div class="rec-archive-actions">
                <button
                  type="button"
                  class="outline-btn mini"
                  :disabled="loadingAudioId === String(rec.id)"
                  @click="playRecording(rec)"
                >
                  {{ loadingAudioId === String(rec.id) ? '载入中…' : (audioUrlMap[String(rec.id)] ? '重新载入' : '播放录音') }}
                </button>
                <button type="button" class="outline-btn mini" @click="downloadRecording(rec)">下载</button>
                <button type="button" class="outline-btn mini danger" @click="handleDeleteRecording(rec)">删除</button>
              </div>
            </div>
            <audio
              v-if="audioUrlMap[String(rec.id)]"
              :src="audioUrlMap[String(rec.id)]"
              controls
              class="rec-archive-audio"
            ></audio>
          </div>
        </div>
      </section>

      <!-- 主体双栏：左六维胜任力雷达 + 右亮点短板与 STAR 重塑 -->
      <div v-if="reportData" class="report-grid">
        <section class="arch-card radar-card">
          <header class="card-head">
            <h2 class="head-title">全维胜任力评估</h2>
            <span class="head-badge">六维模型</span>
          </header>

          <div class="radar-wrapper">
            <svg viewBox="0 0 400 350" class="radar-svg">
              <polygon
                v-for="level in [0.2, 0.4, 0.6, 0.8, 1.0]"
                :key="level"
                :points="getWebPoints(level)"
                class="radar-grid-polygon"
              />
              <line
                v-for="(axis, index) in axes"
                :key="index"
                x1="200"
                y1="175"
                :x2="getVertex(index, 1.0).x"
                :y2="getVertex(index, 1.0).y"
                class="radar-axis-line"
              />
              <polygon :points="radarPoints" class="radar-data-polygon" />
              <circle
                v-for="(pt, idx) in radarDataCoords"
                :key="'pt-' + idx"
                :cx="pt.x"
                :cy="pt.y"
                r="4"
                class="radar-point-circle"
              />
              <text
                v-for="(axis, index) in axes"
                :key="'label-' + index"
                :x="getLabelCoord(index).x"
                :y="getLabelCoord(index).y"
                class="radar-label"
                text-anchor="middle"
              >
                {{ axis.name }} ({{ radarScores[axis.key] ?? 75 }})
              </text>
            </svg>
          </div>

          <!-- 数值进度明细条 -->
          <div class="dim-bars">
            <div v-for="axis in axes" :key="'bar-' + axis.key" class="dim-bar-item">
              <div class="dim-bar-top">
                <span>{{ axis.name }}</span>
                <span class="mono-num dim-val">{{ radarScores[axis.key] ?? 75 }}</span>
              </div>
              <div class="dim-track">
                <div class="dim-fill" :style="{ width: (radarScores[axis.key] ?? 75) + '%' }"></div>
              </div>
            </div>
          </div>
        </section>

        <section class="arch-card summary-card">
          <header class="card-head">
            <h2 class="head-title">亮点剖析与 STAR 话术重塑</h2>
            <span class="head-badge green">委员会联合裁定</span>
          </header>

          <div class="summary-body">
            <div class="diagnostic-split">
              <div class="diagnostic-box strengths">
                <div class="diag-title">核心竞争优势</div>
                <div class="diag-content">{{ reportData.coreStrengths }}</div>
              </div>
              <div class="diagnostic-box weaknesses">
                <div class="diag-title">待补强与失分点</div>
                <div class="diag-content">{{ reportData.criticalWeaknesses }}</div>
              </div>
            </div>

            <div class="speech-block">
              <div class="speech-block-title">大厂 STAR 标杆回答重塑示范</div>
              <pre class="speech-content">{{ formattedSpeechRefactoring }}</pre>
            </div>
          </div>
        </section>
      </div>

      <!-- 定向推荐补强课程 -->
      <section v-if="reportData" class="arch-card section-spacer">
        <header class="card-head">
          <h2 class="head-title">定向补强课程与专项训练</h2>
          <span class="head-sub">点击卡片直达站内对应技术方向课程</span>
        </header>
        <div class="course-list">
          <div
            v-for="(course, idx) in parsedCourses"
            :key="idx"
            class="course-card"
            @click="handleJumpCourse(course)"
          >
            <div class="course-badge mono-num">专项 0{{ idx + 1 }}</div>
            <div class="course-name">{{ course }}</div>
            <div class="course-footer">
              <span class="tag">大厂实战专项</span>
              <span class="jump-link">前往学习 &rarr;</span>
            </div>
          </div>
        </div>
      </section>

      <!-- 逐轮问答实录 -->
      <section class="arch-card">
        <header class="card-head">
          <h2 class="head-title">本场面试问答逐轮复盘</h2>
          <span class="head-sub mono-num">共 {{ sessionData.turns?.length || 0 }} 轮实录</span>
        </header>
        <el-collapse v-model="activeTurns" class="transcript-collapse">
          <el-collapse-item
            v-for="turn in sessionData.turns"
            :key="turn.id"
            :name="turn.turnNum"
          >
            <template #title>
              <div class="turn-title-row">
                <span class="stage-pill" :class="'st-' + (turn.stage || 1)">{{ turn.stageName || ('第 ' + turn.turnNum + ' 题') }}</span>
                <span v-if="turn.depthLevel" class="depth-pill mono-num">L{{ turn.depthLevel }}</span>
                <span class="turn-dimension">{{ turn.dimension }}</span>
                <span class="turn-score mono-num">{{ turn.turnScore || 0 }} 分</span>
              </div>
            </template>
            <div class="turn-detail-box">
              <div class="row">
                <span class="label">问</span>
                <span class="text q">{{ turn.question }}</span>
              </div>
              <div class="row">
                <span class="label">答</span>
                <span class="text a">{{ turn.userAnswer || '（未作答）' }}</span>
              </div>
              <div v-if="turn.aiFeedback" class="row feedback-row">
                <span class="label">评</span>
                <span class="text f">{{ turn.aiFeedback }}</span>
              </div>
              <div v-if="turn.standardReference" class="row standard-ref-row">
                <span class="label ref-label">标杆思路</span>
                <div class="text standard-ref-content">
                  <pre>{{ formatStandardReference(turn.standardReference) }}</pre>
                </div>
              </div>
            </div>
          </el-collapse-item>
        </el-collapse>
      </section>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, onUnmounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  getInterviewDetail,
  deleteInterviewRecording,
  fetchInterviewRecordingBlob
} from '@/api/interview.js'
import {
  exportReportMarkdown,
  exportReportHtml
} from '@/utils/interviewReportExport.js'
import { getPersonaByValue } from '@/utils/interviewPersonas.js'

const route = useRoute()
const router = useRouter()
const sessionId = route.params.id || route.query.id

const loading = ref(true)
const sessionData = ref({})
const reportData = ref(null)
const activeTurns = ref([1])
const isPlayingTaffyVoice = ref(false)
const savedRecordings = ref([])
const audioUrlMap = reactive({})
const loadingAudioId = ref('')

const formatRecDuration = (sec) => {
  const s = Math.max(0, Math.round(Number(sec) || 0))
  return `${String(Math.floor(s / 60)).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`
}

const formatFileSize = (bytes) => {
  const b = Number(bytes) || 0
  if (b < 1024) return `${b} B`
  if (b < 1024 * 1024) return `${(b / 1024).toFixed(1)} KB`
  return `${(b / (1024 * 1024)).toFixed(2)} MB`
}

const formatRecTime = (t) => (t ? String(t).replace('T', ' ').slice(0, 16) : '--')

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
    ElMessage.error(err.message || '加载录音失败')
  } finally {
    loadingAudioId.value = ''
  }
}

const downloadRecording = async (rec) => {
  try {
    const blob = await fetchInterviewRecordingBlob(rec.id, { download: true })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    const ext = rec.fileName && rec.fileName.includes('.') ? rec.fileName.slice(rec.fileName.lastIndexOf('.')) : '.webm'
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

const handleDeleteRecording = async (rec) => {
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
      savedRecordings.value = savedRecordings.value.filter(r => String(r.id) !== rid)
      ElMessage.success('录音已删除')
    } else {
      ElMessage.error(res?.msg || '删除录音失败')
    }
  } catch (e) {}
}

const reportPersonaMeta = computed(() => {
  const switchedStyle = typeof sessionStorage !== 'undefined' && sessionId
    ? sessionStorage.getItem(`interview_active_persona_${sessionId}`)
    : ''
  return getPersonaByValue(switchedStyle || sessionData.value?.interviewerStyle || 'taffy')
})
const isTaffyReportPersona = computed(() => reportPersonaMeta.value.value === 'taffy')
const reportPersonaAvatar = computed(() => {
  if (isTaffyReportPersona.value) {
    return (sessionData.value?.score ?? 0) >= 80 ? '/avatar/taffy/v3/taffy_cheer.webp?v=4' : '/avatar/taffy/v3/taffy_active.webp?v=4'
  }
  return reportPersonaMeta.value.avatar
})

const taffyQuoteText = computed(() => {
  const score = sessionData.value?.score ?? 0
  if (isTaffyReportPersona.value) {
    if (score >= 85) {
      return `哼，虽然你刚才表现得还马马虎虎，但既然能抗住本考官的连环深度追问、拿到 ${score} 分的高分，就勉强算你出师啦！以后进了大厂可别给塔菲丢脸喵~！`
    }
    if (score >= 60) {
      return `及格啦！拿到 ${score} 分还算过得去，但架构深度和并发边界还有不少盲点哦！塔菲已经把失分剖析整理在下方了，赶紧去闭关补强喵！`
    }
    return `笨蛋！才拿了 ${score} 分，底层原理还是不够扎实呀！不过别灰心，复盘是变强的开始，认真看完下面的错题分析，下次一定要通关喵！`
  }
  if (score >= 85) {
    return `本次综合得分 ${score} 分，技术深度与工程表达均达到了较高水准，建议继续保持并在项目复盘中巩固边界取舍。`
  }
  if (score >= 60) {
    return `本次得分 ${score} 分，已具备核心岗位基础，但并发边界与系统权衡仍有提升空间，请对照下方失分点针对性补强。`
  }
  return `本次得分 ${score} 分，底层原理与完整项目推演还需夯实。请重点复盘下方标杆思路并配合录音回听梳理表达逻辑。`
})

const toggleTaffyReportVoice = () => {
  if (!('speechSynthesis' in window)) {
    ElMessage.info(taffyQuoteText.value)
    return
  }

  if (isPlayingTaffyVoice.value) {
    window.speechSynthesis.cancel()
    isPlayingTaffyVoice.value = false
    return
  }

  window.speechSynthesis.cancel()
  const utterance = new SpeechSynthesisUtterance(taffyQuoteText.value)
  utterance.lang = 'zh-CN'
  utterance.rate = reportPersonaMeta.value.voiceRate || 1.02
  utterance.pitch = reportPersonaMeta.value.voicePitch || 1.0

  const voices = window.speechSynthesis.getVoices()
  const zhVoices = voices.filter(v => v.lang && v.lang.includes('zh'))
  const profile = reportPersonaMeta.value.voiceProfile || 'female-warm'
  const pickedVoice = profile.startsWith('male')
    ? (zhVoices.find(v => v.name.includes('Yunyang') || v.name.includes('Yunxi') || v.name.includes('Yunjian') || v.name.includes('Kangkang')) || zhVoices[0])
    : (zhVoices.find(v => v.name.includes('Xiaoxiao') || v.name.includes('Xiaoyi') || v.name.includes('Natural')) || zhVoices[0])
  if (pickedVoice) utterance.voice = pickedVoice

  utterance.onstart = () => {
    isPlayingTaffyVoice.value = true
  }

  utterance.onend = () => {
    isPlayingTaffyVoice.value = false
  }

  utterance.onerror = () => {
    isPlayingTaffyVoice.value = false
  }

  window.speechSynthesis.speak(utterance)
}

const getStageTagType = (stage) => {
  if (stage === 1) return 'info'
  if (stage === 2) return 'primary'
  if (stage === 3) return 'warning'
  return 'primary'
}

// 六维雷达参数：根据目标岗位赛道自适应维度名称 (BUG-53)
const axes = computed(() => {
  const job = (sessionData.value?.targetJob || '').toLowerCase()
  let coreName = 'Java核心并发'
  let archName = '系统设计架构'
  let storageName = '存储与数据库'
  let distName = '分布式高并发'

  if (job.includes('前端') || job.includes('web') || job.includes('vue') || job.includes('react')) {
    coreName = 'Web前端核心'
    archName = '前端工程架构'
    storageName = '浏览器存储管线'
    distName = '跨端与离线方案'
  } else if (job.includes('go') || job.includes('golang') || job.includes('c++') || job.includes('系统') || job.includes('高性能')) {
    coreName = '系统并发与调度'
    archName = '高性能系统设计'
    storageName = '存储引擎与I/O'
    distName = '分布式共识网络'
  } else if (job.includes('ai') || job.includes('算法') || job.includes('大模型') || job.includes('llm') || job.includes('python')) {
    coreName = 'Transformer机制'
    archName = '大模型架构设计'
    storageName = '向量检索与RAG'
    distName = '分布式训练推理'
  } else if (job.includes('数仓') || job.includes('数据') || job.includes('flink') || job.includes('spark')) {
    coreName = '流批一体计算'
    archName = '数据架构治理'
    storageName = '湖仓一体与存储'
    distName = '海量分布式调度'
  } else if (job.includes('sre') || job.includes('运维') || job.includes('云原生') || job.includes('k8s')) {
    coreName = 'Linux与容器底层'
    archName = '云原生微服务'
    storageName = '持久化存储卷'
    distName = '集群治理可观测'
  } else if (job.includes('测试') || job.includes('qa') || job.includes('安全')) {
    coreName = '自动化与质量门禁'
    archName = '全链路压测设计'
    storageName = '数据Mock与注入'
    distName = '安全攻防与混沌'
  }

  return [
    { key: 'core', name: coreName },
    { key: 'architecture', name: archName },
    { key: 'storage', name: storageName },
    { key: 'distributed', name: distName },
    { key: 'coding', name: '算法代码工程' },
    { key: 'communication', name: '沟通与表达' }
  ]
})

const radarScores = computed(() => {
  if (!reportData.value || !reportData.value.radarData) {
    return { core: 85, architecture: 78, storage: 82, distributed: 75, coding: 88, communication: 80 }
  }
  let raw = {}
  try {
    if (typeof reportData.value.radarData === 'string') {
      raw = JSON.parse(reportData.value.radarData)
    } else {
      raw = reportData.value.radarData || {}
    }
  } catch (e) {
    raw = {}
  }
  // BUG-36: 容错映射大模型可能输出的替代字段名；数值条与标签忠实展示后端 0~100 真值（多边形顶点下限仍由 radarDataCoords 兜底以防塌陷）
  const getVal = (...keys) => {
    for (const k of keys) {
      if (raw[k] !== undefined && raw[k] !== null) {
        const num = Number(raw[k])
        if (!isNaN(num)) return Math.max(0, Math.min(100, Math.round(num)))
      }
    }
    return 75
  }
  return {
    core: getVal('core', 'javaCore', 'coreTech', 'fundamental'),
    architecture: getVal('architecture', 'arch', 'systemDesign', 'design'),
    storage: getVal('storage', 'db', 'database', 'io'),
    distributed: getVal('distributed', 'dist', 'highConcurrency', 'cluster'),
    coding: getVal('coding', 'algorithm', 'code', 'problemSolving'),
    communication: getVal('communication', 'comm', 'expression', 'softSkill')
  }
})

// BUG-37: 转义字面量 \n 字符以保证 STAR 示范话术正常换行呈现
const formattedSpeechRefactoring = computed(() => {
  const text = reportData.value?.speechRefactoring || ''
  return text.replace(/\\n/g, '\n')
})

// 清洗标杆思路中题库来源的 HTML 实体转义与原始 Markdown 代码围栏（纯文本渲染在 <pre> 中，零 XSS 风险）
const formatStandardReference = (raw) => {
  if (!raw) return ''
  return String(raw)
    .replace(/\\n/g, '\n')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&amp;/g, '&')
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'")
    .replace(/```[a-zA-Z0-9_-]*\n?/g, '')
    .replace(/\*\*(.*?)\*\*/g, '$1')
    .trim()
}

// 计算 SVG 顶点
const centerX = 200
const centerY = 175
const radius = 110

const getVertex = (index, scale) => {
  const angle = (Math.PI * 2 / axes.value.length) * index - Math.PI / 2
  const r = radius * scale
  return {
    x: centerX + r * Math.cos(angle),
    y: centerY + r * Math.sin(angle)
  }
}

const getWebPoints = (level) => {
  return axes.value.map((_, i) => {
    const pt = getVertex(i, level)
    return `${pt.x},${pt.y}`
  }).join(' ')
}

const radarDataCoords = computed(() => {
  return axes.value.map((axis, i) => {
    const val = radarScores.value[axis.key] ?? 75
    const scale = Math.max(0.1, Math.min(val / 100, 1.0))
    return getVertex(i, scale)
  })
})

const radarPoints = computed(() => {
  return radarDataCoords.value.map(pt => `${pt.x},${pt.y}`).join(' ')
})

const getLabelCoord = (index) => {
  const angle = (Math.PI * 2 / axes.value.length) * index - Math.PI / 2
  const r = radius + 24
  return {
    x: centerX + r * Math.cos(angle),
    y: centerY + r * Math.sin(angle) + 4
  }
}

const parsedCourses = computed(() => {
  if (!reportData.value || !reportData.value.recommendedCourses) {
    return ['《高并发分布式系统实战》', '《深入理解 Java 虚拟机》', '《MySQL 实战 45 讲》']
  }
  try {
    let courses = reportData.value.recommendedCourses
    if (typeof courses === 'string') {
      courses = JSON.parse(courses)
    }
    if (Array.isArray(courses) && courses.length > 0) {
      return courses.map(c => String(c).trim())
    }
  } catch (e) {
    const rawStr = String(reportData.value.recommendedCourses)
    const list = rawStr.split(/[\n,，]+/).map(s => s.trim()).filter(s => s.length > 1)
    if (list.length > 0) return list
  }
  return ['《高并发分布式系统实战》', '《JVM 深度剖析与调优》']
})

const getOfferClass = (decision) => {
  if (!decision) return 'offer-hire'
  const lower = decision.toLowerCase()
  if (lower.includes('strong')) return 'offer-strong'
  if (lower.includes('hire')) return 'offer-hire'
  if (lower.includes('weak')) return 'offer-weak'
  return 'offer-reject'
}

const formatDuration = (seconds) => {
  if (!seconds) return '0 分钟'
  const mins = Math.ceil(seconds / 60)
  return `${mins} 分钟`
}

const loadData = async () => {
  try {
    loading.value = true
    const res = await getInterviewDetail(sessionId)
    if (res && res.code === 200 && res.data) {
      sessionData.value = res.data
      reportData.value = res.data.report
      savedRecordings.value = Array.isArray(res.data.recordings) ? res.data.recordings : []
      if (!res.data.report && res.data.status === 2) {
        ElMessage.info('大厂委员会正在终局核验报告，请稍候刷新...')
      }
    } else if (res && res.code !== 200) {
      ElMessage.error(res.msg || '加载诊断报告失败')
    }
  } catch (err) {
    ElMessage.error('加载诊断报告失败：' + (err.message || '网络错误'))
  } finally {
    loading.value = false
  }
}

const handlePrint = async () => {
  const allTurnNums = (sessionData.value?.turns || []).map(t => t.turnNum).filter(n => n != null)
  const prev = [...activeTurns.value]
  activeTurns.value = allTurnNums
  await new Promise(r => setTimeout(r, 180))
  window.print()
  setTimeout(() => {
    activeTurns.value = prev
  }, 500)
}

const handleExportCommand = (cmd) => {
  if (!sessionData.value?.id && !reportData.value) {
    ElMessage.warning('场次数据尚未加载完成，暂无法导出')
    return
  }
  const payload = {
    ...sessionData.value,
    report: reportData.value || {
      offerDecision: sessionData.value?.status === 3 ? '已提前终止（仅实录）' : '进行中（仅实录）',
      levelMatch: '',
      overallSummary: '本场次尚未生成终局诊断报告，以下为完整问答实录与录音索引。'
    },
    recordings: savedRecordings.value
  }
  if (cmd === 'pdf') {
    handlePrint()
    return
  }
  if (cmd === 'html') {
    const fn = exportReportHtml(payload)
    ElMessage.success(`已导出离线报告：${fn}`)
    return
  }
  if (cmd === 'md') {
    const fn = exportReportMarkdown(payload)
    ElMessage.success(`已导出 Markdown 报告：${fn}`)
  }
}

const handleRestart = () => {
  router.push({ name: 'interviewIndex' })
}

const handleBack = () => {
  router.push({ name: 'interviewIndex' })
}

const COURSE_KEYWORDS = [
  'JVM', 'MySQL', 'Redis', 'Spring', 'Kafka', 'RocketMQ', 'Flink', 'Kubernetes', 'K8s',
  'Docker', 'Linux', 'Vue', 'React', 'Go', 'C++', 'Python', 'Java', 'RAG', 'Agent',
  '大模型', '高并发', '微服务', '分布式', '算法', '前端', '压测', '安全', '架构'
]

const handleJumpCourse = (course) => {
  const clean = (course || '').replace(/[《》]/g, '').trim()
  const matched = COURSE_KEYWORDS.find(k => clean.toLowerCase().includes(k.toLowerCase()))
  const kw = matched || clean.slice(0, 8)
  router.push({ path: '/search/index', query: kw ? { keyword: kw } : {} })
}

onMounted(() => {
  loadData()
})

onUnmounted(() => {
  if ('speechSynthesis' in window) {
    window.speechSynthesis.cancel()
  }
  Object.values(audioUrlMap).forEach(url => {
    try { URL.revokeObjectURL(url) } catch (e) {}
  })
})
</script>

<style scoped>
/* ==================== 方案 A：清雅书院 · 终局诊断报告 ==================== */
.interview-report-container {
  max-width: 1180px;
  margin: 22px auto 64px;
  padding: 0 20px;
  color: #1B2026;
}

.mono-num {
  font-family: ui-monospace, SFMono-Regular, "JetBrains Mono", Menlo, Consolas, monospace;
  font-variant-numeric: tabular-nums;
}

.report-top-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 18px;
}

.back-btn {
  border: none;
  background: transparent;
  color: #646C75;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  padding: 6px 8px;
  border-radius: 8px;
}

.back-btn:hover {
  background: #EAE6DC;
  color: #1B2026;
}

.report-actions {
  display: flex;
  gap: 10px;
}

.outline-btn {
  padding: 8px 15px;
  border-radius: 9px;
  border: 1px solid #DDD8CD;
  background: #FCFCFA;
  color: #1B2026;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
}

.outline-btn:hover {
  border-color: #1F5A62;
  color: #1F5A62;
}

.primary-btn {
  padding: 8px 16px;
  border-radius: 9px;
  border: 1px solid #1F5A62;
  background: #1F5A62;
  color: #FFFFFF;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
}

.primary-btn:hover {
  background: #17464D;
}

/* 终局裁决头卡 */
.decision-card {
  background: #FCFCFA;
  border: 1px solid #DDD8CD;
  border-left: 4px solid #1F5A62;
  border-radius: 14px;
  padding: 26px 30px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 24px;
  margin-bottom: 16px;
}

.decision-card.offer-strong { border-left-color: #2E7D5B; }
.decision-card.offer-hire { border-left-color: #1F5A62; }
.decision-card.offer-weak { border-left-color: #A86B22; }
.decision-card.offer-reject { border-left-color: #B4413C; }

.decision-left {
  flex: 1;
  min-width: 0;
}

.decision-meta-line {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: #646C75;
  margin-bottom: 10px;
}

.meta-job {
  color: #1F5A62;
  font-weight: 600;
}

.meta-dot {
  color: #C9C2B4;
}

.decision-headline-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 10px;
}

.decision-title {
  font-size: 32px;
  font-weight: 800;
  margin: 0;
  color: #1B2026;
  letter-spacing: -0.02em;
}

.level-badge {
  font-size: 13px;
  font-weight: 600;
  padding: 4px 12px;
  border-radius: 999px;
  background: #E5F2EC;
  color: #2E7D5B;
}

.decision-card.offer-weak .level-badge {
  background: #F7EFE2;
  color: #A86B22;
}

.decision-card.offer-reject .level-badge {
  background: #FBECEB;
  color: #B4413C;
}

.decision-summary {
  margin: 0;
  font-size: 13px;
  color: #555E68;
  line-height: 1.65;
  max-width: 720px;
}

.decision-score-box {
  min-width: 112px;
  padding: 16px 22px;
  border-radius: 12px;
  background: #E3EFEF;
  text-align: center;
  flex-shrink: 0;
}

.decision-score-box .score-num {
  font-size: 36px;
  font-weight: 800;
  color: #1F5A62;
  line-height: 1.05;
}

.decision-score-box .score-label {
  font-size: 12px;
  color: #55616A;
  margin-top: 4px;
}

/* 塔菲暖调寄语条 */
.taffy-note-strip {
  display: flex;
  align-items: center;
  gap: 16px;
  background: #FAF8F3;
  border: 1px solid #DDD8CD;
  border-radius: 14px;
  padding: 14px 20px;
  margin-bottom: 20px;
}

.taffy-avatar-wrap {
  flex-shrink: 0;
}

.taffy-img {
  width: 56px;
  height: 56px;
  border-radius: 50%;
  border: 1.5px solid #C9DADB;
  object-fit: cover;
  background: #EAE6DC;
}

.taffy-message-wrap {
  flex: 1;
  min-width: 0;
}

.taffy-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 5px;
}

.taffy-name-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.taffy-header .name {
  font-size: 14px;
  font-weight: 700;
  color: #1B2026;
}

.role-pill {
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 999px;
  background: #E3EFEF;
  color: #1F5A62;
  font-weight: 600;
}

.voice-btn {
  padding: 5px 12px;
  border-radius: 8px;
  font-size: 12px;
  font-weight: 600;
  background: #FCFCFA;
  border: 1px solid #C9DADB;
  color: #1F5A62;
  cursor: pointer;
  transition: all 0.18s ease;
}

.voice-btn:hover {
  background: #E3EFEF;
}

.voice-btn.playing {
  background: #1F5A62;
  border-color: #1F5A62;
  color: #FFFFFF;
}

.taffy-quote {
  font-size: 13px;
  line-height: 1.6;
  color: #555E68;
  font-style: italic;
}

/* 通用书院风容器卡 */
.arch-card {
  background: #FCFCFA;
  border: 1px solid #DDD8CD;
  border-radius: 14px;
  padding: 22px 24px;
}

.section-spacer {
  margin-bottom: 20px;
}

.card-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding-bottom: 14px;
  margin-bottom: 18px;
  border-bottom: 1px solid #EAE6DC;
}

.head-title {
  font-size: 15px;
  font-weight: 700;
  color: #1B2026;
  margin: 0;
}

.head-sub {
  font-size: 12px;
  color: #7C848E;
}

.head-badge {
  font-size: 11px;
  font-weight: 600;
  padding: 3px 9px;
  border-radius: 999px;
  background: #E3EFEF;
  color: #1F5A62;
}

.head-badge.green {
  background: #E5F2EC;
  color: #2E7D5B;
}

/* 双栏主体 */
.report-grid {
  display: grid;
  grid-template-columns: 5fr 7fr;
  gap: 20px;
  margin-bottom: 20px;
  align-items: start;
}

.radar-wrapper {
  display: flex;
  justify-content: center;
  align-items: center;
}

.radar-svg {
  width: 100%;
  max-width: 340px;
  height: auto;
}

.radar-grid-polygon {
  fill: none;
  stroke: #E4E0D6;
  stroke-width: 1;
}

.radar-axis-line {
  stroke: #D5CFC2;
  stroke-width: 1;
  stroke-dasharray: 2 2;
}

.radar-data-polygon {
  fill: rgba(31, 90, 98, 0.2);
  stroke: #1F5A62;
  stroke-width: 2;
}

.radar-point-circle {
  fill: #1F5A62;
  stroke: #FCFCFA;
  stroke-width: 1.5;
}

.radar-label {
  font-size: 11px;
  fill: #4F5965;
  font-weight: 500;
}

.dim-bars {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 10px 16px;
  margin-top: 12px;
  padding-top: 14px;
  border-top: 1px solid #EAE6DC;
}

.dim-bar-top {
  display: flex;
  justify-content: space-between;
  font-size: 12px;
  color: #555E68;
  margin-bottom: 4px;
}

.dim-val {
  font-weight: 700;
  color: #1F5A62;
}

.dim-track {
  height: 5px;
  border-radius: 99px;
  background: #EFECE4;
  overflow: hidden;
}

.dim-fill {
  height: 100%;
  border-radius: 99px;
  background: #1F5A62;
}

/* 右侧优势/短板 + STAR 重塑 */
.summary-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.diagnostic-split {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}

.diagnostic-box {
  border-radius: 10px;
  padding: 14px 16px;
}

.diagnostic-box.strengths {
  background: #EEF7F2;
  border: 1px solid #CDE5D8;
}

.diagnostic-box.weaknesses {
  background: #FAF2E6;
  border: 1px solid #EAD7B7;
}

.diag-title {
  font-weight: 700;
  font-size: 13px;
  margin-bottom: 6px;
}

.strengths .diag-title { color: #2E7D5B; }
.weaknesses .diag-title { color: #A86B22; }

.diag-content {
  font-size: 12px;
  color: #374151;
  line-height: 1.65;
  white-space: pre-wrap;
}

.speech-block {
  background: #F6F4EE;
  border: 1px solid #DDD8CD;
  border-radius: 10px;
  padding: 15px 16px;
}

.speech-block-title {
  font-size: 12px;
  font-weight: 700;
  color: #1F5A62;
  margin-bottom: 8px;
}

.speech-content {
  font-family: inherit;
  font-size: 13px;
  line-height: 1.7;
  color: #2B333C;
  white-space: pre-wrap;
  margin: 0;
}

/* 推荐课程 */
.course-list {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
}

.course-card {
  border: 1px solid #DDD8CD;
  border-radius: 11px;
  padding: 16px;
  background: #F6F4EE;
  cursor: pointer;
  transition: border-color 0.2s ease, background-color 0.2s ease;
}

.course-card:hover {
  border-color: #1F5A62;
  background: #E3EFEF;
}

.course-badge {
  font-size: 11px;
  color: #1F5A62;
  font-weight: 700;
  margin-bottom: 6px;
}

.course-name {
  font-size: 14px;
  font-weight: 600;
  color: #1B2026;
  line-height: 1.45;
  margin-bottom: 12px;
}

.course-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 12px;
}

.course-footer .tag {
  color: #646C75;
}

.jump-link {
  color: #1F5A62;
  font-weight: 600;
}

/* 逐轮实录 */
.transcript-collapse {
  border-top: none;
  border-bottom: none;
}

.turn-title-row {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding-right: 12px;
}

.stage-pill {
  font-size: 11px;
  font-weight: 600;
  padding: 2px 8px;
  border-radius: 6px;
  background: #EFECE4;
  color: #555E68;
  flex-shrink: 0;
}

.stage-pill.st-2 { background: #E3EFEF; color: #1F5A62; }
.stage-pill.st-3 { background: #F7EFE2; color: #A86B22; }

.depth-pill {
  font-size: 11px;
  padding: 1px 6px;
  border-radius: 4px;
  border: 1px solid #DDD8CD;
  color: #646C75;
  flex-shrink: 0;
}

.turn-dimension {
  font-weight: 600;
  font-size: 13px;
  color: #1B2026;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.turn-score {
  margin-left: auto;
  font-size: 13px;
  font-weight: 700;
  color: #1F5A62;
  flex-shrink: 0;
}

.turn-detail-box {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 14px 16px;
  background: #F6F4EE;
  border-radius: 10px;
}

.turn-detail-box .row {
  display: flex;
  gap: 10px;
  font-size: 13px;
  line-height: 1.65;
}

.turn-detail-box .label {
  font-weight: 700;
  color: #646C75;
  min-width: 24px;
  flex-shrink: 0;
}

.turn-detail-box .text.q { color: #1B2026; font-weight: 600; }
.turn-detail-box .text.a { color: #1F5A62; }
.turn-detail-box .text.f {
  color: #464E57;
  background: #FCFCFA;
  padding: 9px 12px;
  border-radius: 8px;
  border: 1px solid #DDD8CD;
  flex: 1;
}

.turn-detail-box .standard-ref-row {
  margin-top: 4px;
  background: #EEF7F2;
  border: 1px solid #CDE5D8;
  border-radius: 8px;
  padding: 10px 14px;
}

.turn-detail-box .ref-label {
  color: #2E7D5B;
  font-weight: 700;
  white-space: nowrap;
}

.standard-ref-content pre {
  margin: 0;
  white-space: pre-wrap;
  word-break: break-word;
  font-family: inherit;
  font-size: 13px;
  line-height: 1.65;
  color: #1D4D38;
}

.rec-archive-empty {
  font-size: 13px;
  color: #646C75;
  padding: 6px 0 2px;
}

.rec-archive-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.rec-archive-item {
  background: #F6F4EE;
  border: 1px solid #E2DDD2;
  border-radius: 10px;
  padding: 12px 14px;
}

.rec-archive-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.rec-archive-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.rec-title {
  font-size: 13px;
  font-weight: 700;
  color: #1B2026;
}

.rec-tag {
  font-size: 11px;
  font-weight: 600;
  padding: 1px 7px;
  border-radius: 5px;
  background: #E3EFEF;
  color: #1F5A62;
}

.rec-sub {
  font-size: 12px;
  color: #646C75;
}

.rec-archive-actions {
  display: flex;
  gap: 8px;
}

.outline-btn.mini {
  padding: 4px 10px;
  font-size: 12px;
  border-radius: 7px;
}

.outline-btn.mini.danger:hover {
  border-color: #B4413C;
  color: #B4413C;
  background: #FBECEB;
}

.rec-archive-audio {
  width: 100%;
  height: 36px;
  margin-top: 10px;
}

@media (max-width: 960px) {
  .report-grid,
  .diagnostic-split,
  .course-list {
    grid-template-columns: 1fr;
  }
  .decision-card {
    flex-direction: column;
    align-items: flex-start;
  }
}

/* 打印 / 另存为 PDF 专属 A4 排版样式 */
@media print {
  :global(header),
  :global(footer),
  :global(.ambient-layer),
  :global(.scroll-progress-bar) {
    display: none !important;
  }
  .report-top-bar,
  .voice-btn,
  .rec-archive-actions,
  .rec-archive-audio {
    display: none !important;
  }
  .interview-report-container {
    max-width: none !important;
    margin: 0 !important;
    padding: 0 !important;
  }
  .decision-card,
  .taffy-note-strip,
  .arch-card,
  .turn-detail-box {
    break-inside: avoid;
    box-shadow: none !important;
  }
}
</style>
