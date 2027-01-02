<template>
  <div
    ref="rootRef"
    class="dh3d-stage-root"
    :class="{ 'is-dragging': isDragging, 'is-ready': modelReady }"
    @mousemove="onMouseMove"
    @mouseleave="onMouseLeave"
    @pointerdown="onPointerDown"
    @pointermove="onPointerMove"
    @pointerup="onPointerUp"
    @pointercancel="onPointerUp"
  >
    <!-- 杭州架构评审室柔光环境背景（宣纸柔白 × 深松石青渐变 + 柔和玻璃光感，不遮挡人物主体） -->
    <div class="dh3d-studio-bg" :style="bgParallaxStyle">
      <div class="dh3d-bg-glow-left"></div>
      <div class="dh3d-bg-glow-right"></div>
      <div class="dh3d-bg-mullion"></div>
    </div>

    <!-- 模型流式加载过渡静态海报（加载完毕毫秒级淡出） -->
    <transition name="dh3d-fade">
      <div v-if="!modelReady" class="dh3d-poster-layer">
        <img
          v-if="posterUrl"
          :src="posterUrl"
          alt="3D 面试官加载中"
          class="dh3d-poster-img"
        />
        <div class="dh3d-loading-chip">
          <span class="dh3d-spinner"></span>
          <span>正在加载 3D 数字人…</span>
        </div>
      </div>
    </transition>

    <!-- Three.js WebGL 实时渲染画布 -->
    <canvas ref="canvasRef" class="dh3d-webgl-canvas"></canvas>

    <!-- 右下角极简 3D 互动提示（不遮挡字幕与人物） -->
    <div v-if="modelReady" class="dh3d-hint-chip" title="按住左键左右拖拽可查看 3D 立体模型">
      <span class="dh3d-hint-dot"></span>
      <span>3D 实时模型 · 拖拽旋转</span>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, watch, onMounted, onBeforeUnmount } from 'vue'

const props = defineProps({
  modelUrl: { type: String, default: '/models/chen_mingyuan_3d.glb' },
  posterUrl: { type: String, default: '/avatar/personas/p7_architect_3d_poster.webp' },
  isSpeaking: { type: Boolean, default: false },
  isListening: { type: Boolean, default: false },
  isThinking: { type: Boolean, default: false },
  isInterrupted: { type: Boolean, default: false }
})

const emit = defineEmits(['fallback', 'ready'])

const rootRef = ref(null)
const canvasRef = ref(null)
const modelReady = ref(false)
const isDragging = ref(false)

// 实时交互与生理微动态状态（纯 JS 闭包维护，零 Vue 响应式每帧开销）
const pointerTarget = { x: 0, y: 0 }
const pointerSmooth = { x: 0, y: 0 }
const bgOffset = ref({ x: 0, y: 0 })

let dragStartX = 0
let dragStartY = 0
let dragYawTarget = 0
let dragPitchTarget = 0
let dragYawCurrent = 0
let dragPitchCurrent = 0
let activePointerId = null

// 口型与眨眼动力学
let syllablePulse = 0
let syllablePhase = 0
let speechClock = 0
let lastSyllableStep = -1
let currentViseme = 0 // 0: A (大开口), 1: E (自然微笑开口), 2: O (圆唇开口)
let currentSyllableAmp = 0.78
let audioDrivenActive = false
let audioDrivenLevel = 0
let audioDrivenVowel = 'closed'
let blinkTimer = 2.6
let blinkProgress = -1
let doubleBlinkPending = false
let nodTimer = 1.8
let nodImpulse = 0

// Three.js 运行时句柄
let THREE = null
let renderer = null
let scene = null
let camera = null
let bustGroup = null
let dracoLoader = null
let ro = null
let rafId = 0
let lastTime = 0
let destroyed = false

// 骨骼与形态键缓存
let headBone = null
let neckBone = null
let spineBone = null
let headRestQuat = null
let neckRestQuat = null
let spineRestPos = null
const morphBindings = [] // { mesh, dict }

const bgParallaxStyle = computed(() => ({
  transform: `translate3d(${(-bgOffset.value.x * 10).toFixed(1)}px, ${(-bgOffset.value.y * 6).toFixed(1)}px, 0) scale(1.04)`
}))

