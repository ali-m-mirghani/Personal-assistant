# Puts the unpacked new Anvo in the place of the old one, once the old one has closed.
# Paths arrive in environment variables, so nothing in a folder name is read as code.
$ErrorActionPreference = 'Stop'
$old = $env:ANVO_DIR
$new = $env:ANVO_NEW
$back = "$old.old"
$name = Split-Path $old -Leaf
Set-Location $env:TEMP
Remove-Item -LiteralPath $env:ANVO_LOG -Force -ErrorAction SilentlyContinue
try {
    foreach ($id in ($env:ANVO_PIDS -split ',')) {
        if ($id) { Wait-Process -Id $id -Timeout 60 -ErrorAction SilentlyContinue }
    }
    if (Test-Path -LiteralPath $back) { Remove-Item -LiteralPath $back -Recurse -Force }
    # The engine may take a moment to let go of its file.
    for ($n = 1; ; $n++) {
        try { Rename-Item -LiteralPath $old -NewName "$name.old"; break }
        catch { if ($n -ge 30) { throw }; Start-Sleep -Seconds 1 }
    }
    try { Rename-Item -LiteralPath $new -NewName $name }
    catch { Rename-Item -LiteralPath $back -NewName $name; throw }
} catch {
    $_ | Out-String | Set-Content -LiteralPath $env:ANVO_LOG -Encoding UTF8
} finally {
    # The new one, or the old one again if anything failed.
    Start-Process -FilePath (Join-Path $old 'Anvo.exe')
}
