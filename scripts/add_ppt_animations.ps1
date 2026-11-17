# 给增强版 PPT 加转场与入场动画（PowerPoint COM）
$ErrorActionPreference = 'Stop'
$path = 'C:\Users\swhc6\Desktop\华为杯\云镜推演-答辩PPT-增强版.pptx'
$backup = 'C:\Users\swhc6\Desktop\华为杯\原始备份\云镜推演-答辩PPT-增强版-无动画.pptx'
Copy-Item $path $backup -Force

$pp = New-Object -ComObject PowerPoint.Application
$pres = $pp.Presentations.Open($path, $false, $false, $false)

$fade = 1793          # ppEffectFade
$byFirstLevel = 1     # ppAnimateByFirstLevel
$animCount = 0

foreach ($slide in $pres.Slides) {
    # 转场：淡入
    try {
        $slide.SlideShowTransition.EntryEffect = $fade
        $slide.SlideShowTransition.Speed = 2   # 中速
    } catch { }

    # 选要动的元素：标题、截图、大号数字，最多 5 个
    $candidates = @()
    foreach ($shape in $slide.Shapes) {
        if (-not $shape.HasTextFrame) {
            if ($shape.Type -eq 13) { $candidates += ,@($shape, 0) }   # 图片排第二
            continue
        }
        $text = $shape.TextFrame.TextRange.Text.Trim()
        if ([string]::IsNullOrWhiteSpace($text)) { continue }
        $size = 0
        try { $size = $shape.TextFrame.TextRange.Font.Size } catch { }
        if ($shape.Top -lt 100 -and $size -ge 24) { $candidates += ,@($shape, 100) }   # 标题优先
        elseif ($size -ge 20 -and $text.Length -le 16) { $candidates += ,@($shape, 50) } # 大数字/短标签
    }
    $ordered = $candidates | Sort-Object { $_[1] } -Descending | Select-Object -First 5

    foreach ($item in $ordered) {
        $shape = $item[0]
        try {
            $a = $shape.AnimationSettings
            $a.EntryEffect = $fade
            if ($shape.HasTextFrame) {
                $a.TextLevelEffect = $byFirstLevel
            }
            $animCount++
        } catch { }
    }
}

$pres.Save()
$pres.Close()
$pp.Quit()
[System.Runtime.InteropServices.Marshal]::ReleaseComObject($pp) | Out-Null
"animations added: $animCount"
