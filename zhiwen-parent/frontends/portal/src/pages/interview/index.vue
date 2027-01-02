<template>
  <div class="interview-lobby-container">
    <!-- 顶部轻量个人简历联动条 -->
    <section class="resume-link-bar" :class="{ linked: hasLinkedResume }">
      <div class="resume-bar-left">
        <div class="resume-icon-box" :class="{ linked: hasLinkedResume }">
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
            <path d="M7 3h7l5 5v13a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z" />
            <path d="M14 3v5h5M9 13h6M9 17h4" />
          </svg>
        </div>
        <div class="resume-bar-copy">
          <div class="resume-bar-title">
            <span>{{ hasLinkedResume ? '已联动个人简历' : '尚未关联个人简历' }}</span>
            <strong v-if="hasLinkedResume" class="resume-filename">{{ linkedResume.fileName || '我的求职简历' }}</strong>
            <span v-if="hasLinkedResume && linkedResume.matchScore" class="match-score-pill">
              岗位匹配 {{ linkedResume.matchScore }} 分
            </span>
          </div>
          <div class="resume-bar-desc">
            {{ hasLinkedResume
              ? '基础八股抽题与项目深挖将自动聚焦简历中的真实项目经历与核心技术栈'
              : '导入个人简历后，可解锁基于真实项目架构与薄弱点的个性化连环追问' }}
          </div>
        </div>
      </div>

      <div class="resume-bar-right">
        <el-switch
          v-if="hasLinkedResume"
          v-model="form.enableResumeCustomization"
          active-text="启用简历出题"
          inline-prompt
        />
        <button type="button" class="resume-action-btn" @click="goToMyResume">
          <span>{{ hasLinkedResume ? '管理简历' : '导入简历' }}</span>
          <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
            <path d="M5 12h14M13 6l6 6-6 6" />
          </svg>
        </button>
      </div>
    </section>

    <!-- 单栏聚焦：面试会话配置工作台（面试评测档案已迁移至「面试宝典」永久归档） -->
    <div class="lobby-body">
      <section class="workbench-panel">
        <header class="panel-header">
          <div>
            <h1 class="panel-title">定制你的模拟面试场次</h1>
            <p class="panel-subtitle">三阶段递进考核：自我介绍 — 题库去重八股 — 项目深挖与算法手撕</p>
          </div>
          <div class="panel-header-right">
            <router-link :to="{ path: '/interviewBible/index', query: { category: 'mock' } }" class="archive-migrate-link">
              查看评测档案（面试宝典）
            </router-link>
            <span class="status-pill">
              <span class="status-dot"></span>
              <span>引擎在线</span>
            </span>
          </div>
        </header>

        <div class="workbench-form">
          <!-- 第一行：目标岗位 + 对标企业风格 -->
          <div class="form-row-split">
            <div class="field-block">
              <label class="field-label">目标岗位</label>
              <el-select
                v-model="form.targetJob"
                placeholder="选择或搜索目标岗位（8 大赛道 31 个岗位）"
                class="w-100 job-select"
                filterable
              >
                <el-option-group
                  v-for="group in jobGroups"
                  :key="group.label"
                  :label="group.label"
                >
                  <el-option
                    v-for="item in group.options"
                    :key="item.value"
                    :label="item.label"
                    :value="item.value"
                  />
                </el-option-group>
              </el-select>
            </div>

            <div class="field-block">
              <label class="field-label">对标企业风格</label>
              <div class="chip-group">
                <button
                  v-for="company in companyOptions"
                  :key="company"
                  type="button"
                  class="choice-chip"
                  :class="{ active: form.companyTarget === company }"
                  @click="form.companyTarget = company"
                >
                  {{ company }}
                </button>
              </div>
            </div>
          </div>

          <!-- 第二行：主考官人格选择 -->
          <div class="field-block">
            <div class="field-label-row">
              <label class="field-label">选择主考官风格</label>
              <span class="field-hint">进入考场后仍可随时切换</span>
            </div>
            <div class="persona-grid">
              <button
                v-for="item in styleOptions"
                :key="item.value"
                type="button"
                class="persona-card"
                :class="{ active: form.interviewerStyle === item.value }"
                @click="form.interviewerStyle = item.value"
              >
                <div class="persona-top">
                  <div class="persona-ident">
                    <span class="persona-avatar-wrap" :class="{ photoreal: item.isPhotorealistic }">
                      <img :src="getPersonaAvatar(item.value)" :alt="item.name" class="persona-avatar-img" />
                      <span class="persona-online-dot"></span>
                    </span>
                    <div class="persona-title-col">
                      <span class="persona-name">{{ item.name }}</span>
                      <span class="persona-sub-ident">{{ item.isLive2D ? item.shortName + ' · Live2D数字人' : (item.is3DModel ? item.shortName + ' · 3D数字人' : (item.isPhotorealistic ? item.shortName + ' · 2.5D数字人' : '二次元实时口型')) }}</span>
                    </div>
                  </div>
                  <span class="persona-role">{{ item.role }}</span>
                </div>
                <p class="persona-desc">{{ item.desc }}</p>
                <div class="persona-quote">“{{ item.quote }}”</div>
              </button>
            </div>
          </div>

          <!-- 八股文知识题库（可选上传；未上传/未勾选时默认使用系统内部知识库，勾选后八股文阶段仅从所选个人题库抽题） -->
          <div ref="knowledgeBankSectionRef" class="field-block kb-upload-section">
            <div class="kb-head-row">
              <div>
                <div class="kb-title-row">
                  <label class="field-label" style="margin: 0">八股文知识题库</label>
                  <span v-if="selectedBankIds.length > 0" class="kb-lock-badge">已选 {{ selectedBankIds.length }} 份自建题库 · 仅限八股文阶段</span>
                  <span v-else class="kb-lock-badge is-default">默认使用系统内部知识库 · 可选上传</span>
                </div>
                <p class="kb-desc">可选上传 .md / .pdf（含扫描版）/ .docx / .txt 及图片截图（.png / .jpg / .jpeg / .webp，内置 RapidOCR 自动识别）。不上传或未勾选时默认使用系统内部知识库；勾选个人题库后，八股文阶段仅从所选个人题库抽题（自我介绍与项目深挖不受影响）。</p>
              </div>
              <div class="kb-upload-actions">
                <input
                  ref="kbFileInputRef"
                  type="file"
                  accept=".md,.pdf,.docx,.txt,.png,.jpg,.jpeg,.webp,.bmp,text/markdown,text/plain,application/pdf,application/vnd.openxmlformats-officedocument.wordprocessingml.document,image/*"
                  class="kb-hidden-input"
                  @change="handleUploadKnowledgeBank"
                />
                <button
                  v-if="selectedBankIds.length > 0"
                  type="button"
                  class="kb-reset-btn"
                  @click="clearBankSelection"
                >
                  改用系统内部题库
                </button>
                <button
                  type="button"
                  class="resume-action-btn"
                  :disabled="uploadingKb"
                  @click="triggerKbUpload"
                >
                  {{ uploadingKb ? '解析上传中…' : '上传知识题库' }}
                </button>
              </div>
            </div>

            <div v-if="loadingKb" class="kb-hint-row">正在读取你的知识题库…</div>
            <div v-else-if="knowledgeBanks.length === 0" class="kb-empty-box">
              暂未上传个人知识题库，当前八股文阶段将默认使用系统内部知识库。如需按自定义题库出题，可点击右上角「上传知识题库」导入 .md / .pdf（含扫描版）/ .docx / .txt 或题库截图（RapidOCR 自动识字）。
            </div>
            <div v-else class="kb-list">
              <div v-if="selectedBankIds.length === 0" class="kb-hint-row" style="margin-top: 0">
                当前未勾选个人题库，本场八股文阶段将默认使用系统内部知识库；勾选下方任意题库即可切换为自建题库出题。
              </div>
              <div
                v-for="bank in knowledgeBanks"
                :key="bank.id"
                class="kb-item"
                :class="{ selected: isBankSelected(bank.id) }"
              >
                <label class="kb-item-main">
                  <input
                    type="checkbox"
                    :checked="isBankSelected(bank.id)"
                    @change="toggleBankSelection(bank.id)"
                  />
                  <span class="kb-type-chip">{{ (bank.fileType || 'TXT').toUpperCase() }}</span>
                  <span class="kb-name">{{ bank.bankName }}</span>
                  <span class="kb-count mono-num">{{ bank.questionCount || 0 }} 题</span>
                </label>
                <div class="kb-item-ops">
                  <button type="button" class="kb-op-btn" @click="openPreviewBank(bank)">预览题目</button>
                  <button type="button" class="kb-op-btn danger" @click="handleDeleteBank(bank)">删除</button>
                </div>
              </div>
            </div>
          </div>

          <!-- 第三行：题量规划 + 启动考场 -->
          <footer class="launch-footer">
            <div class="turns-selector">
              <button
                v-for="opt in turnOptions"
                :key="opt.value"
                type="button"
                class="turn-card"
                :class="{ active: form.totalTurns === opt.value }"
                @click="form.totalTurns = opt.value"
              >
                <span class="turn-title">{{ opt.title }}</span>
                <span class="turn-sub">{{ opt.sub }}</span>
              </button>
            </div>

            <el-button
              type="primary"
              class="launch-cta-btn"
              :loading="starting"
              @click="openDeviceCheckDialog"
            >
              <span>进入面试考场</span>
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" style="margin-left: 6px;">
                <path d="M5 12h14M13 6l6 6-6 6" />
              </svg>
            </el-button>
          </footer>
        </div>
      </section>
    </div>

    <!-- 考前音视频设备与权限检定弹窗 -->
    <el-dialog
      v-model="deviceDialogVisible"
      title="考前音视频设备检定"
      width="min(640px, calc(100vw - 32px))"
      class="device-check-dialog"
      :close-on-click-modal="false"
      :before-close="handleCloseDeviceDialog"
      @opened="handleDialogOpened"
    >
      <div class="device-modal-body">
        <div class="device-instruction">
          <div class="inst-icon-box">
            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
              <path d="M12 3l7 3v6c0 4.5-3 7.5-7 9-4-1.5-7-4.5-7-9V6l7-3z" />
            </svg>
          </div>
          <div class="inst-text">
            <div class="inst-title">全真双人视频连线考场</div>
            <div class="inst-desc">
              支持物理摄像头或虚拟数字人通道，系统将实时收音转写口述作答并同步至考官评定。
            </div>
          </div>
        </div>

        <!-- 真实诊断与物理摄像头重连提示（不再静默吞错） -->
        <div v-if="isVirtualCamera || isVirtualMic" class="http-alert-card" :class="{ 'is-warn': isVirtualCamera }">
          <div class="alert-top">
            <div class="alert-title-wrap">
              <span class="badge-star">
                {{ isVirtualCamera
                  ? '物理摄像头暂未接通 · 已自动启用虚拟画面'
                  : '物理摄像头已接通 · 麦克风暂未就绪' }}
              </span>
              <span v-if="primaryMediaError?.code" class="error-code-pill mono-num">
                {{ primaryMediaError.code }}
              </span>
            </div>
            <el-button
              v-if="!isHttpsOrigin"
              link
              type="primary"
              size="small"
              @click="showChromeFlagHelp = !showChromeFlagHelp"
            >
              {{ showChromeFlagHelp ? '收起 HTTP 指引' : 'HTTP 白名单指引' }}
            </el-button>
          </div>

          <div v-if="primaryMediaError" class="diag-reason-box">
            <div class="diag-reason-title">{{ primaryMediaError.title }}</div>
            <div class="diag-reason-detail">{{ primaryMediaError.detail }}</div>
          </div>

          <div v-if="!isHttpsOrigin && showChromeFlagHelp" class="chrome-flag-guide">
            <div class="guide-title">Chrome / Edge 浏览器开启物理摄像头权限：</div>
            <ol class="guide-steps">
              <li>地址栏输入并回车：<code>chrome://flags/#unsafely-treat-insecure-origin-as-secure</code></li>
              <li>填入当前地址：<code>{{ currentOrigin }}</code></li>
              <li>选择 <b>Enabled</b> 后点击 <b>Relaunch</b> 重启浏览器。</li>
            </ol>
          </div>

          <div class="diag-action-row">
            <el-button
              v-if="primaryMediaError?.needReloadHint"
              size="small"
              @click="reloadPageForPermission"
            >
              刷新页面使权限生效
            </el-button>
            <el-button
              size="small"
              type="primary"
              :loading="detectingDevice"
              @click="requestMediaPermissions"
            >
              {{ detectingDevice ? '正在检测设备...' : '重新连接真实摄像头' }}
            </el-button>
          </div>
        </div>

        <!-- 可用硬件设备选择器（支持切换多摄像头 / 多麦克风） -->
        <div v-if="selectableVideoDevices.length > 0 || selectableAudioDevices.length > 0" class="device-picker-row">
          <div class="device-picker-col">
            <label class="picker-label">摄像头设备 ({{ selectableVideoDevices.length }})</label>
            <el-select
              v-model="selectedVideoId"
              size="small"
              placeholder="系统默认摄像头"
              class="w-100"
              :disabled="detectingDevice || selectableVideoDevices.length === 0"
              @change="requestMediaPermissions"
            >
              <el-option
                v-for="dev in selectableVideoDevices"
                :key="dev.deviceId"
                :label="dev.label"
                :value="dev.deviceId"
              />
            </el-select>
          </div>
          <div class="device-picker-col">
            <label class="picker-label">麦克风设备 ({{ selectableAudioDevices.length }})</label>
            <el-select
              v-model="selectedAudioId"
              size="small"
              placeholder="系统默认麦克风"
              class="w-100"
              :disabled="detectingDevice || selectableAudioDevices.length === 0"
              @change="requestMediaPermissions"
            >
              <el-option
                v-for="dev in selectableAudioDevices"
                :key="dev.deviceId"
                :label="dev.label"
                :value="dev.deviceId"
              />
            </el-select>
          </div>
        </div>
        <div v-else-if="videoDevices.length > 0 || audioDevices.length > 0" class="device-detect-summary">
          浏览器检测到 {{ videoDevices.length }} 个视频输入设备、{{ audioDevices.length }} 个音频输入设备（完成授权后即可显示设备型号并自由切换）
        </div>

        <!-- 摄像头预览与声压监测 -->
        <div class="preview-stage-box">
          <div class="video-container">
            <video
              ref="previewVideoRef"
              autoplay
              playsinline
              muted
              class="preview-video video-active"
              :class="{ 'is-mirror': !isVirtualCamera }"
            ></video>
            <div v-if="detectingDevice" class="video-detecting-mask">
              <span class="detect-spinner"></span>
              <span>正在连接物理摄像头与麦克风...</span>
            </div>
            <div class="video-hud-overlay">
              <span v-if="detectingDevice" class="hud-live-tag virtual">
                硬件检测中...
              </span>
              <span v-else-if="isVirtualCamera" class="hud-live-tag virtual">
                虚拟通道就绪 · 640×480
              </span>
              <span v-else class="hud-live-tag">
                物理摄像头已连接 · {{ activeVideoResolution || 'HD' }}
              </span>
            </div>
          </div>

          <div class="mic-status-row">
            <div class="mic-label">
              <span>麦克风收音</span>
              <span class="mic-pill" :class="{ ready: micGranted }">
                {{ micGranted ? (isVirtualMic ? '虚拟音频就绪' : '物理麦就绪') : '未授权' }}
              </span>
            </div>
            <div class="vu-meter-container">
              <div class="vu-meter-bar" :style="{ width: audioVolumeLevel + '%' }"></div>
            </div>
            <span class="vu-val">{{ audioVolumeLevel }}%</span>
          </div>
        </div>

        <!-- 检定清单 -->
        <div class="check-list-card">
          <div class="check-item ok">
            <span class="chk-dot" :class="{ warn: isVirtualCamera }"></span>
            <span class="chk-text">
              视频画面：{{ isVirtualCamera
                ? '虚拟数字人通道就绪（可继续进入，或排除占用后点击重连）'
                : ('物理摄像头已接入' + (activeVideoLabel ? `（${activeVideoLabel}）` : '')) }}
            </span>
          </div>
          <div class="check-item ok">
            <span class="chk-dot" :class="{ warn: isVirtualMic }"></span>
            <span class="chk-text">
              音频信道：{{ isVirtualMic
                ? '虚拟声浪与键盘作答就绪'
                : ('物理麦克风已接入' + (activeAudioLabel ? `（${activeAudioLabel}）` : '')) }}
            </span>
          </div>
          <div class="check-item ok voice-check-item">
            <span class="chk-dot"></span>
            <span class="chk-text">
              考官音色：{{ lobbyVoiceCheckLabel }}
            </span>
            <el-button size="small" link type="primary" class="preview-btn" @click="previewXiaoxiaoInLobby">
              {{ lobbyPreviewState === 'loading' ? '合成中…' : (lobbyPreviewState === 'playing' ? '停止试听' : '试听问候') }}
            </el-button>
          </div>
        </div>
      </div>

      <template #footer>
        <div class="dialog-footer-actions">
          <el-button
            link
            type="info"
            size="small"
            class="mock-mode-btn"
            @click="handleEnterWithSimulation"
          >
            无摄像头演示模式进入
          </el-button>
          <div class="main-actions">
            <el-button @click="handleCloseDeviceDialog">取消</el-button>
            <el-button
              type="primary"
              class="confirm-enter-btn"
              :disabled="detectingDevice || (!cameraGranted && !micGranted)"
              :loading="starting"
              @click="handleConfirmAndStart"
            >
              设备正常，进入考场
            </el-button>
          </div>
        </div>
      </template>
    </el-dialog>

    <!-- 知识题库预览弹窗 -->
    <el-dialog
      v-model="kbPreviewVisible"
      :title="previewBankTitle ? `题库预览 · ${previewBankTitle}` : '知识题库题目预览'"
      width="680px"
      destroy-on-close
    >
      <div v-loading="loadingKbQuestions" class="kb-preview-body">
        <div v-if="!loadingKbQuestions && previewQuestions.length === 0" class="kb-empty-box">
          该题库暂无解析出的题目。
        </div>
        <ol v-else class="kb-preview-list">
          <li v-for="(q, idx) in previewQuestions" :key="q.id" class="kb-preview-item">
            <div class="kb-preview-q">
              <span class="kb-preview-idx mono-num">{{ String(idx + 1).padStart(2, '0') }}</span>
              <div>
                <div class="kb-preview-text">{{ q.questionText }}</div>
                <span v-if="q.category" class="kb-preview-cat">{{ q.category }}</span>
              </div>
            </div>
            <p v-if="q.answerText" class="kb-preview-ans">{{ q.answerText }}</p>
          </li>
        </ol>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, nextTick, onMounted, onBeforeUnmount } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  startInterview,
  getMyResume,
  getMyKnowledgeBanks,
  getKnowledgeBankQuestions,
  uploadKnowledgeBankFile,
  deleteKnowledgeBank
} from '@/api/interview.js'
import { createVirtualCameraStream } from '@/utils/virtualCamera.js'
import { INTERVIEW_PERSONAS, getPersonaAvatar, getPersonaByValue } from '@/utils/interviewPersonas.js'
import { createPersonaVoicePlayer } from '@/utils/interviewTtsPlayer.js'
import { personaToSid } from '@/utils/localWasmTts.js'
import {
  acquireCandidateMedia,
  attachStreamToVideo,
  listMediaInputDevices,
  stopMediaStream,
  STORAGE_KEYS
} from '@/utils/mediaDevices.js'

