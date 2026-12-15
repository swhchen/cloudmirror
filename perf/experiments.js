import http from 'k6/http'
import { check } from 'k6'
import { Trend } from 'k6/metrics'

/**
 * 压测 /api/experiments/propagate —— 纯计算接口，不碰数据库，最能反映算法本身的吞吐。
 *
 * 用法（本机后端在 8080）：
 *   docker run --rm -i --add-host=host.docker.internal:host-gateway \
 *     -e BASE_URL=http://host.docker.internal:8080 \
 *     grafana/k6 run - < perf/experiments.js
 *
 * 也可以在装了 k6 的机器上直接：
 *   k6 run perf/experiments.js
 */
const BASE_URL = __ENV.BASE_URL || 'http://127.0.0.1:8080'
const SCALE = Number(__ENV.SCALE || 20)
const duration = new Trend('experiment_duration', true)

/** 生成一个 N 节点的链式拓扑（与服务端 dataset 里的 chain-N 等价） */
function payload(n) {
  const nodes = [{ id: 1, name: 'gateway-1', kind: 'gateway', cpuCores: 8, cpuRequest: 0.5, memTotalMb: 16384, memRequestMb: 1024, diskGb: 500, status: 'healthy' }]
  for (let i = 2; i <= n; i++) {
    nodes.push({
      id: i,
      name: i === n ? 'db-1' : `svc-${i}`,
      kind: i === n ? 'middleware' : 'service',
      cpuCores: 8,
      cpuRequest: 0.5,
      memTotalMb: 16384,
      memRequestMb: 1024,
      diskGb: 500,
      status: 'healthy',
    })
  }
  const edges = []
  for (let i = 1; i < n; i++) {
    edges.push({
      id: i, sourceNodeId: i, targetNodeId: i + 1, kind: 'depends_on',
      weight: 0.9, latencyMs: 20, retryCount: 0, timeoutMs: 0,
      circuitOpen: false, degradable: false,
    })
  }
  return JSON.stringify({
    nodes, edges,
    faults: [{ id: 1, nodeId: n, nodeName: `db-1`, type: 'node_down', severity: 'high' }],
    includeBaseline: true,
  })
}

const body = payload(SCALE)

export const options = {
  scenarios: {
    steady: {
      executor: 'ramping-vus',
      startVUs: 1,
      stages: [
        { duration: '10s', target: 10 },
        { duration: '20s', target: 20 },
        { duration: '10s', target: 0 },
      ],
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<500'],
    experiment_duration: ['p(95)<500'],
  },
}

export default function () {
  const res = http.post(`${BASE_URL}/api/experiments/propagate`, body, {
    headers: { 'Content-Type': 'application/json' },
    tags: { api: 'experiments' },
  })
  experiment_duration.add(res.timings.duration)
  check(res, {
    'status 200': (r) => r.status === 200,
    'code 0': (r) => {
      try {
        return JSON.parse(r.body).code === 0
      } catch (e) {
        return false
      }
    },
  })
}