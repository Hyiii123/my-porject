<template>
  <main class="customer-service-page">
    <div class="service-container">
      <section class="service-hero">
        <div class="hero-content">
          <div class="home-eyebrow">
            <span class="idx">01</span>
            <span class="bar"></span>
            <span>AI ASSISTANT & SEMANTIC INTENT ROUTER</span>
          </div>
          <h1>智能学伴在线客服 · <span class="accent">全端代办与多模态答疑</span></h1>
          <p>支持语音输入、截图识图问答、一键帮您签到领券/查删订单/管理课表与笔记，以及多智能体学情规划。</p>
        </div>
      </section>

      <section class="service-layout" :class="{ 'history-collapsed': isHistorySidebarCollapsed }">
        <!-- 1. 客服左侧：长方形框架可折叠菜单栏 -->
        <aside class="history-sidebar" :class="{ collapsed: isHistorySidebarCollapsed }">
          <!-- 展开状态 -->
          <div v-if="!isHistorySidebarCollapsed" class="history-sidebar-inner">
            <div class="history-header">
              <div class="history-title">
                <el-icon><ChatLineRound /></el-icon>
                <span>会话列表</span>
              </div>
              <el-button
                circle
                size="small"
                class="collapse-toggle-btn"
                title="收起菜单栏"
                @click="toggleHistorySidebar"
              >
                <el-icon><Fold /></el-icon>
              </el-button>
            </div>

            <el-button
              type="primary"
              class="new-chat-btn"
              round
              @click="handleCreateNewSession"
            >
              <el-icon><Plus /></el-icon>
              <span>新建对话</span>
            </el-button>

            <div class="session-tabs">
              <button
                type="button"
                :class="{ active: sessionTab === 'active' }"
                @click="sessionTab = 'active'"
                title="超过2天无对话的活跃会话将自动清理"
              >
                活跃会话 ({{ activeSessions.length }})
              </button>
              <button
                type="button"
                :class="{ active: sessionTab === 'archived' }"
                @click="sessionTab = 'archived'"
                title="已归档的会话永久保留"
              >
                已归档 ({{ archivedSessions.length }})
              </button>
            </div>

            <div v-if="sessionTab === 'active'" class="session-clean-tip">
              <el-icon :size="12"><Clock /></el-icon>
              <span>超过2天无对话自动清理</span>
            </div>

            <div class="session-list-wrap" v-loading="loadingSessions">
              <div v-if="currentTabSessions.length === 0" class="empty-sessions">
                <el-empty :image-size="40" :description="sessionTab === 'active' ? '暂无活跃会话' : '暂无归档会话'" />
              </div>
              <div
                v-for="item in currentTabSessions"
                :key="item.id"
                class="session-item-card"
                :class="{ active: String(item.id) === String(sessionId) }"
                @click="handleSwitchSession(item)"
              >
                <div class="session-card-content">
                  <div class="session-card-title">
                    <span class="session-indicator" />
                    <span class="title-text">{{ getSessionTitle(item) }}</span>
                  </div>
                  <div class="session-card-meta">
                    <span class="session-time">{{ formatSessionDate(item.updatedAt || item.createTime) }}</span>
                  </div>
                </div>

                <div class="session-item-actions" @click.stop>
                  <!-- 归档 / 取消归档按钮 -->
                  <el-button
                    link
                    size="small"
                    class="action-btn archive-btn"
                    :title="item.status === 4 ? '恢复至活跃会话' : '归档对话'"
                    @click.stop="handleArchiveSession(item, item.status !== 4)"
                  >
                    <el-icon v-if="item.status === 4"><FolderOpened /></el-icon>
                    <el-icon v-else><Folder /></el-icon>
                  </el-button>

                  <!-- 删除按钮 (带确认防误删) -->
                  <el-popconfirm
                    title="确定删除此对话记录吗？"
                    confirm-button-text="删除"
                    cancel-button-text="取消"
                    confirm-button-type="danger"
                    @confirm="handleDeleteSession(item)"
                  >
                    <template #reference>
                      <el-button
                        link
                        size="small"
                        class="action-btn delete-btn"
                        title="删除对话"
                        @click.stop
                      >
                        <el-icon><Delete /></el-icon>
                      </el-button>
                    </template>
                  </el-popconfirm>
                </div>
              </div>
            </div>
          </div>

          <!-- 折叠状态 (极简立柱) -->
          <div v-else class="history-sidebar-collapsed-inner">
            <el-button
              circle
              size="small"
              class="expand-toggle-btn"
              title="展开菜单栏"
              @click="toggleHistorySidebar"
            >
              <el-icon><Expand /></el-icon>
            </el-button>

            <el-tooltip content="新建对话" placement="right">
              <el-button
                type="primary"
                circle
                class="mini-new-btn"
                @click="handleCreateNewSession"
              >
                <el-icon><Plus /></el-icon>
              </el-button>
            </el-tooltip>

            <div class="mini-session-icons">
              <el-tooltip
                v-for="item in activeSessions.slice(0, 6)"
                :key="item.id"
                :content="getSessionTitle(item)"
                placement="right"
              >
                <div
                  class="mini-session-dot"
                  :class="{ active: String(item.id) === String(sessionId) }"
                  @click="handleSwitchSession(item)"
                >
                  <el-icon><ChatLineRound /></el-icon>
                </div>
              </el-tooltip>
            </div>
          </div>
        </aside>

        <!-- 2. 中间：主聊天面板 -->
        <section class="chat-panel">
          <div class="chat-panel-header">
            <div class="chat-title">
              <el-button
                v-if="isHistorySidebarCollapsed"
                circle
                size="small"
                class="header-expand-btn"
                title="展开会话菜单栏"
                @click="toggleHistorySidebar"
              >
                <el-icon><Expand /></el-icon>
              </el-button>
              <div class="chat-avatar"><el-icon :size="24"><ChatDotRound /></el-icon></div>
              <div>
                <h2>在线咨询</h2>
                <span><i class="mini-status-dot" /> {{ statusText }}</span>
              </div>
            </div>
            <div class="chat-header-actions">
              <el-button
                v-if="messages.length > 1 && serviceStatus !== 'closed'"
                size="small"
                plain
                type="primary"
                @click="showEvaluation = true"
              >
                结束并评价
              </el-button>
              <el-button class="new-session-button" text @click="handleCreateNewSession">
                <el-icon><Refresh /></el-icon>
                新会话
              </el-button>
            </div>
          </div>

          <div ref="messagesRef" class="chat-messages">
            <div class="conversation-date">今天</div>
            <div
              v-for="message in messages"
              :key="message.id"
              :class="['message', message.type === 'user' ? 'user-message' : 'service-message']"
            >
              <div v-if="message.type !== 'user'" class="message-avatar service-avatar">
                <el-icon :size="17"><Service /></el-icon>
              </div>
              <div class="message-content">
                <div class="message-meta">
                  <span>{{ message.type === 'user' ? '我' : (message.senderName || 'AI客服') }}</span>
                  <time>{{ formatMessageTime(message.time) }}</time>
                  <span v-if="message.costSeconds" class="meta-cost-badge">
                    ⚡ 耗时 {{ message.costSeconds }}s
                  </span>
                </div>
                <div class="message-bubble">
                  <div v-if="extractMessageImage(message)" class="message-image-wrap">
                    <el-image
                      :src="extractMessageImage(message)"
                      :preview-src-list="[extractMessageImage(message)]"
                      fit="cover"
                      preview-teleported
                      class="chat-attached-image"
                    />
                  </div>
                  <div v-if="cleanMessageContent(message.content)" class="bubble-text">{{ cleanMessageContent(message.content) }}</div>
                  <div
                    v-if="hasActionPath(message.content)"
                    class="agent-action-card"
                    @click="goToAgentPath(extractActionRole(message.content))"
                  >
                    <div class="card-left">
                      <div class="card-badge">🎯 多智能体推演就绪</div>
                      <div class="card-title">前往首页查看【{{ extractActionRole(message.content) || '目标岗位' }}】4 阶段进阶拓扑图谱</div>
                      <div class="card-desc">已为您在首页 AI 协同推演仪表盘 (HUD) 部署全屏 DAG 拓扑、知识大纲拆解与审判质检报告</div>
                    </div>
                    <div class="card-right">
                      <span class="btn-text">前往大屏</span>
                      <el-icon><ArrowRight /></el-icon>
                    </div>
                  </div>

                  <!-- 智能体全端富交互操作卡片 (Config-Table / Registry + 实时业务直办面板) -->
                  <AgentActionCard
                    v-if="hasAgentActionCard(message.content)"
                    :content="message.content"
                    :message-id="message.id"
                    :default-cover="defaultCover"
                    :action-loading="actionLoading"
                    :action-done="actionDone"
                    :live-data="liveCardData"
                    @enroll-free="handleActionEnrollFree"
                    @go-learning="goToLearning"
                    @add-cart="handleActionAddToCart"
                    @checkout="handleActionCheckout"
                    @launch-interview="handleActionLaunchInterview"
                    @sign-in="handleActionSignIn"
                    @save-note="handleActionSaveNote"
                    @claim-all-coupons="handleActionClaimAllCoupons"
                    @exchange-coupon="handleActionExchangeCoupon"
                    @load-cart="handleActionLoadCart"
                    @clear-cart="handleActionClearCart"
                    @remove-cart-item="handleActionRemoveCartItem"
                    @load-orders="handleActionLoadOrders"
                    @cancel-order="handleActionCancelOrder"
                    @pay-order="handleActionPayOrder"
                    @load-learning="handleActionLoadLearning"
                    @mark-all-read="handleActionMarkAllRead"
                    @trigger-remind="handleActionTriggerRemind"
                    @sync-mistakes="handleActionSyncMistakes"
                  />

                  <!-- 智能体执行已完成耗时徽章 -->
                  <div v-if="message.costSeconds" class="execution-done-badge">
                    <span class="done-check">✓</span>
                    <span class="done-text">智能体执行已完成</span>
                    <span class="done-sep">·</span>
                    <span class="done-time">耗时 <strong>{{ message.costSeconds }}</strong> 秒</span>
                  </div>
                </div>
              </div>
              <div v-if="message.type === 'user'" class="message-avatar user-avatar">
                <img
                  v-if="currentUserAvatarUrl"
                  :src="currentUserAvatarUrl"
                  alt="avatar"
                  class="user-avatar-img"
                  @error="handleUserAvatarError"
                />
                <span v-else class="user-avatar-initial">{{ currentUserInitial }}</span>
              </div>
            </div>

            <!-- 智能体执行中状态微卡片 (实时秒表 + 4 阶段动态推进流水) -->
            <div v-if="isTyping" class="message service-message executing-message">
              <div class="message-avatar service-avatar pulse-avatar">
                <el-icon :size="17"><Service /></el-icon>
              </div>
              <div class="message-content">
                <div class="message-meta">
                  <span>AI客服</span>
                  <span class="live-exec-tag">
                    <span class="live-pulse-dot" />
                    多智能体协同执行中
                  </span>
                </div>
                <div class="message-bubble executing-bubble">
                  <div class="exec-header">
                    <div class="exec-title-row">
                      <span class="exec-spinner-ring" />
                      <span class="exec-title">智问学伴算力集群深度推演中</span>
                    </div>
                    <div class="exec-timer-badge">
                      <el-icon class="timer-icon"><Clock /></el-icon>
                      <span>已执行 <strong class="timer-number">{{ executingSeconds.toFixed(1) }}</strong> 秒</span>
                    </div>
                  </div>

                  <!-- 动态微阶段步骤指示 -->
                  <div class="exec-stage-card">
                    <div class="stage-info-row">
                      <span class="stage-icon">{{ executingStage.icon }}</span>
                      <div class="stage-texts">
                        <span class="stage-name">{{ executingStage.label }}</span>
                        <span class="stage-desc">{{ executingStage.desc }}</span>
                      </div>
                    </div>
                    <div class="exec-progress-track">
                      <div class="exec-progress-fill" :style="{ width: executingProgress + '%' }" />
                    </div>
                  </div>

                  <div class="exec-footer-hint">
                    <span class="heartbeat-wave"><i /><i /><i /><i /></span>
                    <span>算力集群正在全力运算，绝无卡顿，请稍候...</span>
                  </div>
                </div>
              </div>
            </div>
          </div>

          <div v-if="serviceStatus === 'closed'" class="service-actions">
            <div class="action-state">
              <el-icon class="closed-icon"><CircleCheck /></el-icon>
              <span>本次服务已结束，感谢您的反馈</span>
            </div>
            <div class="action-buttons">
              <el-button type="primary" @click="resetSession">开始新会话</el-button>
            </div>
          </div>

          <div v-if="showEvaluation" class="evaluation-panel">
            <div class="evaluation-heading">
              <div>
                <h3>为本次服务评价</h3>
                <p>您的反馈会帮助我们持续改进服务</p>
              </div>
              <el-button text @click="showEvaluation = false">稍后评价</el-button>
            </div>
            <div class="evaluation-content">
              <el-rate v-model="score" :texts="['很不满意', '不满意', '一般', '满意', '非常满意']" show-text />
              <el-checkbox-group v-model="selectedTags" class="evaluation-tags">
                <el-checkbox-button v-for="tag in evaluationTags" :key="tag" :label="tag">{{ tag }}</el-checkbox-button>
              </el-checkbox-group>
              <el-input v-model="comment" type="textarea" :rows="2" maxlength="100" show-word-limit placeholder="欢迎留下宝贵意见（选填）" />
              <el-button type="primary" :disabled="!score" @click="submitEvaluation">提交评价</el-button>
            </div>
          </div>

          <!-- 全端用户操作快捷指令栏（默认隐藏滑块与一键代办对齐，悬停时滑块弹出并将指令栏轻轻上推） -->
          <div
            v-if="serviceStatus === 'ai'"
            class="copilot-command-bar"
            :class="{ 'is-dragging': isCmdSliderDragging, 'has-overflow': cmdSliderCanScroll }"
            @mouseenter="syncCmdSlider"
          >
            <div class="cmd-bar-row">
              <span class="cmd-bar-label">⚡ 一键代办</span>
              <button
                type="button"
                class="cmd-scroll-btn"
                title="向左滑动"
                aria-label="向左滑动指令栏"
                @click="scrollCmdChips(-1)"
              >
                ‹
              </button>
              <div
                ref="cmdChipListRef"
                class="cmd-chip-list"
                @wheel.prevent="onCmdChipWheel"
                @scroll="syncCmdSlider"
              >
                <button
                  v-for="cmd in quickCopilotCommands"
                  :key="cmd.label"
                  type="button"
                  class="cmd-chip"
                  :disabled="isTyping"
                  @click="triggerCopilotCommand(cmd)"
                >
                  {{ cmd.label }}
                </button>
              </div>
              <button
                type="button"
                class="cmd-scroll-btn"
                title="向右滑动"
                aria-label="向右滑动指令栏"
                @click="scrollCmdChips(1)"
              >
                ›
              </button>
            </div>
            <div class="cmd-slider-drawer">
              <div
                ref="cmdTrackRef"
                class="cmd-slider-track"
                role="slider"
                aria-label="快捷指令横向滑块"
                :aria-valuemin="0"
                :aria-valuemax="100"
                :aria-valuenow="Math.round(cmdSliderRatio * 100)"
                @mousedown="onCmdTrackMouseDown"
              >
                <div
                  class="cmd-slider-thumb"
                  :style="cmdThumbStyle"
                  @mousedown.stop="onCmdThumbMouseDown"
                />
              </div>
            </div>
          </div>

          <div
            class="chat-input-area"
            :class="{ 'is-dragover': isImageDragOver }"
            @dragover.prevent="isImageDragOver = true"
            @dragleave.prevent="isImageDragOver = false"
            @drop="onComposerDrop"
          >
            <!-- 隐藏图片选择器 -->
            <input
              ref="imageInputRef"
              type="file"
              accept="image/jpeg,image/png,image/webp,image/gif"
              style="display: none"
              @change="onImageFilePicked"
            />

            <!-- 实时语音识别状态条 -->
            <div v-if="isVoiceRecording" class="voice-listening-banner">
              <span class="voice-wave-bars"><i /><i /><i /><i /></span>
              <span class="voice-status-text">
                正在语音听写（{{ formatVoiceClock(voiceElapsed) }}）{{ voiceInterim ? `：${voiceInterim}` : '，请清晰说出您的需求...' }}
              </span>
              <el-button type="danger" size="small" round @click="stopVoiceInput">停止说话</el-button>
            </div>

            <!-- 待发送图片预览条 -->
            <div v-if="pendingImage || uploadingImage" class="pending-image-bar">
              <template v-if="uploadingImage">
                <span class="img-uploading-hint">📷 正在压缩并上传图片...</span>
              </template>
              <template v-else-if="pendingImage">
                <img :src="pendingImage.previewUrl" :alt="pendingImage.name" class="pending-thumb" />
                <div class="pending-meta">
                  <span class="pending-name">{{ pendingImage.name }}</span>
                  <span class="pending-sub">{{ pendingImage.sizeKb }} KB · 多模态 AI 识图已就绪</span>
                </div>
                <el-button link type="danger" size="small" @click="clearPendingImage">移除</el-button>
              </template>
            </div>

            <div class="composer-row">
              <div class="composer-tools">
                <el-tooltip content="上传图片 / 截图识图（也支持 Ctrl+V 粘贴或拖拽）" placement="top">
                  <el-button
                    circle
                    class="composer-tool-btn"
                    :disabled="isTyping || serviceStatus !== 'ai' || uploadingImage"
                    :loading="uploadingImage"
                    aria-label="上传图片"
                    @click="openImagePicker"
                  >
                    <el-icon :size="18"><Picture /></el-icon>
                  </el-button>
                </el-tooltip>

                <el-tooltip :content="isVoiceRecording ? '点击结束语音输入' : '语音输入（支持中文实时转文字）'" placement="top">
                  <el-button
                    circle
                    class="composer-tool-btn"
                    :class="{ 'is-recording': isVoiceRecording }"
                    :disabled="isTyping || serviceStatus !== 'ai'"
                    aria-label="语音输入"
                    @click="handleToggleVoice"
                  >
                    <el-icon :size="18"><Microphone /></el-icon>
                  </el-button>
                </el-tooltip>
              </div>

              <el-input
                v-model="inputMessage"
                class="message-input"
                :disabled="isTyping || serviceStatus !== 'ai'"
                :placeholder="serviceStatus === 'closed'
                  ? '本次服务已结束，请开启新会话'
                  : (pendingImage ? '可补充针对这张图片的提问，或直接按 Enter 发送识图...' : '输入指令（如：帮我签到、查订单、帮我记笔记…），或点击左侧语音/传图')
                "
                @paste="onComposerPaste"
                @keyup.enter="sendMessage"
              >
                <template #append>
                  <el-button
                    type="primary"
                    :disabled="(!inputMessage.trim() && !pendingImage) || isTyping || uploadingImage || serviceStatus !== 'ai'"
                    @click="sendMessage"
                  >
                    发送
                  </el-button>
                </template>
              </el-input>
            </div>
            <span class="input-tip">按 Enter 发送 · 支持 🎤 语音听写、📷 上传/粘贴/拖拽图片识图，以及全端快捷指令代办</span>
          </div>
        </section>

        <!-- 3. 右侧：常见问题与客服小贴士 -->
        <aside class="service-sidebar">
          <div class="sidebar-card service-intro-card">
            <div class="intro-icon"><el-icon :size="26"><Headset /></el-icon></div>
            <div>
              <h2>智问学伴客服</h2>
              <p>{{ statusText }}</p>
            </div>
            <span class="online-mark" />
            <div class="intro-divider" />
            <div class="service-feature">
              <el-icon><Clock /></el-icon>
              <span><strong>AI 智能客服</strong><small>全天候在线响应</small></span>
            </div>
            <div class="service-feature">
              <el-icon><CircleCheck /></el-icon>
              <span><strong>服务评价</strong><small>每次咨询都可反馈</small></span>
            </div>
          </div>

          <div class="sidebar-card faq-card">
            <div class="card-title-row">
              <div>
                <h3>常见问题</h3>
                <p>点击问题即可快速咨询</p>
              </div>
              <el-icon><QuestionFilled /></el-icon>
            </div>
            <div v-if="faqCategories.length" class="faq-categories">
              <button
                v-for="category in faqCategories"
                :key="category"
                type="button"
                :class="{ active: activeFaqCategory === category }"
                @click="activeFaqCategory = category"
              >
                {{ category }}
              </button>
            </div>
            <div v-if="filteredFaqs.length" class="faq-list">
              <button
                v-for="faq in filteredFaqs"
                :key="faq.id"
                type="button"
                class="faq-item"
                :disabled="isTyping || serviceStatus !== 'ai'"
                @click="sendQuickQuestion(faq.question)"
              >
                <span>{{ faq.question }}</span>
                <el-icon><ArrowRight /></el-icon>
              </button>
            </div>
            <el-empty v-else :image-size="48" description="暂无常见问题" />
          </div>

          <div class="sidebar-card help-card">
            <div class="help-icon"><el-icon><Document /></el-icon></div>
            <div>
              <h3>服务小贴士</h3>
              <p>描述问题时提供课程名称或订单信息，能帮助我们更快定位问题。</p>
            </div>
          </div>
        </aside>
      </section>

    </div>
  </main>
