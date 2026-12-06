Add-Type -AssemblyName System.Drawing

$src = [System.Drawing.Image]::FromFile('D:\rijiben\icon_src.png')
$sizes = @{ 'mdpi' = 48; 'hdpi' = 72; 'xhdpi' = 96; 'xxhdpi' = 144; 'xxxhdpi' = 192 }

function New-RoundedRect($x, $y, $w, $h, $r) {
    $p = New-Object System.Drawing.Drawing2D.GraphicsPath
    $d = $r * 2
    $p.AddArc($x, $y, $d, $d, 180, 90)
    $p.AddArc($x + $w - $d, $y, $d, $d, 270, 90)
    $p.AddArc($x + $w - $d, $y + $h - $d, $d, $d, 0, 90)
    $p.AddArc($x, $y + $h - $d, $d, $d, 90, 90)
    $p.CloseFigure()
    return $p
}

function Resize-Icon {
    param($srcImg, $size, $round)
    $bmp = New-Object System.Drawing.Bitmap($size, $size)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = 'AntiAlias'
    $g.InterpolationMode = 'HighQualityBicubic'
    $g.PixelOffsetMode = 'HighQuality'
    $g.Clear([System.Drawing.Color]::Transparent)
    if ($round) {
        $clip = New-Object System.Drawing.Drawing2D.GraphicsPath
        $clip.AddEllipse(0, 0, $size, $size)
        $g.SetClip($clip)
    } else {
        $r = [int]($size * 0.22)
        $clip = New-RoundedRect 0 0 $size $size $r
        $g.SetClip($clip)
    }
    $g.DrawImage($srcImg, 0, 0, $size, $size)
    $g.Dispose()
    return $bmp
}

$dir = 'D:\rijiben\app\src\main\res'
foreach ($k in $sizes.Keys) {
    $target = Join-Path $dir "mipmap-$k"
    $sz = $sizes[$k]
    $b1 = Resize-Icon $src $sz $false
    $b1.Save((Join-Path $target 'ic_launcher.png'), [System.Drawing.Imaging.ImageFormat]::Png)
    $b1.Dispose()
    $b2 = Resize-Icon $src $sz $true
    $b2.Save((Join-Path $target 'ic_launcher_round.png'), [System.Drawing.Imaging.ImageFormat]::Png)
    $b2.Dispose()
}
$src.Dispose()

$b = [System.Drawing.Bitmap]::FromFile('D:\rijiben\app\src\main\res\mipmap-xxxhdpi\ic_launcher.png')
$c = $b.GetPixel(2, 2)
"corner A={0}" -f $c.A
$b.Dispose()