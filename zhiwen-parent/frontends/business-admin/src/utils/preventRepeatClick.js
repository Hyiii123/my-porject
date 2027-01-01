const listenerMap = new WeakMap();

export default {
  install(app) {
    app.directive('preventReClick', {
      mounted(el, binding) {
        const handler = () => {
          if (el.disabled) return;
          el.disabled = true;
          const timer = setTimeout(() => {
            el.disabled = false;
          }, binding.value || 2000);
          el.__preventReClickTimer = timer;
        };
        listenerMap.set(el, handler);
        el.addEventListener('click', handler);
      },
      unmounted(el) {
        const handler = listenerMap.get(el);
        if (handler) {
          el.removeEventListener('click', handler);
          listenerMap.delete(el);
        }
        if (el.__preventReClickTimer) {
          clearTimeout(el.__preventReClickTimer);
          delete el.__preventReClickTimer;
        }
      },
    });
  },
};