const router = useRouter()
const currentOrigin = typeof window !== 'undefined' ? window.location.origin : 'https://zhiwenedu.online'
const isHttpsOrigin = typeof window !== 'undefined' ? window.location.protocol === 'https:' : true
const route = useRoute()

const starting = ref(false)
const linkedResume = ref(null)
const hasLinkedResume = computed(() => Boolean(linkedResume.value && linkedResume.value.id))

// 用户自定义八股文知识题库状态
const knowledgeBanks = ref([])
const selectedBankIds = ref([])
const loadingKb = ref(false)
const uploadingKb = ref(false)
const kbFileInputRef = ref(null)
const knowledgeBankSectionRef = ref(null)
const kbPreviewVisible = ref(false)
const loadingKbQuestions = ref(false)
const previewBankTitle = ref('')
const previewQuestions = ref([])

const isBankSelected = (id) => selectedBankIds.value.includes(id)
const toggleBankSelection = (id) => {
  if (isBankSelected(id)) {
    selectedBankIds.value = selectedBankIds.value.filter(x => x !== id)
  } else {
    selectedBankIds.value = [...selectedBankIds.value, id]
  }
}
const clearBankSelection = () => {
  selectedBankIds.value = []
}

const loadKnowledgeBanks = async (autoSelectNewestId = null, autoSelectAll = false) => {
  if (!sessionStorage.getItem('token')) {
    knowledgeBanks.value = []
    selectedBankIds.value = []
    return
  }
  loadingKb.value = true
  try {
    const res = await getMyKnowledgeBanks()
    if (res && res.code === 200 && Array.isArray(res.data)) {
      knowledgeBanks.value = res.data
      const validIds = new Set(res.data.map(b => b.id))
      selectedBankIds.value = selectedBankIds.value.filter(id => validIds.has(id))
      if (autoSelectNewestId && validIds.has(autoSelectNewestId) && !selectedBankIds.value.includes(autoSelectNewestId)) {
        selectedBankIds.value.push(autoSelectNewestId)
      } else if (autoSelectAll && selectedBankIds.value.length === 0 && res.data.length > 0) {
        selectedBankIds.value = res.data.map(b => b.id)
      }
    }
  } catch (e) {
    console.warn('加载用户知识题库失败:', e)
  } finally {
    loadingKb.value = false
  }
}

