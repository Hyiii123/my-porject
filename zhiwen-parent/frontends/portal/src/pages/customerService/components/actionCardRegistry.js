/**
 * 智能客服全端富交互操作卡片注册表 (Config-Table / Registry Pattern)
 * 覆盖用户端全部核心操作：签到直执、领券/兑券、订单管理、购物车、会员与发票、
 * 站内通知、错题复习、学习周报/证书/小组、题库/面经/OJ/求职看板、模拟面试、简历诊断、全端页面穿梭。
 */

const PRACTICE_SUBTYPES = {
  question_bank: {
    title: '高频面试八股文专项题库',
    desc: '按模块系统刷题、标记掌握度并联动艾宾浩斯遗忘曲线',
    primary: { label: '📘 进入面试题库', type: 'primary', route: '/questionBank/index' },
    secondary: { label: '📰 看 2026 真题面经', type: 'info', plain: true, route: '/interviewExp/index' },
  },
  interview_exp: {
    title: '2026 大厂真实面试经验汇总',
    desc: '按公司、岗位、技术方向检索一线大厂最新面试真题复盘',
    primary: { label: '📰 浏览 2026 面经', type: 'primary', route: '/interviewExp/index' },
    secondary: { label: '📘 刷高频题库', type: 'info', plain: true, route: '/questionBank/index' },
  },
  coding_arena: {
    title: '多语言在线编程训练场 (OJ 沙箱)',
    desc: '支持 Java / Python / Go / C++ / JS 实时代码评测与 AI 复杂度诊断',
    primary: { label: '💻 进入编程训练场', type: 'primary', route: '/oj/index' },
    secondary: { label: '🎙️ 发起模拟面试', type: 'success', plain: true, route: '/interview/index' },
  },
  career_hub: {
    title: '求职投递看板 · JD 匹配与 STAR 润色',
    desc: '管理大厂投递进度、一键测算简历与 JD 契合度并生成 STAR 润色话术',
    primary: { label: '💼 打开求职看板', type: 'primary', route: '/personal/main/careerHub' },
    secondary: { label: '📄 我的简历诊断', type: 'success', plain: true, route: '/personal/main/myResume' },
  },
  collect: {
    title: '我的个人收藏夹',
    desc: '集中查阅您收藏的课程、笔记与高价值技术资料',
    primary: { label: '⭐ 打开我的收藏', type: 'primary', route: '/personal/main/myCollect' },
    secondary: { label: '📒 我的笔记本', type: 'info', plain: true, route: '/notes/index' },
  },
  ask: {
    title: '技术问答与交流社区',
    desc: '发布技术疑难问题，获取讲师与学伴同伴的深度解答',
    primary: { label: '💬 前往问答社区', type: 'primary', route: '/ask/index' },
    secondary: { label: '🔍 课程搜索', type: 'info', plain: true, route: '/search/index' },
  },
}

