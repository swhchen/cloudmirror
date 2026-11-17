# -*- coding: utf-8 -*-
"""生成《云镜推演 · 软件说明（作用 · 算法 · 赛事）》Word 文档。"""
from docx import Document
from docx.shared import Pt, Cm, RGBColor
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.oxml.ns import qn
from docx.oxml import OxmlElement

OUT = r"C:\Users\swhc6\Desktop\华为杯\云镜推演-软件说明（作用·算法·赛事）.docx"

doc = Document()
sec = doc.sections[0]
sec.page_width, sec.page_height = Cm(21), Cm(29.7)
sec.left_margin = sec.right_margin = Cm(2.3)
sec.top_margin = sec.bottom_margin = Cm(2.1)

normal = doc.styles["Normal"]
normal.font.name = "Times New Roman"
normal._element.rPr.rFonts.set(qn("w:eastAsia"), "宋体")
normal.font.size = Pt(11)
normal.paragraph_format.line_spacing = 1.5
normal.paragraph_format.space_after = Pt(4)


def set_font(run, size=11, bold=False, color=None, east="宋体"):
    run.font.name = "Times New Roman"
    run._element.get_or_add_rPr().rFonts.set(qn("w:eastAsia"), east)
    run.font.size = Pt(size)
    run.bold = bold
    if color:
        run.font.color.rgb = RGBColor(*color)


def H(text, level=1):
    sizes = {0: 22, 1: 16, 2: 13, 3: 11.5}
    p = doc.add_paragraph()
    p.paragraph_format.space_before = Pt(14 if level <= 1 else 9)
    p.paragraph_format.space_after = Pt(5)
    if level == 0:
        p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    r = p.add_run(text)
    set_font(r, sizes.get(level, 11.5), True, (0x1F, 0x3A, 0x5F) if level else (0x0B, 0x12, 0x20), "黑体")


def P(text, indent=True, size=11, bold=False, color=None):
    p = doc.add_paragraph()
    p.paragraph_format.first_line_indent = Pt(size * 2) if indent else None
    r = p.add_run(text)
    set_font(r, size, bold, color)


def B(text):
    p = doc.add_paragraph(style="List Bullet")
    p.paragraph_format.line_spacing = 1.4
    r = p.add_run(text)
    set_font(r, 10.5)


def CODE(text):
    p = doc.add_paragraph()
    p.paragraph_format.left_indent = Cm(0.6)
    p.paragraph_format.space_before = Pt(4)
    p.paragraph_format.space_after = Pt(4)
    p.paragraph_format.line_spacing = 1.15
    r = p.add_run(text)
    r.font.name = "Consolas"
    r._element.get_or_add_rPr().rFonts.set(qn("w:eastAsia"), "宋体")
    r.font.size = Pt(9.5)
    r.font.color.rgb = RGBColor(0x1E, 0x29, 0x3B)


def shade(cell, hex_color):
    tcPr = cell._tc.get_or_add_tcPr()
    shd = OxmlElement("w:shd")
    shd.set(qn("w:val"), "clear")
    shd.set(qn("w:fill"), hex_color)
    tcPr.append(shd)


def T(headers, rows, widths=None, size=9.5):
    t = doc.add_table(rows=1, cols=len(headers))
    t.style = "Table Grid"
    t.alignment = WD_TABLE_ALIGNMENT.CENTER
    hdr = t.rows[0].cells
    for i, x in enumerate(headers):
        hdr[i].text = ""
        p = hdr[i].paragraphs[0]
        p.alignment = WD_ALIGN_PARAGRAPH.CENTER
        r = p.add_run(x)
        set_font(r, size + 0.5, True)
        shade(hdr[i], "E8EEF6")
    for row in rows:
        cells = t.add_row().cells
        for i, x in enumerate(row):
            cells[i].text = ""
            r = cells[i].paragraphs[0].add_run(str(x))
            set_font(r, size)
    if widths:
        total = sum(widths)
        scale = min(1.0, 16.0 / total) if total else 1.0
        for row in t.rows:
            for i, w in enumerate(widths):
                row.cells[i].width = Cm(w * scale)
    doc.add_paragraph().paragraph_format.space_after = Pt(2)


