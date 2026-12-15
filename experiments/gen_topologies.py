"""生成故障传播对比实验用的拓扑数据集（纯标准库，无第三方依赖）。

用法：
    python experiments/gen_topologies.py

输出：experiments/dataset/*.json
每个文件是一份可以直接 POST 给 /api/experiments/propagate 的请求体，
文件里额外带 meta 字段说明家族/规模/变体，运行脚本会忽略它。

设计原则：
1. 四种家族覆盖「深链、扇入、环、分层」四类真实结构；
2. 规模 5/10/20/50/100 递进，另有 200 节点验证规模上限；
3. 每个家族在 20 节点下再出 retry（重试风暴）和 degradable（可降级）两个变体，
   这两个变体是加权模型和朴素跳数模型差异最大的场景。
"""
import json
import os

ROOT = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(ROOT, "dataset")

NODE_TEMPLATE = {
    "cpuCores": 8,
    "cpuRequest": 0.5,
    "memTotalMb": 16384,
    "memRequestMb": 1024,
    "diskGb": 500,
    "status": "healthy",
}


def node(i, name, kind):
    data = {"id": i, "name": name, "kind": kind}
    data.update(NODE_TEMPLATE)
    return data


def edge(i, src, dst, **kwargs):
    data = {
        "id": i,
        "sourceNodeId": src,
        "targetNodeId": dst,
        "kind": "depends_on",
        "weight": 0.9,
        "latencyMs": 20,
        "retryCount": 0,
        "timeoutMs": 0,
        "circuitOpen": False,
        "degradable": False,
    }
    data.update(kwargs)
    return data


def fault(node_id, name):
    return [{"id": 1, "nodeId": node_id, "nodeName": name, "type": "node_down", "severity": "high"}]


def chain(n, **edge_kwargs):
    nodes = [node(1, "gateway-1", "gateway")]
    for i in range(2, n + 1):
        kind = "middleware" if i == n else "service"
        nodes.append(node(i, ("db-1" if i == n else f"svc-{i}"), kind))
    edges = [edge(i, i, i + 1, **edge_kwargs) for i in range(1, n)]
    return nodes, edges, fault(n, nodes[-1]["name"])


def star(n, **edge_kwargs):
    nodes = [node(1, "db-1", "middleware")]
    for i in range(2, n + 1):
        nodes.append(node(i, f"svc-{i}", "service"))
    edges = [edge(i, i, 1, **edge_kwargs) for i in range(2, n + 1)]
    return nodes, edges, fault(1, "db-1")


def ring(n, **edge_kwargs):
    nodes = [node(1, "gateway-1", "gateway")]
    for i in range(2, n + 1):
        nodes.append(node(i, f"svc-{i}", "service"))
    edges = [edge(i, i, i + 1, **edge_kwargs) for i in range(1, n)]
    edges.append(edge(n, n, 1, **edge_kwargs))
    return nodes, edges, fault(1, "gateway-1")


def layered(n, **edge_kwargs):
    """三层：网关 → 服务层 → 中间件层，每层之间全交叉，模拟真实汇聚结构。"""
    nodes = [node(1, "gateway-1", "gateway")]
    services = list(range(2, max(3, n // 2 + 2)))
    dbs = list(range(max(3, n // 2 + 2), n + 1))
    for i in services:
        nodes.append(node(i, f"svc-{i}", "service"))
    for i in dbs:
        nodes.append(node(i, f"db-{i}", "middleware"))
    edges, eid = [], 1
    for s in services:
        edges.append(edge(eid, s, 1, **edge_kwargs))
        eid += 1
    for d in dbs:
        for s in services:
            # 方向：服务依赖中间件（source=服务，target=库），故障从库向上游扩散
            edges.append(edge(eid, s, d, **edge_kwargs))
            eid += 1
    return nodes, edges, fault(dbs[0], nodes[dbs[0] - 1]["name"])


def open_circuit(topo, position):
    """把链上某条边的熔断打开：加权模型会在此截断，朴素基线照旧一路传下去。

    这是「模型更保守」的核心场景：不设熔断的拓扑，一旦下游故障会把整条链拖死。
    """
    nodes, edges, faults = topo
    if edges:
        edges[min(position, len(edges) - 1)]["circuitOpen"] = True
    return nodes, edges, faults


FAMILIES = {"chain": chain, "star": star, "ring": ring, "layered": layered}
SCALES = [5, 10, 20, 50, 100]


def write(name, family, scale, variant, builder):
    nodes, edges, faults = builder
    payload = {
        "meta": {
            "name": name,
            "family": family,
            "nodes": len(nodes),
            "edges": len(edges),
            "variant": variant,
        },
        "nodes": nodes,
        "edges": edges,
        "faults": faults,
        "includeBaseline": True,
    }
    path = os.path.join(OUT, name + ".json")
    with open(path, "w", encoding="utf-8") as f:
        json.dump(payload, f, ensure_ascii=False, indent=1)
    return len(nodes), len(edges)


def main():
    os.makedirs(OUT, exist_ok=True)
    for stale in os.listdir(OUT):
        if stale.endswith(".json"):
            os.remove(os.path.join(OUT, stale))
    produced = []

    for family, builder in FAMILIES.items():
        for scale in SCALES:
            name = f"{family}-{scale}"
            nodes, edges, _ = builder(scale)
            produced.append((name, write(name, family, scale, "base", (nodes, edges, builder(scale)[2]))))

    for family, builder in FAMILIES.items():
        nodes, edges, _ = builder(20)
        retry = builder(20, retryCount=5, timeoutMs=2000, weight=1.1)
        produced.append((f"{family}-20-retry", write(f"{family}-20-retry", family, 20, "retry", retry)))
        degraded = builder(20, degradable=True, weight=0.6, latencyMs=80)
        produced.append(
            (f"{family}-20-degradable", write(f"{family}-20-degradable", family, 20, "degradable", degraded))
        )

    for family in ("chain", "ring", "layered"):
        topo = open_circuit(FAMILIES[family](20), 2)
        produced.append((f"{family}-20-circuit", write(f"{family}-20-circuit", family, 20, "circuit", topo)))

    for family in ("chain", "star"):
        nodes, edges, faults = FAMILIES[family](200)
        produced.append((f"{family}-200", write(f"{family}-200", family, 200, "base", (nodes, edges, faults))))

    print(f"已生成 {len(produced)} 个拓扑：{OUT}")
    for name, (n, e) in produced:
        print(f"  {name:<24} {n:>4} 节点 {e:>5} 连线")


if __name__ == "__main__":
    main()