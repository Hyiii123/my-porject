<template>
  <div class="mastery-bar" :class="{ compact }" @click.stop>
    <div class="pill-group">
      <button
        v-for="opt in OPTIONS"
        :key="opt.value"
        type="button"
        class="m-pill"
        :class="[opt.value, { active: currentStatus === opt.value }]"
        :disabled="saving"
        @click.stop="onSelect(opt.value)"
      >
        <span class="dot"></span>
        <span>{{ opt.label }}</span>
      </button>
    </div>

    <el-popover
      v-if="lastMarkedAt"
      placement="top"
      :width="320"
      trigger="click"
      @show="loadItemHistory"
    >
      <template #reference>
        <button type="button" class="history-trigger" @click.stop title="查看本题/本篇全部历史标记时间">
          <span>{{ shortTime(lastMarkedAt) }}</span>
          <span v-if="markCount > 0" class="cnt">历史{{ markCount }}次</span>
        </button>
      </template>

      <div class="history-pop" @click.stop>
        <div class="pop-head">
          <strong>标记时间历史记录</strong>
          <span class="pop-sub">共 {{ itemLogs.length || markCount }} 条</span>
        </div>
        <div v-if="historyLoading" class="pop-empty">加载中…</div>
        <div v-else-if="!itemLogs.length" class="pop-empty">暂无历史变更明细</div>
        <ul v-else class="pop-timeline">
          <li v-for="log in itemLogs" :key="log.id">
            <span class="tl-time">{{ log.markedAt }}</span>
            <span class="tl-change">
              <template v-if="log.prevStatus">
                <span class="mini-st" :class="log.prevStatus">{{ STATUS_LABELS[log.prevStatus] || log.prevStatus }}</span>
                <span class="arrow">→</span>
              </template>
              <span class="mini-st" :class="log.status">{{ STATUS_LABELS[log.status] || log.status }}</span>
            </span>
          </li>
        </ul>
      </div>
    </el-popover>
  </div>
</template>

<script setup>
import { ref, computed } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { markStudyMastery, getMasteryItemHistory } from '@/api/studyMastery.js'

const STATUS_LABELS = {
  mastered: '完全掌握',
  familiar: '比较熟悉',
  unfamiliar: '不熟悉'
}

const OPTIONS = [
  { value: 'mastered', label: '完全掌握' },
  { value: 'familiar', label: '比较熟悉' },
  { value: 'unfamiliar', label: '不熟悉' }
]

const props = defineProps({
  targetType: { type: String, required: true },
  targetId: { type: [String, Number], required: true },
  title: { type: String, default: '' },
  category: { type: String, default: '' },
  record: { type: Object, default: null },
  compact: { type: Boolean, default: false }
})

const emit = defineEmits(['updated'])
const router = useRouter()

const saving = ref(false)
const historyLoading = ref(false)
const itemLogs = ref([])

const currentStatus = computed(() => props.record?.status || '')
const lastMarkedAt = computed(() => props.record?.lastMarkedAt || '')
const markCount = computed(() => Number(props.record?.markCount || 0))

const shortTime = (ts) => {
  if (!ts) return ''
  // "2026-12-26 12:18:03" -> "12-26 12:18"
  return String(ts).length >= 16 ? String(ts).slice(5, 16) : String(ts)
}

const onSelect = async (status) => {
  const token = sessionStorage.getItem('token')
  if (!token) {
    ElMessage.info('登录后即可标记掌握度，并在个人中心生成艾宾浩斯遗忘曲线')
    router.push({ path: '/login', query: { redirect: router.currentRoute.value.fullPath } })
    return
  }
  if (saving.value) return
  saving.value = true
  try {
    const res = await markStudyMastery({
      targetType: props.targetType,
      targetId: String(props.targetId),
      status,
      title: props.title,
      category: props.category
    })
    if (!res || res.code !== 200 || !res.data) {
      throw new Error(res?.msg || '标记失败')
    }
    ElMessage.success(`已标记为「${STATUS_LABELS[status]}」，并记录本次历史时间`)
    emit('updated', {
      targetId: String(props.targetId),
      record: res.data
    })
    // 若历史弹窗已加载过则刷新
    if (itemLogs.value.length) {
      loadItemHistory()
    }
  } catch (e) {
    ElMessage.error(e.message || '保存标记失败，请稍后重试')
  } finally {
    saving.value = false
  }
}

