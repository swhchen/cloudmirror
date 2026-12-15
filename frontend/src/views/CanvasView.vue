<template>
  <div class="app">
    <!-- 端口选择器（端口多于 4 个时用） -->
    <div v-if="portPicker" class="dialog-mask" @click.self="portPicker = null">
      <div class="dialog port-dialog">
        <div class="dialog-title">
          {{ portPicker.mode === 'source' ? '选择源端口' : '选择目标端口' }}
        </div>
        <div class="hint">{{ pickerNode ? pickerNode.name : '' }} · 共 {{ pickerPorts.length }} 个端口</div>
        <div class="port-list">
          <button v-for="p in pickerPorts" :key="p.id" class="port-item" @click="pickPort(p)">
            <b>{{ p.port }}</b>
            <span>{{ p.protocol }} · {{ p.scope }}</span>
            <em v-if="p.purpose">{{ p.purpose }}</em>
          </button>
        </div>
        <div class="dialog-actions">
          <button @click="portPicker = null">取消</button>
        </div>
      </div>
    </div>

    <!-- 页面内输入弹窗（避免浏览器拦截 prompt/confirm） -->
    <div v-if="dialog" class="dialog-mask" @pointerdown.self="dialog = null">
      <div class="dialog">
        <div class="dialog-title">{{ dialog.title }}</div>
        <label>{{ dialog.label }}</label>
        <input v-model="dialog.value" autofocus @keyup.enter="submitDialog" />
        <template v-if="dialog.action === 'port'">
          <label>用途（可选，例如 MySQL 协议 / 监控端口）</label>
          <input v-model="dialog.purpose" @keyup.enter="submitDialog" />
        </template>
        <div class="dialog-actions">
          <button @click="cancelDialog">取消</button>
          <button class="primary" @click="submitDialog">确定</button>
        </div>
      </div>
    </div>

    <!-- 历史推演抽屉 -->
    <div v-if="historyOpen" class="overlay" @click.self="historyOpen = false">
      <div class="history-modal">
        <header class="history-head">
          <b>推演历史</b>
          <span class="meta">共 {{ historyTotal }} 条</span>
          <div class="spacer"></div>
          <button @click="historyOpen = false">关闭</button>
        </header>

        <div class="history-tabs">
          <button :class="{ active: historyTab === 'analysis' }" @click="switchHistoryTab('analysis')">
            推演记录
          </button>
          <button :class="{ active: historyTab === 'recovery' }" @click="switchHistoryTab('recovery')">
            恢复方案
          </button>
        </div>

        <div class="history-body" v-if="historyTab === 'analysis'">
          <div class="history-list">
            <div v-for="h in historyItems" :key="h.id"
                 class="history-item"
                 :class="{ active: historyDetail && historyDetail.id === h.id }"
                 @click="loadHistoryDetail(h.id)">
              <div class="hi-time">{{ (h.analysisTime || '').replace('T', ' ') }}</div>
              <div class="hi-summary">{{ h.summary }}</div>
              <div class="hi-meta">直接 {{ h.directCount }} ｜ 间接 {{ h.indirectCount }}</div>
            </div>
            <div v-if="!historyItems.length" class="hint">还没有推演记录，先做一次「推演分析」</div>
          </div>

          <div class="history-detail">
            <div v-if="!historyDetail" class="hint">点左侧记录看详情</div>
            <template v-else>
              <div class="summary">{{ historyDetail.summary }}</div>
              <div class="hint" v-if="historyDetail.windowSeconds">时间窗：{{ historyDetail.windowSeconds }} 秒</div>
              <div class="hint" v-if="historyDetail.cascadeSummary">级联：{{ historyDetail.cascadeSummary }}</div>

              <div class="hint">故障源</div>
              <div v-for="s in historyDetail.faultSources" :key="s.faultId" class="fault">
                <b>{{ s.nodeName }}</b> · {{ s.faultType }} · {{ s.severity }}
              </div>
              <div v-if="!historyDetail.faultSources.length" class="hint">无</div>

              <div class="hint" style="margin-top: 10px">受影响节点（{{
                  historyDetail.affectedNodes.length }}）</div>
              <div v-for="a in historyDetail.affectedNodes" :key="a.nodeId" class="issue">
                <span class="sev"
                      :style="{ background: a.impactLevel === 'DIRECT' ? '#f97316' : '#eab308' }">
                  {{ a.impactLevel }}
                </span>
                <b>{{ a.nodeName }}</b>
                <span class="msg">距离 {{ a.distance }}</span>
                <span class="sug">{{ a.path.map((p) => p.nodeName).join(' → ') }}</span>
              </div>
            </template>
          </div>
        </div>

        <div class="history-body" v-else>
          <div class="history-list">
            <div v-for="p in recoveryPlans" :key="p.id"
                 class="history-item"
                 :class="{ active: recoveryDetail && recoveryDetail.id === p.id }"
                 @click="recoveryDetail = p">
              <div class="hi-time">{{ (p.createdAt || '').replace('T', ' ') }}</div>
              <div class="hi-summary">推荐：{{ p.recommendedName || '无适用策略' }}</div>
              <div class="hi-meta">{{ (p.strategies || []).length }} 个策略</div>
            </div>
            <div v-if="!recoveryPlans.length" class="hint">还没有恢复方案，先点顶部「恢复方案」</div>
          </div>

          <div class="history-detail">
            <div v-if="!recoveryDetail" class="hint">点左侧记录看策略明细</div>
            <template v-else>
              <div class="summary">{{ recoveryDetail.recommendationReason }}</div>
              <div v-for="s in recoveryDetail.strategies" :key="s.type" class="strategy">
                <div class="strategy-head">
                  <b>{{ s.name }}</b>
                  <span :class="['pill', s.applicable ? 'ok' : 'no']">{{ s.applicable ? '适用' : '不适用' }}</span>
                  <span class="score">{{ s.score }}</span>
                  <span class="meta">
                    {{ s.estimatedRecoverySeconds }}s ｜ 成本 {{ s.costLevel }} ｜ 风险 {{ s.riskLevel }}
                  </span>
                </div>
                <div class="strategy-detail" v-if="!s.applicable">{{ s.inapplicableReason }}</div>
              </div>
            </template>
          </div>
        </div>

        <footer class="history-foot" v-if="historyTab === 'analysis'">
          <button :disabled="historyPage <= 1" @click="historyPage--; loadHistory()">上一页</button>
          <span class="meta">
            第 {{ historyPage }} / {{ Math.max(1, Math.ceil(historyTotal / historySize)) }} 页
          </span>
          <button :disabled="historyPage * historySize >= historyTotal"
                  @click="historyPage++; loadHistory()">下一页</button>
        </footer>
      </div>
    </div>

    <!-- 顶栏 -->
    <header class="topbar">
      <div class="brand">云镜推演<span class="sub">故障推演台</span></div>

      <div class="tool-group">
        <select class="proj" :value="projectId" @change="onSwitchProject">
          <option v-for="p in projects" :key="p.id" :value="p.id">{{ p.name }}</option>
        </select>
        <button @click="onCreateProject">+ 新建工程</button>
        <button @click="onDeleteProject">删除工程</button>
        <button @click="autoLayout">自动布局</button>
        <button @click="exportTopology">导出</button>
        <button @click="triggerImport">导入</button>
        <input ref="fileRef" type="file" accept="application/json,.json" style="display: none"
               @change="onImportFile" />
        <span class="tool-sep"></span>
        <button class="icon-btn" :disabled="!canUndo" :title="canUndo ? '撤销：' + undoLabel : '没有可撤销的操作'"
                @click="doUndo">↶</button>
        <button class="icon-btn" :disabled="!canRedo" :title="canRedo ? '重做：' + redoLabel : '没有可重做的操作'"
                @click="doRedo">↷</button>
      </div>

      <div class="spacer"></div>

      <div class="tool-group view-group">
        <button class="icon-btn" title="缩小" @click="zoomBy(0.9)">－</button>
        <span class="zoom">{{ Math.round(view.scale * 100) }}%</span>
        <button class="icon-btn" title="放大" @click="zoomBy(1.1)">＋</button>
        <button @click="fitView">适应</button>
      </div>

      <div class="tool-group action-group">
        <button class="primary" :disabled="busy || !projectId" @click="onValidate">▶ 校验可运行性</button>
        <button :disabled="busy || !projectId" @click="onAnalyze">◎ 推演分析</button>
        <button :disabled="busy || !projectId" @click="onRecovery">✚ 恢复方案</button>
        <button :disabled="busy || !projectId" @click="onInsights">⌁ 增强分析</button>
        <button :disabled="busy || !projectId" @click="onAiDiagnose">✦ AI 诊断</button>
        <button :disabled="busy || !projectId" @click="onOpenHistory">🕘 历史</button>
        <button :disabled="busy" title="调整 13 条校验规则的开关、权重与阈值" @click="rulePanelOpen = true">⚙ 规则</button>
        <span class="tool-sep"></span>
        <button :disabled="busy || !projectId" title="生成可打印的分析报告（Ctrl+P 存 PDF）" @click="openReport">⤓ 报告</button>
        <button :disabled="busy || !projectId" title="导出全节点故障的对比实验矩阵 CSV" @click="downloadExperimentCsv">⤓ 实验</button>
      </div>
    </header>

    <div class="main">
      <!-- 左：节点库 -->
      <aside class="palette" :class="{ collapsed: !leftOpen }">
        <div class="panel-title">
          节点库
          <button class="collapse-btn" title="收起" @click="leftOpen = false">«</button>
        </div>
        <input v-model="paletteSearch" class="palette-search" placeholder="搜索节点类型…" />

        <div v-for="group in paletteGroups" :key="group.name" class="palette-group-wrap">
          <div class="palette-group">{{ group.name }}</div>
          <div class="palette-item" v-for="k in group.items" :key="k.kind" @click="addNode(k.kind)">
            <span class="dot" :style="{ background: k.color }"></span>
            <div>
              <div class="palette-label">{{ k.label }}</div>
              <div class="palette-hint">{{ k.hint }}</div>
            </div>
          </div>
        </div>

        <div class="panel-title" style="margin-top: 14px">连线模式</div>
        <select v-model="connectKind">
          <option v-for="e in EDGE_KINDS" :key="e.kind" :value="e.kind">
            {{ e.label }}（{{ e.hint }}）
          </option>
        </select>
        <div class="hint">点节点端口 → 点目标端口即可连线</div>
      </aside>

      <!-- 中：无限画布 -->
      <div class="canvas-wrap">
        <svg
          ref="svgRef"
          class="canvas"
          @wheel.prevent="onWheel"
          @pointerdown="onCanvasDown"
        >
          <defs>
            <!-- 点阵网格，比线条更干净 -->
            <pattern id="grid" width="24" height="24" patternUnits="userSpaceOnUse">
              <circle cx="1.2" cy="1.2" r="1.2" fill="#22262c" />
            </pattern>

            <!-- 按类型生成节点渐变底 -->
            <linearGradient v-for="k in NODE_KINDS" :id="'grad-' + k.kind"
                            x1="0" y1="0" x2="0" y2="1" :key="'grad-' + k.kind">
              <stop offset="0%" :stop-color="k.color" stop-opacity="0.09" />
              <stop offset="100%" :stop-color="k.color" stop-opacity="0.02" />
            </linearGradient>

            <filter id="node-shadow" x="-20%" y="-20%" width="140%" height="140%">
              <feDropShadow dx="0" dy="2" stdDeviation="3" flood-color="#000" flood-opacity="0.45" />
            </filter>
          </defs>

          <g :transform="`translate(${view.tx}, ${view.ty}) scale(${view.scale})`">
            <rect x="-200000" y="-200000" width="400000" height="400000" fill="url(#grid)" />
            <rect x="-200000" y="-200000" width="400000" height="400000" fill="transparent" />

            <!-- 连线 -->
            <g v-for="g in edgeGeoms" :key="g.id">
              <!-- 加宽的透明命中区：点得中、删得掉 -->
              <path
                class="edge-hit"
                :d="g.d"
                @pointerdown.stop="onEdgeDown(g)"
                @contextmenu.prevent.stop="openMenu($event, 'edge', g.id)"
                @pointerenter="hoverEdgeId = g.id"
                @pointerleave="hoverEdgeId = null"
              />
              <path
                :id="'edge-path-' + g.id"
                :d="g.d"
                fill="none"
                :stroke="g.problem ? '#ef4444' : g.color"
                :stroke-width="g.active ? 3 : (hoverEdgeId === g.id ? 3.2 : 2)"
                :stroke-dasharray="g.active ? '10 6' : (g.dash || null)"
                :class="{ 'edge-active': g.active, 'edge-problem': g.problem && !g.active }"
                :opacity="hoverEdgeId === g.id ? 1 : 0.9"
                pointer-events="none"
              />
              <!-- 传播路径上的流动光点 -->
              <circle v-if="g.active" r="3.5" :fill="g.color" pointer-events="none">
                <animateMotion dur="1.4s" repeatCount="indefinite" rotate="auto">
                  <mpath :href="'#edge-path-' + g.id" />
                </animateMotion>
              </circle>
              <text :x="g.mid.x" :y="g.mid.y - 4" class="edge-label"
                    :fill="g.problem ? '#ef4444' : g.color" pointer-events="none">
                {{ g.label }}
              </text>
            </g>

            <!-- 连线拖拽中的临时线 -->
            <path v-if="pending && tempPoint"
                  :d="tempEdgePath"
                  fill="none" stroke="#f59e0b" stroke-width="2"
                  stroke-dasharray="5 4" pointer-events="none" />

            <!-- 节点 -->
            <g
              v-for="n in nodes"
              :key="n.id"
              :data-node-id="n.id"
              :transform="`translate(${n.posX}, ${n.posY})`"
              @pointerdown.stop="onNodeDown($event, n)"
              @contextmenu.prevent.stop="openMenu($event, 'node', n.id)"
            >
              <rect
                :width="NODE_W" :height="NODE_H" rx="12"
                :fill="nodeFill(n)"
                :stroke="ringColor(n) || kindMeta(n.nodeKind).color"
                :stroke-width="ringColor(n) ? 2.6 : 1.3"
                filter="url(#node-shadow)"
                :class="{ 'node-fault': faultSourceIds.has(n.id), 'node-selected': selectedNode && selectedNode.id === n.id }"
              />

              <!-- 类型色条：同类节点一眼能扫出来 -->
              <rect x="0.8" y="18" width="2" :height="NODE_H - 36" rx="1"
                    :fill="kindMeta(n.nodeKind).color" opacity="0.7" pointer-events="none" />

              <!-- 图标块 -->
              <rect x="9" y="10" width="24" height="24" rx="7"
                    :fill="kindMeta(n.nodeKind).color" opacity="0.22" />
              <text :x="21" :y="28" class="node-icon" text-anchor="middle">{{ KIND_ICON[n.nodeKind] }}</text>

              <text :x="41" :y="21" class="node-name">{{ n.name }}</text>
              <text :x="41" :y="38" class="node-meta">{{ kindMeta(n.nodeKind).label }}</text>
              <text :x="41" :y="56" class="node-meta">{{ cpuLabel(n) }} / {{ memLabel(n) }}</text>

              <!-- 左侧端口（接收方） -->
              <g v-for="(p, i) in portsOf(n, 'left')" :key="'l' + p.id"
                 class="port"
                 :data-node-id="n.id"
                 :data-port-id="p.id"
                 @pointerdown.stop="onPortDown($event, n, p)">
                <circle :cx="0" :cy="22 + i * 15" r="10" fill="transparent" />
                <circle :cx="0" :cy="22 + i * 15" r="4.5"
                        :fill="p.scope === 'public' ? '#f59e0b' : '#38bdf8'"
                        stroke="#0b1220" stroke-width="1.2" />
                <text :x="10" :y="22 + i * 15 + 3.5" class="port-label left">{{ p.port }}</text>
                <title>{{ p.port }}/{{ p.protocol }}（{{ p.scope }}）{{ p.purpose ? ' · ' + p.purpose : '' }}</title>
              </g>

              <!-- 右侧端口（调用方） -->
              <g v-for="(p, i) in portsOf(n, 'right')" :key="'r' + p.id"
                 class="port"
                 :data-node-id="n.id"
                 :data-port-id="p.id"
                 @pointerdown.stop="onPortDown($event, n, p)">
                <circle :cx="NODE_W" :cy="22 + i * 15" r="10" fill="transparent" />
                <circle :cx="NODE_W" :cy="22 + i * 15" r="4.5"
                        :fill="p.scope === 'public' ? '#f59e0b' : '#38bdf8'"
                        stroke="#0b1220" stroke-width="1.2" />
                <text :x="NODE_W - 10" :y="22 + i * 15 + 3.5" class="port-label">{{ p.port }}</text>
                <title>{{ p.port }}/{{ p.protocol }}（{{ p.scope }}）{{ p.purpose ? ' · ' + p.purpose : '' }}</title>
              </g>

              <!-- 端口超过 4 个：折叠成可点击的 +N -->
              <g v-if="hiddenPortCount(n) > 0" class="port-more-btn"
                 @pointerdown.stop="openPortPicker(n, 'source')">
                <circle :cx="NODE_W" :cy="NODE_H - 10" r="10" fill="transparent" />
                <text :x="NODE_W - 10" :y="NODE_H - 8" class="port-label">+{{ hiddenPortCount(n) }}</text>
              </g>

              <!-- 选中时右上角的删除按钮（比快捷键更好找） -->
              <g v-if="selectedNode && selectedNode.id === n.id"
                 class="node-del"
                 @pointerdown.stop="onDeleteNode">
                <circle :cx="NODE_W - 3" cy="3" r="9" fill="#7f1d1d" stroke="#ef4444" stroke-width="1" />
                <text :x="NODE_W - 3" :y="7" text-anchor="middle" fill="#fff" font-size="12">×</text>
                <title>删除节点</title>
              </g>

              <text v-if="pending && pending.nodeId === n.id" :x="NODE_W + 10" :y="12" class="pending">源</text>
            </g>
          </g>
        </svg>

        <EmptyCanvas v-if="!nodes.length" @import="triggerImport" @add-host="addNode('host')" />
        <div class="legend">
          <span v-for="k in NODE_KINDS" :key="k.kind">
            <i :style="{ background: k.color }"></i>{{ k.label.split(' ')[0] }}
          </span>
        </div>
        <div class="canvas-tip">拖动空白平移 · 滚轮缩放 · 拖端口连线 · Delete 删除选中</div>
        <button v-if="!leftOpen" class="expand-btn left" title="展开节点库" @click="leftOpen = true">☰</button>
        <button v-if="!rightOpen" class="expand-btn right" title="展开属性" @click="rightOpen = true">▤</button>

        <!-- 右键菜单 -->
        <div v-if="contextMenu" class="ctx-menu"
             :style="{ left: contextMenu.x + 'px', top: contextMenu.y + 'px' }">
          <div class="ctx-title">{{ contextMenu.type === 'node' ? '节点' : '连线' }}</div>
          <button @click="menuDelete">
            🗑 删除{{ contextMenu.type === 'node' ? '节点' : '连线' }}
          </button>
          <button v-if="contextMenu.type === 'node'" @click="menuAddPort">＋ 添加端口</button>
          <button v-if="contextMenu.type === 'node'" @click="menuInjectFault">⚡ 注入故障</button>
          <button @click="contextMenu = null">取消</button>
        </div>

        <ToastHost :items="toasts" @dismiss="toaster.dismiss" />
      </div>

      <RulePanel v-if="rulePanelOpen" @close="rulePanelOpen = false" @changed="onRuleChanged" />

      <!-- 右：属性面板 -->
      <aside class="inspector" :class="{ collapsed: !rightOpen }">
        <div class="panel-title">
          属性
          <button class="collapse-btn" title="收起" @click="rightOpen = false">»</button>
        </div>

        <template v-if="selectedNode">
          <label>名称</label>
          <input v-model="selectedNode.name" />

          <label>类型</label>
          <select v-model="selectedNode.nodeKind" @change="onKindChange">
            <option v-for="k in NODE_KINDS" :key="k.kind" :value="k.kind">{{ k.label }}</option>
          </select>

          <label>型号（自动填资源）</label>
          <select v-model="selectedNode.modelId" @change="onModelChange">
            <option :value="null">不指定</option>
            <option v-for="m in modelsForKind" :key="m.id" :value="m.id">{{ m.modelName }}</option>
          </select>

          <div class="grid2">
            <div><label>CPU 核数</label><input type="number" step="0.5" v-model.number="selectedNode.cpuCores" /></div>
            <div><label>CPU 请求</label><input type="number" step="0.5" v-model.number="selectedNode.cpuRequest" /></div>
            <div><label>内存 MB</label><input type="number" v-model.number="selectedNode.memTotalMb" /></div>
            <div><label>内存请求</label><input type="number" v-model.number="selectedNode.memRequestMb" /></div>
            <div><label>磁盘 GB</label><input type="number" v-model.number="selectedNode.diskGb" /></div>
            <div><label>状态</label>
              <select v-model="selectedNode.status">
                <option value="healthy">healthy</option>
                <option value="degraded">degraded</option>
                <option value="down">down</option>
              </select>
            </div>
          </div>

          <label>端口</label>
          <div class="ports">
            <span v-for="p in selectedNode.ports" :key="p.id" class="port-chip">
              {{ p.port }}/{{ p.protocol }} <em>{{ p.scope }}</em>
            </span>
            <button class="tiny" @click="onAddPort">+ 端口</button>
          </div>

          <div class="row">
            <button class="primary" @click="onSaveNode">保存</button>
            <button class="danger" @click="onDeleteNode">删除节点</button>
          </div>

          <label>注入故障</label>
          <div class="row">
            <select v-model="faultType">
              <option value="node_down">宕机</option>
              <option value="service_unavailable">服务不可用</option>
              <option value="network_latency">网络延迟</option>
              <option value="network_unreachable">网络不可达</option>
              <option value="cpu_saturation">CPU 打满</option>
            </select>
            <button @click="onInjectFault">注入</button>
          </div>
        </template>

        <template v-else-if="selectedEdge">
          <label>连线类型</label>
          <div>{{ edgeMeta(selectedEdge.edgeKind).label }}</div>
          <label>端点</label>
          <div class="edge-ends">
            {{ nodeName(selectedEdge.sourceNodeId) }} → {{ nodeName(selectedEdge.targetNodeId) }}
          </div>

          <div class="edge-params">
            <div class="ep-title">
              链路参数
              <span class="ep-tip">推演会用到：重试放大、超时等待、熔断截断、降级吸收</span>
            </div>

            <div class="ep-grid">
              <label>延迟 ms</label>
              <input type="number" min="0" step="1" v-model.number="edgeDraft.latencyMs" />

              <label>权重</label>
              <input type="number" min="0" max="99.99" step="0.1" v-model.number="edgeDraft.weight" />

              <label>重试次数</label>
              <input type="number" min="0" max="10" step="1" v-model.number="edgeDraft.retryCount" />

              <label>调用超时 ms</label>
              <input type="number" min="0" step="100" v-model.number="edgeDraft.timeoutMs" />
            </div>

            <label class="ep-check">
              <input type="checkbox" v-model="edgeDraft.circuitOpen" />
              熔断已打开（故障不再沿这条链路传播）
            </label>
            <label class="ep-check">
              <input type="checkbox" v-model="edgeDraft.degradable" />
              可降级（有兜底，传播强度打折）
            </label>

            <div class="ep-hint" v-if="edgeWarning">{{ edgeWarning }}</div>

            <div class="row" style="margin-top: 10px">
              <button class="primary" :disabled="busy || !edgeDirty" @click="onSaveEdgeParams">
                {{ edgeDirty ? '保存参数' : '参数未改动' }}
              </button>
              <button @click="resetEdgeDraft" :disabled="!edgeDirty">还原</button>
            </div>
          </div>

          <div class="row" style="margin-top: 8px">
            <button class="danger" @click="onDeleteEdge">删除连线</button>
          </div>
        </template>

        <template v-else>
          <div class="hint">点画布上的节点或连线查看属性</div>
        </template>
      </aside>
    </div>

    <!-- 底部面板 -->
    <div class="dock" :style="{ height: dockHeight + 'px' }">
      <div class="dock-resizer" title="拖动调整高度，双击还原" @pointerdown.prevent="startDockResize"
           @dblclick="resetDockHeight"></div>
      <div class="tabs">
        <button :class="{ active: dockTab === 'problems' }" @click="dockTab = 'problems'">
          问题 {{ validation ? validation.result.items.length : 0 }}
        </button>
        <button :class="{ active: dockTab === 'faults' }" @click="dockTab = 'faults'">
          故障 {{ faults.length }}
        </button>
        <button :class="{ active: dockTab === 'analysis' }" @click="dockTab = 'analysis'">推演</button>
        <button :class="{ active: dockTab === 'recovery' }" @click="dockTab = 'recovery'">恢复方案</button>
        <button :class="{ active: dockTab === 'insights' }" @click="dockTab = 'insights'">增强</button>
        <button :class="{ active: dockTab === 'ai' }" @click="dockTab = 'ai'">AI 诊断</button>

        <div class="spacer"></div>
        <span class="status">
          节点 {{ nodes.length }} ｜ 连线 {{ edges.length }}
          <template v-if="validation">
            ｜ {{ validation.result.runnable ? '可运行' : '不可运行' }} · {{ validation.result.score }} 分
            （{{ validation.result.errorCount }} 错 / {{ validation.result.warnCount }} 警）
          </template>
        </span>
      </div>

      <div class="dock-body">
        <!-- 问题 -->
        <div v-if="dockTab === 'problems'">
          <div v-if="!validation" class="hint">点顶部「校验可运行性」生成问题清单</div>
          <div v-else>
            <div class="summary">{{ validation.result.summary }}</div>
            <div class="issue" v-for="(it, i) in validation.result.items" :key="i" @click="focusNode(it.nodeIds)">
              <span class="sev" :style="{ background: SEVERITY_COLOR[it.severity] }">{{ it.severity }}</span>
              <b>{{ it.ruleCode }}</b>
              <span class="msg">{{ it.message }}</span>
              <span class="sug">{{ it.suggestion }}</span>
            </div>
            <div v-if="!validation.result.items.length" class="hint">没有发现问题 🎉</div>
          </div>
        </div>

        <!-- 故障 -->
        <div v-if="dockTab === 'faults'">
          <div v-if="!faults.length" class="hint">还没有注入故障</div>
          <div class="fault" v-for="f in faults" :key="f.id">
            <b>{{ f.nodeName }}</b> · {{ f.faultType }} · {{ f.severity }}
            <span class="sev" :style="{ background: f.status === 'active' ? '#ef4444' : '#475569' }">{{ f.status }}</span>
            <button v-if="f.status === 'active'" class="tiny" @click="onRecoverFault(f)">恢复</button>
          </div>
        </div>

        <!-- 推演 -->
        <div v-if="dockTab === 'analysis'">
          <div v-if="!analysis" class="hint">点顶部「推演分析」计算故障波及范围</div>
          <div v-else>
            <div class="summary">{{ analysis.summary }}</div>
            <div class="issue" v-for="a in analysis.affectedNodes" :key="a.nodeId" @click="focusNode([a.nodeId])">
              <span class="sev" :style="{ background: a.impactLevel === 'DIRECT' ? '#f97316' : '#eab308' }">
                {{ a.impactLevel }}
              </span>
              <b>{{ a.nodeName }}</b>
              <span class="msg">距离 {{ a.distance }}</span>
              <span class="msg">强度 {{ a.pathStrength }}</span>
              <span v-if="a.dependencyRatio < 1" class="msg">冗余度 {{ a.dependencyRatio }}</span>
              <span v-if="a.arrivalMillis" class="msg">+{{ (a.arrivalMillis / 1000).toFixed(1) }}s</span>
              <span class="sug">{{ a.path.map(p => p.nodeName).join(' → ') }}</span>
            </div>
            <div v-if="!analysis.affectedNodes.length" class="hint">没有其它节点受影响</div>
          </div>
        </div>

        <!-- 恢复 -->
        <div v-if="dockTab === 'recovery'">
          <div v-if="!recovery" class="hint">点顶部「恢复方案」生成策略对比</div>
          <div v-else>
            <div class="summary">
              推荐：<b>{{ recovery.recommendedName || '无适用策略' }}</b> ｜ {{ recovery.recommendationReason }}
            </div>
            <div class="strategy" v-for="s in recovery.strategies" :key="s.type">
              <div class="strategy-head">
                <b>{{ s.name }}</b>
                <span :class="['pill', s.applicable ? 'ok' : 'no']">{{ s.applicable ? '适用' : '不适用' }}</span>
                <span class="score">{{ s.score }}</span>
                <span class="meta">{{ s.estimatedRecoverySeconds }}s ｜ 成本{{ s.cost }} ｜ 风险{{ s.risk }}</span>
              </div>
              <div class="strategy-detail">
                <span v-if="!s.applicable">{{ s.inapplicableReason }}</span>
                <span v-else>{{ s.advantages[0] }}</span>
              </div>
            </div>
          </div>
        </div>
        <!-- AI 诊断 -->
        <div v-if="dockTab === 'ai'">
          <div class="insight-row">
            <b>AI 服务</b>
            <span v-if="!aiStatus" class="meta">检测中…</span>
            <template v-else>
              <span :class="['chip', aiStatus.reachable ? 'ok' : 'warn']">
                {{ aiStatus.reachable ? '在线' : '离线' }}
              </span>
              <span class="meta" v-if="aiStatus.llm === 'configured'">
                模型诊断：{{ aiStatus.model }}
              </span>
              <span class="meta" v-else>
                规则诊断（未配置模型 Key，结论来自本地规则，不是大模型）
              </span>
            </template>
          </div>
          <div class="insight-row" v-if="aiResult">
            <b>来源</b>
            <span class="chip">{{ sourceLabel(aiResult.source) }}</span>
            <span class="meta">{{ aiResult.online ? '已连接 AI 服务' : '未连接 AI 服务，使用本地规则' }}</span>
          </div>
          <div class="insight-row" v-if="aiResult && (aiResult.model || aiResult.latencyMs)">
            <b>执行信息</b>
            <span class="chip" v-if="aiResult.model">{{ aiResult.model }}</span>
            <span class="meta">耗时 {{ aiResult.latencyMs }} ms</span>
            <span class="meta" v-if="aiResult.analysisId">关联推演 #{{ aiResult.analysisId }}</span>
          </div>
          <div class="insight-row" v-if="aiResult && aiResult.degradedReason">
            <b>降级原因</b>
            <span class="meta">{{ aiResult.degradedReason }}</span>
          </div>
          <pre v-if="aiResult" class="ai-text">{{ aiResult.content }}</pre>
          <div v-else class="hint">
            点顶部「✦ AI 诊断」：会带上当前故障与传播结果去问 AI；
            没启动 AI 服务（8010）时自动降级为规则诊断。
          </div>
        </div>

        <!-- 增强分析 -->
        <div v-if="dockTab === 'insights'">
          <div v-if="!insights" class="hint">点顶部「增强分析」计算关键单点 / 隔离切口 / 恢复序列</div>
          <div v-else>
            <div class="summary">{{ insights.note }}</div>
            <div class="insight-row">
              <b>关键单点</b>
              <span v-if="!insights.criticalNodes.length" class="hint">没有割点，拓扑没有单点瓶颈</span>
              <span v-for="c in insights.criticalNodes" :key="c.nodeId" class="chip"
                    @click="focusNode([c.nodeId])">
                {{ c.nodeName }}（依赖图断成 {{ c.componentsAfterRemoval }} 块）
              </span>
            </div>
            <div class="insight-row" v-if="insights.isolation">
              <b>隔离切口</b>
              <span class="chip">{{ insights.isolation.cutNodeNames.join('、') || '无需隔离' }}</span>
              <span class="meta">
                可达 {{ insights.isolation.beforeCount }} → {{ insights.isolation.afterCount }}
                （截断 {{ insights.isolation.blockedCount }}）
              </span>
            </div>
            <div class="insight-row" v-if="insights.sequence && insights.sequence.best">
              <b>恢复序列</b>
              <span class="chip">总分 {{ insights.sequence.best.score }}</span>
              <span>{{ insights.sequence.best.description }}</span>
            </div>
            <div class="insight-row" v-else-if="insights.sequence">
              <b>恢复序列</b>
              <span class="hint">{{ insights.sequence.summary }}</span>
            </div>

            <!-- Pareto 前沿：三个维度互不支配，用散点把权衡关系画出来 -->
            <div class="insight-row" v-if="paretoList.length">
              <b>Pareto 前沿</b>
              <span class="chip">{{ paretoList.length }} 个方案互不支配</span>
              <span class="meta">耗时 / 成本 / 风险三维，没有任何方案能全面压过另一个</span>
            </div>
            <div class="pareto-box" v-if="paretoList.length">
              <svg :viewBox="`0 0 ${PARETO_W} ${PARETO_H}`" class="pareto-svg"
                   role="img" aria-label="恢复方案权衡图">
                <line :x1="PARETO_PAD" :y1="PARETO_H - PARETO_PAD"
                      :x2="PARETO_W - 6" :y2="PARETO_H - PARETO_PAD" class="axis" />
                <line :x1="PARETO_PAD" y1="4" :x2="PARETO_PAD" :y2="PARETO_H - PARETO_PAD" class="axis" />
                <text :x="PARETO_W - 6" :y="PARETO_H - 8" class="axis-label" text-anchor="end">耗时 →</text>
                <text :x="PARETO_PAD + 2" y="12" class="axis-label">↑ 风险</text>
                <g v-for="p in paretoPoints" :key="p.key">
                  <circle :cx="p.x" :cy="p.y" :r="p.r" :class="['dot', { best: p.best }]" />
                  <text v-if="p.best" :x="p.x" :y="p.labelY" text-anchor="middle" class="dot-label">推荐</text>
                  <title>{{ p.label }}</title>
                </g>
              </svg>
              <div class="pareto-legend">气泡大小 = 成本；实心蓝点 = 推荐方案</div>
              <table class="pareto-table">
                <thead>
                  <tr><th>方案</th><th>耗时</th><th>成本</th><th>风险</th></tr>
                </thead>
                <tbody>
                  <tr v-for="(p, i) in paretoList" :key="i" :class="{ best: isBestPlan(p) }">
                    <td :title="p.description">{{ p.description }}</td>
                    <td>{{ p.totalSeconds }}s</td>
                    <td>{{ p.totalCostUnits }}</td>
                    <td>{{ p.totalRiskUnits }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
            <div class="insight-row" v-if="insights.cascade">
              <b>级联风险</b>
              <span class="chip">{{ insights.cascade.events.length }} 个节点被拖垮</span>
              <span class="meta">{{ insights.cascade.summary }}</span>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import * as api from '../api'
import { EDGE_KINDS, KIND_ICON, NODE_KINDS, SEVERITY_COLOR, edgeMeta, kindMeta } from '../constants/topology'
import ToastHost from '../components/ToastHost.vue'
import EmptyCanvas from '../components/EmptyCanvas.vue'
import RulePanel from '../components/RulePanel.vue'
import { useToast } from '../composables/useToast'
import { useUndoRedo } from '../composables/useUndoRedo'
import { hexA, sourceLabel } from '../utils/format'

const NODE_W = 180
const NODE_H = 76

const projects = ref([])
const projectId = ref(null)
const nodes = ref([])
const edges = ref([])
const groups = ref([])
const models = ref([])
const faults = ref([])

const view = reactive({ scale: 1, tx: 80, ty: 60 })
const svgRef = ref(null)

const selection = ref(null)
const pending = ref(null)
const hoverEdgeId = ref(null)
const tempPoint = ref(null)
const connectKind = ref('depends_on')
const leftOpen = ref(true)
const rightOpen = ref(true)
const contextMenu = ref(null)
const dialog = ref(null)
const connectDraft = ref(null)
const portPicker = ref(null)
const paletteSearch = ref('')
const fileRef = ref(null)
const dockHeight = ref(Number(localStorage.getItem('cm.dockHeight') || 190))
const dockResizing = ref(false)
let deletingEdge = false

/** 底部面板高度可拖拽（向上拖变高，双击还原） */
function startDockResize(event) {
  dockResizing.value = true
  const startY = event.clientY
  const startHeight = dockHeight.value
  const max = Math.max(240, window.innerHeight - 260)
  const onMove = (e) => {
    const next = Math.min(max, Math.max(90, startHeight + (startY - e.clientY)))
    dockHeight.value = Math.round(next)
  }
  const onUp = () => {
    dockResizing.value = false
    window.removeEventListener('pointermove', onMove)
    window.removeEventListener('pointerup', onUp)
    document.body.style.cursor = ''
    document.body.style.userSelect = ''
    localStorage.setItem('cm.dockHeight', String(dockHeight.value))
  }
  window.addEventListener('pointermove', onMove)
  window.addEventListener('pointerup', onUp)
  document.body.style.cursor = 'row-resize'
  document.body.style.userSelect = 'none'
}

function resetDockHeight() {
  dockHeight.value = 190
  localStorage.setItem('cm.dockHeight', '190')
}
const faultType = ref('node_down')

const validation = ref(null)
const analysis = ref(null)
const recovery = ref(null)
const insights = ref(null)

// ---------- Pareto 前沿可视化（耗时 × 风险 散点，气泡大小 = 成本） ----------
const PARETO_W = 340
const PARETO_H = 150
const PARETO_PAD = 34

const paretoList = computed(() => {
  const seq = insights.value && insights.value.sequence
  return (seq && seq.pareto) || []
})

function isBestPlan(plan) {
  const best = insights.value && insights.value.sequence && insights.value.sequence.best
  return !!best && best.description === plan.description
}

const paretoPoints = computed(() => {
  const list = paretoList.value
  if (!list.length) return []
  const maxSeconds = Math.max(...list.map((p) => p.totalSeconds || 0), 1)
  const maxRisk = Math.max(...list.map((p) => p.totalRiskUnits || 0), 1)
  const maxCost = Math.max(...list.map((p) => p.totalCostUnits || 0), 1)
  const plotW = PARETO_W - PARETO_PAD - 12
  const plotH = PARETO_H - PARETO_PAD - 22
  return list.map((p, i) => {
    const y = PARETO_H - PARETO_PAD - ((p.totalRiskUnits || 0) / maxRisk) * plotH
    const r = 5 + 7 * ((p.totalCostUnits || 0) / maxCost)
    return {
      key: (p.description || 'plan') + '-' + i,
      x: PARETO_PAD + ((p.totalSeconds || 0) / maxSeconds) * plotW,
      y,
      r,
      // 标签放气泡正上方：贴右边会被 viewBox 裁掉，压左又盖住气泡
      labelY: Math.max(12, y - r - 5),
      best: isBestPlan(p),
      label: `${p.description}｜耗时 ${p.totalSeconds}s，成本 ${p.totalCostUnits}，风险 ${p.totalRiskUnits}`
    }
  })
})
const aiResult = ref(null)
// AI 服务状态：在线与否、有没有接真实模型；用来提示「规则诊断」而不是模型结论
const aiStatus = ref(null)
// 规则阈值面板
const rulePanelOpen = ref(false)
const dockTab = ref('insights')

// 历史抽屉
const historyOpen = ref(false)
const historyItems = ref([])
const historyTotal = ref(0)
const historyPage = ref(1)
const historySize = 8
const historyDetail = ref(null)
const historyTab = ref('analysis')
const recoveryPlans = ref([])
const recoveryDetail = ref(null)

const busy = ref(false)
const toaster = useToast()
const toasts = toaster.items
const history = useUndoRedo(30)
const canUndo = history.canUndo
const canRedo = history.canRedo
const undoLabel = history.undoLabel
const redoLabel = history.redoLabel
let drag = null
let pan = null
let viewTimer = null

const selectedNode = computed(() => {
  if (!selection.value || selection.value.type !== 'node') return null
  return nodes.value.find((n) => n.id === selection.value.id) || null
})

const selectedEdge = computed(() => {
  if (!selection.value || selection.value.type !== 'edge') return null
  return edges.value.find((e) => e.id === selection.value.id) || null
})

// ---------- 连线参数编辑 ----------
// 草稿与选中边解耦：输入过程中不直接改 edges（否则画布会跟着抖），点保存才提交

const edgeDraft = reactive({ latencyMs: 0, weight: 1, retryCount: 0, timeoutMs: 0, circuitOpen: false, degradable: false })

function draftFromEdge(edge) {
  return {
    latencyMs: edge.latencyMs ?? 0,
    weight: Number(edge.weight ?? 1),
    retryCount: edge.retryCount ?? 0,
    timeoutMs: edge.timeoutMs ?? 0,
    circuitOpen: !!edge.circuitOpen,
    degradable: !!edge.degradable
  }
}

function fillEdgeDraft(edge) {
  const d = edge ? draftFromEdge(edge) : { latencyMs: 0, weight: 1, retryCount: 0, timeoutMs: 0, circuitOpen: false, degradable: false }
  Object.assign(edgeDraft, d)
}

const edgeDirty = computed(() => {
  const edge = selectedEdge.value
  if (!edge) return false
  const saved = draftFromEdge(edge)
  return ['latencyMs', 'weight', 'retryCount', 'timeoutMs', 'circuitOpen', 'degradable']
    .some((k) => edgeDraft[k] !== saved[k])
})

/** 输入过程中的即时提示：让人看到「改这个数会发生什么」 */
const edgeWarning = computed(() => {
  const tips = []
  if (edgeDraft.retryCount >= 3) {
    tips.push(`重试 ${edgeDraft.retryCount} 次：故障时下游压力放大到约 ${edgeDraft.retryCount + 1} 倍，会触发 R13 告警`)
  }
  if (edgeDraft.timeoutMs > 0) {
    const total = edgeDraft.timeoutMs * ((edgeDraft.retryCount || 0) + 1)
    tips.push(`单次失败最坏等 ${(total / 1000).toFixed(1)} 秒（超时 × 尝试次数）`)
  }
  if (edgeDraft.circuitOpen) {
    tips.push('已熔断：这条链路不会再把故障传下去')
  }
  return tips.join('；')
})

function resetEdgeDraft() {
  fillEdgeDraft(selectedEdge.value)
}

async function onSaveEdgeParams() {
  const edge = selectedEdge.value
  if (!edge) return
  const before = edgePayload(edge)
  const after = {
    ...before,
    latencyMs: Number(edgeDraft.latencyMs) || 0,
    weight: Number(edgeDraft.weight) || 0,
    retryCount: Number(edgeDraft.retryCount) || 0,
    timeoutMs: Number(edgeDraft.timeoutMs) || 0,
    circuitOpen: !!edgeDraft.circuitOpen,
    degradable: !!edgeDraft.degradable
  }
  busy.value = true
  try {
    await api.updateEdge(projectId.value, edge.id, after)
    edges.value = (await api.listEdges(projectId.value)).data
    fillEdgeDraft(selectedEdge.value)
    recordEdgeUpdate(edge.id, before, after)
    notify('链路参数已保存，重新校验/推演即可看到效果', 'success')
  } catch (e) {
    notifyError(e)
  } finally {
    busy.value = false
  }
}

// 选中连线变化时把真实参数灌进草稿（含初次加载）
watch(selectedEdge, (edge) => fillEdgeDraft(edge), { immediate: true })

const modelsForKind = computed(() =>
  models.value.filter((m) => m.kind === (selectedNode.value ? selectedNode.value.nodeKind : ''))
)

const currentProjectName = computed(() => {
  const p = projects.value.find((x) => x.id === projectId.value)
  return p ? p.name : 'topology'
})

/** 节点库：按分组展示 + 搜索过滤 */
const paletteGroups = computed(() => {
  const q = (paletteSearch.value || '').trim().toLowerCase()
  const filtered = NODE_KINDS.filter((k) =>
    !q || k.label.toLowerCase().includes(q) || k.kind.includes(q) || (k.hint || '').toLowerCase().includes(q)
  )
  const groups = []
  for (const k of filtered) {
    const name = k.category || '其它'
    let g = groups.find((x) => x.name === name)
    if (!g) {
      g = { name, items: [] }
      groups.push(g)
    }
    g.items.push(k)
  }
  return groups
})

const pickerNode = computed(() =>
  portPicker.value ? nodes.value.find((n) => n.id === portPicker.value.nodeId) : null
)

const pickerPorts = computed(() => (pickerNode.value ? pickerNode.value.ports : []))

const issuesByNode = computed(() => {
  const map = new Map()
  if (!validation.value) return map
  for (const item of validation.value.result.items) {
    for (const id of item.nodeIds || []) {
      if (!map.has(id)) map.set(id, [])
      map.get(id).push(item)
    }
  }
  return map
})

const affectedByNode = computed(() => {
  const map = new Map()
  if (!analysis.value) return map
  for (const a of analysis.value.affectedNodes) map.set(a.nodeId, a)
  return map
})

/** 激活故障所在节点（画布上做脉冲） */
const faultSourceIds = computed(() =>
  new Set(faults.value.filter((f) => f.status === 'active').map((f) => f.nodeId))
)

/** 端口朝向：被依赖多的放左边（接收方），发起连接多的放右边（调用方） */
const portSide = computed(() => {
  const map = new Map()
  const asSource = new Map()
  const asTarget = new Map()
  for (const e of edges.value) {
    if (e.sourcePortId) {
      asSource.set(e.sourcePortId, (asSource.get(e.sourcePortId) || 0) + 1)
    }
    if (e.targetPortId) {
      asTarget.set(e.targetPortId, (asTarget.get(e.targetPortId) || 0) + 1)
    }
  }
  for (const n of nodes.value) {
    for (const p of n.ports || []) {
      const s = asSource.get(p.id) || 0
      const t = asTarget.get(p.id) || 0
      map.set(p.id, t > s ? 'left' : 'right')
    }
  }
  return map
})

function sideOfPort(p) {
  return portSide.value.get(p.id) || 'right'
}

/** 某一侧最多画 4 个端口，多出来的折叠成 +N */
function portsOf(node, side) {
  return (node.ports || []).filter((p) => sideOfPort(p) === side).slice(0, 4)
}

function hiddenPortCount(node) {
  const shown = portsOf(node, 'left').length + portsOf(node, 'right').length
  return Math.max(0, (node.ports || []).length - shown)
}
const propagationEdgeIds = computed(() => {
  const ids = new Set()
  if (!analysis.value) return ids
  for (const a of analysis.value.affectedNodes) {
    for (const hop of a.path || []) {
      if (hop.edgeId) ids.add(hop.edgeId)
    }
  }
  return ids
})

/** 校验问题涉及的连线（红色流动告警） */
const problemEdgeIds = computed(() => {
  const ids = new Set()
  if (!validation.value) return ids
  for (const item of validation.value.result.items) {
    for (const id of item.edgeIds || []) ids.add(id)
  }
  return ids
})

const edgeGeoms = computed(() => {
  const result = []
  for (const e of edges.value) {
    const s = nodes.value.find((n) => n.id === e.sourceNodeId)
    const t = nodes.value.find((n) => n.id === e.targetNodeId)
    if (!s || !t) continue
    const a = e.sourcePortId ? portPoint(s, e.sourcePortId) : { x: s.posX + NODE_W, y: s.posY + NODE_H / 2 }
    const b = e.targetPortId ? portPoint(t, e.targetPortId) : { x: t.posX, y: t.posY + NODE_H / 2 }
    const dx = Math.max(50, Math.abs(b.x - a.x) * 0.5)
    const rightward = b.x >= a.x
    const c1x = rightward ? a.x + dx : a.x - dx
    const c2x = rightward ? b.x - dx : b.x + dx
    const meta = edgeMeta(e.edgeKind)
    result.push({
      id: e.id,
      d: `M ${a.x} ${a.y} C ${c1x} ${a.y}, ${c2x} ${b.y}, ${b.x} ${b.y}`,
      color: meta.color,
      dash: meta.dash,
      label: meta.label,
      mid: { x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 },
      active: propagationEdgeIds.value.has(e.id),
      problem: problemEdgeIds.value.has(e.id),
      sourceFaultId: e.sourceNodeId
    })
  }
  return result
})

/** 端口坐标：根据端口所在边（左/右）和同侧序号计算 */
function portPoint(node, portId) {
  const port = (node.ports || []).find((p) => p.id === portId)
  if (!port) {
    return { x: node.posX + NODE_W, y: node.posY + NODE_H / 2 }
  }
  const side = sideOfPort(port)
  const sameSide = (node.ports || []).filter((p) => sideOfPort(p) === side)
  const index = Math.max(0, sameSide.findIndex((p) => p.id === portId))
  return {
    x: node.posX + (side === 'left' ? 0 : NODE_W),
    y: node.posY + 22 + index * 15
  }
}

/** 连线拖拽中的临时曲线 */
const tempEdgePath = computed(() => {
  if (!pending.value || !tempPoint.value) return ''
  const node = nodes.value.find((n) => n.id === pending.value.nodeId)
  if (!node) return ''
  const a = portPoint(node, pending.value.portId)
  const b = tempPoint.value
  const dx = Math.max(40, Math.abs(b.x - a.x) * 0.5)
  const c1 = b.x >= a.x ? a.x + dx : a.x - dx
  const c2 = b.x >= a.x ? b.x - dx : b.x + dx
  return `M ${a.x} ${a.y} C ${c1} ${a.y}, ${c2} ${b.y}, ${b.x} ${b.y}`
})

/** 节点底色：按类型渐变，选中时描边发光 */
function nodeFill(n) {
  return `url(#grad-${n.nodeKind})`
}

function nodeName(id) {
  const n = nodes.value.find((x) => x.id === id)
  return n ? n.name : '#' + id
}

function cpuLabel(n) {
  const v = n.cpuCores || n.cpuRequest || 0
  return (Number.isInteger(v) ? v : v.toFixed(1)) + 'C'
}

function memLabel(n) {
  const mb = n.memTotalMb || n.memRequestMb || 0
  if (!mb) return '—'
  return mb >= 1024 ? Math.round(mb / 1024) + 'G' : mb + 'M'
}

function ringColor(node) {
  if (affectedByNode.value.has(node.id)) {
    const a = affectedByNode.value.get(node.id)
    return a.impactLevel === 'DIRECT' ? '#f97316' : '#eab308'
  }
  const issues = issuesByNode.value.get(node.id)
  if (issues && issues.length) {
    const worst = issues.some((i) => i.severity === 'ERROR') ? '#ef4444'
      : issues.some((i) => i.severity === 'WARN') ? '#f59e0b' : '#38bdf8'
    return worst
  }
  return null
}

/**
 * 统一提示：type = info / success / warn / error
 * 错误会停留更久，方便把 traceId 抄下来去日志里搜。
 */
function notify(message, type = 'info') {
  if (!message) return
  if (type === 'error') {
    toaster.error(message)
  } else if (type === 'success') {
    toaster.success(message)
  } else if (type === 'warn') {
    toaster.warn(message)
  } else {
    toaster.info(message)
  }
}

function notifyError(error) {
  const message = error && error.message ? error.message : String(error)
  notify(message, 'error')
}

// ---------- 撤销 / 重做 ----------
// 思路：每个变更动作在成功后 push 一对「逆操作」，撤销 = 反过来再调一次接口。
// 好处是粒度小、不覆盖服务端数据；代价是「删节点」无法自动恢复原有连线（会在提示里说明）。

function nodePayload(n) {
  return {
    name: n.name,
    nodeKind: n.nodeKind,
    modelId: n.modelId ?? null,
    cpuCores: n.cpuCores,
    cpuRequest: n.cpuRequest,
    memTotalMb: n.memTotalMb,
    memRequestMb: n.memRequestMb,
    diskGb: n.diskGb,
    replicas: n.replicas,
    ip: n.ip,
    runtime: n.runtime,
    status: n.status,
    posX: n.posX,
    posY: n.posY,
    description: n.description,
    ports: (n.ports || []).map((p) => ({
      port: p.port,
      protocol: p.protocol,
      scope: p.scope,
      hostPort: p.hostPort,
      purpose: p.purpose
    }))
  }
}

function edgePayload(e) {
  return {
    edgeKind: e.edgeKind,
    sourceNodeId: e.sourceNodeId,
    targetNodeId: e.targetNodeId,
    sourcePortId: e.sourcePortId || 0,
    targetPortId: e.targetPortId || 0,
    bandwidthMbps: e.bandwidthMbps,
    latencyMs: e.latencyMs,
    strong: e.strong,
    weight: e.weight,
    retryCount: e.retryCount ?? 0,
    timeoutMs: e.timeoutMs ?? 0,
    circuitOpen: !!e.circuitOpen,
    degradable: !!e.degradable,
    description: e.description
  }
}

async function refreshTopology() {
  if (!projectId.value) return
  const [nodeRes, edgeRes] = await Promise.all([
    api.listNodes(projectId.value),
    api.listEdges(projectId.value)
  ])
  nodes.value = nodeRes.data
  edges.value = edgeRes.data
}

function recordNodeCreate(payload, created) {
  const holder = { id: created.id }
  history.push({
    label: '新建节点 ' + payload.name,
    undo: async () => {
      await api.deleteNode(projectId.value, holder.id)
      await refreshTopology()
    },
    redo: async () => {
      const res = await api.createNode(projectId.value, payload)
      holder.id = res.data.id
      await refreshTopology()
    }
  })
}

function recordNodeDelete(node) {
  const payload = nodePayload(node)
  const holder = { id: node.id }
  history.push({
    label: '删除节点 ' + node.name,
    undo: async () => {
      const res = await api.createNode(projectId.value, payload)
      holder.id = res.data.id
      await refreshTopology()
      notify('已恢复节点「' + node.name + '」，原有连线需要重新连接', 'warn')
    },
    redo: async () => {
      await api.deleteNode(projectId.value, holder.id)
      await refreshTopology()
    }
  })
}

function recordEdgeCreate(payload, created) {
  const holder = { id: created.id }
  history.push({
    label: '新建连线',
    undo: async () => {
      await api.deleteEdge(projectId.value, holder.id)
      await refreshTopology()
    },
    redo: async () => {
      const res = await api.createEdge(projectId.value, payload)
      holder.id = res.data.id
      await refreshTopology()
    }
  })
}

function recordEdgeDelete(edge) {
  const payload = edgePayload(edge)
  const holder = { id: edge.id }
  history.push({
    label: '删除连线',
    undo: async () => {
      const res = await api.createEdge(projectId.value, payload)
      holder.id = res.data.id
      await refreshTopology()
    },
    redo: async () => {
      await api.deleteEdge(projectId.value, holder.id)
      await refreshTopology()
    }
  })
}

function recordEdgeUpdate(edgeId, before, after) {
  history.push({
    label: '修改链路参数',
    undo: async () => {
      await api.updateEdge(projectId.value, edgeId, before)
      edges.value = (await api.listEdges(projectId.value)).data
      fillEdgeDraft(selectedEdge.value)
    },
    redo: async () => {
      await api.updateEdge(projectId.value, edgeId, after)
      edges.value = (await api.listEdges(projectId.value)).data
      fillEdgeDraft(selectedEdge.value)
    }
  })
}

function recordNodeMove(node, from, to) {
  if (from.x === to.x && from.y === to.y) return
  history.push({
    label: '移动节点 ' + node.name,
    undo: async () => {
      await api.savePositions(projectId.value, [{ id: node.id, x: from.x, y: from.y }])
      node.posX = from.x
      node.posY = from.y
    },
    redo: async () => {
      await api.savePositions(projectId.value, [{ id: node.id, x: to.x, y: to.y }])
      node.posX = to.x
      node.posY = to.y
    }
  })
}

async function doUndo() {
  if (!canUndo.value) {
    notify('没有可撤销的操作', 'warn')
    return
  }
  try {
    const label = await history.undo()
    notify('已撤销：' + label, 'success')
  } catch (e) {
    notifyError(e)
  }
}

async function doRedo() {
  if (!canRedo.value) {
    notify('没有可重做的操作', 'warn')
    return
  }
  try {
    const label = await history.redo()
    notify('已重做：' + label, 'success')
  } catch (e) {
    notifyError(e)
  }
}

// ---------- 加载 ----------

async function loadProjects() {
  const res = await api.listProjects()
  projects.value = res.data
  if (!projects.value.length) {
    const created = await api.createProject({ name: '未命名推演' })
    projects.value = [created.data]
  }
  projectId.value = projects.value[0].id
  await loadData()
}

async function loadData() {
  if (!projectId.value) return
  const [nodeRes, edgeRes, faultRes, modelRes, groupRes] = await Promise.all([
    api.listNodes(projectId.value),
    api.listEdges(projectId.value),
    api.listFaults(projectId.value),
    api.listModels(),
    api.listGroups(projectId.value)
  ])
  nodes.value = nodeRes.data
  edges.value = edgeRes.data
  faults.value = faultRes.data
  models.value = modelRes.data
  groups.value = groupRes.data
  selection.value = null
  validation.value = null
  analysis.value = null
  recovery.value = null
  insights.value = null
  aiResult.value = null
  historyOpen.value = false
  historyItems.value = []
  historyTotal.value = 0
  historyPage.value = 1
  historyDetail.value = null
  historyTab.value = 'analysis'
  recoveryPlans.value = []
  recoveryDetail.value = null
  // 预取增强分析（E2/E3/E4），失败不影响主流程
  api.getInsights(projectId.value)
    .then((r) => { insights.value = r.data })
    .catch(() => {})
}

async function onSwitchProject(event) {
  projectId.value = Number(event.target.value)
  await loadData()
}

function onCreateProject() {
  openDialog('新建推演工程', '工程名', '新推演工程', 'project')
}

function onDeleteProject() {
  if (!projectId.value) return
  openDialog('删除工程', '输入工程名确认删除（不可恢复）', currentProjectName.value, 'delete-project')
}

async function deleteProjectConfirmed(value) {
  if ((value || '').trim() !== currentProjectName.value) {
    notify('工程名不一致，已取消删除')
    return
  }
  try {
    const deletingId = projectId.value
    await api.deleteProject(deletingId)
    projects.value = (await api.listProjects()).data
    if (!projects.value.length) {
      const created = await api.createProject({ name: '未命名推演' })
      projects.value = [created.data]
    }
    projectId.value = projects.value[0].id
    await loadData()
    notify('工程已删除')
  } catch (e) {
    notify('删除失败：' + e.message)
  }
}

/** 自动布局：按依赖深度分列，依赖在左、调用方在右 */
async function autoLayout() {
  if (!projectId.value || !nodes.value.length) return
  const deps = edges.value.filter((e) => e.edgeKind === 'depends_on')
  const byId = new Map(nodes.value.map((n) => [n.id, n]))
  const memo = new Map()
  const visiting = new Set()

  const depth = (id) => {
    if (memo.has(id)) return memo.get(id)
    if (visiting.has(id)) return 0
    visiting.add(id)
    let max = 0
    for (const e of deps) {
      if (e.sourceNodeId === id && byId.has(e.targetNodeId)) {
        max = Math.max(max, 1 + depth(e.targetNodeId))
      }
    }
    visiting.delete(id)
    memo.set(id, max)
    return max
  }

  const layers = new Map()
  for (const n of nodes.value) {
    const d = depth(n.id)
    if (!layers.has(d)) layers.set(d, [])
    layers.get(d).push(n)
  }

  const positions = []
  for (const [layer, list] of [...layers.entries()].sort((a, b) => a[0] - b[0])) {
    list.sort((a, b) => a.name.localeCompare(b.name))
    list.forEach((n, i) => {
      positions.push({ id: n.id, x: 120 + layer * 280, y: 100 + i * 130 })
    })
  }

  try {
    await api.savePositions(projectId.value, positions)
    nodes.value = (await api.listNodes(projectId.value)).data
    fitView()
    notify('已自动布局')
  } catch (e) {
    notifyError(e)
  }
}

// ---------- 拓扑导入 / 导出（真实系统迁移与备份的入口） ----------

function portNumberOf(portId) {
  if (!portId) return null
  for (const n of nodes.value) {
    const p = (n.ports || []).find((x) => x.id === portId)
    if (p) return p.port
  }
  return null
}

/** 一键分析报告：后端生成自包含 HTML，浏览器里 Ctrl+P 即可存 PDF */
function openReport() {
  if (!projectId.value) return
  window.open(`/api/projects/${projectId.value}/report`, '_blank')
}

/** 批量实验矩阵：每个节点单独注入故障，导出加权模型 vs 朴素跳数的对比 CSV */
function downloadExperimentCsv() {
  if (!projectId.value) return
  window.location.href = `/api/projects/${projectId.value}/experiments/csv`
}

function exportTopology() {
  const nameOf = (id) => {
    const n = nodes.value.find((x) => x.id === id)
    return n ? n.name : null
  }
  const payload = {
    format: 'cloudmirror-topology',
    version: 1,
    name: currentProjectName.value,
    exportedAt: new Date().toISOString(),
    nodes: nodes.value.map((n) => ({
      name: n.name,
      nodeKind: n.nodeKind,
      modelId: n.modelId,
      cpuCores: n.cpuCores,
      cpuRequest: n.cpuRequest,
      memTotalMb: n.memTotalMb,
      memRequestMb: n.memRequestMb,
      diskGb: n.diskGb,
      replicas: n.replicas,
      ip: n.ip,
      runtime: n.runtime,
      status: n.status,
      posX: n.posX,
      posY: n.posY,
      description: n.description,
      ports: (n.ports || []).map((p) => ({
        port: p.port, protocol: p.protocol, scope: p.scope,
        hostPort: p.hostPort, purpose: p.purpose
      }))
    })),
    edges: edges.value.map((e) => ({
      edgeKind: e.edgeKind,
      sourceName: nameOf(e.sourceNodeId),
      targetName: nameOf(e.targetNodeId),
      sourcePort: portNumberOf(e.sourcePortId),
      targetPort: portNumberOf(e.targetPortId),
      // 链路参数一起导出，否则导入后推演结果会和导出时不一致
      bandwidthMbps: e.bandwidthMbps ?? null,
      latencyMs: e.latencyMs ?? null,
      strong: e.strong !== false,
      weight: e.weight ?? 1,
      retryCount: e.retryCount ?? 0,
      timeoutMs: e.timeoutMs ?? 0,
      circuitOpen: !!e.circuitOpen,
      degradable: !!e.degradable
    })),
    groups: groups.value.map((g) => ({
      name: g.name,
      redundancyType: g.redundancyType,
      description: g.description,
      members: (g.members || []).map((m) => ({
        nodeName: m.nodeName, role: m.role, priority: m.priority
      }))
    }))
  }
  const blob = new Blob([JSON.stringify(payload, null, 2)], { type: 'application/json' })
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = (currentProjectName.value || 'topology') + '.json'
  a.click()
  URL.revokeObjectURL(a.href)
  notify('已导出拓扑 JSON')
}

function triggerImport() {
  if (fileRef.value) fileRef.value.click()
}

async function onImportFile(event) {
  const file = event.target.files && event.target.files[0]
  event.target.value = ''
  if (!file) return
  let createdProjectId = null
  try {
    const data = JSON.parse(await file.text())
    if (!Array.isArray(data.nodes) || !data.nodes.length) {
      throw new Error('JSON 里没有 nodes')
    }
    const created = await api.createProject({ name: (data.name || '导入工程') + '-导入' })
    const pid = created.data.id
    createdProjectId = pid
    const idByName = new Map()
    const portIdByKey = new Map()

    for (const n of data.nodes) {
      const res = await api.createNode(pid, {
        name: n.name,
        nodeKind: n.nodeKind,
        cpuCores: n.cpuCores,
        cpuRequest: n.cpuRequest,
        memTotalMb: n.memTotalMb,
        memRequestMb: n.memRequestMb,
        diskGb: n.diskGb,
        replicas: n.replicas,
        ip: n.ip,
        runtime: n.runtime,
        status: n.status,
        posX: n.posX,
        posY: n.posY,
        description: n.description,
        ports: n.ports || []
      })
      idByName.set(n.name, res.data.id)
      for (const p of res.data.ports || []) {
        portIdByKey.set(n.name + ':' + p.port, p.id)
      }
    }

    let edgeCount = 0
    for (const e of data.edges || []) {
      const sid = idByName.get(e.sourceName)
      const tid = idByName.get(e.targetName)
      if (!sid || !tid) continue
      try {
        await api.createEdge(pid, {
          edgeKind: e.edgeKind,
          sourceNodeId: sid,
          targetNodeId: tid,
          sourcePortId: e.sourcePort ? (portIdByKey.get(e.sourceName + ':' + e.sourcePort) || 0) : 0,
          targetPortId: e.targetPort ? (portIdByKey.get(e.targetName + ':' + e.targetPort) || 0) : 0,
          // 链路参数必须一起带过来，否则导出的拓扑再导入会丢延迟/权重/重试/超时/熔断/降级
          bandwidthMbps: e.bandwidthMbps ?? null,
          latencyMs: e.latencyMs ?? null,
          strong: e.strong !== false,
          weight: e.weight ?? 1,
          retryCount: e.retryCount ?? 0,
          timeoutMs: e.timeoutMs ?? 0,
          circuitOpen: !!e.circuitOpen,
          degradable: !!e.degradable
        })
        edgeCount++
      } catch {
        // 单条线失败不影响整体导入
      }
    }

    let groupCount = 0
    for (const g of data.groups || []) {
      const members = (g.members || [])
        .map((m) => ({ nodeId: idByName.get(m.nodeName), role: m.role, priority: m.priority }))
        .filter((m) => m.nodeId)
      if (!members.length) continue
      try {
        await api.createGroup(pid, {
          name: g.name,
          redundancyType: g.redundancyType,
          description: g.description,
          members
        })
        groupCount++
      } catch {
        // 单个冗余组失败不影响整体导入
      }
    }

    projects.value = (await api.listProjects()).data
    projectId.value = pid
    await loadData()
    notify(`导入完成：${data.nodes.length} 节点 / ${edgeCount} 连线 / ${groupCount} 冗余组`)
  } catch (err) {
    // 导入不是数据库事务：中途失败就把刚建的工程删掉，避免留下半个拓扑
    if (createdProjectId) {
      try {
        await api.deleteProject(createdProjectId)
      } catch {}
    }
    notify('导入失败：' + err.message)
  }
}
async function createProjectWithName(name) {
  if (!name) return
  try {
    const res = await api.createProject({ name })
    projects.value = (await api.listProjects()).data
    projectId.value = res.data.id
    await loadData()
    notify('工程已创建')
  } catch (e) {
    notifyError(e)
  }
}

function openDialog(title, label, value, action) {
  dialog.value = { title, label, value, action, purpose: '' }
}

async function submitDialog() {
  const d = dialog.value
  if (!d) return
  dialog.value = null
  if (d.action === 'project') {
    await createProjectWithName((d.value || '').trim())
  } else if (d.action === 'delete-project') {
    await deleteProjectConfirmed(d.value)
  } else if (d.action === 'port') {
    await addPortWithValue(Number(d.value))
  } else if (d.action === 'node-connect') {
    await createNodeAndConnect((d.value || '').trim())
  }
}

function cancelDialog() {
  dialog.value = null
  connectDraft.value = null
  pending.value = null
  tempPoint.value = null
}

/** 端口多于 4 个时，用选择器挑端口 */
function openPortPicker(node, mode) {
  portPicker.value = { nodeId: node.id, mode, from: pending.value }
}

function pickPort(p) {
  const picker = portPicker.value
  portPicker.value = null
  if (!picker) return
  if (picker.mode === 'source') {
    pending.value = { nodeId: picker.nodeId, portId: p.id }
    notify('已选源端口 ' + p.port + '，拖到或点目标节点')
  } else if (picker.from) {
    createEdgeBetween(picker.from, { nodeId: picker.nodeId, portId: p.id })
    pending.value = null
  }
}

/** 从端口拖到空白处：新建节点并自动连线 */
async function createNodeAndConnect(name) {
  const draft = connectDraft.value
  connectDraft.value = null
  if (!draft || !name) {
    pending.value = null
    return
  }
  try {
    const res = await api.createNode(projectId.value, {
      name,
      nodeKind: 'container',
      posX: draft.x,
      posY: draft.y,
      ports: [{ port: 8080, protocol: 'tcp', scope: 'internal' }]
    })
    const created = res.data
    const newPortId = created.ports && created.ports.length ? created.ports[0].id : 0
    await api.createEdge(projectId.value, {
      edgeKind: connectKind.value,
      sourceNodeId: draft.from.nodeId,
      targetNodeId: created.id,
      sourcePortId: draft.from.portId || 0,
      targetPortId: newPortId
    })
    nodes.value = (await api.listNodes(projectId.value)).data
    edges.value = (await api.listEdges(projectId.value)).data
    pending.value = null
    notify('已新建节点并连线')
  } catch (e) {
    pending.value = null
    notifyError(e)
  }
}

// ---------- 画布交互 ----------

function onWheel(event) {
  const rect = svgRef.value.getBoundingClientRect()
  const mx = event.clientX - rect.left
  const my = event.clientY - rect.top
  const wx = (mx - view.tx) / view.scale
  const wy = (my - view.ty) / view.scale
  const next = Math.min(3, Math.max(0.15, view.scale * (event.deltaY < 0 ? 1.1 : 0.9)))
  view.scale = next
  view.tx = mx - wx * next
  view.ty = my - wy * next
  scheduleViewSave()
}

function zoomBy(factor) {
  const rect = svgRef.value.getBoundingClientRect()
  const mx = rect.width / 2
  const my = rect.height / 2
  const wx = (mx - view.tx) / view.scale
  const wy = (my - view.ty) / view.scale
  view.scale = Math.min(3, Math.max(0.15, view.scale * factor))
  view.tx = mx - wx * view.scale
  view.ty = my - wy * view.scale
  scheduleViewSave()
}

function fitView() {
  if (!nodes.value.length) return
  const xs = nodes.value.map((n) => n.posX)
  const ys = nodes.value.map((n) => n.posY)
  const minX = Math.min(...xs) - 80
  const minY = Math.min(...ys) - 80
  const maxX = Math.max(...xs) + NODE_W + 80
  const maxY = Math.max(...ys) + NODE_H + 80
  const rect = svgRef.value.getBoundingClientRect()
  const scale = Math.min(rect.width / (maxX - minX), rect.height / (maxY - minY), 1.5)
  view.scale = Math.max(0.2, scale)
  view.tx = -minX * view.scale
  view.ty = -minY * view.scale
  scheduleViewSave()
}

function onCanvasDown(event) {
  if (event.button !== 0) return
  selection.value = null
  contextMenu.value = null
  pan = { x: event.clientX, y: event.clientY, tx: view.tx, ty: view.ty }
  window.addEventListener('pointermove', onPanMove)
  window.addEventListener('pointerup', onPanUp)
}

function onPanMove(event) {
  if (!pan) return
  view.tx = pan.tx + (event.clientX - pan.x)
  view.ty = pan.ty + (event.clientY - pan.y)
}

function onPanUp() {
  pan = null
  window.removeEventListener('pointermove', onPanMove)
  window.removeEventListener('pointerup', onPanUp)
  scheduleViewSave()
}

function onNodeDown(event, node) {
  // 连线：无序端口模式时，点第二个节点直接成边
  const meta = edgeMeta(connectKind.value)
  if (!meta.needsPort && pending.value && pending.value.nodeId !== node.id) {
    createEdgeBetween(pending.value, { nodeId: node.id, portId: null })
    pending.value = null
    return
  }
  selection.value = { type: 'node', id: node.id }
  drag = { node, x: event.clientX, y: event.clientY, nx: node.posX, ny: node.posY }
  window.addEventListener('pointermove', onDragMove)
  window.addEventListener('pointerup', onDragUp)
}

function onDragMove(event) {
  if (!drag) return
  drag.node.posX = Math.round((drag.nx + (event.clientX - drag.x) / view.scale) / 8) * 8
  drag.node.posY = Math.round((drag.ny + (event.clientY - drag.y) / view.scale) / 8) * 8
}

async function onDragUp() {
  window.removeEventListener('pointermove', onDragMove)
  window.removeEventListener('pointerup', onDragUp)
  if (drag) {
    const node = drag.node
    const from = { x: drag.nx, y: drag.ny }
    const to = { x: node.posX, y: node.posY }
    drag = null
    try {
      await api.savePositions(projectId.value, [{ id: node.id, x: node.posX, y: node.posY }])
      recordNodeMove(node, from, to)
    } catch (e) {
      notifyError(e)
    }
  }
}

function onPortDown(event, node, port) {
  event.stopPropagation()
  if (pending.value && pending.value.nodeId !== node.id) {
    createEdgeBetween(pending.value, { nodeId: node.id, portId: port.id })
    pending.value = null
    tempPoint.value = null
    return
  }
  pending.value = { nodeId: node.id, portId: port.id }
  // 支持「从端口拖到目标端口」
  window.addEventListener('pointermove', onConnectMove)
  window.addEventListener('pointerup', onConnectUp)
  notify('已选源端口 ' + port.port + '：拖到目标端口，或直接点目标端口')
}

function onConnectMove(event) {
  const rect = svgRef.value.getBoundingClientRect()
  tempPoint.value = {
    x: (event.clientX - rect.left - view.tx) / view.scale,
    y: (event.clientY - rect.top - view.ty) / view.scale
  }
}

function onConnectUp(event) {
  window.removeEventListener('pointermove', onConnectMove)
  window.removeEventListener('pointerup', onConnectUp)
  if (!pending.value) {
    tempPoint.value = null
    return
  }
  const el = document.elementFromPoint(event.clientX, event.clientY)
  const portEl = el && el.closest ? el.closest('[data-port-id]') : null
  const nodeEl = el && el.closest ? el.closest('[data-node-id]') : null

  if (portEl) {
    const toNode = Number(portEl.getAttribute('data-node-id'))
    const toPort = Number(portEl.getAttribute('data-port-id'))
    if (toNode !== pending.value.nodeId) {
      createEdgeBetween(pending.value, { nodeId: toNode, portId: toPort })
      pending.value = null
    }
  } else if (nodeEl) {
    // 拖到节点上：端口多就让你挑，端口少就直接用第一个
    const toNode = Number(nodeEl.getAttribute('data-node-id'))
    if (toNode && toNode !== pending.value.nodeId) {
      const target = nodes.value.find((n) => n.id === toNode)
      if (target && target.ports.length > 4) {
        portPicker.value = { nodeId: toNode, mode: 'target', from: pending.value }
        pending.value = null
      } else {
        const firstPort = target && target.ports && target.ports.length ? target.ports[0].id : null
        createEdgeBetween(pending.value, { nodeId: toNode, portId: firstPort })
        pending.value = null
      }
    }
  } else {
    // 拖到空白处：问一下要不要就地新建节点并连线
    const rect = svgRef.value.getBoundingClientRect()
    connectDraft.value = {
      x: Math.round(((event.clientX - rect.left - view.tx) / view.scale) / 8) * 8,
      y: Math.round(((event.clientY - rect.top - view.ty) / view.scale) / 8) * 8,
      from: pending.value
    }
    openDialog('在这里新建节点并连线', '节点名', '新节点', 'node-connect')
    tempPoint.value = null
    return
  }
  tempPoint.value = null
}

/** 点连线选中它（选中后右侧面板可删除，或按 Delete） */
function onEdgeDown(geom) {
  selection.value = { type: 'edge', id: geom.id }
}

/** 右键菜单 */
function openMenu(event, type, id) {
  selection.value = { type, id }
  const rect = svgRef.value.getBoundingClientRect()
  contextMenu.value = {
    x: Math.min(event.clientX - rect.left, rect.width - 150),
    y: Math.min(event.clientY - rect.top, rect.height - 110),
    type,
    id
  }
}

function menuDelete() {
  const type = contextMenu.value ? contextMenu.value.type : null
  contextMenu.value = null
  if (type === 'node') {
    onDeleteNode()
  } else if (type === 'edge') {
    onDeleteEdge()
  }
}

function menuInjectFault() {
  contextMenu.value = null
  onInjectFault()
}

function menuAddPort() {
  contextMenu.value = null
  onAddPort()
}

function onKeyDown(event) {
  const tag = (event.target && event.target.tagName) || ''
  if (tag === 'INPUT' || tag === 'SELECT' || tag === 'TEXTAREA') return
  const mod = event.ctrlKey || event.metaKey
  // Ctrl/Cmd + Z 撤销，Ctrl/Cmd + Shift + Z 或 Ctrl + Y 重做
  if (mod && event.key.toLowerCase() === 'z') {
    event.preventDefault()
    if (event.shiftKey) {
      doRedo()
    } else {
      doUndo()
    }
    return
  }
  if (mod && event.key.toLowerCase() === 'y') {
    event.preventDefault()
    doRedo()
    return
  }
  if (event.key === 'Delete' || event.key === 'Backspace') {
    if (selectedNode.value) {
      event.preventDefault()
      onDeleteNode()
    } else if (selectedEdge.value) {
      event.preventDefault()
      onDeleteEdge()
    }
  }
  if (event.key === 'Escape') {
    selection.value = null
    pending.value = null
    tempPoint.value = null
  }
  // [ 收起/展开节点库，] 收起/展开属性面板
  if (event.key === '[') {
    leftOpen.value = !leftOpen.value
  }
  if (event.key === ']') {
    rightOpen.value = !rightOpen.value
  }
}

async function createEdgeBetween(from, to) {
  if (from.nodeId === to.nodeId) {
    notify('不能把节点连到自己')
    return
  }
  const meta = edgeMeta(connectKind.value)
  if (meta.needsPort && (!from.portId || !to.portId)) {
    notify('「' + meta.label + '」是接口级连线，必须连到具体端口（请拖到端口圆点上）')
    return
  }
  const payload = {
    edgeKind: connectKind.value,
    sourceNodeId: from.nodeId,
    targetNodeId: to.nodeId,
    sourcePortId: from.portId || 0,
    targetPortId: to.portId || 0
  }
  try {
    const created = await api.createEdge(projectId.value, payload)
    edges.value = (await api.listEdges(projectId.value)).data
    recordEdgeCreate(payload, created.data)
    notify('连线已创建')
  } catch (e) {
    notifyError(e)
  }
}

function focusNode(ids) {
  const id = (ids || [])[0]
  const node = nodes.value.find((n) => n.id === id)
  if (!node) return
  selection.value = { type: 'node', id }
  const rect = svgRef.value.getBoundingClientRect()
  view.tx = rect.width / 2 - (node.posX + NODE_W / 2) * view.scale
  view.ty = rect.height / 2 - (node.posY + NODE_H / 2) * view.scale
  scheduleViewSave()
}

function scheduleViewSave() {
  clearTimeout(viewTimer)
  viewTimer = setTimeout(() => {
    if (!projectId.value) return
    api.saveView(projectId.value, { scale: view.scale, offsetX: view.tx, offsetY: view.ty })
      .catch(() => {})
  }, 600)
}

// ---------- 节点操作 ----------

async function addNode(kind) {
  if (!projectId.value) return
  const rect = svgRef.value.getBoundingClientRect()
  const count = nodes.value.filter((n) => n.nodeKind === kind).length + 1
  const x = (rect.width / 2 - view.tx) / view.scale + (count % 3) * 30
  const y = (rect.height / 2 - view.ty) / view.scale + (count % 3) * 30
  // 新建节点给一套合理默认资源，避免一加进来就"0 核 0 内存"导致校验全红
  const defaults = {
    host: { cpuCores: 4, memTotalMb: 8192, diskGb: 100 },
    vm: { cpuCores: 2, memTotalMb: 4096, diskGb: 50 },
    k8s_cluster: { cpuCores: 8, memTotalMb: 16384, diskGb: 500 },
    pod: { cpuRequest: 0.5, memRequestMb: 1024 },
    container: { cpuRequest: 0.5, memRequestMb: 1024 },
    service: { cpuRequest: 1, memRequestMb: 2048 },
    middleware: { cpuRequest: 1, memRequestMb: 2048, diskGb: 100 },
    object_storage: {},
    gateway: { cpuRequest: 0.5, memRequestMb: 512 },
    ingress: { cpuRequest: 0.5, memRequestMb: 512 },
    external: {}
  }
  const payload = {
    name: kindMeta(kind).label.split(' ')[0] + '-' + count,
    nodeKind: kind,
    posX: Math.round(x / 8) * 8,
    posY: Math.round(y / 8) * 8,
    ...defaults[kind],
    ports: kind === 'host' || kind === 'vm' || kind === 'external' || kind === 'object_storage'
      ? []
      : [{ port: 8080 + count, protocol: 'tcp', scope: 'internal' }]
  }
  try {
    const created = await api.createNode(projectId.value, payload)
    nodes.value = (await api.listNodes(projectId.value)).data
    recordNodeCreate(payload, created.data)
  } catch (e) {
    notifyError(e)
  }
}

/** 选型号 → 立即把资源填进去（之后仍可手改） */
function onModelChange() {
  const n = selectedNode.value
  if (!n || !n.modelId) return
  const model = models.value.find((m) => m.id === n.modelId)
  if (!model) return
  const hostLike = n.nodeKind === 'host' || n.nodeKind === 'vm' || n.nodeKind === 'k8s_cluster'
  if (hostLike) {
    n.cpuCores = model.cpuCores
    n.memTotalMb = model.memMb
    n.diskGb = model.diskGb
  } else {
    n.cpuRequest = model.cpuCores
    n.memRequestMb = model.memMb
    if (model.diskGb) n.diskGb = model.diskGb
  }
  notify('已按型号填入：' + model.modelName + '（还可以再手改）')
}

/** 改类型后，如果当前型号不属于新类型就清掉，避免资源对不上 */
function onKindChange() {
  const n = selectedNode.value
  if (!n || !n.modelId) return
  const model = models.value.find((m) => m.id === n.modelId)
  if (model && model.kind !== n.nodeKind) {
    n.modelId = null
    notify('类型已变更，型号已清空，请重新选择')
  }
}

async function onSaveNode() {
  const n = selectedNode.value
  if (!n) return
  try {
    await api.updateNode(projectId.value, n.id, {
      name: n.name,
      nodeKind: n.nodeKind,
      modelId: n.modelId,
      cpuCores: n.cpuCores,
      cpuRequest: n.cpuRequest,
      memTotalMb: n.memTotalMb,
      memRequestMb: n.memRequestMb,
      diskGb: n.diskGb,
      replicas: n.replicas,
      ip: n.ip,
      runtime: n.runtime,
      status: n.status,
      posX: n.posX,
      posY: n.posY,
      description: n.description
    })
    nodes.value = (await api.listNodes(projectId.value)).data
    notify('已保存')
  } catch (e) {
    notifyError(e)
  }
}

function onAddPort() {
  if (!selectedNode.value) {
    notify('先选中一个节点')
    return
  }
  openDialog('添加端口', '端口号（1–65535）', '9090', 'port')
}

async function addPortWithValue(port, purpose) {
  const n = selectedNode.value
  if (!n) return
  if (!port || port < 1 || port > 65535) {
    notify('端口必须在 1–65535')
    return
  }
  if (n.ports.some((p) => p.port === port)) {
    notify('节点「' + n.name + '」已经有端口 ' + port + ' 了')
    return
  }
  try {
    await api.updateNode(projectId.value, n.id, {
      name: n.name,
      nodeKind: n.nodeKind,
      modelId: n.modelId,
      cpuCores: n.cpuCores,
      cpuRequest: n.cpuRequest,
      memTotalMb: n.memTotalMb,
      memRequestMb: n.memRequestMb,
      diskGb: n.diskGb,
      replicas: n.replicas,
      ip: n.ip,
      runtime: n.runtime,
      status: n.status,
      posX: n.posX,
      posY: n.posY,
      description: n.description,
      ports: [...n.ports.map((p) => ({
        port: p.port, protocol: p.protocol, scope: p.scope, hostPort: p.hostPort, purpose: p.purpose
      })), { port, protocol: 'tcp', scope: 'internal', purpose: purpose || null }]
    })
    nodes.value = (await api.listNodes(projectId.value)).data
    selection.value = { type: 'node', id: n.id }
    notify('端口已添加')
  } catch (e) {
    notifyError(e)
  }
}

async function onDeleteNode() {
  const n = selectedNode.value
  if (!n) {
    notify('先选中一个节点')
    return
  }
  // 不用 window.confirm：浏览器拦截弹窗时会直接返回 false，表现为"删不掉"
  const snapshot = JSON.parse(JSON.stringify(n))
  try {
    await api.deleteNode(projectId.value, n.id)
    selection.value = null
    await loadData()
    recordNodeDelete(snapshot)
    notify('节点已删除')
  } catch (e) {
    notifyError('删除失败：' + e.message)
  }
}

async function onDeleteEdge() {
  const edge = selectedEdge.value
  if (!edge) {
    notify('先选中一条连线')
    return
  }
  if (deletingEdge) {
    return
  }
  deletingEdge = true
  const snapshot = JSON.parse(JSON.stringify(edge))
  try {
    await api.deleteEdge(projectId.value, edge.id)
    edges.value = (await api.listEdges(projectId.value)).data
    selection.value = null
    recordEdgeDelete(snapshot)
    notify('连线已删除')
  } catch (err) {
    const msg = err.message || ''
    // 已经不存在（重复点击/别处删过）也当成功，避免"删了还报错"
    if (msg.includes('不存在') || msg.includes('不属于')) {
      edges.value = (await api.listEdges(projectId.value)).data
      selection.value = null
      notify('连线已删除')
    } else {
      notify('删除失败：' + msg)
    }
  } finally {
    deletingEdge = false
  }
}

// ---------- 算法 ----------

async function onValidate() {
  if (!projectId.value) return
  busy.value = true
  try {
    const res = await api.runValidate(projectId.value)
    validation.value = res.data
    analysis.value = null
    dockTab.value = 'problems'
  } catch (e) {
    notifyError(e)
  } finally {
    busy.value = false
  }
}

async function onInjectFault() {
  const n = selectedNode.value
  if (!n) return
  try {
    await api.injectFault(projectId.value, {
      nodeId: n.id,
      faultType: faultType.value,
      severity: 'high',
      description: '界面注入'
    })
    faults.value = (await api.listFaults(projectId.value)).data
    dockTab.value = 'faults'
    notify('故障已注入，可点「推演分析」')
  } catch (e) {
    notifyError(e)
  }
}

async function onRecoverFault(fault) {
  try {
    await api.recoverFault(projectId.value, fault.id)
    faults.value = (await api.listFaults(projectId.value)).data
    notify('故障已恢复')
  } catch (e) {
    notifyError(e)
  }
}

async function onAnalyze() {
  if (!projectId.value) return
  busy.value = true
  try {
    const res = await api.runAnalysis(projectId.value)
    analysis.value = res.data.result
    dockTab.value = 'analysis'
  } catch (e) {
    notifyError(e)
  } finally {
    busy.value = false
  }
}

async function onRecovery() {
  if (!projectId.value) return
  busy.value = true
  try {
    const res = await api.runRecovery(projectId.value)
    recovery.value = res.data.result
    dockTab.value = 'recovery'
  } catch (e) {
    notifyError(e)
  } finally {
    busy.value = false
  }
}

async function onInsights() {
  if (!projectId.value) return
  busy.value = true
  try {
    const res = await api.getInsights(projectId.value)
    insights.value = res.data
    dockTab.value = 'insights'
  } catch (e) {
    notifyError(e)
  } finally {
    busy.value = false
  }
}

// ---------- AI 诊断 ----------

async function onAiDiagnose() {
  if (!projectId.value) return
  busy.value = true
  try {
    const res = await api.diagnose(projectId.value)
    aiResult.value = res.data
    dockTab.value = 'ai'
  } catch (e) {
    notifyError(e)
  } finally {
    busy.value = false
  }
}

// sourceLabel 来自 utils/format.js（大模型 / 规则降级 / 本地规则）

/** 探测 AI 服务：在线 + 是否接了真实模型；失败不打扰用户，只把状态置为离线 */
async function loadAiStatus() {
  try {
    const res = await api.aiHealth()
    aiStatus.value = res.data
  } catch {
    aiStatus.value = { reachable: false, llm: 'unknown', model: null }
  }
}

/** 规则改动后提示，并提示重新校验 */
function onRuleChanged(rule) {
  toaster.info(`${rule.code} 已更新，重新校验后按新阈值计分`)
}

// ---------- 历史推演 ----------

async function onOpenHistory() {
  historyOpen.value = true
  historyPage.value = 1
  historyTab.value = 'analysis'
  await loadHistory()
}

async function loadHistory() {
  if (!projectId.value) return
  try {
    const res = await api.listAnalyses(projectId.value, historyPage.value, historySize)
    historyItems.value = res.data.items || []
    historyTotal.value = res.data.total || 0
    historyDetail.value = null
    if (historyItems.value.length) {
      await loadHistoryDetail(historyItems.value[0].id)
    }
  } catch (e) {
    notifyError(e)
  }
}

async function loadHistoryDetail(id) {
  try {
    const res = await api.getAnalysis(projectId.value, id)
    historyDetail.value = res.data
  } catch (e) {
    notifyError(e)
  }
}

async function switchHistoryTab(tab) {
  historyTab.value = tab
  if (tab === 'recovery') {
    await loadRecoveryPlans()
  }
}

async function loadRecoveryPlans() {
  if (!projectId.value) return
  try {
    const res = await api.listRecoveryPlans(projectId.value, 20)
    recoveryPlans.value = res.data || []
    recoveryDetail.value = recoveryPlans.value.length ? recoveryPlans.value[0] : null
  } catch (e) {
    notifyError(e)
  }
}

// ---------- 生命周期 ----------

onMounted(async () => {
  window.addEventListener('keydown', onKeyDown)
  loadAiStatus()
  try {
    await loadProjects()
    const params = new URLSearchParams(window.location.search)
    const wanted = params.get('project')
    if (wanted && projects.value.some((p) => String(p.id) === wanted)) {
      projectId.value = Number(wanted)
      await loadData()
    } else {
      // 未指定工程时默认打开第一个，避免带着数据却停在空画布
      await loadData()
    }
    if (params.get('panel') === 'history') {
      await onOpenHistory()
    }
    if (params.get('panel') === 'ai') {
      await onAiDiagnose()
    }
    if (params.get('panel') === 'analysis') {
      await onAnalyze()
    }
    // ?select=节点ID 直接选中该节点（演示/截图用）
    const selectId = params.get('select')
    if (selectId) {
      const node = nodes.value.find((n) => n.id === Number(selectId))
      if (node) selection.value = { type: 'node', id: node.id }
    }
  } catch (e) {
    notify('连接后端失败：' + e.message)
  }
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKeyDown)
  window.removeEventListener('pointermove', onDragMove)
  window.removeEventListener('pointerup', onDragUp)
  window.removeEventListener('pointermove', onPanMove)
  window.removeEventListener('pointerup', onPanUp)
  window.removeEventListener('pointermove', onConnectMove)
  window.removeEventListener('pointerup', onConnectUp)
})
</script>

