<template>
  <div
    ref="rootRef"
    class="taffy3d-stage-root"
    :class="{
      'is-dragging': isDragging,
      'is-ready': modelReady,
      'is-speaking': isSpeaking,
      'is-cheer': mood === 'cheer',
      'is-thinking': isThinking
    }"
    :data-taffy3d-ready="modelReady ? '1' : '0'"
    :data-taffy3d-morphs="morphNamesAttr"
    :data-taffy3d-mouth-open="mouthOpenAttr"
    @mousemove="onMouseMove"
    @mouseleave="onMouseLeave"
    @pointerdown="onPointerDown"
    @pointermove="onPointerMove"
    @pointerup="onPointerUp"
    @pointercancel="onPointerUp"
    @dblclick.stop="resetCamera"
  >
    <!-- 柔和二次元演播室环境背景（宣纸柔白 × 樱粉晨光 × 深松石青氛围） -->
    <div class="taffy3d-studio-bg" :style="bgParallaxStyle">
      <div class="taffy3d-glow-sakura"></div>
      <div class="taffy3d-glow-teal"></div>
      <div class="taffy3d-glow-halo" :class="{ active: isSpeaking || mood === 'cheer' }"></div>
      <div class="taffy3d-grid-subtle"></div>
    </div>

    <!-- 零闪屏 3D Blender 渲染半身过渡图（GLB 解码完成后毫秒级淡出） -->
    <transition name="taffy3d-fade">
      <div v-if="!modelReady" class="taffy3d-poster-layer">
        <img
          :src="posterUrl"
          alt="永雏塔菲 3D 考官"
          class="taffy3d-poster-img"
        />
        <div class="taffy3d-loading-chip">
          <span class="taffy3d-spinner"></span>
          <span>正在加载 3D 永雏塔菲…</span>
        </div>
      </div>
    </transition>

    <!-- Three.js WebGL 实时渲染画布（60fps 真实口型变形 + 眨眼 + 头部骨骼追踪） -->
    <canvas ref="canvasRef" class="taffy3d-webgl-canvas"></canvas>

    <!-- 右上角轻量 3D 镜头控制坞（避开顶栏状态胶囊、左下角字幕坞与右下角候选人小窗） -->
    <div v-if="modelReady" class="taffy3d-controls" @pointerdown.stop @click.stop>
      <div class="taffy3d-mode-seg" role="group" aria-label="3D 视角切换">
        <button
          type="button"
          class="seg-btn"
          :class="{ active: viewMode === 'bust' }"
          @click="setViewMode('bust')"
        >
          半身面试
        </button>
        <button
          type="button"
          class="seg-btn"
          :class="{ active: viewMode === 'closeup' }"
          @click="setViewMode('closeup')"
        >
          面部近景
        </button>
      </div>
      <button
        v-if="isOrbitOffset"
        type="button"
        class="taffy3d-reset-btn"
        title="复位到正面面试视角（也可双击画面复位）"
        @click="resetCamera"
      >
        复位视角
      </button>
      <span class="taffy3d-drag-hint">
        <span class="hint-dot"></span>
        拖拽 360° 旋转
      </span>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, watch, onMounted, onBeforeUnmount } from 'vue'

const props = defineProps({
  modelUrl: { type: String, default: '/avatar/taffy/v3/taffy_3d.glb?v=6' },
  posterUrl: { type: String, default: '/avatar/taffy/v3/taffy_idle.webp?v=6' },
  isSpeaking: { type: Boolean, default: false },
  isListening: { type: Boolean, default: false },
  isThinking: { type: Boolean, default: false },
  isInterrupted: { type: Boolean, default: false },
  mood: { type: String, default: 'idle' }, // 'idle' | 'active' | 'cheer'
  mouthShape: { type: String, default: 'closed' } // 'closed' | 'half' | 'open' | 'o'
})

const emit = defineEmits(['fallback', 'ready', 'poke'])

const rootRef = ref(null)
const canvasRef = ref(null)
const modelReady = ref(false)
const isDragging = ref(false)
const viewMode = ref('bust') // 'bust' | 'closeup'
const isOrbitOffset = ref(false)
const morphNamesAttr = ref('')
const mouthOpenAttr = ref('0.00')
let domTelemetryTick = 0

// 纯 JS 闭包驱动 60fps 骨骼姿态、真实口型同步与自然眨眼（零每帧 Vue 响应式开销）
const pointerTarget = { x: 0, y: 0 }
const pointerSmooth = { x: 0, y: 0 }
const bgOffset = ref({ x: 0, y: 0 })

let activePointerId = null
let pointerDownX = 0
let pointerDownY = 0
let pointerTravel = 0
let dragBaseYaw = 0
let dragBasePitch = 0
let orbitYawTarget = 0
let orbitPitchTarget = 0
let orbitYawCurrent = 0
let orbitPitchCurrent = 0

