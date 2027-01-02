<template>
  <!-- Live2D 实时分层网格变形与物理驱动模式（东雪莲等 Live2D 考官） -->
  <Live2DStage
    v-if="useLive2DMode"
    :key="currentPersonaMeta.live2dBaseUrl || currentPersonaMeta.value"
    ref="stageLive2DRef"
    :base-url="currentPersonaMeta.live2dBaseUrl || '/avatar/dongxuelian'"
    :asset-version="currentPersonaMeta.live2dVersion || 'v1'"
    :poster-url="currentPersonaMeta.posterUrl"
    :cubism-model-url="currentPersonaMeta.cubismModelUrl || ''"
    :is-speaking="isSpeaking"
    :is-listening="isListening"
    :is-thinking="isThinking"
    :is-interrupted="isInterrupted"
    @fallback="handle3DFallback"
  />

  <!-- 3D 实时 GLB 数字人模式（陈明远 · 阿里 P7 架构师等已升级 3D 资产的考官） -->
  <DigitalHuman3DStage
    v-else-if="use3DMode"
    :key="currentPersonaMeta.modelUrl || currentPersonaMeta.value"
    ref="stage3DRef"
    :model-url="currentPersonaMeta.modelUrl"
    :poster-url="currentPersonaMeta.posterUrl"
    :is-speaking="isSpeaking"
    :is-listening="isListening"
    :is-thinking="isThinking"
    :is-interrupted="isInterrupted"
    @fallback="handle3DFallback"
  />

  <!-- 2.5D 半写实 Canvas 数字人模式（其他考官及无 WebGL 环境自动兜底） -->
  <div
    v-else
    ref="rootRef"
    class="dh-stage-root"
    @mousemove="onMouseMove"
    @mouseleave="onMouseLeave"
  >
    <canvas ref="canvasRef" class="dh-canvas"></canvas>
  </div>
</template>

<script setup>
import { ref, computed, watch, nextTick, onMounted, onBeforeUnmount, defineAsyncComponent } from 'vue'
import { DigitalHumanRenderer } from '@/utils/digitalHumanEngine.js'
import { PERSONA_MAP } from '@/utils/interviewPersonas.js'

const DigitalHuman3DStage = defineAsyncComponent(() => import('@/components/DigitalHuman3DStage.vue'))
const Live2DStage = defineAsyncComponent(() => import('@/components/Live2DStage.vue'))

const props = defineProps({
  persona: { type: String, default: 'p7_architect' },
  isSpeaking: { type: Boolean, default: false },
  isListening: { type: Boolean, default: false },
  isThinking: { type: Boolean, default: false },
  isInterrupted: { type: Boolean, default: false }
})

const rootRef = ref(null)
const canvasRef = ref(null)
const stage3DRef = ref(null)
const stageLive2DRef = ref(null)
const fallbackTo25D = ref(false)

const currentPersonaMeta = computed(() => PERSONA_MAP[props.persona] || PERSONA_MAP.p7_architect)
const useLive2DMode = computed(() => Boolean(currentPersonaMeta.value?.isLive2D && !fallbackTo25D.value))
const use3DMode = computed(() => Boolean(currentPersonaMeta.value?.is3DModel && !useLive2DMode.value && !fallbackTo25D.value))
const usesAdvancedStage = computed(() => useLive2DMode.value || use3DMode.value)

let renderer = null
let ro = null

const syncProps = () => {
  if (!renderer) return
  renderer.setProps({
    isSpeaking: props.isSpeaking,
    isListening: props.isListening,
    isThinking: props.isThinking,
    isInterrupted: props.isInterrupted
  })
}

const destroy25D = () => {
  if (ro) {
    ro.disconnect()
    ro = null
  }
  if (renderer) {
    renderer.destroy()
    renderer = null
  }
}

const init25D = () => {
  if (usesAdvancedStage.value) return
  destroy25D()
  if (!canvasRef.value || !rootRef.value) return
  renderer = new DigitalHumanRenderer(canvasRef.value, props.persona)
  syncProps()
  if (typeof ResizeObserver !== 'undefined') {
    ro = new ResizeObserver((entries) => {
      for (const entry of entries) {
        const { width, height } = entry.contentRect
        if (renderer && width > 20 && height > 20) {
          renderer.resize(width, height)
        }
      }
    })
    ro.observe(rootRef.value)
  }
}

const handle3DFallback = () => {
  fallbackTo25D.value = true
  nextTick(() => init25D())
}

const onMouseMove = (e) => {
  if (!renderer || !rootRef.value) return
  const rect = rootRef.value.getBoundingClientRect()
  if (!rect.width || !rect.height) return
  const nx = ((e.clientX - rect.left) / rect.width - 0.5) * 2
  const ny = ((e.clientY - rect.top) / rect.height - 0.5) * 2
  renderer.setPointer(nx, ny)
}

const onMouseLeave = () => {
  if (!renderer) return
  renderer.setPointer(0, 0)
}

const pulseSyllable = () => {
  if (useLive2DMode.value && stageLive2DRef.value?.pulseSyllable) {
    stageLive2DRef.value.pulseSyllable()
    return
  }
  if (use3DMode.value && stage3DRef.value?.pulseSyllable) {
    stage3DRef.value.pulseSyllable()
    return
  }
  if (renderer) renderer.pulseSyllable()
}

const setAudioLevel = (level = 0, vowel = 'closed', active = false) => {
  if (useLive2DMode.value && stageLive2DRef.value?.setAudioLevel) {
    stageLive2DRef.value.setAudioLevel(level, vowel, active)
    return
  }
  if (use3DMode.value && stage3DRef.value?.setAudioLevel) {
    stage3DRef.value.setAudioLevel(level, vowel, active)
    return
  }
  if (renderer && typeof renderer.setAudioLevel === 'function') {
    renderer.setAudioLevel(level, vowel, active)
  }
}

defineExpose({ pulseSyllable, setAudioLevel })

watch(() => props.persona, (val) => {
  fallbackTo25D.value = false
  nextTick(() => {
    if (usesAdvancedStage.value) {
      destroy25D()
    } else if (renderer) {
      renderer.setPersona(val)
    } else {
      init25D()
    }
  })
})

watch(
  () => [props.isSpeaking, props.isListening, props.isThinking, props.isInterrupted],
  syncProps
)

onMounted(() => {
  if (!usesAdvancedStage.value) {
    init25D()
  }
})

onBeforeUnmount(() => {
  destroy25D()
})
</script>

<style scoped>
.dh-stage-root {
  position: relative;
  width: 100%;
  height: 100%;
  overflow: hidden;
  background: #1B2026;
}

.dh-canvas {
  display: block;
  width: 100%;
  height: 100%;
}
</style>