# ---------------- 封面 ----------------
doc.add_paragraph().paragraph_format.space_after = Pt(60)
H("云镜推演", 0)
H("软件说明：作用 · 算法 · 赛事", 0)
p = doc.add_paragraph()
p.alignment = WD_ALIGN_PARAGRAPH.CENTER
r = p.add_run("面向云原生系统的故障传播分析与恢复决策平台")
set_font(r, 12, False, (0x33, 0x41, 0x55))
p = doc.add_paragraph()
p.alignment = WD_ALIGN_PARAGRAPH.CENTER
r = p.add_run("版本 v0.9.1 · 2026 年 11 月 · 云启先锋小队")
set_font(r, 10, False, (0x55, 0x65, 0x77))
doc.add_page_break()

# ---------------- 一 ----------------
H("一、软件是什么、做什么", 1)
H("1.1 一句话定位", 2)
P("云镜推演是面向云原生系统的“装配—推演—决策”沙盘：在无限画布上把一套云系统搭出来（节点、端口、部署关系、调用依赖、冗余关系），先判断这套装配能不能运行，再在注入故障后推演影响范围与传播路径，最后比较多种恢复方案并给出可解释的理由。")

H("1.2 解决什么问题", 2)
P("现有工具各管一段：Kubernetes 负责编排自愈，Prometheus 负责监控告警，Chaos Mesh 负责故障注入，链路追踪负责事后定位。它们回答“现在是什么状态”，但很少回答三个更靠前的问题：")
B("第一，这套系统现在就存在端口冲突、资源超配、入口缺失吗？")
B("第二，某个节点故障会波及谁、多严重、多久到？")
B("第三，先救谁最划算、救完会不会引发二次故障？")
P("云镜推演把这三件事串成一条可复现的证据链。")

H("1.3 三个核心能力", 2)
T(["能力", "输入", "输出"], [
    ["装配预检", "节点、端口、资源、部署/依赖关系", "可运行/不可运行、0–100 分、问题清单与修复建议"],
    ["故障推演", "拓扑 + 注入的故障", "受影响节点、传播路径、必崩/可能、到达时间"],
    ["恢复决策", "故障 + 冗余组", "三策略评分、多动作序列、级联风险、推荐理由"],
], widths=[3.0, 6.6, 6.6])

H("1.4 使用场景与边界", 2)
T(["项", "内容"], [
    ["场景一", "高校云原生课程中的故障传播与恢复实验（可控拓扑、过程可重复）"],
    ["场景二", "企业变更前的影响评估（先推演，再上线）"],
    ["场景三", "运维团队围绕历史故障做复盘训练"],
    ["边界", "不接入生产监控、不执行真实故障注入；恢复时间/成本/风险为模型估算值"],
], widths=[2.6, 13.4])
P("需要说明：本作品是演练与辅助决策工具，不替代 Kubernetes、监控平台或混沌工程工具，也不代表任何合规责任。")

# ---------------- 二 ----------------
doc.add_page_break()
H("二、算法说明", 1)
P("算法分四层：校验规则、故障传播、恢复决策、增强分析。基础算法（BFS、割点、加权评分）为成熟方法，创新集中在建模粒度、组合方式与决策表达上。")

