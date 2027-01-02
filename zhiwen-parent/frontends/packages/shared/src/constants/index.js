/**
 * 智问学伴全域前端通用常量与枚举 (Global Shared Constants & Enums)
 */

// 会话与鉴权（统一对齐全端 sessionStorage.getItem('token')）
export const TOKEN_NAME = 'token';
export const REFRESH_TOKEN_NAME = 'refresh_token';
export const USER_INFO_KEY = 'USER_INFO';

// 默认资源路径（使用 Vite public 目录静态资源，禁止未编译 /src/assets/ 路径）
export const DEFAULT_AVATAR = '/favicon.svg';
export const DEFAULT_COVER = '/default-cover.svg';

// 统一支持的 QQ/Foxmail 邮箱正则（对齐后端 auth 允许域名）
export const QQ_EMAIL_REGEX = /^[a-zA-Z0-9._%+-]+@(qq|vip\.qq|foxmail)\.com$/i;

// 统一 API 前缀
export const API_PREFIX = {
  COURSE: '/cs',
  LEARNING: '/ls',
  SEARCH: '/ss',
  MEDIA: '/ms',
  PROMOTION: '/prs',
  EXAM: '/es',
  TRADE: '/ts',
  USER: '/us',
  AUTH: '/as',
  CUSTOMER: '/customer'
};

// 用户身份角色
export const USER_ROLES = {
  ADMIN: 'admin',
  STUDENT: '01',
  TEACHER: '02'
};

// 模拟面试流程环节
export const INTERVIEW_ROUNDS = {
  INTRO: 1,      // 环节一：自我介绍
  BASIC: 2,      // 环节二：基础八股（支持自建题库 / 默认系统内部知识库）
  PROJECT: 3     // 环节三：项目深入剖析
};

// 订单 DB 原生状态（对应后端 TradeOrderStatus.dbCode）
export const ORDER_STATUS = {
  UNPAID: 0,
  PAID: 1,
  REFUNDING: 2,
  REFUNDED: 3,
  CLOSED: 4
};

// 订单旧版兼容状态（对应后端 TradeOrderStatus.legacyCode / status 字段）
export const LEGACY_ORDER_STATUS = {
  UNPAID: 1,
  REFUNDING: 2,
  CLOSED: 3,
  COMPLETED: 4,
  ENROLLED: 5,
  REFUNDED: 6
};

export const ORDER_STATUS_LABEL = {
  [ORDER_STATUS.UNPAID]: '待支付',
  [ORDER_STATUS.PAID]: '已支付',
  [ORDER_STATUS.REFUNDING]: '退款中',
  [ORDER_STATUS.REFUNDED]: '已退款',
  [ORDER_STATUS.CLOSED]: '已关闭'
};

export const LEGACY_ORDER_STATUS_LABEL = {
  [LEGACY_ORDER_STATUS.UNPAID]: '待支付',
  [LEGACY_ORDER_STATUS.REFUNDING]: '退款中',
  [LEGACY_ORDER_STATUS.CLOSED]: '已关闭',
  [LEGACY_ORDER_STATUS.COMPLETED]: '已完成',
  [LEGACY_ORDER_STATUS.ENROLLED]: '已报名',
  [LEGACY_ORDER_STATUS.REFUNDED]: '已退款'
};

export function resolveOrderStatusText(status, statusName, isLegacy = false) {
  if (statusName && String(statusName).trim()) return String(statusName).trim();
  const code = Number(status);
  if (Number.isNaN(code)) return '处理中';
  return (isLegacy ? LEGACY_ORDER_STATUS_LABEL[code] : ORDER_STATUS_LABEL[code]) || '处理中';
}
