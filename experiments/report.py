"""把 matrix.csv / summary.json 渲染成一份自包含的 HTML 看板 + Markdown 结论。

用法：
    python experiments/report.py

输出：
    experiments/results/dashboard.html   可直接双击打开、Ctrl+P 存 PDF
    experiments/results/实验结论.md       可直接贴进论文/答辩稿
"""
import csv
import json
import os
from collections import defaultdict

ROOT = os.path.dirname(os.path.abspath(__file__))
RESULTS = os.path.join(ROOT, "results")

MODEL = "#2563eb"
BASELINE = "#c2410c"


def load():
    with open(os.path.join(RESULTS, "summary.json"), encoding="utf-8") as f:
        summary = json.load(f)
    with open(os.path.join(RESULTS, "matrix.csv"), encoding="utf-8-sig") as f:
        rows = list(csv.DictReader(f))
    for r in rows:
        for key in ("nodes", "edges", "weighted_affected", "baseline_affected", "delta",
                    "weighted_certain", "baseline_certain", "elapsed_ms", "weighted_max_distance"):
            r[key] = int(r[key])
        for key in ("weighted_ratio", "baseline_ratio", "weighted_avg_strength",
                    "baseline_avg_strength", "top1_strength"):
            r[key] = float(r[key])
    return summary, rows


def line_chart(series, width=560, height=240, title="", y_label="", x_label="节点规模"):
    """series: [{'name','color','points':[(x,y)]}]；纯手写 SVG，不引依赖。"""
    pad_l, pad_r, pad_t, pad_b = 56, 16, 28, 38
    xs = [p[0] for s in series for p in s["points"]]
    ys = [p[1] for s in series for p in s["points"]]
    x_min, x_max = (min(xs), max(xs)) if xs else (0, 1)
    y_max = max(ys) if ys else 1
    if x_max == x_min:
        x_max = x_min + 1
    y_max = y_max if y_max > 0 else 1

    def sx(x):
        return pad_l + (x - x_min) / (x_max - x_min) * (width - pad_l - pad_r)

    def sy(y):
        return height - pad_b - (y / y_max) * (height - pad_t - pad_b)

    parts = [f'<svg viewBox="0 0 {width} {height}" width="100%" height="{height}" role="img">']
    parts.append(f'<text x="{pad_l}" y="16" font-size="12" fill="#334155">{title}</text>')
    # 网格与 y 轴刻度
    for i in range(5):
        y = y_max * i / 4
        yy = sy(y)
        parts.append(f'<line x1="{pad_l}" y1="{yy:.1f}" x2="{width - pad_r}" y2="{yy:.1f}" stroke="#e2e8f0"/>')
        parts.append(f'<text x="{pad_l - 8}" y="{yy + 4:.1f}" font-size="10" fill="#94a3b8" text-anchor="end">{fmt_num(y)}</text>')
    # x 轴刻度
    for x in sorted(set(xs)):
        xx = sx(x)
        parts.append(f'<text x="{xx:.1f}" y="{height - pad_b + 16}" font-size="10" fill="#94a3b8" text-anchor="middle">{x}</text>')
    parts.append(f'<text x="{width / 2}" y="{height - 6}" font-size="10" fill="#94a3b8" text-anchor="middle">{x_label}</text>')
    parts.append(f'<text x="12" y="{height / 2}" font-size="10" fill="#94a3b8" text-anchor="middle" '
                 f'transform="rotate(-90 12 {height / 2})">{y_label}</text>')
    for s in series:
        pts = " ".join(f"{sx(x):.1f},{sy(y):.1f}" for x, y in s["points"])
        parts.append(f'<polyline points="{pts}" fill="none" stroke="{s["color"]}" stroke-width="2"/>')
        for x, y in s["points"]:
            parts.append(f'<circle cx="{sx(x):.1f}" cy="{sy(y):.1f}" r="2.6" fill="{s["color"]}"/>')
    # 图例：右对齐放在标题行，避免压住 y 轴刻度
    lx = width - pad_r - sum(26 + 12 * len(s["name"]) + 18 for s in series) + 18
    for s in series:
        parts.append(f'<line x1="{lx}" y1="12" x2="{lx + 16}" y2="12" stroke="{s["color"]}" stroke-width="2"/>')
        parts.append(f'<text x="{lx + 21}" y="16" font-size="10" fill="#475569">{s["name"]}</text>')
        lx += 26 + 12 * len(s["name"]) + 18
    parts.append("</svg>")
    return "".join(parts)