const triggerKbUpload = () => {
  if (!sessionStorage.getItem('token')) {
    ElMessage.warning('请先登录后再上传个人知识题库')
    router.push(`/login?redirect=${encodeURIComponent('/interview/index')}`)
    return
  }
  if (kbFileInputRef.value) {
    kbFileInputRef.value.value = ''
    kbFileInputRef.value.click()
  }
}

const handleUploadKnowledgeBank = async (e) => {
  const file = e.target.files?.[0]
  if (!file) return
  uploadingKb.value = true
  try {
    const res = await uploadKnowledgeBankFile(file)
    if (res && res.code === 200 && res.data) {
      ElMessage.success(`题库「${res.data.bankName}」解析成功，共 ${res.data.questionCount || 0} 道八股题`)
      await loadKnowledgeBanks(res.data.id)
    } else {
      ElMessage.error(res?.msg || '上传解析知识题库失败')
    }
  } catch (err) {
    ElMessage.error('上传知识题库异常，请检查文件格式（支持 md / pdf / docx / txt）')
  } finally {
    uploadingKb.value = false
  }
}

const openPreviewBank = async (bank) => {
  previewBankTitle.value = bank.bankName || bank.fileName || ''
  previewQuestions.value = []
  kbPreviewVisible.value = true
  loadingKbQuestions.value = true
  try {
    const res = await getKnowledgeBankQuestions(bank.id)
    if (res && res.code === 200 && Array.isArray(res.data)) {
      previewQuestions.value = res.data
    }
  } finally {
    loadingKbQuestions.value = false
  }
}

