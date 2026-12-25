// 5 位 AI 主考官统一视觉与语音档案（永雏塔菲 + 4 位接近真人的数字人考官）

export const INTERVIEW_PERSONAS = [
  {
    value: 'taffy',
    monogram: '永',
    name: '永雏塔菲',
    shortName: '永雏塔菲',
    displayTitle: '永雏塔菲 · AI 互动主考官',
    role: 'AI 互动主考官',
    officeTag: '二次元互动演播室',
    isPhotorealistic: false,
    avatar: '/avatar/taffy/v2/taffy_idle.webp',
    stagePrimary: '/avatar/taffy/v2/taffy_idle.webp',
    stageActive: '/avatar/taffy/v2/taffy_active.webp',
    desc: '全双工插话打断与灵动口型同步，温柔引导但技术深挖不放水。',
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
    avatar: '/avatar/personas/p7_architect_avatar.webp',
    stagePrimary: '/avatar/personas/p7_architect_stage.webp',
    stageActive: '/avatar/personas/p7_architect_active.webp',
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
    avatar: '/avatar/personas/bytedance_tech_avatar.webp',
    stagePrimary: '/avatar/personas/bytedance_tech_stage.webp',
    stageActive: '/avatar/personas/bytedance_tech_active.webp',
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
    monogram: 'HR',
    name: '资深大厂 HRBP',
    shortName: '苏婉清 · 资深 HRBP',
    displayTitle: '苏婉清 · 资深大厂 HRBP',
    role: '行为与复盘',
    officeTag: '上海 · 人才发展中心',
    isPhotorealistic: true,
    avatar: '/avatar/personas/gentle_hr_avatar.webp',
    stagePrimary: '/avatar/personas/gentle_hr_stage.webp',
    stageActive: '/avatar/personas/gentle_hr_active.webp',
    desc: '基于 STAR 原则考察自驱力、高压团队协作、技术权衡与职涯规划。',
    quote: '请复盘一次你主导的最棘手跨部门冲突与业务攻坚。',
    voiceProfile: 'female-warm',
    voiceRate: 1.01,
    voicePitch: 1.04,
    chatGreeting: '你好呀，我是今天的面试官苏婉清。不用拘束，我们可以像聊项目复盘一样自然交流，我会帮你把过往经历里的亮点与成长脉络充分展现出来。',
    clickReplies: [
      '深呼吸放松一下，按背景、你的动作和最终结果慢慢讲就好。',
      '真实的项目复盘比标准答案更打动人，我很期待听你的故事。',
      '如果想确认这道题的考察重点，随时可以在自由对谈里问我。'
    ]
  },
  {
    value: 'standard',
    monogram: '评',
    name: '大厂评审委员会',
    shortName: '大厂评审委员会',
    displayTitle: '大厂评审委员会 · 3人联合席',
    role: '全面均衡',
    officeTag: '总部 · 终面评审厅',
    isPhotorealistic: true,
    avatar: '/avatar/personas/standard_avatar.webp',
    stagePrimary: '/avatar/personas/standard_stage.webp',
    stageActive: '/avatar/personas/standard_active.webp',
    desc: '全面严谨，客观考核计算机核心网络、操作系统与分布式高可用设计。',
    quote: '请系统性对比两种架构选型的优劣势与长远运维成本。',
    voiceProfile: 'male-mature',
    voiceRate: 0.98,
    voicePitch: 0.9,
    chatGreeting: '你好，欢迎参加大厂技术评审委员会终面。我们将从基础深度、系统设计与工程权衡三个维度进行综合评估，请从容作答。',
    clickReplies: [
      '评审委员会关注的是方案权衡与体系化思维，请分点清晰阐述。',
      '在对比技术选型时，建议兼顾吞吐量、一致性与团队长期运维成本。',
      '你可以随时暂停整理思路，再将完整的架构判断阐述给我们。'
    ]
  }
]

export const PERSONA_MAP = INTERVIEW_PERSONAS.reduce((acc, item) => {
  acc[item.value] = item
  return acc
}, {})

export function getPersonaByValue(value) {
  return PERSONA_MAP[value] || PERSONA_MAP.p7_architect
}
