/**
 * 智问学伴管理端 · 光学动效引擎（源自 B · 宣纸柔白 × 深松石青 规范）
 * 零依赖 · 纯 GPU 合成层 · 严格遵循 prefers-reduced-motion 与 pointer: fine
 */

const isReduced = () =>
  typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches
const isFinePointer = () =>
  typeof window !== 'undefined' && window.matchMedia('(hover: hover) and (pointer: fine)').matches

export function initOpticalTilt(selector = '.instrument-panel') {
  if (isReduced() || !isFinePointer()) return () => {}
  const elements = [...document.querySelectorAll(selector)]
  if (!elements.length) return () => {}

  const cleanups = elements.map((el) => {
    if (el.dataset.tiltBound) return () => {}
    el.dataset.tiltBound = '1'
    const state = { rx: 0, ry: 0, trx: 0, try: 0, vx: 0, vy: 0 }
    const stiffness = 135
    const damping = 18
    let raf = 0
    let last = 0

    const tick = (ts) => {
      if (!last) last = ts
      const dt = Math.min(0.032, (ts - last) / 1000)
      last = ts

      const ax = (state.trx - state.rx) * stiffness - state.vx * damping
      const ay = (state.try - state.ry) * stiffness - state.vy * damping
      state.vx += ax * dt
      state.vy += ay * dt
      state.rx += state.vx * dt
      state.ry += state.vy * dt

      el.style.transform = `perspective(1200px) rotateX(${state.rx.toFixed(3)}deg) rotateY(${state.ry.toFixed(3)}deg) translateZ(0)`

      const settled =
        Math.abs(state.rx - state.trx) < 0.01 &&
        Math.abs(state.ry - state.try) < 0.01 &&
        Math.abs(state.vx) < 0.02 &&
        Math.abs(state.vy) < 0.02

      if (!settled) {
        raf = requestAnimationFrame(tick)
      } else {
        raf = 0
        last = 0
        if (state.trx === 0 && state.try === 0) el.style.transform = ''
      }
    }

    const kick = () => {
      if (!raf) raf = requestAnimationFrame(tick)
    }

    const onMove = (e) => {
      const r = el.getBoundingClientRect()
      if (!r.width || !r.height) return
      const px = (e.clientX - r.left) / r.width
      const py = (e.clientY - r.top) / r.height
      state.try = (px - 0.5) * 4.5
      state.trx = (0.5 - py) * 3.8
      el.style.setProperty('--card-x', `${(px * 100).toFixed(1)}%`)
      el.style.setProperty('--card-y', `${(py * 100).toFixed(1)}%`)
      kick()
    }

    const onLeave = () => {
      state.trx = 0
      state.try = 0
      kick()
    }

    el.addEventListener('pointermove', onMove, { passive: true })
    el.addEventListener('pointerleave', onLeave, { passive: true })
    return () => {
      if (raf) cancelAnimationFrame(raf)
      el.removeEventListener('pointermove', onMove)
      el.removeEventListener('pointerleave', onLeave)
      delete el.dataset.tiltBound
    }
  })

  return () => cleanups.forEach((fn) => fn())
}

export function initMagneticButtons(selector = '.zw-btn-primary, .iaic-login-btn') {
  if (isReduced() || !isFinePointer()) return () => {}
  const cleanups = []
  document.querySelectorAll(selector).forEach((btn) => {
    if (btn.dataset.magneticBound) return
    btn.dataset.magneticBound = '1'
    const onMove = (e) => {
      const r = btn.getBoundingClientRect()
      const dx = (e.clientX - (r.left + r.width / 2)) * 0.12
      const dy = (e.clientY - (r.top + r.height / 2)) * 0.14
      btn.style.transform = `translate3d(${dx.toFixed(1)}px, ${dy.toFixed(1)}px, 0)`
    }
    const onLeave = () => {
      btn.style.transform = ''
    }
    btn.addEventListener('pointermove', onMove, { passive: true })
    btn.addEventListener('pointerleave', onLeave, { passive: true })
    cleanups.push(() => {
      btn.removeEventListener('pointermove', onMove)
      btn.removeEventListener('pointerleave', onLeave)
      delete btn.dataset.magneticBound
    })
  })
  return () => cleanups.forEach((fn) => fn())
}

export function animateNumber(targetEl, rawValue, formatter = (v) => String(Math.round(v))) {
  if (!targetEl || isReduced()) return
  const num = Number(String(rawValue).replaceAll(',', ''))
  if (!Number.isFinite(num) || num === 0) return
  const duration = 760
  const start = performance.now()
  const step = (now) => {
    const t = Math.min(1, (now - start) / duration)
    const eased = t === 1 ? 1 : 1 - Math.pow(2, -10 * t)
    targetEl.textContent = formatter(t === 1 ? num : num * eased)
    if (t < 1) requestAnimationFrame(step)
  }
  requestAnimationFrame(step)
}

export function initScrollReveals(selector = '.zw-reveal') {
  const targets = [...document.querySelectorAll(selector)]
  if (!targets.length) return () => {}
  if (isReduced()) {
    targets.forEach((el) => el.classList.add('is-revealed'))
    return () => {}
  }

  targets.forEach((el) => {
    if (!el.classList.contains('is-revealed')) {
      el.classList.add('is-pending-reveal')
    }
  })

  const io = new IntersectionObserver(
    (entries) => {
      for (const e of entries) {
        if (e.isIntersecting) {
          e.target.classList.remove('is-pending-reveal')
          e.target.classList.add('is-revealed')
          io.unobserve(e.target)
        }
      }
    },
    { rootMargin: '0px 0px -6% 0px', threshold: 0.05 }
  )
  targets.forEach((el) => io.observe(el))
  return () => io.disconnect()
}