<style scoped>
.app {
  display: flex;
  flex-direction: column;
  height: 100%;
  overflow: hidden;
  /* 拖拽时不要选中文字 */
  user-select: none;
  -webkit-user-select: none;
}

.topbar {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  background: #0f172a;
  border-bottom: 1px solid #1e293b;
}

.brand {
  font-weight: 700;
  font-size: 15px;
  color: #38bdf8;
  letter-spacing: 1px;
}

.brand .sub {
  font-weight: 400;
  font-size: 11px;
  color: #64748b;
  margin-left: 8px;
}

.proj {
  width: 200px;
}

.spacer {
  flex: 1;
}

.zoom {
  width: 46px;
  text-align: center;
  color: #94a3b8;
}

.main {
  flex: 1;
  display: flex;
  min-height: 0;
}

.palette {
  width: 190px;
  padding: 10px;
  background: #0f172a;
  border-right: 1px solid #1e293b;
  overflow: auto;
  transition: width 0.18s ease, padding 0.18s ease;
}

.palette.collapsed {
  width: 0;
  padding: 0;
  border-right: none;
  overflow: hidden;
}

.collapse-btn {
  float: right;
  border: none;
  background: transparent;
  color: #64748b;
  padding: 0 4px;
  font-size: 13px;
  line-height: 1;
}

