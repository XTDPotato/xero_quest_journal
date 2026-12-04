$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
$assets = Join-Path $PSScriptRoot '../src/main/resources/assets/xero_quest_journal/textures/gui/anecdote'

function Paint($name, $width, $height, $draw) {
    $image = [Drawing.Bitmap]::new($width, $height)
    $graphics = [Drawing.Graphics]::FromImage($image)
    $graphics.SmoothingMode = [Drawing.Drawing2D.SmoothingMode]::None
    try {
        & $draw $graphics
        $image.Save((Join-Path $assets $name), [Drawing.Imaging.ImageFormat]::Png)
    } finally {
        $graphics.Dispose()
        $image.Dispose()
    }
}

function Rect($g, $x, $y, $width, $height, $color) {
    $brush = [Drawing.SolidBrush]::new([Drawing.ColorTranslator]::FromHtml($color))
    try { $g.FillRectangle($brush, $x, $y, $width, $height) }
    finally { $brush.Dispose() }
}

Paint 'book_spread.png' 128 64 {
    param($g)
    Rect $g 2 2 124 60 '#28323A'
    Rect $g 1 4 126 56 '#28323A'
    Rect $g 3 3 122 57 '#59646A'
    Rect $g 5 4 118 55 '#A9997D'
    Rect $g 6 6 116 51 '#DAC299'
    Rect $g 7 7 56 47 '#E7D7B4'
    Rect $g 65 7 56 47 '#F1EADD'
    Rect $g 61 8 2 45 '#C7AE8B'
    Rect $g 63 6 2 51 '#A68C70'
    Rect $g 65 8 2 45 '#D9C9AE'
    Rect $g 9 8 50 1 '#F0E3C6'
    Rect $g 69 8 50 1 '#F8F5EA'
    Rect $g 7 54 55 1 '#BDA582'
    Rect $g 66 54 55 1 '#CDBB9B'
    foreach ($x in @(7, 118)) {
        Rect $g $x 5 3 2 '#FAEAC0'
        Rect $g $x 56 3 2 '#947650'
    }
}

Paint 'exploration_imprint.png' 64 40 {
    param($g)
    Rect $g 4 6 55 27 '#736146'
    Rect $g 6 4 51 31 '#736146'
    Rect $g 6 6 51 27 '#F2E3BE'
    Rect $g 9 8 18 10 '#A5AA75'
    Rect $g 12 9 8 5 '#768B57'
    Rect $g 30 23 24 7 '#A5AA75'
    Rect $g 42 24 8 5 '#768B57'
    for ($i = 0; $i -lt 8; $i++) {
        Rect $g (47 - 5 * $i) (9 + 3 * $i) 9 3 '#6A9B9B'
    }
    foreach ($point in @(@(13,24), @(20,21), @(26,19), @(33,17), @(40,14))) {
        Rect $g $point[0] $point[1] 3 2 '#9D744C'
    }
    Rect $g 48 10 6 2 '#A25141'
    Rect $g 50 8 2 6 '#A25141'
}

Paint 'sticker_empty.png' 48 48 {
    param($g)
    for ($y = 0; $y -lt 48; $y++) {
        for ($x = 0; $x -lt 48; $x++) {
            $dx = $x - 23.5
            $dy = $y - 23.5
            $distance = $dx * $dx + $dy * $dy
            if ($distance -gt 441) { continue }
            $color = if ($distance -ge 361) { '#E1CDA3' }
                     elseif (($x + $y) % 7 -eq 0) { '#EEE2C9' }
                     else { '#F8EFDC' }
            Rect $g $x $y 1 1 $color
        }
    }
    Rect $g 18 14 15 3 '#B6A079'
    Rect $g 26 17 7 3 '#C8B487'
    Rect $g 30 20 3 7 '#B6A079'
    for ($i = 0; $i -lt 12; $i++) {
        Rect $g (26 - $i) (21 + $i) 3 2 '#AE906B'
    }
}