const loadItemHistory = async () => {
  const token = sessionStorage.getItem('token')
  if (!token) return
  historyLoading.value = true
  try {
    const res = await getMasteryItemHistory(props.targetType, props.targetId)
    if (res && res.code === 200 && Array.isArray(res.data)) {
      itemLogs.value = res.data
    }
  } catch (e) {
    itemLogs.value = []
  } finally {
    historyLoading.value = false
  }
}
</script>

<style scoped lang="scss">
.mastery-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.pill-group {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.m-pill {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 4px 10px;
  border-radius: 999px;
  border: 1px solid rgba(29, 35, 42, 0.13);
  background: #FCFCFA;
  color: #525E69;
  font-size: 11.5px;
  font-weight: 500;
  cursor: pointer;
  transition: all 0.16s ease;

  .dot {
    width: 6px;
    height: 6px;
    border-radius: 50%;
    background: currentColor;
    opacity: 0.45;
  }

  &.mastered {
    &:hover,
    &.active {
      border-color: #2E7D5B;
      background: rgba(46, 125, 91, 0.11);
      color: #24684B;
      font-weight: 600;
      .dot { opacity: 1; }
    }
  }

  &.familiar {
    &:hover,
    &.active {
      border-color: #A96E24;
      background: rgba(169, 110, 36, 0.11);
      color: #8E5B1C;
      font-weight: 600;
      .dot { opacity: 1; }
    }
  }

  &.unfamiliar {
    &:hover,
    &.active {
      border-color: #B44C3E;
      background: rgba(180, 76, 62, 0.11);
      color: #9C3E31;
      font-weight: 600;
      .dot { opacity: 1; }
    }
  }

  &:disabled {
    opacity: 0.6;
    cursor: wait;
  }
}

.compact {
  gap: 6px;

  .m-pill {
    padding: 3px 8px;
    font-size: 11px;
  }
}

.history-trigger {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  border: 1px dashed rgba(36, 91, 99, 0.28);
  background: rgba(36, 91, 99, 0.05);
  color: #245B63;
  padding: 3px 9px;
  border-radius: 999px;
  font-family: var(--mono, monospace);
  font-size: 11px;
  cursor: pointer;

  &:hover {
    background: rgba(36, 91, 99, 0.11);
  }

  .cnt {
    font-family: inherit;
    font-weight: 600;
    opacity: 0.9;
  }
}

.history-pop {
  .pop-head {
    display: flex;
    justify-content: space-between;
    align-items: center;
    margin-bottom: 10px;
    padding-bottom: 8px;
    border-bottom: 1px solid rgba(29, 35, 42, 0.08);
    font-size: 13px;

    .pop-sub {
      font-size: 11.5px;
      color: #7B858F;
    }
  }

  .pop-empty {
    font-size: 12px;
    color: #7B858F;
    padding: 8px 0;
  }

  .pop-timeline {
    list-style: none;
    margin: 0;
    padding: 0;
    max-height: 220px;
    overflow-y: auto;
    display: flex;
    flex-direction: column;
    gap: 8px;

    li {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 8px;
      font-size: 12px;
    }
  }

  .tl-time {
    font-family: var(--mono, monospace);
    font-size: 11px;
    color: #525E69;
    white-space: nowrap;
  }

  .tl-change {
    display: inline-flex;
    align-items: center;
    gap: 4px;

    .arrow {
      color: #9AA3AC;
      font-size: 11px;
    }
  }

  .mini-st {
    font-size: 11px;
    font-weight: 600;
    padding: 1px 6px;
    border-radius: 999px;

    &.mastered {
      background: rgba(46, 125, 91, 0.12);
      color: #24684B;
    }
    &.familiar {
      background: rgba(169, 110, 36, 0.12);
      color: #8E5B1C;
    }
    &.unfamiliar {
      background: rgba(180, 76, 62, 0.12);
      color: #9C3E31;
    }
  }
}
</style>
