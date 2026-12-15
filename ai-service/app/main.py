"""云镜推演 · AI 辅助诊断服务

- 配了 LLM_API_KEY：走 OpenAI 兼容协议（DeepSeek / 豆包都支持）
- 没配 Key 或调用失败：自动降级为本地规则诊断，service 不会挂

升级点（v0.10）：
1. 证据绑定：prompt 里给出节点 ID / 受影响强度 / 完整传播路径，要求结论必须点名引用
2. 可追溯：响应里带 model / latencyMs / usage，降级时带 error 原因，Java 侧落库
3. 稳定性：对超时、429、5xx 做一次指数退避重试，其余错误直接降级

启动：uvicorn app.main:app --port 8010
"""
import asyncio
import logging
import os
import time
from typing import List, Optional

import httpx
from fastapi import FastAPI
from pydantic import BaseModel

LLM_API_KEY = os.getenv("LLM_API_KEY", "")
LLM_BASE_URL = os.getenv("LLM_BASE_URL", "https://api.deepseek.com").rstrip("/")
LLM_MODEL = os.getenv("LLM_MODEL", "deepseek-chat")
LLM_TIMEOUT = float(os.getenv("LLM_TIMEOUT_SECONDS", "30"))
LLM_MAX_RETRIES = int(os.getenv("LLM_MAX_RETRIES", "1"))

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
logger = logging.getLogger("cloudmirror.ai")

app = FastAPI(title="云镜推演 AI 服务", version="0.2.0")


class FaultItem(BaseModel):
    nodeId: int = 0
    nodeName: str
    faultType: str
    severity: str


class AffectedItem(BaseModel):
    nodeId: int = 0
    nodeName: str
    impactLevel: str
    strength: float = 0.0
    arrivalMs: int = 0
    distance: int = 0
    path: str = ""


class TopoNode(BaseModel):
    id: int = 0
    name: str
    kind: str


class DiagnoseReq(BaseModel):
    projectName: str = ""
    faults: List[FaultItem] = []
    affected: List[AffectedItem] = []
    topology: List[TopoNode] = []
    nodeCount: int = 0
    edgeCount: int = 0
    summary: str = ""


@app.get("/ai/health")
def health():
    return {
        "status": "ok",
        "llm": "configured" if LLM_API_KEY else "fallback",
        "model": LLM_MODEL if LLM_API_KEY else None,
    }


@app.post("/ai/diagnose")
async def diagnose(req: DiagnoseReq):
    if not LLM_API_KEY:
        return {
            "source": "fallback",
            "content": rule_based(req),
            "model": None,
            "error": "未配置 LLM_API_KEY，使用规则诊断",
        }

    started = time.time()
    try:
        content, usage = await call_llm(req)
        return {
            "source": "llm",
            "content": content,
            "model": LLM_MODEL,
            "latencyMs": int((time.time() - started) * 1000),
            "usage": usage,
        }
    except Exception as exc:  # 网络/密钥/额度问题都降级
        logger.warning("LLM 调用失败，降级为规则诊断：%s", exc)
        return {
            "source": "fallback",
            "content": rule_based(req),
            "model": None,
            "latencyMs": int((time.time() - started) * 1000),
            "error": f"{type(exc).__name__}: {exc}",
        }


async def call_llm(req: DiagnoseReq):
    """调用 OpenAI 兼容接口；对超时 / 429 / 5xx 做有限次重试。"""
    prompt = build_prompt(req)
    attempt = 0
    last_error: Optional[Exception] = None
    while attempt <= LLM_MAX_RETRIES:
        attempt += 1
        try:
            async with httpx.AsyncClient(timeout=LLM_TIMEOUT) as client:
                resp = await client.post(
                    f"{LLM_BASE_URL}/chat/completions",
                    headers={"Authorization": f"Bearer {LLM_API_KEY}"},
                    json={
                        "model": LLM_MODEL,
                        "temperature": 0.2,
                        "messages": [{"role": "user", "content": prompt}],
                    },
                )
                if resp.status_code in (429, 500, 502, 503, 504) and attempt <= LLM_MAX_RETRIES:
                    logger.info("第 %d 次调用返回 %d，退避重试", attempt, resp.status_code)
                    await asyncio.sleep(0.8 * attempt)
                    continue
                resp.raise_for_status()
                data = resp.json()
                content = data["choices"][0]["message"]["content"]
                usage = data.get("usage") or {}
                logger.info("LLM 成功：model=%s tokens=%s", LLM_MODEL, usage.get("total_tokens"))
                return content, usage
        except (httpx.TimeoutException, httpx.TransportError) as exc:
            last_error = exc
            if attempt <= LLM_MAX_RETRIES:
                logger.info("第 %d 次调用网络异常，退避重试：%s", attempt, exc)
                await asyncio.sleep(0.8 * attempt)
                continue
            raise
    raise last_error or RuntimeError("LLM 调用失败")


