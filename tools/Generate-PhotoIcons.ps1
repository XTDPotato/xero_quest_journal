$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

# Each row encodes 16 pixels, left to right. The GUI applies the theme tint.
$icons = [ordered]@{
    camera = '0000 0000 01F0 01F0 3FFC 7FFE 7C3E 78DE 79DE 79DE 78DE 7C3E 7FFE 3FFC 0000 0000'
    lens = '0000 07E0 1818 2004 43C2 4C32 502A 512A 512A 5012 4C32 43C2 2004 1818 07E0 0000'
    pose = '0000 03C0 0240 03C0 0FF0 0FF0 1998 1998 1998 0180 03C0 0240 0240 0660 0000 0000'
    face = '0000 0000 3FFC 3FFC 300C 366C 366C 300C 300C 342C 33CC 300C 3FFC 3FFC 0000 0000'
    move = '0000 0180 03C0 07E0 0180 1188 318C 7FFE 7FFE 318C 1188 0180 07E0 03C0 0180 0000'
    reset = '0000 0C00 1C00 3FE0 7FF8 381C 1806 0006 0006 000C 0018 1870 1FE0 0780 0000 0000'
    hide = '0000 6000 3000 1800 0FF0 0C38 162C 2312 419A 20DC 1070 0E38 001C 000E 0006 0000'
    plus = '0000 0000 0000 0180 0180 0180 0180 1FF8 1FF8 0180 0180 0180 0180 0000 0000 0000'
    minus = '0000 0000 0000 0000 0000 0000 0000 1FF8 1FF8 0000 0000 0000 0000 0000 0000 0000'
    close = '0000 0000 300C 381C 1C38 0E70 07E0 03C0 03C0 07E0 0E70 1C38 381C 300C 0000 0000'
    stand = '0000 03C0 0240 03C0 07E0 0FF0 0DB0 0DB0 0DB0 03C0 03C0 0240 0240 0660 0000 0000'
    think = '0000 03C0 0240 03C0 1BE0 1FF0 19B0 0DB0 0DF0 03C0 03C0 0240 0240 0660 0000 0000'
    hips = '0000 03C0 0240 03C0 0FF0 1FF8 399C 1998 0FF0 03C0 03C0 0240 0240 0660 0000 0000'
    neutral = '0000 0000 1FF8 1FF8 1808 1C38 1C38 1808 1808 1808 1BD8 1808 1FF8 1FF8 0000 0000'
    wink = '0000 0000 1FF8 1FF8 1808 1C08 1C38 1808 1A28 19C8 1808 1808 1FF8 1FF8 0000 0000'
    confident = '0000 0000 1FF8 1FF8 1808 18C8 1F38 1A28 1808 1848 19C8 1808 1FF8 1FF8 0000 0000'
    frame = '0000 7FFE 7FFE 6006 67E6 6426 65A6 65A6 6426 65A6 6426 67E6 6006 7FFE 7FFE 0000'
    lock = '0000 03C0 07E0 0E70 0C30 0C30 1FF8 3FFC 3C3C 3DBC 3DBC 3FFC 3FFC 1FF8 0000 0000'
}
$dir = Join-Path $PSScriptRoot '../src/main/resources/assets/xero_quest_journal/textures/gui/photo'
New-Item -ItemType Directory -Path $dir -Force | Out-Null
$atlas = [Drawing.Bitmap]::new(64, 64)
try {
    $index = 0
    foreach ($entry in $icons.GetEnumerator()) {
        $inAtlas = $index -lt 16
        $bitmap = if ($inAtlas) { $atlas } else { [Drawing.Bitmap]::new(16, 16) }
        $left = if ($inAtlas) { ($index % 4) * 16 } else { 0 }
        $top = if ($inAtlas) { [Math]::Floor($index / 4) * 16 } else { 0 }
        try {
            $rows = $entry.Value.Split(' ')
            for ($y = 0; $y -lt 16; $y++) {
                $bits = [Convert]::ToInt32($rows[$y], 16)
                for ($x = 0; $x -lt 16; $x++) {
                    if ($bits -band (1 -shl (15 - $x))) {
                        $shade = if ($y -lt 7) { 255 } elseif ($y -lt 10) { 233 } else { 192 }
                        $bitmap.SetPixel($left + $x, $top + $y, [Drawing.Color]::FromArgb(255, $shade, $shade, $shade))
                    }
                }
            }
            if (!$inAtlas) {
                $bitmap.Save((Join-Path $dir ($entry.Key + '.png')), [Drawing.Imaging.ImageFormat]::Png)
            }
        } finally {
            if (!$inAtlas) { $bitmap.Dispose() }
        }
        $index++
    }
    $atlas.Save((Join-Path $dir 'camera_icons.png'), [Drawing.Imaging.ImageFormat]::Png)
} finally {
    $atlas.Dispose()
}
