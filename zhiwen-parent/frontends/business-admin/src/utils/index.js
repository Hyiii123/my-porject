import { formatDateTime, formatDate, formatDuration } from '@zhiwen/shared';

const CN_REG = /([\u4e00-\u9fa5]|[\u3000-\u303F]|[\uFF00-\uFF60])/;

// 统一加权文字截断算法（中文按 1 长度，英文按 asciiWeight 计算）
const measureWeightedText = (value = '', maxLimit, asciiWeight = 0.5) => {
  let substringStr = '';
  let length = 0;
  for (const ch of String(value)) {
    length += CN_REG.test(ch) ? 1 : asciiWeight;
    if (length <= maxLimit) {
      substringStr += ch;
    }
  }
  return {
    numVal: Math.floor(Math.min(length, maxLimit)),
    val: substringStr,
    rawLength: length,
  };
};

// 文字字节数限制（中文=1，英文/数字=0.5）
export const validateTextLength = (value, maxLimitStr) => {
  const { numVal, val } = measureWeightedText(value, maxLimitStr, 0.5);
  return { numVal, val };
};

// 文字字节数限制（中英文占位均为 1）
export const validateLength = (value, maxLimitStr) => {
  const { numVal, val } = measureWeightedText(value, maxLimitStr, 1);
  return { numVal, val };
};

// 字数超出显示省略号
export const ellipsis = (value, num) => {
  if (!value) return '';
  const { rawLength } = measureWeightedText(value, num, 0.5);
  return rawLength > num ? value.slice(0, num) + '...' : value;
};

const toString = Object.prototype.toString;
export const is = (val, type) => toString.call(val) === `[object ${type}]`;
export const isNumber = (val) => is(val, 'Number');

export function buildShortUUID(prefix = '') {
  const random = Math.floor(Math.random() * 1000000000);
  return `${prefix}_${random}1${Date.now()}`;
}

export function removeHTMLTag(str = '') {
  return String(str)
    .replace(/<\/?[^>]*>/g, '')
    .replace(/[ | ]*\n/g, '\n')
    .replace(/ /gi, '');
}

// 秒转 HH:mm:ss（复用 @zhiwen/shared）
export const formatSeconds = (value) => formatDuration(value, { alwaysHours: true });

// 数字对应的英文字母
export const numLetter = (val) => String.fromCharCode(64 + parseInt(val, 10));

// 钱数自动补充两位小数
export function decimalsReplenish(value) {
  if (!value) return '0.00';
  return Number(value).toFixed(2);
}

// 禁止输入特殊符号
export const forbidSymbol = (val = '') =>
  String(val).replace(
    /[`~!@#$%^&*()_\-+=<>?:"{}|,.\/;'\\[\]·~！@#￥%……&*（）——\-+={}|《》？：“”【】、；‘’，。、]/g,
    ''
  );

// 只能输入正整数
export const inputNum = (val = '') => String(val).replace(/^(0+)|[^\d]+/g, '');

// 时间格式化（复用 @zhiwen/shared，保持 YYYY.MM.DD HH:mm:ss 历史展示格式）
const formatDotDateTime = (data) => (data == null ? null : formatDateTime(data, 'YYYY.MM.DD HH:mm:ss'));
export const formatTimeOrdinary = (data) => (data !== undefined ? formatDotDateTime(data) : undefined);
export const formatTime = (row, column) => formatDotDateTime(row?.[column?.property]);
export const formatYear = () => formatDate(new Date());

// input 为 number 类型，禁止输入 e / - / +
export const channelInputLimit = (e) => {
  if (e.key === 'e' || e.key === '-' || e.key === '+') {
    e.returnValue = false;
    return false;
  }
  return true;
};

// 禁止输入空格
export const channelInputKeyCode = (e) => {
  if (e.keyCode === 32) {
    e.returnValue = false;
    return false;
  }
  return true;
};