// 半身 / 近景镜头平滑过渡参数
let camDistCurrent = 1.22
let camTargetYCurrent = 0.305
let camPosYCurrent = 0.340

// 实时语音口型动力学（优先真实音频包络驱动，浏览器 TTS 回退自然正常语速节拍）
let syllablePulse = 0
let speechClock = 0
let lastSyllableStep = -1
let currentViseme = 0 // 0: Mouth_Open_A, 1: Mouth_Wide_E, 2: Mouth_Open_O
let currentSyllableAmp = 0.80
let audioDrivenActive = false
let audioDrivenLevel = 0
let audioDrivenVowel = 'closed'
let mouthOpenASmooth = 0
let mouthOpenOSmooth = 0
let mouthWideESmooth = 0
let mouthSmileSmooth = 0.30

// 自然自动眨眼（含偶发双眨眼）
let blinkTimer = 2.4
let blinkProgress = -1
let doubleBlinkPending = false
let blinkSmooth = 0

// 互动反馈与生理微动态
let pokeImpulse = 0
let cheerPulse = 0
let nodTimer = 2.1
let nodImpulse = 0
let recoilImpulse = 0

// Three.js 对象句柄
let THREE = null
let renderer = null
let scene = null
let camera = null
let stageGroup = null
let figureGroup = null
let rimPinkLight = null
let rimTealLight = null
let keyLight = null
let sparklePoints = null
let sparkleMeta = []
let dracoLoader = null
let ro = null
let rafId = 0
let lastTime = 0
let destroyed = false
let pageHidden = false

// 3-Bone Armature (spine_01 -> neck -> head) 与 5 个真实 Blender Morph Targets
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

const getDesiredCameraParams = (width, height) => {
  const aspect = Math.max(width / Math.max(height, 1), 0.55)
  if (viewMode.value === 'closeup') {
    // 面部近景：清晰展现精致五官、眨眼与真实 3D 说话口型变化，猫耳与呆毛保留充足留白
    const dist = aspect < 1.15 ? 0.86 / Math.max(aspect, 0.72) : 0.74
    return { dist, targetY: 0.420, camY: 0.438 }
  }
  // 半身面试视角：完整呈现猫耳呆毛、爱心眼镜、粉色蕾丝披肩、蝴蝶结、束腰怀表、垂落空手与小兔挂包，稳坐底部字幕坞之上
  const dist = aspect < 1.15 ? 1.42 / Math.max(aspect, 0.74) : 1.24
  return { dist, targetY: 0.300, camY: 0.338 }
}

const updateRendererSize = (width, height) => {
  if (!camera || !renderer || width < 20 || height < 20) return
  camera.aspect = width / height
  camera.updateProjectionMatrix()
  renderer.setSize(width, height, false)
}

const setViewMode = (mode) => {
  viewMode.value = mode
}

const resetCamera = () => {
  orbitYawTarget = 0
  orbitPitchTarget = 0
  isOrbitOffset.value = false
}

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
  pointerDownX = e.clientX
  pointerDownY = e.clientY
  pointerTravel = 0
  dragBaseYaw = orbitYawTarget
  dragBasePitch = orbitPitchTarget
  try {
    rootRef.value?.setPointerCapture?.(e.pointerId)
  } catch (_) {}
}

const onPointerMove = (e) => {
  if (!isDragging.value || e.pointerId !== activePointerId) return
  const dx = e.clientX - pointerDownX
  const dy = e.clientY - pointerDownY
  pointerTravel = Math.max(pointerTravel, Math.hypot(dx, dy))
  if (pointerTravel > 4) {
    orbitYawTarget = dragBaseYaw + dx * 0.0085
    orbitPitchTarget = clamp(dragBasePitch + dy * 0.0036, -0.32, 0.32)
    if (Math.abs(orbitYawTarget) > 0.08 || Math.abs(orbitPitchTarget) > 0.06) {
      isOrbitOffset.value = true
    }
  }
}

const onPointerUp = (e) => {
  if (!isDragging.value) return
  if (activePointerId !== null && e.pointerId === activePointerId) {
    try {
      rootRef.value?.releasePointerCapture?.(e.pointerId)
    } catch (_) {}
  }
  const wasClick = pointerTravel <= 6
  activePointerId = null
  isDragging.value = false
  if (wasClick) {
    triggerPokeReaction()
    emit('poke')
  }
}

const pulseSyllable = () => {
  syllablePulse = 1.0
  const r = Math.random()
  currentViseme = r < 0.54 ? 0 : r < 0.82 ? 1 : 2
  currentSyllableAmp = 0.74 + Math.random() * 0.20
}