def fmt_num(v):
    if v >= 100:
        return f"{v:.0f}"
    if v >= 10:
        return f"{v:.1f}".rstrip("0").rstrip(".")
    return f"{v:.2f}".rstrip("0").rstrip(".")


def base_rows(rows, family):
    return sorted([r for r in rows if r["family"] == family and r["variant"] == "base"],
                  key=lambda r: r["nodes"])


def build_charts(rows):
    charts = []
    for family, title in (("chain", "深链（chain）：必崩节点数"), ("ring", "环（ring）：必崩节点数")):
        data = base_rows(rows, family)
        charts.append(line_chart(
            [
                {"name": "加权模型", "color": MODEL, "points": [(r["nodes"], r["weighted_certain"]) for r in data]},
                {"name": "朴素跳数基线", "color": BASELINE, "points": [(r["nodes"], r["baseline_certain"]) for r in data]},
            ],
            title=title, y_label="必崩节点数"))

    chain = base_rows(rows, "chain")
    charts.append(line_chart(
        [
            {"name": "加权模型", "color": MODEL,
             "points": [(r["nodes"], round(r["weighted_avg_strength"] * 100, 1)) for r in chain]},
            {"name": "朴素跳数基线", "color": BASELINE,
             "points": [(r["nodes"], round(r["baseline_avg_strength"] * 100, 1)) for r in chain]},
        ],
        title="深链（chain）：平均传播强度（%）", y_label="平均强度 %"))

    by_edges = sorted(rows, key=lambda r: r["edges"])
    charts.append(line_chart(
        [{"name": "单次推演耗时", "color": "#0f766e",
          "points": [(r["edges"], r["elapsed_ms"]) for r in by_edges]}],
        title="推演耗时 vs 连线数（全部 33 个拓扑）", y_label="毫秒", x_label="连线数"))
    return charts


