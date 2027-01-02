import { getDigitalHumanAvatar } from '@/utils/digitalHumanEngine.js'

// 4 位 AI 主考官统一视觉与语音档案（永雏塔菲 3D + 陈明远 3D + 2 位 2.5D 动态数字人考官）
export const INTERVIEW_PERSONAS = [
  {
    value: 'taffy',
    monogram: '永',
    name: '永雏塔菲',
    shortName: '永雏塔菲',
    displayTitle: '永雏塔菲 · 3D AI 互动主考官',
    role: '3D 互动主考官',
    officeTag: '二次元 3D 演播室',
    isPhotorealistic: false,
    is3DModel: true,
    modelUrl: '/avatar/taffy/v3/taffy_3d.glb?v=5',
    posterUrl: '/avatar/taffy/v3/taffy_idle.webp?v=5',
    avatar: '/avatar/taffy/v3/taffy_portrait.webp?v=5',
    desc: 'Blender 3D 实时半身形象与口型同步语音交互，支持 360° 视角旋转与近景切换，温柔引导但技术深挖不放水。',
    quote: '不要紧张喵，把你的真实架构实力展现出来吧！',
    voiceProfile: 'anime',
    voiceRate: 1.05,
    voicePitch: 1.26,
    chatGreeting: '你好呀！我是你的二次元主考官永雏塔菲喵~ 今天的技术面试可不要紧张哦，遇到思路卡壳随时找塔菲交流，我会用最硬核的技术带你攻克难关的！',
    clickReplies: [
      '干嘛戳塔菲呀喵~ 快快专注面试，塔菲在认真考核你呢！',
      '哼哼，本考官可不是随便让人戳的哦~ 遇到难题尽管在自由对谈找我喵！',
      '诶嘿~ 别紧张嘛，喝口水深呼吸，塔菲相信你的技术实力喵！'
    ]
  },
  {
    value: 'p7_architect',
    monogram: '阿',
    name: '阿里 P7 架构师',
    shortName: '陈明远 · P7 架构师',
    displayTitle: '陈明远 · 阿里 P7 资深架构师',
    role: '高并发深挖',
    officeTag: '杭州 · 架构评审室 B3',
    isPhotorealistic: true,
    is3DModel: true,
    modelUrl: '/models/chen_mingyuan_3d.glb?v=2',
    posterUrl: '/avatar/personas/p7_architect_3d_poster.webp',
    avatar: '/avatar/personas/p7_architect_3d_avatar.webp',
    desc: '直击 JVM 底层、并发锁状态升级、分库分表与千万级大促线上排障。',
    quote: '在 10 万 QPS 峰值下，你的方案哪里会先雪崩？',
    voiceProfile: 'male-mature',
    voiceRate: 1.0,
    voicePitch: 0.94,
    chatGreeting: '你好，我是今天的主考官陈明远。接下来的对话我会重点关注你的高并发架构取舍、底层原理和线上稳定性实践，放松表达，讲清你的真实思考即可。',
    clickReplies: [
      '不用紧张，先把核心链路和瓶颈点梳理清楚，再展开讲细节。',
      '面试时想到什么关键假设，可以先抛出来我们一起推演。',
      '如果对当前题目的业务背景有疑问，可以直接点击自由对谈向我确认。'
    ]
  },
  {
    value: 'bytedance_tech',
    monogram: '字',
    name: '字节跳动技术专家',
    shortName: '林致远 · 技术专家',
    displayTitle: '林致远 · 字节跳动技术专家',
    role: '工程与算法',
    officeTag: '北京 · 研发静音舱',
    isPhotorealistic: true,
    avatar: '',
    desc: '务实深究，看重系统架构设计、数据结构与极端异常防御边界。',
    quote: '请推导该方案的性能瓶颈，并阐明边界异常防御策略。',
    voiceProfile: 'male-young',
    voiceRate: 1.06,
    voicePitch: 1.0,
    chatGreeting: '哈喽，我是林致远，今天一起聊聊工程落地、算法复杂度和边界容错。回答的时候尽量直接给结论、再补推导，遇到卡点随时跟我交流。',
    clickReplies: [
      '思路可以先从暴力解说起，再一步步把时间和空间复杂度压下来。',
      '线上工程看重边界防御，不妨多想一步异常流量和降级策略。',
      '如果需要写代码演示，直接点下方“手撕白板”边写边讲就行。'
    ]
  },
  {
    value: 'gentle_hr',
    monogram: '莲',
    name: '东雪莲',
    shortName: '东雪莲 · 资深 HRBP',
    displayTitle: '东雪莲 · Live2D 资深 HRBP',
    role: '行为与复盘',
    officeTag: '上海 · 莲华 Live2D 演播室',
    isPhotorealistic: false,
    is3DModel: false,
    isLive2D: true,
    live2dBaseUrl: '/avatar/dongxuelian',
    live2dVersion: 'v1',
    posterUrl: '/avatar/dongxuelian/poster.webp?v=1',
    avatar: '/avatar/dongxuelian/avatar.webp?v=1',
    desc: 'Live2D 实时分层网格驱动（A/I/U/E/O 口型同步、眼动追踪与双马尾物理摆动），基于 STAR 原则考察项目复盘与职涯规划。',
    quote: '请复盘一次你主导的最棘手跨部门冲突与业务攻坚。',
    voiceProfile: 'female-warm',
    voiceRate: 1.02,
    voicePitch: 1.08,
    chatGreeting: '你好呀，我是今天的面试官东雪莲。不用拘束，我们可以像聊项目复盘一样自然交流，我会帮你把过往经历里的亮点与成长脉络充分展现出来。',
    clickReplies: [
      '深呼吸放松一下，按背景、你的动作和最终结果慢慢讲就好。',
      '真实的项目复盘比标准答案更打动人，东雪莲很期待听你的故事。',
      '如果想确认这道题的考察重点，随时可以在自由对谈里问我哦。'
    ]
  }
]

export const PERSONA_MAP = INTERVIEW_PERSONAS.reduce((acc, item) => {
  acc[item.value] = item
  return acc
}, {})

export function getPersonaAvatar(value) {
  const meta = PERSONA_MAP[value] || PERSONA_MAP.p7_architect
  if (meta.avatar) return meta.avatar
  if (!meta.isPhotorealistic) return meta.avatar
  if (typeof document === 'undefined') return ''
  return getDigitalHumanAvatar(meta.value, 180)
}

export function getPersonaByValue(value) {
  const meta = PERSONA_MAP[value] || PERSONA_MAP.p7_architect
  if (meta.avatar) return meta
  if (meta.isPhotorealistic && typeof document !== 'undefined') {
    return { ...meta, avatar: getDigitalHumanAvatar(meta.value, 180) }
  }
  return meta
}