const handleDeleteBank = (bank) => {
  ElMessageBox.confirm(
    `确定删除知识题库「${bank.bankName}」（${bank.questionCount || 0} 题）吗？`,
    '删除知识题库',
    { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
  ).then(async () => {
    const res = await deleteKnowledgeBank(bank.id)
    if (res && res.code === 200) {
      ElMessage.success('已删除该知识题库')
      selectedBankIds.value = selectedBankIds.value.filter(id => id !== bank.id)
      await loadKnowledgeBanks()
    }
  }).catch(() => {})
}

const jobGroups = [
  {
    label: '一、后端开发与微服务架构',
    options: [
      { label: 'Java 高级开发工程师', value: 'Java 高级开发工程师' },
      { label: '后端架构师 (分布式/高并发)', value: '后端架构师 (分布式/高并发)' },
      { label: '微服务系统架构师', value: '微服务系统架构师' },
      { label: 'DDD 领域驱动设计专家', value: 'DDD 领域驱动设计专家' }
    ]
  },
  {
    label: '二、跨语言系统与高性能研发',
    options: [
      { label: 'Go 高并发/分布式开发工程师', value: 'Go 高并发/分布式开发工程师' },
      { label: 'C++ 底层系统与基础架构研发', value: 'C++ 底层系统与基础架构研发' },
      { label: 'Rust 高性能系统研发工程师', value: 'Rust 高性能系统研发工程师' },
      { label: 'Python 高级服务端开发工程师', value: 'Python 高级服务端开发工程师' }
    ]
  },
  {
    label: '三、Web 前端与跨端移动',
    options: [
      { label: 'Web 前端高级开发工程师', value: 'Web 前端高级开发工程师' },
      { label: 'Vue3 / React 核心架构专家', value: 'Vue3 / React 核心架构专家' },
      { label: '全栈开发工程师 (Full-Stack)', value: '全栈开发工程师 (Full-Stack)' },
      { label: 'iOS 高级客户端研发工程师', value: 'iOS 高级客户端研发工程师' },
      { label: 'Android 高级架构工程师', value: 'Android 高级架构工程师' }
    ]
  },
  {
    label: '四、AI 与大模型算法',
    options: [
      { label: '大语言模型 (LLM) 算法工程师', value: '大语言模型 (LLM) 算法工程师' },
      { label: 'RAG 与 Agent 智能体研发专家', value: 'RAG 与 Agent 智能体研发专家' },
      { label: 'NLP 自然语言处理算法专家', value: 'NLP 自然语言处理算法专家' },
      { label: '推荐系统与搜索排序算法专家', value: '推荐系统与搜索排序算法专家' },
      { label: '计算机视觉 (CV) 算法专家', value: '计算机视觉 (CV) 算法专家' }
    ]
  },
  {
    label: '五、大数据与流批计算',
    options: [
      { label: '大数据开发工程师 (Spark/Hadoop)', value: '大数据开发工程师 (Spark/Hadoop)' },
      { label: '实时计算工程师 (Flink/Kafka)', value: '实时计算工程师 (Flink/Kafka)' },
      { label: '数据仓库与湖仓一体架构师', value: '数据仓库与湖仓一体架构师' },
      { label: '大数据基础平台运维专家', value: '大数据基础平台运维专家' }
    ]
  },
  {
    label: '六、数据库与存储中间件',
    options: [
      { label: 'MySQL DBA / 数据库内核开发', value: 'MySQL DBA / 数据库内核开发' },
      { label: '分布式存储研发工程师', value: '分布式存储研发工程师' },
      { label: '消息中间件专家 (RocketMQ/Kafka)', value: '消息中间件专家 (RocketMQ/Kafka)' }
    ]
  },
  {
    label: '七、云原生与运维 SRE',
    options: [
      { label: 'Kubernetes 云原生平台专家', value: 'Kubernetes 云原生平台专家' },
      { label: 'DevOps 与 CI/CD 平台专家', value: 'DevOps 与 CI/CD 平台专家' },
      { label: 'SRE 线上稳定性保障工程师', value: 'SRE 线上稳定性保障工程师' }
    ]
  },
  {
    label: '八、质量测试与网络安全',
    options: [
      { label: '自动化测试开发专家 (SDET)', value: '自动化测试开发专家 (SDET)' },
      { label: '性能压测与高可用调优专家', value: '性能压测与高可用调优专家' },
      { label: '网络安全与攻防渗透工程师', value: '网络安全与攻防渗透工程师' }
    ]
  }
]

const form = reactive({
  targetJob: 'Java 高级开发工程师',
  companyTarget: '阿里巴巴',
  interviewerStyle: 'taffy',
  totalTurns: 20,
  enableResumeCustomization: true
})

const companyOptions = ['阿里巴巴', '字节跳动', '腾讯科技', '美团点评', '大厂通用']

const turnOptions = [
  { value: 6, title: '6 题 · 快速摸底', sub: '约 15 分钟' },
  { value: 10, title: '10 题 · 冲刺演练', sub: '约 30 分钟' },
  { value: 20, title: '20 题 · 大厂全真', sub: '约 60 分钟' }
]

const styleOptions = INTERVIEW_PERSONAS

const getStatusTag = (status) => {
  if (status === 2) return { type: 'success', text: '已完成' }
  if (status === 3) return { type: 'info', text: '已终止' }
  return { type: 'warning', text: '进行中' }
}

const formatTime = (timeStr) => {
  if (!timeStr) return ''
  return timeStr.replace('T', ' ').substring(0, 16)
}

const fetchLinkedResume = async () => {
  if (!sessionStorage.getItem('token')) return
  try {
    const res = await getMyResume()
    if (res && res.code === 200 && res.data && res.data.id) {
      linkedResume.value = res.data
    }
  } catch (err) {
    console.warn('获取个人简历关联失败', err)
  }
}

const goToMyResume = () => {
  router.push('/personal/main/myResume')
}

// 考前音视频设备与权限检定相关状态
const deviceDialogVisible = ref(false)
const detectingDevice = ref(false)
const cameraGranted = ref(false)
const micGranted = ref(false)
const isVirtualCamera = ref(false)
const isVirtualMic = ref(false)
const showChromeFlagHelp = ref(false)
const audioVolumeLevel = ref(0)
const previewVideoRef = ref(null)
const videoDevices = ref([])
const audioDevices = ref([])
const selectableVideoDevices = computed(() => videoDevices.value.filter(d => Boolean(d.deviceId)))
const selectableAudioDevices = computed(() => audioDevices.value.filter(d => Boolean(d.deviceId)))
const selectedVideoId = ref(sessionStorage.getItem(STORAGE_KEYS.VIDEO_DEVICE_ID) || '')
const selectedAudioId = ref(sessionStorage.getItem(STORAGE_KEYS.AUDIO_DEVICE_ID) || '')
const activeVideoLabel = ref('')
const activeVideoResolution = ref('')
const activeAudioLabel = ref('')
const videoErrorInfo = ref(null)
const audioErrorInfo = ref(null)
const primaryMediaError = computed(() => videoErrorInfo.value || audioErrorInfo.value)

let mediaStreamInstance = null
let virtualVideoStreamInstance = null
let audioContextInstance = null
let analyserInstance = null
let animFrameId = null
let simAudioInterval = null
let mediaRequestSeq = 0

const cleanupMediaStream = () => {
  if (animFrameId) {
    cancelAnimationFrame(animFrameId)
    animFrameId = null
  }
  if (simAudioInterval) {
    clearInterval(simAudioInterval)
    simAudioInterval = null
  }
  if (audioContextInstance && audioContextInstance.state !== 'closed') {
    try {
      audioContextInstance.close()
    } catch (e) {
      console.warn('AudioContext close error:', e)
    }
    audioContextInstance = null
    analyserInstance = null
  }
  if (mediaStreamInstance) {
    stopMediaStream(mediaStreamInstance)
    mediaStreamInstance = null
  }
  if (virtualVideoStreamInstance) {
    stopMediaStream(virtualVideoStreamInstance)
    virtualVideoStreamInstance = null
  }
  if (previewVideoRef.value) {
    previewVideoRef.value.srcObject = null
  }
  audioVolumeLevel.value = 0
}

const handleDeviceChange = async () => {
  if (!deviceDialogVisible.value) return
  const list = await listMediaInputDevices()
  videoDevices.value = list.videoDevices
  audioDevices.value = list.audioDevices
}

const openDeviceCheckDialog = () => {
  if (!sessionStorage.getItem('token')) {
    ElMessage.warning('请先登录后再开启模拟面试')
    router.push(`/login?redirect=${encodeURIComponent('/interview/index')}`)
    return
  }
  deviceDialogVisible.value = true
  showChromeFlagHelp.value = false
  if (navigator.mediaDevices && navigator.mediaDevices.addEventListener) {
    navigator.mediaDevices.addEventListener('devicechange', handleDeviceChange)
  }
}

const handleDialogOpened = () => {
  requestMediaPermissions()
}

const handleCloseDeviceDialog = () => {
  mediaRequestSeq++
  if (navigator.mediaDevices && navigator.mediaDevices.removeEventListener) {
    navigator.mediaDevices.removeEventListener('devicechange', handleDeviceChange)
  }
  cleanupMediaStream()
  deviceDialogVisible.value = false
}

const reloadPageForPermission = () => {
  window.location.reload()
}

const startSimulatedMicMeter = () => {
  if (simAudioInterval) {
    clearInterval(simAudioInterval)
    simAudioInterval = null
  }
  let tick = 0
  simAudioInterval = setInterval(() => {
    if (!deviceDialogVisible.value || !isVirtualMic.value) {
      clearInterval(simAudioInterval)
      simAudioInterval = null
      return
    }
    tick++
    audioVolumeLevel.value = Math.round(24 + Math.sin(tick * 0.25) * 16 + Math.random() * 10)
  }, 85)
}

const startRealMicMeter = (audioTrack) => {
  try {
    const AudioCtx = window.AudioContext || window.webkitAudioContext
    audioContextInstance = new AudioCtx()
    if (audioContextInstance.state === 'suspended') {
      audioContextInstance.resume().catch(() => {})
    }
    const audioOnlyStream = new MediaStream([audioTrack])
    const source = audioContextInstance.createMediaStreamSource(audioOnlyStream)
    analyserInstance = audioContextInstance.createAnalyser()
    analyserInstance.fftSize = 256
    source.connect(analyserInstance)

    const bufferLength = analyserInstance.frequencyBinCount
    const dataArray = new Uint8Array(bufferLength)

    const updateMeter = () => {
      if (!analyserInstance) return
      analyserInstance.getByteFrequencyData(dataArray)
      let sum = 0
      for (let i = 0; i < bufferLength; i++) {
        sum += dataArray[i]
      }
      const average = sum / bufferLength
      audioVolumeLevel.value = Math.min(100, Math.round((average / 128) * 100))
      animFrameId = requestAnimationFrame(updateMeter)
    }
    updateMeter()
  } catch (err) {
    console.warn('初始化麦克风音频分析器失败:', err)
  }
}

const requestMediaPermissions = async () => {
  const reqId = ++mediaRequestSeq
  detectingDevice.value = true
  videoErrorInfo.value = null
  audioErrorInfo.value = null
  cleanupMediaStream()

  try {
    const result = await acquireCandidateMedia({
      videoDeviceId: selectedVideoId.value,
      audioDeviceId: selectedAudioId.value
    })

    // 若弹窗已关闭或发起更新的检测请求，立刻释放刚拿到的硬件句柄
    if (reqId !== mediaRequestSeq || !deviceDialogVisible.value) {
      stopMediaStream(result.stream)
      return
    }

    mediaStreamInstance = result.stream
    videoDevices.value = result.videoDevices
    audioDevices.value = result.audioDevices
    videoErrorInfo.value = result.videoError
    audioErrorInfo.value = result.audioError
    activeVideoLabel.value = result.videoLabel
    activeVideoResolution.value = result.videoResolution
    activeAudioLabel.value = result.audioLabel

    if (result.activeVideoDeviceId) {
      selectedVideoId.value = result.activeVideoDeviceId
      sessionStorage.setItem(STORAGE_KEYS.VIDEO_DEVICE_ID, result.activeVideoDeviceId)
    }
    if (result.activeAudioDeviceId) {
      selectedAudioId.value = result.activeAudioDeviceId
      sessionStorage.setItem(STORAGE_KEYS.AUDIO_DEVICE_ID, result.activeAudioDeviceId)
    }

    // 1. 视频通道独立挂载：真实镜头优先，失败才降级虚拟画面
    if (result.hasRealVideo && result.videoTrack) {
      isVirtualCamera.value = false
      cameraGranted.value = true
      sessionStorage.removeItem(STORAGE_KEYS.SIMULATION)
      const videoOnlyStream = new MediaStream([result.videoTrack])
      await attachStreamToVideo(previewVideoRef, videoOnlyStream)
    } else {
      isVirtualCamera.value = true
      cameraGranted.value = true
      virtualVideoStreamInstance = createVirtualCameraStream('候选人')
      await attachStreamToVideo(previewVideoRef, virtualVideoStreamInstance)
    }

    // 2. 音频通道独立挂载：不因摄像头异常拖垮真实麦克风，反之亦然
    if (result.hasRealAudio && result.audioTrack) {
      isVirtualMic.value = false
      micGranted.value = true
      startRealMicMeter(result.audioTrack)
    } else {
      isVirtualMic.value = true
      micGranted.value = true
      startSimulatedMicMeter()
    }

    if (result.hasRealVideo && result.hasRealAudio) {
      ElMessage.success('物理摄像头与麦克风连接成功！')
    } else if (result.hasRealVideo && !result.hasRealAudio) {
      ElMessage.warning(`物理摄像头已连接，但麦克风暂未接通（${result.audioError?.code || '异常'}）`)
    } else if (!result.hasRealVideo && result.hasRealAudio) {
      ElMessage.warning(`物理麦克风已连接，摄像头未接通（${result.videoError?.code || '异常'}），已切换虚拟画面`)
    } else {
      ElMessage.warning(`物理摄像头未接通（${result.videoError?.code || '异常'}），已启用虚拟通道，可查看诊断原因或直接进入`)
    }
  } catch (err) {
    console.warn('检测音视频设备异常:', err)
    isVirtualCamera.value = true
    isVirtualMic.value = true
    cameraGranted.value = true
    micGranted.value = true
    virtualVideoStreamInstance = createVirtualCameraStream('候选人')
    await attachStreamToVideo(previewVideoRef, virtualVideoStreamInstance)
    startSimulatedMicMeter()
  } finally {
    if (reqId === mediaRequestSeq) {
      detectingDevice.value = false
    }
  }
}

// 模拟免外设模式进入（针对沙箱或无物理摄像头的开发环境；保留已选麦克风以便默认自动录音）
const handleEnterWithSimulation = () => {
  if (selectedAudioId.value) {
    sessionStorage.setItem(STORAGE_KEYS.AUDIO_DEVICE_ID, selectedAudioId.value)
  }
  cleanupMediaStream()
  deviceDialogVisible.value = false
  sessionStorage.setItem(STORAGE_KEYS.SIMULATION, 'explicit')
  handleStartInterview()
}

// 确认设备正常并接入面试考场
const handleConfirmAndStart = () => {
  if (!isVirtualCamera.value && cameraGranted.value) {
    sessionStorage.removeItem(STORAGE_KEYS.SIMULATION)
  } else {
    // 仅自动降级时标记 auto，进入考场后仍允许用户一键尝试重连物理镜头
    sessionStorage.setItem(STORAGE_KEYS.SIMULATION, 'auto')
  }
  if (selectedVideoId.value) {
    sessionStorage.setItem(STORAGE_KEYS.VIDEO_DEVICE_ID, selectedVideoId.value)
  }
  if (selectedAudioId.value) {
    sessionStorage.setItem(STORAGE_KEYS.AUDIO_DEVICE_ID, selectedAudioId.value)
  }
  if (navigator.mediaDevices && navigator.mediaDevices.removeEventListener) {
    navigator.mediaDevices.removeEventListener('devicechange', handleDeviceChange)
  }
  cleanupMediaStream()
  deviceDialogVisible.value = false
  handleStartInterview()
}

const handleStartInterview = async () => {
  try {
    starting.value = true
    const res = await startInterview({
      targetJob: form.targetJob,
      companyTarget: form.companyTarget,
      interviewerStyle: form.interviewerStyle,
      totalTurns: form.totalTurns,
      resumeId: hasLinkedResume.value && form.enableResumeCustomization ? linkedResume.value.id : null,
      enableResumeCustomization: form.enableResumeCustomization,
      sourceExperienceId: route.query.expId ? Number(route.query.expId) : null,
      focusCategory: route.query.focusCategory ? String(route.query.focusCategory) : null,
      knowledgeBankIds: selectedBankIds.value
    })
    if (res && res.code === 200 && res.data && res.data.id) {
      ElMessage.success(
        hasLinkedResume.value && form.enableResumeCustomization
          ? '视频考场已建立！AI 面试官已锁定您的简历，准备进行全真连线！'
          : '视频考场已建立，AI 面试官正在接入！'
      )
      router.push({ name: 'interviewRoom', params: { id: res.data.id } })
    } else {
      ElMessage.error(res?.msg || '开启面试失败，请重试')
    }
  } catch (err) {
    ElMessage.error('开启面试异常：' + (err.message || '网络连接失败'))
  } finally {
    starting.value = false
  }
}

// ==================== 考前音色检定（优先接入双角色原声语音包，平滑回退自然语音） ====================
const isXiaoxiaoAvailable = ref(false)
const lobbyPreviewState = ref('idle')
const lobbyVoicePlayer = createPersonaVoicePlayer({
  onStateChange: (next) => {
    lobbyPreviewState.value = next
  }
})

const selectedLobbyPersona = computed(() => getPersonaByValue(form.interviewerStyle || 'taffy'))
const lobbyVoiceCheckLabel = computed(() => {
  const meta = selectedLobbyPersona.value
  if (personaToSid(meta.value) >= 0) {
    return `${meta.shortName || meta.name}原声语音包已装载`
  }
  return isXiaoxiaoAvailable.value ? '微软自然中文语音已装载' : '系统中文自然语音已装载'
})

const initLobbyVoiceCheck = () => {
  if (!('speechSynthesis' in window)) return
  const checkVoices = () => {
    const voices = window.speechSynthesis.getVoices()
    if (!voices || voices.length === 0) return
    const xiaoxiao = voices.find(v =>
      (v.name.includes('Xiaoxiao') || v.name.includes('晓晓') || (v.voiceURI && v.voiceURI.includes('Xiaoxiao'))) &&
      (v.lang.includes('zh') || v.lang.includes('CN'))
    ) || voices.find(v =>
      v.name.includes('Xiaoxiao') || v.name.includes('晓晓')
    )
    isXiaoxiaoAvailable.value = Boolean(xiaoxiao)
  }
  checkVoices()
  window.speechSynthesis.onvoiceschanged = checkVoices
}

const previewXiaoxiaoInLobby = () => {
  if (lobbyVoicePlayer.isActive()) {
    lobbyVoicePlayer.stop()
    return
  }
  const meta = selectedLobbyPersona.value
  const greeting = meta.value === 'taffy'
    ? '你好呀！欢迎来到全真AI模拟面试考场，我是今天的主考官永雏塔菲喵，祝你发挥顺利！'
    : `同学你好，欢迎来到全真AI模拟面试考场。我是主考官${meta.shortName || meta.name}，很高兴为你主持今天的评测，祝你发挥顺利！`
  lobbyVoicePlayer.play({
    text: greeting,
    persona: meta.value || 'taffy',
    voiceRate: meta.voiceRate || 1.0,
    voicePitch: meta.voicePitch || 1.0,
    voiceProfile: meta.voiceProfile || 'female-warm'
  })
}

onMounted(() => {
  if (route.query.fromResume === '1') {
    if (route.query.job) form.targetJob = route.query.job
    if (route.query.company) form.companyTarget = route.query.company
  }
  if (route.query.expId) {
    if (route.query.company) form.companyTarget = String(route.query.company)
    if (route.query.position) form.targetJob = String(route.query.position)
    ElMessage.info(`已挂载 2026 真实面经（${route.query.company || '目标公司'}）真题上下文，点击开始即刻复刻！`)
  }
  if (route.query.focusCategory) {
    ElMessage.info(`已进入「${route.query.focusCategory}」专项薄弱突击模式`)
  }
  fetchLinkedResume()
  loadKnowledgeBanks(null, true)
  initLobbyVoiceCheck()
})

onBeforeUnmount(() => {
  lobbyVoicePlayer.stop()
  if (navigator.mediaDevices && navigator.mediaDevices.removeEventListener) {
    navigator.mediaDevices.removeEventListener('devicechange', handleDeviceChange)
  }
  cleanupMediaStream()
})
</script>

<style scoped>
/* ==================== 方案 A：清雅书院 · 东方建筑感 ==================== */
.interview-lobby-container {
  max-width: 1200px;
  margin: 24px auto 48px;
  padding: 0 20px;
  color: #1B2026;
}

.mono-num {
  font-family: ui-monospace, SFMono-Regular, "JetBrains Mono", Menlo, Consolas, monospace;
  font-variant-numeric: tabular-nums;
}

/* 顶部轻量简历联动条 */
.resume-link-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 14px 20px;
  margin-bottom: 20px;
  background: #FCFCFA;
  border: 1px solid #DDD8CD;
  border-radius: 14px;
  transition: border-color 0.2s ease;
}

