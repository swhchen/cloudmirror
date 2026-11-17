# -*- coding: utf-8 -*-
"""把每页截图换成各自独立的图（替换图片数据，不动形状，动画不丢）。"""
from pptx import Presentation
from pptx.util import Cm
from pptx.parts.image import ImagePart
from pptx.opc.constants import RELATIONSHIP_TYPE as RT

SRC = r"C:\Users\swhc6\Desktop\华为杯\云镜推演-答辩PPT-最终版.pptx"
DST = r"C:\Users\swhc6\Desktop\华为杯\云镜推演-答辩PPT-最终版.pptx"
DIR = r"C:\Users\swhc6\Desktop\华为杯\截图素材"

MAP = {
    4: ["05-装配拓扑.png"],
    5: ["06-校验问题清单.png"],
    6: ["07-传播推演.png"],
    7: ["08-故障路径放大.png"],
    8: ["09-恢复方案对比.png"],
    9: ["10-级联风险.png"],
    10: ["11-AI诊断.png"],
    13: ["07-传播推演.png", "12-历史回看.png"],
}

prs = Presentation(SRC)
slides = list(prs.slides)

for idx, files in MAP.items():
    s = slides[idx]
    pics = sorted([sh for sh in s.shapes if sh.shape_type == 13 and sh.width < prs.slide_width], key=lambda x: x.left)
    if not pics:
        print("skip", idx)
        continue

    # 找容器（比图片大的圆角矩形）
    for k, pic in enumerate(pics):
        if k >= len(files):
            break
        image_part, rId = s.part.get_or_add_image_part(f"{DIR}/{files[k]}")
        pic._element.blipFill.blip.embed = rId

        # 16:9 适配
        frames = [sh for sh in s.shapes if sh.shape_type == 1 and sh.width > Cm(10) and sh.height > Cm(5)]
        if frames:
            fr = frames[0] if idx != 13 else sorted(frames, key=lambda x: x.left)[k]
            availW = fr.width - Cm(0.6)
            availH = fr.height - Cm(0.55)
            ratio = 16 / 9
            w = min(availW, int(availH * ratio))
            h = int(w / ratio)
            pic.width, pic.height = w, h
            pic.left = fr.left + int((fr.width - w) / 2)
            pic.top = fr.top + int((fr.height - h) / 2)

prs.save(DST)
print("swapped images")
