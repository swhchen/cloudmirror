# -*- coding: utf-8 -*-
"""在 GPT 版基础上修版式、加页脚与备注。"""
import copy
from pptx import Presentation
from pptx.util import Cm, Pt
from pptx.dml.color import RGBColor
from pptx.enum.text import PP_ALIGN, MSO_ANCHOR

SRC = r"C:\Users\swhc6\Downloads\云镜推演_挑战杯大挑答辩PPT_政策动画版.pptx"
DST = r"C:\Users\swhc6\Desktop\华为杯\云镜推演-答辩PPT-增强版.pptx"

prs = Presentation(SRC)
SLIDES = list(prs.slides)


def texts(shape):
    return shape.text_frame.text.strip() if shape.has_text_frame else ""


def is_pic(shape):
    return shape.shape_type == 13


# ---------- 1. 截图统一边框 + 图注 ----------
for idx, slide in enumerate(SLIDES):
    pics = [s for s in slide.shapes if is_pic(s)]
    if not pics:
        continue
    if idx == 13:  # 第 14 页两张图
        for i, pic in enumerate(sorted(pics, key=lambda s: s.left)):
            w = Cm(14.0)
            h = int(w * pic.image.size[1] / pic.image.size[0])
            pic.width, pic.height = w, h
            pic.left = Cm(1.8) if i == 0 else Cm(17.4)
            pic.top = Cm(8.0)
        for sh in slide.shapes:
            t = texts(sh)
            if t.startswith("传播推演结果"):
                sh.left, sh.width, sh.top = Cm(1.8), Cm(14.0), Cm(14.9)
            elif t.startswith("校验与问题定位"):
                sh.left, sh.width, sh.top = Cm(17.4), Cm(14.0), Cm(14.9)
        continue

    main = max(pics, key=lambda s: s.width)
    ratio = main.image.size[1] / main.image.size[0]
    w = Cm(15.4)
    h = int(w * ratio)
    if h > Cm(7.9):
        h = Cm(7.9)
        w = int(h / ratio)
    main.width, main.height = w, h
    main.left, main.top = Cm(1.5), Cm(4.9)

    for sh in slide.shapes:
        t = texts(sh)
        if t.startswith("真实界面") or t.startswith("测试工程") or t.startswith("传播推演结果"):
            sh.left, sh.width = main.left, main.width
            sh.top = main.top + main.height + Cm(0.15)

# ---------- 2. 第 2 页：去掉多余短线，号码放进色块 ----------
s2 = SLIDES[1]
for sh in list(s2.shapes):
    if sh.name in ("Connector 11", "Connector 16"):
        sh._element.getparent().remove(sh._element)

for name, num in (("Rounded Rectangle 7", "01"), ("Rounded Rectangle 12", "02"), ("Rounded Rectangle 17", "03")):
    for sh in s2.shapes:
        if sh.name == name:
            sh.text_frame.text = num
            p = sh.text_frame.paragraphs[0]
            p.alignment = PP_ALIGN.CENTER
            sh.text_frame.vertical_anchor = MSO_ANCHOR.MIDDLE
            for r in p.runs:
                r.font.size = Pt(14)
                r.font.bold = True
                r.font.color.rgb = RGBColor(0xFF, 0xFF, 0xFF)

# ---------- 3. 第 9 页：底部三组数字对齐 ----------
s9 = SLIDES[8]
for sh in s9.shapes:
    if sh.name == "TextBox 30":
        sh.left, sh.width, sh.top = Cm(3.1), Cm(3.2), Cm(14.3)
    elif sh.name == "TextBox 32":
        sh.left, sh.width, sh.top = Cm(13.0), Cm(3.2), Cm(14.3)
    elif sh.name == "TextBox 34":
        sh.left, sh.width, sh.top = Cm(22.9), Cm(3.2), Cm(14.3)

# ---------- 4. 页脚（2–15 页） ----------
for idx, slide in enumerate(SLIDES):
    if idx in (0, 15):
        continue
    tb = slide.shapes.add_textbox(Cm(1.5), Cm(18.35), Cm(10.0), Cm(0.5))
    p = tb.text_frame.paragraphs[0]
    r = p.add_run()
    r.text = "云镜推演 · 挑战杯校赛"
    r.font.size = Pt(8)
    r.font.color.rgb = RGBColor(0x99, 0x99, 0x99)

# ---------- 5. 备注 ----------
NOTES = [
    "开场：把故障关进演练环境，把恢复变成可验证的决策。停 1 秒。",
    "一句话讲清三件事：装配预检、故障推演、恢复决策；再补边界。",
    "政策只讲对应关系：数字中国、关基条例、人工智能+；不要逐字念原文。",
    "三个痛点用 15.4% 这个真实数字落地：一个数据库故障波及 4 个节点。",
    "产品方案：26 节点测试工程、48 条连线、100 分可运行。",
    "核心能力一：12 条规则覆盖端口、资源、依赖、可用性；1.6ms 校验 500 节点。",
    "核心能力二：端口级传播 + 容量感知 + 依赖冗余；强度 0.6 分必崩/可能。",
    "场景验证：MySQL 主故障波及 4 个节点，Ingress 0.2 判可能，网关 1.0 判必崩。",
    "核心能力三：五维评分 79.08 / 77.83 / 58.43；隔离业务分×0.6，故不适用。",
    "核心能力四：备用接管 4.8/4.0，超 20%，被拖垮；级联最多 6 轮。",
    "可信与复现：判定不依赖大模型；AI 只解释；68 测试 + 23 步 E2E。",
    "架构：四层解耦，AI 独立部署；Docker 未实测要如实说。",
    "差异化：不替代监控/编排/注入，补事前推演与决策。",
    "演示路径：90 秒六步；先点适应，再按校验→注入→推演→恢复→级联→历史。",
    "应用场景：教学实验、团队训练、变更评估；当前仍是演练与辅助决策。",
    "收尾：四步规划；最后一句「让每一次故障，都先在沙盘里被看见」，停两秒。",
]
for i, slide in enumerate(SLIDES):
    if i < len(NOTES):
        slide.notes_slide.notes_text_frame.text = NOTES[i]

prs.save(DST)
print("saved", DST)
