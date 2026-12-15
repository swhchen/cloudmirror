/** 通用格式化 / 颜色工具（纯函数，便于单测） */

/** #rrggbb → rgba(r, g, b, a)；非法输入原样返回，避免整块画布因一个颜色崩掉 */
export function hexA(hex, alpha = 1) {
  if (typeof hex !== 'string' || !/^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6})$/.test(hex)) {
    return hex
  }
  let c = hex.slice(1)
  if (c.length === 3) {
    c = c.split('').map((ch) => ch + ch).join('')
  }
  const r = parseInt(c.substring(0, 2), 16)
  const g = parseInt(c.substring(2, 4), 16)
  const b = parseInt(c.substring(4, 6), 16)
  return `rgba(${r}, ${g}, ${b}, ${alpha})`
}

/** AI 诊断来源的中文标签：规则兜底必须说清楚，不能冒充模型结论 */
export function sourceLabel(source) {
  const map = {
    llm: '大模型',
    fallback: '规则诊断（未接模型 Key）',
    'local-fallback': '规则诊断（AI 服务未连）'
  }
  return map[source] || source || '未知'
}

/** 后端返回的 ISO 时间 → 本地可读格式；空值返回占位符 */
export function fmtDateTime(value, placeholder = '—') {
  if (!value) return placeholder
  const text = String(value).replace('T', ' ')
  return text.length > 19 ? text.slice(0, 19) : text
}

/** 毫秒耗时 → 人类可读（1.2s / 320ms） */
export function fmtLatency(ms) {
  if (ms === null || ms === undefined || Number.isNaN(Number(ms))) return '—'
  const v = Number(ms)
  return v >= 1000 ? (v / 1000).toFixed(1) + 's' : Math.round(v) + 'ms'
}