</template>

<script setup>
import { computed, nextTick, onMounted, onBeforeUnmount, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowRight, ChatDotRound, ChatLineRound, CircleCheck, Clock, Delete, Document, Expand, Fold, Folder, FolderOpened, Headset, Microphone, Picture, Plus, QuestionFilled, Refresh, Service, User } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getPixelApiKey, getPixelModel } from '@/api/pixelApi'
import { createServiceSession, evaluateService, getServiceFaqs, getServiceSession, sendServiceMessage, getMyServiceSessions, deleteServiceSession, archiveServiceSession } from '@/api/customerService'
import { putCarts, getCarts, delCarts, getOrderPages, cancelOrder, enrolledFreeCourse } from '@/api/order.js'
import { pointsSign, getTodayPoints, getCollectableCoupon, getCoupon, exchangeCoupon, getMyLearning } from '@/api/class.js'
import { addNotes } from '@/api/notes.js'
import {
  getNotifications, markAllNotificationsRead, triggerReviewReminder,
  getDueReviews, syncMistakesFromMastery,
  getMyMembership, getMyQuotas, getMyInvoices,
  getWeeklyReport, getMyCertificates,
} from '@/api/growth.js'
import { useVoiceInput } from '@/composables/useVoiceInput'
import { useImageComposer } from '@/composables/useImageComposer'
import { getUserInfo } from '@/api/user.js'
import defaultCover from '@/assets/images/courses/default-cover.svg?url'
import defaultAvatar from '@/assets/images/users/default-avatar.svg?url'
import AgentActionCard from './components/AgentActionCard.vue'

const router = useRouter()

// 同步系统用户头像（与 Header.vue 保持一致，支持实时监听资料变更）
const currentUser = ref({ nickname: '用户', avatar: defaultAvatar })

const formatAvatarUrl = (url) => {
  if (!url) return ''
  if (url.startsWith('http://') || url.startsWith('https://') || url.startsWith('blob:') || url.startsWith('data:')) return url
  const base = (import.meta.env.VITE_API_BASE_URL || '').replace(/\/$/, '')
  return base ? `${base}${url}` : url
}

const currentUserAvatarUrl = computed(() => {
  const av = currentUser.value?.avatar
  return av && av !== defaultAvatar ? formatAvatarUrl(av) : ''
})

const currentUserInitial = computed(() => {
  return (currentUser.value?.nickname || currentUser.value?.name || '智')[0]
})

const handleUserAvatarError = () => {
  currentUser.value = { ...currentUser.value, avatar: defaultAvatar }
}

const syncCurrentUser = async () => {
  const token = sessionStorage.getItem('token')
  if (!token) {
    currentUser.value = { nickname: '用户', avatar: defaultAvatar }
    return
  }
  const saved = sessionStorage.getItem('userInfo')
  if (saved) {
    try {
      currentUser.value = { ...currentUser.value, ...JSON.parse(saved) }
    } catch {
      // ignore invalid cache
    }
  }
  try {
    const res = await getUserInfo()
    if (res && res.code === 200 && res.data) {
      currentUser.value = { ...currentUser.value, ...res.data }
      sessionStorage.setItem('userInfo', JSON.stringify(currentUser.value))
    }
  } catch {
    // 保持已有缓存头像
  }
}

