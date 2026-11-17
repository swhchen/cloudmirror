# -*- coding: utf-8 -*-
"""底纹 v2：更克制的弧线与点阵；调整巨型页码位置。"""
from PIL import Image, ImageDraw
from pptx import Presentation
from pptx.util import Cm, Pt

PPT = r"C:\Users\swhc6\Desktop\华为杯\云镜推演-答辩PPT-增强版.pptx"
BG = r"C:\Users\swhc6\Desktop\AI编程专属文件\云镜推演\docs\render\bg-light.png"
W, H = 1920, 1080

img = Image.new("RGB", (W, H), "#F9F5ED")
px = img.load()
for y in range(H):
    t = y / H
    px_row = (int(251 - 6 * t), int(248 - 7 * t), int(240 - 10 * t))
    for x in range(W):
        px[x, y] = px_row

overlay = Image.new("RGBA", (W, H), (0, 0, 0, 0))
d = ImageDraw.Draw(overlay)

# 点阵（更淡）
for y in range(0, H, 40):
    for x in range(0, W, 40):
        d.ellipse([x - 1, y - 1, x + 1, y + 1], fill=(120, 110, 95, 12))

# 右上角局部弧线，只占右上角
cx, cy = 1880, -60
for r in (200, 280, 360, 440):
    d.arc([cx - r, cy - r, cx + r, cy + r], start=110, end=250, fill=(15, 107, 102, 16), width=2)

# 左下角极淡网格
for i in range(8):
    y = H - 30 - i * 24
    d.line([(0, y), (220 + i * 14, y)], fill=(15, 107, 102, 8), width=1)
for i in range(6):
    x = 30 + i * 24
    d.line([(x, H), (x, H - 150 - i * 8)], fill=(15, 107, 102, 7), width=1)

img = Image.alpha_composite(img.convert("RGBA"), overlay).convert("RGB")
img.save(BG, "PNG")

prs = Presentation(PPT)
WIDTH, HEIGHT = prs.slide_width, prs.slide_height

for idx, slide in enumerate(prs.slides):
    if idx in (0, 15):
        continue
    spTree = slide.shapes._spTree
    # 删旧背景图（整页铺满的图片）
    for sh in list(slide.shapes):
        if sh.shape_type == 13 and sh.left == 0 and sh.top == 0 and sh.width >= WIDTH - 10:
            spTree.remove(sh._element)
    # 插新背景
    pic = slide.shapes.add_picture(BG, 0, 0, width=WIDTH, height=HEIGHT)
    spTree.remove(pic._element)
    spTree.insert(2, pic._element)

    # 调整巨型页码：更靠内、更小
    for sh in slide.shapes:
        if sh.has_text_frame and sh.text_frame.text.strip().isdigit() and len(sh.text_frame.text.strip()) == 2:
            try:
                size = sh.text_frame.paragraphs[0].runs[0].font.size
            except Exception:
                continue
            if size and size >= Pt(100):
                sh.left, sh.top = Cm(21.6), Cm(12.8)
                sh.width, sh.height = Cm(9.4), Cm(5.0)
                for p in sh.text_frame.paragraphs:
                    for r in p.runs:
                        r.font.size = Pt(132)

prs.save(PPT)
print("done")
