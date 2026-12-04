$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
$destination = Join-Path (Split-Path -Parent $PSScriptRoot) 'src/main/resources/assets/xero_quest_journal/textures/gui/quest_rank'
New-Item -ItemType Directory -Force -Path $destination | Out-Null

$star = @(
    '.......oo.......'
    '.......oh.......'
    '......ohmo......'
    '......ohmo......'
    '.....ohmso......'
    'oooooohmsooooooo'
    '.ohhhhhmmmmssso.'
    '..ohhhmmmsmso...'
    '...ohmmsssso....'
    '....ommmsso.....'
    '....ohmmsso.....'
    '...ohmsoosso....'
    '...omso..osso...'
    '..osoo....ooso..'
    '..oo........oo..'
    '................'
)

function Save-PixelMedal($name, [string[]]$palette, [scriptblock]$pixel) {
    $colors = @{}
    for ($i = 0; $i -lt $palette.Count; $i++) {
        $colors['oshm'.Substring($i, 1)] = [Drawing.ColorTranslator]::FromHtml('#' + $palette[$i])
    }
    $canvas = [Drawing.Bitmap]::new(64, 64, [Drawing.Imaging.PixelFormat]::Format32bppArgb)
    try {
        for ($y = 0; $y -lt 16; $y++) {
            for ($x = 0; $x -lt 16; $x++) {
                $swatch = [string](& $pixel $x $y)
                if ($swatch -eq '.') { continue }
                for ($dy = 0; $dy -lt 4; $dy++) {
                    for ($dx = 0; $dx -lt 4; $dx++) {
                        $canvas.SetPixel(4 * $x + $dx, 4 * $y + $dy, $colors[$swatch])
                    }
                }
            }
        }
        $canvas.Save((Join-Path $destination "$name.png"), [Drawing.Imaging.ImageFormat]::Png)
    } finally {
        $canvas.Dispose()
    }
}

Save-PixelMedal star @('614115', 'BF852C', 'FFF1AD', 'F5BD55') {
    param($x, $y)
    $star[$y][$x]
}

Save-PixelMedal circle @('37444A', '647C80', 'D4E0D8', '9FB3AC') {
    param($x, $y)
    $dx = $x - 7.5
    $dy = $y - 7.5
    $radiusSquared = $dx * $dx + $dy * $dy
    if ($radiusSquared -gt 56) { return '.' }
    if ($radiusSquared -gt 42) { return 'o' }
    if ($radiusSquared -gt 24) {
        if ($dx + $dy -lt 0) { return 'h' }
        return 's'
    }
    if ($x -ge 5 -and $x -le 10 -and $y -ge 5 -and $y -le 10) {
        if ($x -eq 5 -or $y -eq 5) { return 's' }
        if ($x -eq 10 -or $y -eq 10) { return 'h' }
    }
    return 'm'
}
