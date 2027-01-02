/**
 * 智问学伴 100% 原创自研 2.5D 半写实数字人实时渲染引擎
 * -------------------------------------------------------------
 * - 零外部素材依赖、纯 Canvas 2D 多层物理光影合成（SSS 皮肤次表面散射、发丝各向异性高光、
 *   双层眼神光虹膜、光学镜片反光与投射阴影、景深办公散景与胶片微颗粒）
 * - 独立层级 2.5D 视差骨骼驱动（背景/肩颈/头骨/五官/眼镜/前发丝分层透视偏转）
 * - 60fps 自然生理微动态：光标跟随凝视与微扫视、随机单/双眨眼、倾听点头、
 *   TTS 音节驱动实时口型（闭唇/微张/半开/圆唇/展唇）与下颌/苹果肌联动、呼吸起伏
 */

const REF_W = 1280
const REF_H = 720
const HEAD_CX = 640
const HEAD_CY = 278

// ==================== 通用工具函数 ====================
const clamp = (v, min, max) => (v < min ? min : v > max ? max : v)
const lerp = (a, b, t) => a + (b - a) * t
const smoothstep = (e0, e1, x) => {
  const t = clamp((x - e0) / (e1 - e0), 0, 1)
  return t * t * (3 - 2 * t)
}

function seededRand(seed) {
  let s = seed >>> 0
  return () => {
    s = (s * 1664525 + 1013904223) >>> 0
    return s / 4294967296
  }
}

function hexToRgba(hex, a) {
  const clean = hex.replace('#', '')
  const n = parseInt(clean, 16)
  const r = (n >> 16) & 255
  const g = (n >> 8) & 255
  const b = n & 255
  return `rgba(${r},${g},${b},${a})`
}

// 预生成可平铺的极细电影胶片颗粒纹理（仅启动时创建一次，零每帧开销）
let _grainCanvas = null
function getFilmGrainCanvas() {
  if (_grainCanvas) return _grainCanvas
  const c = document.createElement('canvas')
  c.width = 192
  c.height = 192
  const g = c.getContext('2d')
  const img = g.createImageData(c.width, c.height)
  const rand = seededRand(20261225)
  for (let i = 0; i < img.data.length; i += 4) {
    const v = Math.floor(110 + (rand() - 0.5) * 90)
    img.data[i] = v
    img.data[i + 1] = v
    img.data[i + 2] = v
    img.data[i + 3] = Math.floor(rand() * 14)
  }
  g.putImageData(img, 0, 0)
  _grainCanvas = c
  return c
}

// ==================== 4 位原创考官完整生物与美学档案 ====================
const DIGITAL_HUMAN_CONFIGS = {
  p7_architect: {
    key: 'p7_architect',
    seed: 1011,
    gender: 'male',
    age: 36,
    headW: 118,
    headH: 152,
    jawWidth: 0.80,
    chinRound: 0.62,
    neckW: 62,
    shoulderW: 292,
    shoulderDrop: 24,
    eyeY: -8,
    eyeSpacing: 52,
    eyeW: 18.5,
    eyeH: 9.2,
    eyeTilt: -0.05,
    browY: -31,
    browThickness: 6.4,
    browArch: 0.24,
    noseLen: 66,
    noseW: 20,
    mouthY: 96,
    mouthW: 39,
    lipTopH: 6.2,
    lipBotH: 9.2,
    skin: {
      lit: '#F0D2BA',
      mid: '#DFB699',
      shade: '#B98C70',
      deep: '#8E624A',
      blush: '#D88F7A',
      ear: '#D7A387',
      underEye: '#A67A63',
      lipTop: '#B57769',
      lipBot: '#C88778',
      stubble: 'rgba(62,56,54,0.09)'
    },
    iris: { outer: '#241B16', inner: '#4A382C', rim: '#16110E' },
    hair: {
      style: 'architect',
      base: '#1E1F22',
      mid: '#2E3136',
      deep: '#111215',
      sheen: '#6B727E',
      silver: 0.08
    },
    glasses: { type: 'halfRim', frame: '#4C545E', rim: '#8C96A2', width: 47, height: 27, bridge: 15, lensTint: 'rgba(205,228,236,0.10)' },
    outfit: { type: 'sweater_shirt', primary: '#3A434C', shadow: '#22282F', rim: '#7E8D9B', shirt: '#ECEBE6', shirtShade: '#CBC8BE' },
    bg: { type: 'hangzhou_glass', keyLightX: -0.7, keyLightColor: '#FFF5E8', rimColor: '#9DC4CC' },
    nodSpeed: 0.85,
    cadence: 0.92,
    baseSmile: 0.08
  },

  bytedance_tech: {
    key: 'bytedance_tech',
    seed: 2029,
    gender: 'male',
    age: 29,
    headW: 112,
    headH: 150,
    jawWidth: 0.72,
    chinRound: 0.56,
    neckW: 54,
    shoulderW: 266,
    shoulderDrop: 20,
    eyeY: -6,
    eyeSpacing: 49,
    eyeW: 18.8,
    eyeH: 9.8,
    eyeTilt: -0.07,
    browY: -30,
    browThickness: 5.8,
    browArch: 0.30,
    noseLen: 64,
    noseW: 18,
    mouthY: 94,
    mouthW: 37,
    lipTopH: 6.0,
    lipBotH: 9.0,
    skin: {
      lit: '#F6DAC3',
      mid: '#E6BF9F',
      shade: '#C39474',
      deep: '#966A50',
      blush: '#DF9580',
      ear: '#E0AB8C',
      underEye: '#AC8169',
      lipTop: '#C17E71',
      lipBot: '#D59183',
      stubble: 'rgba(65,58,56,0.03)'
    },
    iris: { outer: '#221B16', inner: '#564133', rim: '#15100D' },
    hair: {
      style: 'tech_textured',
      base: '#1B1C1F',
      mid: '#31343A',
      deep: '#101114',
      sheen: '#7C8594',
      silver: 0.0
    },
    glasses: { type: 'geometric', frame: '#23262A', rim: '#525962', width: 46, height: 31, bridge: 14, lensTint: 'rgba(195,228,232,0.09)' },
    outfit: { type: 'overshirt_tee', primary: '#2D4D54', shadow: '#1B3136', rim: '#7BA9B2', shirt: '#EDEBE4', shirtShade: '#CFCBC0' },
    bg: { type: 'beijing_wood', keyLightX: -0.65, keyLightColor: '#FFF7EC', rimColor: '#90BAC2' },
    nodSpeed: 1.15,
    cadence: 1.12,
    baseSmile: 0.22
  },

  gentle_hr: {
    key: 'gentle_hr',
    seed: 3033,
    gender: 'female',
    age: 32,
    headW: 106,
    headH: 144,
    jawWidth: 0.66,
    chinRound: 0.72,
    neckW: 44,
    shoulderW: 236,
    shoulderDrop: 26,
    eyeY: -4,
    eyeSpacing: 48,
    eyeW: 19.6,
    eyeH: 10.6,
    eyeTilt: -0.04,
    browY: -28,
    browThickness: 4.1,
    browArch: 0.36,
    noseLen: 59,
    noseW: 15.5,
    mouthY: 90,
    mouthW: 36,
    lipTopH: 6.4,
    lipBotH: 9.6,
    skin: {
      lit: '#FCE6D7',
      mid: '#F0CCB5',
      shade: '#D1A289',
      deep: '#A5755F',
      blush: '#E89588',
      ear: '#E7B59C',
      underEye: '#BA8B77',
      lipTop: '#C96D68',
      lipBot: '#DA817B',
      stubble: null
    },
    iris: { outer: '#2B1F19', inner: '#6D4C38', rim: '#19110D' },
    hair: {
      style: 'hr_lob',
      base: '#2D211D',
      mid: '#4B372E',
      deep: '#1A120F',
      sheen: '#9B7B69',
      silver: 0.0
    },
    glasses: null,
    earrings: 'pearl_gold',
    necklace: true,
    outfit: { type: 'ivory_blazer', primary: '#E5DBD0', shadow: '#C4B5A4', rim: '#FFF8F0', shirt: '#FAF6F0', shirtShade: '#DCD2C5' },
    bg: { type: 'shanghai_lounge', keyLightX: 0.68, keyLightColor: '#FFF4E2', rimColor: '#F5DFC2' },
    nodSpeed: 0.96,
    cadence: 0.95,
    baseSmile: 0.42
  },

  standard: {
    key: 'standard',
    seed: 4045,
    gender: 'male',
    age: 46,
    headW: 122,
    headH: 154,
    jawWidth: 0.84,
    chinRound: 0.56,
    neckW: 66,
    shoulderW: 308,
    shoulderDrop: 24,
    eyeY: -8,
    eyeSpacing: 53,
    eyeW: 18.0,
    eyeH: 8.8,
    eyeTilt: 0.01,
    browY: -31,
    browThickness: 6.2,
    browArch: 0.20,
    noseLen: 68,
    noseW: 21.5,
    mouthY: 97,
    mouthW: 41,
    lipTopH: 5.8,
    lipBotH: 8.8,
    skin: {
      lit: '#EBCAB0',
      mid: '#D8AF92',
      shade: '#B18468',
      deep: '#855A42',
      blush: '#CF8A74',
      ear: '#CF9B7E',
      underEye: '#9E745E',
      lipTop: '#AD7062',
      lipBot: '#C08072',
      stubble: 'rgba(85,80,78,0.06)'
    },
    iris: { outer: '#211A15', inner: '#4A392E', rim: '#120D0A' },
    hair: {
      style: 'vp_silver',
      base: '#25262A',
      mid: '#3D4046',
      deep: '#151618',
      sheen: '#9DA4B0',
      silver: 0.34
    },
    glasses: { type: 'tortoise', frame: '#3B2820', rim: '#8C7462', width: 48, height: 29, bridge: 15, lensTint: 'rgba(220,224,218,0.09)' },
    outfit: { type: 'navy_suit', primary: '#1F2C40', shadow: '#111824', rim: '#6D85A8', shirt: '#DCE6F2', shirtShade: '#B2C3D8' },
    bg: { type: 'hq_boardroom', keyLightX: -0.62, keyLightColor: '#F9EFE2', rimColor: '#9BB0C9' },
    nodSpeed: 0.72,
    cadence: 0.86,
    baseSmile: 0.05
  }
}