const setAudioLevel = (level = 0, vowel = 'a', active = true) => {
  audioDrivenActive = Boolean(active)
  audioDrivenLevel = clamp(Number(level) || 0, 0, 1)
  audioDrivenVowel = vowel || 'closed'
}

const triggerPokeReaction = () => {
  pokeImpulse = 1.0
}

defineExpose({ pulseSyllable, setAudioLevel, triggerPokeReaction, resetCamera, setViewMode })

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

// 仅构建柔和悬浮樱粉/暖金星芒散景粒子（移除底座圆盘，纯粹干净的半身演播室）
const buildAmbientSparkles = () => {
  if (!THREE || !stageGroup) return

  const count = 20
  const positions = new Float32Array(count * 3)
  const colors = new Float32Array(count * 3)
  sparkleMeta = []
  const cPink = new THREE.Color(0xffb5d2)
  const cGold = new THREE.Color(0xffe1a8)
  const cTeal = new THREE.Color(0x9ad8de)

  for (let i = 0; i < count; i++) {
    const angle = (i / count) * Math.PI * 2 + Math.random() * 0.6
    const radius = 0.28 + Math.random() * 0.24
    const y = 0.08 + Math.random() * 0.52
    positions[i * 3] = Math.cos(angle) * radius
    positions[i * 3 + 1] = y
    positions[i * 3 + 2] = -0.18 - Math.abs(Math.sin(angle)) * 0.18

    const col = i % 5 === 0 ? cTeal : (i % 2 === 0 ? cPink : cGold)
    colors[i * 3] = col.r
    colors[i * 3 + 1] = col.g
    colors[i * 3 + 2] = col.b

    sparkleMeta.push({
      angle,
      radius,
      baseY: y,
      speed: 0.035 + Math.random() * 0.045,
      orbitSpeed: (Math.random() - 0.5) * 0.20
    })
  }

  const pGeo = new THREE.BufferGeometry()
  pGeo.setAttribute('position', new THREE.BufferAttribute(positions, 3))
  pGeo.setAttribute('color', new THREE.BufferAttribute(colors, 3))

  const spCanvas = document.createElement('canvas')
  spCanvas.width = 64
  spCanvas.height = 64
  const ctx = spCanvas.getContext('2d')
  if (ctx) {
    const grad = ctx.createRadialGradient(32, 32, 2, 32, 32, 30)
    grad.addColorStop(0, 'rgba(255,255,255,1)')
    grad.addColorStop(0.45, 'rgba(255,240,248,0.65)')
    grad.addColorStop(1, 'rgba(255,255,255,0)')
    ctx.fillStyle = grad
    ctx.fillRect(0, 0, 64, 64)
  }
  const spTex = new THREE.CanvasTexture(spCanvas)

  const pMat = new THREE.PointsMaterial({
    size: 0.028,
    map: spTex,
    vertexColors: true,
    transparent: true,
    opacity: 0.54,
    depthWrite: false,
    blending: THREE.AdditiveBlending
  })
  sparklePoints = new THREE.Points(pGeo, pMat)
  stageGroup.add(sparklePoints)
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
    renderer.toneMappingExposure = 1.05

    scene = new THREE.Scene()
    camera = new THREE.PerspectiveCamera(28, 16 / 9, 0.05, 20)

    // 棚拍二次元瓷肤柔光五点布光（暖粉地光消除下颌灰影 + 正下柔光反光板 + 樱粉/冷青双轮廓光）
    const hemi = new THREE.HemisphereLight(0xfffbf9, 0xffe8e2, 1.85)
    scene.add(hemi)

    keyLight = new THREE.DirectionalLight(0xfff9f5, 1.08)
    keyLight.position.set(-0.85, 1.05, 2.00)
    scene.add(keyLight)

    const fillLight = new THREE.DirectionalLight(0xfff7f4, 0.82)
    fillLight.position.set(1.15, 0.55, 1.75)
    scene.add(fillLight)

    const chinBounceLight = new THREE.DirectionalLight(0xfff2ec, 0.58)
    chinBounceLight.position.set(0.0, -0.75, 1.85)
    scene.add(chinBounceLight)

    rimPinkLight = new THREE.DirectionalLight(0xffb5d2, 1.05)
    rimPinkLight.position.set(1.25, 1.05, -1.45)
    scene.add(rimPinkLight)

    rimTealLight = new THREE.DirectionalLight(0x9bd4dc, 0.56)
    rimTealLight.position.set(-1.25, 0.90, -1.35)
    scene.add(rimTealLight)

    stageGroup = new THREE.Group()
    scene.add(stageGroup)

    figureGroup = new THREE.Group()
    stageGroup.add(figureGroup)

    buildAmbientSparkles()

    const rect = rootRef.value.getBoundingClientRect()
    const w = rect.width || 960
    const h = rect.height || 540
    const initCam = getDesiredCameraParams(w, h)
    camDistCurrent = initCam.dist
    camTargetYCurrent = initCam.targetY
    camPosYCurrent = initCam.camY
    camera.position.set(0, camPosYCurrent, camDistCurrent)
    camera.lookAt(0, camTargetYCurrent, 0)
    updateRendererSize(w, h)

    const loader = new GLTFLoader()
    dracoLoader = new DRACOLoader()
    dracoLoader.setDecoderPath('/draco/')
    loader.setDRACOLoader(dracoLoader)

    loader.load(
      props.modelUrl,
      (gltf) => {
        if (destroyed) return
        const root = gltf.scene

        // 归一化半身胸像高度为 0.56m（裙摆底缘贴齐 Y=0，猫耳呆毛顶端约 Y=0.56，X/Z 居中）
        const box = new THREE.Box3().setFromObject(root)
        const size = new THREE.Vector3()
        const center = new THREE.Vector3()
        box.getSize(size)
        box.getCenter(center)

        const scale = size.y > 0.01 ? 0.56 / size.y : 1.0
        root.scale.setScalar(scale)
        root.position.set(
          -center.x * scale,
          -box.min.y * scale,
          -center.z * scale
        )

        // 扫描 3 节骨骼（spine_01 / neck / head）与 5 个真实面部 Morph Targets
        morphBindings.length = 0
        headBone = null
        neckBone = null
        spineBone = null
        const loadedBoneNames = []
        const loadedMorphNames = []

        root.traverse((node) => {
          if (node.isBone) {
            const n = node.name.toLowerCase()
            loadedBoneNames.push(node.name)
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
          if (node.isMesh) {
            // SkinnedMesh 防止局部边界裁剪导致旋转时闪消失
            node.frustumCulled = false
            if (node.morphTargetDictionary && node.morphTargetInfluences) {
              morphBindings.push({ mesh: node, dict: node.morphTargetDictionary })
              Object.keys(node.morphTargetDictionary).forEach((k) => {
                if (!loadedMorphNames.includes(k)) loadedMorphNames.push(k)
              })
              for (let i = 0; i < node.morphTargetInfluences.length; i++) {
                node.morphTargetInfluences[i] = 0
              }
            }
            if (node.material) {
              const mats = Array.isArray(node.material) ? node.material : [node.material]
              mats.forEach((m) => {
                if ('envMapIntensity' in m) {
                  m.envMapIntensity = 0.42
                }
                // 柔化扫面法线深度，避免张嘴形变时脸颊/嘴角出现生硬灰暗折痕
                if (m.normalMap && m.normalScale) {
                  m.normalScale.set(0.28, 0.28)
                }
                if (typeof m.metalness === 'number' && m.metalness > 0.35) {
                  m.metalness = 0.35
                }
                m.needsUpdate = true
              })
            }
          }
        })

        // 暴露只读运行态快照便于可视化诊断
        morphNamesAttr.value = loadedMorphNames.join(',')
        if (typeof window !== 'undefined') {
          window.__TAFFY_3D_STATE__ = {
            ready: true,
            bones: loadedBoneNames,
            morphTargets: loadedMorphNames,
            mouthOpenA: 0,
            mouthOpenO: 0,
            mouthWideE: 0,
            blink: 0
          }
        }

        figureGroup.add(root)
        modelReady.value = true
        emit('ready')

        lastTime = performance.now()
        animate(lastTime)
      },
      undefined,
      (err) => {
        console.warn('[Taffy3DStage] GLB 加载失败，回退至 3D 渲染立绘:', err)
        emit('fallback')
      }
    )

    if (typeof ResizeObserver !== 'undefined') {
      ro = new ResizeObserver((entries) => {
        for (const entry of entries) {
          const { width, height } = entry.contentRect
          updateRendererSize(width, height)
        }
      })
      ro.observe(rootRef.value)
    }
  } catch (err) {
    console.warn('[Taffy3DStage] WebGL 初始化失败，回退至 3D 渲染立绘:', err)
    emit('fallback')
  }
}

