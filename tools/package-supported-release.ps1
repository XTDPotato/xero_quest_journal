[CmdletBinding()]
param(
    [Parameter(Mandatory)] [ValidateSet("neoforge-1.21.1", "fabric-1.21.1", "forge-1.20.1", "fabric-1.20.1")]
    [string[]]$Target,
    [ValidatePattern('^[a-zA-Z0-9][a-zA-Z0-9._-]*$')] [string]$OutputDirectoryName
)
$ErrorActionPreference = "Stop"
$repo = Split-Path -Parent $PSScriptRoot
$version = (Select-String -LiteralPath "$repo/gradle.properties" -Pattern '^mod_version=(\d+\.\d+\.\d+)$').Matches.Groups[1].Value
if (!$version) { throw "Missing mod_version" }
if (!$OutputDirectoryName) { $OutputDirectoryName = $version }
$output = Join-Path $repo "build/releases/$OutputDirectoryName"
if (Test-Path -LiteralPath $output) { throw "Release output already exists: $output" }

$assets = foreach ($key in ($Target | Select-Object -Unique)) {
    $loader, $minecraft = $key -split '-', 2
    $folder = if ($loader -eq "neoforge") { "$repo/build/libs" } else { "$repo/platforms/$loader/$minecraft/build/libs" }
    $sourceSuffix = switch ($loader) {
        "neoforge" { "" }
        "forge" { "-forge" }
        "fabric" { "-fabric-$minecraft" }
    }
    $metadata = switch ($loader) {
        "neoforge" { "META-INF/neoforge.mods.toml" }
        "forge" { "META-INF/mods.toml" }
        "fabric" { "fabric.mod.json" }
    }
    foreach ($modId in @("xero_quest_journal", "xero_quest_journal_libraries")) {
        $file = Get-Item -LiteralPath "$folder/$modId$sourceSuffix-$version.jar"
        if ($file.Length -ge 3000000) { throw "$($file.Name) must be smaller than 3 MB" }
        $jar = [IO.Compression.ZipFile]::OpenRead($file.FullName)
        try {
            $description = $jar.GetEntry($metadata)
            if (!$description) { throw "Missing loader descriptor in $($file.Name)" }
            $reader = [IO.StreamReader]::new($description.Open())
            try { $data = $reader.ReadToEnd() } finally { $reader.Dispose() }
            if ($loader -eq "fabric") {
                $mod = $data | ConvertFrom-Json
                if ($mod.id -ne $modId -or $mod.version -ne $version -or $mod.depends.minecraft -ne $minecraft) {
                    throw "Incorrect Fabric identity in $($file.Name)"
                }
            } elseif ($data -notmatch ('(?m)^modId\s*=\s*"' + [regex]::Escape($modId) + '"') -or
                      $data -notmatch ('(?m)^version\s*=\s*"' + [regex]::Escape($version) + '"')) {
                throw "Incorrect mod identity in $($file.Name)"
            }
            if ($loader -eq "forge") {
                $packDescription = $jar.GetEntry("pack.mcmeta")
                if (!$packDescription) { throw "Missing Forge resource pack metadata in $($file.Name)" }
                $reader = [IO.StreamReader]::new($packDescription.Open())
                try { $pack = $reader.ReadToEnd() | ConvertFrom-Json } finally { $reader.Dispose() }
                if ($pack.pack.pack_format -ne 15 -or [string]::IsNullOrWhiteSpace($pack.pack.description)) {
                    throw "Invalid Minecraft 1.20.1 resource pack metadata in $($file.Name)"
                }
            }
            if ($jar.Entries.FullName -match '(^|/)(smoke|productioncheck)/|^data/story_fixture/') {
                throw "Verification fixtures leaked into $($file.Name)"
            }
        } finally { $jar.Dispose() }
        [pscustomobject]@{ Source = $file.FullName; Name = "$modId-$loader-$minecraft-$version.jar" }
    }
}

New-Item -ItemType Directory -Path $output -Force | Out-Null
$checksums = foreach ($asset in ($assets | Sort-Object Name)) {
    $destination = Join-Path $output $asset.Name
    Copy-Item -LiteralPath $asset.Source -Destination $destination
    $hash = (Get-FileHash -LiteralPath $destination -Algorithm SHA256).Hash.ToLowerInvariant()
    "$hash  $($asset.Name)"
}
[IO.File]::WriteAllLines("$output/SHA256SUMS.txt", $checksums, [Text.UTF8Encoding]::new($false))
Write-Output "Packaged $($assets.Count) checked JARs and SHA256SUMS.txt at $output"