// ==================== 1. 4 大专属建筑感虚化办公背景（离线缓存） ====================
function paintOfficeBackground(cfg) {
  const c = document.createElement('canvas')
  c.width = REF_W + 64
  c.height = REF_H + 40
  const ctx = c.getContext('2d')
  const W = c.width
  const H = c.height
  const rand = seededRand(cfg.seed * 17)

  const addBokeh = (x, y, r, color, alpha) => {
    const g = ctx.createRadialGradient(x, y, r * 0.1, x, y, r)
    g.addColorStop(0, hexToRgba(color, alpha))
    g.addColorStop(0.75, hexToRgba(color, alpha * 0.45))
    g.addColorStop(1, hexToRgba(color, 0))
    ctx.fillStyle = g
    ctx.beginPath()
    ctx.arc(x, y, r, 0, Math.PI * 2)
    ctx.fill()
  }

  if (cfg.bg.type === 'hangzhou_glass') {
    // 杭州 · 架构评审室 B3：柔雾玻璃、淡墨白板拓扑虚影、浅橡木书架、暖窗侧光
    const base = ctx.createLinearGradient(0, 0, W, H)
    base.addColorStop(0, '#DCE4E5')
    base.addColorStop(0.45, '#E7E9E6')
    base.addColorStop(1, '#CFD6D6')
    ctx.fillStyle = base
    ctx.fillRect(0, 0, W, H)

    // 左侧明亮落地窗光束
    const win = ctx.createLinearGradient(0, 0, 420, 0)
    win.addColorStop(0, 'rgba(255,252,245,0.92)')
    win.addColorStop(0.65, 'rgba(244,249,248,0.42)')
    win.addColorStop(1, 'rgba(244,249,248,0)')
    ctx.fillStyle = win
    ctx.fillRect(0, 0, 440, H)

    // 玻璃窗竖框虚影
    ctx.fillStyle = 'rgba(130,145,150,0.22)'
    ctx.fillRect(148, 0, 18, H)
    ctx.fillRect(320, 0, 14, H)

    // 远景虚化玻璃白板 + 极淡系统架构连线轮廓
    ctx.save()
    ctx.fillStyle = 'rgba(252,253,251,0.52)'
    ctx.fillRect(430, 80, 500, 320)
    ctx.strokeStyle = 'rgba(130,152,158,0.20)'
    ctx.lineWidth = 4
    ctx.strokeRect(430, 80, 500, 320)
    ctx.filter = 'blur(3px)'
    ctx.strokeStyle = 'rgba(65,112,120,0.22)'
    ctx.lineWidth = 3
    for (let i = 0; i < 4; i++) {
      ctx.strokeRect(475 + i * 104, 140 + (i % 2) * 35, 72, 42)
    }
    ctx.beginPath()
    ctx.moveTo(547, 161); ctx.lineTo(579, 196)
    ctx.moveTo(651, 196); ctx.lineTo(683, 161)
    ctx.moveTo(755, 161); ctx.lineTo(787, 196)
    ctx.stroke()
    ctx.restore()

    // 右侧浅橡木书架虚影
    ctx.save()
    ctx.filter = 'blur(5px)'
    ctx.fillStyle = 'rgba(176,154,128,0.34)'
    ctx.fillRect(985, 65, 320, 520)
    for (let row = 0; row < 4; row++) {
      const sy = 155 + row * 115
      ctx.fillStyle = 'rgba(128,108,86,0.38)'
      ctx.fillRect(985, sy, 320, 14)
      for (let b = 0; b < 7; b++) {
        ctx.fillStyle = ['rgba(47,89,96,0.30)', 'rgba(145,152,156,0.35)', 'rgba(186,162,130,0.38)'][b % 3]
        const bw = 20 + Math.floor(rand() * 14)
        const bh = 46 + Math.floor(rand() * 34)
        ctx.fillRect(1002 + b * 40, sy - bh, bw, bh)
      }
    }
    // 虚化室内绿植
    for (let i = 0; i < 8; i++) {
      addBokeh(1040 + rand() * 130, 390 + rand() * 120, 46 + rand() * 24, '#5E8A6E', 0.28)
    }
    ctx.restore()

    addBokeh(190, 210, 240, '#FFFFFF', 0.45)
    addBokeh(1080, 150, 170, '#FFF1D9', 0.28)
  } else if (cfg.bg.type === 'beijing_wood') {
    // 北京 · 研发静音舱：温润声学胡桃木格栅 + 冷白玻璃光 + 极简氛围暖灯
    const base = ctx.createLinearGradient(0, 0, W, H)
    base.addColorStop(0, '#CBD4D6')
    base.addColorStop(0.38, '#DEDCD6')
    base.addColorStop(1, '#AEB6B8')
    ctx.fillStyle = base
    ctx.fillRect(0, 0, W, H)

    // 声学木格栅（大光圈虚化）
    ctx.save()
    ctx.filter = 'blur(4px)'
    ctx.fillStyle = '#333A3E'
    ctx.fillRect(880, 0, 465, H)
    for (let x = 892; x < W; x += 34) {
      const slat = ctx.createLinearGradient(x, 0, x + 20, 0)
      slat.addColorStop(0, '#967252')
      slat.addColorStop(0.5, '#BA916C')
      slat.addColorStop(1, '#6E5038')
      ctx.fillStyle = slat
      ctx.fillRect(x, 0, 19, H)
    }
    // 左侧科技静音舱玻璃与极简柔光灯条
    ctx.fillStyle = 'rgba(240,247,248,0.62)'
    ctx.fillRect(30, 40, 340, 560)
    ctx.fillStyle = 'rgba(130,175,184,0.18)'
    ctx.fillRect(210, 40, 12, 560)
    ctx.fillStyle = 'rgba(42,58,64,0.34)'
    ctx.fillRect(360, 290, 240, 180) // 远景模糊显示器边缘
    ctx.restore()

    addBokeh(140, 180, 260, '#FFFFFF', 0.48)
    addBokeh(1090, 260, 130, '#FFD8A6', 0.36)
    addBokeh(1150, 430, 95, '#FFE8C8', 0.28)
    addBokeh(440, 150, 140, '#A6D0D6', 0.24)
  } else if (cfg.bg.type === 'shanghai_lounge') {
    // 上海 · 人才发展中心：白纱帘晨光 + 暖橡木书柜 + 尤加利花瓶柔焦散景
    const base = ctx.createLinearGradient(0, 0, W, H)
    base.addColorStop(0, '#EFE6DA')
    base.addColorStop(0.55, '#F5EFE6')
    base.addColorStop(1, '#DFD3C3')
    ctx.fillStyle = base
    ctx.fillRect(0, 0, W, H)

    // 右侧白纱落地窗褶皱光影
    ctx.save()
    ctx.filter = 'blur(6px)'
    for (let x = 860; x < W; x += 48) {
      const dr = ctx.createLinearGradient(x, 0, x + 48, 0)
      dr.addColorStop(0, 'rgba(255,250,242,0.88)')
      dr.addColorStop(0.5, 'rgba(232,218,200,0.48)')
      dr.addColorStop(1, 'rgba(255,250,242,0.82)')
      ctx.fillStyle = dr
      ctx.fillRect(x, 0, 48, H)
    }
    // 左侧浅木开放置物架与暖白陶器
    ctx.fillStyle = 'rgba(182,155,126,0.28)'
    ctx.fillRect(40, 140, 310, 490)
    ctx.fillStyle = 'rgba(155,128,98,0.34)'
    ctx.fillRect(40, 265, 310, 14)
    ctx.fillRect(40, 425, 310, 14)
    // 陶瓷花瓶 + 尤加利叶散景
    ctx.fillStyle = 'rgba(246,242,235,0.72)'
    ctx.beginPath()
    ctx.ellipse(215, 390, 26, 36, 0, 0, Math.PI * 2)
    ctx.fill()
    for (let i = 0; i < 10; i++) {
      addBokeh(175 + rand() * 88, 290 + rand() * 78, 30 + rand() * 18, '#7A9A84', 0.30)
    }
    ctx.restore()

    addBokeh(1090, 190, 280, '#FFF8EB', 0.62)
    addBokeh(980, 340, 150, '#FFE7C2', 0.32)
    addBokeh(260, 170, 180, '#FFF1DF', 0.38)
  } else {
    // 总部 · 终面评审厅：沉稳胡桃木声学护墙板 + 高空落地窗天际线虚影
    const base = ctx.createLinearGradient(0, 0, W, H)
    base.addColorStop(0, '#C6CED6')
    base.addColorStop(0.42, '#D7DCE0')
    base.addColorStop(1, '#58483B')
    ctx.fillStyle = base
    ctx.fillRect(0, 0, W, H)

    ctx.save()
    ctx.filter = 'blur(5px)'
    // 落地窗城市远景轮廓
    ctx.fillStyle = 'rgba(232,239,245,0.68)'
    ctx.fillRect(0, 0, 560, H)
    ctx.fillStyle = 'rgba(145,160,174,0.30)'
    ctx.fillRect(40, 250, 75, 420)
    ctx.fillRect(140, 190, 92, 480)
    ctx.fillRect(265, 290, 68, 380)
    ctx.fillRect(360, 210, 88, 460)
    ctx.fillStyle = 'rgba(80,92,104,0.28)'
    ctx.fillRect(210, 0, 18, H)
    ctx.fillRect(480, 0, 20, H)

    // 右侧胡桃木董事会护墙板
    const wal = ctx.createLinearGradient(760, 0, W, 0)
    wal.addColorStop(0, '#4E3B2E')
    wal.addColorStop(0.5, '#664E3D')
    wal.addColorStop(1, '#3D2E24')
    ctx.fillStyle = wal
    ctx.fillRect(790, 0, W - 790, H)
    ctx.strokeStyle = 'rgba(30,20,14,0.42)'
    ctx.lineWidth = 4
    for (let x = 860; x < W; x += 95) {
      ctx.beginPath(); ctx.moveTo(x, 0); ctx.lineTo(x, H); ctx.stroke()
    }
    ctx.restore()

    addBokeh(180, 200, 250, '#FFFFFF', 0.44)
    addBokeh(1040, 220, 170, '#D9A76A', 0.24)
    addBokeh(1120, 390, 120, '#F0CE9B', 0.20)
  }

  // 全局光学压暗边缘暗角（让视觉自然聚焦于考官双眸）
  const vig = ctx.createRadialGradient(W * 0.5, H * 0.42, 220, W * 0.5, H * 0.48, W * 0.65)
  vig.addColorStop(0, 'rgba(0,0,0,0)')
  vig.addColorStop(1, 'rgba(18,24,30,0.34)')
  ctx.fillStyle = vig
  ctx.fillRect(0, 0, W, H)

  // 底部柔暗过渡带，保护左下字幕与右下小窗对比度
  const btm = ctx.createLinearGradient(0, H * 0.62, 0, H)
  btm.addColorStop(0, 'rgba(16,22,28,0)')
  btm.addColorStop(1, 'rgba(16,22,28,0.28)')
  ctx.fillStyle = btm
  ctx.fillRect(0, H * 0.62, W, H * 0.38)

  return c
}

