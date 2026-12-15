# 性能压测

目标接口：`POST /api/experiments/propagate`（纯计算，不访问数据库），用来回答「这套推演算法能扛多大规模、多高并发」。

## 怎么跑

```powershell
# 本机装了 k6（本机路径 E:\app\k6.exe，已在 PATH）
k6 run perf/experiments.js

# 换规模：SCALE=200（默认 20）
$env:SCALE='200'; k6 run perf/experiments.js

# 没装 k6 也可以用 Docker（需要容器能访问后端）
docker run --rm -i --add-host=host.docker.internal:host-gateway `
  -e BASE_URL=http://host.docker.internal:8080 grafana/k6 run - < perf/experiments.js
```

脚本是 10s 爬坡到 10 VU、20s 稳在 20 VU、10s 收尾，阈值 `p95 < 500ms`、失败率 `< 1%`。

## 实测结果（2026-12-15，本机 i5 + Windows 11，后端单实例）

| 拓扑规模 | 请求数 | 吞吐 | 平均 | P95 | 最大 | 失败率 |
| --- | --- | --- | --- | --- | --- | --- |
| 20 节点 / 19 边 | 631,402 | 15,785 req/s | 0.51 ms | 1.17 ms | 11.8 ms | 0% |
| 200 节点 / 199 边 | 39,397 | 985 req/s | 10.81 ms | 18.89 ms | 52.14 ms | 0% |

原始输出：`perf/results/k6-experiments.txt`、`perf/results/k6-experiments-200.txt`。

结论：

1. 20 节点规模下单核就能跑到 1.5 万 QPS，说明算法本身不是瓶颈；
2. 200 节点时 P95 仍低于 20 ms，远低于交互式分析的 1 秒阈值；
3. 200 节点吞吐掉到 985 req/s，是单请求 O(V+E) 的线性成本，符合预期（199 边 × 2 套模型）。

## 运行指标

后端已接入 Spring Boot Actuator：

| 端点 | 用途 |
| --- | --- |
| `GET /actuator/health` | 存活 + 数据库连通性 |
| `GET /actuator/metrics` | 62 项指标（JVM 内存、GC、HTTP、线程池） |
| `GET /actuator/metrics/jvm.memory.used` | 单项指标明细 |

压测时另开一个窗口看 `jvm.memory.used` 和 `http.server.requests`，可以说明「延迟不是 GC 造成的」。

## 注意

- 数据是本机 loopback 结果，不含网络开销，写论文时要标注测试拓扑与机器配置；
- k6 的 `options.stages` 决定了压测曲线，改 VU 数会改变吞吐数字，对比时必须同配置。