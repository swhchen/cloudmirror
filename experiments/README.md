# 批量对比实验

用来自动跑「加权传播模型 vs 朴素跳数基线」的对比实验，产物可直接进论文和答辩 PPT。

## 三步复现

```bash
python experiments/gen_topologies.py   # 1. 生成 33 个拓扑到 dataset/
python experiments/run_batch.py        # 2. 调 /api/experiments/propagate，写 results/matrix.csv
python experiments/report.py           # 3. 生成 results/dashboard.html 与 results/实验结论.md
```

前置条件：后端在 `http://127.0.0.1:8080`（可传参换地址），无需 MySQL——接口是纯计算。

## 数据集

| 家族 | 结构 | 规模 | 用途 |
| --- | --- | --- | --- |
| chain | 网关 → 一串服务 → 中间件 | 5/10/20/50/100/200 | 深链传播，最能体现实力衰减 |
| star | 多个服务 → 一个数据库 | 5/10/20/50/100/200 | 扇入单跳，作为「无深度」对照 |
| ring | 首尾相连的环 | 5/10/20/50/100 | 环路冗余 |
| layered | 网关 → 服务层 → 中间件层（全交叉） | 5/10/20/50/100 | 边数爆炸，验证性能 |

另有 3 类变体（20 节点）：

- `retry`：每条边重试 5 次、超时 2 s —— 重试放大；
- `degradable`：边可降级吸收 —— 强度被吃掉；
- `circuit`：链上一条边熔断打开 —— 传播被截断，基线仍继续传，产生负 delta。

## 结果怎么读

- `weighted_affected`：加权模型波及节点数；
- `baseline_affected`：朴素基线波及节点数（全部可达）；
- `delta`：两者之差，负数代表基线高估；
- `weighted_certain` / `baseline_certain`：**判为「必崩」的节点数**，这是最有说服力的一列——链式 100 节点时基线 99、模型 4。

## 口径

- 所有边反向传播（被依赖方故障 → 依赖方受影响），与产品里「故障沿调用链反推」一致；
- 基线 = 抹掉权重/重试/超时/熔断/降级，只按跳数判定；
- 同一输入永远同一结果，没有随机数，可直接写进论文附录。