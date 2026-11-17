# -*- coding: utf-8 -*-
"""最终重建：清重复文本 → 底纹 v6 → 色块/巨页码 → 动画（由外部脚本执行）。"""
import shutil, random
from PIL import Image, ImageDraw, ImageFilter
from pptx import Presentation
from pptx.util import Cm, Pt
from pptx.dml.color import RGBColor
from pptx.enum.text import PP_ALIGN
from pptx.enum.shapes import MSO_SHAPE

BAK = r"C:\Users\swhc6\Desktop\华为杯\原始备份\云镜推演-答辩PPT-增强版-无动画.pptx"
PPT = r"C:\Users\swhc6\Desktop\华为杯\云镜推演-答辩PPT-增强版.pptx"
BG = r"C:\Users\swhc6\Desktop\AI编程专属文件\云镜推演\docs\render\bg-light-v6.png"

W, H = 1920, 1080
random.seed(13)

img = Image.new("RGB", (W, H), "#FBF7EE")
px = img.load()
for y in range(H):
    t = y / H
    row = (int(252 - 8 * t), int(248 - 10 * t), int(239 - 16 * t))
    for x in range(W):
        px[x, y] = row

glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
gd = ImageDraw.Draw(glow)
gd.ellipse([W - 620, -380, W + 200, 420], fill=(15, 107, 102, 22))
gd.ellipse([-260, H - 420, 380, H + 160], fill=(192, 112, 58, 10))
glow = glow.filter(ImageFilter.GaussianBlur(110))
img = Image.alpha_composite(img.convert("RGBA"), glow)
d = ImageDraw.Draw(img)
for y in range(0, H, 38):
    for x in range(0, W, 38):
        d.point((x, y), fill=(120, 110, 95, 60))


def curve(p0, p1, p2, color, width=2):
    pts = []
    for i in range(41):
        t = i / 40
        pts.append(((1 - t) ** 2 * p0[0] + 2 * (1 - t) * t * p1[0] + t * t * p2[0],
                    (1 - t) ** 2 * p0[1] + 2 * (1 - t) * t * p1[1] + t * t * p2[1]))
    d.line(pts, fill=color, width=width)


anchors = [(1720, 90), (1850, 180), (1915, 70), (1770, 310), (1895, 370)]
for i in range(len(anchors)):
    for j in range(i + 1, len(anchors)):
        if random.random() < 0.7:
            a, b = anchors[i], anchors[j]
            mid = ((a[0] + b[0]) / 2 + random.randint(-20, 20), (a[1] + b[1]) / 2 + random.randint(-20, 20))
            curve(a, mid, b, (15, 107, 102, 55))
for x, y in anchors:
    d.ellipse([x - 4, y - 4, x + 4, y + 4], fill=(15, 107, 102, 110))

anchors2 = [(70, H - 190), (180, H - 80), (50, H - 40)]
for i in range(len(anchors2)):
    for j in range(i + 1, len(anchors2)):
        a, b = anchors2[i], anchors2[j]
        mid = ((a[0] + b[0]) / 2 + random.randint(-20, 20), (a[1] + b[1]) / 2 + random.randint(-20, 20))
        curve(a, mid, b, (15, 107, 102, 35))
for x, y in anchors2:
    d.ellipse([x - 3, y - 3, x + 3, y + 3], fill=(15, 107, 102, 70))

img.convert("RGB").save(BG, "PNG")
print("bg v6")

shutil.copyfile(BAK, PPT)
prs = Presentation(PPT)
WID, HEI = prs.slide_width, prs.slide_height
TEAL = RGBColor(0x0F, 0x6B, 0x66)
GHOST = RGBColor(0xEC, 0xE4, 0xD4)
TEXT_BOX = 17

for idx, s in enumerate(prs.slides):
    # 清掉重复的 2 位数字文本框（GPT 原版每个色块上面压了一个 TextBox）
    for sh in list(s.shapes):
        if sh.shape_type != TEXT_BOX or not sh.has_text_frame:
            continue
        txt = sh.text_frame.text.strip()
        if len(txt) == 2 and txt.isdigit():
            try:
                size = sh.text_frame.paragraphs[0].runs[0].font.size
            except Exception:
                size = None
            if size is None or size < Pt(80):
                sh._element.getparent().remove(sh._element)

    if idx in (0, 15):
        continue
    sp = s.shapes._spTree
    pic = s.shapes.add_picture(BG, 0, 0, width=WID, height=HEI)
    sp.remove(pic._element)
    sp.insert(2, pic._element)

    bar = s.shapes.add_shape(MSO_SHAPE.RECTANGLE, Cm(1.15), Cm(0.62), Cm(0.16), Cm(0.55))
    bar.fill.solid()
    bar.fill.fore_color.rgb = TEAL
    bar.line.fill.background()
    sp.remove(bar._element)
    sp.insert(3, bar._element)

    tb = s.shapes.add_textbox(Cm(21.6), Cm(12.8), Cm(9.4), Cm(5.0))
    tf = tb.text_frame
    tf.word_wrap = False
    p = tf.paragraphs[0]
    p.alignment = PP_ALIGN.RIGHT
    r = p.add_run()
    r.text = "%02d" % (idx + 1)
    r.font.size = Pt(132)
    r.font.bold = True
    r.font.color.rgb = GHOST
    r.font.name = "Arial"
    sp.remove(tb._element)
    sp.insert(3, tb._element)

prs.save(PPT)
print("clean base rebuilt")