.resume-link-bar.linked {
  border-color: #B9D8C9;
  background: #FAFDFB;
}

.resume-bar-left {
  display: flex;
  align-items: center;
  gap: 14px;
  min-width: 0;
}

.resume-icon-box {
  width: 38px;
  height: 38px;
  border-radius: 10px;
  background: #E3EFEF;
  color: #1F5A62;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.resume-icon-box.linked {
  background: #E5F2EC;
  color: #2E7D5B;
}

.resume-bar-copy {
  min-width: 0;
}

.resume-bar-title {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 14px;
  font-weight: 600;
  color: #1B2026;
}

.resume-filename {
  color: #1F5A62;
  font-weight: 600;
}

.match-score-pill {
  font-size: 12px;
  font-weight: 600;
  padding: 2px 10px;
  border-radius: 999px;
  background: #E5F2EC;
  color: #2E7D5B;
}

.resume-bar-desc {
  font-size: 12px;
  color: #646C75;
  margin-top: 3px;
  line-height: 1.45;
}

.resume-bar-right {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
}

.resume-action-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 7px 14px;
  border-radius: 9px;
  border: 1px solid #C9DADB;
  background: #E3EFEF;
  color: #1F5A62;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  transition: background-color 0.2s ease, border-color 0.2s ease;
}

