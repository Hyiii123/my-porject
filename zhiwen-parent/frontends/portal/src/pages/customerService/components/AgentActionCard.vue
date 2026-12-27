<template>
  <div v-if="card" class="agent-interactive-container">
    <!-- 特殊图文卡片：课程推荐与一键购课/加购 -->
    <div v-if="card.action === 'course_purchase'" class="agent-interactive-card course-action-card">
      <div class="card-header">
        <span class="tag-badge course-badge">🛒 智能推荐 · 专属购课通道</span>
        <span class="sub-badge">{{ card.lessons || 0 }} 课时</span>
      </div>
      <div class="card-body">
        <div class="course-thumb">
          <img
            :src="card.cover || card.coverUrl || defaultCover"
            :alt="card.title"
            @error="onImgError"
          />
        </div>
        <div class="course-meta">
          <div class="course-title">{{ card.title }}</div>
          <div class="course-teacher">主讲：{{ card.teacherName || '金牌讲师团队' }}</div>
          <div class="course-pricing">
            <span v-if="isFreeCourse" class="free-price">限时免费</span>
            <template v-else>
              <span class="curr-price">¥{{ formatYuan(card.price) }}</span>
              <span v-if="Number(card.originalPrice || 0) > Number(card.price || 0)" class="orig-price">
                ¥{{ formatYuan(card.originalPrice) }}
              </span>
            </template>
          </div>
        </div>
      </div>
      <div class="card-footer">
        <template v-if="isFreeCourse">
          <el-button
            type="success"
            size="small"
            round
            :loading="actionLoading[messageId + '_enroll']"
            :disabled="actionDone[messageId + '_enroll']"
            @click="$emit('enroll-free', card, messageId)"
          >
            {{ actionDone[messageId + '_enroll'] ? '✅ 已报名成功' : '🎓 立即免费报名' }}
          </el-button>
          <el-button
            v-if="actionDone[messageId + '_enroll']"
            type="primary"
            size="small"
            round
            @click="$emit('go-learning', card.courseId)"
          >
            ▶️ 立即开始学习
          </el-button>
        </template>
        <template v-else>
          <el-button
            type="warning"
            size="small"
            round
            plain
            :loading="actionLoading[messageId + '_cart']"
            :disabled="actionDone[messageId + '_cart']"
            @click="$emit('add-cart', card, messageId)"
          >
            {{ actionDone[messageId + '_cart'] ? '✅ 已在购物车' : '🛒 加入购物车' }}
          </el-button>
          <el-button type="primary" size="small" round @click="$emit('checkout', card)">
            💳 立即结算
          </el-button>
        </template>
      </div>
    </div>

    <!-- 其余 19 种全端标准交互卡片统一由配置注册表 + 实时业务数据面板驱动 -->
    <div v-else-if="spec" class="agent-interactive-card" :class="spec.cardClass">
      <div class="card-header">
        <span class="tag-badge" :class="spec.badgeClass">{{ spec.badge }}</span>
        <span v-if="spec.voiceBadge" class="voice-badge">
          <i class="wave-icon" /> {{ spec.voiceBadge }}
        </span>
        <span
          v-else-if="spec.subBadge"
          class="sub-badge"
          :class="spec.subBadgeClass"
        >
          {{ spec.subBadge(card) }}
        </span>
      </div>
      <div class="card-body">
        <div class="card-icon-box" :class="spec.iconClass">
          <span v-if="spec.emoji" class="coin-emoji">{{ spec.emoji }}</span>
          <el-icon v-else-if="iconComp" :size="26"><component :is="iconComp" /></el-icon>
        </div>
        <div :class="spec.metaClass">
          <div :class="spec.titleClass">{{ spec.title(card, ctx) }}</div>
          <div v-if="spec.subtitle" :class="spec.subClass">{{ spec.subtitle(card, ctx) }}</div>
          <div :class="spec.descClass">{{ spec.desc(card, ctx) }}</div>
        </div>
      </div>

      <!-- 实时业务数据扩展区（对话内直接查/改/执行，无需跳转） -->
      <div v-if="panelData" class="card-live-panel">
        <div v-if="panelData.summaryLines?.length" class="live-summary-list">
          <div v-for="(line, i) in panelData.summaryLines" :key="i" class="live-summary-row">
            {{ line }}
          </div>
        </div>

        <!-- 实时订单行（支持取消待付款 / 去支付） -->
        <div v-if="panelData.orders?.length" class="live-item-list">
          <div v-for="ord in panelData.orders" :key="ord.id" class="live-item-row">
            <div class="live-item-info">
              <span class="live-item-title">{{ ord.title }}</span>
              <span class="live-item-sub">单号 {{ ord.orderNo }} · {{ ord.statusLabel }} · ¥{{ ord.amountText }}</span>
            </div>
            <div class="live-item-ops">
              <el-button
                v-if="ord.canPay"
                type="primary"
                size="small"
                link
                @click="$emit('pay-order', ord.id)"
              >去支付</el-button>
              <el-button
                v-if="ord.canCancel"
                type="danger"
                size="small"
                link
                :loading="actionLoading[`cancel_${ord.id}`]"
                @click="$emit('cancel-order', ord.id, messageId)"
              >取消</el-button>
            </div>
          </div>
        </div>

        <!-- 实时购物车课程行（支持单条移出） -->
        <div v-if="panelData.cartItems?.length" class="live-item-list">
          <div v-for="item in panelData.cartItems" :key="item.id" class="live-item-row">
            <div class="live-item-info">
              <span class="live-item-title">{{ item.title }}</span>
              <span class="live-item-sub">¥{{ item.priceText }}</span>
            </div>
            <div class="live-item-ops">
              <el-button
                type="danger"
                size="small"
                link
                :loading="actionLoading[`rmcart_${item.id}`]"
                @click="$emit('remove-cart-item', item.id, messageId)"
              >移出</el-button>
            </div>
          </div>
        </div>

        <!-- 实时在学课程行（支持一键续播） -->
        <div v-if="panelData.courses?.length" class="live-item-list">
          <div v-for="course in panelData.courses" :key="course.courseId" class="live-item-row">
            <div class="live-item-info">
              <span class="live-item-title">{{ course.title }}</span>
              <span class="live-item-sub">已学 {{ course.progress }}%</span>
            </div>
            <div class="live-item-ops">
              <el-button
                type="primary"
                size="small"
                link
                @click="$emit('go-learning', course.courseId)"
              >▶️ 继续学</el-button>
            </div>
          </div>
        </div>

        <!-- 实时站内通知行 -->
        <div v-if="panelData.notifications?.length" class="live-item-list">
          <div v-for="n in panelData.notifications" :key="n.id" class="live-item-row">
            <div class="live-item-info">
              <span class="live-item-title">
                <i v-if="!n.isRead" class="unread-dot" />{{ n.title }}
              </span>
              <span class="live-item-sub">{{ n.content }}</span>
            </div>
          </div>
        </div>
      </div>

      <div class="card-footer">
        <el-button
          v-for="(btn, idx) in renderedButtons"
          :key="idx"
          :type="btn.type"
          :plain="Boolean(btn.plain)"
          :loading="Boolean(btn.loading)"
          :disabled="Boolean(btn.disabled)"
          :class="btn.extraClass"
          size="small"
          round
          @click="handleButtonClick(btn)"
        >
          {{ btn.label }}
        </el-button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import {
  Headset, Document, Reading, Trophy, Wallet, Tickets,
  ShoppingCart, Notebook, Medal, Compass, Bell, Collection, Star, Suitcase, Cpu
} from '@element-plus/icons-vue'
import { createImgErrorHandler } from '@zhiwen/shared'
import { ACTION_CARD_REGISTRY } from './actionCardRegistry.js'

