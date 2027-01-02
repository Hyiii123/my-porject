<template>
  <el-dialog
    :model-value="visible"
    @update:model-value="$emit('update:visible', $event)"
    title="当前原声并发较高，请选择语音模式"
    width="540px"
    :close-on-click-modal="false"
    append-to-body
    class="tts-overload-dialog"
  >
    <div class="overload-body">
      <!-- 实时水位提示条 -->
      <div class="load-banner">
        <div class="load-banner-head">
          <span class="load-badge">并发水位 {{ loadPercent }}%</span>
          <span class="load-detail">
            活跃原声考场 {{ activeSessions }} / {{ maxSessions }}（预警阈值 {{ thresholdPercent }}%）
          </span>
        </div>
        <el-progress
          :percentage="Math.min(100, loadPercent)"
          :stroke-width="8"
          :show-text="false"
          :color="loadPercent >= thresholdPercent ? '#d97706' : '#0f766e'"
        />
        <p class="load-explain">
          当前模拟面试人数已接近云服务器原声合成安全上限。为保障每位同学的对话清晰不卡顿，请选择以下任一方式继续面试：
        </p>
      </div>

      <!-- 排队等待态 -->
      <div v-if="waiting" class="state-card wait-card">
        <div class="state-title">正在排队等待云端原声名额…</div>
        <div class="state-desc">
          当前排第 <strong>{{ queuePosition || 1 }}</strong> 位 · 预计等待约 <strong>{{ estimatedWaitSec || 12 }}</strong> 秒，空位释放后将自动为您接入。
        </div>
        <div class="state-actions">
          <el-button size="small" @click="$emit('cancel-wait')">取消等待</el-button>
          <el-button size="small" type="primary" plain @click="$emit('fallback-basic')">先用基础语音开面</el-button>
        </div>
      </div>

      <!-- 下载本地语音包态 -->
      <div v-else-if="downloading" class="state-card download-card">
        <div class="state-title">正在准备本地极速语音包（仅需下载一次）</div>
        <el-progress :percentage="downloadPercent" :stroke-width="10" status="success" />
        <div class="state-desc">{{ downloadStatusText || '正在从节点拉取模型并写入浏览器缓存…' }}</div>
        <div class="state-actions">
          <el-button size="small" @click="$emit('cancel-download')">取消下载</el-button>
          <el-button size="small" @click="$emit('fallback-basic')">改用基础语音</el-button>
        </div>
      </div>

      <!-- 错误提示 -->
      <el-alert
        v-if="errorMsg"
        :title="errorMsg"
        type="warning"
        show-icon
        :closable="false"
        style="margin-top: 10px;"
      />

      <!-- 三个核心决策按钮 -->
      <div v-if="!waiting && !downloading" class="choice-grid">
        <button type="button" class="choice-card wait" @click="$emit('wait')">
          <div class="choice-tag">零下载</div>
          <div class="choice-title">等待云端原声</div>
          <div class="choice-sub">
            进入候场队列（预计 {{ estimatedWaitSec || 12 }}s），名额释放后自动无缝切换东雪莲 / 塔菲原声。
          </div>
        </button>

        <button type="button" class="choice-card local" @click="$emit('download-local')">
          <div class="choice-tag recommend">{{ localCached ? '已缓存·秒开' : '推荐 · 永久免排队' }}</div>
          <div class="choice-title">{{ localCached ? '启用本地原声包' : '下载语音包' }}</div>
          <div class="choice-sub">
            {{ localCached
              ? '浏览器已缓存离线原声包，点击立即在本地 CPU 零等待运行，不占服务器额度。'
              : `约 ${packSizeLabel}，缓存到本机浏览器后永久离线秒开，完全不排队。` }}
          </div>
        </button>

        <button type="button" class="choice-card basic" @click="$emit('fallback-basic')">
          <div class="choice-tag">即刻开面</div>
          <div class="choice-title">回退基础语音</div>
          <div class="choice-sub">
            立即使用浏览器原生自然语音开始面试，无需等待或下载；随时可在「语音设置」切换。
          </div>
        </button>
      </div>
    </div>
  </el-dialog>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  visible: { type: Boolean, default: false },
  loadPercent: { type: Number, default: 90 },
  activeSessions: { type: Number, default: 0 },
  maxSessions: { type: Number, default: 12 },
  thresholdPercent: { type: Number, default: 90 },
  queuePosition: { type: Number, default: 0 },
  estimatedWaitSec: { type: Number, default: 12 },
  packSizeBytes: { type: Number, default: 0 },
  localCached: { type: Boolean, default: false },
  waiting: { type: Boolean, default: false },
  downloading: { type: Boolean, default: false },
  downloadPercent: { type: Number, default: 0 },
  downloadStatusText: { type: String, default: '' },
  errorMsg: { type: String, default: '' }
})

defineEmits(['update:visible', 'wait', 'cancel-wait', 'download-local', 'cancel-download', 'fallback-basic'])

const packSizeLabel = computed(() => {
  const bytes = Number(props.packSizeBytes || 0)
  if (!bytes) return '91.2 MB'
  return `${(bytes / 1048576).toFixed(1)} MB`
})
</script>

<style scoped lang="scss">
.overload-body {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.load-banner {
  background: linear-gradient(135deg, #fffbeb 0%, #f0fdfa 100%);
  border: 1px solid #cbd5e1;
  border-radius: 12px;
  padding: 14px 16px;
}

.load-banner-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 8px;
}

.load-badge {
  display: inline-flex;
  align-items: center;
  padding: 2px 10px;
  border-radius: 999px;
  background: #d97706;
  color: #fff;
  font-size: 12px;
  font-weight: 600;
}

.load-detail {
  font-size: 12px;
  color: #475569;
}

.load-explain {
  margin: 10px 0 0;
  font-size: 13px;
  line-height: 1.55;
  color: #334155;
}

.state-card {
  border-radius: 12px;
  padding: 14px 16px;
  border: 1px solid #cbd5e1;
  background: #f8fafc;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.state-title {
  font-size: 14px;
  font-weight: 600;
  color: #0f172a;
}

.state-desc {
  font-size: 13px;
  color: #475569;
}

.state-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.choice-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 10px;
}

@media (max-width: 600px) {
  .choice-grid {
    grid-template-columns: 1fr;
  }
}

.choice-card {
  text-align: left;
  border: 1px solid #cbd5e1;
  border-radius: 12px;
  padding: 14px 12px;
  background: #ffffff;
  cursor: pointer;
  display: flex;
  flex-direction: column;
  gap: 6px;
  transition: transform 0.16s ease, border-color 0.16s ease, box-shadow 0.16s ease;

  &:hover {
    transform: translateY(-2px);
    box-shadow: 0 8px 20px rgba(15, 23, 42, 0.08);
  }

  &.local {
    border-color: #0f766e;
    background: linear-gradient(180deg, #f0fdfa 0%, #ffffff 100%);
  }

  &.wait:hover {
    border-color: #2563eb;
  }

  &.basic:hover {
    border-color: #475569;
  }
}

.choice-tag {
  align-self: flex-start;
  font-size: 11px;
  font-weight: 600;
  padding: 2px 8px;
  border-radius: 999px;
  background: #e2e8f0;
  color: #334155;

  &.recommend {
    background: #0f766e;
    color: #fff;
  }
}

.choice-title {
  font-size: 15px;
  font-weight: 700;
  color: #0f172a;
}

.choice-sub {
  font-size: 12px;
  line-height: 1.5;
  color: #64748b;
}
</style>