H("2.1 校验规则引擎（R01–R12）", 2)
P("规则引擎在判定前先做一次上下文预计算：端口占用表、宿主资源汇总、可达性索引，12 条规则复用这些索引，避免重复遍历。")
T(["类别", "规则", "判定要点"], [
    ["端口", "R01 端口冲突", "同节点 (协议, 端口) 重复；同宿主 public 宿主端口重复"],
    ["端口", "R02 端口越界", "端口号不在 1–65535"],
    ["端口", "R03 端口映射冲突", "port_map 目标非宿主机，或宿主端口冲突"],
    ["资源", "R04 CPU 超配", "宿主上 cpuRequest 之和 > cpuCores"],
    ["资源", "R05 内存超配", "memRequest 之和 > memTotalMb"],
    ["资源", "R06 磁盘超配", "diskGb 之和 > 宿主磁盘"],
    ["依赖", "R07 依赖缺失", "接口级依赖缺端口；服务沿依赖链到不了中间件/对象存储"],
    ["依赖", "R08 网络不可达", "跨宿主调用无网络路径（外部系统、未部署节点除外）"],
    ["依赖", "R09 循环依赖", "depends_on 存在环"],
    ["可用性", "R10 入口不可达", "无入口时警告；有入口但服务不可达时报错"],
    ["可用性", "R11 孤儿节点", "节点没有连任何线"],
    ["可用性", "R12 主备不完整", "缺主/缺备/端口不一致/备用不可用"],
], widths=[2.0, 3.6, 10.4])
P("评分规则：从 100 分起扣，每个错误扣 30、警告扣 10、提示扣 2，最低 0 分；存在任一错误即判“不可运行”。空工程不判满分，而是提示先完成装配。")

H("2.2 故障传播：多源反向 BFS", 2)
P("拓扑抽象为有向图 G=(V,E)，边方向为“调用方 → 被调用方”，故障沿依赖的反方向扩散。所有故障源同时入队，首次访问即最短距离，已访问集合保证环路安全。复杂度 O(V+E)。")
CODE("""dependents[B] = { A | A 依赖 B }
queue = 所有故障节点（距离 0）
while queue:
    cur = queue.pop()
    for e in dependents[cur]:
        up = e.source
        if 已访问: continue
        distance[up] = distance[cur] + 1
        parentEdge[up] = e
        queue.push(up)""")
P("父边回溯得到完整路径，每一跳记录节点、边、两端端口，因此路径可精确到接口，例如“MySQL-主 → 订单服务(3306→8081) → Ingress(8081→8080)”。")

H("2.3 容量感知", 2)
P("同样的依赖边，宿主负载 20% 与 95% 的后果不同。用宿主 CPU 利用率放大传播强度：")
CODE("""u = min(1, Σ cpuRequest(子节点) / cpuCores(宿主))
放大系数 = 1 + 0.5 × u        // 最高 1.5 倍""")

H("2.4 依赖冗余度（小创新）", 2)
P("传统做法中，服务只要有一个下游受影响就可能判“必崩”。真实系统里服务通常有多个下游，挂一个未必致命。")
CODE("""冗余度 r = 受影响下游依赖数 / 总下游依赖数
传播强度 = 路径强度 × r
强度 ≥ 0.6 → 必崩；否则 → 可能受影响""")
P("例：订单服务依赖 MySQL 与 Redis；MySQL 故障时 r=0.5，强度由 1.0 降为 0.5，影响级别由“必崩”降为“可能”；两个下游都挂时 r=1.0，仍判必崩。")

H("2.5 时间窗传播", 2)
P("边上记录延迟 latency_ms，BFS 时同步累加到达时间，接口支持 windowSeconds 参数，只保留 T 秒内会波及的节点，用于回答“故障后 1 秒内影响谁”。未设置延迟的边按 0 毫秒计。")