export const ACTION_CARD_REGISTRY = {
  interview_launch: {
    cardClass: 'interview-action-card',
    badgeClass: 'interview-badge',
    badge: '🎙️ 全真模拟考场 · 已就绪',
    voiceBadge: '实时语音考官 · 3D 数字人',
    iconClass: 'interview-icon',
    icon: 'Headset',
    metaClass: 'interview-meta',
    titleClass: 'job-title',
    subClass: 'company-tag',
    descClass: 'status-tip',
    title: (c) => c.targetJob || '技术开发工程师',
    subtitle: (c) => `面向：${c.company || '大厂通用'} ｜ 场次 #${c.sessionId}`,
    desc: () => '三环节20题60分钟限时架构 · 破题第一问与考官音色已就绪',
    buttons: (c) => [
      { label: '🚀 立即进入考场', type: 'primary', extraClass: 'launch-btn', handler: 'launchInterview', payload: c.sessionId },
    ],
  },
  sign_in: {
    cardClass: 'signin-action-card',
    badgeClass: 'signin-badge',
    badge: '✨ 每日学情打卡 · 积分奖励',
    subBadge: () => '+10 积分 / 天',
    iconClass: 'signin-icon',
    emoji: '🪙',
    metaClass: 'signin-meta',
    titleClass: 'signin-title',
    descClass: 'signin-desc',
    title: (_c, ctx) => (ctx.actionDone.today_signed ? '🎉 今日已完成打卡签到！' : '坚持学情打卡，学分兑好礼'),
    desc: (_c, ctx) => (ctx.actionDone.today_signed
      ? '今日 +10 学分已到账，连续打卡更有惊喜加成'
      : '每天打卡领取 10 积分，购课可直接抵扣现金或兑换优惠券'),
    buttons: (_c, ctx) => [
      {
        label: ctx.actionDone.today_signed ? '✅ 今日已签到' : '✨ 一键打卡签到 (+10分)',
        type: 'warning',
        loading: Boolean(ctx.actionLoading.signing_in),
        disabled: Boolean(ctx.actionDone.today_signed),
        handler: 'signIn',
      },
      {
        label: ctx.actionDone[`${ctx.messageId}_claim`] ? '✅ 已领券' : '🎁 顺手领优惠券',
        type: 'danger',
        plain: true,
        loading: Boolean(ctx.actionLoading[`${ctx.messageId}_claim`]),
        disabled: Boolean(ctx.actionDone[`${ctx.messageId}_claim`]),
        handler: 'claimAllCoupons',
      },
      { label: '🌟 积分明细', type: 'info', plain: true, route: '/personal/main/myIntegral' },
    ],
  },
  resume_diagnose: {
    cardClass: 'resume-action-card',
    badgeClass: 'resume-badge',
    badge: '📄 AI 简历深度诊断',
    subBadge: (c) => `契合度 ${c.matchScore || 80} 分`,
    subBadgeClass: 'score-badge',
    iconClass: 'resume-icon',
    icon: 'Document',
    metaClass: 'resume-meta',
    titleClass: 'resume-title',
    descClass: 'resume-desc',
    title: (c) => c.fileName || '我的简历',
    desc: (c) => `对标岗位：${c.targetJob || '技术研发'} ｜ 真实项目与高并发深挖`,
    buttons: () => [
      { label: '📄 查看完整诊断报告', type: 'primary', route: '/personal/main/myResume' },
      { label: '🎯 发起针对性模拟面试', type: 'success', plain: true, route: '/interview/index' },
    ],
  },
  resume_upload: {
    cardClass: 'resume-action-card',
    badgeClass: 'resume-badge',
    badge: '📄 简历诊断 · 待上传',
    iconClass: 'resume-icon',
    icon: 'Document',
    metaClass: 'resume-meta',
    titleClass: 'resume-title',
    descClass: 'resume-desc',
    title: () => '尚未关联个人求职简历',
    desc: () => '上传 PDF/Word 简历，解锁 AI 真实经历提取、契合度量化与对标深挖',
    buttons: () => [
      { label: '📤 前往上传简历', type: 'primary', route: '/personal/main/myResume' },
    ],
  },
  continue_learning: {
    cardClass: 'learning-action-card',
    badgeClass: 'learning-badge',
    badge: '📚 学伴学习进度接力',
    subBadge: () => '实时课表同步',
    iconClass: 'learning-icon',
    icon: 'Reading',
    metaClass: 'learning-meta',
    titleClass: 'learning-title',
    descClass: 'learning-desc',
    title: () => '我的个人课表与在学进度',
    desc: () => '下方实时展示您在学课程，支持一键无缝续播上次进度',
    buttons: (_c, ctx) => [
      {
        label: '🔄 刷新在学课程',
        type: 'primary',
        plain: true,
        loading: Boolean(ctx.actionLoading[`${ctx.messageId}_load`]),
        handler: 'loadLearning',
      },
      { label: '📖 全部课表', type: 'primary', route: '/personal/main/myClass' },
      { label: '🔍 发现更多课程', type: 'info', plain: true, route: '/search/index' },
    ],
  },
  interview_report: {
    cardClass: 'interview-action-card',
    badgeClass: 'interview-badge',
    badge: '📊 面试复盘 · 成绩单',
    subBadge: (c) => `综合得分 ${c.score || 82} 分`,
    subBadgeClass: 'score-badge',
    iconClass: 'interview-icon',
    icon: 'Trophy',
    metaClass: 'interview-meta',
    titleClass: 'interview-title',
    descClass: 'interview-desc',
    title: (c) => `【${c.company || '大厂通用'}】${c.targetJob || '技术开发工程师'}`,
    desc: (c) => `场次 #${c.sessionId} ｜ ${c.status === 2 ? '考核已完成' : '考核进行中'} ｜ STAR 评价已就绪`,
    buttons: (c) => [
      { label: '📈 查看完整复盘大屏', type: 'primary', route: `/interview/report/${c.sessionId}` },
      { label: '🎯 进入面试大厅', type: 'danger', plain: true, route: '/interview/index' },
    ],
  },
  order_manage: {
    cardClass: 'order-action-card',
    badgeClass: 'order-badge',
    badge: '📦 订单与交易中枢',
    subBadge: () => '支持对话内直办',
    iconClass: 'order-icon',
    icon: 'Wallet',
    metaClass: 'order-meta',
    titleClass: 'order-title',
    descClass: 'order-desc',
    title: () => '我的课程订单与售后管理',
    desc: () => '支持直接在对话内查看近期订单、取消待付款订单、去支付或申请退款/开票',
    buttons: (_c, ctx) => [
      {
        label: '🔄 刷新最近订单',
        type: 'warning',
        plain: true,
        loading: Boolean(ctx.actionLoading[`${ctx.messageId}_load`]),
        handler: 'loadOrders',
      },
      { label: '📦 全部订单大厅', type: 'primary', route: '/personal/main/myOrder' },
      { label: '🛒 我的购物车', type: 'info', plain: true, route: '/pay/carts' },
    ],
  },
  coupon_center: {
    cardClass: 'coupon-action-card',
    badgeClass: 'coupon-badge',
    badge: '🎟️ 优惠券与专属福利',
    subBadge: () => '对话内一键领券',
    iconClass: 'coupon-icon',
    icon: 'Tickets',
    metaClass: 'coupon-meta',
    titleClass: 'coupon-title',
    descClass: 'coupon-desc',
    title: (c) => (c.exchangeCode ? `兑换码：${c.exchangeCode}` : '平台新人减免与限时折扣券'),
    desc: () => '支持一键代领全部可用好券或输入兑换码直接兑券，结算时自动抵扣现金',
    buttons: (c, ctx) => {
      const btns = []
      if (c.exchangeCode) {
        const exKey = `${ctx.messageId}_exchange`
        btns.push({
          label: ctx.actionDone[exKey] ? '✅ 已兑换成功' : `🎟️ 立即兑换 (${c.exchangeCode})`,
          type: 'danger',
          loading: Boolean(ctx.actionLoading[exKey]),
          disabled: Boolean(ctx.actionDone[exKey]),
          handler: 'exchangeCoupon',
        })
      }
      const claimKey = `${ctx.messageId}_claim`
      btns.push({
        label: ctx.actionDone[claimKey] ? '✅ 可领好券已入包' : '🎁 一键领全部可领券',
        type: 'danger',
        plain: Boolean(c.exchangeCode),
        loading: Boolean(ctx.actionLoading[claimKey]),
        disabled: Boolean(ctx.actionDone[claimKey]),
        handler: 'claimAllCoupons',
      })
      btns.push({ label: '🎟️ 我的卡券包', type: 'info', plain: true, route: '/personal/main/myCoupon' })
      return btns
    },
  },
  cart_view: {
    cardClass: 'cart-action-card',
    badgeClass: 'cart-badge',
    badge: '🛒 我的购物车清单',
    subBadge: () => '实时明细管理',
    iconClass: 'cart-icon',
    icon: 'ShoppingCart',
    metaClass: 'cart-meta',
    titleClass: 'cart-title',
    descClass: 'cart-desc',
    title: () => '待结算课程与抢购通道',
    desc: () => '支持直接在下方移除课程、清空购物车或一键进入结算台',
    buttons: (_c, ctx) => [
      {
        label: '🔄 刷新购物车',
        type: 'info',
        plain: true,
        loading: Boolean(ctx.actionLoading[`${ctx.messageId}_load`]),
        handler: 'loadCart',
      },
      {
        label: '🗑️ 一键清空',
        type: 'danger',
        plain: true,
        loading: Boolean(ctx.actionLoading[`${ctx.messageId}_clear_cart`]),
        handler: 'clearCart',
      },
      { label: '💳 前往结算台', type: 'success', route: '/pay/carts' },
    ],
  },
  exam_query: {
    cardClass: 'exam-action-card',
    badgeClass: 'exam-badge',
    badge: '📝 学情考试与测验',
    subBadge: () => '成绩与错题',
    iconClass: 'exam-icon',
    icon: 'Document',
    metaClass: 'exam-meta',
    titleClass: 'exam-title',
    descClass: 'exam-desc',
    title: () => '期末考核、随堂小测与实战答卷',
    desc: () => '查阅专属考试成绩单与深度错题解析，夯实理论盲区',
    buttons: () => [
      { label: '📝 我的考试中心', type: 'primary', route: '/personal/main/myExam' },
      { label: '🧠 错题本闪卡', type: 'warning', plain: true, route: '/personal/main/mistakeBook' },
    ],
  },
  note_quick: {
    cardClass: 'note-action-card',
    badgeClass: 'note-badge',
    badge: '📒 随堂速记与知识库',
    subBadge: () => '个人私密空间',
    iconClass: 'note-icon',
    icon: 'Notebook',
    metaClass: 'note-meta',
    titleClass: 'note-title',
    descClass: 'note-desc',
    title: (c) => c.noteContent || '个人随堂技术笔记本',
    desc: () => '支持直接说「帮我记笔记：内容」自动入库，沉淀个人技术心得',
    buttons: (c, ctx) => {
      const btns = []
      if (c.noteContent) {
        const key = `${ctx.messageId}_note`
        btns.push({
          label: ctx.actionDone[key] ? '✅ 已存入笔记本' : '💾 一键存入我的笔记',
          type: 'primary',
          loading: Boolean(ctx.actionLoading[key]),
          disabled: Boolean(ctx.actionDone[key]),
          handler: 'saveNote',
        })
      }
      btns.push({ label: '📖 打开笔记本大厅', type: 'info', plain: true, route: '/notes/index' })
      return btns
    },
  },
  points_ranking: {
    cardClass: 'points-action-card',
    badgeClass: 'points-badge',
    badge: '🏆 赛季天梯榜 · 积分资产',
    subBadge: () => '实时学分查询',
    iconClass: 'points-icon',
    icon: 'Medal',
    metaClass: 'points-meta',
    titleClass: 'points-title',
    descClass: 'points-desc',
    title: () => '学霸天梯竞技榜与个人学分',
    desc: () => '每日打卡、答题与完课均可赚取学分并在购课时抵现',
    buttons: (_c, ctx) => [
      {
        label: ctx.actionDone.today_signed ? '✅ 今日已签到' : '✨ 立即签到领分',
        type: 'warning',
        loading: Boolean(ctx.actionLoading.signing_in),
        disabled: Boolean(ctx.actionDone.today_signed),
        handler: 'signIn',
      },
      { label: '🏆 学霸天梯榜', type: 'primary', plain: true, route: '/points/index' },
      { label: '🌟 积分明细', type: 'info', plain: true, route: '/personal/main/myIntegral' },
    ],
  },
  learning_portrait: {
    cardClass: 'portrait-action-card',
    badgeClass: 'portrait-badge',
    badge: '📊 学员画像 · 技能雷达',
    subBadge: () => '六维动态推演',
    iconClass: 'portrait-icon',
    icon: 'Reading',
    metaClass: 'portrait-meta',
    titleClass: 'portrait-title',
    descClass: 'portrait-desc',
    title: () => '多维能力模型与知识图谱',
    desc: () => '根据日常学习实训、真题测评与面试评级实时自适应校准',
    buttons: () => [
      { label: '📊 查看完整能力画像', type: 'primary', route: '/personal/main/overview' },
      { label: '🚀 查看多智能体进阶路线', type: 'success', plain: true, route: '/main/index' },
    ],
  },
  notifications_hub: {
    cardClass: 'notify-action-card',
    badgeClass: 'notify-badge',
    badge: '🔔 站内消息与复习提醒',
    subBadge: () => '支持一键已读',
    iconClass: 'notify-icon',
    icon: 'Bell',
    metaClass: 'notify-meta',
    titleClass: 'notify-title',
    descClass: 'notify-desc',
    title: () => '个人站内通知与学情提醒',
    desc: () => '可直接在对话中查收最新未读通知、全部标为已读或触发艾宾浩斯复习提醒',
    buttons: (_c, ctx) => {
      const readKey = `${ctx.messageId}_read_all`
      const remindKey = `${ctx.messageId}_remind`
      return [
        {
          label: ctx.actionDone[readKey] ? '✅ 已全部标为已读' : '✅ 全部标为已读',
          type: 'primary',
          loading: Boolean(ctx.actionLoading[readKey]),
          disabled: Boolean(ctx.actionDone[readKey]),
          handler: 'markAllRead',
        },
        {
          label: ctx.actionDone[remindKey] ? '✅ 复习提醒已发' : '🔔 触发复习提醒',
          type: 'warning',
          plain: true,
          loading: Boolean(ctx.actionLoading[remindKey]),
          disabled: Boolean(ctx.actionDone[remindKey]),
          handler: 'triggerRemind',
        },
        { label: '📬 消息中心', type: 'info', plain: true, route: '/personal/main/myMessage' },
      ]
    },
  },
  mistake_review: {
    cardClass: 'mistake-action-card',
    badgeClass: 'mistake-badge',
    badge: '🧠 错题本闪卡 · 艾宾浩斯复习',
    subBadge: () => '智能防遗忘',
    iconClass: 'mistake-icon',
    icon: 'Collection',
    metaClass: 'mistake-meta',
    titleClass: 'mistake-title',
    descClass: 'mistake-desc',
    title: () => '错题本沉淀与记忆衰减复习调度',
    desc: () => '一键将掌握度薄弱题同步进错题本，按艾宾浩斯临界点精准刷闪卡',
    buttons: (_c, ctx) => {
      const syncKey = `${ctx.messageId}_sync_mistakes`
      return [
        {
          label: ctx.actionDone[syncKey] ? '✅ 已同步薄弱题' : '🔄 同步薄弱题到错题本',
          type: 'primary',
          loading: Boolean(ctx.actionLoading[syncKey]),
          disabled: Boolean(ctx.actionDone[syncKey]),
          handler: 'syncMistakes',
        },
        { label: '🧠 错题与闪卡', type: 'warning', plain: true, route: '/personal/main/mistakeBook' },
        { label: '📈 复习曲线', type: 'info', plain: true, route: '/personal/main/myMastery' },
      ]
    },
  },
  membership_invoice: {
    cardClass: 'vip-action-card',
    badgeClass: 'vip-badge',
    badge: '💎 会员权益 · 配额与电子发票',
    subBadge: (c) => (c.mode === 'invoice' ? '电子发票' : 'AI 配额扩容'),
    iconClass: 'vip-icon',
    icon: 'Star',
    metaClass: 'vip-meta',
    titleClass: 'vip-title',
    descClass: 'vip-desc',
    title: (c) => (c.mode === 'invoice' ? '电子发票申请与开票记录' : '会员权益与每日 AI 调用配额'),
    desc: () => '实时展示当前会员状态、今日剩余 AI 额度与电子发票开具进度',
    buttons: () => [
      { label: '💎 会员与配额中心', type: 'warning', route: '/personal/main/membership' },
      { label: '🧾 订单与电子发票', type: 'primary', plain: true, route: '/personal/main/myOrder' },
    ],
  },
  study_plan_cert: {
    cardClass: 'cert-action-card',
    badgeClass: 'cert-badge',
    badge: '🏅 学情周报 · 证书与学习小组',
    subBadge: () => '成长闭环',
    iconClass: 'cert-icon',
    icon: 'Suitcase',
    metaClass: 'cert-meta',
    titleClass: 'cert-title',
    descClass: 'cert-desc',
    title: (c) => (c.mode === 'cert' ? '我的结课电子证书' : c.mode === 'group' ? '同方向打卡学习小组' : '个人本周学情周报与计划'),
    desc: () => '追踪每周学习时长与目标完成率，领取防伪可核验结课证书或组队打卡',
    buttons: () => [
      { label: '📅 学习计划与证书', type: 'primary', route: '/personal/main/studyPlan' },
      { label: '👥 学习小组', type: 'success', plain: true, route: '/personal/main/studyGroups' },
    ],
  },
  practice_arena: {
    cardClass: 'arena-action-card',
    badgeClass: 'arena-badge',
    badge: '🚀 全端刷题与求职实战工作台',
    subBadge: () => '一站直达',
    iconClass: 'arena-icon',
    icon: 'Cpu',
    metaClass: 'arena-meta',
    titleClass: 'arena-title',
    descClass: 'arena-desc',
    title: (c) => (PRACTICE_SUBTYPES[c.subType] || PRACTICE_SUBTYPES.question_bank).title,
    desc: (c) => (PRACTICE_SUBTYPES[c.subType] || PRACTICE_SUBTYPES.question_bank).desc,
    buttons: (c) => {
      const sub = PRACTICE_SUBTYPES[c.subType] || PRACTICE_SUBTYPES.question_bank
      return [sub.primary, sub.secondary]
    },
  },
  page_navigator: {
    cardClass: 'nav-action-card',
    badgeClass: 'nav-badge',
    badge: '🧭 智能页面穿梭通道',
    subBadge: () => '全端任意直达',
    iconClass: 'nav-icon',
    icon: 'Compass',
    metaClass: 'nav-meta',
    titleClass: 'nav-title',
    descClass: 'nav-desc',
    title: (c) => `目标页面：${c.pageTitle || '系统功能'}`,
    desc: () => '对话中即可无缝穿梭全端任意功能页面，体验高效直达',
    buttons: (c) => [
      { label: `🧭 立即前往【${c.pageTitle || '功能页'}】`, type: 'primary', route: c.targetRoute || '/main/index' },
    ],
  },
}
