# 加转场与入场动画（简化版：标题 + 截图 + 短标签）
$ErrorActionPreference = 'Continue'
$path = 'C:\Users\swhc6\Desktop\华为杯\云镜推演-答辩PPT-增强版.pptx'
$pp = New-Object -ComObject PowerPoint.Application
$pres = $pp.Presentations.Open($path, $false, $false, $false)
$fade = 1793
$added = 0
$failed = 0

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
            if ($isPic) { [void]$picked.Add($shape); continue }
            if (-not $shape.HasTextFrame) { continue }
            $txt = $shape.TextFrame.TextRange.Text.Trim()
            if ([string]::IsNullOrWhiteSpace($txt)) { continue }
            if (-not $titleFound -and $txt.Length -ge 6) {
                [void]$picked.Add($shape)
                $titleFound = $true
                continue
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
        } catch { $failed++ }
    }
}

$pres.Save()
$pres.Close()
$pp.Quit()
[System.Runtime.InteropServices.Marshal]::ReleaseComObject($pp) | Out-Null
"added=$added failed=$failed"
