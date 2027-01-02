<template>
  <div
    ref="rootRef"
    class="live2d-stage-root"
    :class="{
      'is-ready': rigReady,
      'is-speaking': isSpeaking,
      'is-listening': isListening,
      'is-thinking': isThinking
    }"
    :data-live2d-ready="rigReady ? '1' : '0'"
    :data-live2d-vowel="activeVowelAttr"
    :data-live2d-mouth-open="mouthOpenAttr"
    @mousemove="onMouseMove"
    @mouseleave="onMouseLeave"
    @click="onStageClick"
  >
    <!-- 柔和二次元 Live2D 演播室背景（清透银莲柔光 × 温润雾粉 × 极简点阵） -->
    <div class="live2d-studio-bg" :style="bgParallaxStyle">
      <div class="live2d-glow-lotus"></div>
      <div class="live2d-glow-silver"></div>
      <div class="live2d-glow-halo" :class="{ active: isSpeaking }"></div>
      <div class="live2d-grid-subtle"></div>
    </div>

    <!-- 零闪屏高清透明立绘过渡层（全部 WebGL 分层网格解码就绪后平滑淡出） -->
    <transition name="live2d-fade">
      <div v-if="!rigReady" class="live2d-poster-layer">
        <img
          v-if="posterUrl"
          :src="posterUrl"
          alt="东雪莲 Live2D 面试官"
          class="live2d-poster-img"
        />
        <div class="live2d-loading-chip">
          <span class="live2d-spinner"></span>
          <span>正在加载 Live2D 形象…</span>
        </div>
      </div>
    </transition>

    <!-- WebGL 实时分层网格变形画布（九轴透视形变 + 双马尾/呆毛二级物理摆动 + 眼动追踪 + A/I/U/E/O 口型同步） -->
    <canvas ref="canvasRef" class="live2d-webgl-canvas"></canvas>

    <!-- 右上角轻量 Live2D 镜头控制坞 -->
    <div v-if="rigReady" class="live2d-controls" @click.stop>
      <div class="live2d-mode-seg" role="group" aria-label="Live2D 视角切换">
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
      <span class="live2d-status-hint">
        <span class="hint-dot" :class="{ speaking: isSpeaking }"></span>
        <span>{{ isSpeaking ? 'Live2D 口型同步中' : 'Live2D 眼动 · 物理实时驱动' }}</span>
      </span>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, watch, onMounted, onBeforeUnmount } from 'vue'

const props = defineProps({
  baseUrl: { type: String, default: '/avatar/dongxuelian' },
  assetVersion: { type: String, default: 'v1' },
  posterUrl: { type: String, default: '/avatar/dongxuelian/poster.webp?v=1' },
  // 预留官方 Cubism 4 (.model3.json) 接入槽位；未配置时默认启用自研 WebGL 分层网格 Live2D 引擎
  cubismModelUrl: { type: String, default: '' },
  isSpeaking: { type: Boolean, default: false },
  isListening: { type: Boolean, default: false },
  isThinking: { type: Boolean, default: false },
  isInterrupted: { type: Boolean, default: false }
})

const emit = defineEmits(['fallback', 'ready', 'poke'])

const rootRef = ref(null)
const canvasRef = ref(null)
const rigReady = ref(false)
const viewMode = ref('bust') // 'bust' | 'closeup'
const activeVowelAttr = ref('closed')
const mouthOpenAttr = ref('0.00')

// 纯 JS 闭包的 Live2D 标准参数总线（零每帧 Vue 响应式开销，60fps 丝滑驱动）
const pointerTarget = { x: 0, y: 0 }
const pointerSmooth = { x: 0, y: 0 }
const bgOffset = ref({ x: 0, y: 0 })

const params = {
  angleX: 0,       // -30 .. +30 (水平转头九轴形变)
  angleY: 0,       // -30 .. +30 (俯仰点头九轴形变)
  angleZ: 0,       // -18 .. +18 (歪头倾斜)
  bodyAngleX: 0,
  bodyAngleZ: 0,
  eyeBallX: 0,     // -1 .. +1 (眼球水平追踪)
  eyeBallY: 0,     // -1 .. +1 (眼球垂直追踪)
  eyeOpen: 1.0,    // 0 .. 1 (自然眨眼)
  mouthOpenY: 0,   // 0 .. 1 (张嘴幅度)
  breath: 0
}

// 2nd-Order 弹簧物理状态（左/右银白双马尾 + 呆毛独立惯性摆动）
const phys = {
  tailLAng: 0, tailLVel: 0,
  tailRAng: 0, tailRVel: 0,
  ahogeAng: 0, ahogeVel: 0
}

// A / I / U / E / O 元音口型同步状态机（优先实时音频包络驱动，回退正常自然语速节拍）
let syllablePulse = 0
let speechClock = 0
let lastSyllableStep = -1
let currentVowel = 'closed' // 'closed' | 'a' | 'e' | 'i' | 'o' | 'u'
let currentSyllableAmp = 0.80
let audioDrivenActive = false
let audioDrivenLevel = 0
let audioDrivenVowel = 'closed'
let prevAudioDrivenLevel = 0
let mouthOpenSmooth = 0
let domSyncTick = 0

// 自然自动眨眼（含偶发双眨眼）
let blinkTimer = 2.6
let blinkProgress = -1
let doubleBlinkPending = false

// 倾听点头、思考眼动、戳一戳弹跳
let nodTimer = 2.2
let nodImpulse = 0
let pokeImpulse = 0
let recoilImpulse = 0
let saccadeTimer = 1.6
let saccadeTargetX = 0
let saccadeTargetY = 0