// ==================== 2. 高精度解剖学各部件绘制 ====================

function drawEar(ctx, x, y, side, cfg, lightX) {
  ctx.save()
  ctx.translate(x, y)
  const scaleX = side === 'left' ? -1 : 1
  ctx.scale(scaleX, 1)

  const g = ctx.createRadialGradient(4, -4, 2, 6, 6, 28)
  g.addColorStop(0, cfg.skin.lit)
  g.addColorStop(0.55, cfg.skin.ear)
  g.addColorStop(1, cfg.skin.shade)

  ctx.fillStyle = g
  ctx.beginPath()
  ctx.moveTo(-4, -22)
  ctx.bezierCurveTo(14, -28, 22, -6, 17, 16)
  ctx.bezierCurveTo(13, 30, 1, 34, -4, 24)
  ctx.closePath()
  ctx.fill()

  // 内耳廓软阴影
  ctx.fillStyle = hexToRgba(cfg.skin.deep, 0.36)
  ctx.beginPath()
  ctx.ellipse(6, 2, 6, 14, 0.14, 0, Math.PI * 2)
  ctx.fill()
  ctx.fillStyle = hexToRgba(cfg.skin.lit, 0.42)
  ctx.beginPath()
  ctx.ellipse(2, 3, 3.2, 8.5, 0.15, 0, Math.PI * 2)
  ctx.fill()

  // 珍珠金钉耳饰（苏婉清专属）
  if (cfg.earrings === 'pearl_gold') {
    const eg = ctx.createRadialGradient(3, 24, 1, 5, 26, 6.5)
    eg.addColorStop(0, '#FFFFFF')
    eg.addColorStop(0.55, '#F3E7D3')
    eg.addColorStop(1, '#BFA486')
    ctx.fillStyle = eg
    ctx.beginPath()
    ctx.arc(5, 26, 5.2, 0, Math.PI * 2)
    ctx.fill()
    ctx.fillStyle = 'rgba(255,255,255,0.9)'
    ctx.beginPath()
    ctx.arc(3.3, 24.2, 1.8, 0, Math.PI * 2)
    ctx.fill()
  }

  ctx.restore()
}

function drawFaceContour(ctx, cfg, jawDrop) {
  const w = cfg.headW
  const h = cfg.headH + jawDrop * 0.52
  const jw = w * cfg.jawWidth
  const chinY = h - 4

  ctx.beginPath()
  ctx.moveTo(0, -h * 0.96)
  // 太阳穴 → 颧骨 → 下颌 → 下巴
  ctx.bezierCurveTo(w * 0.66, -h * 0.95, w * 1.03, -h * 0.56, w * 0.99, -h * 0.08)
  ctx.bezierCurveTo(w * 0.98, h * 0.28, jw * 1.12, h * 0.66, jw * 0.56, h * 0.86)
  ctx.bezierCurveTo(jw * 0.26, chinY, -jw * 0.26, chinY, -jw * 0.56, h * 0.86)
  ctx.bezierCurveTo(-jw * 1.12, h * 0.66, -w * 0.98, h * 0.28, -w * 0.99, -h * 0.08)
  ctx.bezierCurveTo(-w * 1.03, -h * 0.56, -w * 0.66, -h * 0.95, 0, -h * 0.96)
  ctx.closePath()
}

function drawShouldersAndOutfit(ctx, cfg, breathY, headTurnX) {
  ctx.save()
  ctx.translate(headTurnX * 6, breathY * 1.1)
  const sw = cfg.shoulderW
  const baseY = 186

  // 颈部基础形体
  const nw = cfg.neckW
  const neckG = ctx.createLinearGradient(-nw, 0, nw, 0)
  neckG.addColorStop(0, cfg.skin.shade)
  neckG.addColorStop(0.28, cfg.skin.mid)
  neckG.addColorStop(0.55, cfg.skin.lit)
  neckG.addColorStop(0.84, cfg.skin.mid)
  neckG.addColorStop(1, cfg.skin.shade)

  ctx.fillStyle = neckG
  ctx.beginPath()
  ctx.moveTo(-nw * 0.94, 88)
  ctx.lineTo(nw * 0.94, 88)
  ctx.quadraticCurveTo(nw * 1.04, 178, nw * 1.38, 224)
  ctx.lineTo(-nw * 1.38, 224)
  ctx.quadraticCurveTo(-nw * 1.04, 178, -nw * 0.94, 88)
  ctx.closePath()
  ctx.fill()

  // 胸锁乳突肌柔影（极关键的写实颈部体积感）
  ctx.strokeStyle = hexToRgba(cfg.skin.deep, 0.17)
  ctx.lineWidth = 7
  ctx.lineCap = 'round'
  ctx.beginPath()
  ctx.moveTo(-nw * 0.72, 134); ctx.quadraticCurveTo(-nw * 0.42, 180, -nw * 0.18, 212)
  ctx.moveTo(nw * 0.72, 134); ctx.quadraticCurveTo(nw * 0.42, 180, nw * 0.18, 212)
  ctx.stroke()

  // 锁骨微光高光
  ctx.strokeStyle = hexToRgba(cfg.skin.lit, 0.48)
  ctx.lineWidth = 3.5
  ctx.beginPath()
  ctx.moveTo(-nw * 1.25, 208); ctx.quadraticCurveTo(-nw * 0.55, 201, -18, 212)
  ctx.moveTo(nw * 1.25, 208); ctx.quadraticCurveTo(nw * 0.55, 201, 18, 212)
  ctx.stroke()

  // 下颌投射到颈部的柔和环境遮蔽阴影（AO）
  const chinSh = ctx.createRadialGradient(headTurnX * 12, 118, 12, headTurnX * 10, 146, nw * 1.55)
  chinSh.addColorStop(0, hexToRgba(cfg.skin.deep, 0.52))
  chinSh.addColorStop(0.55, hexToRgba(cfg.skin.deep, 0.22))
  chinSh.addColorStop(1, 'rgba(0,0,0,0)')
  ctx.fillStyle = chinSh
  ctx.beginPath()
  ctx.ellipse(headTurnX * 8, 134, nw * 1.45, 58, 0, 0, Math.PI * 2)
  ctx.fill()

  // 极细玫瑰金锁骨链（苏婉清）
  if (cfg.necklace) {
    ctx.strokeStyle = '#C9A27A'
    ctx.lineWidth = 1.6
    ctx.beginPath()
    ctx.moveTo(-nw * 0.88, 174)
    ctx.quadraticCurveTo(0, 216, nw * 0.88, 174)
    ctx.stroke()
    ctx.fillStyle = '#F7DFC4'
    ctx.beginPath()
    ctx.arc(0, 198, 2.8, 0, Math.PI * 2)
    ctx.fill()
  }

  // 主体服装剪影
  const bodyPath = () => {
    ctx.beginPath()
    ctx.moveTo(-nw * 1.05, 172)
    ctx.bezierCurveTo(-nw * 1.65, 188, -sw * 0.82, baseY + cfg.shoulderDrop, -sw, baseY + 128)
    ctx.lineTo(-sw - 18, 490)
    ctx.lineTo(sw + 18, 490)
    ctx.lineTo(sw, baseY + 128)
    ctx.bezierCurveTo(sw * 0.82, baseY + cfg.shoulderDrop, nw * 1.65, 188, nw * 1.05, 172)
    ctx.closePath()
  }

  // 内搭衬衫 / 针织衫 V 区
  const shG = ctx.createLinearGradient(0, 165, 0, 440)
  shG.addColorStop(0, cfg.outfit.shirt)
  shG.addColorStop(1, cfg.outfit.shirtShade)
  ctx.fillStyle = shG
  ctx.beginPath()
  ctx.moveTo(-nw * 1.15, 166)
  ctx.lineTo(nw * 1.15, 166)
  ctx.lineTo(135, 480)
  ctx.lineTo(-135, 480)
  ctx.closePath()
  ctx.fill()

  // 外套主体体积渐变
  const suitG = ctx.createLinearGradient(-sw, 180, sw, 470)
  suitG.addColorStop(0, cfg.outfit.primary)
  suitG.addColorStop(0.5, cfg.outfit.primary)
  suitG.addColorStop(1, cfg.outfit.shadow)

  bodyPath()
  ctx.fillStyle = suitG
  ctx.fill()

  // 裁剪开领口露出内搭
  ctx.globalCompositeOperation = 'source-over'
  const o = cfg.outfit.type

  if (o === 'sweater_shirt') {
    // 陈明远：炭灰羊毛圆领衫叠穿挺括白衬衫翻领
    ctx.fillStyle = shG
    ctx.beginPath()
    ctx.moveTo(-64, 176)
    ctx.quadraticCurveTo(0, 238, 64, 176)
    ctx.lineTo(74, 210)
    ctx.lineTo(0, 268)
    ctx.lineTo(-74, 210)
    ctx.closePath()
    ctx.fill()

    // 衬衫尖领
    ctx.fillStyle = cfg.outfit.shirt
    ctx.beginPath()
    ctx.moveTo(-62, 170); ctx.lineTo(-16, 212); ctx.lineTo(-42, 232); ctx.lineTo(-76, 184); ctx.closePath()
    ctx.moveTo(62, 170); ctx.lineTo(16, 212); ctx.lineTo(42, 232); ctx.lineTo(76, 184); ctx.closePath()
    ctx.fill()

    // 圆领罗纹针织边
    ctx.strokeStyle = cfg.outfit.shadow
    ctx.lineWidth = 10
    ctx.beginPath()
    ctx.moveTo(-80, 176)
    ctx.quadraticCurveTo(0, 250, 80, 176)
    ctx.stroke()
    ctx.strokeStyle = hexToRgba(cfg.outfit.rim, 0.25)
    ctx.lineWidth = 2
    ctx.beginPath()
    ctx.moveTo(-78, 172)
    ctx.quadraticCurveTo(0, 244, 78, 172)
    ctx.stroke()
  } else if (o === 'overshirt_tee') {
    // 林致远：深青灰工装衬衫敞开叠穿米白圆领 Tee
    ctx.fillStyle = shG
    ctx.beginPath()
    ctx.moveTo(-58, 184)
    ctx.quadraticCurveTo(0, 246, 58, 184)
    ctx.lineTo(66, 480)
    ctx.lineTo(-66, 480)
    ctx.closePath()
    ctx.fill()

    // 圆领领边
    ctx.strokeStyle = cfg.outfit.shirtShade
    ctx.lineWidth = 6
    ctx.beginPath()
    ctx.moveTo(-58, 198)
    ctx.quadraticCurveTo(0, 240, 58, 198)
    ctx.stroke()

    // 工装衬衫立翻领
    ctx.fillStyle = cfg.outfit.shadow
    ctx.beginPath()
    ctx.moveTo(-66, 174); ctx.lineTo(-52, 248); ctx.lineTo(-98, 224); ctx.lineTo(-90, 178); ctx.closePath()
    ctx.moveTo(66, 174); ctx.lineTo(52, 248); ctx.lineTo(98, 224); ctx.lineTo(90, 178); ctx.closePath()
    ctx.fill()
    // 门襟明线
    ctx.strokeStyle = hexToRgba(cfg.outfit.rim, 0.3)
    ctx.lineWidth = 1.6
    ctx.beginPath()
    ctx.moveTo(-56, 250); ctx.lineTo(-64, 480)
    ctx.moveTo(56, 250); ctx.lineTo(64, 480)
    ctx.stroke()
  } else if (o === 'ivory_blazer') {
    // 苏婉清：燕麦米白西装外套 + 奶白真丝针织内搭
    ctx.fillStyle = shG
    ctx.beginPath()
    ctx.moveTo(-54, 178)
    ctx.quadraticCurveTo(0, 232, 54, 178)
    ctx.lineTo(66, 480)
    ctx.lineTo(-66, 480)
    ctx.closePath()
    ctx.fill()

    // 西装驳领
    ctx.fillStyle = '#EFE7DD'
    ctx.beginPath()
    ctx.moveTo(-56, 178); ctx.lineTo(-104, 246); ctx.lineTo(-76, 304); ctx.lineTo(-42, 412); ctx.closePath()
    ctx.moveTo(56, 178); ctx.lineTo(104, 246); ctx.lineTo(76, 304); ctx.lineTo(42, 412); ctx.closePath()
    ctx.fill()

    ctx.strokeStyle = hexToRgba(cfg.outfit.shadow, 0.55)
    ctx.lineWidth = 2
    ctx.beginPath()
    ctx.moveTo(-56, 178); ctx.lineTo(-42, 412)
    ctx.moveTo(56, 178); ctx.lineTo(42, 412)
    ctx.stroke()
  } else {
    // 周衡：深藏青无结构西装 + 浅蓝牛津纺衬衫开领
    ctx.fillStyle = shG
    ctx.beginPath()
    ctx.moveTo(-68, 174)
    ctx.quadraticCurveTo(0, 210, 68, 174)
    ctx.lineTo(70, 480)
    ctx.lineTo(-70, 480)
    ctx.closePath()
    ctx.fill()

    // 衬衫开领折翼
    ctx.fillStyle = cfg.outfit.shirt
    ctx.beginPath()
    ctx.moveTo(-62, 168); ctx.lineTo(-14, 236); ctx.lineTo(-44, 266); ctx.lineTo(-78, 190); ctx.closePath()
    ctx.moveTo(62, 168); ctx.lineTo(14, 236); ctx.lineTo(44, 266); ctx.lineTo(78, 190); ctx.closePath()
    ctx.fill()
    // 领扣
    ctx.fillStyle = '#EBF0F5'
    ctx.beginPath()
    ctx.arc(0, 272, 3.2, 0, Math.PI * 2)
    ctx.arc(0, 326, 3.2, 0, Math.PI * 2)
    ctx.fill()

    // 宽版西装平驳领
    ctx.fillStyle = '#26364E'
    ctx.beginPath()
    ctx.moveTo(-70, 176); ctx.lineTo(-124, 250); ctx.lineTo(-86, 316); ctx.lineTo(-46, 430); ctx.closePath()
    ctx.moveTo(70, 176); ctx.lineTo(124, 250); ctx.lineTo(86, 316); ctx.lineTo(46, 430); ctx.closePath()
    ctx.fill()
    // 口袋巾微光
    ctx.fillStyle = 'rgba(232,238,244,0.88)'
    ctx.beginPath()
    ctx.moveTo(116, 344); ctx.lineTo(174, 336); ctx.lineTo(168, 356); ctx.lineTo(118, 360); ctx.closePath()
    ctx.fill()
  }

  // 肩部柔和窗光轮廓光（rim light）
  const rimSide = cfg.bg.keyLightX < 0 ? -1 : 1
  ctx.strokeStyle = hexToRgba(cfg.outfit.rim, 0.42)
  ctx.lineWidth = 4
  ctx.beginPath()
  if (rimSide < 0) {
    ctx.moveTo(-nw * 1.45, 184)
    ctx.bezierCurveTo(-sw * 0.72, baseY + cfg.shoulderDrop, -sw * 0.96, baseY + 100, -sw - 4, baseY + 160)
  } else {
    ctx.moveTo(nw * 1.45, 184)
    ctx.bezierCurveTo(sw * 0.72, baseY + cfg.shoulderDrop, sw * 0.96, baseY + 100, sw + 4, baseY + 160)
  }
  ctx.stroke()

  ctx.restore()
}

