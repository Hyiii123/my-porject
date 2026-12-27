/**
 * 智问学伴统一光学动效引擎（Portal & Business-Admin 共享）
 * 零依赖 · 纯 GPU 合成层 · 严格遵循 prefers-reduced-motion 与 pointer: fine
 */

export const isReducedMotion = () =>
  typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches;

export const isFinePointer = () =>
  typeof window !== 'undefined' && window.matchMedia('(hover: hover) and (pointer: fine)').matches;

/**
 * 1. 弹簧阻尼 3D 光学云台倾斜 + 镜面高光追踪
 */
export function initOpticalTilt(
  selector = '.instrument-panel',
  { maxY = 5.8, maxX = 4.6, stiffness = 135, damping = 18 } = {}
) {
  if (isReducedMotion() || !isFinePointer()) return () => {};
  const elements = [...document.querySelectorAll(selector)];
  if (!elements.length) return () => {};

  const cleanups = elements.map((el) => {
    if (el.dataset.tiltBound) return () => {};
    el.dataset.tiltBound = '1';
    const state = { rx: 0, ry: 0, trx: 0, try: 0, vx: 0, vy: 0 };
    let raf = 0;
    let last = 0;

    const tick = (ts) => {
      if (!last) last = ts;
      const dt = Math.min(0.032, (ts - last) / 1000);
      last = ts;

      const ax = (state.trx - state.rx) * stiffness - state.vx * damping;
      const ay = (state.try - state.ry) * stiffness - state.vy * damping;
      state.vx += ax * dt;
      state.vy += ay * dt;
      state.rx += state.vx * dt;
      state.ry += state.vy * dt;

      el.style.transform = `perspective(1200px) rotateX(${state.rx.toFixed(3)}deg) rotateY(${state.ry.toFixed(3)}deg) translateZ(0)`;

      const settled =
        Math.abs(state.rx - state.trx) < 0.01 &&
        Math.abs(state.ry - state.try) < 0.01 &&
        Math.abs(state.vx) < 0.02 &&
        Math.abs(state.vy) < 0.02;

      if (!settled) {
        raf = requestAnimationFrame(tick);
      } else {
        raf = 0;
        last = 0;
        if (state.trx === 0 && state.try === 0) el.style.transform = '';
      }
    };

    const kick = () => {
      if (!raf) raf = requestAnimationFrame(tick);
    };

    const onMove = (e) => {
      const r = el.getBoundingClientRect();
      if (!r.width || !r.height) return;
      const px = (e.clientX - r.left) / r.width;
      const py = (e.clientY - r.top) / r.height;
      state.try = (px - 0.5) * maxY;
      state.trx = (0.5 - py) * maxX;
      el.style.setProperty('--card-x', `${(px * 100).toFixed(1)}%`);
      el.style.setProperty('--card-y', `${(py * 100).toFixed(1)}%`);
      kick();
    };

    const onLeave = () => {
      state.trx = 0;
      state.try = 0;
      kick();
    };

    el.addEventListener('pointermove', onMove, { passive: true });
    el.addEventListener('pointerleave', onLeave, { passive: true });
    return () => {
      if (raf) cancelAnimationFrame(raf);
      el.removeEventListener('pointermove', onMove);
      el.removeEventListener('pointerleave', onLeave);
      delete el.dataset.tiltBound;
    };
  });

  return () => cleanups.forEach((fn) => fn());
}

/**
 * 2. 弹簧磁吸微交互按钮
 */
export function initMagneticButtons(
  selector = '.zw-btn-primary, .nav-cta-pill, .btn-cta-primary',
  { factorX = 0.14, factorY = 0.16 } = {}
) {
  if (isReducedMotion() || !isFinePointer()) return () => {};
  const cleanups = [];
  document.querySelectorAll(selector).forEach((btn) => {
    if (btn.dataset.magneticBound) return;
    btn.dataset.magneticBound = '1';

    const onMove = (e) => {
      const r = btn.getBoundingClientRect();
      const dx = (e.clientX - (r.left + r.width / 2)) * factorX;
      const dy = (e.clientY - (r.top + r.height / 2)) * factorY;
      btn.style.transform = `translate3d(${dx.toFixed(1)}px, ${dy.toFixed(1)}px, 0)`;
    };
    const onLeave = () => {
      btn.style.transform = '';
    };

    btn.addEventListener('pointermove', onMove, { passive: true });
    btn.addEventListener('pointerleave', onLeave, { passive: true });
    cleanups.push(() => {
      btn.removeEventListener('pointermove', onMove);
      btn.removeEventListener('pointerleave', onLeave);
      delete btn.dataset.magneticBound;
    });
  });
  return () => cleanups.forEach((fn) => fn());
}

/**
 * 3. 共享元素滑动胶囊指示器（Compositor translate3d + width）
 */