const ICON_MAP = {
  Headset, Document, Reading, Trophy, Wallet, Tickets,
  ShoppingCart, Notebook, Medal, Compass, Bell, Collection, Star, Suitcase, Cpu
}

const props = defineProps({
  content: { type: String, default: '' },
  messageId: { type: [String, Number], default: '' },
  defaultCover: { type: String, default: '/default-cover.svg' },
  actionLoading: { type: Object, default: () => ({}) },
  actionDone: { type: Object, default: () => ({}) },
  liveData: { type: Object, default: () => ({}) },
})

const emit = defineEmits([
  'enroll-free',
  'go-learning',
  'add-cart',
  'checkout',
  'launch-interview',
  'sign-in',
  'save-note',
  'claim-all-coupons',
  'exchange-coupon',
  'load-cart',
  'clear-cart',
  'remove-cart-item',
  'load-orders',
  'cancel-order',
  'pay-order',
  'load-learning',
  'mark-all-read',
  'trigger-remind',
  'sync-mistakes',
])

const router = useRouter()
const onImgError = createImgErrorHandler(props.defaultCover)

const card = computed(() => {
  const match = (props.content || '').match(/\[AGENT_ACTION_CARD:([\s\S]+?)\]/)
  if (!match) return null
  try {
    return JSON.parse(match[1].trim())
  } catch (e) {
    console.error('Failed to parse agent action card:', e)
    return null
  }
})

