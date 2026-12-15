import { describe, expect, it, vi } from 'vitest'
import { useUndoRedo } from '../useUndoRedo'

/** 造一个可控的操作：记录调用次数 */
function makeOp(label, log) {
  return {
    label,
    undo: vi.fn(async () => log.push('undo:' + label)),
    redo: vi.fn(async () => log.push('redo:' + label))
  }
}

describe('useUndoRedo', () => {
  it('初始状态不可撤销也不可重做', () => {
    const h = useUndoRedo()
    expect(h.canUndo.value).toBe(false)
    expect(h.canRedo.value).toBe(false)
    expect(h.undoLabel.value).toBe('')
  })

  it('push 后可撤销；undo 调用逆操作并把操作移到重做栈', async () => {
    const log = []
    const h = useUndoRedo()
    h.push(makeOp('A', log))

    expect(h.canUndo.value).toBe(true)
    expect(h.undoLabel.value).toBe('A')

    const label = await h.undo()
    expect(label).toBe('A')
    expect(log).toEqual(['undo:A'])
    expect(h.canUndo.value).toBe(false)
    expect(h.canRedo.value).toBe(true)

    await h.redo()
    expect(log).toEqual(['undo:A', 'redo:A'])
    expect(h.canUndo.value).toBe(true)
  })

  it('撤销后再 push 新操作会清空重做栈（分支丢弃）', async () => {
    const log = []
    const h = useUndoRedo()
    h.push(makeOp('A', log))
    await h.undo()
    expect(h.canRedo.value).toBe(true)

    h.push(makeOp('B', log))
    expect(h.canRedo.value).toBe(false)
  })

  it('超过上限时只保留最近 N 个操作', async () => {
    const log = []
    const h = useUndoRedo(3)
    for (const name of ['A', 'B', 'C', 'D']) {
      h.push(makeOp(name, log))
    }
    expect(h.undoStack.value).toHaveLength(3)
    expect(h.undoLabel.value).toBe('D')

    await h.undo()
    await h.undo()
    await h.undo()
    expect(h.canUndo.value).toBe(false)
    // A 已被挤出栈，永远不会被撤销
    expect(log).toEqual(['undo:D', 'undo:C', 'undo:B'])
  })

  it('缺 undo/redo 的操作直接报错，避免静默失效', () => {
    const h = useUndoRedo()
    expect(() => h.push({ label: '坏的' })).toThrowError(/undo/)
  })

  it('空栈调用 undo/redo 返回 null 而不是抛错', async () => {
    const h = useUndoRedo()
    expect(await h.undo()).toBeNull()
    expect(await h.redo()).toBeNull()
  })

  it('clear 清空两个栈', async () => {
    const log = []
    const h = useUndoRedo()
    h.push(makeOp('A', log))
    await h.undo()
    h.clear()
    expect(h.canUndo.value).toBe(false)
    expect(h.canRedo.value).toBe(false)
  })
})