function drawBackHair(ctx, cfg, swayX) {
  const s = cfg.hair.style
  ctx.save()
  ctx.translate(swayX * 5, 0)
  const g = ctx.createLinearGradient(0, -180, 0, 210)
  g.addColorStop(0, cfg.hair.mid)
  g.addColorStop(0.45, cfg.hair.base)
  g.addColorStop(1, cfg.hair.deep)
  ctx.fillStyle = g

  if (s === 'hr_lob') {
    // 苏婉清：柔顺偏分及肩锁骨发（后层发幕，随头微晃产生二级惯性）
    ctx.beginPath()
    ctx.moveTo(-124, -40)
    ctx.bezierCurveTo(-136, -158, -58, -196, 6, -196)
    ctx.bezierCurveTo(78, -196, 138, -150, 128, -32)
    ctx.bezierCurveTo(132, 66, 150, 152, 134, 212)
    ctx.quadraticCurveTo(96, 224, 62, 198)
    ctx.lineTo(-64, 198)
    ctx.quadraticCurveTo(-102, 226, -138, 206)
    ctx.bezierCurveTo(-150, 146, -130, 56, -124, -40)
    ctx.closePath()
    ctx.fill()
  } else {
    // 男性后侧发缘轮廓
    const hw = cfg.headW + 10
    ctx.beginPath()
    ctx.moveTo(-hw, -18)
    ctx.bezierCurveTo(-hw - 8, -132, -hw * 0.56, -cfg.headH - 36, 0, -cfg.headH - 38)
    ctx.bezierCurveTo(hw * 0.56, -cfg.headH - 36, hw + 8, -132, hw, -18)
    ctx.quadraticCurveTo(0, -56, -hw, -18)
    ctx.closePath()
    ctx.fill()
  }
  ctx.restore()
}