// 镜头缩放插值（半身面试 <-> 面部近景）
let zoomCurrent = 1.0
let panYCurrent = 0.0

// Three.js WebGL 2D 网格图层句柄
let THREE = null
let renderer = null
let scene = null
let camera = null
let rootGroup = null
let bodyGroup = null
let headGroup = null
let tailLMesh = null
let tailRMesh = null
let bodyMesh = null
let headMesh = null
let irisLMesh = null
let irisRMesh = null
let eyeFrameMesh = null
let eyesClosedMesh = null
let ahogeMesh = null
const mouthMeshes = {} // { closed, a, e, i, o, u }
let sparklePoints = null
let sparkleMeta = []
let rigMeta = null
let ro = null
let rafId = 0
let lastTime = 0
let destroyed = false
let pageHidden = false

// 原始未形变顶点快照（供实时九轴透视形变与双马尾弯曲使用）
let tailLBasePos = null
let tailRBasePos = null
let headBasePos = null
let eyeFrameBasePos = null
let eyesClosedBasePos = null

const bgParallaxStyle = computed(() => ({
  transform: `translate3d(${(-bgOffset.value.x * 10).toFixed(1)}px, ${(-bgOffset.value.y * 6).toFixed(1)}px, 0) scale(1.04)`
}))

const clamp = (v, min, max) => (v < min ? min : v > max ? max : v)
const lerp = (a, b, t) => a + (b - a) * t

const setViewMode = (mode) => {
  viewMode.value = mode
}