const clamp = (v, min, max) => (v < min ? min : v > max ? max : v)
const lerp = (a, b, t) => a + (b - a) * t

const onMouseMove = (e) => {
  if (!rootRef.value || isDragging.value) return
  const rect = rootRef.value.getBoundingClientRect()
  if (!rect.width || !rect.height) return
  const nx = clamp(((e.clientX - rect.left) / rect.width - 0.5) * 2, -1, 1)
  const ny = clamp(((e.clientY - rect.top) / rect.height - 0.5) * 2, -1, 1)
  pointerTarget.x = nx
  pointerTarget.y = ny
  bgOffset.value = { x: nx, y: ny }
}

const onMouseLeave = () => {
  pointerTarget.x = 0
  pointerTarget.y = 0
  bgOffset.value = { x: 0, y: 0 }
}

const onPointerDown = (e) => {
  if (e.button !== 0 || !modelReady.value) return
  activePointerId = e.pointerId
  isDragging.value = true
  dragStartX = e.clientX
  dragStartY = e.clientY
  try {
    rootRef.value?.setPointerCapture?.(e.pointerId)
  } catch (_) {}
}

const onPointerMove = (e) => {
  if (!isDragging.value || e.pointerId !== activePointerId) return
  const dx = e.clientX - dragStartX
  const dy = e.clientY - dragStartY
  // 支持左右最大 ±55°、上下 ±16° 顺滑观察 3D 胸像，松手平滑回弹
  dragYawTarget = clamp(dx * 0.0065, -0.96, 0.96)
  dragPitchTarget = clamp(dy * 0.0032, -0.26, 0.26)
}

const onPointerUp = (e) => {
  if (!isDragging.value) return
  if (activePointerId !== null && e.pointerId === activePointerId) {
    try {
      rootRef.value?.releasePointerCapture?.(e.pointerId)
    } catch (_) {}
  }
  activePointerId = null
  isDragging.value = false
  dragYawTarget = 0
  dragPitchTarget = 0
}

const pulseSyllable = () => {
  syllablePulse = 1.0
  syllablePhase += 1.35 + Math.random() * 0.8
  const r = Math.random()
  currentViseme = r < 0.52 ? 0 : r < 0.82 ? 1 : 2
  currentSyllableAmp = 0.72 + Math.random() * 0.20
}

const setAudioLevel = (level = 0, vowel = 'a', active = true) => {
  audioDrivenActive = Boolean(active)
  audioDrivenLevel = clamp(Number(level) || 0, 0, 1)
  audioDrivenVowel = vowel || 'closed'
}

defineExpose({ pulseSyllable, setAudioLevel })

const setMorph = (name, value) => {
  const v = clamp(value, 0, 1)
  for (let i = 0; i < morphBindings.length; i++) {
    const b = morphBindings[i]
    const idx = b.dict[name]
    if (idx !== undefined && b.mesh.morphTargetInfluences) {
      b.mesh.morphTargetInfluences[idx] = v
    }
  }
}

const updateCameraFraming = (width, height) => {
  if (!camera || !renderer || width < 20 || height < 20) return
  const aspect = width / height
  camera.aspect = aspect
  // 根据容器宽高比自适应视距，确保宽屏/竖屏都完整展示头肩胸像与舒适头顶留白
  const baseDist = aspect < 1.0 ? 1.18 / Math.max(aspect, 0.62) : 1.06
  camera.position.set(0, 0.285, baseDist)
  camera.lookAt(0, 0.275, 0)
  camera.updateProjectionMatrix()
  renderer.setSize(width, height, false)
}