function drawEye(ctx, side, cx, cy, cfg, gazeX, gazeY, blinkAmt, browOffset) {
  ctx.save()
  ctx.translate(cx, cy)
  const dir = side === 'left' ? 1 : -1
  ctx.rotate(cfg.eyeTilt * dir)

  const ew = cfg.eyeW
  const openH = Math.max(0.8, cfg.eyeH * (1 - blinkAmt * 0.94))

  // 上眼窝柔光凹陷阴影
  const sock = ctx.createRadialGradient(0, -4, 4, 0, -2, ew * 1.45)
  sock.addColorStop(0, hexToRgba(cfg.skin.deep, 0.24))
  sock.addColorStop(1, 'rgba(0,0,0,0)')
  ctx.fillStyle = sock
  ctx.beginPath()
  ctx.ellipse(0, -4, ew * 1.42, ew * 0.95, 0, 0, Math.PI * 2)
  ctx.fill()

  // 双眼皮折痕柔线
  ctx.strokeStyle = hexToRgba(cfg.skin.deep, cfg.gender === 'female' ? 0.42 : 0.34)
  ctx.lineWidth = cfg.gender === 'female' ? 1.5 : 1.7
  ctx.beginPath()
  ctx.moveTo(-ew * 0.85, -openH * 0.9 - 3.5 + blinkAmt * 2.5)
  ctx.quadraticCurveTo(0, -openH - 8.5 + blinkAmt * 3.5, ew * 0.92, -openH * 0.72 - 2.0 + blinkAmt * 2.5)
  ctx.stroke()

  if (blinkAmt < 0.86) {
    // 眼眶裁剪区域（杏仁型自然眼裂）
    const eyeClip = () => {
      ctx.beginPath()
      ctx.moveTo(-ew, 1.2)
      ctx.bezierCurveTo(-ew * 0.45, -openH * 1.25, ew * 0.45, -openH * 1.22, ew, 0.5)
      ctx.bezierCurveTo(ew * 0.46, openH * 0.96, -ew * 0.48, openH * 1.02, -ew, 1.2)
      ctx.closePath()
    }

    ctx.save()
    eyeClip()
    ctx.clip()

    // 巩膜（带边缘柔和球面阴影，绝非死白！）
    const scl = ctx.createRadialGradient(gazeX * 2, gazeY * 1, 2, 0, 0, ew * 1.08)
    scl.addColorStop(0, '#F7F4F1')
    scl.addColorStop(0.75, '#EAE2DC')
    scl.addColorStop(1, '#CBB5AA')
    ctx.fillStyle = scl
    ctx.fillRect(-ew - 4, -openH - 6, ew * 2 + 8, openH * 2 + 12)

    // 泪阜微红柔点
    ctx.fillStyle = 'rgba(205,126,118,0.52)'
    ctx.beginPath()
    ctx.arc(side === 'left' ? ew * 0.82 : -ew * 0.82, 0.8, 3.0, 0, Math.PI * 2)
    ctx.fill()

    // 虹膜与瞳孔（跟随光标平滑移动）
    const ix = gazeX * 5.2
    const iy = gazeY * 2.4 - 0.5
    const ir = cfg.gender === 'female' ? 8.8 : 8.2

    const ig = ctx.createRadialGradient(ix, iy + 1.8, 1.5, ix, iy, ir)
    ig.addColorStop(0, cfg.iris.inner)
    ig.addColorStop(0.68, cfg.iris.outer)
    ig.addColorStop(1, cfg.iris.rim)
    ctx.fillStyle = ig
    ctx.beginPath()
    ctx.arc(ix, iy, ir, 0, Math.PI * 2)
    ctx.fill()

    // 虹膜放射微纹
    ctx.strokeStyle = 'rgba(255,220,185,0.16)'
    ctx.lineWidth = 0.7
    for (let a = 0; a < 12; a++) {
      const ang = (a / 12) * Math.PI * 2
      ctx.beginPath()
      ctx.moveTo(ix + Math.cos(ang) * 3.6, iy + Math.sin(ang) * 3.6)
      ctx.lineTo(ix + Math.cos(ang) * (ir - 0.6), iy + Math.sin(ang) * (ir - 0.6))
      ctx.stroke()
    }

    // 瞳孔
    ctx.fillStyle = '#0D0A09'
    ctx.beginPath()
    ctx.arc(ix, iy, ir * 0.44, 0, Math.PI * 2)
    ctx.fill()

    // 上眼睑投射在眼球上的柔和阴影（瞬间提升 3D 眼球深度！）
    const lidSh = ctx.createLinearGradient(0, -openH * 1.1, 0, -openH * 0.1)
    lidSh.addColorStop(0, 'rgba(38,24,18,0.44)')
    lidSh.addColorStop(1, 'rgba(38,24,18,0)')
    ctx.fillStyle = lidSh
    ctx.fillRect(-ew - 2, -openH * 1.2, ew * 2 + 4, openH * 1.1)

    // 双层演播室眼神光（灵魂所在！）
    ctx.fillStyle = 'rgba(255,253,248,0.92)'
    ctx.beginPath()
    ctx.ellipse(ix - 3.1, iy - 3.2, 2.3, 1.7, -0.35, 0, Math.PI * 2)
    ctx.fill()
    ctx.fillStyle = 'rgba(255,252,245,0.58)'
    ctx.beginPath()
    ctx.arc(ix + 2.8, iy + 2.6, 1.15, 0, Math.PI * 2)
    ctx.fill()

    ctx.restore()
  } else {
    // 闭眼柔和睫毛弧线
    ctx.strokeStyle = cfg.hair.deep
    ctx.lineWidth = cfg.gender === 'female' ? 2.4 : 2.0
    ctx.lineCap = 'round'
    ctx.beginPath()
    ctx.moveTo(-ew, 1.2)
    ctx.quadraticCurveTo(0, 4.2, ew, 0.8)
    ctx.stroke()
  }

  // 上眼睑睫毛根部柔影线
  if (blinkAmt < 0.86) {
    ctx.strokeStyle = cfg.hair.deep
    ctx.lineWidth = cfg.gender === 'female' ? 2.9 : 2.2
    ctx.lineCap = 'round'
    ctx.beginPath()
    ctx.moveTo(-ew, 1.0)
    ctx.bezierCurveTo(-ew * 0.45, -openH * 1.22, ew * 0.45, -openH * 1.2, ew, 0.5)
    ctx.stroke()

    // 下睑极淡卧蚕柔影与高光
    ctx.strokeStyle = hexToRgba(cfg.skin.underEye, cfg.gender === 'female' ? 0.28 : 0.22)
    ctx.lineWidth = 1.4
    ctx.beginPath()
    ctx.moveTo(-ew * 0.72, openH * 0.9 + 2.6)
    ctx.quadraticCurveTo(0, openH * 1.05 + 4.4, ew * 0.72, openH * 0.86 + 2.2)
    ctx.stroke()
  }

  ctx.restore()

  // 眉毛（随情绪自然升降微动）
  ctx.save()
  ctx.translate(cx, cy + cfg.browY + browOffset)
  const bDir = side === 'left' ? -1 : 1
  ctx.scale(bDir, 1)
  ctx.fillStyle = hexToRgba(cfg.hair.base, 0.86)
  const bt = cfg.browThickness
  const ba = cfg.browArch * 18
  ctx.beginPath()
  ctx.moveTo(-24, 3 - ba * 0.2)
  ctx.bezierCurveTo(-8, -bt * 0.7 - ba * 0.45, 10, -bt * 0.85 - ba, 28, 3.2 - ba * 0.15)
  ctx.bezierCurveTo(10, bt * 0.15 - ba * 0.55, -8, bt * 0.35 - ba * 0.1, -24, 5.2)
  ctx.closePath()
  ctx.fill()
  ctx.restore()
}

function drawNose(ctx, cfg) {
  const nl = cfg.noseLen
  const nw = cfg.noseW
  ctx.save()

  // 鼻梁左侧柔和侧影（定义 3D 鼻子体积，绝不画硬黑线！）
  const sideSh = ctx.createLinearGradient(-nw * 1.25, 10, 6, 10)
  sideSh.addColorStop(0, hexToRgba(cfg.skin.shade, 0.34))
  sideSh.addColorStop(0.65, hexToRgba(cfg.skin.shade, 0.08))
  sideSh.addColorStop(1, 'rgba(0,0,0,0)')
  ctx.fillStyle = sideSh
  ctx.beginPath()
  ctx.moveTo(-nw * 0.38, -14)
  ctx.bezierCurveTo(-nw * 0.56, nl * 0.45, -nw * 1.15, nl * 0.82, -nw * 0.92, nl)
  ctx.lineTo(2, nl)
  ctx.lineTo(2, -14)
  ctx.closePath()
  ctx.fill()

  // 鼻梁纵向高光带
  const hi = ctx.createLinearGradient(-5, -8, 9, nl * 0.85)
  hi.addColorStop(0, 'rgba(255,248,240,0.0)')
  hi.addColorStop(0.45, 'rgba(255,248,240,0.34)')
  hi.addColorStop(1, 'rgba(255,248,240,0.52)')
  ctx.fillStyle = hi
  ctx.beginPath()
  ctx.ellipse(2, nl * 0.36, 4.2, nl * 0.46, 0.03, 0, Math.PI * 2)
  ctx.fill()

  // 鼻尖柔和下阴影（ambient occlusion）
  const tipSh = ctx.createRadialGradient(0, nl + 2, 3, 0, nl + 4, nw * 1.25)
  tipSh.addColorStop(0, hexToRgba(cfg.skin.deep, 0.42))
  tipSh.addColorStop(0.6, hexToRgba(cfg.skin.shade, 0.22))
  tipSh.addColorStop(1, 'rgba(0,0,0,0)')
  ctx.fillStyle = tipSh
  ctx.beginPath()
  ctx.ellipse(0, nl + 3, nw * 1.22, 10, 0, 0, Math.PI * 2)
  ctx.fill()

  // 鼻尖柔圆高光珠
  ctx.fillStyle = 'rgba(255,247,238,0.48)'
  ctx.beginPath()
  ctx.ellipse(1.5, nl - 6, nw * 0.36, 5.2, 0, 0, Math.PI * 2)
  ctx.fill()

  // 极柔和鼻孔阴影
  ctx.fillStyle = hexToRgba(cfg.skin.deep, 0.62)
  ctx.beginPath()
  ctx.ellipse(-nw * 0.48, nl - 1, 4.2, 2.3, 0.22, 0, Math.PI * 2)
  ctx.ellipse(nw * 0.48, nl - 1, 4.2, 2.3, -0.22, 0, Math.PI * 2)
  ctx.fill()

  // 人中浅凹阴影
  ctx.fillStyle = hexToRgba(cfg.skin.shade, 0.20)
  ctx.beginPath()
  ctx.moveTo(-4, nl + 8); ctx.lineTo(4, nl + 8); ctx.lineTo(6, cfg.mouthY - 12); ctx.lineTo(-6, cfg.mouthY - 12); ctx.closePath()
  ctx.fill()

  ctx.restore()
}

function drawMouth(ctx, cfg, openAmt, roundAmt, smileAmt) {
  ctx.save()
  ctx.translate(0, cfg.mouthY)
  const mw = cfg.mouthW * (1 + smileAmt * 0.14 - roundAmt * 0.22)
  const lift = smileAmt * 5.2
  const openH = clamp(openAmt, 0, 1) * 18.5
  const topH = cfg.lipTopH
  const botH = cfg.lipBotH * (1 + openAmt * 0.12)

  // 下唇底部柔和投射阴影
  const sh = ctx.createRadialGradient(0, botH + openH * 0.55 + 4, 3, 0, botH + openH * 0.55 + 6, mw * 0.85)
  sh.addColorStop(0, hexToRgba(cfg.skin.deep, 0.34))
  sh.addColorStop(1, 'rgba(0,0,0,0)')
  ctx.fillStyle = sh
  ctx.beginPath()
  ctx.ellipse(0, botH + openH * 0.55 + 5, mw * 0.78, 8, 0, 0, Math.PI * 2)
  ctx.fill()

  // 口腔内部（说话张嘴时可见牙齿微光与舌面暖影）
  if (openH > 1.2) {
    ctx.save()
    ctx.beginPath()
    ctx.moveTo(-mw * 0.88, -lift * 0.4)
    ctx.quadraticCurveTo(0, -openH * 0.35 - 1.5, mw * 0.88, -lift * 0.4)
    ctx.quadraticCurveTo(0, openH * 1.18 + 1.5, -mw * 0.88, -lift * 0.4)
    ctx.closePath()
    ctx.clip()

    const cav = ctx.createLinearGradient(0, -openH * 0.3, 0, openH * 1.1)
    cav.addColorStop(0, '#2B1111')
    cav.addColorStop(0.5, '#4A1E1E')
    cav.addColorStop(1, '#321212')
    ctx.fillStyle = cav
    ctx.fillRect(-mw, -openH, mw * 2, openH * 3)

    // 柔和舌面
    ctx.fillStyle = '#A85250'
    ctx.beginPath()
    ctx.ellipse(0, openH * 0.96, mw * 0.48, openH * 0.48, 0, 0, Math.PI * 2)
    ctx.fill()

    // 上排自然微露牙齿带（不过度惨白）
    const teethH = Math.min(6.2, openH * 0.52)
    const tg = ctx.createLinearGradient(0, -openH * 0.3, 0, teethH)
    tg.addColorStop(0, '#D4CEC6')
    tg.addColorStop(0.45, '#F3EEE8')
    tg.addColorStop(1, '#DDD6CD')
    ctx.fillStyle = tg
    ctx.beginPath()
    ctx.roundRect ? ctx.roundRect(-mw * 0.58, -openH * 0.3 - 1, mw * 1.16, teethH + 1, 3) : ctx.rect(-mw * 0.58, -openH * 0.3 - 1, mw * 1.16, teethH + 1)
    ctx.fill()

    ctx.restore()
  }

  // 上唇（精致唇弓 cupid's bow）
  ctx.fillStyle = cfg.skin.lipTop
  ctx.beginPath()
  ctx.moveTo(-mw, -lift * 0.6)
  ctx.bezierCurveTo(-mw * 0.52, -topH * 1.15, -mw * 0.2, -topH * 1.4, -3, -topH * 0.95)
  ctx.quadraticCurveTo(0, -topH * 0.68, 3, -topH * 0.95)
  ctx.bezierCurveTo(mw * 0.2, -topH * 1.4, mw * 0.52, -topH * 1.15, mw, -lift * 0.6)
  ctx.quadraticCurveTo(0, openH > 1.2 ? -openH * 0.16 + 1.2 : 2.2 - lift * 0.15, -mw, -lift * 0.6)
  ctx.closePath()
  ctx.fill()

  // 下唇（饱满润泽渐变）
  const lg = ctx.createLinearGradient(0, openH * 0.6, 0, openH * 0.8 + botH + 2)
  lg.addColorStop(0, cfg.skin.lipBot)
  lg.addColorStop(1, cfg.skin.lipTop)
  ctx.fillStyle = lg
  ctx.beginPath()
  ctx.moveTo(-mw * 0.95, -lift * 0.5 + (openH > 1.2 ? 0.5 : 0.2))
  ctx.quadraticCurveTo(0, openH * 0.88 + 2.0, mw * 0.95, -lift * 0.5 + (openH > 1.2 ? 0.5 : 0.2))
  ctx.bezierCurveTo(mw * 0.56, openH * 0.82 + botH * 1.18, -mw * 0.56, openH * 0.82 + botH * 1.18, -mw * 0.95, -lift * 0.5 + 0.2)
  ctx.closePath()
  ctx.fill()

  // 唇中微影闭合线（不张嘴时定义柔和微笑嘴角）
  if (openH <= 1.2) {
    ctx.strokeStyle = hexToRgba(cfg.skin.deep, 0.58)
    ctx.lineWidth = 1.6
    ctx.lineCap = 'round'
    ctx.beginPath()
    ctx.moveTo(-mw, -lift * 0.65)
    ctx.quadraticCurveTo(0, 2.2 + lift * 0.12, mw, -lift * 0.65)
    ctx.stroke()
  }

  // 下唇水润高光点
  ctx.fillStyle = cfg.gender === 'female' ? 'rgba(255,242,238,0.52)' : 'rgba(255,240,234,0.26)'
  ctx.beginPath()
  ctx.ellipse(-mw * 0.08, openH * 0.72 + botH * 0.45, mw * 0.30, 2.6, 0, 0, Math.PI * 2)
  ctx.fill()

  ctx.restore()
}