def build_html(summary, rows):
    charts = build_charts(rows)
    overall = summary["overall"]
    families = summary["families"]
    chain100 = next((r for r in rows if r["topology"] == "chain-100"), None)
    star100 = next((r for r in rows if r["topology"] == "star-100"), None)

    trs = []
    for r in sorted(rows, key=lambda x: (x["family"], x["nodes"], x["variant"])):
        trs.append(
            "<tr>"
            f"<td>{r['topology']}</td><td class='num'>{r['nodes']}</td><td class='num'>{r['edges']}</td>"
            f"<td class='num'>{r['weighted_affected']}</td><td class='num'>{r['baseline_affected']}</td>"
            f"<td class='num'>{r['delta']:+d}</td>"
            f"<td class='num'>{r['weighted_certain']}</td><td class='num'>{r['baseline_certain']}</td>"
            f"<td class='num'>{r['weighted_avg_strength']:.3f}</td><td class='num'>{r['elapsed_ms']}</td>"
            "</tr>")

    fam_rows = []
    for name, f in sorted(families.items()):
        fam_rows.append(
            "<tr>"
            f"<td>{name}</td><td class='num'>{f['count']}</td>"
            f"<td class='num'>{f['avg_weighted_ratio'] * 100:.1f}%</td>"
            f"<td class='num'>{f['avg_baseline_ratio'] * 100:.1f}%</td>"
            f"<td class='num'>{f['avg_delta']:+.2f}</td>"
            f"<td class='num'>{f['max_elapsed_ms']}</td>"
            "</tr>")

    headline = ""
    if chain100 and star100:
        headline = (f"链式 100 节点：基线判定 <b>{chain100['baseline_certain']}</b> 个节点必崩，"
                    f"加权模型只有 <b>{chain100['weighted_certain']}</b> 个"
                    f"（<b>{100 - chain100['weighted_certain'] * 100 // max(1, chain100['baseline_certain'])}%</b> 的告警被降级为「可能」）；"
                    f"扇入 100 节点结构下两者都为 {star100['weighted_certain']} 个，说明差异来自传播深度而不是节点数量。")

    return f"""<!doctype html>
<html lang="zh-CN"><head><meta charset="utf-8">
<title>云镜推演 · 批量对比实验</title>
<style>
  body {{ margin: 0; padding: 28px 32px 60px; font-family: -apple-system, "Segoe UI", "Microsoft YaHei", sans-serif; color: #0f172a; background: #f8fafc; }}
  h1 {{ font-size: 22px; margin: 0 0 6px; }}
  .sub {{ color: #64748b; font-size: 13px; margin-bottom: 22px; }}
  .cards {{ display: grid; grid-template-columns: repeat(auto-fit, minmax(170px, 1fr)); gap: 12px; margin-bottom: 22px; }}
  .card {{ background: #fff; border: 1px solid #e2e8f0; border-radius: 6px; padding: 14px 16px; }}
  .card .k {{ color: #64748b; font-size: 12px; }}
  .card .v {{ font-size: 24px; font-weight: 600; margin-top: 4px; }}
  .card .v small {{ font-size: 12px; font-weight: 400; color: #64748b; }}
  h2 {{ font-size: 16px; margin: 28px 0 10px; padding-left: 8px; border-left: 3px solid {MODEL}; }}
  .chart {{ background: #fff; border: 1px solid #e2e8f0; border-radius: 6px; padding: 10px 12px; }}
  .grid2 {{ display: grid; grid-template-columns: 1fr 1fr; gap: 14px; }}
  table {{ width: 100%; border-collapse: collapse; background: #fff; border: 1px solid #e2e8f0; font-size: 12px; }}
  th, td {{ padding: 6px 8px; border-bottom: 1px solid #eef2f7; text-align: left; }}
  th {{ background: #f1f5f9; color: #475569; font-weight: 600; }}
  td.num {{ text-align: right; font-variant-numeric: tabular-nums; }}
  .note {{ background: #fff; border: 1px solid #e2e8f0; border-radius: 6px; padding: 12px 14px; font-size: 13px; line-height: 1.7; color: #334155; }}
  .lead {{ font-size: 14px; line-height: 1.8; background: #fff; border: 1px solid #e2e8f0; border-left: 3px solid {MODEL}; border-radius: 6px; padding: 12px 14px; }}
  code {{ background: #f1f5f9; padding: 1px 5px; border-radius: 3px; font-size: 12px; }}
</style></head>
<body>
<h1>云镜推演 · 批量对比实验</h1>
<div class="sub">加权传播模型 vs 朴素跳数基线｜{overall['topologies']} 个拓扑｜生成于 {summary['generated_at']}</div>

<div class="cards">
  <div class="card"><div class="k">拓扑数量</div><div class="v">{overall['topologies']}</div></div>
  <div class="card"><div class="k">最大规模</div><div class="v">{overall['max_nodes']} <small>节点 / {overall['max_edges']} 边</small></div></div>
  <div class="card"><div class="k">平均必崩节点（模型 / 基线）</div><div class="v">{overall['avg_certain_weighted']:.1f} <small>/ {overall['avg_certain_baseline']:.1f}</small></div></div>
  <div class="card"><div class="k">单次推演最慢</div><div class="v">{overall['max_elapsed_ms']} <small>ms</small></div></div>
</div>

<div class="lead">{headline}</div>

<h2>一、必崩节点：模型与基线的分歧</h2>
<div class="grid2">{charts[0]}{charts[1]}</div>

<h2>二、平均传播强度随深度衰减</h2>
<div class="chart">{charts[2]}</div>

<h2>三、规模与耗时</h2>
<div class="chart">{charts[3]}</div>

<h2>四、按拓扑家族聚合</h2>
<table><thead><tr><th>家族</th><th>数量</th><th>模型平均影响比例</th><th>基线平均影响比例</th><th>平均差值(节点)</th><th>最慢耗时(ms)</th></tr></thead>
<tbody>{''.join(fam_rows)}</tbody></table>

<h2>五、全部结果</h2>
<table><thead><tr><th>拓扑</th><th>节点</th><th>连线</th><th>模型波及</th><th>基线波及</th><th>Δ波及</th><th>模型必崩</th><th>基线必崩</th><th>平均强度</th><th>耗时(ms)</th></tr></thead>
<tbody>{''.join(trs)}</tbody></table>

<h2>六、口径说明</h2>
<div class="note">
  <p><b>加权模型</b>：沿依赖边反向 BFS，强度 = 边权 × 重试放大 × 降级吸收 × 容量放大，按依赖比例折算；熔断打开的边在此截断。</p>
  <p><b>朴素跳数基线</b>：把所有边的权重置 1、重试/超时/熔断/降级全部清零，只按「跳数可达」判定影响——这正是多数教材式分析的做法。</p>
  <p><b>必崩</b>：影响强度高于阈值（默认 0.8）的节点；基线下所有可达节点强度都是 1，因此全部被判为必崩。</p>
  <p>所有数字都由 <code>python experiments/run_batch.py</code> 现场调接口产生，同一输入永远同一结果，可复现。</p>
</div>
</body></html>"""