const animate = (now) => {
  if (destroyed || !renderer || !scene || !camera) return
  rafId = requestAnimationFrame(animate)
  if (pageHidden) {
    lastTime = now
    return
  }

  const dt = Math.min((now - lastTime) / 1000, 0.05)
  lastTime = now
  const t = now * 0.001

  // 1. 半身面试 <-> 面部近景镜头平滑插值
  const rect = rootRef.value ? rootRef.value.getBoundingClientRect() : { width: 960, height: 540 }
  const desired = getDesiredCameraParams(rect.width || 960, rect.height || 540)
  const camEase = clamp(dt * 6.5, 0, 1)
  camDistCurrent = lerp(camDistCurrent, desired.dist, camEase)
  camTargetYCurrent = lerp(camTargetYCurrent, desired.targetY, camEase)
  camPosYCurrent = lerp(camPosYCurrent, desired.camY, camEase)
  camera.position.set(0, camPosYCurrent, camDistCurrent)
  camera.lookAt(0, camTargetYCurrent, 0)

  // 2. 光标凝视追踪与 360° 拖拽旋转平滑
  pointerSmooth.x = lerp(pointerSmooth.x, pointerTarget.x, clamp(dt * 5.5, 0, 1))
  pointerSmooth.y = lerp(pointerSmooth.y, pointerTarget.y, clamp(dt * 5.5, 0, 1))

  const dragEase = isDragging.value ? clamp(dt * 16, 0, 1) : clamp(dt * 7.5, 0, 1)
  orbitYawCurrent = lerp(orbitYawCurrent, orbitYawTarget, dragEase)
  orbitPitchCurrent = lerp(orbitPitchCurrent, orbitPitchTarget, dragEase)

  // 3. 生理微动态：呼吸、倾听点头、思考歪头、说话对话节奏、戳一戳弹跳、欢呼跃动
  const breath = Math.sin(t * 1.60)
  const idleYaw = Math.sin(t * 0.58) * 0.032 + Math.sin(t * 0.25) * 0.016
  const idlePitch = Math.sin(t * 0.44 + 0.9) * 0.015
  const idleRoll = Math.sin(t * 0.42 + 0.5) * 0.018

  if (props.isListening && !props.isSpeaking) {
    nodTimer -= dt
    if (nodTimer <= 0) {
      nodImpulse = 1.0
      nodTimer = 2.5 + Math.random() * 2.2
    }
  }
  nodImpulse = Math.max(0, nodImpulse - dt * 2.8)
  const nodPitch = Math.sin(nodImpulse * Math.PI) * 0.072

  pokeImpulse = Math.max(0, pokeImpulse - dt * 1.85)
  recoilImpulse = Math.max(0, recoilImpulse - dt * 3.0)
  const targetCheer = props.mood === 'cheer' ? 1.0 : 0.0
  cheerPulse = lerp(cheerPulse, targetCheer, clamp(dt * 4.5, 0, 1))

  const pokeBounceY = Math.sin(pokeImpulse * Math.PI * 2.0) * pokeImpulse * 0.012
  const pokeWiggleYaw = Math.sin(pokeImpulse * Math.PI * 3.0) * pokeImpulse * 0.16
  const cheerBounceY = Math.abs(Math.sin(t * 5.0)) * cheerPulse * 0.010
  const cheerWiggleRoll = Math.sin(t * 5.0) * cheerPulse * 0.048
  const recoilPitch = -Math.sin(recoilImpulse * Math.PI) * 0.085

  let headStatePitch = nodPitch + recoilPitch
  let headStateYaw = pokeWiggleYaw
  let headStateRoll = cheerWiggleRoll
  let bodyLiftY = breath * 0.0026 + pokeBounceY + cheerBounceY

  if (props.isSpeaking) {
    headStatePitch += Math.sin(t * 3.2) * 0.018
    headStateYaw += Math.sin(t * 1.6) * 0.032
    headStateRoll += Math.sin(t * 2.0) * 0.018
  } else if (props.isThinking) {
    headStateRoll += 0.068 + Math.sin(t * 1.1) * 0.016
    headStateYaw += -0.065
    headStatePitch += -0.032
  } else if (props.isListening) {
    headStatePitch += 0.022
  } else if (props.mood === 'active') {
    headStateYaw += Math.sin(t * 3.6) * 0.055
    headStateRoll += Math.sin(t * 3.6) * 0.025
  }

  // 整体胸像拖拽旋转与轻柔呼吸起伏
  if (stageGroup) {
    stageGroup.rotation.y = orbitYawCurrent + pointerSmooth.x * 0.07 + idleYaw * 0.35
    stageGroup.rotation.x = orbitPitchCurrent + pointerSmooth.y * 0.03
  }
  if (figureGroup) {
    figureGroup.position.y = bodyLiftY
  }

  // 4. 驱动 3 节真实 Blender 骨骼（head / neck / spine_01）
  const targetHeadYaw = pointerSmooth.x * 0.22 + idleYaw + headStateYaw
  const targetHeadPitch = pointerSmooth.y * 0.12 + idlePitch + headStatePitch
  const targetHeadRoll = idleRoll + headStateRoll

  if (headBone && headRestQuat && THREE) {
    const qDelta = new THREE.Quaternion().setFromEuler(
      new THREE.Euler(targetHeadPitch, targetHeadYaw, targetHeadRoll, 'YXZ')
    )
    headBone.quaternion.copy(headRestQuat).multiply(qDelta)
  }
  if (neckBone && neckRestQuat && THREE) {
    const qNeck = new THREE.Quaternion().setFromEuler(
      new THREE.Euler(targetHeadPitch * 0.36, targetHeadYaw * 0.36, targetHeadRoll * 0.30, 'YXZ')
    )
    neckBone.quaternion.copy(neckRestQuat).multiply(qNeck)
  }
  if (spineBone && spineRestPos) {
    spineBone.position.y = spineRestPos.y + breath * 0.0018
  }

  // 5. 自动自然眨眼（Blink Morph Target，每 2.5~5.2s 触发一次，22% 概率自然双眨眼）
  if (blinkProgress >= 0) {
    blinkProgress += dt * 7.4
    if (blinkProgress >= 1.0) {
      if (doubleBlinkPending) {
        doubleBlinkPending = false
        blinkProgress = 0
      } else {
        blinkProgress = -1
        blinkTimer = 2.5 + Math.random() * 2.7
      }
    }
  } else {
    blinkTimer -= dt
    if (blinkTimer <= 0) {
      blinkProgress = 0
      doubleBlinkPending = Math.random() < 0.22
    }
  }
  const targetBlink = blinkProgress >= 0 ? Math.sin(blinkProgress * Math.PI) * 0.94 : 0
  blinkSmooth = lerp(blinkSmooth, targetBlink, clamp(dt * 26, 0, 1))

  // 6. 核心：60fps 真实 3D 说话口型同步驱动（优先音频波形包络实时同步，无音频流时按正常自然中文语速 3.4 音节/秒驱动）
  syllablePulse = Math.max(0, syllablePulse - dt * 4.2)
  let targetOpenA = 0
  let targetOpenO = 0
  let targetWideE = 0
  let speakEnergy = 0

  if (props.isSpeaking && audioDrivenActive) {
    speechClock = 0
    lastSyllableStep = -1
    speakEnergy = audioDrivenLevel < 0.06 ? 0 : clamp(audioDrivenLevel * 0.92, 0, 0.92)
    if (speakEnergy > 0.01) {
      if (audioDrivenVowel === 'o' || audioDrivenVowel === 'u') {
        targetOpenO = clamp(speakEnergy * 0.86, 0, 0.88)
        targetOpenA = clamp(speakEnergy * 0.14, 0, 0.16)
      } else if (audioDrivenVowel === 'e' || audioDrivenVowel === 'i') {
        targetWideE = clamp(speakEnergy * 0.86, 0, 0.88)
        targetOpenA = clamp(speakEnergy * 0.18, 0, 0.20)
      } else {
        targetOpenA = clamp(speakEnergy * 0.88, 0, 0.90)
        targetWideE = clamp(speakEnergy * 0.12, 0, 0.15)
      }
    }
  } else if (props.isSpeaking) {
    // 浏览器自然语音回退：约 3.4 音节/秒自然正常语速（与 1.0 倍中文播报节奏对齐，含自然句间换气微闭）
    speechClock += dt * (3.4 + 0.35 * Math.sin(t * 1.4))
    const step = Math.floor(speechClock)
    if (step !== lastSyllableStep) {
      lastSyllableStep = step
      const r = Math.random()
      if (r < 0.16) {
        currentSyllableAmp = 0.06
      } else {
        currentViseme = r < 0.56 ? 0 : r < 0.82 ? 1 : 2
        currentSyllableAmp = 0.68 + Math.random() * 0.22
      }
    }
    const frac = speechClock - step
    const syllableEnv = Math.pow(Math.sin(frac * Math.PI), 0.82)
    speakEnergy = clamp(syllableEnv * currentSyllableAmp + syllablePulse * 0.16, 0, 0.90)

    if (currentViseme === 2) {
      targetOpenO = clamp(speakEnergy * 0.86, 0, 0.88)
      targetOpenA = clamp(speakEnergy * 0.14, 0, 0.18)
    } else if (currentViseme === 1) {
      targetWideE = clamp(speakEnergy * 0.86, 0, 0.88)
      targetOpenA = clamp(speakEnergy * 0.18, 0, 0.22)
    } else {
      targetOpenA = clamp(speakEnergy * 0.86, 0, 0.88)
      targetWideE = clamp(speakEnergy * 0.12, 0, 0.16)
    }
  } else {
    speechClock = 0
    lastSyllableStep = -1
    // 未发声时严格保持闭口（无声音绝不动嘴）
    targetOpenA = 0
    targetOpenO = 0
    targetWideE = 0
  }

  mouthOpenASmooth = lerp(mouthOpenASmooth, targetOpenA, clamp(dt * 18, 0, 1))
  mouthOpenOSmooth = lerp(mouthOpenOSmooth, targetOpenO, clamp(dt * 17, 0, 1))
  mouthWideESmooth = lerp(mouthWideESmooth, targetWideE, clamp(dt * 17, 0, 1))

  const targetSmile = props.mood === 'cheer'
    ? 0.55
    : props.isListening
      ? 0.28
      : props.isSpeaking
        ? 0.14
        : props.isThinking
          ? 0.05
          : 0.15
  mouthSmileSmooth = lerp(mouthSmileSmooth, targetSmile, clamp(dt * 5.0, 0, 1))

  setMorph('Blink', blinkSmooth)
  setMorph('Mouth_Smile', mouthSmileSmooth)
  setMorph('Mouth_Open_A', mouthOpenASmooth)
  setMorph('Mouth_Open_O', mouthOpenOSmooth)
  setMorph('Mouth_Wide_E', mouthWideESmooth)

  if (typeof window !== 'undefined' && window.__TAFFY_3D_STATE__) {
    window.__TAFFY_3D_STATE__.mouthOpenA = Number(mouthOpenASmooth.toFixed(3))
    window.__TAFFY_3D_STATE__.mouthOpenO = Number(mouthOpenOSmooth.toFixed(3))
    window.__TAFFY_3D_STATE__.mouthWideE = Number(mouthWideESmooth.toFixed(3))
    window.__TAFFY_3D_STATE__.blink = Number(blinkSmooth.toFixed(3))
  }
  domTelemetryTick += dt
  if (domTelemetryTick >= 0.10) {
    domTelemetryTick = 0
    mouthOpenAttr.value = Math.max(mouthOpenASmooth, mouthOpenOSmooth, mouthWideESmooth).toFixed(2)
  }

  // 7. 柔和氛围轮廓光与悬浮星芒粒子响应说话/情绪
  if (rimPinkLight) {
    rimPinkLight.intensity = 1.15 + speakEnergy * 0.32 + cheerPulse * 0.50 + pokeImpulse * 0.40
  }
  if (rimTealLight) {
    rimTealLight.intensity = props.isThinking ? 1.12 : (props.isListening ? 0.86 : 0.62)
  }
  if (keyLight) {
    keyLight.intensity = 1.08 + cheerPulse * 0.12
  }

  if (sparklePoints && sparkleMeta.length) {
    const posAttr = sparklePoints.geometry.getAttribute('position')
    const boost = 1.0 + cheerPulse * 1.4 + pokeImpulse * 1.8 + speakEnergy * 0.45
    for (let i = 0; i < sparkleMeta.length; i++) {
      const m = sparkleMeta[i]
      m.baseY += dt * m.speed * boost
      if (m.baseY > 0.64) m.baseY = 0.04
      m.angle += dt * m.orbitSpeed * boost
      posAttr.setXYZ(
        i,
        Math.cos(m.angle) * m.radius,
        m.baseY,
        -0.18 - Math.abs(Math.sin(m.angle)) * 0.18
      )
    }
    posAttr.needsUpdate = true
    sparklePoints.material.opacity = 0.46 + cheerPulse * 0.30 + pokeImpulse * 0.25 + speakEnergy * 0.16
  }

  renderer.render(scene, camera)
}

