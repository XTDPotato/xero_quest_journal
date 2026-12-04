param(
    [Parameter(Mandatory)] [string] $Fixture,
    [Parameter(Mandatory)] [string] $JavaBin,
    [int] $Port = 25748,
    [switch] $TimeVote,
    [switch] $ModTransfer,
    [string] $Output = 'build/verification'
)

$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path -LiteralPath "$PSScriptRoot/..").Path
$fixture = (Resolve-Path -LiteralPath $Fixture).Path
$mode = if ($ModTransfer) { 'mod' } elseif ($TimeVote) { 'time' } else { 'chat' }
$run = Join-Path $repo ("run-$mode-1080-" + [DateTimeOffset]::UtcNow.ToUnixTimeSeconds())
$marker = $mode.ToUpperInvariant()
$version = (Select-String -LiteralPath (Join-Path $repo 'gradle.properties') -Pattern '^mod_version=(.+)$').Matches[0].Groups[1].Value
$core = "xero_quest_journal-$version.jar"
$library = "xero_quest_journal_libraries-$version.jar"
$procs = @()

Push-Location -LiteralPath $repo
try {
    foreach ($role in 'host','peer') {
        $dir = Join-Path $run $role
        $mods = Join-Path $dir 'mods'
        New-Item -ItemType Directory -Path $mods | Out-Null
        Copy-Item -LiteralPath (Join-Path $fixture 'natives') -Destination $dir -Recurse
        Copy-Item -LiteralPath "build/libs/$core","build/libs/$library" -Destination $mods
        Set-Content -LiteralPath (Join-Path $dir 'options.txt') -Value 'lang:zh_cn' -Encoding ascii
        $config = Get-Content -LiteralPath (Join-Path $fixture 'client.args')
        if ($role -eq 'peer') {
            $config[[Array]::IndexOf($config, '"--username"') + 1] = '"ChatPeer"'
            $config[[Array]::IndexOf($config, '"--uuid"') + 1] = '"9bc5fa1e78ab4f94be4c9201544690ab"'
        }
        Set-Content -LiteralPath (Join-Path $dir 'client.args') -Value $config -Encoding utf8
        & "$JavaBin/jar.exe" --update --file (Join-Path $mods $core) -C build/chat-smoke-classes . -C src/smoke/resources .
        if ($LASTEXITCODE) { throw 'Could not create test JAR' }
    }
    $run
    $outputArg = '-Dxero.testOutput="' + [IO.Path]::GetFullPath($Output, $repo) + '"'
    $hostDir = Join-Path $run 'host'
    $peerDir = Join-Path $run 'peer'
    $hostLog = Join-Path $hostDir 'test.log'
    $peerLog = Join-Path $peerDir 'test.log'
    $modeArgs = "-Dxero.adventureTimeVoteTest=$($TimeVote.IsPresent.ToString().ToLowerInvariant())",
        "-Dxero.modTransferTest=$($ModTransfer.IsPresent.ToString().ToLowerInvariant())"
    $hostProc = Start-Process -FilePath "$JavaBin/java.exe" -ArgumentList ($modeArgs + @('-Dxero.questChatHost=true',
        "-Dxero.questChatPort=$Port",$outputArg,'@client.args')) -WorkingDirectory $hostDir -WindowStyle Hidden `
        -RedirectStandardOutput $hostLog -RedirectStandardError (Join-Path $hostDir 'err.log') -PassThru
    $procs += $hostProc
    for ($i = 0; $i -lt 60; $i++) {
        if (Select-String -LiteralPath $hostLog -SimpleMatch 'XERO_CHAT_LISTENING' -Quiet) { break }
        if ($hostProc.HasExited) { throw 'Host exited before listening' }
        Start-Sleep -Seconds 1
    }
    if ($i -eq 60) { throw 'Host did not start listening' }
    $peerProc = Start-Process -FilePath "$JavaBin/java.exe" -ArgumentList ($modeArgs + @('-Dxero.questChatPeer=true',
        "-Dxero.questChatPort=$Port",$outputArg,'@client.args')) -WorkingDirectory $peerDir -WindowStyle Hidden `
        -RedirectStandardOutput $peerLog -RedirectStandardError (Join-Path $peerDir 'err.log') -PassThru
    $procs += $peerProc
    for ($i = 0; $i -lt 135; $i++) {
        $hostPass = Select-String -LiteralPath $hostLog -SimpleMatch "XERO_${marker}_HOST_PASS" -Quiet
        $peerPass = Select-String -LiteralPath $peerLog -SimpleMatch "XERO_${marker}_PEER_PASS" -Quiet
        if ($hostProc.HasExited -and !$hostPass -or $peerProc.HasExited -and !$peerPass) {
            throw 'Chat smoke test failed'
        }
        if ($hostPass -and $peerPass -and $hostProc.HasExited -and $peerProc.HasExited) { break }
        Start-Sleep -Seconds 1
    }
    if ($i -eq 135) { throw 'Chat smoke test timed out' }
} finally {
    foreach ($proc in $procs) {
        if (!$proc.HasExited) { Stop-Process -Id $proc.Id -ErrorAction SilentlyContinue }
    }
    foreach ($role in 'host','peer') {
        foreach ($file in 'test.log','err.log') {
            $log = Join-Path $run "$role/$file"
            if (Test-Path -LiteralPath $log) { Get-Content -LiteralPath $log -Tail 18 }
        }
    }
    Pop-Location
}