const initThree = async () => {
  if (!canvasRef.value || !rootRef.value) return
  try {
    const [threeMod, gltfMod, dracoMod] = await Promise.all([
      import('three'),
      import('three/examples/jsm/loaders/GLTFLoader.js'),
      import('three/examples/jsm/loaders/DRACOLoader.js')
    ])
    if (destroyed) return

    THREE = threeMod
    const { GLTFLoader } = gltfMod
    const { DRACOLoader } = dracoMod

    renderer = new THREE.WebGLRenderer({
      canvas: canvasRef.value,
      antialias: true,
      alpha: true,
      powerPreference: 'high-performance'
    })
    renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2))
    if ('outputColorSpace' in renderer && THREE.SRGBColorSpace) {
      renderer.outputColorSpace = THREE.SRGBColorSpace
    }
    renderer.toneMapping = THREE.ACESFilmicToneMapping
    renderer.toneMappingExposure = 1.04

    scene = new THREE.Scene()
    camera = new THREE.PerspectiveCamera(28, 16 / 9, 0.05, 20)

    // 棚拍人像三点柔光（暖左主光 + 冷青右轮廓光 + 柔和环境补光，契合杭州架构评审室氛围）
    const hemi = new THREE.HemisphereLight(0xf6fafb, 0x3b4856, 1.35)
    scene.add(hemi)

    const keyLight = new THREE.DirectionalLight(0xfff5e8, 1.45)
    keyLight.position.set(-1.4, 1.2, 1.8)
    scene.add(keyLight)

    const fillLight = new THREE.DirectionalLight(0xeef5f8, 0.68)
    fillLight.position.set(1.5, 0.4, 1.5)
    scene.add(fillLight)

    const rimLight = new THREE.DirectionalLight(0x9dc8d0, 1.05)
    rimLight.position.set(1.3, 0.9, -1.4)
    scene.add(rimLight)

    const backWarmRim = new THREE.DirectionalLight(0xfff0dc, 0.55)
    backWarmRim.position.set(-1.3, 0.8, -1.3)
    scene.add(backWarmRim)

    bustGroup = new THREE.Group()
    scene.add(bustGroup)

    const rect = rootRef.value.getBoundingClientRect()
    updateCameraFraming(rect.width || 960, rect.height || 540)

    const loader = new GLTFLoader()
    dracoLoader = new DRACOLoader()
    dracoLoader.setDecoderPath('/draco/')
    loader.setDRACOLoader(dracoLoader)

    loader.load(
      props.modelUrl,
      (gltf) => {
        if (destroyed) return
        const root = gltf.scene

        // 归一化模型中心与标准胸像高度（确保底边齐平于 Y=0、头顶约 Y=0.52）
        const box = new THREE.Box3().setFromObject(root)
        const size = new THREE.Vector3()
        const center = new THREE.Vector3()
        box.getSize(size)
        box.getCenter(center)

        const scale = size.y > 0.01 ? 0.52 / size.y : 1.0
        root.scale.setScalar(scale)
        root.position.set(
          -center.x * scale,
          -box.min.y * scale,
          -center.z * scale
        )

        // 扫描骨骼与面部 Morph Targets（Blink / Smile_Warm / Mouth_Open_A / Mouth_Open_O）
        morphBindings.length = 0
        headBone = null
        neckBone = null
        spineBone = null

        root.traverse((node) => {
          if (node.isBone) {
            const n = node.name.toLowerCase()
            if (n === 'head') {
              headBone = node
              headRestQuat = node.quaternion.clone()
            } else if (n === 'neck') {
              neckBone = node
              neckRestQuat = node.quaternion.clone()
            } else if (n === 'spine_01' || n === 'spine') {
              spineBone = node
              spineRestPos = node.position.clone()
            }
          }
          if (node.isMesh && node.morphTargetDictionary && node.morphTargetInfluences) {
            morphBindings.push({ mesh: node, dict: node.morphTargetDictionary })
            // 强制全部形态键静息归零
            for (let i = 0; i < node.morphTargetInfluences.length; i++) {
              node.morphTargetInfluences[i] = 0
            }
          }
        })

        bustGroup.add(root)
        modelReady.value = true
        emit('ready')

        lastTime = performance.now()
        animate(lastTime)
      },
      undefined,
      (err) => {
        console.warn('[DigitalHuman3DStage] GLB 加载失败，回退至 2.5D 引擎:', err)
        emit('fallback')
      }
    )

    if (typeof ResizeObserver !== 'undefined') {
      ro = new ResizeObserver((entries) => {
        for (const entry of entries) {
          const { width, height } = entry.contentRect
          updateCameraFraming(width, height)
        }
      })
      ro.observe(rootRef.value)
    }
  } catch (err) {
    console.warn('[DigitalHuman3DStage] WebGL 初始化异常，回退至 2.5D 引擎:', err)
    emit('fallback')
  }
}

