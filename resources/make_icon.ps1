Add-Type -AssemblyName System.Drawing

$root = 'D:\gongzuo\ai\MudLog\app\src\main\res'
$teal   = [System.Drawing.Color]::FromArgb(255, 0x00, 0x69, 0x5C)
$white  = [System.Drawing.Color]::FromArgb(255, 0xFD, 0xFD, 0xFD)
$pink   = [System.Drawing.Color]::FromArgb(255, 0xF4, 0xA7, 0xB9)
$orange = [System.Drawing.Color]::FromArgb(255, 0xE0, 0x8A, 0x3C)
$black  = [System.Drawing.Color]::FromArgb(255, 0x30, 0x30, 0x30)

function PF([double]$x, [double]$y) { return [System.Drawing.PointF]::new([float]$x, [float]$y) }
function RF([double]$x, [double]$y, [double]$w, [double]$h) { return [System.Drawing.RectangleF]::new([float]$x, [float]$y, [float]$w, [float]$h) }

function DrawCat($g, [int]$S, [string]$bg) {
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality

    if ($bg -eq 'full') { $g.Clear($teal) }
    elseif ($bg -eq 'round') {
        $g.Clear([System.Drawing.Color]::Transparent)
        $b = New-Object System.Drawing.SolidBrush($teal)
        $g.FillEllipse($b, 0, 0, $S, $S); $b.Dispose()
    } else { $g.Clear([System.Drawing.Color]::Transparent) }

    $C = [double]$S * 0.66
    $ox = ([double]$S - $C) / 2.0
    $oy = ([double]$S - $C) / 2.0

    $wb = New-Object System.Drawing.SolidBrush($white)

    $earL = [System.Drawing.PointF[]]@(
        (PF ($ox + 0.20 * $C) ($oy + 0.38 * $C)),
        (PF ($ox + 0.12 * $C) ($oy + 0.08 * $C)),
        (PF ($ox + 0.46 * $C) ($oy + 0.22 * $C))
    )
    $earR = [System.Drawing.PointF[]]@(
        (PF ($ox + 0.80 * $C) ($oy + 0.38 * $C)),
        (PF ($ox + 0.88 * $C) ($oy + 0.08 * $C)),
        (PF ($ox + 0.54 * $C) ($oy + 0.22 * $C))
    )
    $g.FillPolygon($wb, $earL)
    $g.FillPolygon($wb, $earR)

    $headW = 0.72 * $C; $headH = 0.64 * $C
    $headX = $ox + 0.5 * $C - $headW / 2.0
    $headY = $oy + 0.60 * $C - $headH / 2.0
    $g.FillEllipse($wb, (RF $headX $headY $headW $headH))

    $ob = New-Object System.Drawing.SolidBrush($orange)
    $g.FillEllipse($ob, (RF ($ox + 0.26 * $C) ($oy + 0.34 * $C) (0.30 * $C) (0.26 * $C)))
    $ob.Dispose()

    $bb = New-Object System.Drawing.SolidBrush($black)
    $g.FillEllipse($bb, (RF ($ox + 0.58 * $C) ($oy + 0.30 * $C) (0.26 * $C) (0.22 * $C)))
    $bb.Dispose()

    $eb = New-Object System.Drawing.SolidBrush($black)
    $g.FillEllipse($eb, (RF ($ox + 0.36 * $C) ($oy + 0.54 * $C) (0.09 * $C) (0.12 * $C)))
    $g.FillEllipse($eb, (RF ($ox + 0.55 * $C) ($oy + 0.54 * $C) (0.09 * $C) (0.12 * $C)))
    $eb.Dispose()

    $pb = New-Object System.Drawing.SolidBrush($pink)
    $g.FillEllipse($pb, (RF ($ox + 0.47 * $C) ($oy + 0.66 * $C) (0.06 * $C) (0.05 * $C)))
    $pb.Dispose()

    $wb.Dispose()
}

$dens = @{
    'mdpi'    = @(48, 108)
    'hdpi'    = @(72, 162)
    'xhdpi'   = @(96, 216)
    'xxhdpi'  = @(144, 324)
    'xxxhdpi' = @(192, 432)
}

foreach ($d in $dens.Keys) {
    $dir = Join-Path $root ("mipmap-$d")
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Force -Path $dir | Out-Null }
    $L = [int]$dens[$d][0]
    $F = [int]$dens[$d][1]

    $bmp = New-Object System.Drawing.Bitmap($L, $L)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    DrawCat $g $L 'full'
    $g.Dispose()
    $bmp.Save((Join-Path $dir 'ic_launcher.png'), [System.Drawing.Imaging.ImageFormat]::Png)
    $bmp.Dispose()

    $bmp = New-Object System.Drawing.Bitmap($L, $L)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    DrawCat $g $L 'round'
    $g.Dispose()
    $bmp.Save((Join-Path $dir 'ic_launcher_round.png'), [System.Drawing.Imaging.ImageFormat]::Png)
    $bmp.Dispose()

    $bmp = New-Object System.Drawing.Bitmap($F, $F)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    DrawCat $g $F 'foreground'
    $g.Dispose()
    $bmp.Save((Join-Path $dir 'ic_launcher_foreground.png'), [System.Drawing.Imaging.ImageFormat]::Png)
    $bmp.Dispose()

    Write-Output ("ok " + $d + " L=" + $L + " F=" + $F)
}
Write-Output 'DONE'
