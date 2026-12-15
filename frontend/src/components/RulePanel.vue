<template>
  <div class="mask" @pointerdown.self="$emit('close')">
    <div class="panel">
      <div class="head">
        <b>校验规则阈值</b>
        <span class="meta">开关 / 权重 / 级别 / 阈值，改完下一次校验立即生效</span>
        <button class="x" @click="$emit('close')">关闭</button>
      </div>

      <div v-if="loading" class="hint">加载中…</div>
      <div v-else-if="error" class="err">{{ error }}</div>

      <div v-else class="body">
        <div class="row head-row">
          <span>规则</span><span>启用</span><span>权重</span><span>级别</span><span>阈值参数(JSON)</span><span></span>
        </div>
        <div v-for="r in rules" :key="r.code" class="row" :class="{ off: !r.enabled }">
          <span class="name">
            <b>{{ r.code }}</b>
            <span class="meta">{{ r.name }}</span>
          </span>
          <label class="switch">
            <input type="checkbox" v-model="r.enabled" @change="markDirty(r)" />
            <span></span>
          </label>
          <input class="num" type="number" min="0" max="5" step="0.1" v-model.number="r.weight" @input="markDirty(r)" />
          <select class="sel" v-model="r.severity" @change="markDirty(r)">
            <option value="ERROR">错误</option>
            <option value="WARN">警告</option>
            <option value="INFO">提示</option>
          </select>
          <input class="params" type="text" v-model="r.params" @input="markDirty(r)" placeholder="{}" />
          <button class="save" :disabled="!dirty[r.code] || saving[r.code]" @click="save(r)">
            {{ saving[r.code] ? '保存中' : dirty[r.code] ? '保存' : '已同步' }}
          </button>
        </div>
        <p class="meta tip">
          R04/R05/R06 支持 <code>tolerance</code>（默认 1.0，1.2 = 允许 20% 超配）；R13 支持
          <code>retryThreshold</code>（默认 3）与 <code>totalWaitMs</code>（默认 5000）。
          权重 0–5；级别覆盖只影响提示与扣分，不改规则逻辑。
        </p>
      </div>
    </div>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import * as api from '../api'

const emit = defineEmits(['close', 'changed'])

const rules = ref([])
const loading = ref(false)
const error = ref('')
const dirty = reactive({})
const saving = reactive({})

function markDirty(rule) {
  dirty[rule.code] = true
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    const res = await api.listRules()
    rules.value = (res.data || []).map((r) => ({ ...r, params: r.params || '{}' }))
    Object.keys(dirty).forEach((k) => delete dirty[k])
  } catch (e) {
    error.value = '加载规则失败：' + (e?.response?.data?.message || e.message)
  } finally {
    loading.value = false
  }
}

async function save(rule) {
  let params = {}
  const text = String(rule.params || '').trim()
  if (text && text !== '{}') {
    try {
      const parsed = JSON.parse(text)
      if (typeof parsed !== 'object' || Array.isArray(parsed)) throw new Error('必须是对象')
      // 后端按 Map<String,String> 收，统一转成字符串值
      params = Object.fromEntries(Object.entries(parsed).map(([k, v]) => [k, String(v)]))
    } catch (e) {
      error.value = `${rule.code} 的阈值参数不是合法 JSON：${e.message}`
      return
    }
  }
  saving[rule.code] = true
  error.value = ''
  try {
    const res = await api.updateRule(rule.code, {
      enabled: rule.enabled,
      weight: Number(rule.weight),
      severity: rule.severity,
      params,
      note: rule.note || ''
    })
    Object.assign(rule, { ...res.data, params: res.data.params || '{}' })
    dirty[rule.code] = false
    emit('changed', res.data)
  } catch (e) {
    error.value = '保存失败：' + (e?.response?.data?.message || e.message)
  } finally {
    saving[rule.code] = false
  }
}

onMounted(load)
</script>

<style scoped>
.mask {
  position: fixed;
  inset: 0;
  background: rgba(2, 6, 23, 0.72);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 60;
}

.panel {
  width: min(1040px, 94vw);
  max-height: 84vh;
  display: flex;
  flex-direction: column;
  background: #0f172a;
  border: 1px solid #1e293b;
  border-radius: 8px;
  color: #e2e8f0;
  font-size: 13px;
}

.head {
  display: flex;
  align-items: baseline;
  gap: 10px;
  padding: 14px 16px;
  border-bottom: 1px solid #1e293b;
}

.head .meta {
  color: #64748b;
  font-size: 12px;
  flex: 1;
}

.x {
  background: #1e293b;
  border: 1px solid #334155;
  color: #cbd5e1;
  border-radius: 5px;
  padding: 4px 10px;
  cursor: pointer;
}

.body {
  overflow: auto;
  padding: 8px 16px 16px;
}

.row {
  display: grid;
  grid-template-columns: 1fr 54px 72px 86px 1.2fr 76px;
  gap: 10px;
  align-items: center;
  padding: 6px 0;
  border-bottom: 1px solid #16213a;
}

.head-row {
  color: #64748b;
  font-size: 12px;
  position: sticky;
  top: 0;
  background: #0f172a;
  z-index: 1;
}

.row.off .name b {
  color: #64748b;
  text-decoration: line-through;
}

.name {
  display: flex;
  align-items: baseline;
  gap: 8px;
  min-width: 0;
}

.name .meta {
  color: #94a3b8;
  font-size: 12px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.num,
.sel,
.params {
  background: #0b1220;
  border: 1px solid #1e293b;
  border-radius: 4px;
  color: #e2e8f0;
  padding: 4px 6px;
  font-size: 12px;
  width: 100%;
}

.params {
  font-family: Consolas, monospace;
}

.save {
  background: #1e293b;
  border: 1px solid #334155;
  color: #cbd5e1;
  border-radius: 4px;
  padding: 4px 8px;
  cursor: pointer;
  font-size: 12px;
}

.save:disabled {
  opacity: 0.55;
  cursor: default;
}

.switch {
  position: relative;
  display: inline-block;
  width: 34px;
  height: 18px;
}

.switch input {
  opacity: 0;
  width: 0;
  height: 0;
}

.switch span {
  position: absolute;
  inset: 0;
  background: #334155;
  border-radius: 9px;
  cursor: pointer;
  transition: background 0.15s;
}

.switch span::before {
  content: '';
  position: absolute;
  width: 14px;
  height: 14px;
  left: 2px;
  top: 2px;
  background: #cbd5e1;
  border-radius: 50%;
  transition: transform 0.15s;
}

.switch input:checked + span {
  background: #2563eb;
}

.switch input:checked + span::before {
  transform: translateX(16px);
  background: #fff;
}

.hint,
.tip {
  color: #64748b;
  font-size: 12px;
  padding: 10px 0;
}

.err {
  color: #f87171;
  padding: 12px 16px;
  font-size: 12px;
}

code {
  color: #93c5fd;
  background: #0b1220;
  padding: 0 4px;
  border-radius: 3px;
}
</style>