.collapse-btn:hover {
  color: #e2e8f0;
}

.panel-title {
  font-size: 11px;
  color: #64748b;
  text-transform: uppercase;
  letter-spacing: 1px;
  margin-bottom: 8px;
}

.palette-item {
  display: flex;
  gap: 8px;
  align-items: center;
  padding: 7px 8px;
  border-radius: 7px;
  cursor: pointer;
  border: 1px solid transparent;
}

.palette-item:hover {
  background: #1e293b;
  border-color: #334155;
}

.dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  flex: 0 0 auto;
}

.palette-label {
  font-size: 12px;
}

.palette-hint {
  font-size: 10px;
  color: #64748b;
}

.hint {
  color: #64748b;
  font-size: 11px;
  margin-top: 6px;
  line-height: 1.6;
}

.canvas-wrap {
  flex: 1;
  position: relative;
  min-width: 0;
}

.canvas {
  width: 100%;
  height: 100%;
  display: block;
  background: #0b1220;
  cursor: grab;
  user-select: none;
  -webkit-user-select: none;
}

/* 连线的透明命中区：加宽到 16px，点得中才能选中删除 */
.edge-hit {
  fill: none;
  stroke: transparent;
  stroke-width: 16;
  cursor: pointer;
  pointer-events: stroke;
}