H("2.6 恢复五维评分", 2)
P("对服务重启、备用切换、故障隔离三种策略，在五个维度上打分后加权：")
CODE("""Score = 100 × (0.25×时间分 + 0.20×影响分 + 0.15×成本分 + 0.20×风险分 + 0.20×业务恢复分)
时间分 = max(0, 1 − 预计耗时 / 600 秒)
影响分 = 1 − 恢复后仍不可用节点数 / 总节点数
成本分 / 风险分按等级折算（LOW 1.0 / MEDIUM 0.6 / HIGH 0.3）
业务恢复分 = 恢复后仍可达业务入口数 / 总入口数""")
P("隔离策略只止损、不恢复业务，因此业务恢复分乘以 0.6，避免它靠“耗时最短”永远排第一。实测结果：备用切换 79.08、服务重启 77.83、隔离 58.43（不适用）。")

H("2.7 关键单点：Tarjan 割点", 2)
P("在依赖图上求割点：删除某节点会使连通分量增加，说明它是结构性单点。复杂度 O(V+E)，输出节点、被切断的分量数与相关依赖边，用于回答“先保护谁”。")

H("2.8 隔离切口：贪心覆盖", 2)
P("在故障源上游做贪心：每轮选择能覆盖最多受影响入口的节点加入切口，最多 3 个，输出切口集合、被截断路径数、仍可达入口数。属于启发式，不保证全局最小点割，但对演示规模足够快且可解释。")

H("2.9 多动作恢复序列", 2)
P("真实恢复往往是“先切备、再重启原主、最后扩容”这样的序列。RecoveryPlanner 在可用动作上贪心组合：每轮选“单位时间收益最大”的动作，检查动作之间的前置条件（例如不能先重启再切备），直到所有受影响入口恢复或没有可用动作，输出动作顺序、累计耗时与收益。")

H("2.10 级联失效", 2)
P("主节点故障后，备用节点接管它的负载；如果备用没有余量，接管后就会过载，于是它也挂。")
CODE("""容量 = cpuCores（宿主机）或 cpuRequest（其它节点）
基线负载 = 0.6 × 容量
故障负载转移给优先级最高的可用备用
接管后负载 > 容量 → 过载，进入下一轮（最多 6 轮）""")
P("实测：MySQL-备接管后负载 4.8 / 4.0，超出 20%，被判定拖垮。这说明“主备同规格”并不安全，备用至少需要约 1.7 倍容量。")

H("2.11 AI 辅助诊断：三层降级", 2)
T(["层级", "触发条件", "输出"], [
    ["大模型", "AI 服务可用且配置密钥", "自然语言诊断与处置建议"],
    ["AI 服务规则", "服务在线但无密钥或模型超时", "基于结构化结果的模板化建议"],
    ["后端本地规则", "AI 服务不可达", "后端拼装的摘要与建议"],
], widths=[3.2, 7.0, 6.6])
P("AI 只接收结构化结果、只做解释，不参与判定；因此即使模型输出不稳定，系统结论仍然确定、可复现，断网也能给出结论。")

# ---------------- 三 ----------------
doc.add_page_break()
H("三、代码与工程规模", 1)
T(["项", "内容"], [
    ["前端", "Vue 3 + Vite，自绘 SVG 无限画布（不依赖 Vue Flow / AntV G6）"],
    ["后端", "Spring Boot 3.3.5 + MyBatis-Plus + Java 17，不用 Lombok"],
    ["数据库", "MySQL 8，本地可切 H2（免安装演示）"],
    ["AI 服务", "Python 3.11 + FastAPI，OpenAI 兼容接口，三层降级"],
    ["部署", "Docker Compose（mysql / ai / backend / frontend），本机未实测"],
    ["数据模型", "17 张表、16 个实体：装配、故障、校验快照、推演快照、恢复快照、冗余组"],
    ["接口规模", "13 个控制器、32 个接口，统一 {code,message,data} 与 traceId"],
    ["节点/连线", "11 类节点、5 类连线（部署于、网络可达、调用依赖、主备复制、端口映射）"],
    ["测试", "后端 68 个测试全绿；UI 端到端 23 步全过"],
    ["性能", "500 节点 / 1000 边，全量 12 条规则校验约 1.6 ms"],
    ["版本", "v0.9.1，代码托管于 GitHub：swhchen/cloudmirror"],
], widths=[3.0, 13.0])