function drawFrontHair(ctx, cfg, swayX) {
  const s = cfg.hair.style
  ctx.save()
  ctx.translate(swayX * 8, 0)

  const g = ctx.createLinearGradient(-110, -190, 110, 0)
  g.addColorStop(0, cfg.hair.base)
  g.addColorStop(0.42, cfg.hair.mid)
  g.addColorStop(1, cfg.hair.deep)
  ctx.fillStyle = g

  const drawStrands = (list, color, alpha, width = 1.8) => {
    ctx.save()
    ctx.strokeStyle = hexToRgba(color, alpha)
    ctx.lineWidth = width
    ctx.lineCap = 'round'
    list.forEach(([x0, y0, cx1, cy1, x1, y1]) => {
      ctx.beginPath()
      ctx.moveTo(x0, y0)
      ctx.quadraticCurveTo(cx1, cy1, x1, y1)
      ctx.stroke()
    })
    ctx.restore()
  }

  if (s === 'architect') {
    // 陈明远：利落商务侧分短发，额前微露清爽发际线
    ctx.beginPath()
    ctx.moveTo(-121, -24)
    ctx.bezierCurveTo(-130, -138, -76, -194, 4, -194)
    ctx.bezierCurveTo(86, -194, 134, -136, 121, -24)
    ctx.quadraticCurveTo(116, -68, 92, -98)
    ctx.bezierCurveTo(46, -118, 12, -110, -34, -92)
    ctx.bezierCurveTo(-68, -78, -94, -84, -112, -56)
    ctx.closePath()
    ctx.fill()

    // 各向异性发丝光泽弧带
    drawStrands([
      [-86, -126, -24, -162, 54, -148],
      [-72, -112, -6, -146, 74, -132],
      [-98, -104, -46, -128, 22, -118],
      [18, -158, 66, -148, 102, -108],
      [-110, -56, -106, -98, -72, -124]
    ], cfg.hair.sheen, 0.34, 3.2)
  } else if (s === 'tech_textured') {
    // 林致远：年轻蓬松纹理感碎发（额前微偏分自然发束）
    ctx.beginPath()
    ctx.moveTo(-116, -20)
    ctx.bezierCurveTo(-132, -128, -82, -198, 2, -202)
    ctx.bezierCurveTo(92, -202, 138, -124, 118, -18)
    ctx.lineTo(106, -54)
    ctx.lineTo(86, -78)
    ctx.lineTo(74, -64)
    ctx.lineTo(44, -92)
    ctx.lineTo(28, -76)
    ctx.lineTo(-4, -96)
    ctx.lineTo(-28, -68)
    ctx.lineTo(-56, -86)
    ctx.lineTo(-88, -62)
    ctx.lineTo(-104, -38)
    ctx.closePath()
    ctx.fill()

    drawStrands([
      [-78, -142, -18, -172, 62, -150],
      [-48, -132, 12, -156, 86, -118],
      [-96, -112, -52, -134, -8, -108],
      [12, -120, 48, -126, 88, -88],
      [-62, -108, -28, -112, 8, -86]
    ], cfg.hair.sheen, 0.38, 3.0)
  } else if (s === 'hr_lob') {
    // 苏婉清：温润深栗偏分锁骨发，左耳后轻挽、右颊顺滑弧线修饰鹅蛋脸
    ctx.beginPath()
    ctx.moveTo(-118, -28)
    ctx.bezierCurveTo(-134, -144, -56, -196, 8, -194)
    ctx.bezierCurveTo(84, -192, 136, -138, 124, -10)
    ctx.bezierCurveTo(126, 84, 140, 160, 126, 212)
    ctx.quadraticCurveTo(100, 198, 92, 140)
    ctx.bezierCurveTo(102, 56, 98, -26, 62, -88)
    ctx.bezierCurveTo(18, -124, -22, -116, -68, -86)
    ctx.bezierCurveTo(-96, -62, -106, -34, -106, -8)
    ctx.closePath()
    ctx.fill()

    // 另一侧轻落肩前发束
    ctx.beginPath()
    ctx.moveTo(-110, -24)
    ctx.bezierCurveTo(-124, 54, -132, 138, -122, 206)
    ctx.quadraticCurveTo(-98, 194, -92, 138)
    ctx.bezierCurveTo(-102, 62, -102, 8, -94, -36)
    ctx.closePath()
    ctx.fill()

    // 丝绸感双弧天使高光环
    drawStrands([
      [-82, -132, -16, -162, 68, -140],
      [-74, -120, -6, -148, 80, -124],
      [96, -42, 114, 56, 112, 174],
      [86, -54, 102, 46, 98, 152],
      [-104, 12, -112, 92, -108, 174]
    ], cfg.hair.sheen, 0.44, 3.6)
  } else {
    // 周衡：儒雅银丝鬓角大背头
    ctx.beginPath()
    ctx.moveTo(-126, -18)
    ctx.bezierCurveTo(-136, -144, -84, -196, 2, -196)
    ctx.bezierCurveTo(88, -196, 138, -142, 126, -18)
    ctx.quadraticCurveTo(118, -74, 88, -104)
    ctx.bezierCurveTo(46, -130, -46, -130, -88, -104)
    ctx.quadraticCurveTo(-118, -74, -126, -18)
    ctx.closePath()
    ctx.fill()

    // 银丝鬓角与儒雅纹理
    drawStrands([
      [-118, -22, -116, -68, -100, -100],
      [-112, -26, -110, -70, -92, -102],
      [118, -22, 116, -68, 100, -100],
      [112, -26, 110, -70, 92, -102],
      [-72, -134, -8, -164, 68, -142],
      [-60, -122, 2, -148, 72, -128]
    ], cfg.hair.sheen, 0.56, 2.8)
  }

  ctx.restore()
}

function drawGlasses(ctx, cfg) {
  if (!cfg.glasses) return
  const { type, frame, rim, width, height, bridge, lensTint } = cfg.glasses
  const ey = cfg.eyeY + 2
  const lx = -cfg.eyeSpacing
  const rx = cfg.eyeSpacing

  ctx.save()

  // 镜框投射在脸颊上的极柔和微阴影（写实光影细节！）
  ctx.fillStyle = 'rgba(42,26,18,0.12)'
  ctx.beginPath()
  ctx.ellipse(lx + 2, ey + height * 0.55 + 4, width * 0.85, 4.5, 0, 0, Math.PI * 2)
  ctx.ellipse(rx + 2, ey + height * 0.55 + 4, width * 0.85, 4.5, 0, 0, Math.PI * 2)
  ctx.fill()

  const lensPath = (cx) => {
    ctx.beginPath()
    const x0 = cx - width
    const y0 = ey - height * 0.82
    const w = width * 2
    const h = height * 1.66
    const r = type === 'geometric' ? 11 : type === 'tortoise' ? 12 : 8
    ctx.moveTo(x0 + r, y0)
    ctx.lineTo(x0 + w - r, y0)
    ctx.quadraticCurveTo(x0 + w, y0, x0 + w, y0 + r)
    ctx.lineTo(x0 + w, y0 + h - r * 1.2)
    ctx.quadraticCurveTo(x0 + w, y0 + h, x0 + w - r * 1.2, y0 + h)
    ctx.lineTo(x0 + r * 1.2, y0 + h)
    ctx.quadraticCurveTo(x0, y0 + h, x0, y0 + h - r * 1.2)
    ctx.lineTo(x0, y0 + r)
    ctx.quadraticCurveTo(x0, y0, x0 + r, y0)
    ctx.closePath()
  }

  // 光学镜片淡淡折射色 + 斜向窗光反光
  for (const cx of [lx, rx]) {
    ctx.save()
    lensPath(cx)
    ctx.fillStyle = lensTint
    ctx.fill()
    ctx.clip()

    const rg = ctx.createLinearGradient(cx - width, ey - height, cx + width, ey + height)
    rg.addColorStop(0, 'rgba(255,255,255,0.0)')
    rg.addColorStop(0.28, 'rgba(255,255,255,0.20)')
    rg.addColorStop(0.42, 'rgba(255,255,255,0.0)')
    rg.addColorStop(1, 'rgba(255,255,255,0.06)')
    ctx.fillStyle = rg
    ctx.fillRect(cx - width, ey - height, width * 2, height * 2)
    ctx.restore()

    // 镜框本体
    lensPath(cx)
    if (type === 'halfRim') {
      ctx.strokeStyle = rim
      ctx.lineWidth = 1.6
      ctx.stroke()
      ctx.strokeStyle = frame
      ctx.lineWidth = 4.2
      ctx.beginPath()
      ctx.moveTo(cx - width + 1, ey - height * 0.56)
      ctx.quadraticCurveTo(cx, ey - height * 0.9, cx + width - 1, ey - height * 0.56)
      ctx.stroke()
    } else {
      ctx.strokeStyle = frame
      ctx.lineWidth = type === 'tortoise' ? 4.4 : 3.2
      ctx.stroke()
      ctx.strokeStyle = hexToRgba(rim, 0.45)
      ctx.lineWidth = 1.2
      ctx.stroke()
    }
  }

  // 鼻梁架 & 镜腿
  ctx.strokeStyle = frame
  ctx.lineWidth = 3.2
  ctx.beginPath()
  ctx.moveTo(-bridge * 0.88, ey - 5)
  ctx.quadraticCurveTo(0, ey - 11, bridge * 0.88, ey - 5)
  ctx.moveTo(lx - width, ey - 6); ctx.lineTo(lx - width - 22, ey - 9)
  ctx.moveTo(rx + width, ey - 6); ctx.lineTo(rx + width + 22, ey - 9)
  ctx.stroke()

  ctx.restore()
}