.resume-action-btn:hover {
  background: #D5E7E7;
  border-color: #1F5A62;
}

/* 单栏聚焦配置工作台 */
.lobby-body {
  display: grid;
  grid-template-columns: 1fr;
  max-width: 980px;
  margin: 0 auto;
  gap: 20px;
  align-items: start;
}

.panel-header-right {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
  flex-wrap: wrap;
}

.archive-migrate-link {
  display: inline-flex;
  align-items: center;
  padding: 5px 12px;
  border-radius: 999px;
  border: 1px solid #C9DADB;
  background: #E3EFEF;
  color: #1F5A62;
  font-size: 12.5px;
  font-weight: 600;
  text-decoration: none;
  transition: background-color 0.2s ease, border-color 0.2s ease;
}

.archive-migrate-link:hover {
  background: #D5E7E7;
  border-color: #1F5A62;
}

/* 八股文自定义知识题库卡片 */
.kb-upload-section {
  margin-top: 20px;
  padding: 16px 18px;
  border-radius: 12px;
  background: #F8F7F3;
  border: 1px solid #DDD8CD;
}

.kb-head-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 14px;
  flex-wrap: wrap;
}

.kb-title-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.kb-lock-badge {
  display: inline-flex;
  align-items: center;
  padding: 2px 8px;
  border-radius: 999px;
  background: rgba(169, 110, 36, 0.12);
  color: #8F5B1B;
  font-size: 11.5px;
  font-weight: 600;
}

.kb-lock-badge.is-default {
  background: rgba(31, 90, 98, 0.1);
  color: #1F5A62;
}

.kb-upload-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.kb-reset-btn {
  padding: 7px 12px;
  border-radius: 8px;
  border: 1px solid #D3CEC2;
  background: #FCFCFA;
  color: #4A5560;
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  transition: border-color 0.16s ease, color 0.16s ease, background-color 0.16s ease;
}

.kb-reset-btn:hover {
  border-color: #1F5A62;
  color: #1F5A62;
  background: #F4F9F9;
}

.kb-desc {
  margin: 5px 0 0;
  font-size: 12px;
  color: #646C75;
  line-height: 1.5;
}

.kb-hidden-input {
  display: none;
}

.kb-hint-row {
  margin-top: 12px;
  font-size: 12.5px;
  color: #646C75;
}

.kb-empty-box {
  margin-top: 12px;
  padding: 14px 16px;
  border-radius: 8px;
  border: 1px dashed #C9C3B6;
  background: #FCFCFA;
  color: #646C75;
  font-size: 12.5px;
  line-height: 1.55;
}

.kb-list {
  margin-top: 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.kb-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 12px;
  border-radius: 8px;
  background: #FCFCFA;
  border: 1px solid #E3DFD6;
  transition: border-color 0.16s ease, background-color 0.16s ease;
}

.kb-item.selected {
  border-color: #1F5A62;
  background: #F4F9F9;
}

.kb-item-main {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  cursor: pointer;
  flex: 1;
}

.kb-type-chip {
  padding: 1px 6px;
  border-radius: 4px;
  background: #E3EFEF;
  color: #1F5A62;
  font-size: 11px;
  font-weight: 700;
  flex-shrink: 0;
}

.kb-name {
  font-size: 13px;
  font-weight: 600;
  color: #1B2026;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.kb-count {
  font-size: 12px;
  color: #646C75;
  flex-shrink: 0;
}

.kb-item-ops {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}

.kb-op-btn {
  border: none;
  background: transparent;
  padding: 2px 4px;
  font-size: 12px;
  color: #1F5A62;
  cursor: pointer;
}

.kb-op-btn:hover {
  text-decoration: underline;
}

.kb-op-btn.danger {
  color: #B4413C;
}