let mouthOpenSmooth = 0
let mouthOSmooth = 0
let mouthWideSmooth = 0
let smileSmooth = 0.14
let blinkSmooth = 0

const animate = (now) => {
  if (destroyed || !renderer || !scene || !camera) return
  rafId = requestAnimationFrame(animate)

  const dt = Math.min((now - lastTime) / 1000, 0.05)
  lastTime = now
  const t = now * 0.001

  // 1. 鼠标追踪平滑 + 拖拽查看回弹
  pointerSmooth.x = lerp(pointerSmooth.x, pointerTarget.x, clamp(dt * 5.5, 0, 1))
  pointerSmooth.y = lerp(pointerSmooth.y, pointerTarget.y, clamp(dt * 5.5, 0, 1))

  const dragEase = isDragging.value ? clamp(dt * 14, 0, 1) : clamp(dt * 5.5, 0, 1)
  dragYawCurrent = lerp(dragYawCurrent, dragYawTarget, dragEase)
  dragPitchCurrent = lerp(dragPitchCurrent, dragPitchTarget, dragEase)

  // 2. 生理呼吸与自然微晃
  const breath = Math.sin(t * 1.45) * 0.5 + 0.5
  const idleYaw = Math.sin(t * 0.52) * 0.025 + Math.sin(t * 0.23) * 0.015
  const idlePitch = Math.sin(t * 0.41 + 1.1) * 0.014
  const idleRoll = Math.sin(t * 0.36 + 0.4) * 0.014

  // 3. 倾听/思考/说话状态头部姿态融合
  if (props.isListening && !props.isSpeaking) {
    nodTimer -= dt
    if (nodTimer <= 0) {
      nodImpulse = 1.0
      nodTimer = 2.6 + Math.random() * 2.4
    }
  }
  nodImpulse = Math.max(0, nodImpulse - dt * 2.6)
  const nodAngle = Math.sin(nodImpulse * Math.PI) * 0.065

  let stateYaw = 0
  let statePitch = nodAngle
  let stateRoll = 0
  if (props.isThinking) {
    stateYaw = -0.055
    statePitch = -0.035
    stateRoll = 0.048
  } else if (props.isSpeaking) {
    statePitch += Math.sin(t * 3.4) * 0.020
    stateYaw += Math.sin(t * 1.9) * 0.024
  } else if (props.isInterrupted) {
    statePitch += 0.04
  }

  // 整体胸像拖拽旋转 + 极轻微呼吸位姿
  if (bustGroup) {
    bustGroup.rotation.y = dragYawCurrent + pointerSmooth.x * 0.055 + idleYaw * 0.35
    bustGroup.rotation.x = dragPitchCurrent + pointerSmooth.y * 0.025
    bustGroup.position.y = (breath - 0.5) * 0.0032
  }

  // 4. 驱动 Blender 骨骼（head / neck / spine_01）
  const targetHeadYaw = pointerSmooth.x * 0.20 + idleYaw + stateYaw
  const targetHeadPitch = pointerSmooth.y * 0.11 + idlePitch + statePitch
  const targetHeadRoll = idleRoll + stateRoll

  if (headBone && headRestQuat && THREE) {
    const qDelta = new THREE.Quaternion().setFromEuler(
      new THREE.Euler(targetHeadPitch, targetHeadYaw, targetHeadRoll, 'YXZ')
    )
    headBone.quaternion.copy(headRestQuat).multiply(qDelta)
  }
  if (neckBone && neckRestQuat && THREE) {
    const qNeck = new THREE.Quaternion().setFromEuler(
      new THREE.Euler(targetHeadPitch * 0.35, targetHeadYaw * 0.35, targetHeadRoll * 0.3, 'YXZ')
    )
    neckBone.quaternion.copy(neckRestQuat).multiply(qNeck)
  }
  if (spineBone && spineRestPos) {
    spineBone.position.y = spineRestPos.y + (breath - 0.5) * 0.0028
  }

  // 5. 随机自然眨眼（含偶发双眨眼）
  if (blinkProgress >= 0) {
    blinkProgress += dt * 7.2
    if (blinkProgress >= 1.0) {
      if (doubleBlinkPending) {
        doubleBlinkPending = false
        blinkProgress = 0
      } else {
        blinkProgress = -1
        blinkTimer = 2.6 + Math.random() * 2.8
      }
    }
  } else {
    blinkTimer -= dt
    if (blinkTimer <= 0) {
      blinkProgress = 0
      doubleBlinkPending = Math.random() < 0.22
    }
  }
  const targetBlink = blinkProgress >= 0 ? Math.sin(blinkProgress * Math.PI) : 0
  blinkSmooth = lerp(blinkSmooth, targetBlink, clamp(dt * 24, 0, 1))

  // 6. 实时音频包络 / 正常中文语速多口型（A / E / O）张合驱动
  syllablePulse = Math.max(0, syllablePulse - dt * 4.2)
  let targetOpenA = 0
  let targetOpenO = 0
  let targetWideE = 0
  if (props.isSpeaking && audioDrivenActive) {
    speechClock = 0
    lastSyllableStep = -1
    const energy = audioDrivenLevel < 0.06 ? 0 : clamp(audioDrivenLevel * 0.90, 0, 0.90)
    if (energy > 0.01) {
      if (audioDrivenVowel === 'o' || audioDrivenVowel === 'u') {
        targetOpenO = clamp(energy * 0.86, 0, 0.88)
        targetOpenA = clamp(energy * 0.16, 0, 0.18)
      } else if (audioDrivenVowel === 'e' || audioDrivenVowel === 'i') {
        targetWideE = clamp(energy * 0.84, 0, 0.88)
        targetOpenA = clamp(energy * 0.22, 0, 0.26)
      } else {
        targetOpenA = clamp(energy * 0.88, 0, 0.90)
        targetWideE = clamp(energy * 0.16, 0, 0.20)
      }
    }
  } else if (props.isSpeaking) {
    // 约 3.4 音节/秒正常自然语速，匹配 1.0x 语速
    speechClock += dt * (3.4 + 0.35 * Math.sin(t * 1.4))
    const step = Math.floor(speechClock)
    if (step !== lastSyllableStep) {
      lastSyllableStep = step
      const r = Math.random()
      if (r < 0.16) {
        currentSyllableAmp = 0.06
      } else {
        currentViseme = r < 0.56 ? 0 : r < 0.82 ? 1 : 2
        currentSyllableAmp = 0.66 + Math.random() * 0.22
      }
    }
    const frac = speechClock - step
    const syllableEnv = Math.pow(Math.sin(frac * Math.PI), 0.82)
    const energy = clamp(syllableEnv * currentSyllableAmp + syllablePulse * 0.16, 0, 0.90)

    if (currentViseme === 0) {
      targetOpenA = clamp(energy * 0.88, 0, 0.90)
      targetWideE = clamp(energy * 0.16, 0, 0.20)
    } else if (currentViseme === 1) {
      targetWideE = clamp(energy * 0.84, 0, 0.88)
      targetOpenA = clamp(energy * 0.22, 0, 0.28)
    } else {
      targetOpenO = clamp(energy * 0.86, 0, 0.88)
      targetOpenA = clamp(energy * 0.14, 0, 0.20)
    }
  } else {
    speechClock = 0
    lastSyllableStep = -1
  }
  mouthOpenSmooth = lerp(mouthOpenSmooth, targetOpenA, clamp(dt * 18, 0, 1))
  mouthOSmooth = lerp(mouthOSmooth, targetOpenO, clamp(dt * 17, 0, 1))
  mouthWideSmooth = lerp(mouthWideSmooth, targetWideE, clamp(dt * 17, 0, 1))

  const targetSmile = props.isListening ? 0.38 : props.isSpeaking ? 0.16 : props.isThinking ? 0.06 : 0.16
  smileSmooth = lerp(smileSmooth, targetSmile, clamp(dt * 4.5, 0, 1))

  setMorph('Blink', blinkSmooth)
  setMorph('Smile_Warm', smileSmooth)
  setMorph('Mouth_Open_A', mouthOpenSmooth)
  setMorph('Mouth_Open_O', mouthOSmooth)
  setMorph('Mouth_Wide_E', mouthWideSmooth)

  renderer.render(scene, camera)
}

