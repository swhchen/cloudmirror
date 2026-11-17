# 去水印 + 加入场动画（基于豆包版）
$ErrorActionPreference = 'Continue'
$src = 'C:\Users\swhc6\Documents\WeChat Files\wxid_ra8fmfl4diny22\FileStorage\File\2026-11\云镜推演 · 挑战杯答辩演示文稿.pptx'
$dst = 'C:\Users\swhc6\Desktop\华为杯\云镜推演-答辩演示文稿-去水印加动画.pptx'
Copy-Item $src $dst -Force

# 1) 去水印：右下角小图片
$py = 'C:\Users\swhc6\.dsh\dsh-runtimes\dsh-primary-runtime\dependencies\python\python.exe'
$code = @'
# -*- coding: utf-8 -*-
from pptx import Presentation
from pptx.util import Cm
p = r"C:\Users\swhc6\Desktop\华为杯\云镜推演-答辩演示文稿-去水印加动画.pptx"
prs = Presentation(p)
removed = 0
for s in prs.slides:
    for sh in list(s.shapes):
        if sh.shape_type == 13 and sh.left >= Cm(29) and sh.top >= Cm(17):
            sh._element.getparent().remove(sh._element)
            removed += 1
prs.save(p)
print("removed watermarks:", removed)
'@
$tmp = Join-Path $env:TEMP 'rm_wm.py'
Set-Content -Encoding UTF8 -Path $tmp -Value $code
& $py $tmp 2>&1 | Select-Object -Last 2

# 2) 加动画
$pp = New-Object -ComObject PowerPoint.Application
$pres = $pp.Presentations.Open($dst, $false, $false, $false)
$fade = 1793
$added = 0
for ($i = 1; $i -le $pres.Slides.Count; $i++) {
    $slide = $pres.Slides.Item($i)
    try {
        $slide.SlideShowTransition.EntryEffect = $fade
        $slide.SlideShowTransition.Speed = 2
    } catch { }
    $picked = New-Object System.Collections.ArrayList
    $titleFound = $false
    foreach ($shape in $slide.Shapes) {
        try {
            $isPic = $false
            try { $isPic = ($shape.Type -eq 13) } catch { }
            if ($isPic -and $shape.Width -lt 700) { [void]$picked.Add($shape); continue }
            if (-not $shape.HasTextFrame) { continue }
            $txt = $shape.TextFrame.TextRange.Text.Trim()
            if ([string]::IsNullOrWhiteSpace($txt)) { continue }
            if (-not $titleFound -and $txt.Length -ge 6) {
                [void]$picked.Add($shape); $titleFound = $true; continue
            }
            if ($txt.Length -le 12) { [void]$picked.Add($shape) }
        } catch { }
    }
    $limit = [Math]::Min(4, $picked.Count)
    for ($k = 0; $k -lt $limit; $k++) {
        try {
            $a = $picked[$k].AnimationSettings
            $a.EntryEffect = $fade
            if ($picked[$k].HasTextFrame) { $a.TextLevelEffect = 1 }
            $added++
        } catch { }
    }
}
$pres.Save()
$pres.Close()
$pp.Quit()
[System.Runtime.InteropServices.Marshal]::ReleaseComObject($pp) | Out-Null
"animations added: $added"