export function createSlidingPill(container, activeSelector = '.active', pillClass = 'glide-pill') {
  if (!container) return { update() {}, destroy() {} };

  let pill = container.querySelector(':scope > .glide-pill');
  if (!pill) {
    pill = document.createElement('span');
    pill.className = pillClass;
    pill.setAttribute('aria-hidden', 'true');
    container.prepend(pill);
  }

  let hasPlaced = false;
  const update = (instant = false) => {
    const active = container.querySelector(activeSelector);
    if (!active) {
      pill.style.opacity = '0';
      return;
    }
    const cRect = container.getBoundingClientRect();
    const aRect = active.getBoundingClientRect();
    if (!aRect.width || !cRect.width) return;

    const x = aRect.left - cRect.left + container.scrollLeft;
    const y = aRect.top - cRect.top + container.scrollTop;

    if (instant || !hasPlaced || isReducedMotion()) {
      pill.style.transition = 'none';
      pill.style.inlineSize = `${aRect.width.toFixed(1)}px`;
      pill.style.blockSize = `${aRect.height.toFixed(1)}px`;
      pill.style.transform = `translate3d(${x.toFixed(1)}px, ${y.toFixed(1)}px, 0)`;
      pill.style.opacity = '1';
      requestAnimationFrame(() => {
        pill.style.transition = '';
      });
      hasPlaced = true;
    } else {
      pill.style.inlineSize = `${aRect.width.toFixed(1)}px`;
      pill.style.blockSize = `${aRect.height.toFixed(1)}px`;
      pill.style.transform = `translate3d(${x.toFixed(1)}px, ${y.toFixed(1)}px, 0)`;
      pill.style.opacity = '1';
    }
  };

  const ro = new ResizeObserver(() => update(true));
  ro.observe(container);
  requestAnimationFrame(() => update(true));

  return { update, destroy: () => ro.disconnect() };
}

/**
 * 4. 关键指标精密里程表滚数（Expo-out）
 */
export function initMetricCounters(selector = '.js-count-up') {
  if (isReducedMotion()) return () => {};
  const cells = [...document.querySelectorAll(selector)];
  if (!cells.length) return () => {};

  const parseMetric = (node) => {
    const textNode = [...node.childNodes].find((n) => n.nodeType === Node.TEXT_NODE && n.nodeValue.trim());
    if (!textNode) return null;
    const raw = textNode.nodeValue.trim();
    const m = raw.match(/^([\d,]+(?:\.\d+)?)(.*)$/);
    if (!m) return null;
    const numStr = m[1].replaceAll(',', '');
    const target = Number(numStr);
    if (!Number.isFinite(target) || target === 0) return null;
    const decimals = (numStr.split('.')[1] || '').length;
    const hasComma = m[1].includes(',');
    return { textNode, raw, target, decimals, hasComma, suffix: m[2] };
  };

  const formatNum = (val, meta) => {
    const fixed = val.toFixed(meta.decimals);
    if (!meta.hasComma) return fixed + meta.suffix;
    const [intP, decP] = fixed.split('.');
    const commaInt = intP.replace(/\B(?=(\d{3})+(?!\d))/g, ',');
    return (decP ? `${commaInt}.${decP}` : commaInt) + meta.suffix;
  };

  const io = new IntersectionObserver(
    (entries) => {
      for (const entry of entries) {
        if (!entry.isIntersecting) continue;
        io.unobserve(entry.target);
        const meta = parseMetric(entry.target);
        if (!meta) continue;
        const duration = 880;
        const start = performance.now();
        const step = (now) => {
          const t = Math.min(1, (now - start) / duration);
          const eased = t === 1 ? 1 : 1 - Math.pow(2, -10 * t);
          meta.textNode.nodeValue = t === 1 ? meta.raw : formatNum(meta.target * eased, meta);
          if (t < 1) requestAnimationFrame(step);
        };
        requestAnimationFrame(step);
      }
    },
    { threshold: 0.3 }
  );

  cells.forEach((c) => io.observe(c));
  return () => io.disconnect();
}

/**
 * 5. 单元素数字滚数（管理端仪表盘卡片复用）
 */
export function animateNumber(targetEl, rawValue, formatter = (v) => String(Math.round(v))) {
  if (!targetEl || isReducedMotion()) return;
  const num = Number(String(rawValue).replaceAll(',', ''));
  if (!Number.isFinite(num) || num === 0) return;
  const duration = 760;
  const start = performance.now();
  const step = (now) => {
    const t = Math.min(1, (now - start) / duration);
    const eased = t === 1 ? 1 : 1 - Math.pow(2, -10 * t);
    targetEl.textContent = formatter(t === 1 ? num : num * eased);
    if (t < 1) requestAnimationFrame(step);
  };
  requestAnimationFrame(step);
}

/**
 * 6. 轻量滚动揭示（IntersectionObserver，纯 transform/opacity）
 */
export function initScrollReveals(selector = '.zw-reveal', { threshold = 0.06 } = {}) {
  const targets = [...document.querySelectorAll(selector)];
  if (!targets.length) return () => {};
  if (isReducedMotion()) {
    targets.forEach((el) => el.classList.add('is-revealed'));
    return () => {};
  }

  targets.forEach((el) => {
    if (!el.classList.contains('is-revealed')) {
      el.classList.add('is-pending-reveal');
    }
  });

  const io = new IntersectionObserver(
    (entries) => {
      for (const e of entries) {
        if (e.isIntersecting) {
          e.target.classList.remove('is-pending-reveal');
          e.target.classList.add('is-revealed');
          io.unobserve(e.target);
        }
      }
    },
    { rootMargin: '0px 0px -6% 0px', threshold }
  );
  targets.forEach((el) => io.observe(el));
  return () => io.disconnect();
}