.port {
  cursor: crosshair;
}

.port-label {
  fill: #64748b;
  font-size: 9px;
  text-anchor: end;
  pointer-events: none;
}

.port-label.left {
  text-anchor: start;
}

.port-more {
  fill: #94a3b8;
  font-weight: 600;
  font-size: 10px;
}

.port-more-btn {
  cursor: pointer;
}

.port-dialog {
  width: 360px;
  max-height: 70vh;
  display: flex;
  flex-direction: column;
}

.port-list {
  overflow: auto;
  margin-top: 8px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.port-item {
  display: flex;
  align-items: baseline;
  gap: 8px;
  text-align: left;
  background: #16243b;
  border: 1px solid #27405f;
  border-radius: 7px;
  padding: 7px 9px;
}

.port-item b {
  color: #38bdf8;
  font-size: 13px;
  min-width: 46px;
}

.port-item span {
  color: #94a3b8;
  font-size: 11px;
}

.port-item em {
  color: #64748b;
  font-style: normal;
  font-size: 11px;
  margin-left: auto;
}

.port-item:hover {
  border-color: #38bdf8;
}

.node-icon {
  font-size: 14px;
}

.node-del {
  cursor: pointer;
}

.ctx-menu {
  position: absolute;
  min-width: 130px;
  background: #111c2e;
  border: 1px solid #334155;
  border-radius: 8px;
  padding: 5px;
  z-index: 20;
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.45);
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.ctx-menu .ctx-title {
  font-size: 10px;
  color: #64748b;
  padding: 2px 6px;
}

.ctx-menu button {
  text-align: left;
  background: transparent;
  border: none;
  padding: 5px 8px;
  border-radius: 5px;
  font-size: 12px;
}

.ctx-menu button:hover {
  background: #1e293b;
}

.dialog-mask {
  position: fixed;
  inset: 0;
  background: rgba(2, 6, 23, 0.7);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 60;
}

.dialog {
  width: 320px;
  background: #111c2e;
  border: 1px solid #334155;
  border-radius: 12px;
  padding: 16px;
  box-shadow: 0 16px 40px rgba(0, 0, 0, 0.5);
}

.dialog-title {
  font-size: 14px;
  font-weight: 600;
  margin-bottom: 10px;
}

.dialog-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 14px;
}

