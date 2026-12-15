export const NODE_KINDS = [
  { kind: 'host', label: '物理机 / 宿主机', color: '#4f8db3', hint: '承载容器与服务', category: '计算' },
  { kind: 'vm', label: '虚拟机', color: '#5b7fa8', hint: '与宿主机同类', category: '计算' },
  { kind: 'k8s_cluster', label: 'K8s 集群', color: '#5a8f9b', hint: '承载 Pod 与负载', category: '计算' },
  { kind: 'pod', label: 'Pod / 工作负载', color: '#4f9e8f', hint: 'K8s 最小调度单元', category: '计算' },
  { kind: 'container', label: '容器', color: '#5a9a6f', hint: '请求 CPU / 内存', category: '计算' },
  { kind: 'service', label: '应用服务', color: '#b08a3e', hint: '必须依赖中间件', category: '应用' },
  { kind: 'middleware', label: '中间件', color: '#a1667f', hint: 'MySQL / Redis / MQ', category: '存储与中间件' },
  { kind: 'object_storage', label: '对象存储', color: '#b3763f', hint: 'OSS / S3，外部依赖', category: '存储与中间件' },
  { kind: 'gateway', label: '网关 / 负载均衡', color: '#7d6fae', hint: '业务入口', category: '网络入口' },
  { kind: 'ingress', label: 'Ingress', color: '#8f7bb0', hint: '集群入口，等同网关', category: '网络入口' },
  { kind: 'external', label: '外部系统', color: '#7c8794', hint: '拓扑之外', category: '网络入口' }
]

/** 节点图标：用单个汉字代替 emoji，画布里更像工程图而不是表情包 */
export const KIND_ICON = {
  host: '机',
  vm: '虚',
  k8s_cluster: 'K',
  pod: 'P',
  container: '容',
  service: '服',
  middleware: '库',
  object_storage: '存',
  gateway: '网',
  ingress: '入',
  external: '外'
}

export const EDGE_KINDS = [
  { kind: 'depends_on', label: '调用依赖', color: '#4f8db3', needsPort: true, dash: '', hint: '接口级·需端口' },
  { kind: 'deploy_on', label: '部署于', color: '#5a6472', needsPort: false, dash: '6 4', hint: '节点级' },
  { kind: 'network_link', label: '网络可达', color: '#7d6fae', needsPort: false, dash: '3 3', hint: '节点级·主机之间' },
  { kind: 'port_map', label: '端口映射', color: '#b08a3e', needsPort: true, dash: '2 3', hint: '接口级·需端口' },
  { kind: 'replicate', label: '主备复制', color: '#a1667f', needsPort: true, dash: '10 4', hint: '接口级·需端口' }
]

export function kindMeta(kind) {
  return NODE_KINDS.find((k) => k.kind === kind) || NODE_KINDS[0]
}

export function edgeMeta(kind) {
  return EDGE_KINDS.find((k) => k.kind === kind) || EDGE_KINDS[0]
}

export const SEVERITY_COLOR = {
  ERROR: '#d1615c',
  WARN: '#c08a3e',
  INFO: '#6d90b3'
}