const onMouseMove = (e) => {
  if (!rootRef.value) return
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

const onStageClick = () => {
  if (!rigReady.value) return
  pokeImpulse = 1.0
  phys.ahogeVel += 11.5
  phys.tailLVel -= 3.2
  phys.tailRVel += 3.2
  emit('poke')
}

const pulseSyllable = () => {
  syllablePulse = 1.0
  const r = Math.random()
  currentVowel = r < 0.36 ? 'a' : r < 0.62 ? 'e' : r < 0.78 ? 'o' : r < 0.90 ? 'i' : 'u'
  currentSyllableAmp = 0.72 + Math.random() * 0.22
  phys.ahogeVel += (Math.random() - 0.5) * 1.4
}

const setAudioLevel = (level = 0, vowel = 'a', active = true) => {
  audioDrivenActive = Boolean(active)
  const lv = clamp(Number(level) || 0, 0, 1)
  if (audioDrivenActive && lv > 0.38 && prevAudioDrivenLevel <= 0.22) {
    phys.ahogeVel += (Math.random() - 0.5) * 1.5
  }
  prevAudioDrivenLevel = lv
  audioDrivenLevel = lv
  audioDrivenVowel = vowel || 'closed'
}

defineExpose({ pulseSyllable, setAudioLevel, setViewMode })

// 将归一化画布坐标 (u in [0,1], v in [0,1] 左上原点) 转为 Three.js 正交世界坐标（模型高 = 1.0, 宽 = W/H, 中心在 0,0）
const uvToWorld = (u, v, aspectW) => ({
  x: (u - 0.5) * aspectW,
  y: (0.5 - v) * 1.0
})

const loadTexture = (loader, url) => new Promise((resolve, reject) => {
  loader.load(
    url,
    (tex) => {
      if (THREE && THREE.SRGBColorSpace && 'colorSpace' in tex) {
        tex.colorSpace = THREE.SRGBColorSpace
      }
      tex.generateMipmaps = true
      tex.minFilter = THREE.LinearMipmapLinearFilter
      tex.magFilter = THREE.LinearFilter
      resolve(tex)
    },
    undefined,
    reject
  )
})

const createLayerMesh = (tex, width, height, segX, segY, zOrder, pivotOffsetX = 0, pivotOffsetY = 0) => {
  const geo = new THREE.PlaneGeometry(width, height, segX, segY)
  if (pivotOffsetX !== 0 || pivotOffsetY !== 0) {
    geo.translate(pivotOffsetX, pivotOffsetY, 0)
  }
  const mat = new THREE.MeshBasicMaterial({
    map: tex,
    transparent: true,
    depthWrite: false,
    depthTest: false
  })
  const mesh = new THREE.Mesh(geo, mat)
  mesh.renderOrder = zOrder
  mesh.position.z = zOrder * 0.002
  return mesh
}

// 柔和莲粉/银白散景漂浮光斑
const buildAmbientSparkles = (aspectW) => {
  const count = 18
  const positions = new Float32Array(count * 3)
  const colors = new Float32Array(count * 3)
  sparkleMeta = []
  const cLotus = new THREE.Color(0xffc6d6)
  const cSilver = new THREE.Color(0xeef3f8)
  const cTeal = new THREE.Color(0xa9d7dc)

  for (let i = 0; i < count; i++) {
    const x = (Math.random() - 0.5) * aspectW * 1.55
    const y = (Math.random() - 0.5) * 1.05
    positions[i * 3] = x
    positions[i * 3 + 1] = y
    positions[i * 3 + 2] = -0.15

    const col = i % 4 === 0 ? cTeal : (i % 2 === 0 ? cLotus : cSilver)
    colors[i * 3] = col.r
    colors[i * 3 + 1] = col.g
    colors[i * 3 + 2] = col.b

    sparkleMeta.push({
      baseX: x,
      y,
      phase: Math.random() * Math.PI * 2,
      speedY: 0.025 + Math.random() * 0.035,
      driftX: 0.02 + Math.random() * 0.03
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
    grad.addColorStop(0.5, 'rgba(255,235,242,0.55)')
    grad.addColorStop(1, 'rgba(255,255,255,0)')
    ctx.fillStyle = grad
    ctx.fillRect(0, 0, 64, 64)
  }
  const spTex = new THREE.CanvasTexture(spCanvas)
  const pMat = new THREE.PointsMaterial({
    size: 26,
    sizeAttenuation: false,
    map: spTex,
    vertexColors: true,
    transparent: true,
    opacity: 0.45,
    depthWrite: false
  })
  sparklePoints = new THREE.Points(pGeo, pMat)
  sparklePoints.renderOrder = 0
  scene.add(sparklePoints)
}

const updateCameraFrustum = (width, height) => {
  if (!camera || !renderer || width < 20 || height < 20) return
  const viewAspect = width / height
  // 正交视图基准高度 = 0.96，确保呆毛顶留白 ~9% 且半身西装自然衔接底部，不被字幕坞压住脸部
  const halfH = 0.50 / zoomCurrent
  const halfW = halfH * viewAspect
  camera.left = -halfW
  camera.right = halfW
  camera.top = halfH + panYCurrent
  camera.bottom = -halfH + panYCurrent
  camera.updateProjectionMatrix()
  renderer.setSize(width, height, false)
}

// 实时 Live2D 网格变形：双马尾柔性 S 曲线物理摆动
const deformTailMesh = (mesh, basePos, angleRad, wavePhase, sideSign) => {
  if (!mesh || !basePos) return
  const posAttr = mesh.geometry.getAttribute('position')
  const arr = posAttr.array
  const len = arr.length
  for (let i = 0; i < len; i += 3) {
    const bx = basePos[i]
    const by = basePos[i + 1]
    // by = 0 为发根莲花锚点，越往下 (by < 0) 摆动与柔性弧度越大（经典 Live2D 二次曲线弯曲变形器！）
    const drop = Math.max(0, -by)
    const bend = drop * drop * 1.45
    const sway = Math.sin(angleRad) * (drop * 0.55 + bend) + Math.sin(wavePhase - drop * 4.2) * 0.0045 * drop
    const lift = Math.abs(Math.sin(angleRad)) * bend * 0.14
    // 九轴水平转头时远侧双马尾轻微后移内收
    const persp = sideSign * params.angleX * 0.00028 * (0.3 + drop)
    arr[i] = bx + sway + persp
    arr[i + 1] = by + lift
  }
  posAttr.needsUpdate = true
}

// 实时 Live2D 九轴头部透视形变（左右转头时的伪 3D 远近缩放 + 上下抬头低头轻微纵深拉压）
const deformHeadPerspective = (mesh, basePos, axNorm, ayNorm) => {
  if (!mesh || !basePos) return
  const posAttr = mesh.geometry.getAttribute('position')
  const arr = posAttr.array
  const len = arr.length
  for (let i = 0; i < len; i += 3) {
    const bx = basePos[i]
    const by = basePos[i + 1]
    // 中心轴透视偏移（脸部五官比发际边缘位移更大，形成真实 Live2D 球面立体感！）
    const radial = Math.exp(-((bx / 0.24) ** 2 + ((by - 0.18) / 0.24) ** 2))
    const shiftX = axNorm * 0.022 * (0.35 + 0.65 * radial)
    const shiftY = -ayNorm * 0.016 * (0.35 + 0.65 * radial)
    // 远侧微缩、近侧微展的梯形透视
    const scaleX = 1.0 - Math.abs(axNorm) * 0.045
    const perspY = 1.0 + axNorm * bx * 0.14
    arr[i] = bx * scaleX + shiftX
    arr[i + 1] = by * perspY + shiftY
  }
  posAttr.needsUpdate = true
}

const initLive2D = async () => {
  if (!canvasRef.value || !rootRef.value) return
  try {
    const q = props.assetVersion ? `?v=${props.assetVersion}` : ''
    const [threeMod, rigRes] = await Promise.all([
      import('three'),
      fetch(`${props.baseUrl}/rig.json${q}`).then((r) => {
        if (!r.ok) throw new Error(`rig.json HTTP ${r.status}`)
        return r.json()
      })
    ])
    if (destroyed) return

    THREE = threeMod
    rigMeta = rigRes
    const aspectW = rigMeta.width / rigMeta.height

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

    scene = new THREE.Scene()
    camera = new THREE.OrthographicCamera(-0.5, 0.5, 0.5, -0.5, -5, 5)
    camera.position.z = 2

    const texLoader = new THREE.TextureLoader()
    const layerNames = [
      'hair_tail_l', 'hair_tail_r', 'body', 'head_base',
      'iris_l', 'iris_r', 'eye_frame', 'eyes_closed', 'ahoge',
      'mouth_closed', 'mouth_a', 'mouth_e', 'mouth_i', 'mouth_o', 'mouth_u'
    ]
    const textures = {}
    await Promise.all(
      layerNames.map(async (name) => {
        textures[name] = await loadTexture(texLoader, `${props.baseUrl}/${name}.webp${q}`)
      })
    )
    if (destroyed) return

    buildAmbientSparkles(aspectW)

    // 构建分级骨骼层级：rootGroup -> bodyGroup (呼吸/身躯微晃) -> [tailL, tailR, body, headGroup]
    rootGroup = new THREE.Group()
    // 略微下沉定位，使呆毛保留充足顶部留白、西装下缘稳贴底边
    rootGroup.position.set(0, -0.02, 0)
    scene.add(rootGroup)

    const pBody = uvToWorld(rigMeta.pivots.body[0], rigMeta.pivots.body[1], aspectW)
    const pHead = uvToWorld(rigMeta.pivots.head[0], rigMeta.pivots.head[1], aspectW)
    const pTailL = uvToWorld(rigMeta.pivots.tailL[0], rigMeta.pivots.tailL[1], aspectW)
    const pTailR = uvToWorld(rigMeta.pivots.tailR[0], rigMeta.pivots.tailR[1], aspectW)
    const pAhoge = uvToWorld(rigMeta.pivots.ahoge[0], rigMeta.pivots.ahoge[1], aspectW)

    bodyGroup = new THREE.Group()
    bodyGroup.position.set(pBody.x, pBody.y, 0)
    rootGroup.add(bodyGroup)

    // 1. 左/右银白双马尾（置于身躯与头部后方，挂在各自莲花发根锚点上，16 段细分网格支持柔性 S 摆动）
    tailLMesh = createLayerMesh(textures.hair_tail_l, aspectW, 1.0, 8, 18, 1, -pTailL.x, -pTailL.y)
    tailLMesh.position.set(pTailL.x - pBody.x, pTailL.y - pBody.y, 0.002)
    tailLBasePos = new Float32Array(tailLMesh.geometry.getAttribute('position').array)
    bodyGroup.add(tailLMesh)

    tailRMesh = createLayerMesh(textures.hair_tail_r, aspectW, 1.0, 8, 18, 2, -pTailR.x, -pTailR.y)
    tailRMesh.position.set(pTailR.x - pBody.x, pTailR.y - pBody.y, 0.004)
    tailRBasePos = new Float32Array(tailRMesh.geometry.getAttribute('position').array)
    bodyGroup.add(tailRMesh)

    // 2. 西装躯干与脖颈层
    bodyMesh = createLayerMesh(textures.body, aspectW, 1.0, 6, 8, 3, -pBody.x, -pBody.y)
    bodyMesh.position.set(0, 0, 0.006)
    bodyGroup.add(bodyMesh)

    // 3. 头部层级（挂于颈部锚点，独立九轴转头/点头/歪头）
    headGroup = new THREE.Group()
    headGroup.position.set(pHead.x - pBody.x, pHead.y - pBody.y, 0.01)
    bodyGroup.add(headGroup)

    // 3a. 头部与面部底图（12x12 细分网格，支持实时九轴球面透视形变）
    headMesh = createLayerMesh(textures.head_base, aspectW, 1.0, 12, 12, 4, -pHead.x, -pHead.y)
    headMesh.position.set(0, 0, 0.002)
    headBasePos = new Float32Array(headMesh.geometry.getAttribute('position').array)
    headGroup.add(headMesh)

    // 3b. 左/右原画深红虹膜（在干净眼白内实时追踪鼠标光标）
    const eL = rigMeta.eyes.l
    const eR = rigMeta.eyes.r
    const irisLPos = uvToWorld(eL.irisCenter[0], eL.irisCenter[1], aspectW)
    const irisRPos = uvToWorld(eR.irisCenter[0], eR.irisCenter[1], aspectW)

    irisLMesh = createLayerMesh(textures.iris_l, eL.irisSize[0] * aspectW, eL.irisSize[1], 1, 1, 5)
    irisLMesh.userData.baseX = irisLPos.x - pHead.x
    irisLMesh.userData.baseY = irisLPos.y - pHead.y
    irisLMesh.position.set(irisLMesh.userData.baseX, irisLMesh.userData.baseY, 0.004)
    headGroup.add(irisLMesh)

    irisRMesh = createLayerMesh(textures.iris_r, eR.irisSize[0] * aspectW, eR.irisSize[1], 1, 1, 6)
    irisRMesh.userData.baseX = irisRPos.x - pHead.x
    irisRMesh.userData.baseY = irisRPos.y - pHead.y
    irisRMesh.position.set(irisRMesh.userData.baseX, irisRMesh.userData.baseY, 0.004)
    headGroup.add(irisRMesh)

    // 3c. 原画上下睫毛眼框（覆盖在移动虹膜之上，自然遮挡眼角边界）
    eyeFrameMesh = createLayerMesh(textures.eye_frame, aspectW, 1.0, 12, 12, 7, -pHead.x, -pHead.y)
    eyeFrameMesh.position.set(0, 0, 0.006)
    eyeFrameBasePos = new Float32Array(eyeFrameMesh.geometry.getAttribute('position').array)
    headGroup.add(eyeFrameMesh)

    // 3d. 独立优雅闭眼层（Blink 时丝滑渐显，刘海自然覆盖其上）
    eyesClosedMesh = createLayerMesh(textures.eyes_closed, aspectW, 1.0, 12, 12, 8, -pHead.x, -pHead.y)
    eyesClosedMesh.position.set(0, 0, 0.008)
    eyesClosedMesh.material.opacity = 0
    eyesClosedBasePos = new Float32Array(eyesClosedMesh.geometry.getAttribute('position').array)
    headGroup.add(eyesClosedMesh)

    // 3e. 6 组超清二次元口型层（Closed / A / E / I / O / U）
    const mPos = uvToWorld(rigMeta.mouth.center[0], rigMeta.mouth.center[1], aspectW)
    const mW = rigMeta.mouth.size[0] * aspectW
    const mH = rigMeta.mouth.size[1]
    const mouthKeys = ['closed', 'a', 'e', 'i', 'o', 'u']
    mouthKeys.forEach((k, idx) => {
      const mMesh = createLayerMesh(textures[`mouth_${k}`], mW, mH, 1, 1, 9 + idx)
      mMesh.userData.baseX = mPos.x - pHead.x
      mMesh.userData.baseY = mPos.y - pHead.y
      mMesh.position.set(mMesh.userData.baseX, mMesh.userData.baseY, 0.010)
      mMesh.material.opacity = k === 'closed' ? 1 : 0
      mMesh.visible = k === 'closed'
      headGroup.add(mMesh)
      mouthMeshes[k] = mMesh
    })

    // 3f. 独立物理呆毛层（挂于头顶呆毛根部，随说话/点头/互动弹性晃动）
    ahogeMesh = createLayerMesh(textures.ahoge, aspectW, 1.0, 4, 4, 16, -pAhoge.x, -pAhoge.y)
    ahogeMesh.position.set(pAhoge.x - pHead.x, pAhoge.y - pHead.y, 0.014)
    headGroup.add(ahogeMesh)

    const rect = rootRef.value.getBoundingClientRect()
    updateCameraFrustum(rect.width || 960, rect.height || 540)

    if (typeof window !== 'undefined') {
      window.__LIVE2D_STATE__ = {
        ready: true,
        persona: 'dongxuelian',
        engine: 'webgl-layered-mesh-live2d',
        vowels: mouthKeys,
        mouthOpenY: 0,
        activeVowel: 'closed',
        eyeOpen: 1
      }
    }

    rigReady.value = true
    emit('ready')

    lastTime = performance.now()
    animate(lastTime)

    if (typeof ResizeObserver !== 'undefined') {
      ro = new ResizeObserver((entries) => {
        for (const entry of entries) {
          const { width, height } = entry.contentRect
          updateCameraFrustum(width, height)
        }
      })
      ro.observe(rootRef.value)
    }
  } catch (err) {
    console.warn('[Live2DStage] Live2D 初始化失败，自动回退:', err)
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

  // 1. 半身面试 <-> 面部近景平滑镜头推拉
  const targetZoom = viewMode.value === 'closeup' ? 1.72 : 1.04
  const targetPanY = viewMode.value === 'closeup' ? 0.145 : -0.015
  const camEase = clamp(dt * 6.5, 0, 1)
  const prevZoom = zoomCurrent
  const prevPanY = panYCurrent
  zoomCurrent = lerp(zoomCurrent, targetZoom, camEase)
  panYCurrent = lerp(panYCurrent, targetPanY, camEase)
  if (Math.abs(zoomCurrent - prevZoom) > 1e-4 || Math.abs(panYCurrent - prevPanY) > 1e-4) {
    const rect = rootRef.value?.getBoundingClientRect()
    if (rect) updateCameraFrustum(rect.width, rect.height)
  }

  // 2. 光标凝视追踪与思考微扫视
  pointerSmooth.x = lerp(pointerSmooth.x, pointerTarget.x, clamp(dt * 6.0, 0, 1))
  pointerSmooth.y = lerp(pointerSmooth.y, pointerTarget.y, clamp(dt * 6.0, 0, 1))

  if (props.isThinking) {
    saccadeTimer -= dt
    if (saccadeTimer <= 0) {
      saccadeTargetX = (Math.random() - 0.5) * 0.85
      saccadeTargetY = -0.35 - Math.random() * 0.25
      saccadeTimer = 1.2 + Math.random() * 1.4
    }
  } else {
    saccadeTargetX = lerp(saccadeTargetX, 0, clamp(dt * 4, 0, 1))
    saccadeTargetY = lerp(saccadeTargetY, 0, clamp(dt * 4, 0, 1))
  }

  // 3. 生理呼吸、倾听间歇点头、说话对话律动、戳一戳反馈
  params.breath = Math.sin(t * 1.55)
  if (props.isListening && !props.isSpeaking) {
    nodTimer -= dt
    if (nodTimer <= 0) {
      nodImpulse = 1.0
      nodTimer = 2.4 + Math.random() * 2.2
    }
  }
  nodImpulse = Math.max(0, nodImpulse - dt * 2.7)
  pokeImpulse = Math.max(0, pokeImpulse - dt * 2.0)
  recoilImpulse = Math.max(0, recoilImpulse - dt * 3.0)

  const nodY = Math.sin(nodImpulse * Math.PI) * 14.0
  const pokeTilt = Math.sin(pokeImpulse * Math.PI * 2.0) * pokeImpulse * 8.5

  let targetAngleX = pointerSmooth.x * 20.0 + Math.sin(t * 0.55) * 3.2
  let targetAngleY = pointerSmooth.y * 14.0 + Math.sin(t * 0.42 + 0.8) * 2.0 + nodY - Math.sin(recoilImpulse * Math.PI) * 10.0
  let targetAngleZ = -pointerSmooth.x * 3.6 + Math.sin(t * 0.48 + 0.3) * 1.8 + pokeTilt

  if (props.isSpeaking) {
    targetAngleX += Math.sin(t * 1.6) * 4.0
    targetAngleY += Math.sin(t * 3.2) * 2.4
    targetAngleZ += Math.sin(t * 2.0) * 1.8
  } else if (props.isThinking) {
    targetAngleX -= 7.5
    targetAngleY -= 5.0
    targetAngleZ += 5.5 + Math.sin(t * 1.1) * 1.2
  } else if (props.isListening) {
    targetAngleY += 2.6
  }

  const headEase = clamp(dt * 7.5, 0, 1)
  const prevAngleX = params.angleX
  const prevAngleZ = params.angleZ
  params.angleX = lerp(params.angleX, clamp(targetAngleX, -30, 30), headEase)
  params.angleY = lerp(params.angleY, clamp(targetAngleY, -30, 30), headEase)
  params.angleZ = lerp(params.angleZ, clamp(targetAngleZ, -18, 18), headEase)
  params.bodyAngleX = lerp(params.bodyAngleX, params.angleX * 0.30, clamp(dt * 4.5, 0, 1))
  params.bodyAngleZ = lerp(params.bodyAngleZ, params.angleZ * 0.28, clamp(dt * 4.5, 0, 1))

  // 4. 二阶弹簧物理引擎（双马尾 + 呆毛跟随头部加速度摆动）
  const headAccelX = (params.angleX - prevAngleX) / Math.max(dt, 0.008)
  const headAccelZ = (params.angleZ - prevAngleZ) / Math.max(dt, 0.008)

  // 呆毛：高弹性活泼弹簧
  const ahogeForce = -params.angleZ * 0.012 - headAccelX * 0.0022 - headAccelZ * 0.0045
  phys.ahogeVel += ((ahogeForce - phys.ahogeAng) * 52.0 - phys.ahogeVel * 5.4) * dt
  phys.ahogeAng = clamp(phys.ahogeAng + phys.ahogeVel * dt, -0.34, 0.34)

  // 左右双马尾：柔顺长发惯性钟摆
  const tailDrive = -params.angleZ * 0.0065 - headAccelX * 0.00095 + Math.sin(t * 1.15) * 0.014
  phys.tailLVel += ((tailDrive - phys.tailLAng) * 18.0 - phys.tailLVel * 3.8) * dt
  phys.tailLAng = clamp(phys.tailLAng + phys.tailLVel * dt, -0.22, 0.22)

  const tailRDrive = -params.angleZ * 0.0065 - headAccelX * 0.00095 + Math.sin(t * 1.15 + 0.5) * 0.014
  phys.tailRVel += ((tailRDrive - phys.tailRAng) * 18.0 - phys.tailRVel * 3.8) * dt
  phys.tailRAng = clamp(phys.tailRAng + phys.tailRVel * dt, -0.22, 0.22)

  // 5. 自动自然眨眼（含 22% 概率双眨眼）
  if (blinkProgress >= 0) {
    blinkProgress += dt * 7.8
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
  params.eyeOpen = lerp(params.eyeOpen, 1.0 - targetBlink, clamp(dt * 30, 0, 1))

  // 6. 眼球追踪（平滑跟随光标 + 思考微扫视）
  const desiredEyeX = clamp(pointerSmooth.x * 0.85 + saccadeTargetX, -1, 1)
  const desiredEyeY = clamp(pointerSmooth.y * 0.65 + saccadeTargetY, -1, 1)
  params.eyeBallX = lerp(params.eyeBallX, desiredEyeX, clamp(dt * 10, 0, 1))
  params.eyeBallY = lerp(params.eyeBallY, desiredEyeY, clamp(dt * 10, 0, 1))

  // 7. 核心：60fps A/I/U/E/O 实时说话口型同步（优先真实音频包络驱动，无音频流时按正常中文语速 3.4 音节/秒驱动）
  syllablePulse = Math.max(0, syllablePulse - dt * 4.2)
  let targetMouthOpen = 0
  let desiredVowel = 'closed'

  if (props.isSpeaking && audioDrivenActive) {
    speechClock = 0
    lastSyllableStep = -1
    targetMouthOpen = audioDrivenLevel < 0.08 ? 0 : clamp(audioDrivenLevel, 0, 1.0)
    desiredVowel = targetMouthOpen < 0.12 || audioDrivenVowel === 'closed' ? 'closed' : audioDrivenVowel
  } else if (props.isSpeaking) {
    // 浏览器自然语音回退：约 3.4 音节/秒正常自然语速，匹配 1.0x 中文播报节奏
    speechClock += dt * (3.4 + 0.35 * Math.sin(t * 1.4))
    const step = Math.floor(speechClock)
    if (step !== lastSyllableStep) {
      lastSyllableStep = step
      const r = Math.random()
      if (r < 0.16) {
        currentSyllableAmp = 0.05
        currentVowel = 'closed'
      } else {
        currentVowel = r < 0.42 ? 'a' : r < 0.68 ? 'e' : r < 0.83 ? 'o' : r < 0.92 ? 'i' : 'u'
        currentSyllableAmp = 0.70 + Math.random() * 0.22
        phys.ahogeVel += (Math.random() - 0.5) * 1.1
      }
    }
    const frac = speechClock - step
    const env = Math.pow(Math.sin(frac * Math.PI), 0.80)
    targetMouthOpen = clamp(env * currentSyllableAmp + syllablePulse * 0.16, 0, 0.95)
    desiredVowel = targetMouthOpen < 0.15 ? 'closed' : (currentVowel === 'closed' ? 'a' : currentVowel)
  } else {
    speechClock = 0
    lastSyllableStep = -1
    // 未发声时严格保持闭口（无声音绝不动嘴）
    targetMouthOpen = 0
    desiredVowel = 'closed'
  }

  mouthOpenSmooth = lerp(mouthOpenSmooth, targetMouthOpen, clamp(dt * 18, 0, 1))
  params.mouthOpenY = mouthOpenSmooth

  // 8. 将全部 Live2D 参数应用到分级 WebGL 网格！
  const axNorm = params.angleX / 30.0
  const ayNorm = params.angleY / 30.0

  if (bodyGroup) {
    bodyGroup.rotation.z = -(params.bodyAngleZ * Math.PI) / 180
    bodyGroup.scale.set(
      1.0 - params.breath * 0.0025,
      1.0 + params.breath * 0.0055,
      1.0
    )
    bodyGroup.position.x = params.bodyAngleX * 0.00055
  }

  if (headGroup) {
    headGroup.rotation.z = -(params.angleZ * Math.PI) / 180
    // 点头/说话微联动位移
    const speakBob = props.isSpeaking ? Math.sin(mouthOpenSmooth * Math.PI) * 0.0032 : 0
    headGroup.position.y = (uvToWorld(rigMeta.pivots.head[0], rigMeta.pivots.head[1], rigMeta.width / rigMeta.height).y
      - uvToWorld(rigMeta.pivots.body[0], rigMeta.pivots.body[1], rigMeta.width / rigMeta.height).y)
      + params.breath * 0.0022 - ayNorm * 0.0085 + speakBob
    headGroup.position.x = axNorm * 0.010
  }

  // 九轴面部透视形变（头底、睫毛框、闭眼层同步形变，严丝合缝）
  deformHeadPerspective(headMesh, headBasePos, axNorm, ayNorm)
  deformHeadPerspective(eyeFrameMesh, eyeFrameBasePos, axNorm, ayNorm)
  deformHeadPerspective(eyesClosedMesh, eyesClosedBasePos, axNorm, ayNorm)

  // 双马尾二级物理弯曲摆动
  deformTailMesh(tailLMesh, tailLBasePos, phys.tailLAng, t * 1.6, -1)
  deformTailMesh(tailRMesh, tailRBasePos, phys.tailRAng, t * 1.6 + 0.8, +1)

  // 呆毛弹性晃动
  if (ahogeMesh) {
    ahogeMesh.rotation.z = phys.ahogeAng + Math.sin(t * 2.1) * 0.025
    ahogeMesh.position.x = (uvToWorld(rigMeta.pivots.ahoge[0], rigMeta.pivots.ahoge[1], rigMeta.width / rigMeta.height).x
      - uvToWorld(rigMeta.pivots.head[0], rigMeta.pivots.head[1], rigMeta.width / rigMeta.height).x) + axNorm * 0.014
  }

  // 虹膜实时眼球追踪（精准限制在洁净眼白内，永不穿出睫毛框！）
  const irisShiftX = params.eyeBallX * 0.0085 + axNorm * 0.020
  const irisShiftY = -params.eyeBallY * 0.0055 - ayNorm * 0.014
  if (irisLMesh) {
    irisLMesh.position.x = irisLMesh.userData.baseX + irisShiftX
    irisLMesh.position.y = irisLMesh.userData.baseY + irisShiftY
    irisLMesh.scale.y = 0.25 + 0.75 * params.eyeOpen
  }
  if (irisRMesh) {
    irisRMesh.position.x = irisRMesh.userData.baseX + irisShiftX
    irisRMesh.position.y = irisRMesh.userData.baseY + irisShiftY
    irisRMesh.scale.y = 0.25 + 0.75 * params.eyeOpen
  }

  // 优雅眨眼切换（闭眼层覆盖原眼眶，零重影！）
  if (eyesClosedMesh) {
    const closeAmt = clamp(1.0 - params.eyeOpen, 0, 1)
    // 快速平滑过渡，避免半透明重影
    const crispOpacity = closeAmt < 0.25 ? 0 : clamp((closeAmt - 0.25) / 0.45, 0, 1)
    eyesClosedMesh.material.opacity = crispOpacity
    eyesClosedMesh.visible = crispOpacity > 0.01
  }

  // A / I / U / E / O 真实口型切换 + 连续纵横呼吸弹性变形（嘴巴张合丝滑自然！）
  const mouthShiftX = axNorm * 0.021
  const mouthShiftY = -ayNorm * 0.015
  const activeKey = mouthOpenSmooth < 0.14 ? 'closed' : desiredVowel

  Object.keys(mouthMeshes).forEach((k) => {
    const m = mouthMeshes[k]
    const isAct = k === activeKey
    m.visible = isAct
    if (isAct) {
      m.material.opacity = 1.0
      m.position.x = m.userData.baseX + mouthShiftX
      m.position.y = m.userData.baseY + mouthShiftY - (k === 'closed' ? 0 : mouthOpenSmooth * 0.0025)
      if (k === 'closed') {
        m.scale.set(1.0 + (props.isListening ? 0.04 : 0), 1.0, 1.0)
      } else {
        // 连续跟随音节能量动态缩放高度与宽度，让每一声开口都有细腻的 Live2D 张力！
        const sy = 0.56 + mouthOpenSmooth * 0.52
        const sx = 0.90 + mouthOpenSmooth * 0.14
        m.scale.set(sx, sy, 1.0)
      }
    }
  })

  // 悬浮莲粉星芒光斑
  if (sparklePoints && sparkleMeta.length) {
    const posAttr = sparklePoints.geometry.getAttribute('position')
    const boost = props.isSpeaking ? 1.5 : 1.0
    for (let i = 0; i < sparkleMeta.length; i++) {
      const m = sparkleMeta[i]
      m.y += dt * m.speedY * boost
      if (m.y > 0.55) m.y = -0.55
      posAttr.setXYZ(i, m.baseX + Math.sin(t * 0.9 + m.phase) * m.driftX, m.y, -0.15)
    }
    posAttr.needsUpdate = true
    sparklePoints.material.opacity = props.isSpeaking ? 0.62 : 0.40
  }

  // 每 ~120ms 节流同步一次只读运行态快照与 DOM 属性（供调试与自动化验证读取，零性能损耗）
  domSyncTick += dt
  if (domSyncTick >= 0.10) {
    domSyncTick = 0
    activeVowelAttr.value = activeKey
    mouthOpenAttr.value = mouthOpenSmooth.toFixed(2)
    if (typeof window !== 'undefined' && window.__LIVE2D_STATE__) {
      window.__LIVE2D_STATE__.mouthOpenY = Number(mouthOpenSmooth.toFixed(3))
      window.__LIVE2D_STATE__.activeVowel = activeKey
      window.__LIVE2D_STATE__.eyeOpen = Number(params.eyeOpen.toFixed(3))
    }
  }

  renderer.render(scene, camera)
}

watch(() => props.isInterrupted, (val) => {
  if (val) {
    recoilImpulse = 1.0
    phys.ahogeVel += 7.0
  }
})

const handleVisibilityChange = () => {
  pageHidden = document.hidden
}

onMounted(() => {
  document.addEventListener('visibilitychange', handleVisibilityChange)
  initLive2D()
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
  if (scene) {
    scene.traverse((obj) => {
      if (obj.geometry) obj.geometry.dispose()
      if (obj.material) {
        if (obj.material.map) obj.material.map.dispose()
        obj.material.dispose()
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
.live2d-stage-root {
  position: relative;
  width: 100%;
  height: 100%;
  overflow: hidden;
  background: linear-gradient(155deg, #f6f1f4 0%, #f3f1f3 50%, #e7eff0 100%);
  user-select: none;
  cursor: pointer;
}

.live2d-studio-bg {
  position: absolute;
  inset: -4%;
  pointer-events: none;
  transition: transform 0.25s ease-out;
}

.live2d-glow-lotus {
  position: absolute;
  top: -12%;
  left: -8%;
  width: 60%;
  height: 92%;
  background: radial-gradient(
    ellipse at 34% 34%,
    rgba(255, 210, 224, 0.62) 0%,
    rgba(252, 234, 240, 0.28) 48%,
    transparent 76%
  );
}

.live2d-glow-silver {
  position: absolute;
  top: -10%;
  right: -8%;
  width: 58%;
  height: 94%;
  background: radial-gradient(
    ellipse at 74% 36%,
    rgba(36, 91, 99, 0.13) 0%,
    rgba(195, 215, 222, 0.22) 48%,
    transparent 76%
  );
}

.live2d-glow-halo {
  position: absolute;
  top: 10%;
  left: 50%;
  width: 440px;
  height: 440px;
  transform: translateX(-50%);
  border-radius: 50%;
  background: radial-gradient(
    circle,
    rgba(248, 198, 214, 0.32) 0%,
    rgba(245, 224, 234, 0.12) 52%,
    transparent 74%
  );
  opacity: 0.52;
  transition: opacity 0.35s ease, transform 0.45s ease;

  &.active {
    opacity: 0.94;
    transform: translateX(-50%) scale(1.07);
  }
}

.live2d-grid-subtle {
  position: absolute;
  inset: 0;
  background-image: radial-gradient(rgba(36, 91, 99, 0.075) 1px, transparent 1px);
  background-size: 28px 28px;
  opacity: 0.42;
}

.live2d-webgl-canvas {
  position: relative;
  z-index: 2;
  display: block;
  width: 100%;
  height: 100%;
  opacity: 0;
  transition: opacity 0.32s ease;
}

.live2d-stage-root.is-ready .live2d-webgl-canvas {
  opacity: 1;
}

.live2d-poster-layer {
  position: absolute;
  inset: 0;
  z-index: 3;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  padding-top: 44px;
  pointer-events: none;
}

.live2d-poster-img {
  height: 92%;
  max-height: 620px;
  width: auto;
  max-width: 92%;
  object-fit: contain;
  filter: drop-shadow(0 14px 28px rgba(96, 62, 78, 0.14));
}

.live2d-loading-chip {
  position: absolute;
  top: 64px;
  right: 18px;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 12px;
  border-radius: 999px;
  background: rgba(252, 252, 250, 0.92);
  border: 1px solid rgba(158, 72, 102, 0.24);
  color: #7d304c;
  font-size: 12px;
  font-weight: 500;
}

.live2d-spinner {
  width: 12px;
  height: 12px;
  border-radius: 50%;
  border: 2px solid rgba(158, 72, 102, 0.22);
  border-top-color: #a93c64;
  animation: live2d-spin 0.8s linear infinite;
}

.live2d-controls {
  position: absolute;
  top: 64px;
  right: 18px;
  z-index: 6;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 8px;
}

.live2d-mode-seg {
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

.live2d-status-hint {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 3px 9px;
  border-radius: 999px;
  background: rgba(252, 252, 250, 0.78);
  border: 1px solid rgba(36, 91, 99, 0.12);
  color: #535f6a;
  font-size: 10.5px;
  font-weight: 500;
  pointer-events: none;

  .hint-dot {
    width: 6px;
    height: 6px;
    border-radius: 50%;
    background: #c85878;
    transition: transform 0.2s ease, background-color 0.2s ease;

    &.speaking {
      background: #2e8b6a;
      transform: scale(1.25);
    }
  }
}

.live2d-fade-enter-active,
.live2d-fade-leave-active {
  transition: opacity 0.32s ease;
}

.live2d-fade-enter-from,
.live2d-fade-leave-to {
  opacity: 0;
}

@keyframes live2d-spin {
  to {
    transform: rotate(360deg);
  }
}
</style>