// ==================== 3. 合成完整一帧（支持全画幅 / 窄屏侧栏 / 方形头像） ====================
function drawDigitalHumanFrame(ctx, viewW, viewH, cfg, state, bgCanvas, options = {}) {
  const { isAvatar = false } = options
  const dpr = options.dpr || 1
  ctx.setTransform(1, 0, 0, 1, 0, 0)
  ctx.save()
  ctx.scale(dpr, dpr)

  // 计算 cover 缩放并锁定考官头部黄金视角（保证 16:9 / 窄边栏 / 1:1 头像绝不切头）
  let scale = Math.max(viewW / REF_W, viewH / REF_H)
  let focusY = isAvatar ? HEAD_CY - 8 : HEAD_CY + 34
  if (isAvatar) {
    scale = Math.max(viewW / 340, viewH / 340)
    focusY = HEAD_CY - 6
  } else if (viewW / viewH < 0.9) {
    // 竖长侧栏（如开启手撕白板）时适当拉近让人物面部清晰醒目
    scale = Math.max(viewW / 540, viewH / 700)
    focusY = HEAD_CY + 58
  }

  ctx.clearRect(0, 0, viewW, viewH)

  // 1. 远景办公散景（-0.25x 反向视差营造 3D 景深）
  const bgScale = Math.max(viewW / bgCanvas.width, viewH / bgCanvas.height) * 1.04
  const bgW = bgCanvas.width * bgScale
  const bgH = bgCanvas.height * bgScale
  const bgX = (viewW - bgW) * 0.5 - state.headX * 14
  const bgY = (viewH - bgH) * 0.45 - state.headY * 8
  ctx.drawImage(bgCanvas, bgX, bgY, bgW, bgH)

  // 2. 人物主坐标空间（居中并锁定头部）
  ctx.save()
  ctx.translate(viewW * 0.5, viewH * (isAvatar ? 0.50 : 0.42))
  ctx.scale(scale, scale)
  ctx.translate(0, -focusY + HEAD_CY)

  // 微弱呼吸起伏 & 对话点头
  const breathY = Math.sin(state.time * 1.45) * 2.8
  const headX = state.headX
  const headY = state.headY + state.nodY + breathY * 0.45
  const tiltRad = state.tilt + headX * 0.035

  // 3. 肩颈服装层
  drawShouldersAndOutfit(ctx, cfg, breathY, headX)

  // 4. 头部总成（支持真实旋转、微仰俯、2.5D 内部五官视差）
  ctx.save()
  ctx.translate(headX * 10, headY * 9)
  ctx.rotate(tiltRad)

  // 4a. 后层发幕（次级惯性延迟跟随）
  drawBackHair(ctx, cfg, state.swayX)

  // 4b. 双耳（根据左右转头自动透视遮隐）
  const earOffset = cfg.headW - 4
  drawEar(ctx, -earOffset - headX * 6, 12, 'left', cfg, cfg.bg.keyLightX)
  drawEar(ctx, earOffset - headX * 6, 12, 'right', cfg, cfg.bg.keyLightX)

  // 4c. 脸部轮廓 & 多层 SSS 皮肤次表面散射体积光影
  const jawDrop = state.mouthOpen * 6.5
  const skinG = ctx.createRadialGradient(
    cfg.bg.keyLightX * 48, -56, 22,
    0, 12, cfg.headH * 1.18
  )
  skinG.addColorStop(0, cfg.skin.lit)
  skinG.addColorStop(0.58, cfg.skin.mid)
  skinG.addColorStop(1, cfg.skin.shade)

  drawFaceContour(ctx, cfg, jawDrop)
  ctx.fillStyle = skinG
  ctx.fill()

  ctx.save()
  drawFaceContour(ctx, cfg, jawDrop)
  ctx.clip()

  // 左右苹果肌暖色次表面散射红润
  const cheekAlpha = cfg.gender === 'female' ? 0.25 : 0.14
  for (const s of [-1, 1]) {
    const cg = ctx.createRadialGradient(s * 54 + headX * 10, 38, 4, s * 54 + headX * 10, 42, 48)
    cg.addColorStop(0, hexToRgba(cfg.skin.blush, cheekAlpha + state.smile * 0.08))
    cg.addColorStop(1, 'rgba(0,0,0,0)')
    ctx.fillStyle = cg
    ctx.beginPath()
    ctx.arc(s * 54 + headX * 10, 40, 48, 0, Math.PI * 2)
    ctx.fill()
  }

  // 额头自然日光微光
  const fh = ctx.createRadialGradient(cfg.bg.keyLightX * 26, -78, 8, 0, -70, 82)
  fh.addColorStop(0, 'rgba(255,248,238,0.34)')
  fh.addColorStop(1, 'rgba(255,248,238,0)')
  ctx.fillStyle = fh
  ctx.beginPath()
  ctx.ellipse(0, -72, 78, 46, 0, 0, Math.PI * 2)
  ctx.fill()

  // 成熟男性极淡胡青/下颌体积感
  if (cfg.skin.stubble) {
    const st = ctx.createRadialGradient(0, cfg.headH - 34, 16, 0, cfg.headH - 26, 92)
    st.addColorStop(0, cfg.skin.stubble)
    st.addColorStop(1, 'rgba(0,0,0,0)')
    ctx.fillStyle = st
    ctx.beginPath()
    ctx.ellipse(0, cfg.headH - 30, 88, 56, 0, 0, Math.PI * 2)
    ctx.fill()
  }

  // 年龄感细腻法令纹（仅资深评委会主席与 P7 架构师轻度刻画）
  if (cfg.age >= 36) {
    const lineAlpha = cfg.age >= 44 ? 0.22 : 0.12
    ctx.strokeStyle = hexToRgba(cfg.skin.deep, lineAlpha)
    ctx.lineWidth = cfg.age >= 44 ? 2.2 : 1.6
    ctx.lineCap = 'round'
    for (const s of [-1, 1]) {
      ctx.beginPath()
      ctx.moveTo(s * (cfg.noseW + 8) + headX * 8, 54)
      ctx.quadraticCurveTo(s * (cfg.mouthW + 10) + headX * 8, 76, s * (cfg.mouthW + 8) + headX * 8, 96)
      ctx.stroke()
    }
  }

  // 前额发丝投射的柔和发际阴影
  const hsh = ctx.createLinearGradient(0, -cfg.headH + 10, 0, -cfg.headH + 88)
  hsh.addColorStop(0, hexToRgba(cfg.hair.deep, 0.34))
  hsh.addColorStop(1, 'rgba(0,0,0,0)')
  ctx.fillStyle = hsh
  ctx.fillRect(-cfg.headW, -cfg.headH, cfg.headW * 2, 92)

  // 脸侧逆光轮廓光（让人物从虚化背景中立体“跳”出来！）
  ctx.strokeStyle = hexToRgba(cfg.bg.rimColor, 0.42)
  ctx.lineWidth = 4.5
  ctx.beginPath()
  if (cfg.bg.keyLightX < 0) {
    ctx.arc(0, 6, cfg.headW + 2, Math.PI * 0.72, Math.PI * 1.18)
  } else {
    ctx.arc(0, 6, cfg.headW + 2, -Math.PI * 0.18, Math.PI * 0.28)
  }
  ctx.stroke()

  ctx.restore()

  // 4d. 五官层（前推 2.5D 视差偏移，制造真实立体转头错觉！）
  ctx.save()
  ctx.translate(headX * 14, headY * 6)

  drawEye(ctx, 'left', -cfg.eyeSpacing, cfg.eyeY, cfg, state.gazeX, state.gazeY, state.blink, state.browY)
  drawEye(ctx, 'right', cfg.eyeSpacing, cfg.eyeY, cfg, state.gazeX, state.gazeY, state.blink, state.browY)
  drawNose(ctx, cfg)
  drawMouth(ctx, cfg, state.mouthOpen, state.mouthRound, state.smile)
  drawGlasses(ctx, cfg)

  ctx.restore()

  // 4e. 前发丝高光层
  drawFrontHair(ctx, cfg, state.swayX)

  ctx.restore() // end head
  ctx.restore() // end camera transform

  // 5. 极轻微电影胶片颗粒纹理（瞬间去除矢量“塑料感”，赋予摄影级质感！）
  if (!isAvatar) {
    ctx.save()
    ctx.globalAlpha = 0.28
    const grain = getFilmGrainCanvas()
    const pattern = ctx.createPattern(grain, 'repeat')
    if (pattern) {
      ctx.fillStyle = pattern
      ctx.fillRect(0, 0, viewW, viewH)
    }
    ctx.restore()
  }

  ctx.restore()
}

