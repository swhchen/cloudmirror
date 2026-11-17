# -*- coding: utf-8 -*-
"""重建增强版：修图框 + 修第14页 + 删小页码 + 加底纹（动画之前完成）。"""
from pptx import Presentation
from pptx.util import Cm, Pt
from pptx.dml.color import RGBColor

PPT = r"C:\Users\swhc6\Desktop\华为杯\云镜推演-答辩PPT-增强版.pptx"
BG = r"C:\Users\swhc6\Desktop\AI编程专属文件\云镜推演\docs\render\bg-light.png"

prs = Presentation(PPT)
slides = list(prs.slides)
W, H = prs.slide_width, prs.slide_height

# 1. 截图适配容器
for idx, s in enumerate(slides):
    if idx == 13:
        continue
    pics = [sh for sh in s.shapes if sh.shape_type == 13]
    if len(pics) != 1:
        continue
    pic = pics[0]
    frames = [sh for sh in s.shapes if sh.shape_type == 1 and sh.width > pic.width * 0.8 and sh.height > pic.height * 0.8]
    if not frames:
        continue
    fr = frames[0]
    ratio = pic.image.size[1] / pic.image.size[0]
    w = int(fr.width - Cm(0.6))
    pic.width = w
    pic.height = int(w * ratio)
    pic.left = fr.left + Cm(0.3)
    pic.top = fr.top + Cm(0.25)

# 2. 第 14 页两张图与图注
s14 = slides[13]
pics = sorted([sh for sh in s14.shapes if sh.shape_type == 13], key=lambda x: x.left)
for i, pic in enumerate(pics):
    w = Cm(12.8)
    pic.width = w
    pic.height = int(w * pic.image.size[1] / pic.image.size[0])
    pic.left = Cm(2.75) if i == 0 else Cm(18.15)
    pic.top = Cm(8.35)
for sh in s14.shapes:
    if sh.has_text_frame:
        t = sh.text_frame.text.strip()
        if t == "校验与问题定位":
            sh.text_frame.text = "历史回看：每次推演落库"
        elif t == "传播推演结果":
            sh.text_frame.text = "传播推演：影响范围与路径"

# 3. 删掉右下角小页码（避免和巨型页码重复）
for idx, s in enumerate(slides):
    if idx == 0:
        continue
    for sh in list(s.shapes):
        if not sh.has_text_frame:
            continue
        t = sh.text_frame.text.strip()
        if len(t) == 2 and t.isdigit():
            try:
                size = sh.text_frame.paragraphs[0].runs[0].font.size
            except Exception:
                continue
            if size and size < Pt(60):
                sh._element.getparent().remove(sh._element)

# 4. 底纹
for idx, s in enumerate(slides):
    if idx in (0, 15):
        continue
    spTree = s.shapes._spTree
    pic = s.shapes.add_picture(BG, 0, 0, width=W, height=H)
    spTree.remove(pic._element)
    spTree.insert(2, pic._element)

prs.save(PPT)
print("rebuilt")