H("3.1 确定性说明", 2)
P("系统不引入随机数，AI 不参与判定，同一份拓扑与同一组故障输入，在任何机器上运行多次都得到完全一致的结果；校验、推演、恢复结果全部落库并带 traceId，支持历史回看与审计。")

# ---------------- 四 ----------------
H("四、赛事信息", 1)
T(["项", "内容"], [
    ["赛事", "“挑战杯”全国大学生课外学术科技作品竞赛（俗称“大挑”）——目前为校赛阶段"],
    ["类别", "科技发明制作 B 类（信息技术）"],
    ["学校", "聊城大学"],
    ["学院", "人工智能与计算机学院"],
    ["团队", "云启先锋小队（孙靖茹、宋文豪、张凯）"],
    ["指导教师", "李寰、陈琳"],
    ["作品名称", "云镜推演——面向云原生系统的故障传播分析与恢复决策平台"],
    ["当前阶段", "实验室阶段：软件可运行、材料已备（申报书、算法详解、答辩稿、PPT）"],
], widths=[3.0, 13.0])

H("4.1 现状与下一步", 2)
P("当前已完成主要功能与测试，形成可运行的软件原型；尚未接入真实生产监控，恢复时间、成本、风险为模型估算值。下一步计划：")
B("接入 Prometheus 指标，用真实数据校准传播强度；")
B("支持 Kubernetes YAML 导入，从真实集群反向生成拓扑；")
B("引入 Pareto 前沿做多目标恢复比较；")
B("补充演练报告导出，并开展更大规模拓扑的性能与准确性验证。")

# ---------------- 五 ----------------
doc.add_page_break()
H("五、附：作品简介（可直接填表）", 1)
H("5.1 三百字版", 2)
P("云镜推演是一套面向云原生系统的故障传播分析与恢复决策平台。用户在无限画布上装配节点、端口与依赖关系，系统先用 12 条规则判断这套系统能否运行，再通过多源反向 BFS、容量感知与依赖冗余度推演故障影响范围与传播路径，最后对服务重启、备用切换、故障隔离三种恢复方案做五维加权评分，并结合多动作序列与级联失效给出推荐。平台所有判定均为确定性计算，AI 仅做解释，结果落库可回看、可复现。作品可用于云原生课程实验、变更前评估与故障复盘训练，已形成可运行原型，后端 68 个测试与 23 步界面端到端测试全部通过。")

H("5.2 五百字版", 2)
P("云镜推演——面向云原生系统的故障传播分析与恢复决策平台，面向“这套系统能不能跑、故障会波及谁、先救谁最划算”三个问题，把装配、校验、推演与决策串成一条可复现的证据链。")
P("平台提供 11 类节点、5 类连线与端口级建模，支持部署、网络、调用、复制、端口映射五类关系；12 条校验规则覆盖端口冲突、资源超配、依赖缺失、网络不可达、入口不可达、循环依赖与主备不完整，输出可运行性、0–100 分与逐条修复建议。故障推演采用多源反向 BFS，并叠加容量感知、依赖冗余度与时间窗，输出受影响节点、传播路径、必崩/可能分级与到达时间；恢复决策对重启、切备、隔离三策略做五维加权评分，引入隔离折扣、多动作恢复序列与级联失效分析，回答“先救谁、救完会不会更糟”。")
P("系统全部结论由确定性算法给出，AI 仅负责解释且支持三层降级，同一输入结果完全一致；校验、推演、恢复均落库并带 traceId，支持历史回看。作品已形成可运行原型，后端 68 个测试与 23 步界面端到端测试全部通过，可用于云原生课程实验、变更前影响评估与故障复盘训练，后续将接入真实监控指标与 Kubernetes 拓扑导入。")

doc.save(OUT)
print("saved", OUT)