const actionLoading = ref({})
const actionDone = ref({})
const liveCardData = ref({})
const imageInputRef = ref(null)
const isImageDragOver = ref(false)

const quickCopilotCommands = [
  { label: '✨ 帮我签到', query: '帮我签到' },
  { label: '🎟️ 一键领券', query: '帮我领优惠券' },
  { label: '📦 查订单', query: '查看我的订单' },
  { label: '🛒 购物车', query: '查看购物车' },
  { label: '📚 继续学习', query: '查看我的课表继续学习' },
  { label: '🔔 我的消息', query: '查看未读消息通知' },
  { label: '🧠 错题复习', query: '查看错题本和复习曲线' },
  { label: '📒 记笔记', fill: '帮我记笔记：' },
  { label: '🎙️ 模拟面试', query: '帮我开一场Java模拟面试' },
  { label: '💻 刷题/OJ', query: '去编程训练场OJ刷算法题' },
  { label: '💎 会员/发票', query: '查看我的会员配额和电子发票' },
  { label: '📄 诊断简历', query: '诊断我的简历' },
]

function hasActionPath(content) {
  return /\[ACTION_VIEW_PATH:(.+?)\]/.test(content || '')
}

function extractActionRole(content) {
  const match = (content || '').match(/\[ACTION_VIEW_PATH:(.+?)\]/)
  return match ? match[1].trim() : ''
}

function hasAgentActionCard(content) {
  return /\[AGENT_ACTION_CARD:([\s\S]+?)\]/.test(content || '')
}

function parseActionCardPayload(content) {
  const match = (content || '').match(/\[AGENT_ACTION_CARD:([\s\S]+?)\]/)
  if (!match) return null
  try {
    return JSON.parse(match[1].trim())
  } catch (_e) {
    return null
  }
}

function extractMessageImage(message) {
  if (message?.imageUrl) return message.imageUrl
  const match = (message?.content || '').match(/\[IMG_ATTACHMENT:([^\]]+)\]/)
  return match ? match[1].trim() : ''
}

function cleanMessageContent(content) {
  return (content || '')
    .replace(/\[IMG_ATTACHMENT:[^\]]+\]\n?/g, '')
    .replace(/\[ACTION_VIEW_PATH:[\s\S]+?\]/g, '')
    .replace(/\[AGENT_ACTION_CARD:[\s\S]+?\]/g, '')
    .trim()
}


async function handleActionAddToCart(card, msgId) {
  if (!card || !card.courseId) return
  actionLoading.value[msgId + '_cart'] = true
  try {
    const res = await putCarts({ courseId: card.courseId })
    if (res?.code === 200 || res?.code === 0) {
      actionDone.value[msgId + '_cart'] = true
      ElMessage.success(`《${card.title || '课程'}》已成功加入购物车！`)
    } else {
      ElMessage.warning(res?.msg || '加入购物车失败，请稍后重试')
    }
  } catch (err) {
    ElMessage.error(err?.message || '加入购物车请求异常')
  } finally {
    actionLoading.value[msgId + '_cart'] = false
  }
}

function handleActionCheckout(card) {
  if (!card || !card.courseId) return
  router.push({
    path: '/pay/settlement',
    query: { courseId: card.courseId }
  })
}

async function handleActionEnrollFree(card, msgId) {
  if (!card || !card.courseId) return
  actionLoading.value[msgId + '_enroll'] = true
  try {
    const res = await enrolledFreeCourse(card.courseId)
    if (res?.code === 200 || res?.code === 0) {
      actionDone.value[msgId + '_enroll'] = true
      ElMessage.success(`《${card.title || '课程'}》免费报名成功！`)
    } else {
      ElMessage.warning(res?.msg || '报名失败，请稍后重试')
    }
  } catch (err) {
    ElMessage.error(err?.message || '报名请求异常')
  } finally {
    actionLoading.value[msgId + '_enroll'] = false
  }
}

function goToLearning(courseId) {
  if (!courseId) return
  router.push({
    path: '/learning/index',
    query: { courseId }
  })
}

function handleActionLaunchInterview(sessionId) {
  if (!sessionId) {
    router.push('/interview')
    return
  }
  router.push({
    path: '/interview/room',
    query: { id: sessionId }
  })
}

async function handleActionSignIn() {
  actionLoading.value['signing_in'] = true
  try {
    const res = await pointsSign()
    if (res?.code === 200 || res?.code === 0) {
      actionDone.value['today_signed'] = true
      ElMessage.success('🎉 恭喜！每日签到打卡成功，+10 积分已到账！')
    } else {
      ElMessage.info(res?.msg || '今日已完成签到打卡')
      actionDone.value['today_signed'] = true
    }
  } catch (err) {
    ElMessage.info(err?.message || '今日已签到')
    actionDone.value['today_signed'] = true
  } finally {
    actionLoading.value['signing_in'] = false
  }
}

function goToAgentPath(targetRole) {
  router.push({
    path: '/',
    query: targetRole ? { targetRole } : {}
  })
}

async function handleActionSaveNote(card, msgId) {
  if (!card?.noteContent) {
    router.push('/notes/index')
    return
  }
  actionLoading.value[msgId + '_note'] = true
  try {
    const res = await addNotes({
      title: 'AI客服随堂速记',
      content: card.noteContent
    })
    if (res?.code === 200 || res?.code === 0) {
      actionDone.value[msgId + '_note'] = true
      ElMessage.success('🎉 笔记已成功存入您的个人笔记本！')
    } else {
      ElMessage.warning(res?.msg || '保存笔记失败')
    }
  } catch (err) {
    ElMessage.error(err?.message || '保存笔记请求异常')
  } finally {
    actionLoading.value[msgId + '_note'] = false
  }
}

async function handleActionClaimAllCoupons(msgId) {
  const key = `${msgId}_claim`
  actionLoading.value[key] = true
  try {
    const listRes = await getCollectableCoupon()
    const coupons = Array.isArray(listRes?.data) ? listRes.data : (listRes?.data?.list || [])
    if (!coupons.length) {
      liveCardData.value[msgId] = { summaryLines: ['🎟️ 当前暂无新的可领优惠券，可前往我的卡券包查看已有优惠券'] }
      actionDone.value[key] = true
      ElMessage.info('当前暂无可领取的新优惠券')
      return
    }
    let claimed = 0
    for (const c of coupons.slice(0, 8)) {
      try {
        const r = await getCoupon({ id: c.id })
        if (r?.code === 200 || r?.code === 0) claimed += 1
      } catch (_e) {
        // 已领取过或限领忽略
      }
    }
    actionDone.value[key] = true
    liveCardData.value[msgId] = {
      summaryLines: [claimed > 0 ? `✅ 已为您成功领取 ${claimed} 张可用优惠券，购课结算时自动抵扣！` : '🎟️ 当前可领好券您已全部收入囊中！'],
    }
    ElMessage.success(claimed > 0 ? `🎉 已为您成功领取 ${claimed} 张优惠券！` : '可领好券均已领取过啦')
  } catch (err) {
    ElMessage.error(err?.message || '领取优惠券失败')
  } finally {
    actionLoading.value[key] = false
  }
}

async function handleActionExchangeCoupon(card, msgId) {
  const code = card?.exchangeCode
  if (!code) return
  const key = `${msgId}_exchange`
  actionLoading.value[key] = true
  try {
    const res = await exchangeCoupon({ code })
    if (res?.code === 200 || res?.code === 0) {
      actionDone.value[key] = true
      liveCardData.value[msgId] = { summaryLines: [`✅ 兑换码【${code}】兑换成功，优惠券已发放至卡券包！`] }
      ElMessage.success(`🎉 兑换码 ${code} 兑换成功！`)
    } else {
      liveCardData.value[msgId] = { summaryLines: [`⚠️ 兑换未成功：${res?.msg || '兑换码无效或已使用'}`] }
      ElMessage.warning(res?.msg || '兑换码无效或已使用')
    }
  } catch (err) {
    ElMessage.error(err?.message || '兑换请求异常')
  } finally {
    actionLoading.value[key] = false
  }
}

async function handleActionLoadCart(msgId) {
  const key = `${msgId}_load`
  actionLoading.value[key] = true
  try {
    const res = await getCarts()
    const rawList = Array.isArray(res?.data) ? res.data : (res?.data?.list || [])
    const cartItems = rawList.slice(0, 6).map((item) => ({
      id: item.id,
      title: item.courseName || item.title || `课程 #${item.courseId}`,
      priceText: (Number(item.nowPrice ?? item.price ?? 0) / 100).toFixed(2),
    }))
    liveCardData.value[msgId] = {
      summaryLines: [cartItems.length ? `🛒 当前购物车共 ${rawList.length} 门待结算课程：` : '🛒 您的购物车目前空空如也，告诉我课程关键词即可为您找课加购！'],
      cartItems,
    }
  } catch (_err) {
    liveCardData.value[msgId] = { summaryLines: ['请先登录后查看购物车明细'] }
  } finally {
    actionLoading.value[key] = false
  }
}

async function handleActionRemoveCartItem(cartId, msgId) {
  const key = `rmcart_${cartId}`
  actionLoading.value[key] = true
  try {
    await delCarts([cartId])
    ElMessage.success('已从购物车移出')
    await handleActionLoadCart(msgId)
  } catch (err) {
    ElMessage.error(err?.message || '移出失败')
  } finally {
    actionLoading.value[key] = false
  }
}

async function handleActionClearCart(msgId) {
  const key = `${msgId}_clear_cart`
  try {
    const res = await getCarts()
    const rawList = Array.isArray(res?.data) ? res.data : (res?.data?.list || [])
    if (!rawList.length) {
      ElMessage.info('购物车已经是空的')
      return
    }
    await ElMessageBox.confirm(`确认清空购物车中的全部 ${rawList.length} 门课程吗？`, '清空购物车确认', {
      confirmButtonText: '确认清空',
      cancelButtonText: '取消',
      type: 'warning',
    })
    actionLoading.value[key] = true
    await delCarts(rawList.map((i) => i.id))
    ElMessage.success('购物车已清空')
    await handleActionLoadCart(msgId)
  } catch (_err) {
    // 取消确认
  } finally {
    actionLoading.value[key] = false
  }
}

const LEGACY_ORDER_STATUS_MAP = { 1: '待支付', 2: '退款中', 3: '已关闭', 4: '已完成', 5: '已报名', 6: '已退款' }
const DB_ORDER_STATUS_MAP = { 0: '待支付', 1: '已支付', 2: '退款中', 3: '已退款', 4: '已关闭' }

async function handleActionLoadOrders(card, msgId) {
  const key = `${msgId}_load`
  actionLoading.value[key] = true
  try {
    const params = { pageNo: 1, pageSize: 5 }
    if (card?.filter === 'unpaid') params.status = 1
    const res = await getOrderPages(params)
    const rawList = res?.data?.list || res?.rows || []
    const orders = rawList.slice(0, 5).map((ord) => {
      const hasLegacyStatus = ord.status !== undefined && ord.status !== null && ord.orderStatus !== undefined
      const dbStatus = ord.orderStatus !== undefined && ord.orderStatus !== null ? Number(ord.orderStatus) : null
      const legacyStatus = ord.status !== undefined && ord.status !== null ? Number(ord.status) : null
      const statusLabel = ord.statusName
        || (dbStatus !== null && !Number.isNaN(dbStatus) ? DB_ORDER_STATUS_MAP[dbStatus] : null)
        || (legacyStatus !== null && !Number.isNaN(legacyStatus) ? (hasLegacyStatus ? LEGACY_ORDER_STATUS_MAP[legacyStatus] : LEGACY_ORDER_STATUS_MAP[legacyStatus] || DB_ORDER_STATUS_MAP[legacyStatus]) : null)
        || '处理中'
      const isUnpaid = dbStatus !== null ? dbStatus === 0 : legacyStatus === 1
      const firstDetail = Array.isArray(ord.details) && ord.details.length ? ord.details[0] : null
      // 全站后端统一以分 (cents) 返回金额，废除 amount > 1000 误判导致 ¥9.90 显示为 ¥990.00
      const amountCents = Number(ord.realAmount ?? ord.payableAmount ?? ord.payAmount ?? 0)
      return {
        id: ord.id,
        orderNo: ord.orderNo || String(ord.id).slice(-8),
        title: firstDetail?.name || firstDetail?.courseName || ord.courseName || '课程订单',
        statusLabel,
        amountText: (amountCents / 100).toFixed(2),
        canPay: isUnpaid,
        canCancel: isUnpaid,
      }
    })
    liveCardData.value[msgId] = {
      summaryLines: [orders.length ? `📦 共为您查到最近 ${orders.length} 笔订单：` : '📦 暂无符合条件的订单记录'],
      orders,
    }
  } catch (_err) {
    liveCardData.value[msgId] = { summaryLines: ['请先登录后查询个人订单'] }
  } finally {
    actionLoading.value[key] = false
  }
}

