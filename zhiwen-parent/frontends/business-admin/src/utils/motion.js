/**
 * 智问学伴管理端光学动效入口（复用 @zhiwen/shared 统一引擎，适配管理端轻柔幅值参数）
 */
import {
  initOpticalTilt as baseOpticalTilt,
  initMagneticButtons as baseMagneticButtons,
  initScrollReveals as baseScrollReveals,
  animateNumber,
} from '@zhiwen/shared';

export { animateNumber };

export const initOpticalTilt = (selector = '.instrument-panel') =>
  baseOpticalTilt(selector, { maxY: 4.5, maxX: 3.8 });

export const initMagneticButtons = (selector = '.zw-btn-primary, .iaic-login-btn') =>
  baseMagneticButtons(selector, { factorX: 0.12, factorY: 0.14 });

export const initScrollReveals = (selector = '.zw-reveal') =>
  baseScrollReveals(selector, { threshold: 0.05 });
