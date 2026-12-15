import { describe, expect, it } from 'vitest'
import { fmtDateTime, fmtLatency, hexA, sourceLabel } from '../format'

describe('hexA', () => {
  it('6 位十六进制转 rgba', () => {
    expect(hexA('#38bdf8', 0.5)).toBe('rgba(56, 189, 248, 0.5)')
  })

  it('3 位缩写会展开', () => {
    expect(hexA('#0af', 1)).toBe('rgba(0, 170, 255, 1)')
  })

  it('非法输入原样返回，不抛错', () => {
    expect(hexA('not-a-color', 1)).toBe('not-a-color')
    expect(hexA(null, 1)).toBe(null)
  })
})

describe('sourceLabel', () => {
  it('已知来源翻译成中文，规则兜底要说清不是模型', () => {
    expect(sourceLabel('llm')).toBe('大模型')
    expect(sourceLabel('fallback')).toBe('规则诊断（未接模型 Key）')
    expect(sourceLabel('local-fallback')).toBe('规则诊断（AI 服务未连）')
  })

  it('未知来源原样返回，空值给占位符', () => {
    expect(sourceLabel('custom')).toBe('custom')
    expect(sourceLabel(undefined)).toBe('未知')
  })
})

describe('fmtDateTime', () => {
  it('把 T 换成空格并截断到秒', () => {
    expect(fmtDateTime('2026-12-15T11:04:16.123')).toBe('2026-12-15 11:04:16')
  })

  it('空值返回占位符', () => {
    expect(fmtDateTime(null)).toBe('—')
    expect(fmtDateTime('', '无')).toBe('无')
  })
})

describe('fmtLatency', () => {
  it('毫秒与秒自动切换单位', () => {
    expect(fmtLatency(320)).toBe('320ms')
    expect(fmtLatency(1500)).toBe('1.5s')
    expect(fmtLatency(null)).toBe('—')
  })
})