.kb-preview-body {
  max-height: 60vh;
  overflow-y: auto;
}

.kb-preview-list {
  list-style: none;
  margin: 0;
  padding: 0;
}

.kb-preview-item {
  padding: 12px 0;
  border-bottom: 1px solid #EAE6DC;
}

.kb-preview-item:last-child {
  border-bottom: none;
}

.kb-preview-q {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}

.kb-preview-idx {
  font-size: 12px;
  font-weight: 700;
  color: #646C75;
  padding-top: 2px;
}

.kb-preview-text {
  font-size: 14px;
  font-weight: 600;
  color: #1B2026;
  line-height: 1.5;
}

.kb-preview-cat {
  display: inline-block;
  margin-top: 4px;
  padding: 1px 7px;
  border-radius: 4px;
  background: #ECEAE3;
  color: #5B6470;
  font-size: 11px;
}

.kb-preview-ans {
  margin: 8px 0 0 28px;
  padding: 8px 12px;
  border-radius: 6px;
  background: #F4F3EF;
  font-size: 12.5px;
  color: #3E4752;
  line-height: 1.6;
  white-space: pre-wrap;
}

/* 左侧配置工作台 */
.workbench-panel {
  background: #FCFCFA;
  border: 1px solid #DDD8CD;
  border-radius: 14px;
  padding: 24px 26px;
}

.panel-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  padding-bottom: 18px;
  margin-bottom: 22px;
  border-bottom: 1px solid #EAE6DC;
}

.panel-title {
  font-size: 18px;
  font-weight: 700;
  color: #1B2026;
  margin: 0;
  letter-spacing: -0.01em;
}

.panel-subtitle {
  font-size: 13px;
  color: #646C75;
  margin: 5px 0 0;
  line-height: 1.5;
}

.status-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 11px;
  border-radius: 999px;
  background: #E5F2EC;
  color: #2E7D5B;
  font-size: 12px;
  font-weight: 600;
  flex-shrink: 0;
}

.status-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #2E7D5B;
}

.workbench-form {
  display: flex;
  flex-direction: column;
  gap: 22px;
}

.form-row-split {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 18px;
}