watch(() => props.isInterrupted, (val) => {
  if (val) nodImpulse = 0.8
})

onMounted(() => {
  initThree()
})

onBeforeUnmount(() => {
  destroyed = true
  if (rafId) {
    cancelAnimationFrame(rafId)
    rafId = 0
  }
  if (ro) {
    ro.disconnect()
    ro = null
  }
  if (dracoLoader) {
    dracoLoader.dispose()
    dracoLoader = null
  }
  if (scene) {
    scene.traverse((obj) => {
      if (obj.geometry) obj.geometry.dispose()
      if (obj.material) {
        const mats = Array.isArray(obj.material) ? obj.material : [obj.material]
        mats.forEach((m) => {
          for (const key in m) {
            if (m[key] && m[key].isTexture) m[key].dispose()
          }
          m.dispose()
        })
      }
    })
  }
  if (renderer) {
    renderer.dispose()
    renderer = null
  }
})
</script>

<style scoped lang="scss">
.dh3d-stage-root {
  position: relative;
  width: 100%;
  height: 100%;
  overflow: hidden;
  background: linear-gradient(155deg, #e5ecec 0%, #eef2f0 52%, #d8e2e2 100%);
  user-select: none;
  cursor: grab;

  &.is-dragging {
    cursor: grabbing;
  }
}

.dh3d-studio-bg {
  position: absolute;
  inset: -4%;
  pointer-events: none;
  transition: transform 0.25s ease-out;
}

.dh3d-bg-glow-left {
  position: absolute;
  top: -12%;
  left: -8%;
  width: 58%;
  height: 92%;
  background: radial-gradient(ellipse at 32% 38%, rgba(255, 250, 240, 0.82) 0%, rgba(244, 243, 239, 0.25) 55%, transparent 78%);
}

.dh3d-bg-glow-right {
  position: absolute;
  top: -10%;
  right: -8%;
  width: 56%;
  height: 96%;
  background: radial-gradient(ellipse at 74% 34%, rgba(36, 91, 99, 0.14) 0%, rgba(157, 196, 204, 0.16) 48%, transparent 76%);
}

.dh3d-bg-mullion {
  position: absolute;
  top: 0;
  right: 16%;
  width: 1px;
  height: 100%;
  background: linear-gradient(180deg, rgba(36, 91, 99, 0.08), rgba(36, 91, 99, 0.18) 50%, rgba(36, 91, 99, 0.05));
}

.dh3d-webgl-canvas {
  position: relative;
  z-index: 2;
  display: block;
  width: 100%;
  height: 100%;
  opacity: 0;
  transition: opacity 0.38s ease;
}

.dh3d-stage-root.is-ready .dh3d-webgl-canvas {
  opacity: 1;
}

.dh3d-poster-layer {
  position: absolute;
  inset: 0;
  z-index: 3;
  display: flex;
  align-items: center;
  justify-content: center;
  pointer-events: none;
}

.dh3d-poster-img {
  height: 86%;
  width: auto;
  max-width: 92%;
  object-fit: contain;
  filter: drop-shadow(0 14px 32px rgba(29, 35, 42, 0.12));
}

.dh3d-loading-chip {
  position: absolute;
  bottom: 18px;
  right: 18px;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 12px;
  border-radius: 999px;
  background: rgba(252, 252, 250, 0.9);
  border: 1px solid rgba(36, 91, 99, 0.18);
  color: #245b63;
  font-size: 12px;
  font-weight: 500;
}

.dh3d-spinner {
  width: 12px;
  height: 12px;
  border-radius: 50%;
  border: 2px solid rgba(36, 91, 99, 0.22);
  border-top-color: #245b63;
  animation: dh3d-spin 0.8s linear infinite;
}

.dh3d-hint-chip {
  position: absolute;
  top: 66px;
  right: 18px;
  z-index: 4;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 11px;
  border-radius: 999px;
  background: rgba(252, 252, 250, 0.78);
  border: 1px solid rgba(36, 91, 99, 0.16);
  color: #245b63;
  font-size: 11px;
  font-weight: 500;
  letter-spacing: 0.01em;
  pointer-events: none;
}

.dh3d-hint-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #2e7d5b;
}

.dh3d-fade-enter-active,
.dh3d-fade-leave-active {
  transition: opacity 0.35s ease;
}

.dh3d-fade-enter-from,
.dh3d-fade-leave-to {
  opacity: 0;
}

@keyframes dh3d-spin {
  to {
    transform: rotate(360deg);
  }
}
</style>