async function handleActionCancelOrder(orderId, msgId) {
  const key = `cancel_${orderId}`
  try {
    await ElMessageBox.confirm('确认取消这笔待支付订单吗？', '取消订单确认', {
      confirmButtonText: '确认取消',
      cancelButtonText: '暂不取消',
      type: 'warning',
    })
    actionLoading.value[key] = true
    const res = await cancelOrder(orderId)
    if (res?.code === 200 || res?.code === 0) {
      ElMessage.success('订单已取消')
      await handleActionLoadOrders({}, msgId)
    } else {
      ElMessage.warning(res?.msg || '取消订单失败')
    }
  } catch (_err) {
    // cancelled
  } finally {
    actionLoading.value[key] = false
  }
}

function handleActionPayOrder(orderId) {
  router.push({ path: '/pay/payment', query: { orderId } })
}

async function handleActionLoadLearning(msgId) {
  const key = `${msgId}_load`
  actionLoading.value[key] = true
  try {
    const res = await getMyLearning()
    const rawList = res?.data?.list || (Array.isArray(res?.data) ? res.data : [])
    const courses = rawList.slice(0, 5).map((item) => ({
      courseId: item.courseId || item.id,
      title: item.courseName || item.name || `课程 #${item.courseId || item.id}`,
      progress: Math.round(Number(item.progress ?? item.learnedPercent ?? 0)),
    }))
    liveCardData.value[msgId] = {
      summaryLines: [courses.length ? `📚 当前共有 ${rawList.length} 门在学课程，点击即可继续听课：` : '📚 您暂未加入课程，告诉我方向即可为您定制免费/精品学习路线！'],
      courses,
    }
  } catch (_err) {
    liveCardData.value[msgId] = { summaryLines: ['请先登录后同步个人课表'] }
  } finally {
    actionLoading.value[key] = false
  }
}

async function handleActionLoadNotifications(msgId) {
  try {
    const res = await getNotifications(5)
    const rows = Array.isArray(res?.data) ? res.data : (res?.data?.list || [])
    const unread = rows.filter((n) => !n.isRead && Number(n.isRead) !== 1).length
    liveCardData.value[msgId] = {
      summaryLines: [rows.length ? `🔔 最近 ${rows.length} 条通知（其中未读 ${unread} 条）：` : '🔔 暂无站内消息通知'],
      notifications: rows.slice(0, 4).map((n) => ({
        id: n.id,
        title: n.title || '系统通知',
        content: n.content || '',
        isRead: Boolean(n.isRead) && Number(n.isRead) !== 0,
      })),
    }
  } catch (_err) {
    liveCardData.value[msgId] = { summaryLines: ['请先登录后查看站内通知'] }
  }
}

async function handleActionMarkAllRead(msgId) {
  const key = `${msgId}_read_all`
  actionLoading.value[key] = true
  try {
    await markAllNotificationsRead()
    actionDone.value[key] = true
    ElMessage.success('✅ 全部站内消息已标为已读')
    await handleActionLoadNotifications(msgId)
  } catch (err) {
    ElMessage.error(err?.message || '操作失败')
  } finally {
    actionLoading.value[key] = false
  }
}

async function handleActionTriggerRemind(msgId) {
  const key = `${msgId}_remind`
  actionLoading.value[key] = true
  try {
    const res = await triggerReviewReminder()
    actionDone.value[key] = true
    ElMessage.success(res?.msg || '🔔 已为您推送今日待复习提醒')
    await handleActionLoadNotifications(msgId)
  } catch (err) {
    ElMessage.error(err?.message || '推送提醒失败')
  } finally {
    actionLoading.value[key] = false
  }
}

async function handleActionSyncMistakes(msgId) {
  const key = `${msgId}_sync_mistakes`
  actionLoading.value[key] = true
  try {
    const res = await syncMistakesFromMastery()
    actionDone.value[key] = true
    ElMessage.success(res?.msg || '🔄 薄弱题已同步至错题本')
    await handleActionLoadMistakes(msgId)
  } catch (err) {
    ElMessage.error(err?.message || '同步错题失败')
  } finally {
    actionLoading.value[key] = false
  }
}

async function handleActionLoadMistakes(msgId) {
  try {
    const res = await getDueReviews()
    const due = Array.isArray(res?.data) ? res.data : (res?.data?.items || res?.data?.list || [])
    liveCardData.value[msgId] = {
      summaryLines: [`🧠 今日待艾宾浩斯巩固复习：${due.length} 题，建议优先刷完高遗忘风险卡片！`],
    }
  } catch (_err) {
    // ignore
  }
}

async function handleActionLoadPoints(msgId) {
  try {
    const res = await getTodayPoints()
    const d = res?.data || {}
    const today = d.todayPoints ?? d.points ?? 0
    const total = d.totalPoints ?? d.balance ?? ''
    liveCardData.value[msgId] = {
      summaryLines: [`🌟 今日已获学分：+${today} 分${total !== '' ? ` ｜ 账户累计积分：${total} 分` : ''}`],
    }
  } catch (_err) {
    // ignore
  }
}

async function handleActionLoadMembershipInvoice(card, msgId) {
  try {
    const lines = []
    if (card?.mode === 'invoice') {
      const invRes = await getMyInvoices()
      const list = Array.isArray(invRes?.data) ? invRes.data : []
      lines.push(`🧾 您当前共有 ${list.length} 条电子发票记录${list.length ? `（最新抬头：${list[0].invoiceTitle || '-'}）` : '，可在订单详情中一键申请开票'}`)
    } else {
      const [vipRes, qRes] = await Promise.allSettled([getMyMembership(), getMyQuotas()])
      const vip = vipRes.status === 'fulfilled' ? vipRes.value?.data : null
      const planName = vip?.active ? (vip?.detail?.planName || '会员版') : (vip?.planName || '基础自学版')
      lines.push(`💎 当前会员等级：${planName}${vip?.active && vip?.detail?.expireAt ? `（有效期至 ${vip.detail.expireAt}）` : ''}`)
      const quotas = qRes.status === 'fulfilled' && Array.isArray(qRes.value?.data) ? qRes.value.data : []
      if (quotas.length) {
        const qText = quotas.slice(0, 3).map((q) => `${q.quotaLabel} 剩 ${q.remaining}/${q.limit}`).join(' ｜ ')
        lines.push(`⚡ 今日配额：${qText}`)
      }
    }
    if (lines.length) liveCardData.value[msgId] = { summaryLines: lines }
  } catch (_err) {
    // ignore
  }
}

async function handleActionLoadStudyPlanCert(card, msgId) {
  try {
    const lines = []
    if (card?.mode === 'cert') {
      const res = await getMyCertificates()
      const certs = Array.isArray(res?.data) ? res.data : []
      lines.push(`🏅 您已获得 ${certs.length} 张官方防伪电子结课证书`)
    } else {
      const res = await getWeeklyReport()
      const r = res?.data || {}
      lines.push(`📊 本周学习投入：${r.weeklyHours ?? r.studyHours ?? 0} 小时 ｜ 完成小节：${r.completedLessons ?? 0} 节`)
    }
    liveCardData.value[msgId] = { summaryLines: lines }
  } catch (_err) {
    // ignore
  }
}

async function runCardAutoActions(card, msgId) {
  if (!card || !msgId || !sessionStorage.getItem('token')) return
  switch (card.action) {
    case 'sign_in':
      if (card.autoExecute && !actionDone.value.today_signed) await handleActionSignIn()
      break
    case 'note_quick':
      if (card.autoExecute && card.noteContent) await handleActionSaveNote(card, msgId)
      break
    case 'coupon_center':
      if (card.exchangeCode) await handleActionExchangeCoupon(card, msgId)
      else if (card.autoClaim) await handleActionClaimAllCoupons(msgId)
      break
    case 'cart_view':
      if (card.autoLoad) await handleActionLoadCart(msgId)
      break
    case 'order_manage':
      if (card.autoLoad) await handleActionLoadOrders(card, msgId)
      break
    case 'continue_learning':
      if (card.autoLoad) await handleActionLoadLearning(msgId)
      break
    case 'notifications_hub':
      if (card.autoMarkRead) await handleActionMarkAllRead(msgId)
      else if (card.autoLoad) await handleActionLoadNotifications(msgId)
      break
    case 'mistake_review':
      if (card.autoSync) await handleActionSyncMistakes(msgId)
      else if (card.autoLoad) await handleActionLoadMistakes(msgId)
      break
    case 'points_ranking':
      if (card.autoLoad) await handleActionLoadPoints(msgId)
      break
    case 'membership_invoice':
      if (card.autoLoad) await handleActionLoadMembershipInvoice(card, msgId)
      break
    case 'study_plan_cert':
      if (card.autoLoad) await handleActionLoadStudyPlanCert(card, msgId)
      break
    default:
      break
  }
}

const SESSION_KEY = 'customer_service_session_id'
const inputMessage = ref('')
const isTyping = ref(false)
const messagesRef = ref(null)
const sessionId = ref(sessionStorage.getItem(SESSION_KEY) || '')
const serviceStatus = ref('ai')
const faqList = ref([])
const activeFaqCategory = ref('全部')
const showEvaluation = ref(false)
const score = ref(0)
const comment = ref('')
const selectedTags = ref([])
const evaluationTags = ['回答准确', '响应及时', '表达清晰', '问题未解决']
const messages = ref([welcomeMessage()])
const pixelApiKey = ref(getPixelApiKey())
const pixelModel = ref(getPixelModel())

const pixelApiEnabled = computed(() => Boolean(pixelApiKey.value.trim()))

// 实时语音输入（zh-CN）
const {
  isRecording: isVoiceRecording,
  interimText: voiceInterim,
  elapsedSeconds: voiceElapsed,
  toggle: toggleVoiceInput,
  stop: stopVoiceInput,
} = useVoiceInput({
  onTranscript: (text) => {
    inputMessage.value = text
  },
  onError: (msg) => ElMessage.warning(msg),
})

// 多模态图片输入（选图 / Ctrl+V 粘贴 / 拖拽）
const {
  pendingImage,
  uploadingImage,
  processFile: processImageFile,
  clearImage: clearPendingImage,
  handlePaste: onComposerPaste,
  handleDrop: handleImageDrop,
} = useImageComposer({
  onError: (msg) => ElMessage.warning(msg),
})

function handleToggleVoice() {
  toggleVoiceInput(inputMessage.value)
}

function formatVoiceClock(sec) {
  const s = Number(sec || 0)
  return `${String(Math.floor(s / 60)).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`
}

function openImagePicker() {
  if (imageInputRef.value) {
    imageInputRef.value.value = ''
    imageInputRef.value.click()
  }
}

async function onImageFilePicked(event) {
  const file = event?.target?.files?.[0]
  if (file) await processImageFile(file)
}

async function onComposerDrop(event) {
  isImageDragOver.value = false
  await handleImageDrop(event)
}

const cmdChipListRef = ref(null)
const cmdTrackRef = ref(null)
const cmdSliderCanScroll = ref(true)
const cmdSliderThumbPct = ref(42)
const cmdSliderLeftPct = ref(0)
const cmdSliderRatio = ref(0)
const isCmdSliderDragging = ref(false)
let cmdDragStartX = 0
let cmdDragStartScrollLeft = 0

