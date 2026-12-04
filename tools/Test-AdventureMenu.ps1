param(
    [Parameter(Mandatory)] [string] $Fixture,
    [Parameter(Mandatory)] [string] $JavaBin,
    [string] $SmokeClasses = 'build/classes/java/smoke',
    [string] $Mode = 'base',
    [string[]] $OptionalMods = @()
)

$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path -LiteralPath "$PSScriptRoot/..").Path
$fixture = (Resolve-Path -LiteralPath $Fixture).Path
$smokeClasses = (Resolve-Path -LiteralPath $SmokeClasses).Path
$version = (Select-String -LiteralPath (Join-Path $repo 'gradle.properties') -Pattern '^mod_version=(.+)$').Matches[0].Groups[1].Value
$core = "xero_quest_journal-$version.jar"
$library = "xero_quest_journal_libraries-$version.jar"
$run = Join-Path $repo ('run-menu-1080-' + $Mode + '-' + [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds())
$mods = Join-Path $run 'mods'
New-Item -ItemType Directory -Path $mods | Out-Null
Copy-Item -LiteralPath (Join-Path $fixture 'natives'),(Join-Path $fixture 'client.args') -Destination $run -Recurse
Set-Content -LiteralPath (Join-Path $run 'options.txt') -Value 'lang:zh_cn' -Encoding ascii
Copy-Item -LiteralPath "$repo/build/libs/$core","$repo/build/libs/$library" -Destination $mods
foreach ($jar in $OptionalMods) { Copy-Item -LiteralPath $jar -Destination $mods }
& "$JavaBin/jar.exe" --update --file (Join-Path $mods $core) -C $smokeClasses . -C "$repo/src/smoke/resources" .
if ($LASTEXITCODE) { throw 'Could not add smoke tests to the isolated test JAR' }

$run
$log = Join-Path $run 'test.log'
$outArg = '-Dxero.testOutput="' + (Join-Path $repo 'build/verification') + '"'
$game = Start-Process -FilePath "$JavaBin/java.exe" -ArgumentList '-Dxero.adventureMenuTest=true',
    "-Dxero.adventureMenuTestMode=$Mode",$outArg,'@client.args' -WorkingDirectory $run -WindowStyle Hidden `
    -RedirectStandardOutput $log -RedirectStandardError (Join-Path $run 'err.log') -PassThru
try {
    if (!$game.WaitForExit(115000)) { throw 'Adventure menu test timed out' }
    if (!(Select-String -LiteralPath $log -SimpleMatch 'XERO_ADVENTURE_MENU_PASS' -Quiet)) {
        throw 'Adventure menu test failed'
    }
} finally {
    if (!$game.HasExited) { Stop-Process -Id $game.Id -ErrorAction SilentlyContinue }
    Get-Content -LiteralPath $log -Tail 28
}