const spec = computed(() => (card.value ? ACTION_CARD_REGISTRY[card.value.action] || null : null))
const iconComp = computed(() => (spec.value?.icon ? ICON_MAP[spec.value.icon] : null))
const panelData = computed(() => props.liveData?.[props.messageId] || null)
const isFreeCourse = computed(
  () => card.value && (card.value.isFree == 1 || Number(card.value.price || 0) === 0)
)
const ctx = computed(() => ({
  messageId: props.messageId,
  actionLoading: props.actionLoading,
  actionDone: props.actionDone,
}))
const renderedButtons = computed(() => (spec.value && card.value ? spec.value.buttons(card.value, ctx.value) : []))

const formatYuan = (cents) => (Number(cents || 0) / 100).toFixed(2)

const HANDLER_EVENTS = {
  signIn: () => emit('sign-in'),
  saveNote: () => emit('save-note', card.value, props.messageId),
  claimAllCoupons: () => emit('claim-all-coupons', props.messageId),
  exchangeCoupon: () => emit('exchange-coupon', card.value, props.messageId),
  loadCart: () => emit('load-cart', props.messageId),
  clearCart: () => emit('clear-cart', props.messageId),
  loadOrders: () => emit('load-orders', card.value, props.messageId),
  loadLearning: () => emit('load-learning', props.messageId),
  markAllRead: () => emit('mark-all-read', props.messageId),
  triggerRemind: () => emit('trigger-remind', props.messageId),
  syncMistakes: () => emit('sync-mistakes', props.messageId),
}

const handleButtonClick = (btn) => {
  if (btn.route) {
    router.push(btn.route)
    return
  }
  if (btn.handler === 'launchInterview') {
    emit('launch-interview', btn.payload)
    return
  }
  HANDLER_EVENTS[btn.handler]?.()
}
</script>

<style scoped lang="scss">
.agent-interactive-container {
  margin-top: 12px;
  width: 100%;
}