const cmdThumbStyle = computed(() => ({
  width: `${cmdSliderThumbPct.value}%`,
  left: `${cmdSliderLeftPct.value}%`,
}))

function syncCmdSlider() {
  const el = cmdChipListRef.value
  if (!el) return
  const maxScroll = Math.max(0, el.scrollWidth - el.clientWidth)
  cmdSliderCanScroll.value = maxScroll > 2
  if (maxScroll <= 2) {
    cmdSliderThumbPct.value = 100
    cmdSliderLeftPct.value = 0
    cmdSliderRatio.value = 0
    return
  }
  const thumbPct = Math.max(20, Math.min(82, (el.clientWidth / el.scrollWidth) * 100))
  const ratio = Math.max(0, Math.min(1, el.scrollLeft / maxScroll))
  cmdSliderThumbPct.value = thumbPct
  cmdSliderRatio.value = ratio
  cmdSliderLeftPct.value = ratio * (100 - thumbPct)
}

function onCmdSliderMouseMove(event) {
  if (!isCmdSliderDragging.value) return
  const el = cmdChipListRef.value
  const track = cmdTrackRef.value
  if (!el || !track) return
  const maxScroll = Math.max(0, el.scrollWidth - el.clientWidth)
  if (maxScroll <= 0) return
  const trackWidth = track.clientWidth
  const thumbPx = (cmdSliderThumbPct.value / 100) * trackWidth
  const travelPx = Math.max(1, trackWidth - thumbPx)
  const deltaX = event.clientX - cmdDragStartX
  el.scrollLeft = Math.max(0, Math.min(maxScroll, cmdDragStartScrollLeft + (deltaX / travelPx) * maxScroll))
  syncCmdSlider()
}

function stopCmdSliderDrag() {
  if (!isCmdSliderDragging.value) return
  isCmdSliderDragging.value = false
  window.removeEventListener('mousemove', onCmdSliderMouseMove)
  window.removeEventListener('mouseup', stopCmdSliderDrag)
}

function onCmdThumbMouseDown(event) {
  const el = cmdChipListRef.value
  if (!el) return
  event.preventDefault()
  isCmdSliderDragging.value = true
  cmdDragStartX = event.clientX
  cmdDragStartScrollLeft = el.scrollLeft
  window.addEventListener('mousemove', onCmdSliderMouseMove)
  window.addEventListener('mouseup', stopCmdSliderDrag)
}

function onCmdTrackMouseDown(event) {
  const el = cmdChipListRef.value
  const track = cmdTrackRef.value
  if (!el || !track) return
  const maxScroll = Math.max(0, el.scrollWidth - el.clientWidth)
  if (maxScroll <= 0) return
  const rect = track.getBoundingClientRect()
  const thumbPx = (cmdSliderThumbPct.value / 100) * rect.width
  const travelPx = Math.max(1, rect.width - thumbPx)
  const clickX = event.clientX - rect.left - thumbPx / 2
  const ratio = Math.max(0, Math.min(1, clickX / travelPx))
  el.scrollTo({ left: ratio * maxScroll, behavior: 'smooth' })
}

function scrollCmdChips(dir) {
  const el = cmdChipListRef.value
  if (!el) return
  el.scrollBy({ left: dir * 240, behavior: 'smooth' })
}

function onCmdChipWheel(event) {
  const el = cmdChipListRef.value
  if (!el) return
  const delta = Math.abs(event.deltaX) > Math.abs(event.deltaY) ? event.deltaX : event.deltaY
  el.scrollLeft += delta
  syncCmdSlider()
}

function triggerCopilotCommand(cmd) {
  if (serviceStatus.value !== 'ai' || isTyping.value) return
  if (cmd.fill) {
    inputMessage.value = cmd.fill
    return
  }
  sendQuickQuestion(cmd.query)
}

const isHistorySidebarCollapsed = ref(false)
const sessionTab = ref('active')
const mySessions = ref([])
const loadingSessions = ref(false)

const activeSessions = computed(() => mySessions.value.filter((s) => s.status !== 4))
const archivedSessions = computed(() => mySessions.value.filter((s) => s.status === 4))
const currentTabSessions = computed(() => sessionTab.value === 'active' ? activeSessions.value : archivedSessions.value)

// 智能体执行状态与实时秒表
const executingSeconds = ref(0)
let executingTimer = null

const executingStage = computed(() => {
  const s = executingSeconds.value
  if (s < 1.2) {
    return { icon: '🔍', label: '意图语义解析', desc: '深度解析自然语言指令与实体提取...' }
  } else if (s < 2.8) {
    return { icon: '🛡️', label: '安全防越权核验', desc: '严格验证当前登录权限与数据隔离准则...' }
  } else if (s < 5.0) {
    return { icon: '🤖', label: '智能体协同推演', desc: '跨微服务检索业务数据与调度动作引擎...' }
  } else {
    return { icon: '⚡', label: '动态动作卡片装配', desc: '正在组装富交互卡片并执行自省排版...' }
  }
})

const executingProgress = computed(() => {
  const s = executingSeconds.value
  if (s <= 1.2) return Math.round(15 + (s / 1.2) * 25)
  if (s <= 2.8) return Math.round(40 + ((s - 1.2) / 1.6) * 25)
  if (s <= 5.0) return Math.round(65 + ((s - 2.8) / 2.2) * 20)
  return Math.min(95, Math.round(85 + Math.min(s - 5.0, 10) * 1.0))
})

function toggleHistorySidebar() {
  isHistorySidebarCollapsed.value = !isHistorySidebarCollapsed.value
  setTimeout(syncCmdSlider, 260)
}

async function loadMySessions() {
  if (!sessionStorage.getItem('token')) {
    mySessions.value = []
    loadingSessions.value = false
    return
  }
  try {
    loadingSessions.value = true
    const res = await getMyServiceSessions({ pageNum: 1, pageSize: 50 })
    if (res && res.code === 200 && res.rows) {
      mySessions.value = res.rows
    }
  } catch (e) {
    console.warn('获取历史会话列表异常:', e)
  } finally {
    loadingSessions.value = false
  }
}

async function handleSwitchSession(session) {
  if (isTyping.value) {
    ElMessage.warning('AI正在回答中，请稍候再切换会话')
    return
  }
  if (String(session.id) === String(sessionId.value)) return
  try {
    const res = await getServiceSession(session.id)
    if (res && res.code === 200 && res.data) {
      applySession(res.data)
      scrollToBottom()
      ElMessage.success(`已切换至会话【${getSessionTitle(session)}】`)
    }
  } catch (e) {
    ElMessage.error('加载会话失败：' + (e.message || '未知错误'))
  }
}

async function handleCreateNewSession() {
  if (isTyping.value) {
    ElMessage.warning('AI正在回答中，请稍候再新建会话')
    return
  }
  try {
    const user = userInfo()
    const res = await createServiceSession({ userName: user.nickname || user.username || '访客用户' })
    if (res && res.code === 200 && res.data) {
      applySession(res.data)
      messages.value = [welcomeMessage()]
      ElMessage.success('已为您开启全新会话')
      await loadMySessions()
    }
  } catch (e) {
    resetSession()
  }
}

async function handleArchiveSession(session, archive) {
  if (isTyping.value) {
    ElMessage.warning('AI正在回答中，请稍候再操作')
    return
  }
  try {
    const res = await archiveServiceSession(session.id, archive)
    if (res && res.code === 200) {
      ElMessage.success(archive ? '会话已成功归档' : '会话已恢复至活跃列表')
      await loadMySessions()
    } else {
      ElMessage.error(res?.msg || '操作失败')
    }
  } catch (e) {
    ElMessage.error('归档操作失败：' + (e.message || '网络异常'))
  }
}

async function handleDeleteSession(session) {
  if (isTyping.value) {
    ElMessage.warning('AI正在回答中，请稍候再操作')
    return
  }
  try {
    const res = await deleteServiceSession(session.id)
    if (res && res.code === 200) {
      ElMessage.success('会话已成功删除')
      if (String(session.id) === String(sessionId.value)) {
        await handleCreateNewSession()
      } else {
        await loadMySessions()
      }
    } else {
      ElMessage.error(res?.msg || '删除失败')
    }
  } catch (e) {
    ElMessage.error('删除会话失败：' + (e.message || '网络异常'))
  }
}