.field-block {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.field-label-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.field-label {
  font-size: 12px;
  font-weight: 600;
  color: #646C75;
}

.field-hint {
  font-size: 12px;
  color: #8A929B;
}

.w-100 {
  width: 100%;
}

.job-select :deep(.el-input__wrapper) {
  background: #F6F4EE;
  box-shadow: 0 0 0 1px #DDD8CD inset;
  border-radius: 10px;
  padding: 4px 12px;
}

.job-select :deep(.el-input__wrapper.is-focus) {
  background: #FCFCFA;
  box-shadow: 0 0 0 1.5px #1F5A62 inset;
}

/* 企业风格胶囊 */
.chip-group {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.choice-chip {
  padding: 7px 13px;
  border-radius: 8px;
  border: 1px solid #DDD8CD;
  background: #F4F2EC;
  color: #525B66;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  transition: all 0.18s ease;
}

.choice-chip:hover {
  border-color: #1F5A62;
  color: #1F5A62;
}

.choice-chip.active {
  background: #1F5A62;
  border-color: #1F5A62;
  color: #FFFFFF;
  font-weight: 600;
}

/* 考官人格网格 */
.persona-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.persona-card {
  text-align: left;
  padding: 15px 16px;
  border-radius: 11px;
  border: 1px solid #DDD8CD;
  background: #F6F4EE;
  cursor: pointer;
  transition: border-color 0.2s ease, background-color 0.2s ease;
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.persona-card:hover {
  border-color: #1F5A62;
  background: #EFF5F4;
}

.persona-card.active {
  border: 1.5px solid #1F5A62;
  background: #E3EFEF;
}

.persona-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.persona-ident {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.persona-avatar-wrap {
  position: relative;
  width: 42px;
  height: 42px;
  border-radius: 12px;
  overflow: visible;
  background: #ECE8DF;
  border: 1.5px solid #D8D2C5;
  flex-shrink: 0;
  transition: border-color 0.2s ease, transform 0.2s ease;
}

.persona-card.active .persona-avatar-wrap {
  border-color: #1F5A62;
  box-shadow: 0 0 0 2px rgba(31, 90, 98, 0.14);
}

.persona-avatar-img {
  width: 100%;
  height: 100%;
  border-radius: 10px;
  object-fit: cover;
  object-position: center 20%;
  display: block;
}

.persona-online-dot {
  position: absolute;
  right: -2px;
  bottom: -2px;
  width: 10px;
  height: 10px;
  border-radius: 50%;
  background: #2E7D5B;
  border: 2px solid #FCFCFA;
}

.persona-title-col {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}

.persona-name {
  font-size: 14px;
  font-weight: 600;
  color: #1B2026;
  line-height: 1.25;
}

.persona-sub-ident {
  font-size: 11px;
  color: #6B747E;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.persona-role {
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 999px;
  background: #FCFCFA;
  border: 1px solid #DDD8CD;
  color: #646C75;
  flex-shrink: 0;
}

.persona-card.active .persona-role {
  color: #1F5A62;
  border-color: #BBD4D6;
}

.persona-desc {
  margin: 0;
  font-size: 12px;
  color: #555E68;
  line-height: 1.55;
}

.persona-quote {
  font-size: 12px;
  color: #77808A;
  font-style: italic;
  line-height: 1.45;
}

.persona-card.active .persona-quote {
  color: #1F5A62;
}

/* 底部题量 + 发起栏 */
.launch-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding-top: 20px;
  border-top: 1px solid #EAE6DC;
  flex-wrap: wrap;
}

.turns-selector {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.turn-card {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  padding: 8px 13px;
  border-radius: 10px;
  border: 1px solid #DDD8CD;
  background: #F6F4EE;
  cursor: pointer;
  transition: all 0.18s ease;
}

.turn-card:hover {
  border-color: #1F5A62;
}

.turn-card.active {
  background: #E3EFEF;
  border-color: #1F5A62;
}

.turn-title {
  font-size: 13px;
  font-weight: 600;
  color: #1B2026;
}

.turn-card.active .turn-title {
  color: #1F5A62;
}

.turn-sub {
  font-size: 11px;
  color: #646C75;
  margin-top: 2px;
}

.launch-cta-btn {
  height: 46px;
  padding: 0 26px;
  border-radius: 10px;
  font-size: 14px;
  font-weight: 600;
  background: #1F5A62;
  border: 1px solid #1F5A62;
  color: #FFFFFF;
}

.launch-cta-btn:hover,
.launch-cta-btn:focus {
  background: #17464D;
  border-color: #17464D;
}

/* 右侧竖排评测档案 */
.ledger-panel {
  background: #FCFCFA;
  border: 1px solid #DDD8CD;
  border-radius: 14px;
  padding: 22px 22px 16px;
}

.ledger-header {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  padding-bottom: 14px;
  border-bottom: 1px solid #EAE6DC;
}

.ledger-title {
  font-size: 15px;
  font-weight: 700;
  color: #1B2026;
  margin: 0;
}

.ledger-count {
  display: inline-block;
  font-size: 12px;
  color: #7C848E;
  margin-top: 3px;
}

.text-refresh-btn {
  border: none;
  background: transparent;
  color: #1F5A62;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  padding: 4px 6px;
  border-radius: 6px;
}

.text-refresh-btn:hover {
  background: #E3EFEF;
}

.ledger-list {
  max-height: 620px;
  overflow-y: auto;
}

.ledger-empty {
  padding: 46px 16px;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
}

.empty-mark {
  width: 50px;
  height: 50px;
  border-radius: 12px;
  background: #F4F2EC;
  border: 1px solid #DDD8CD;
  color: #1F5A62;
  display: flex;
  align-items: center;
  justify-content: center;
}

.empty-title {
  font-size: 14px;
  font-weight: 600;
  color: #1B2026;
}

.empty-desc {
  margin: 0;
  font-size: 12px;
  color: #646C75;
  line-height: 1.6;
  max-width: 240px;
}

.ledger-row {
  padding: 15px 4px;
  border-bottom: 1px solid #ECE8DF;
  cursor: pointer;
  transition: background-color 0.16s ease;
}

.ledger-row:last-child {
  border-bottom: none;
}

.ledger-row:hover {
  background: #F7F5F0;
  border-radius: 8px;
  padding-left: 10px;
  padding-right: 10px;
  margin: 0 -6px;
}

.ledger-row-main {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
}

.ledger-job {
  font-size: 14px;
  font-weight: 600;
  color: #1B2026;
}

.ledger-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 5px;
  margin-top: 4px;
  font-size: 12px;
  color: #646C75;
}

.meta-sep {
  color: #C9C2B4;
}

.ledger-row-score {
  text-align: right;
  flex-shrink: 0;
}

.score-num {
  font-size: 20px;
  font-weight: 700;
  color: #1F5A62;
  line-height: 1.1;
}

.score-unit {
  font-size: 11px;
  color: #7C848E;
}

.state-chip {
  display: inline-block;
  font-size: 11px;
  font-weight: 600;
  padding: 2px 9px;
  border-radius: 999px;
}

.state-chip.state-1 {
  background: #F7EFE2;
  color: #A86B22;
}

.state-chip.state-2 {
  background: #E5F2EC;
  color: #2E7D5B;
}

.state-chip.state-3 {
  background: #EFECE4;
  color: #646C75;
}

.ledger-row-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 10px;
}

.foot-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.offer-chip {
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 6px;
  background: #EFECE4;
  color: #464E57;
}

.stagnant-chip {
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 6px;
  background: #F7EFE2;
  color: #A86B22;
}

.foot-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.icon-del-btn {
  border: none;
  background: transparent;
  color: #98A0A8;
  padding: 4px;
  border-radius: 6px;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.icon-del-btn:hover {
  color: #B4413C;
  background: #FBECEB;
}

.row-cta {
  font-size: 12px;
  font-weight: 600;
  color: #1F5A62;
}

/* 考前音视频设备检定弹窗 */
:deep(.device-check-dialog) {
  border-radius: 14px;
  overflow: hidden;
  border: 1px solid #DDD8CD;
}

:deep(.device-check-dialog .el-dialog__header) {
  margin-right: 0;
  padding: 16px 22px;
  border-bottom: 1px solid #EAE6DC;
  background: #F7F5F0;
}

:deep(.device-check-dialog .el-dialog__title) {
  font-size: 15px;
  font-weight: 700;
  color: #1B2026;
}

.device-modal-body {
  padding: 4px 0;
}

.device-instruction {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 12px 15px;
  background: #E3EFEF;
  border: 1px solid #C9DADB;
  border-radius: 10px;
  margin-bottom: 14px;
}

.inst-icon-box {
  width: 34px;
  height: 34px;
  border-radius: 8px;
  background: #FCFCFA;
  color: #1F5A62;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.inst-title {
  font-size: 13px;
  font-weight: 600;
  color: #163A3F;
  margin-bottom: 3px;
}

.inst-desc {
  font-size: 12px;
  color: #245B63;
  line-height: 1.5;
}

.preview-stage-box {
  background: #1B2026;
  border-radius: 12px;
  padding: 12px;
  margin-bottom: 14px;
}

.video-container {
  position: relative;
  width: 100%;
  height: 228px;
  background: #101419;
  border-radius: 8px;
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;
}

.preview-video {
  width: 100%;
  height: 100%;
  object-fit: cover;
  opacity: 0;
  transition: opacity 0.3s ease;
}

.preview-video.is-mirror {
  transform: scaleX(-1);
}

.preview-video.video-active {
  opacity: 1;
}

.video-detecting-mask {
  position: absolute;
  inset: 0;
  z-index: 3;
  background: rgba(16, 20, 25, 0.72);
  color: #E8ECEF;
  font-size: 13px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
}

.detect-spinner {
  width: 15px;
  height: 15px;
  border-radius: 50%;
  border: 2px solid rgba(255, 255, 255, 0.28);
  border-top-color: #7AD6AC;
  animation: spinDetect 0.75s linear infinite;
}

@keyframes spinDetect {
  to { transform: rotate(360deg); }
}

.video-hud-overlay {
  position: absolute;
  top: 10px;
  left: 10px;
  z-index: 2;
}

.hud-live-tag {
  background: rgba(27, 32, 38, 0.78);
  border: 1px solid rgba(46, 125, 91, 0.7);
  color: #7AD6AC;
  font-size: 11px;
  font-weight: 600;
  padding: 3px 9px;
  border-radius: 999px;
}

.hud-live-tag.virtual {
  border-color: rgba(164, 211, 214, 0.5);
  color: #CFE9EA;
}

.http-alert-card {
  background: #F6F4EE;
  border: 1px solid #DDD8CD;
  border-radius: 10px;
  padding: 12px 14px;
  margin-bottom: 12px;
}

.http-alert-card.is-warn {
  background: #FBF7F0;
  border-color: #E3D3B8;
}

.alert-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
}

.alert-title-wrap {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.badge-star {
  font-size: 12px;
  font-weight: 600;
  color: #1F5A62;
}

.error-code-pill {
  font-size: 11px;
  padding: 1px 7px;
  border-radius: 6px;
  background: #F3E4DF;
  color: #9A3B36;
  border: 1px solid #E5C7BE;
}

.diag-reason-box {
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px dashed #DFD6C5;
}

.diag-reason-title {
  font-size: 12px;
  font-weight: 600;
  color: #1B2026;
  margin-bottom: 3px;
}

.diag-reason-detail {
  font-size: 12px;
  color: #545C65;
  line-height: 1.55;
}

.diag-action-row {
  margin-top: 10px;
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.device-picker-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
  margin-bottom: 12px;
}

.device-picker-col {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.picker-label {
  font-size: 11px;
  font-weight: 600;
  color: #646C75;
}

.device-detect-summary {
  font-size: 12px;
  color: #5B6470;
  background: #F6F4EE;
  border: 1px solid #E2DDD2;
  border-radius: 8px;
  padding: 7px 11px;
  margin-bottom: 12px;
}

.chrome-flag-guide {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed #CEC8BB;
  font-size: 12px;
  color: #464E57;
}

.guide-title {
  font-weight: 600;
  margin-bottom: 6px;
  color: #1B2026;
}

.guide-steps {
  margin: 0 0 8px 18px;
  padding: 0;
  line-height: 1.65;
}

.guide-steps code {
  background: #EAE6DC;
  padding: 2px 6px;
  border-radius: 4px;
  font-family: ui-monospace, monospace;
  color: #1F5A62;
}

.mic-status-row {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 10px;
  background: rgba(255, 255, 255, 0.05);
  padding: 9px 12px;
  border-radius: 8px;
}

.mic-label {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: #E0DDD5;
  white-space: nowrap;
}

.mic-pill {
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.12);
  color: #C7CFD8;
}

.mic-pill.ready {
  background: rgba(46, 125, 91, 0.25);
  color: #82DBB2;
}

.vu-meter-container {
  flex: 1;
  height: 8px;
  background: #2A323B;
  border-radius: 99px;
  overflow: hidden;
}

.vu-meter-bar {
  height: 100%;
  background: linear-gradient(90deg, #2E7D5B 0%, #3E929B 100%);
  border-radius: 99px;
  transition: width 0.08s ease-out;
}

.vu-val {
  font-size: 12px;
  font-family: ui-monospace, monospace;
  font-weight: 600;
  color: #82DBB2;
  width: 36px;
  text-align: right;
}

.check-list-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  background: #F6F4EE;
  padding: 12px 15px;
  border-radius: 10px;
  border: 1px solid #DDD8CD;
}

.check-item {
  display: flex;
  align-items: center;
  gap: 9px;
  font-size: 13px;
  color: #1B2026;
}

.chk-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #2E7D5B;
  flex-shrink: 0;
}

.chk-dot.warn {
  background: #C48A3A;
}

.voice-check-item .preview-btn {
  margin-left: auto;
  font-size: 12px;
  color: #1F5A62;
  font-weight: 600;
}

.dialog-footer-actions {
  display: flex;
  justify-content: space-between;
  align-items: center;
  width: 100%;
}

.mock-mode-btn {
  font-size: 12px;
  color: #646C75;
}

.mock-mode-btn:hover {
  color: #1F5A62;
}

.main-actions {
  display: flex;
  gap: 10px;
}

.confirm-enter-btn {
  background: #1F5A62;
  border-color: #1F5A62;
}

@media (max-width: 960px) {
  .lobby-body {
    grid-template-columns: 1fr;
  }
  .form-row-split,
  .persona-grid {
    grid-template-columns: 1fr;
  }
  .resume-link-bar {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>

