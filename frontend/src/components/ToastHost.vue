<template>
  <div class="toast-host" v-if="items.length">
    <div v-for="t in items" :key="t.id" :class="['toast-item', t.type]">
      <span class="toast-text">{{ t.message }}</span>
      <button class="toast-close" title="关闭" @click="$emit('dismiss', t.id)">×</button>
    </div>
  </div>
</template>

<script setup>
defineProps({
  items: { type: Array, default: () => [] }
})
defineEmits(['dismiss'])
</script>

<style scoped>
.toast-host {
  position: absolute;
  top: 14px;
  left: 50%;
  transform: translateX(-50%);
  display: flex;
  flex-direction: column;
  gap: 8px;
  z-index: 60;
  pointer-events: none;
}

.toast-item {
  pointer-events: auto;
  display: flex;
  align-items: flex-start;
  gap: 10px;
  min-width: 220px;
  max-width: 520px;
  padding: 9px 11px;
  border-radius: 6px;
  font-size: 12.5px;
  line-height: 1.5;
  color: #e4e6ea;
  background: #16191e;
  border: 1px solid #2f343b;
  border-left: 2px solid #4c8dff;
  box-shadow: 0 8px 20px rgba(0, 0, 0, 0.4);
}

.toast-item.success {
  border-left-color: #3fb950;
}

.toast-item.warn {
  border-left-color: #d29922;
}

.toast-item.error {
  border-left-color: #f85149;
}

.toast-text {
  flex: 1;
  word-break: break-word;
  white-space: pre-wrap;
}

.toast-close {
  background: transparent;
  border: none;
  color: #94a3b8;
  font-size: 16px;
  line-height: 1;
  cursor: pointer;
  padding: 0 2px;
}

.toast-close:hover {
  color: #e2e8f0;
}
</style>