def build_prompt(req: DiagnoseReq) -> str:
    faults = "\n".join(
        f"- [节点 {f.nodeId}] {f.nodeName}：{f.faultType}（{f.severity}）" for f in req.faults
    ) or "- 无"
    affected = "\n".join(
        f"- [节点 {a.nodeId}] {a.nodeName}：{a.impactLevel}，传播强度 {a.strength:.2f}，"
        f"约 {a.arrivalMs} ms 后到达，路径 {a.path or a.nodeName}"
        for a in req.affected
    ) or "- 无其它节点受影响"
    topology = "、".join(f"[{n.id}]{n.name}({n.kind})" for n in req.topology)

    return f"""你是云原生故障演练专家。下面是系统已经算好的拓扑与推演结果，请基于这些证据做诊断。

【硬性要求】
1. 只能引用下面出现的节点名与路径，禁止编造不存在的节点、组件或指标。
2. 每条结论后面用括号标注证据，例如「订单服务必崩（受影响列表第 2 行，传播强度 0.82）」。
3. 如果证据不足以判断根因，就明确写「证据不足」，不要猜。
4. 输出中文，严格按 5 个段落，每段不超过 4 条：

### 1. 根因判断
### 2. 影响范围（直接 / 间接，关键路径）
### 3. 优先处置（按顺序给 2–4 条动作，每条说明为什么先做它）
### 4. 风险提示（结论依赖哪些假设，什么情况下会失效）
### 5. 复盘建议（这次演练暴露了装配上的什么问题）

【项目】{req.projectName}
【规模】节点 {req.nodeCount} 个，连线 {req.edgeCount} 条
【拓扑】{topology}

【当前故障】
{faults}

【传播推演结果】
{affected}

【推演摘要】{req.summary or "（无）"}
"""


def rule_based(req: DiagnoseReq) -> str:
    if not req.faults:
        return (
            "【根因判断】当前没有激活故障，无法做故障诊断。\n"
            "【影响范围】无。\n"
            "【处置建议】先注入一个故障再推演，或检查是否符合预期。\n"
            "【风险提示】本结论来自规则判断，不是真实探测。"
        )

    fault_lines = "、".join(f"{f.nodeName}（{f.faultType}/{f.severity}）" for f in req.faults)
    direct = [a for a in req.affected if a.impactLevel == "DIRECT"]
    indirect = [a for a in req.affected if a.impactLevel != "DIRECT"]

    impact = "无其它节点受影响"
    if req.affected:
        parts = []
        if direct:
            parts.append("直接受影响：" + "、".join(a.nodeName for a in direct))
        if indirect:
            parts.append("间接受影响：" + "、".join(a.nodeName for a in indirect))
        deepest = max(req.affected, key=lambda a: a.distance)
        parts.append(f"最长传播链：{deepest.path or deepest.nodeName}（{deepest.distance} 跳）")
        impact = "\n".join(parts)

    return f"""【根因判断】{fault_lines} 发生异常，沿「被依赖 → 依赖方」方向扩散。

【影响范围】
{impact}

【处置建议】
1. 优先检查该节点是否有显式主备冗余组：有则切备，通常恢复最快。
2. 无冗余时先尝试重启（仅适用于宕机/服务不可用类故障）。
3. 若故障持续扩散且隔离不会切断全部用户入口，可先隔离止损。

【风险提示】以上结论来自规则推演模型（非真实探测），执行前请结合监控复核。"""