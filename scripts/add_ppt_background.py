# -*- coding: utf-8 -*-
"""给增强版 PPT 加统一底纹、章节色块、巨型页码水印。"""
import os
from PIL import Image, ImageDraw
from pptx import Presentation
from pptx.util import Cm, Pt
from pptx.dml.color import RGBColor
from pptx.enum.text import PP_ALIGN

PPT = r"C:\Users\swhc6\Desktop\华为杯\云镜推演-答辩PPT-增强版.pptx"
BG = r"C:\Users\swhc6\Desktop\AI编程专属文件\云镜推演\docs\render\bg-light.png"

W, H = 1920, 1080

# ---------- 1. 生成底纹 ----------
img = Image.new("RGB", (W, H), "#F8F4EC")
px = img.load()
# 竖向柔和渐变
for y in range(H):
    t = y / H
    r = int(250 - 8 * t)
    g = int(247 - 9 * t)
    b = int(238 - 12 * t)
    for x in range(W):
        px[x, y] = (r, g, b)

overlay = Image.new("RGBA", (W, H), (0, 0, 0, 0))
d = ImageDraw.Draw(overlay)

# 点阵
for y in range(0, H, 36):
    for x in range(0, W, 36):
        d.ellipse([x - 1, y - 1, x + 1, y + 1], fill=(120, 110, 95, 18))

# 右上同心弧
cx, cy = 1760, 90
for r in (260, 340, 420, 500, 580):
    d.arc([cx - r, cy - r, cx + r, cy + r], start=100, end=260, fill=(15, 107, 102, 26), width=2)

# 左下细网格
for i in range(10):
    y = H - 40 - i * 26
    d.line([(0, y), (330 + i * 18, y)], fill=(15, 107, 102, 12), width=1)
for i in range(8):
    x = 40 + i * 26
    d.line([(x, H), (x, H - 200 - i * 10)], fill=(15, 107, 102, 10), width=1)

img = Image.alpha_composite(img.convert("RGBA"), overlay).convert("RGB")
img.save(BG, "PNG")
print("bg saved", BG)

# ---------- 2. 插入 PPT ----------
prs = Presentation(PPT)
SLIDES = list(prs.slides)

TEAL = RGBColor(0x0F, 0x6B, 0x66)
GHOST = RGBColor(0xEC, 0xE4, 0xD4)

for idx, slide in enumerate(SLIDES):
    if idx in (0, 15):
        continue

    # 背景图放最底层
    pic = slide.shapes.add_picture(BG, 0, 0, width=prs.slide_width, height=prs.slide_height)
    spTree = slide.shapes._spTree
    spTree.remove(pic._element)
    spTree.insert(2, pic._element)

    # 巨型页码水印
    num = "%02d" % (idx + 1)
    tb = slide.shapes.add_textbox(Cm(23.2), Cm(13.4), Cm(9.6), Cm(5.4))
    tf = tb.text_frame
    tf.word_wrap = False
    p = tf.paragraphs[0]
    p.alignment = PP_ALIGN.RIGHT
    r = p.add_run()
    r.text = num
    r.font.size = Pt(150)
    r.font.bold = True
    r.font.color.rgb = GHOST
    r.font.name = "Arial"
    # 压到内容之下（背景之上）
    spTree.remove(tb._element)
    spTree.insert(3, tb._element)

    # 章节色块（左上角）
    bar = slide.shapes.add_shape(1, Cm(1.15), Cm(0.62), Cm(0.16), Cm(0.55))
    bar.fill.solid()
    bar.fill.fore_color.rgb = TEAL
    bar.line.fill.background()
    spTree.remove(bar._element)
    spTree.insert(3, bar._element)

    # 顶部横线改青色
    for sh in slide.shapes:
        try:
            if sh.shape_type == 9 and sh.width > Cm(25) and sh.top < Cm(4):
                sh.line.color.rgb = RGBColor(0xC9, 0xBF, 0xAA)
                sh.line.width = Pt(0.75)
        except Exception:
            pass

prs.save(PPT)
print("saved", PPT)