.node-selected {
  filter: drop-shadow(0 0 7px rgba(56, 189, 248, 0.55));
}

.legend {
  position: absolute;
  left: 12px;
  bottom: 12px;
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
  max-width: 60%;
  color: #64748b;
  font-size: 10px;
  pointer-events: none;
}

.legend i {
  display: inline-block;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  margin-right: 4px;
}

.canvas-tip {
  position: absolute;
  right: 12px;
  bottom: 12px;
  color: #475569;
  font-size: 10px;
  pointer-events: none;
}

.canvas:active {
  cursor: grabbing;
}

.node-name {
  fill: #e2e8f0;
  font-size: 12px;
  font-weight: 600;
}

.node-meta {
  fill: #64748b;
  font-size: 10px;
}

.edge-label {
  font-size: 9px;
  opacity: 0.8;
}

.pending {
  fill: #f59e0b;
  font-size: 10px;
}

.empty {
  position: absolute;
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%);
  color: #475569;
  pointer-events: none;
}

.toast {
  position: absolute;
  left: 50%;
  bottom: 18px;
  transform: translateX(-50%);
  background: #1e293b;
  border: 1px solid #334155;
  padding: 7px 14px;
  border-radius: 8px;
  color: #e2e8f0;
  font-size: 12px;
  max-width: 70%;
}

