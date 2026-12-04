$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

# Rows follow QuestChatEmotes.GROUPS and columns follow EXPRESSIONS.
$heads = @(
    @{ Base = 0x79BE4A; Light = 0xB5E780; Shadow = 0x488335; Ink = 0x23392A; Shape = @('................','................','....########....','..############..','..############..','..############..','..############..','..############..','..############..','..############..','..############..','..############..','..############..','...##########...','................') },
    @{ Base = 0x509E46; Light = 0x8ACC60; Shadow = 0x31733C; Ink = 0x192825; Shape = @('................','................','..############..','..############..','..############..','..############..','..############..','..############..','..############..','..############..','..############..','..############..','..############..','..############..','................') },
    @{ Base = 0xD97538; Light = 0xFFA852; Shadow = 0xA34531; Ink = 0x332831; Shape = @('................','..##........##..','..###......###..','..############..','..############..','..############..','..############..','..############..','.##############.','.##############.','..############..','...##########...','....########....','......####......','................') },
    @{ Base = 0xED8BAD; Light = 0xFFD2D9; Shadow = 0xBF5684; Ink = 0x47304A; Shape = @('................','................','.##..........##.','..############..','..############..','.##############.','..############..','################','..############..','.##############.','..############..','..############..','...##########...','....########....','................') },
    @{ Base = 0xF0BD4C; Light = 0xFFE290; Shadow = 0xAD763B; Ink = 0x393032; Shape = @('................','................','....##....##....','...##########...','..############..','..############..','.##############.','.##############.','.##############.','.##############.','..############..','..############..','...##########...','....########....','................') },
    @{ Base = 0x7488A7; Light = 0xBAC9DC; Shadow = 0x4A5578; Ink = 0x20283A; Shape = @('................','..##........##..','..###......###..','..############..','..############..','..############..','.##############.','.##############.','.##############.','.##############.','.##############.','..############..','...##########...','....########....','................') },
    @{ Base = 0x474052; Light = 0x72637E; Shadow = 0x292638; Ink = 0xF49FF8; Shape = @('................','................','...##########...','...##########...','...##########...','...##########...','...##########...','...##########...','...##########...','...##########...','...##########...','...##########...','...##########...','...##########...','................') },
    @{ Base = 0xC8DFE4; Light = 0xF9FFFF; Shadow = 0x8EB6CC; Ink = 0x324552; Shape = @('................','.....######.....','...##########...','..############..','..############..','..############..','..############..','..############..','..############..','..############..','..############..','...##########...','....########....','......####......','................') }
)
$expressions = @(
    '44 54 45 55 A4 B4 A5 B5 6A 7B 8B 9A',
    '44 54 45 55 A5 B5 C5 6A 7B 8B 9B AA',
    '45 54 65 95 A4 B5 6A 7A 8A 9A 7B 8B',
    '44 54 45 55 A4 B4 A5 B5 7A 8A 6B 9B 7C 8C',
    '45 54 64 94 A4 B5 7A 8A 6B 9B',
    '44 55 65 95 A5 B4 45 B5 6A 7A 8A 9A 6B 9B',
    '45 55 65 95 A5 B5 7A 8A 7B 8B',
    '44 64 45 55 65 56 94 B4 95 A5 B5 A6 6A 7B 8B 9A'
)
$variants = @(
    'magma_cube 0 6D342E DD814E 361D2A FCD064', 'frog 0 729A48 B2C66D 4E6E38 2D3527',
    'tadpole 3 685A47 A48A60 463C31 251F22', 'turtle 0 639E56 9BC87E 3D6B55 1C413B',
    'allay 3 62D6E2 B3FFEE 438AC2 253B83',
    'zombie 1 68884C B2C477 435B39 2C3733', 'skeleton 1 D6D3BD F8F3D8 969182 423A38',
    'spider 5 4B3845 806276 2D2633 F36F61', 'witch 5 9272A6 C79FC7 513B70 2D243A',
    'warden 3 38676D 73B9AF 1E343E 99F3DB',
    'wolf 5 A9AAA2 EAE5D7 666D74 292C33', 'rabbit 2 B68E73 E3C6A4 7D5B53 402D36',
    'horse 5 9A644F CC9E78 69403A 2D2930', 'donkey 2 79716A ACACA3 4C4952 272831',
    'squid 3 59669C 9DA0CC 343655 EDF3F3', 'glow_squid 3 4CD0B9 A3F1CC 387E91 E9FFDD',
    'dolphin 4 6999B3 B0D9E3 486783 253844', 'salmon 4 BC726E F2A893 7A4F5F 4D3949',
    'pig 4 D78D9C F6BEC0 9D576B 442E3C', 'chicken 7 E5DDD3 FFFFF1 AFB5B9 493238',
    'cow 5 8B6258 CCC0A9 514041 2D282F', 'sheep 7 E6DBCA FBF6E7 AC9B8E 4E3C3E',
    'ocelot 5 D9A453 FFDB80 9D703D 46382E', 'panda 7 D5DDDB F6FAEC 8D999C 2E3440',
    'parrot 3 CA4851 F99562 743957 FFF2DB', 'sniffer 4 A75247 DF8C65 703A4E F1CF80',
    'piglin 5 C5917E F0C1A5 8A5C53 3B2A33', 'ghast 7 D2CCD5 F7EFF6 9E91A3 502F45',
    'blaze 1 D9973D FFE184 A45447 422F3B', 'wither 6 535360 838392 31303C E0E7DD',
    'polar_bear 7 DEDECB FAF8E9 A7B3B6 33393D', 'goat 5 BBB6AD F3EBDE 85798C 443849',
    'stray 6 7B9BA8 C2D2D4 49627B F3EAE2'
)
$species = @($heads)
foreach ($variant in $variants) {
    $v = $variant.Split(' ')
    $species += @{
        Name = $v[0]; Shape = $heads[[int] $v[1]].Shape
        Base = [Convert]::ToInt32($v[2], 16); Light = [Convert]::ToInt32($v[3], 16)
        Shadow = [Convert]::ToInt32($v[4], 16); Ink = [Convert]::ToInt32($v[5], 16)
    }
}
$providers = @()
$atlasCount = [int] [Math]::Ceiling($species.Count / 8.0)
for ($atlas = 0; $atlas -lt $atlasCount; $atlas++) {
$bitmap = [Drawing.Bitmap]::new(256, 256)
try {
    $characters = @()
    for ($row = 0; $row -lt 8; $row++) {
        $group = $atlas * 8 + $row
        if ($group -ge $species.Count) { break }
        $head = $species[$group]
        $line = ''
        for ($expression = 0; $expression -lt $expressions.Count; $expression++) {
            $line += [char] (0xF780 + $group * 8 + $expression)
            $left = $expression * 32
            $top = $row * 32
            for ($y = 0; $y -lt $head.Shape.Count; $y++) {
                for ($x = 0; $x -lt 16; $x++) {
                    if ($head.Shape[$y][$x] -ne '#') { continue }
                    $rgb = if ($y -eq 0 -or $head.Shape[$y - 1][$x] -ne '#' -or $x -eq 0 -or $head.Shape[$y][$x - 1] -ne '#') {
                        $head.Light
                    } elseif ($y -ge 12 -or $x -eq 15 -or $head.Shape[$y][$x + 1] -ne '#') {
                        $head.Shadow
                    } elseif (($group -eq 1 -or $head.Name -in @('magma_cube','spider','ocelot','warden','blaze')) -and ($x * 5 + $y * 3) % 17 -lt 3) {
                        $head.Shadow
                    } elseif (($group -eq 2 -or $group -eq 5 -or $head.Name -in @('wolf','panda','polar_bear','rabbit')) -and $y -ge 8 -and ($x -lt 6 -or $x -gt 9)) {
                        0xF1DED0
                    } elseif ($head.Name -in @('pig','piglin','cow','horse','sheep','goat','chicken','parrot','salmon','sniffer','dolphin') -and $y -ge 7 -and $y -le 10 -and $x -ge 5 -and $x -le 10) {
                        $head.Light
                    } else {
                        $head.Base
                    }
                    $color = [Drawing.Color]::FromArgb(0xFF000000 -bor $rgb)
                    for ($dy = 0; $dy -lt 2; $dy++) {
                        for ($dx = 0; $dx -lt 2; $dx++) { $bitmap.SetPixel($left + $x * 2 + $dx, $top + $y * 2 + $dy, $color) }
                    }
                }
            }
            foreach ($point in $expressions[$expression].Split(' ')) {
                $x = [Convert]::ToInt32($point.Substring(0, 1), 16)
                $y = [Convert]::ToInt32($point.Substring(1, 1), 16)
                $rgb = if ($expression -eq 7 -and $y -lt 8) { 0xCA405D } else { $head.Ink }
                $color = [Drawing.Color]::FromArgb(0xFF000000 -bor $rgb)
                for ($dy = 0; $dy -lt 2; $dy++) {
                    for ($dx = 0; $dx -lt 2; $dx++) { $bitmap.SetPixel($left + $x * 2 + $dx, $top + $y * 2 + $dy, $color) }
                }
            }
        }
        $characters += $line
    }
    while ($characters.Count -lt 8) { $characters += "`0" * 8 }
    $filename = if ($atlas -eq 0) { 'chat_emotes.png' } else { "chat_emotes_$atlas.png" }
    $path = Join-Path $PSScriptRoot "../src/main/resources/assets/xero_quest_journal/textures/gui/$filename"
    $bitmap.Save($path, [Drawing.Imaging.ImageFormat]::Png)
    $providers += [ordered] @{ type = 'bitmap'; file = "xero_quest_journal:gui/$filename"; height = 9; ascent = 8; chars = $characters }
} finally {
    $bitmap.Dispose()
}
}
$font = Join-Path $PSScriptRoot '../src/main/resources/assets/xero_quest_journal/font/chat_emotes.json'
[IO.File]::WriteAllText($font, ([ordered] @{ providers = $providers } | ConvertTo-Json -Depth 5) + [Environment]::NewLine)