function getSessionTitle(item) {
  if (item.lastMessage) {
    const clean = item.lastMessage
      .replace(/\[IMG_ATTACHMENT:[^\]]+\]/g, '[图片]')
      .replace(/\[ACTION_VIEW_PATH:[\s\S]+?\]/g, '')
      .replace(/\[AGENT_ACTION_CARD:[\s\S]+?\]/g, '')
      .replace(/[#*`_>]/g, '')
      .trim()
    if (clean) return clean.length > 18 ? clean.substring(0, 18) + '...' : clean
  }
  return `咨询会话 #${String(item.id).slice(-4)}`
}

function formatSessionDate(dateStr) {
  if (!dateStr) return ''
  const d = new Date(dateStr)
  if (isNaN(d.getTime())) return String(dateStr).slice(0, 10)
  const now = new Date()
  const isToday = d.toDateString() === now.toDateString()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  const h = String(d.getHours()).padStart(2, '0')
  const min = String(d.getMinutes()).padStart(2, '0')
  return isToday ? `今天 ${h}:${min}` : `${m}-${day} ${h}:${min}`
}

const statusText = computed(() => ({
  ai: 'AI客服在线',
  closed: '服务已结束',
}[serviceStatus.value] || 'AI客服在线'))

const faqCategories = computed(() => ['全部', ...new Set(faqList.value.map((faq) => faq.category).filter(Boolean))])
const filteredFaqs = computed(() => {
  if (activeFaqCategory.value === '全部') return faqList.value.slice(0, 8)
  return faqList.value.filter((faq) => faq.category === activeFaqCategory.value).slice(0, 8)
})

function welcomeMessage() {
  return {
    id: `welcome-${Date.now()}`,
    type: 'ai',
    senderName: 'AI客服',
    content: '您好！我是智问学伴的智能客服小智 🤖\n课程学习、订单支付、账号登录等问题都可以咨询我。',
    time: getTime(),
  }
}

function getTime() {
  const date = new Date()
  return `${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`
}

function formatMessageTime(value) {
  const text = String(value || '')
  const matched = text.match(/(\d{2}:\d{2})(?::\d{2})?$/)
  return matched ? matched[1] : text
}

function userInfo() {
  try {
    return JSON.parse(sessionStorage.getItem('userInfo') || '{}')
  } catch (error) {
    return {}
  }
}

function scrollToBottom() {
  nextTick(() => {
    if (messagesRef.value) messagesRef.value.scrollTop = messagesRef.value.scrollHeight
  })
}

function addLocalMessage(type, content, senderName, costSeconds = null, imageUrl = '') {
  messages.value.push({
    id: `${type}-${Date.now()}-${Math.random()}`,
    type,
    senderName: senderName || (type === 'user' ? '我' : 'AI客服'),
    content,
    imageUrl,
    time: getTime(),
    costSeconds,
  })
  scrollToBottom()
}

function normalizeStatus(value) {
  return Number(value) === 3 || value === 'closed' ? 'closed' : 'ai'
}

function normalizeMessage(message) {
  if (!message) return null
  const messageType = Number(message.messageType)
  return {
    id: message.id || `message-${Date.now()}-${Math.random()}`,
    type: message.type || (messageType === 1 ? 'user' : 'ai'),
    senderName: message.senderName || (messageType === 1 ? '我' : 'AI客服'),
    content: message.content || '',
    isFallback: Number(message.isFallback) === 1,
    time: message.time || message.createTime || getTime(),
    costSeconds: message.costSeconds || null,
  }
}

function applySession(session) {
  if (!session) return
  sessionId.value = String(session.id || session.sessionId || '')
  if (sessionId.value) sessionStorage.setItem(SESSION_KEY, sessionId.value)
  serviceStatus.value = normalizeStatus(session.status)
  const serverMessages = (session.messages || []).map(normalizeMessage).filter(Boolean)
  if (serverMessages.length) messages.value = serverMessages
  if (session.evaluation) {
    score.value = session.evaluation.score || 0
    selectedTags.value = session.evaluation.tags || []
    comment.value = session.evaluation.comment || ''
  }
}

async function ensureSession(user) {
  if (sessionId.value) return sessionId.value
  const response = await createServiceSession({ userName: user.nickname || user.username || '访客用户' })
  if (response.code !== 200 || !response.data?.id) throw new Error(response.msg || '客服会话创建失败')
  applySession(response.data)
  return sessionId.value
}

async function sendMessage() {
  if (isVoiceRecording.value) stopVoiceInput()
  const question = inputMessage.value.trim()
  const attachedImg = pendingImage.value
  if ((!question && !attachedImg) || isTyping.value || uploadingImage.value || serviceStatus.value !== 'ai') return

  const user = userInfo()
  addLocalMessage(
    'user',
    question || '（发送了一张图片，请帮我识别分析）',
    user.nickname || user.username || '我',
    null,
    attachedImg?.previewUrl || ''
  )
  inputMessage.value = ''
  clearPendingImage()
  isTyping.value = true

  const startTs = performance.now()
  executingSeconds.value = 0
  if (executingTimer) clearInterval(executingTimer)
  executingTimer = setInterval(() => {
    executingSeconds.value = Math.max(0, (performance.now() - startTs) / 1000)
  }, 100)

  let costSec = null
  try {
    const currentSessionId = await ensureSession(user)
    const response = await sendServiceMessage(currentSessionId, {
      content: question,
      imageUrl: attachedImg?.imageUrl || undefined,
      imageBase64: attachedImg?.imageBase64 || undefined,
      apiKey: pixelApiEnabled.value ? pixelApiKey.value : undefined,
      model: pixelApiEnabled.value ? pixelModel.value : undefined,
    })
    if (response.code !== 200 || !response.data) throw new Error(response.msg || response.message || '客服暂时不可用')
    costSec = ((performance.now() - startTs) / 1000).toFixed(1)
    applySession(response.data.session)
    const reply = normalizeMessage(response.data.message)
    if (reply) reply.costSeconds = costSec

    const sessionMessages = response.data.session?.messages || []
    const replyAlreadyIncluded = reply && sessionMessages.some((message) => String(message.id) === String(reply.id))
    let latestReplyMsg = null
    if (reply && !replyAlreadyIncluded) {
      const content = reply.isFallback && pixelApiEnabled.value
        ? `智能服务繁忙，已为您切换知识库回答：\n${reply.content}`
        : reply.content
      addLocalMessage(reply.type, content, reply.senderName, costSec)
      latestReplyMsg = messages.value[messages.value.length - 1]
    } else if (messages.value.length > 0) {
      const lastMsg = messages.value[messages.value.length - 1]
      if (lastMsg.type === 'ai') {
        lastMsg.costSeconds = costSec
        latestReplyMsg = lastMsg
      }
    }

    // 仅对本次刚返回的 AI 操作卡片触发自动代办与实时业务数据加载（不重复触发历史记录）
    if (latestReplyMsg) {
      const card = parseActionCardPayload(latestReplyMsg.content)
      if (card) {
        runCardAutoActions(card, latestReplyMsg.id)
      }
    }
  } catch (error) {
    costSec = ((performance.now() - startTs) / 1000).toFixed(1)
    const rawError = String(error.message || '')
    const isInvalidApiKey = /invalid api key|incorrect api key|无效.*key|401|403/i.test(rawError)
    const errorMessage = isInvalidApiKey
      ? '智能客服服务凭证无效或已过期，请在管理端配置正确的接入凭证。'
      : pixelApiEnabled.value
        ? `智能客服接口响应异常：${rawError || '请检查网络连接或稍后重试。'}`
        : '抱歉，客服服务暂时不可用，请稍后再试。'
    addLocalMessage('ai', errorMessage, 'AI客服', costSec)
  } finally {
    if (executingTimer) {
      clearInterval(executingTimer)
      executingTimer = null
    }
    isTyping.value = false
    loadMySessions()
  }
}

function sendQuickQuestion(question) {
  if (serviceStatus.value !== 'ai' || isTyping.value) return
  inputMessage.value = question
  sendMessage()
}

async function submitEvaluation() {
  if (!sessionId.value || !score.value) return
  try {
    const response = await evaluateService(sessionId.value, {
      score: score.value,
      tags: selectedTags.value,
      comment: comment.value,
    })
    if (response.code !== 200) throw new Error(response.message)
    serviceStatus.value = 'closed'
    showEvaluation.value = false
    ElMessage.success('感谢您的评价')
  } catch (error) {
    ElMessage.error('评价提交失败，请稍后重试')
  }
}

function resetSession() {
  sessionId.value = ''
  sessionStorage.removeItem(SESSION_KEY)
  serviceStatus.value = 'ai'
  showEvaluation.value = false
  score.value = 0
  comment.value = ''
  selectedTags.value = []
  messages.value = [welcomeMessage()]
  scrollToBottom()
}

onMounted(async () => {
  syncCurrentUser()
  window.addEventListener('user-profile-updated', syncCurrentUser)
  try {
    loadMySessions()
    const faqResponse = await getServiceFaqs({ enabled: 1 })
    if (faqResponse.code === 200) faqList.value = faqResponse.data || []

    if (sessionId.value) {
      const sessionResponse = await getServiceSession(sessionId.value)
      if (sessionResponse && sessionResponse.code === 200 && sessionResponse.data) {
        applySession(sessionResponse.data)
      } else {
        // 会话已被自动清理或不存在，重置为新会话状态
        resetSession()
      }
    }
  } catch (error) {
    // 接口失败时重置并保留页面的基础问候语和输入能力。
    resetSession()
  }
  scrollToBottom()
  nextTick(syncCmdSlider)
  window.addEventListener('resize', syncCmdSlider)
})

onBeforeUnmount(() => {
  stopCmdSliderDrag()
  window.removeEventListener('resize', syncCmdSlider)
  window.removeEventListener('user-profile-updated', syncCurrentUser)
  if (executingTimer) {
    clearInterval(executingTimer)
    executingTimer = null
  }
})
</script>

<style scoped lang="scss">
.customer-service-page {
  min-height: calc(100vh - 70px);
  padding: 24px 0 48px;
  background: var(--sky);
  font-family: var(--cn);
}

.service-container {
  max-width: 1380px;
  width: 96%;
  margin: 0 auto;
}

.service-hero {
  background: radial-gradient(60% 80% at 50% 0%, rgba(36, 91, 99, 0.14), transparent 60%),
              radial-gradient(50% 70% at 5% 100%, rgba(36, 91, 99, 0.12), transparent 60%),
              linear-gradient(135deg, #ECEAE3, #ECEAE3 55%, #E5E2D9);
  border: 1px solid var(--line);
  border-radius: 18px;
  padding: 32px 36px;
  margin-bottom: 24px;
  box-shadow: var(--shadow);
}

.service-hero h1 {
  font-size: 28px;
  font-weight: 800;
  color: var(--ink);
  margin: 10px 0 8px;

  .accent {
    background: var(--grad);
    -webkit-background-clip: text;
    background-clip: text;
    color: transparent;
  }
}

.service-hero p {
  margin-top: 6px;
  color: var(--slate);
  font-size: 14.5px;
}

.mini-status-dot,
.online-mark {
  display: inline-block;
  border-radius: 50%;
  background: #67c23a;
  box-shadow: 0 0 0 4px rgba(103, 194, 58, 0.12);
}

.service-layout {
  --cs-panel-height: clamp(760px, calc(100vh - 170px), 840px);
  display: grid;
  grid-template-columns: 260px minmax(0, 1fr) 280px;
  align-items: stretch;
  gap: 16px;
  transition: all 0.3s ease;
}

.service-layout.history-collapsed {
  grid-template-columns: 60px minmax(0, 1fr) 280px;
}

@media (max-width: 1200px) {
  .service-layout {
    --cs-panel-height: 700px;
    grid-template-columns: 240px minmax(0, 1fr);
  }
  .service-layout.history-collapsed {
    grid-template-columns: 58px minmax(0, 1fr);
  }
  .service-sidebar {
    grid-column: 1 / -1;
    height: auto;
  }
  .faq-card {
    flex: initial;
  }
}

/* 1. 左侧长方形框架可折叠菜单栏 */
.history-sidebar {
  display: flex;
  flex-direction: column;
  height: var(--cs-panel-height);
  min-height: 0;
  box-sizing: border-box;
  background: #FCFCFA;
  border: 1px solid #E4E2DC;
  border-radius: 14px;
  box-shadow: 0 6px 22px rgba(29, 35, 42, 0.04);
  overflow: hidden;
  transition: all 0.3s cubic-bezier(0.4, 0, 0.2, 1);
}

.history-sidebar-inner {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  box-sizing: border-box;
  padding: 16px;
}

.history-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;
}

.history-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 15px;
  font-weight: 600;
  color: #242C34;
}

.collapse-toggle-btn {
  color: #5B6470;
  background: #ECEAE3;
  border: 0;

  &:hover {
    color: #245B63;
    background: #E0DDD5;
  }
}