.agent-interactive-card {
  background: #ffffff;
  border-radius: 12px;
  border: 1px solid #E0DDD5;
  box-shadow: 0 4px 16px rgba(15, 23, 42, 0.06);
  padding: 14px 16px;
  transition: all 0.25s ease;
  overflow: hidden;

  &:hover {
    box-shadow: 0 6px 20px rgba(15, 23, 42, 0.1);
    border-color: #CEC9BE;
  }

  .card-header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-bottom: 12px;
    padding-bottom: 8px;
    border-bottom: 1px solid #ECEAE3;

    .tag-badge {
      font-size: 12px;
      font-weight: 700;
      padding: 3px 8px;
      border-radius: 6px;
      display: inline-flex;
      align-items: center;
      gap: 4px;

      &.course-badge { background: #E6EFEF; color: #245B63; }
      &.interview-badge { background: #fdf2f8; color: #db2777; }
      &.signin-badge { background: #fefce8; color: #ca8a04; }
      &.resume-badge { background: #f0fdf4; color: #2E7D5B; }
      &.learning-badge { background: #f5f3ff; color: #4A6572; }
      &.order-badge { background: #fff7ed; color: #ea580c; }
      &.coupon-badge { background: #fef2f2; color: #B4413C; }
      &.cart-badge { background: #f0fdfa; color: #0d9488; }
      &.exam-badge { background: #ECEAE3; color: #4F5965; }
      &.note-badge { background: #fefce8; color: #b45309; }
      &.points-badge { background: #F5EDE0; color: #A96E24; }
      &.portrait-badge { background: #E6EFEF; color: #4A6572; }
      &.notify-badge { background: #eff6ff; color: #1d4ed8; }
      &.mistake-badge { background: #faf5ff; color: #7e22ce; }
      &.vip-badge { background: #fffbeb; color: #b45309; }
      &.cert-badge { background: #ecfdf5; color: #047857; }
      &.arena-badge { background: #eef2ff; color: #3730a3; }
      &.nav-badge { background: #f3f4f6; color: #374151; }
    }

    .sub-badge {
      font-size: 11px;
      font-weight: 600;
      color: #5B6470;
      background: #ECEAE3;
      padding: 2px 8px;
      border-radius: 12px;

      &.score-badge { background: #dcfce7; color: #15803d; }
    }

    .voice-badge {
      font-size: 11px;
      color: #be185d;
      background: #fce7f3;
      padding: 2px 8px;
      border-radius: 12px;
      display: inline-flex;
      align-items: center;
      gap: 4px;
      font-weight: 600;

      .wave-icon {
        display: inline-block;
        width: 6px;
        height: 6px;
        border-radius: 50%;
        background: #ec4899;
        animation: card-pulse 1.5s infinite;
      }
    }
  }

  .card-body {
    display: flex;
    align-items: center;
    gap: 14px;
    margin-bottom: 12px;

    .course-thumb {
      width: 80px;
      height: 52px;
      border-radius: 6px;
      overflow: hidden;
      flex-shrink: 0;
      background: #1D232A;
      border: 1px solid #E0DDD5;

      img { width: 100%; height: 100%; object-fit: cover; }
    }

    .course-meta,
    [class$='-meta'] {
      flex: 1;
      min-width: 0;

      .course-title,
      .job-title,
      [class$='-title'] {
        font-size: 13px;
        font-weight: 700;
        color: #1D232A;
        margin-bottom: 3px;
        white-space: nowrap;
        overflow: hidden;
        text-overflow: ellipsis;
      }

      .course-teacher,
      .company-tag,
      [class$='-desc'] {
        font-size: 11px;
        color: #4F5965;
        margin-bottom: 2px;
        line-height: 1.4;
      }

      .status-tip { font-size: 11px; color: #6C7582; }

      .course-pricing {
        display: flex;
        align-items: baseline;
        gap: 6px;

        .free-price { font-size: 13px; font-weight: 700; color: #2E7D5B; }
        .curr-price { font-size: 14px; font-weight: 800; color: #e11d48; }
        .orig-price { font-size: 11px; color: #6C7582; text-decoration: line-through; }
      }
    }

    .card-icon-box {
      width: 48px;
      height: 48px;
      border-radius: 10px;
      display: flex;
      align-items: center;
      justify-content: center;
      flex-shrink: 0;

      &.interview-icon { background: #fdf2f8; color: #db2777; }
      &.signin-icon { background: #fef9c3; .coin-emoji { font-size: 24px; } }
      &.resume-icon { background: #f0fdf4; color: #2E7D5B; }
      &.learning-icon { background: #f5f3ff; color: #4A6572; }
      &.order-icon { background: #ffedd5; color: #ea580c; }
      &.coupon-icon { background: #fee2e2; color: #B4413C; }
      &.cart-icon { background: #ccfbf1; color: #0d9488; }
      &.exam-icon { background: #ECEAE3; color: #4F5965; }
      &.note-icon { background: #fef3c7; color: #A96E24; }
      &.points-icon { background: #fef3c7; color: #b45309; }
      &.portrait-icon { background: #e0e7ff; color: #4338ca; }
      &.notify-icon { background: #dbeafe; color: #1d4ed8; }
      &.mistake-icon { background: #f3e8ff; color: #7e22ce; }
      &.vip-icon { background: #fef3c7; color: #b45309; }
      &.cert-icon { background: #d1fae5; color: #047857; }
      &.arena-icon { background: #e0e7ff; color: #3730a3; }
      &.nav-icon { background: #f3f4f6; color: #374151; }
    }
  }

  .card-live-panel {
    margin-bottom: 12px;
    padding: 10px 12px;
    border-radius: 8px;
    background: #F8F7F4;
    border: 1px solid #EAE7DF;
    display: flex;
    flex-direction: column;
    gap: 8px;

    .live-summary-list {
      display: flex;
      flex-direction: column;
      gap: 4px;

      .live-summary-row {
        font-size: 12px;
        color: #2C3540;
        line-height: 1.5;
      }
    }

    .live-item-list {
      display: flex;
      flex-direction: column;
      gap: 6px;
    }

    .live-item-row {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 10px;
      padding: 6px 8px;
      border-radius: 6px;
      background: #ffffff;
      border: 1px solid #ECEAE3;

      .live-item-info {
        min-width: 0;
        flex: 1;
        display: flex;
        flex-direction: column;
        gap: 2px;
      }

      .live-item-title {
        font-size: 12px;
        font-weight: 600;
        color: #1D232A;
        white-space: nowrap;
        overflow: hidden;
        text-overflow: ellipsis;
        display: inline-flex;
        align-items: center;
        gap: 5px;
      }

      .live-item-sub {
        font-size: 11px;
        color: #64748B;
        white-space: nowrap;
        overflow: hidden;
        text-overflow: ellipsis;
      }

      .live-item-ops {
        display: inline-flex;
        align-items: center;
        gap: 4px;
        flex-shrink: 0;
      }

      .unread-dot {
        width: 6px;
        height: 6px;
        border-radius: 50%;
        background: #ef4444;
        flex-shrink: 0;
      }
    }
  }

  .card-footer {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: flex-end;
    gap: 8px;
    padding-top: 8px;
    border-top: 1px dashed #E0DDD5;

    .el-button {
      font-weight: 600;
      padding: 6px 14px;
      font-size: 12px;
      margin-left: 0;
    }

    .launch-btn {
      background: linear-gradient(135deg, #245B63, #1B464C);
      border: none;
      box-shadow: 0 2px 8px rgba(36, 91, 99, 0.3);
      &:hover { background: linear-gradient(135deg, #1B464C, #163A3F); }
    }
  }
}

@keyframes card-pulse {
  0%, 100% { opacity: 1; transform: scale(1); }
  50% { opacity: 0.4; transform: scale(0.85); }
}
</style>
