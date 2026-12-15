import { computed, ref } from 'vue'

/**
 * 撤销 / 重做栈：只存「逆操作对」，不存整份快照。
 *
 * <p>为什么不用快照：拓扑在服务端，快照回滚要么整库覆盖（危险），
 * 要么全量重建（慢）。这里让每个业务动作自带 undo/redo 闭包，
 * 撤销就是把它反过来再调一次接口，粒度小、可控、可解释。
 *
 * <p>约定：op = { label, undo(), redo() }，两个方法都返回 Promise 或 undefined。
 */
export function useUndoRedo(limit = 30) {
  const undoStack = ref([])
  const redoStack = ref([])

  const canUndo = computed(() => undoStack.value.length > 0)
  const canRedo = computed(() => redoStack.value.length > 0)
  const undoLabel = computed(() => (canUndo.value ? undoStack.value[undoStack.value.length - 1].label : ''))
  const redoLabel = computed(() => (canRedo.value ? redoStack.value[redoStack.value.length - 1].label : ''))

  function push(op) {
    if (!op || typeof op.undo !== 'function' || typeof op.redo !== 'function') {
      throw new Error('撤销操作必须同时提供 undo() 和 redo()')
    }
    undoStack.value = [...undoStack.value, op].slice(-limit)
    redoStack.value = []
  }

  async function undo() {
    const op = undoStack.value[undoStack.value.length - 1]
    if (!op) return null
    await op.undo()
    undoStack.value = undoStack.value.slice(0, -1)
    redoStack.value = [...redoStack.value, op].slice(-limit)
    return op.label
  }

  async function redo() {
    const op = redoStack.value[redoStack.value.length - 1]
    if (!op) return null
    await op.redo()
    redoStack.value = redoStack.value.slice(0, -1)
    undoStack.value = [...undoStack.value, op].slice(-limit)
    return op.label
  }

  function clear() {
    undoStack.value = []
    redoStack.value = []
  }

  return { undoStack, redoStack, canUndo, canRedo, undoLabel, redoLabel, push, undo, redo, clear }
}