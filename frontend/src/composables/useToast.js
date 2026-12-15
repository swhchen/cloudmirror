import { computed, ref } from 'vue'

/**
 * 极轻量的 toast 队列：支持同时多条、自动消失、错误停留更久。
 * 只做状态管理，渲染交给 ToastHost 组件。
 */
export function useToast(options = {}) {
  const defaultDuration = options.duration ?? 2600
  const max = options.max ?? 4

  const items = ref([])
  let seq = 0
  const timers = new Map()

  function dismiss(id) {
    items.value = items.value.filter((t) => t.id !== id)
    const timer = timers.get(id)
    if (timer) {
      clearTimeout(timer)
      timers.delete(id)
    }
  }

  function push(message, type = 'info', opts = {}) {
    if (!message) return null
    const id = ++seq
    items.value = [...items.value, { id, message: String(message), type }].slice(-max)
    const duration = opts.duration ?? defaultDuration
    if (duration > 0) {
      timers.set(id, setTimeout(() => dismiss(id), duration))
    }
    return id
  }

  const info = (message, opts) => push(message, 'info', opts)
  const success = (message, opts) => push(message, 'success', opts)
  const warn = (message, opts) => push(message, 'warn', opts)
  // 报错给更长的停留时间，方便把 traceId 抄下来
  const error = (message, opts = {}) => push(message, 'error', { duration: 6000, ...opts })

  const count = computed(() => items.value.length)

  function clearAll() {
    items.value.forEach((t) => dismiss(t.id))
  }

  return { items, count, push, info, success, warn, error, dismiss, clearAll }
}