// ==================== 4. 60fps 实时驱动控制器 ====================
export class DigitalHumanRenderer {
  constructor(canvas, personaKey = 'p7_architect') {
    this.canvas = canvas
    this.ctx = canvas.getContext('2d')
    this.cfg = DIGITAL_HUMAN_CONFIGS[personaKey] || DIGITAL_HUMAN_CONFIGS.p7_architect
    this.bgCanvas = paintOfficeBackground(this.cfg)
    this.rafId = null
    this.destroyed = false
    this.lastTs = 0
    this.viewW = 1280
    this.viewH = 720
    this.dpr = Math.min(2, window.devicePixelRatio || 1)

    this.props = {
      isSpeaking: false,
      isListening: false,
      isThinking: false,
      isInterrupted: false
    }

    this.pointer = { x: 0, y: 0 }
    this.syllableBoost = 0
    this.syllablePhase = 0

    this.state = {
      time: 0,
      headX: 0,
      headY: 0,
      swayX: 0,
      gazeX: 0,
      gazeY: 0,
      tilt: 0,
      nodY: 0,
      browY: 0,
      blink: 0,
      mouthOpen: 0,
      mouthRound: 0,
      smile: this.cfg.baseSmile
    }

    // 生理随机定时器
    this.nextBlinkAt = 1.6 + Math.random() * 2.2
    this.blinkTimer = -1
    this.doubleBlinkQueued = false
    this.nextNodAt = 3.2 + Math.random() * 2.4
    this.nodTimer = -1
    this.nextSaccadeAt = 2.5
    this.saccadeOffset = { x: 0, y: 0 }

    this.resize(canvas.clientWidth || 1280, canvas.clientHeight || 720)
    this._loop = this._loop.bind(this)
    this.rafId = requestAnimationFrame(this._loop)
  }

  setPersona(personaKey) {
    const nextCfg = DIGITAL_HUMAN_CONFIGS[personaKey] || DIGITAL_HUMAN_CONFIGS.p7_architect
    if (nextCfg.key === this.cfg.key) return
    this.cfg = nextCfg
    this.bgCanvas = paintOfficeBackground(nextCfg)
    this.state.smile = nextCfg.baseSmile
  }

  setProps(nextProps) {
    Object.assign(this.props, nextProps)
  }

  setPointer(normX, normY) {
    this.pointer.x = clamp(normX, -1, 1)
    this.pointer.y = clamp(normY, -1, 1)
  }

  pulseSyllable() {
    this.syllableBoost = 0.72 + Math.random() * 0.22
    this.syllablePhase = Math.random() * Math.PI * 2
  }

  setAudioLevel(level = 0, vowel = 'closed', active = false) {
    this.audioDrivenActive = Boolean(active)
    this.audioDrivenLevel = clamp(Number(level) || 0, 0, 1)
    this.audioDrivenVowel = vowel || 'closed'
  }

  resize(width, height) {
    const w = Math.max(120, Math.round(width))
    const h = Math.max(120, Math.round(height))
    const dpr = Math.min(2, window.devicePixelRatio || 1)
    if (w === this.viewW && h === this.viewH && dpr === this.dpr && this.canvas.width === w * dpr) return
    this.viewW = w
    this.viewH = h
    this.dpr = dpr
    this.canvas.width = Math.round(w * dpr)
    this.canvas.height = Math.round(h * dpr)
  }

  _update(dt) {
    const s = this.state
    const c = this.cfg
    const p = this.props
    s.time += dt

    // 1. 自然随机眨眼（含 20% 几率连眨）
    if (this.blinkTimer >= 0) {
      this.blinkTimer += dt
      const dur = 0.20
      if (this.blinkTimer < 0.075) {
        s.blink = smoothstep(0, 0.075, this.blinkTimer)
      } else if (this.blinkTimer < dur) {
        s.blink = 1 - smoothstep(0.075, dur, this.blinkTimer)
      } else {
        s.blink = 0
        this.blinkTimer = -1
        if (this.doubleBlinkQueued) {
          this.doubleBlinkQueued = false
          this.nextBlinkAt = s.time + 0.14
        } else {
          this.nextBlinkAt = s.time + 2.4 + Math.random() * 3.1
        }
      }
    } else if (s.time >= this.nextBlinkAt) {
      this.blinkTimer = 0
      this.doubleBlinkQueued = Math.random() < 0.18
    }

    // 2. 自然眼神微扫视（Saccades）
    if (s.time >= this.nextSaccadeAt) {
      this.nextSaccadeAt = s.time + 1.8 + Math.random() * 2.8
      if (p.isThinking) {
        this.saccadeOffset = { x: (Math.random() > 0.5 ? 0.52 : -0.45), y: -0.35 }
      } else {
        this.saccadeOffset = { x: (Math.random() - 0.5) * 0.24, y: (Math.random() - 0.5) * 0.14 }
      }
    }

    // 3. 倾听时周期性柔和点头回应
    let targetNod = 0
    if (this.nodTimer >= 0) {
      this.nodTimer += dt * c.nodSpeed
      if (this.nodTimer < 0.72) {
        targetNod = Math.sin((this.nodTimer / 0.72) * Math.PI) * 1.15
      } else {
        this.nodTimer = -1
        this.nextNodAt = s.time + 2.6 + Math.random() * 2.8
      }
    } else if (p.isListening && !p.isSpeaking && s.time >= this.nextNodAt) {
      this.nodTimer = 0
    } else if (p.isSpeaking) {
      // 说话时随语句节律轻微晃动
      targetNod = Math.sin(s.time * 4.2 * c.cadence) * 0.22 + Math.sin(s.time * 1.9) * 0.16
    }

    // 4. 阻尼跟随目标头部、眼神、歪头、眉毛
    const targetHeadX = this.pointer.x * 0.65 + (p.isThinking ? 0.24 : 0)
    const targetHeadY = this.pointer.y * 0.45 + (p.isThinking ? -0.18 : 0)
    const targetGazeX = clamp(this.pointer.x * 0.85 + this.saccadeOffset.x, -1, 1)
    const targetGazeY = clamp(this.pointer.y * 0.65 + this.saccadeOffset.y, -1, 1)
    const targetTilt = p.isListening ? 0.032 : p.isThinking ? -0.025 : Math.sin(s.time * 0.7) * 0.012
    const targetBrow = p.isInterrupted ? -5.0 : p.isSpeaking ? (-2.2 + Math.sin(s.time * 5.0) * 1.4) : p.isThinking ? 1.8 : p.isListening ? -1.2 : 0
    const targetSmile = p.isListening ? Math.min(0.68, c.baseSmile + 0.18) : p.isSpeaking ? c.baseSmile + 0.08 : p.isThinking ? Math.max(0, c.baseSmile - 0.12) : c.baseSmile

    const damp = Math.min(1, dt * 6.5)
    s.headX = lerp(s.headX, targetHeadX, damp)
    s.headY = lerp(s.headY, targetHeadY, damp)
    s.swayX = lerp(s.swayX, s.headX, Math.min(1, dt * 3.4))
    s.gazeX = lerp(s.gazeX, targetGazeX, Math.min(1, dt * 11))
    s.gazeY = lerp(s.gazeY, targetGazeY, Math.min(1, dt * 11))
    s.tilt = lerp(s.tilt, targetTilt, Math.min(1, dt * 3.2))
    s.nodY = lerp(s.nodY, targetNod, Math.min(1, dt * 8))
    s.browY = lerp(s.browY, targetBrow, Math.min(1, dt * 7))
    s.smile = lerp(s.smile, targetSmile, Math.min(1, dt * 4))

    // 5. 实时语音口型同步驱动（优先音频包络，回退正常自然中文语速 3.4 音节/秒）
    this.syllableBoost = Math.max(0, this.syllableBoost - dt * 3.8)
    if (p.isSpeaking && this.audioDrivenActive) {
      const targetOpen = this.audioDrivenLevel < 0.06 ? 0 : clamp(this.audioDrivenLevel * 0.90, 0, 0.92)
      const targetRound = (this.audioDrivenVowel === 'o' || this.audioDrivenVowel === 'u') ? clamp(targetOpen * 0.85, 0, 0.85) : clamp(targetOpen * 0.22, 0, 0.25)
      s.mouthOpen = lerp(s.mouthOpen, targetOpen, Math.min(1, dt * 16))
      s.mouthRound = lerp(s.mouthRound, targetRound, Math.min(1, dt * 12))
    } else if (p.isSpeaking) {
      const waveA = (Math.sin(s.time * 8.4 * c.cadence) + 1) * 0.5
      const waveB = (Math.sin(s.time * 5.2 * c.cadence + 1.4) + 1) * 0.5
      const waveC = (Math.sin(s.time * 2.1) + 1) * 0.5
      const targetOpen = clamp(0.10 + waveA * 0.42 * (0.40 + waveC * 0.60) + this.syllableBoost * 0.28, 0.04, 0.88)
      const targetRound = clamp(waveB * 0.55 + (Math.sin(this.syllablePhase) > 0.35 ? 0.20 : 0), 0, 0.85)
      s.mouthOpen = lerp(s.mouthOpen, targetOpen, Math.min(1, dt * 15))
      s.mouthRound = lerp(s.mouthRound, targetRound, Math.min(1, dt * 11))
    } else {
      s.mouthOpen = lerp(s.mouthOpen, 0, Math.min(1, dt * 14))
      s.mouthRound = lerp(s.mouthRound, 0, Math.min(1, dt * 10))
    }
  }

  _loop(ts) {
    if (this.destroyed) return
    if (!this.lastTs) this.lastTs = ts
    const dt = Math.min(0.05, Math.max(0.001, (ts - this.lastTs) / 1000))
    this.lastTs = ts

    this._update(dt)
    drawDigitalHumanFrame(this.ctx, this.viewW, this.viewH, this.cfg, this.state, this.bgCanvas, {
      dpr: this.dpr,
      isAvatar: false
    })
    this.rafId = requestAnimationFrame(this._loop)
  }

  destroy() {
    this.destroyed = true
    if (this.rafId) {
      cancelAnimationFrame(this.rafId)
      this.rafId = null
    }
  }
}

// ==================== 5. 生成与舞台 100% 同源的高清正方形头像（零外部图片） ====================
const _avatarCache = new Map()
export function getDigitalHumanAvatar(personaKey, size = 180) {
  const key = `${personaKey}_${size}`
  if (_avatarCache.has(key)) return _avatarCache.get(key)
  const cfg = DIGITAL_HUMAN_CONFIGS[personaKey] || DIGITAL_HUMAN_CONFIGS.p7_architect
  const c = document.createElement('canvas')
  c.width = size
  c.height = size
  const ctx = c.getContext('2d')
  const bg = paintOfficeBackground(cfg)
  const neutralState = {
    time: 0.4,
    headX: 0,
    headY: 0,
    swayX: 0,
    gazeX: 0,
    gazeY: 0,
    tilt: 0.015,
    nodY: 0,
    browY: -0.5,
    blink: 0,
    mouthOpen: 0,
    mouthRound: 0,
    smile: cfg.baseSmile + 0.14
  }
  drawDigitalHumanFrame(ctx, size, size, cfg, neutralState, bg, { dpr: 1, isAvatar: true })
  const dataUrl = c.toDataURL('image/webp', 0.9)
  _avatarCache.set(key, dataUrl)
  return dataUrl
}
