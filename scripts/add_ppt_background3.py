# -*- coding: utf-8 -*-
"""背景 v3：可见的云网络线条 + 柔和光晕 + 点阵。"""
import math, random
from PIL import Image, ImageDraw, ImageFilter
from pptx import Presentation

PPT = r"C:\Users\swhc6\Desktop\华为杯\云镜推演-答辩PPT-增强版.pptx"
BG = r"C:\Users\swhc6\Desktop\AI编程专属文件\云镜推演\docs\render\bg-light-v3.png"
W, H = 1920, 1080
random.seed(7)

# 底色渐变
img = Image.new("RGB", (W, H), "#FBF7EE")
px = img.load()
for y in range(H):
    t = y / H
    row = (int(252 - 10 * t), int(248 - 12 * t), int(239 - 18 * t))
    for x in range(W):
        px[x, y] = row

overlay = Image.new("RGBA", (W, H), (0, 0, 0, 0))
d = ImageDraw.Draw(overlay)

# 右上青色光晕
glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
gd = ImageDraw.Draw(glow)
gd.ellipse([W - 700, -420, W + 260, 460], fill=(15, 107, 102, 26))
gd.ellipse([-320, H - 520, 520, H + 220], fill=(192, 112, 58, 14))
glow = glow.filter(ImageFilter.GaussianBlur(120))
overlay = Image.alpha_composite(overlay, glow)
d = ImageDraw.Draw(overlay)

# 点阵
for y in range(0, H, 36):
    for x in range(0, W, 36):
        d.ellipse([x - 1, y - 1, x + 1, y + 1], fill=(110, 100, 85, 24))

# 云网络：右侧与左下两组曲线 + 节点
def curve(p0, p1, p2, color, width=2, steps=60):
    pts = []
    for i in range(steps + 1):
        t = i / steps
        x = (1 - t) ** 2 * p0[0] + 2 * (1 - t) * t * p1[0] + t * t * p2[0]
        y = (1 - t) ** 2 * p0[1] + 2 * (1 - t) * t * p1[1] + t * t * p2[1]
        pts.append((x, y))
    d.line(pts, fill=color, width=width)

TEAL = (15, 107, 102, 46)
NODE = (15, 107, 102, 90)

# 右侧网络
anchors = [(W - 520, 120), (W - 300, 260), (W - 120, 90), (W - 380, 460), (W - 160, 520), (W - 620, 320)]
for i in range(len(anchors)):
    for j in range(i + 1, len(anchors)):
        if random.random() < 0.55:
            a, b = anchors[i], anchors[j]
            mid = ((a[0] + b[0]) / 2 + random.randint(-60, 60), (a[1] + b[1]) / 2 + random.randint(-40, 40))
            curve(a, mid, b, TEAL, 2)
for x, y in anchors:
    d.ellipse([x - 4, y - 4, x + 4, y + 4], fill=NODE)
    d.ellipse([x - 9, y - 9, x + 9, y + 9], outline=(15, 107, 102, 40), width=1)

# 左下网络（更淡）
anchors2 = [(90, H - 260), (230, H - 120), (70, H - 60), (320, H - 250)]
for i in range(len(anchors2)):
    for j in range(i + 1, len(anchors2)):
        if random.random() < 0.6:
            a, b = anchors2[i], anchors2[j]
            mid = ((a[0] + b[0]) / 2 + random.randint(-40, 40), (a[1] + b[1]) / 2 + random.randint(-30, 30))
            curve(a, mid, b, (15, 107, 102, 28), 2)
for x, y in anchors2:
    d.ellipse([x - 3, y - 3, x + 3, y + 3], fill=(15, 107, 102, 60))

# 顶部极淡分隔光带
for i in range(60):
    d.line([(0, i), (W, i)], fill=(15, 107, 102, 2))

img = Image.alpha_composite(img.convert("RGBA"), overlay).convert("RGB")
img.save(BG, "PNG")
print("bg v3 saved")

prs = Presentation(PPT)
WID, HEI = prs.slide_width, prs.slide_height
for idx, s in enumerate(prs.slides):
    if idx in (0, 15):
        continue
    sp = s.shapes._spTree
    for sh in list(s.shapes):
        if sh.shape_type == 13 and sh.left == 0 and sh.top == 0 and sh.width >= WID - 10:
            sp.remove(sh._element)
    pic = s.shapes.add_picture(BG, 0, 0, width=WID, height=HEI)
    sp.remove(pic._element)
    sp.insert(2, pic._element)
prs.save(PPT)
print("applied")