.inspector {
  width: 260px;
  padding: 10px;
  background: #0f172a;
  border-left: 1px solid #1e293b;
  overflow: auto;
  transition: width 0.18s ease, padding 0.18s ease;
}

.inspector.collapsed {
  width: 0;
  padding: 0;
  border-left: none;
  overflow: hidden;
}

.expand-btn {
  position: absolute;
  top: 50%;
  transform: translateY(-50%);
  width: 26px;
  height: 46px;
  background: #0f172a;
  border: 1px solid #1e293b;
  color: #94a3b8;
  border-radius: 6px;
  z-index: 5;
  padding: 0;
  font-size: 13px;
}

.expand-btn:hover {
  color: #e2e8f0;
  border-color: #38bdf8;
}

.expand-btn.left {
  left: 8px;
}

.expand-btn.right {
  right: 8px;
}

.grid2 {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 8px;
}

.ports {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  align-items: center;
  margin-top: 4px;
}

.port-chip {
  background: #1e293b;
  border: 1px solid #334155;
  border-radius: 5px;
  padding: 2px 6px;
  font-size: 11px;
}

.port-chip em {
  color: #64748b;
  font-style: normal;
}

.row {
  display: flex;
  gap: 6px;
  margin-top: 10px;
}

.tiny {
  padding: 2px 7px;
  font-size: 11px;
}