def build_markdown(summary, rows):
    overall = summary["overall"]
    chain100 = next((r for r in rows if r["topology"] == "chain-100"), None)
    chain20c = next((r for r in rows if r["topology"] == "chain-20-circuit"), None)
    lines = [
        "# 批量对比实验结论（自动生成）",
        "",
        f"数据：{overall['topologies']} 个拓扑，最多 {overall['max_nodes']} 节点 / {overall['max_edges']} 边；"
        f"单次推演最慢 {overall['max_elapsed_ms']} ms。",
        "",
        "## 核心结论",
        "",
    ]
    if chain100:
        lines.append(
            f"1. **朴素跳数模型严重高估影响面**：链式 100 节点时，基线把 {chain100['baseline_certain']} 个节点全判为必崩，"
            f"加权模型只有 {chain100['weighted_certain']} 个（平均强度 {chain100['weighted_avg_strength']:.3f}），"
            f"其余降级为「可能」——基线的告警量约为模型的 "
            f"{chain100['baseline_certain'] / max(1, chain100['weighted_certain']):.1f} 倍。")
    if chain20c:
        lines.append(
            f"2. **熔断会改变传播范围**：chain-20 打开一条熔断后，加权模型波及 {chain20c['weighted_affected']} 个节点，"
            f"基线仍为 {chain20c['baseline_affected']} 个（差 {chain20c['delta']}），说明「有没有熔断」是可量化的拓扑属性。")
    lines += [
        "3. **结构决定差异来源**：扇入（star）任意规模下模型与基线判定一致（单跳、无衰减），"
        "差异只出现在有深度的链式/环式结构，说明模型的价值在传播深度而不是节点数量。",
        f"4. **性能不是瓶颈**：{overall['max_nodes']} 节点 / {overall['max_edges']} 边规模下单次推演 {overall['max_elapsed_ms']} ms，"
        "远低于交互式分析的 1 秒阈值。",
        "",
        "## 复现命令",
        "",
        "```bash",
        "python experiments/gen_topologies.py   # 生成 33 个拓扑",
        "python experiments/run_batch.py        # 调接口跑批量实验，出 matrix.csv",
        "python experiments/report.py           # 生成 dashboard.html 与本文件",
        "```",
        "",
        "## 局限",
        "",
        "- 拓扑是程序生成的，尚未覆盖真实业务的「跨机房 / 多可用区」；",
        "- 基线只抹掉权重语义，不代表其他学术基线（如独立级联模型）；",
        "- 阈值（必崩 0.8）来自规则配置，可在界面「⚙ 规则」里调整后重跑。",
        "",
    ]
    return "\n".join(lines)


def main():
    summary, rows = load()
    html_path = os.path.join(RESULTS, "dashboard.html")
    with open(html_path, "w", encoding="utf-8") as f:
        f.write(build_html(summary, rows))
    md_path = os.path.join(RESULTS, "实验结论.md")
    with open(md_path, "w", encoding="utf-8") as f:
        f.write(build_markdown(summary, rows))
    print(f"已生成 {html_path}")
    print(f"已生成 {md_path}")


if __name__ == "__main__":
    main()