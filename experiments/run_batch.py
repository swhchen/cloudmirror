"""批量跑拓扑：调 /api/experiments/propagate，汇总成 CSV + summary.json。

用法：
    python experiments/run_batch.py [http://127.0.0.1:8080]

输出：
    experiments/results/matrix.csv      每个拓扑一行，含加权模型与朴素基线的对比
    experiments/results/summary.json    按家族聚合的均值/极值，供报告与论文引用
"""
import csv
import json
import os
import sys
import time
import urllib.error
import urllib.request

ROOT = os.path.dirname(os.path.abspath(__file__))
DATASET = os.path.join(ROOT, "dataset")
RESULTS = os.path.join(ROOT, "results")

FIELDS = [
    "topology", "family", "variant", "nodes", "edges", "fault_node",
    "weighted_affected", "weighted_ratio", "baseline_affected", "baseline_ratio", "delta",
    "weighted_certain", "baseline_certain", "delta_certain", "weighted_avg_strength", "baseline_avg_strength",
    "weighted_max_distance", "weighted_max_arrival_ms",
    "top1_node", "top1_strength", "elapsed_ms",
]


def avg(values):
    return round(sum(values) / len(values), 4) if values else 0.0


def post(base, payload, timeout=180):
    body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
    req = urllib.request.Request(
        base + "/api/experiments/propagate",
        data=body,
        headers={"Content-Type": "application/json; charset=utf-8"},
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        data = json.loads(resp.read().decode("utf-8"))
    if data.get("code") != 0:
        raise RuntimeError(f"接口返回失败：{data.get('message')}")
    return data["data"]


def load_all():
    files = sorted(f for f in os.listdir(DATASET) if f.endswith(".json"))
    for name in files:
        with open(os.path.join(DATASET, name), encoding="utf-8") as f:
            yield name[:-5], json.load(f)


def main():
    base = sys.argv[1] if len(sys.argv) > 1 else "http://127.0.0.1:8080"
    os.makedirs(RESULTS, exist_ok=True)
    rows = []

    for name, payload in load_all():
        payload.pop("meta", None)
        started = time.time()
        try:
            data = post(base, payload)
        except (urllib.error.URLError, RuntimeError) as exc:
            print(f"[跳过] {name}: {exc}")
            continue
        elapsed = int((time.time() - started) * 1000)
        row = data["perFault"][0]
        top1 = row["top"][0] if row["top"] else {}
        weighted = data["weighted"]["affected"]
        baseline = data["baseline"]["affected"] if data.get("baseline") else []
        variant = "base"
        for suffix in ("retry", "degradable", "circuit"):
            if name.endswith("-" + suffix):
                variant = suffix
        rows.append({
            "topology": name,
            "family": name.split("-")[0],
            "variant": variant,
            "nodes": data["totalNodes"],
            "edges": data["totalEdges"],
            "fault_node": row["faultNodeName"],
            "weighted_affected": row["weightedAffected"],
            "weighted_ratio": round(row["weightedRatio"], 4),
            "baseline_affected": row["baselineAffected"],
            "baseline_ratio": round(row["baselineRatio"], 4),
            "delta": row["delta"],
            "weighted_certain": data["weighted"]["certainCount"],
            "baseline_certain": (data.get("baseline") or {}).get("certainCount", 0),
            "delta_certain": data["weighted"]["certainCount"] - (data.get("baseline") or {}).get("certainCount", 0),
            "weighted_avg_strength": avg([a["strength"] for a in weighted]),
            "baseline_avg_strength": avg([a["strength"] for a in baseline]),
            "weighted_max_distance": max((a["distance"] for a in weighted), default=0),
            "weighted_max_arrival_ms": max((a["arrivalMs"] for a in weighted), default=0),
            "top1_node": top1.get("nodeName", ""),
            "top1_strength": round(top1.get("strength", 0.0), 4),
            "elapsed_ms": elapsed,
        })
        print(f"{name:<24} 模型 {row['weightedAffected']:>4} / 基线 {row['baselineAffected']:>4}  {elapsed:>5} ms")

    csv_path = os.path.join(RESULTS, "matrix.csv")
    with open(csv_path, "w", encoding="utf-8-sig", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=FIELDS)
        writer.writeheader()
        writer.writerows(rows)

    summary = aggregate(rows)
    with open(os.path.join(RESULTS, "summary.json"), "w", encoding="utf-8") as f:
        json.dump(summary, f, ensure_ascii=False, indent=2)

    print(f"\n完成 {len(rows)} 个拓扑 → {csv_path}")
    print(json.dumps(summary["overall"], ensure_ascii=False, indent=2))


def aggregate(rows):
    by_family = {}
    for row in rows:
        item = by_family.setdefault(row["family"], {
            "count": 0, "weighted_ratio": [], "baseline_ratio": [], "delta": [], "elapsed_ms": [],
        })
        item["count"] += 1
        item["weighted_ratio"].append(row["weighted_ratio"])
        item["baseline_ratio"].append(row["baseline_ratio"])
        item["delta"].append(row["delta"])
        item["elapsed_ms"].append(row["elapsed_ms"])

    families = {}
    for family, item in by_family.items():
        families[family] = {
            "count": item["count"],
            "avg_weighted_ratio": avg(item["weighted_ratio"]),
            "avg_baseline_ratio": avg(item["baseline_ratio"]),
            "avg_delta": avg(item["delta"]),
            "max_elapsed_ms": max(item["elapsed_ms"]),
        }

    return {
        "generated_at": time.strftime("%Y-%m-%d %H:%M:%S"),
        "overall": {
            "topologies": len(rows),
            "avg_weighted_ratio": avg([r["weighted_ratio"] for r in rows]),
            "avg_baseline_ratio": avg([r["baseline_ratio"] for r in rows]),
            "avg_delta": avg([r["delta"] for r in rows]),
            "avg_certain_weighted": avg([r["weighted_certain"] for r in rows]),
            "avg_certain_baseline": avg([r["baseline_certain"] for r in rows]),
            "max_nodes": max((r["nodes"] for r in rows), default=0),
            "max_edges": max((r["edges"] for r in rows), default=0),
            "max_elapsed_ms": max((r["elapsed_ms"] for r in rows), default=0),
            "diff_cases": sum(1 for r in rows if r["delta"] != 0),
        },
        "families": families,
        "rows": rows,
    }


if __name__ == "__main__":
    main()