.dock {
  height: 190px;
  background: #0f172a;
  border-top: 1px solid #1e293b;
  display: flex;
  flex-direction: column;
  position: relative;
  min-height: 90px;
  flex: none;
}

.dock-resizer {
  height: 8px;
  margin-top: -4px;
  margin-bottom: -4px;
  cursor: row-resize;
  z-index: 5;
  position: relative;
}

.dock-resizer::after {
  content: '';
  position: absolute;
  left: 50%;
  top: 3px;
  width: 44px;
  height: 3px;
  margin-left: -22px;
  border-radius: 2px;
  background: #334155;
  transition: background 0.15s ease;
}

.dock-resizer:hover::after {
  background: #38bdf8;
}

.tabs {
  display: flex;
  gap: 6px;
  padding: 6px 10px;
  border-bottom: 1px solid #1e293b;
  align-items: center;
}

.tabs button.active {
  background: #0284c7;
  border-color: #0ea5e9;
}

.status {
  color: #94a3b8;
  font-size: 11px;
}

.dock-body {
  flex: 1;
  overflow: auto;
  padding: 8px 12px;
}

.summary {
  color: #cbd5e1;
  margin-bottom: 8px;
  font-size: 12px;
}

.issue,
.fault,
.strategy {
  display: flex;
  gap: 8px;
  align-items: center;
  padding: 5px 6px;
  border-radius: 6px;
  cursor: pointer;
}

.issue:hover,
.fault:hover {
  background: #1e293b;
}

.sev {
  font-size: 9px;
  padding: 1px 5px;
  border-radius: 4px;
  color: #fff;
  flex: 0 0 auto;
}

.msg {
  color: #cbd5e1;
}

.sug {
  color: #64748b;
  font-size: 11px;
  margin-left: auto;
}

.strategy {
  flex-direction: column;
  align-items: stretch;
  border: 1px solid #1e293b;
  margin-bottom: 6px;
  padding: 8px;
  cursor: default;
}

.strategy-head {
  display: flex;
  gap: 8px;
  align-items: center;
}

.pill {
  font-size: 10px;
  padding: 1px 6px;
  border-radius: 4px;
}

.pill.ok {
  background: #14532d;
  color: #86efac;
}

.pill.no {
  background: #450a0a;
  color: #fca5a5;
}

.score {
  color: #38bdf8;
  font-weight: 700;
}

.meta {
  color: #64748b;
  font-size: 11px;
  margin-left: auto;
}

.strategy-detail {
  color: #94a3b8;
  font-size: 11px;
  margin-top: 4px;
}

.insight-row {
  display: flex;
  gap: 8px;
  align-items: center;
  padding: 5px 0;
  border-bottom: 1px dashed #1e293b;
}

.insight-row b {
  flex: 0 0 64px;
  color: #94a3b8;
  font-weight: 500;
  font-size: 11px;
}

/* 连线参数面板 */
.edge-ends {
  font-size: 12px;
  color: #cbd5e1;
  margin-bottom: 4px;
}

.edge-params {
  margin-top: 10px;
  padding: 10px;
  border: 1px solid #1e293b;
  border-radius: 8px;
  background: rgba(15, 23, 42, 0.6);
}

.ep-title {
  font-size: 12px;
  color: #e2e8f0;
  margin-bottom: 8px;
}

.ep-tip {
  display: block;
  font-size: 10.5px;
  color: #64748b;
  margin-top: 2px;
}

.ep-grid {
  display: grid;
  grid-template-columns: 74px 1fr;
  gap: 6px 8px;
  align-items: center;
}

.ep-grid label {
  font-size: 11.5px;
  color: #94a3b8;
}

