<template>
  <div class="empty-canvas">
    <div class="ec-icon">◇</div>
    <div class="ec-title">画布还是空的</div>
    <p class="ec-desc">从左侧节点库点一个类型开始装配，或者导入一份拓扑 JSON 快速搭好整套系统。</p>
    <div class="ec-actions">
      <button class="primary" @click="$emit('import')">导入拓扑 JSON</button>
      <button @click="$emit('add-host')">先放一台宿主机</button>
    </div>
    <p class="ec-hint">
      快捷键：<b>[</b> 收起节点库 · <b>]</b> 收起属性 · <b>Delete</b> 删除选中 · <b>Ctrl+Z</b> 撤销
    </p>
  </div>
</template>

<script setup>
defineEmits(['import', 'add-host'])
</script>

<style scoped>
.empty-canvas {
  position: absolute;
  left: 50%;
  top: 46%;
  transform: translate(-50%, -50%);
  width: 340px;
  padding: 22px 24px;
  text-align: center;
  border-radius: 14px;
  background: rgba(15, 23, 42, 0.82);
  border: 1px dashed rgba(148, 163, 184, 0.45);
  color: #cbd5e1;
  backdrop-filter: blur(4px);
}

.ec-icon {
  font-size: 26px;
  color: #38bdf8;
  opacity: 0.9;
}

.ec-title {
  margin-top: 6px;
  font-size: 15px;
  font-weight: 600;
  color: #e2e8f0;
}

.ec-desc {
  margin: 8px 0 14px;
  font-size: 12.5px;
  line-height: 1.6;
  color: #94a3b8;
}

.ec-actions {
  display: flex;
  gap: 8px;
  justify-content: center;
  flex-wrap: wrap;
}

.ec-actions button {
  padding: 7px 12px;
  font-size: 12.5px;
  border-radius: 8px;
  border: 1px solid rgba(148, 163, 184, 0.4);
  background: rgba(30, 41, 59, 0.9);
  color: #e2e8f0;
  cursor: pointer;
}

.ec-actions button.primary {
  background: #0284c7;
  border-color: #0ea5e9;
}

.ec-actions button:hover {
  filter: brightness(1.15);
}

.ec-hint {
  margin: 14px 0 0;
  font-size: 11.5px;
  line-height: 1.7;
  color: #64748b;
}

.ec-hint b {
  color: #94a3b8;
}
</style>