.new-chat-btn {
  width: 100%;
  height: 38px;
  font-size: 14px;
  font-weight: 500;
  margin-bottom: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  background: linear-gradient(135deg, #245B63, #245B63);
  border: 0;
  box-shadow: 0 4px 12px rgba(36, 91, 99, 0.2);

  &:hover {
    background: linear-gradient(135deg, #1B464C, #245B63);
  }
}

.session-tabs {
  display: flex;
  gap: 6px;
  margin-bottom: 12px;
  padding: 3px;
  background: #ECEAE3;
  border-radius: 8px;

  button {
    flex: 1;
    padding: 6px 0;
    font-size: 12px;
    font-weight: 500;
    color: #5B6470;
    background: transparent;
    border: 0;
    border-radius: 6px;
    cursor: pointer;
    transition: all 0.2s;

    &.active {
      color: #245B63;
      background: #FCFCFA;
      box-shadow: 0 2px 6px rgba(29, 35, 42, 0.05);
      font-weight: 600;
    }
  }
}

.session-clean-tip {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 11px;
  color: #6C7582;
  margin-bottom: 8px;
  padding: 0 4px;
}

.session-list-wrap {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding-right: 2px;
  scrollbar-width: thin;

  &::-webkit-scrollbar {
    width: 4px;
  }

  &::-webkit-scrollbar-thumb {
    background: #CEC9BE;
    border-radius: 4px;
  }
}

.session-item-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 12px;
  border-radius: 8px;
  border: 1px solid transparent;
  background: #F8F7F3;
  cursor: pointer;
  transition: all 0.2s;

  &:hover {
    background: #ECEAE3;
    border-color: #E0DDD5;

    .session-item-actions {
      opacity: 1;
      pointer-events: auto;
    }
  }

  &.active {
    background: #E6EFEF;
    border-color: #B8CCCE;

    .session-indicator {
      background: #245B63;
      box-shadow: 0 0 0 3px rgba(36, 91, 99, 0.15);
    }

    .title-text {
      color: #1B464C;
      font-weight: 600;
    }
  }
}

.session-card-content {
  flex: 1;
  min-width: 0;
}

.session-card-title {
  display: flex;
  align-items: center;
  gap: 8px;
}

.session-indicator {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #6C7582;
  flex-shrink: 0;
}

.title-text {
  font-size: 13px;
  color: #3A444F;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.session-card-meta {
  margin-top: 3px;
  padding-left: 14px;
}

.session-time {
  font-size: 11px;
  color: #6C7582;
}

.session-item-actions {
  display: flex;
  align-items: center;
  gap: 2px;
  opacity: 0;
  pointer-events: none;
  transition: opacity 0.2s;

  .action-btn {
    padding: 4px;
    font-size: 14px;
    color: #5B6470;
    border-radius: 4px;

    &.archive-btn:hover {
      color: #A96E24;
      background: #fef3c7;
    }

    &.delete-btn:hover {
      color: #B4413C;
      background: #fee2e2;
    }
  }
}

/* 折叠极简状态 */
.history-sidebar-collapsed-inner {
  display: flex;
  flex-direction: column;
  align-items: center;
  height: 100%;
  min-height: 0;
  box-sizing: border-box;
  padding: 14px 6px;
  gap: 14px;

  .expand-toggle-btn {
    color: #5B6470;
    background: #ECEAE3;
    border: 0;

    &:hover {
      color: #245B63;
      background: #E0DDD5;
    }
  }

  .mini-new-btn {
    background: #245B63;
    border: 0;
    box-shadow: 0 4px 10px rgba(36, 91, 99, 0.25);
  }

  .mini-session-icons {
    display: flex;
    flex-direction: column;
    gap: 10px;
    margin-top: 10px;
  }

  .mini-session-dot {
    width: 36px;
    height: 36px;
    border-radius: 10px;
    background: #ECEAE3;
    display: flex;
    align-items: center;
    justify-content: center;
    color: #5B6470;
    font-size: 16px;
    cursor: pointer;
    transition: all 0.2s;

    &:hover {
      background: #E0DDD5;
      color: #245B63;
    }

    &.active {
      background: #E6EFEF;
      color: #245B63;
      border: 1px solid #B8CCCE;
    }
  }
}

.header-expand-btn {
  margin-right: 6px;
  color: #5B6470;
  background: #ECEAE3;
  border: 0;

  &:hover {
    color: #245B63;
    background: #E0DDD5;
  }
}

/* 2. 智能体执行中状态微卡片 */
.executing-message {
  .service-avatar.pulse-avatar {
    animation: avatarPulse 2s infinite ease-in-out;
  }
}

@keyframes avatarPulse {
  0%, 100% {
    transform: scale(1);
    box-shadow: 0 0 0 0 rgba(36, 91, 99, 0.4);
  }
  50% {
    transform: scale(1.05);
    box-shadow: 0 0 0 6px rgba(36, 91, 99, 0);
  }
}

.live-exec-tag {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-left: 8px;
  font-size: 11px;
  color: #245B63;
  background: #E6EFEF;
  padding: 2px 8px;
  border-radius: 12px;
  border: 1px solid #E6EFEF;

  .live-pulse-dot {
    width: 6px;
    height: 6px;
    border-radius: 50%;
    background: #245B63;
    animation: dotBlink 1.2s infinite;
  }
}

@keyframes dotBlink {
  0%, 100% { opacity: 1; transform: scale(1); }
  50% { opacity: 0.3; transform: scale(0.7); }
}

.executing-bubble {
  background: linear-gradient(145deg, #ffffff, #F8F7F3) !important;
  border: 1px solid #E0DDD5 !important;
  box-shadow: 0 8px 24px rgba(36, 91, 99, 0.08) !important;
  padding: 16px 18px !important;
  min-width: 340px;
  max-width: 480px;
}

.exec-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.exec-title-row {
  display: flex;
  align-items: center;
  gap: 8px;

  .exec-spinner-ring {
    width: 14px;
    height: 14px;
    border: 2px solid #9DB6B9;
    border-top-color: #245B63;
    border-radius: 50%;
    animation: spinRing 0.8s linear infinite;
  }

  .exec-title {
    font-size: 13px;
    font-weight: 600;
    color: #242C34;
  }
}

@keyframes spinRing {
  to { transform: rotate(360deg); }
}

.exec-timer-badge {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: #4F5965;
  background: #ECEAE3;
  padding: 3px 8px;
  border-radius: 12px;

  .timer-icon {
    color: #245B63;
  }

  .timer-number {
    color: #245B63;
    font-weight: 700;
    font-variant-numeric: tabular-nums;
  }
}

.exec-stage-card {
  background: #F8F7F3;
  border: 1px solid #E0DDD5;
  border-radius: 8px;
  padding: 10px 12px;
  margin-bottom: 10px;
}

.stage-info-row {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  margin-bottom: 8px;

  .stage-icon {
    font-size: 16px;
    line-height: 1.2;
  }

  .stage-texts {
    display: flex;
    flex-direction: column;
    gap: 2px;
  }

  .stage-name {
    font-size: 12px;
    font-weight: 600;
    color: #242C34;
  }

  .stage-desc {
    font-size: 11px;
    color: #5B6470;
  }
}

.exec-progress-track {
  width: 100%;
  height: 4px;
  background: #E0DDD5;
  border-radius: 2px;
  overflow: hidden;

  .exec-progress-fill {
    height: 100%;
    background: linear-gradient(90deg, #245B63, #5A878D, #245B63);
    background-size: 200% 100%;
    animation: progressGradient 2s ease infinite;
    transition: width 0.3s ease;
  }
}

@keyframes progressGradient {
  0% { background-position: 100% 0; }
  100% { background-position: -100% 0; }
}

.exec-footer-hint {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 11px;
  color: #6C7582;

  .heartbeat-wave {
    display: flex;
    align-items: center;
    gap: 3px;

    i {
      display: inline-block;
      width: 3px;
      height: 10px;
      background: #245B63;
      border-radius: 2px;
      animation: waveHeight 1.2s infinite ease-in-out;

      &:nth-child(2) { animation-delay: 0.15s; }
      &:nth-child(3) { animation-delay: 0.3s; }
      &:nth-child(4) { animation-delay: 0.45s; }
    }
  }
}

@keyframes waveHeight {
  0%, 100% { height: 4px; opacity: 0.4; }
  50% { height: 12px; opacity: 1; }
}

/* 3. 执行完成耗时徽章 */
.meta-cost-badge {
  margin-left: 8px;
  font-size: 11px;
  color: #2E7D5B;
  background: #E8F2ED;
  padding: 1px 6px;
  border-radius: 8px;
  border: 1px solid #d1fae5;
}

.execution-done-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-top: 10px;
  padding: 4px 10px;
  background: #F8F7F3;
  border: 1px solid #ECEAE3;
  border-radius: 6px;
  font-size: 12px;
  color: #5B6470;

  .done-check {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    width: 14px;
    height: 14px;
    border-radius: 50%;
    background: #2E7D5B;
    color: #fff;
    font-size: 10px;
    font-weight: 700;
  }

  .done-time strong {
    color: #2E7D5B;
    font-weight: 600;
  }
}

.service-sidebar {
  display: flex;
  flex-direction: column;
  height: var(--cs-panel-height);
  min-height: 0;
  gap: 16px;
}

.sidebar-card {
  padding: 20px;
  background: #FCFCFA;
  border: 1px solid #E4E2DC;
  border-radius: 14px;
  box-shadow: 0 6px 22px rgba(29, 35, 42, 0.04);
}

.service-intro-card {
  position: relative;
  flex-shrink: 0;
  display: grid;
  grid-template-columns: 54px 1fr 8px;
  align-items: center;
  gap: 12px;
}

.intro-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 54px;
  height: 54px;
  color: #fff;
  background: #245B63;
  border-radius: 8px;
}

.service-intro-card h2 {
  color: #1D232A;
  font-size: 16px;
}

.service-intro-card p {
  margin-top: 6px;
  color: #67c23a;
  font-size: 12px;
}

.online-mark {
  width: 8px;
  height: 8px;
}

.intro-divider {
  grid-column: 1 / -1;
  width: 100%;
  height: 1px;
  margin: 4px 0 2px;
  background: #E7E4DC;
}

.service-feature {
  display: flex;
  grid-column: 1 / -1;
  align-items: flex-start;
  gap: 12px;
  color: #8b94aa;
}

.service-feature .el-icon {
  margin-top: 2px;
  color: #245B63;
}

.service-feature span {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.service-feature strong {
  color: #3d4761;
  font-size: 13px;
  font-weight: 500;
}

.service-feature small {
  color: #9ba3b5;
  font-size: 12px;
}

.card-title-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
}

.card-title-row h3,
.help-card h3 {
  color: #27304a;
  font-size: 16px;
}

.card-title-row p {
  margin-top: 5px;
  color: #9ba3b5;
  font-size: 12px;
}

.card-title-row > .el-icon {
  color: #b3bbd0;
  font-size: 20px;
}

.faq-categories {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
  margin: 16px 0 10px;
}

.faq-categories::-webkit-scrollbar {
  display: none;
}

.faq-categories button {
  flex: 0 0 auto;
  padding: 5px 10px;
  color: #5B6470;
  font-size: 12px;
  background: #ECEAE3;
  border: 1px solid #E2DFD7;
  border-radius: 8px;
  cursor: pointer;
}

.faq-categories button.active {
  color: #245B63;
  background: #E2ECEA;
  border-color: #B8CCCE;
}

.faq-card {
  flex: 1 1 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.faq-list {
  flex: 1 1 0;
  min-height: 0;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  padding-right: 2px;
  scrollbar-width: thin;
}

.faq-list::-webkit-scrollbar {
  width: 4px;
}

.faq-list::-webkit-scrollbar-thumb {
  background: #CEC9BE;
  border-radius: 4px;
}

.faq-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
  padding: 11px 0;
  color: #3A444F;
  text-align: left;
  background: transparent;
  border: 0;
  border-bottom: 1px solid #EAE7DF;
  cursor: pointer;
}

.faq-item:last-child {
  border-bottom: 0;
}

.faq-item span {
  overflow: hidden;
  font-size: 13px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.faq-item .el-icon {
  flex-shrink: 0;
  color: #b4bdd0;
  transition: transform 0.2s;
}

.faq-item:hover {
  color: #245B63;
}

.faq-item:hover .el-icon {
  transform: translateX(3px);
  color: #245B63;
}

.faq-item:disabled {
  cursor: not-allowed;
  opacity: 0.55;
}

.help-card {
  flex-shrink: 0;
  display: flex;
  align-items: flex-start;
  gap: 12px;
  background: linear-gradient(135deg, #F4F3EF, #FCFCFA);
  border-color: #DCE3E1;
}

.help-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  width: 34px;
  height: 34px;
  color: #245B63;
  background: #E2ECEA;
  border-radius: 10px;
}

.help-card p {
  margin-top: 6px;
  color: #8b94aa;
  font-size: 12px;
  line-height: 1.6;
}

.chat-panel {
  display: flex;
  flex-direction: column;
  height: var(--cs-panel-height);
  min-height: 0;
  box-sizing: border-box;
  overflow: hidden;
  background: #FCFCFA;
  border: 1px solid #E4E2DC;
  border-radius: 14px;
  box-shadow: 0 8px 26px rgba(29, 35, 42, 0.05);
}

.chat-panel-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 19px 24px;
  background: #FCFCFA;
  border-bottom: 1px solid #E7E4DC;
}

.chat-title {
  display: flex;
  align-items: center;
  gap: 12px;
}

.chat-avatar {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  color: #fff;
  background: #245B63;
  border-radius: 13px;
}

.chat-title h2 {
  color: #1D232A;
  font-size: 17px;
}

.chat-title span {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 5px;
  color: #8f98ab;
  font-size: 12px;
}

.mini-status-dot {
  width: 6px;
  height: 6px;
  box-shadow: none;
}

.chat-header-actions {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.new-session-button {
  color: #7d879d;
}

.new-session-button:hover {
  color: #245B63;
  background: #E6EFEF;
}

.chat-messages {
  flex: 1 1 0;
  min-height: 0;
  overflow-y: auto;
  padding: 20px 24px 12px;
  background: #F4F3EF;
}

.conversation-date {
  width: fit-content;
  margin: 0 auto 20px;
  padding: 4px 11px;
  color: #6C7582;
  font-size: 11px;
  background: #E8E5DC;
  border-radius: 12px;
}

.message {
  display: flex;
  gap: 10px;
  margin-bottom: 20px;
}

.user-message {
  justify-content: flex-end;
}

.message-avatar {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  width: 32px;
  height: 32px;
  margin-top: 19px;
  color: #fff;
  border-radius: 10px;
}

.service-avatar {
  background: #245B63;
}

.user-avatar {
  background: linear-gradient(135deg, #2E7D5B, #245B63);
  border-radius: 50%;
  overflow: hidden;
  border: 1px solid rgba(24, 28, 32, 0.08);
  font-size: 13px;
  font-weight: 600;
}

.user-avatar-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.user-avatar-initial {
  line-height: 1;
}

.message-content {
  max-width: 74%;
}

.message-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 19px;
  color: #949db0;
  font-size: 12px;
}

.user-message .message-meta {
  justify-content: flex-end;
}

.message-meta time {
  color: #b4bbc9;
  font-size: 11px;
}

.message-bubble {
  padding: 12px 16px;
  color: #2B343C;
  font-size: 14px;
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-word;
  background: #FCFCFA;
  border: 1px solid #E2DFD7;
  border-radius: 4px 13px 13px 13px;
  box-shadow: 0 2px 8px rgba(29, 35, 42, 0.035);
}

.bubble-text {
  white-space: pre-wrap;
  word-break: break-word;
}

.agent-action-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 14px;
  padding: 12px 16px;
  background: linear-gradient(135deg, #ECEAE3 0%, #E6EFEF 100%);
  border: 1px solid #B8CCCE;
  border-radius: 10px;
  cursor: pointer;
  transition: all 0.25s ease;
  box-shadow: 0 2px 6px rgba(36, 91, 99, 0.08);
}

.agent-action-card:hover {
  background: linear-gradient(135deg, #ECEAE3 0%, #E6EFEF 100%);
  border-color: #9DB6B9;
  transform: translateY(-1px);
  box-shadow: 0 4px 12px rgba(36, 91, 99, 0.14);
}

.card-left {
  flex: 1;
}

.card-badge {
  display: inline-block;
  font-size: 11px;
  font-weight: 600;
  color: #1B464C;
  background: #E6EFEF;
  padding: 2px 7px;
  border-radius: 4px;
  margin-bottom: 5px;
}

.card-title {
  font-size: 13px;
  font-weight: 700;
  color: #1e3a8a;
  margin-bottom: 3px;
}

.card-desc {
  font-size: 11px;
  color: #4b5563;
  line-height: 1.4;
}

.card-right {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
  font-size: 13px;
  font-weight: 600;
  color: #245B63;
  background: #ffffff;
  padding: 6px 12px;
  border-radius: 6px;
  border: 1px solid #B8CCCE;
  transition: all 0.2s ease;
}

.agent-action-card:hover .card-right {
  background: #245B63;
  color: #ffffff;
  border-color: #245B63;
}

.user-message .message-bubble {
  color: #fff;
  background: #245B63;
  border: 0;
  border-radius: 13px 4px 13px 13px;
}

.typing-bubble {
  display: flex;
  align-items: center;
  gap: 5px;
  width: 64px;
  padding: 15px 14px;
}

.typing-bubble i {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #aab2c2;
  animation: bounce 1.4s infinite ease-in-out both;
}

.typing-bubble i:nth-child(2) { animation-delay: -0.16s; }
.typing-bubble i:nth-child(3) { animation-delay: -0.32s; }

@keyframes bounce {
  0%, 80%, 100% { transform: scale(0); }
  40% { transform: scale(1); }
}

.service-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  min-height: 62px;
  padding: 10px 24px;
  background: #FCFCFA;
  border-top: 1px solid #E7E4DC;
}

.action-state {
  display: flex;
  align-items: center;
  gap: 6px;
  color: #8b94aa;
  font-size: 12px;
}

.closed-icon {
  color: #67c23a;
  font-size: 16px;
}

.action-buttons {
  display: flex;
  gap: 8px;
}

.evaluation-panel {
  padding: 17px 24px 19px;
  background: #fffaf2;
  border-top: 1px solid #f4e4c7;
}

.evaluation-heading {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
}

.evaluation-heading h3 {
  color: #544735;
  font-size: 14px;
}

.evaluation-heading p {
  margin-top: 4px;
  color: #aa987d;
  font-size: 12px;
}

.evaluation-heading .el-button {
  padding-top: 0;
  color: #aa987d;
}

.evaluation-content {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-top: 13px;
}

.evaluation-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.evaluation-content :deep(.el-textarea) {
  width: 220px;
}

.chat-input-area {
  position: relative;
  padding: 14px 24px 18px;
  background: #FCFCFA;
  border-top: 1px solid #E7E4DC;
  transition: background 0.2s, border-color 0.2s;

  &.is-dragover {
    background: #EAF3F2;
    border-top-color: #245B63;
  }
}

.copilot-command-bar {
  display: flex;
  flex-direction: column;
  padding: 10px 24px;
  background: #F6F5F0;
  border-top: 1px solid #E7E4DC;
  transition: padding-bottom 0.26s cubic-bezier(0.22, 1, 0.36, 1);

  .cmd-bar-row {
    display: flex;
    align-items: center;
    gap: 8px;
    min-width: 0;
  }

  .cmd-bar-label {
    flex-shrink: 0;
    font-size: 11px;
    font-weight: 700;
    color: #245B63;
    background: #E2ECEA;
    padding: 4px 9px;
    line-height: 1.2;
    border-radius: 999px;
  }

  .cmd-scroll-btn {
    flex: 0 0 auto;
    width: 24px;
    height: 24px;
    border-radius: 50%;
    border: 1px solid #DFDCD3;
    background: #FCFCFA;
    color: #5B6470;
    font-size: 16px;
    line-height: 20px;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    cursor: pointer;
    transition: all 0.18s ease;

    &:hover {
      color: #245B63;
      border-color: #245B63;
      background: #E6EFEF;
    }
  }

  .cmd-chip-list {
    flex: 1;
    min-width: 0;
    display: flex;
    align-items: center;
    gap: 6px;
    overflow-x: auto;
    padding: 0;
    scrollbar-width: none;

    &::-webkit-scrollbar {
      display: none;
    }
  }

  .cmd-chip {
    flex: 0 0 auto;
    padding: 4px 10px;
    line-height: 1.35;
    font-size: 12px;
    color: #3A444F;
    background: #FCFCFA;
    border: 1px solid #DFDCD3;
    border-radius: 999px;
    cursor: pointer;
    transition: all 0.18s ease;

    &:hover:not(:disabled) {
      color: #245B63;
      border-color: #245B63;
      background: #EDF5F4;
      transform: translateY(-1px);
    }

    &:disabled {
      opacity: 0.5;
      cursor: not-allowed;
    }
  }

  .cmd-slider-drawer {
    height: 0;
    margin-top: 0;
    opacity: 0;
    overflow: hidden;
    transform: translateY(8px) scaleX(0.88);
    transform-origin: center bottom;
    pointer-events: none;
    display: flex;
    align-items: center;
    transition:
      height 0.26s cubic-bezier(0.22, 1, 0.36, 1),
      margin-top 0.26s cubic-bezier(0.22, 1, 0.36, 1),
      opacity 0.2s ease,
      transform 0.26s cubic-bezier(0.22, 1, 0.36, 1);
  }

  &.has-overflow:hover,
  &.is-dragging {
    padding-bottom: 8px;

    .cmd-slider-drawer {
      height: 14px;
      margin-top: 7px;
      opacity: 1;
      transform: translateY(0) scaleX(1);
      pointer-events: auto;
    }
  }

  .cmd-slider-track {
    position: relative;
    width: 100%;
    height: 6px;
    border-radius: 999px;
    background: #E5E2D9;
    cursor: pointer;
    user-select: none;
  }

  .cmd-slider-thumb {
    position: absolute;
    top: 0;
    height: 100%;
    border-radius: 999px;
    background: #9BB4B7;
    cursor: grab;
    transition: background-color 0.18s ease, box-shadow 0.18s ease;

    &:hover {
      background: #245B63;
      box-shadow: 0 1px 6px rgba(36, 91, 99, 0.28);
    }
  }

  &.is-dragging .cmd-slider-thumb {
    background: #1B464C;
    cursor: grabbing;
    box-shadow: 0 1px 8px rgba(36, 91, 99, 0.35);
  }
}

.voice-listening-banner {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
  padding: 8px 12px;
  border-radius: 10px;
  background: #FEF2F2;
  border: 1px solid #FECACA;

  .voice-status-text {
    flex: 1;
    min-width: 0;
    font-size: 12px;
    color: #991B1B;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }

  .voice-wave-bars {
    display: inline-flex;
    align-items: center;
    gap: 3px;
    height: 16px;

    i {
      display: block;
      width: 3px;
      height: 100%;
      border-radius: 2px;
      background: #DC2626;
      animation: voice-bar 0.8s ease-in-out infinite;

      &:nth-child(2) { animation-delay: 0.15s; }
      &:nth-child(3) { animation-delay: 0.3s; }
      &:nth-child(4) { animation-delay: 0.45s; }
    }
  }
}

.pending-image-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
  padding: 8px 12px;
  border-radius: 10px;
  background: #F4F3EF;
  border: 1px solid #DFDCD3;

  .pending-thumb {
    width: 44px;
    height: 44px;
    border-radius: 8px;
    object-fit: cover;
    border: 1px solid #D5D1C7;
    flex-shrink: 0;
  }

  .pending-meta {
    flex: 1;
    min-width: 0;
    display: flex;
    flex-direction: column;
    gap: 2px;

    .pending-name {
      font-size: 12px;
      font-weight: 600;
      color: #1D232A;
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }

    .pending-sub {
      font-size: 11px;
      color: #245B63;
    }
  }

  .img-uploading-hint {
    font-size: 12px;
    color: #5B6470;
  }
}

.composer-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.composer-tools {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

.composer-tool-btn {
  width: 40px;
  height: 40px;
  border-color: #DDD9CE;
  background: #F4F3EF;
  color: #3A444F;
  margin-left: 0 !important;
  transition: all 0.2s ease;

  &:hover:not(:disabled) {
    color: #245B63;
    border-color: #245B63;
    background: #E8F1F0;
  }

  &.is-recording {
    color: #FFFFFF;
    background: #DC2626;
    border-color: #DC2626;
    box-shadow: 0 0 0 4px rgba(220, 38, 38, 0.2);
    animation: mic-pulse 1.2s infinite;
  }
}

.message-image-wrap {
  margin-bottom: 8px;

  .chat-attached-image {
    max-width: 240px;
    max-height: 220px;
    border-radius: 10px;
    border: 1px solid rgba(255, 255, 255, 0.35);
    cursor: zoom-in;
    display: block;
  }
}

@keyframes voice-bar {
  0%, 100% { transform: scaleY(0.35); }
  50% { transform: scaleY(1); }
}

@keyframes mic-pulse {
  0%, 100% { box-shadow: 0 0 0 0 rgba(220, 38, 38, 0.35); }
  50% { box-shadow: 0 0 0 7px rgba(220, 38, 38, 0); }
}

.message-input :deep(.el-input__wrapper) {
  min-height: 42px;
  background: #F4F3EF;
  box-shadow: 0 0 0 1px #DDD9CE inset;
}

.message-input :deep(.el-input-group__append) {
  padding: 0;
  background: #245B63;
  border-color: transparent;
}

.message-input :deep(.el-input-group__append .el-button) {
  height: 42px;
  padding: 0 22px;
  color: #fff;
  border: 0;
}

.input-tip {
  display: block;
  margin-top: 7px;
  color: #b1b8c7;
  font-size: 11px;
}


@media (max-width: 1220px) {
  .service-container {
    width: calc(100% - 40px);
  }
}

@media (max-width: 900px) {
  .service-layout {
    grid-template-columns: 1fr;
  }

  .history-sidebar {
    height: auto;
  }

  .history-sidebar-inner,
  .history-sidebar-collapsed-inner {
    height: auto;
    max-height: 360px;
  }

  .chat-panel {
    height: auto;
    min-height: 650px;
  }

  .chat-messages {
    min-height: 340px;
    max-height: 460px;
  }

  .service-sidebar {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    height: auto;
  }

  .help-card {
    grid-column: 1 / -1;
  }
}

@media (max-width: 620px) {
  .customer-service-page {
    padding-top: 20px;
  }

  .service-container {
    width: calc(100% - 24px);
  }

  .service-hero {
    display: block;
  }


  .service-sidebar {
    display: flex;
  }

  .chat-panel {
    min-height: 650px;
  }

  .chat-panel-header,
  .chat-messages,
  .service-actions,
  .evaluation-panel,
  .chat-input-area {
    padding-left: 16px;
    padding-right: 16px;
  }

  .service-actions,
  .evaluation-content {
    align-items: flex-start;
    flex-direction: column;
  }

  .action-buttons,
  .action-buttons .el-button {
    width: 100%;
  }

  .evaluation-content :deep(.el-textarea) {
    width: 100%;
  }
}
</style>