.ep-grid input {
  width: 100%;
  padding: 4px 6px;
  font-size: 12px;
  border-radius: 6px;
  border: 1px solid #334155;
  background: #0b1220;
  color: #e2e8f0;
}

.ep-check {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 8px;
  font-size: 11.5px;
  color: #cbd5e1;
  cursor: pointer;
}

.ep-hint {
  margin-top: 8px;
  padding: 6px 8px;
  font-size: 11px;
  line-height: 1.5;
  color: #fbbf24;
  background: rgba(120, 53, 15, 0.28);
  border-left: 2px solid #f59e0b;
  border-radius: 4px;
}

/* Pareto 前沿：权衡图 + 明细表 */
.pareto-box {
  padding: 6px 0 2px;
}

.pareto-svg {
  width: 100%;
  max-width: 360px;
  height: 150px;
  display: block;
}

.pareto-svg .axis {
  stroke: #334155;
  stroke-width: 1;
}

.pareto-svg .axis-label {
  fill: #64748b;
  font-size: 9px;
}

.pareto-svg .dot {
  fill: rgba(56, 189, 248, 0.45);
  stroke: #38bdf8;
  stroke-width: 1;
}

.pareto-svg .dot.best {
  fill: rgba(56, 189, 248, 0.95);
  stroke: #e0f2fe;
  stroke-width: 2;
}

.pareto-svg .dot-label {
  fill: #e0f2fe;
  font-size: 9px;
}

.pareto-legend {
  font-size: 10.5px;
  color: #64748b;
  margin: 2px 0 6px;
}

.pareto-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 11.5px;
}

.pareto-table th,
.pareto-table td {
  padding: 4px 6px;
  text-align: left;
  border-bottom: 1px dashed #1e293b;
  color: #cbd5e1;
}

.pareto-table th {
  color: #64748b;
  font-weight: 500;
  font-size: 10.5px;
}

.pareto-table tr.best td {
  color: #7dd3fc;
  background: rgba(14, 116, 144, 0.16);
}

.pareto-table td:first-child {
  max-width: 320px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.chip {
  background: #1e293b;
  border: 1px solid #334155;
  border-radius: 5px;
  padding: 2px 7px;
  font-size: 11px;
  cursor: pointer;
}

.chip:hover {
  border-color: #38bdf8;
}

.chip.ok {
  color: #4ade80;
  border-color: #2f6b45;
}

.chip.warn {
  color: #fbbf24;
  border-color: #6b5320;
}

.meta {
  color: #64748b;
  font-size: 11px;
}

/* ---------- 历史抽屉 ---------- */

.overlay {
  position: fixed;
  inset: 0;
  background: rgba(2, 6, 23, 0.72);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 50;
}

.history-modal {
  width: 980px;
  max-width: 92vw;
  height: 620px;
  max-height: 86vh;
  background: #0f172a;
  border: 1px solid #1e293b;
  border-radius: 12px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.history-head,
.history-foot {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 14px;
  border-bottom: 1px solid #1e293b;
}

.history-foot {
  border-bottom: none;
  border-top: 1px solid #1e293b;
  justify-content: center;
}

.history-tabs {
  display: flex;
  gap: 6px;
  padding: 8px 14px 0;
}

.history-tabs button {
  border-radius: 999px;
  padding: 4px 12px;
  background: #131f33;
  border-color: #22304a;
}

.history-tabs button.active {
  background: linear-gradient(180deg, #0ea5e9, #0369a1);
  border-color: #0ea5e9;
}

.history-body {
  flex: 1;
  display: grid;
  grid-template-columns: 320px 1fr;
  min-height: 0;
}

.history-list {
  border-right: 1px solid #1e293b;
  overflow: auto;
  padding: 8px;
}

.history-item {
  padding: 8px;
  border-radius: 7px;
  cursor: pointer;
  border: 1px solid transparent;
}

.history-item:hover {
  background: #1e293b;
}

.history-item.active {
  background: #1e3a5f;
  border-color: #0ea5e9;
}

.hi-time {
  color: #38bdf8;
  font-size: 11px;
}

.hi-summary {
  font-size: 12px;
  margin: 3px 0;
}

.hi-meta {
  color: #64748b;
  font-size: 11px;
}

.history-detail {
  overflow: auto;
  padding: 12px 14px;
}

.ai-text {
  white-space: pre-wrap;
  font-family: inherit;
  color: #cbd5e1;
  font-size: 12px;
  line-height: 1.75;
  margin: 8px 0;
}

/* ---------- 动效：传播流动 / 故障脉冲 ---------- */

.edge-active {
  stroke-linecap: round;
  animation: dashFlow 1s linear infinite;
  filter: drop-shadow(0 0 5px rgba(56, 189, 248, 0.65));
}

.edge-problem {
  stroke-dasharray: 6 5;
  animation: dashFlow 1.4s linear infinite;
  filter: drop-shadow(0 0 4px rgba(239, 68, 68, 0.55));
}

@keyframes dashFlow {
  to {
    stroke-dashoffset: -32;
  }
}

.node-fault {
  animation: faultPulse 1.4s ease-in-out infinite;
}

@keyframes faultPulse {
  0%,
  100% {
    filter: drop-shadow(0 0 0 rgba(239, 68, 68, 0));
  }
  50% {
    filter: drop-shadow(0 0 12px rgba(239, 68, 68, 0.95));
  }
}

/* ---------- 视觉统一调整 ---------- */

.topbar {
  background: linear-gradient(180deg, #0f1a2e, #0b1424);
  border-bottom: 1px solid #1c2a41;
  padding: 10px 14px;
}

.brand {
  font-size: 16px;
  letter-spacing: 0.5px;
}

.brand::before {
  content: '◆';
  color: #38bdf8;
  margin-right: 8px;
}

.topbar button {
  border-radius: 8px;
  padding: 6px 11px;
}

.topbar button.primary {
  background: linear-gradient(180deg, #0ea5e9, #0284c7);
  border-color: #0ea5e9;
  font-weight: 600;
}

.palette,
.inspector {
  background: linear-gradient(180deg, #0d1729, #0a1322);
}

.palette-item {
  border: 1px solid transparent;
  border-radius: 9px;
  padding: 8px;
  transition: background 0.15s ease, border-color 0.15s ease, transform 0.15s ease;
}

.palette-search {
  margin-bottom: 8px;
  height: 28px;
}

.palette-group {
  font-size: 10px;
  color: #475569;
  letter-spacing: 1px;
  margin: 8px 0 2px;
}

.palette-group-wrap {
  margin-bottom: 4px;
}

.palette-item:hover {
  background: #16243b;
  border-color: #27405f;
  transform: translateX(2px);
}

.palette .dot {
  width: 20px;
  height: 20px;
  border-radius: 6px;
  opacity: 0.85;
}

.inspector input,
.inspector select {
  height: 30px;
  border-radius: 7px;
}

.inspector label {
  margin-top: 10px;
  letter-spacing: 0.4px;
}

.canvas {
  background: radial-gradient(1200px 600px at 50% 0%, #0d1a2e 0%, #0a1220 62%, #080e1a 100%);
}

.dock {
  background: #0c1526;
}

.tabs button {
  border-radius: 999px;
  padding: 4px 12px;
  background: #131f33;
  border-color: #22304a;
}

.tabs button.active {
  background: linear-gradient(180deg, #0ea5e9, #0369a1);
  border-color: #0ea5e9;
}

.panel-title {
  letter-spacing: 1.2px;
}

.node-name {
  font-size: 12.5px;
}

.node-meta {
  font-size: 10px;
}

/* ---------- 视觉 v3：中性灰底 + 单一强调色，去掉发光/毛玻璃/渐变 ---------- */

.app {
  font-family: var(--cm-font);
  background: var(--cm-bg);
  color: var(--cm-text);
}

/* 顶栏：分组靠留白和分隔线，不用彩色胶囊 */
.topbar {
  flex-wrap: wrap;
  gap: 8px 14px;
  padding: 9px 16px;
  background: var(--cm-panel);
  border-bottom: 1px solid var(--cm-line);
  box-shadow: none;
}

.brand {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-size: 14px;
  font-weight: 600;
  letter-spacing: 0;
  color: var(--cm-text);
  white-space: nowrap;
}

.brand::before {
  content: '';
  width: 7px;
  height: 7px;
  border-radius: 1px;
  background: var(--cm-accent);
  text-shadow: none;
  margin: 0;
}

.brand .sub {
  font-size: 11px;
  font-weight: 400;
  color: var(--cm-muted);
  letter-spacing: 0;
  padding-left: 9px;
  border-left: 1px solid var(--cm-line);
  white-space: nowrap;
}

.tool-group {
  display: flex;
  align-items: center;
  gap: 1px;
  padding: 0;
  border: none;
  border-radius: 0;
  background: none;
}

.tool-group button {
  flex: 0 0 auto;
  white-space: nowrap;
  background: transparent;
  border-color: transparent;
  color: var(--cm-dim);
}

.tool-group button:hover:not(:disabled) {
  background: var(--cm-elev);
  border-color: var(--cm-line);
  color: var(--cm-text);
}

.tool-group button:disabled {
  opacity: 0.4;
}

/* 折到第二行时，分析动作贴右 */
.action-group {
  margin-left: auto;
}

.topbar button {
  border-radius: 6px;
  padding: 6px 9px;
  font-size: 12.5px;
  line-height: 1.2;
  box-shadow: none;
}

.icon-btn {
  min-width: 26px;
  padding: 6px 5px;
  font-size: 13px;
}

.topbar button.primary,
.topbar button.primary:hover:not(:disabled) {
  background: var(--cm-accent);
  border-color: var(--cm-accent);
  color: #fff;
  font-weight: 500;
  box-shadow: none;
}

.topbar button.primary:hover:not(:disabled) {
  background: var(--cm-accent-hi);
  border-color: var(--cm-accent-hi);
}

.topbar .zoom,
.zoom {
  width: 42px;
  font-size: 12px;
  color: var(--cm-dim);
  font-variant-numeric: tabular-nums;
}

.proj,
.tool-group select {
  width: 172px;
  height: 28px;
  background: var(--cm-panel);
  border: 1px solid var(--cm-line);
  border-radius: 6px;
  color: var(--cm-text);
  padding: 0 8px;
}

.tool-sep {
  width: 1px;
  height: 16px;
  background: var(--cm-line);
  margin: 0 6px;
}

/* 侧栏 */
.palette,
.inspector {
  border-color: var(--cm-line);
}

.panel-title {
  color: var(--cm-muted);
  font-size: 11px;
  letter-spacing: 0.4px;
}

.inspector input,
.inspector select,
.palette select {
  background: var(--cm-panel);
  border: 1px solid var(--cm-line);
  color: var(--cm-text);
}

.inspector input,
.inspector select {
  height: 30px;
}

/* 属性面板里的「下拉 + 按钮」一行：别让 select 的 100% 宽把按钮挤成竖排 */
.inspector .row select,
.inspector .row input {
  flex: 1 1 auto;
  min-width: 0;
}

.inspector .row button {
  flex: 0 0 auto;
  white-space: nowrap;
}

/* 画布：平板底色，不要蓝色光晕 */
.canvas {
  background: #0f1115;
}

.legend {
  left: 16px;
  bottom: 14px;
  gap: 6px 14px;
  max-width: 52%;
  padding: 6px 9px;
  border-radius: 6px;
  background: rgba(16, 18, 21, 0.86);
  border: 1px solid var(--cm-line);
  backdrop-filter: none;
  color: var(--cm-muted);
  font-size: 11px;
}

.legend span {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 0;
  border-radius: 0;
  background: none;
}

.legend i {
  width: 6px;
  height: 6px;
  border-radius: 1px;
  box-shadow: none;
}

.canvas-tip {
  right: 16px;
  bottom: 16px;
  color: var(--cm-muted);
  font-size: 10.5px;
}

/* 节点文字 */
.node-name {
  fill: #e6e8ec;
  letter-spacing: 0;
}

.node-icon {
  fill: #cfd6e2;
  font-size: 11px;
  font-weight: 600;
}

.node-meta {
  fill: #8b909a;
}

/* 底部面板：直角、细边，页签用下划线 */
.dock {
  background: var(--cm-panel);
  border-top: 1px solid var(--cm-line);
  border-radius: 0;
  box-shadow: none;
}

.dock-body {
  background-image: none;
}

.dock-resizer::after {
  content: '';
  display: block;
  width: 32px;
  height: 2px;
  margin: 3px auto;
  border-radius: 1px;
  background: var(--cm-line-strong);
}

.dock-resizer:hover::after {
  background: var(--cm-dim);
}

.tabs {
  padding: 0 12px;
  gap: 2px;
  border-bottom: 1px solid var(--cm-line);
}

.tabs button,
.tabs button.active {
  border-radius: 0;
  background: transparent;
  border: none;
  border-bottom: 2px solid transparent;
  padding: 8px 10px 6px;
  color: var(--cm-dim);
  font-size: 12.5px;
}

.tabs button:hover:not(.active) {
  background: transparent;
  color: var(--cm-text);
}

.tabs button.active {
  color: var(--cm-text);
  border-bottom-color: var(--cm-accent);
  font-weight: 500;
}

.insight-row {
  border-bottom: 1px solid var(--cm-line);
}

.insight-row b {
  color: var(--cm-dim);
}

/* 弹窗 */
.dialog-mask,
.overlay {
  background: rgba(6, 7, 9, 0.72);
  backdrop-filter: none;
}

.dialog {
  width: 340px;
  background: var(--cm-panel);
  border: 1px solid var(--cm-line-strong);
  border-radius: 8px;
  box-shadow: 0 12px 32px rgba(0, 0, 0, 0.45);
}

.dialog-title {
  display: block;
  font-size: 14px;
  font-weight: 600;
}

.dialog-title::before {
  content: none;
}

.history-modal {
  background: var(--cm-panel);
  border: 1px solid var(--cm-line-strong);
  border-radius: 8px;
  box-shadow: 0 16px 40px rgba(0, 0, 0, 0.5);
}

/* 滚动条：细、灰，不抢焦点 */
.app *::-webkit-scrollbar {
  width: 8px;
  height: 8px;
}

.app *::-webkit-scrollbar-track {
  background: transparent;
}

.app *::-webkit-scrollbar-thumb {
  background: #2b3039;
  border-radius: 4px;
  border: 2px solid transparent;
  background-clip: padding-box;
}

.app *::-webkit-scrollbar-thumb:hover {
  background: #3a4049;
  background-clip: padding-box;
}

.app button:focus-visible,
.app input:focus-visible,
.app select:focus-visible {
  outline: 1px solid var(--cm-accent);
  outline-offset: 1px;
}
</style>