watch(() => props.isInterrupted, (val) => {
  if (val) recoilImpulse = 1.0
})

watch(() => props.mood, (val) => {
  if (val === 'active' || val === 'cheer') {
    pokeImpulse = Math.max(pokeImpulse, 0.85)
  }
})

const handleVisibilityChange = () => {
  pageHidden = document.hidden
}

onMounted(() => {
  document.addEventListener('visibilitychange', handleVisibilityChange)
  initThree()
})

onBeforeUnmount(() => {
  destroyed = true
  document.removeEventListener('visibilitychange', handleVisibilityChange)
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
.taffy3d-stage-root {
  position: relative;
  width: 100%;
  height: 100%;
  overflow: hidden;
  background: linear-gradient(155deg, #f7eff2 0%, #f5f2ef 52%, #e6efef 100%);
  user-select: none;
  cursor: grab;

  &.is-dragging {
    cursor: grabbing;
  }
}

.taffy3d-studio-bg {
  position: absolute;
  inset: -4%;
  pointer-events: none;
  transition: transform 0.25s ease-out;
}

.taffy3d-glow-sakura {
  position: absolute;
  top: -14%;
  left: -8%;
  width: 62%;
  height: 92%;
  background: radial-gradient(
    ellipse at 34% 36%,
    rgba(255, 214, 232, 0.72) 0%,
    rgba(255, 236, 244, 0.34) 48%,
    transparent 76%
  );
}

.taffy3d-glow-teal {
  position: absolute;
  top: -10%;
  right: -8%;
  width: 58%;
  height: 94%;
  background: radial-gradient(
    ellipse at 74% 38%,
    rgba(36, 91, 99, 0.14) 0%,
    rgba(164, 206, 212, 0.18) 46%,
    transparent 76%
  );
}

.taffy3d-glow-halo {
  position: absolute;
  top: 10%;
  left: 50%;
  width: 440px;
  height: 440px;
  transform: translateX(-50%);
  border-radius: 50%;
  background: radial-gradient(
    circle,
    rgba(255, 192, 218, 0.34) 0%,
    rgba(255, 224, 238, 0.12) 52%,
    transparent 74%
  );
  opacity: 0.55;
  transition: opacity 0.35s ease, transform 0.45s ease;

  &.active {
    opacity: 0.95;
    transform: translateX(-50%) scale(1.08);
  }
}

.taffy3d-grid-subtle {
  position: absolute;
  inset: 0;
  background-image: radial-gradient(rgba(36, 91, 99, 0.08) 1px, transparent 1px);
  background-size: 28px 28px;
  opacity: 0.42;
}

.taffy3d-webgl-canvas {
  position: relative;
  z-index: 2;
  display: block;
  width: 100%;
  height: 100%;
  opacity: 0;
  transition: opacity 0.36s ease;
}

.taffy3d-stage-root.is-ready .taffy3d-webgl-canvas {
  opacity: 1;
}

.taffy3d-poster-layer {
  position: absolute;
  inset: 0;
  z-index: 3;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  padding-top: 48px;
  pointer-events: none;
}

.taffy3d-poster-img {
  height: 88%;
  max-height: 580px;
  width: auto;
  max-width: 90%;
  object-fit: contain;
  filter: drop-shadow(0 14px 30px rgba(176, 98, 134, 0.16));
}

.taffy3d-loading-chip {
  position: absolute;
  top: 64px;
  right: 18px;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 12px;
  border-radius: 999px;
  background: rgba(252, 252, 250, 0.92);
  border: 1px solid rgba(196, 114, 148, 0.26);
  color: #8c3d62;
  font-size: 12px;
  font-weight: 500;
}

.taffy3d-spinner {
  width: 12px;
  height: 12px;
  border-radius: 50%;
  border: 2px solid rgba(196, 114, 148, 0.24);
  border-top-color: #c25586;
  animation: taffy3d-spin 0.8s linear infinite;
}

.taffy3d-controls {
  position: absolute;
  top: 64px;
  right: 18px;
  z-index: 6;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 8px;
}

.taffy3d-mode-seg {
  display: inline-flex;
  align-items: center;
  padding: 3px;
  border-radius: 999px;
  background: rgba(252, 252, 250, 0.88);
  border: 1px solid rgba(36, 91, 99, 0.16);
  box-shadow: 0 4px 14px rgba(27, 32, 38, 0.06);

  .seg-btn {
    border: none;
    background: transparent;
    color: #515d68;
    font-size: 11.5px;
    font-weight: 600;
    padding: 4px 11px;
    border-radius: 999px;
    cursor: pointer;
    transition: background-color 0.2s ease, color 0.2s ease;

    &.active {
      background: #245b63;
      color: #ffffff;
    }

    &:hover:not(.active) {
      color: #1d232a;
    }
  }
}

.taffy3d-reset-btn {
  border: 1px solid rgba(36, 91, 99, 0.22);
  background: rgba(252, 252, 250, 0.9);
  color: #245b63;
  font-size: 11px;
  font-weight: 600;
  padding: 4px 11px;
  border-radius: 999px;
  cursor: pointer;
  transition: background-color 0.2s ease, border-color 0.2s ease;

  &:hover {
    background: #ffffff;
    border-color: #245b63;
  }
}

.taffy3d-drag-hint {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 3px 9px;
  border-radius: 999px;
  background: rgba(252, 252, 250, 0.72);
  border: 1px solid rgba(36, 91, 99, 0.12);
  color: #5b6670;
  font-size: 10.5px;
  font-weight: 500;
  pointer-events: none;

  .hint-dot {
    width: 5px;
    height: 5px;
    border-radius: 50%;
    background: #d96b98;
  }
}

.taffy3d-fade-enter-active,
.taffy3d-fade-leave-active {
  transition: opacity 0.35s ease;
}

.taffy3d-fade-enter-from,
.taffy3d-fade-leave-to {
  opacity: 0;
}

@keyframes taffy3d-spin {
  to {
    transform: rotate(360deg);
  }
}
</style>
