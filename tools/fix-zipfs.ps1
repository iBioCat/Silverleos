<#
.SYNOPSIS
    Собирает пропатченный jdk.zipfs, чтобы Loom мог писать в jar-архивы.

.DESCRIPTION
    На этой машине java.nio.file.Files.isWritable() возвращает false для любого
    пути: JDK проверяет права через AccessCheck, а тот здесь всегда отвечает
    «нет доступа». Из-за этого zipfs считает любой архив read-only
    (ZipFileSystem.java, строка `readOnly = ... || !Files.isWritable(zfpath)`),
    и Loom падает на разбиении Minecraft и на трансформациях классов.

    Скрипт берёт исходники jdk.zipfs из lib/src.zip установленного JDK,
    заменяет там проверку isWritable и компилирует пакет в .toolchain/zipfs-patch/classes.
    Дальше нужен запуск JVM с ключом:
        --patch-module jdk.zipfs=<путь к classes>

    Пересобирать нужно только после смены JDK.

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File .\tools\fix-zipfs.ps1
#>
[CmdletBinding()]
param(
    # Корень JDK. По умолчанию берётся единственный JDK 25 из .toolchain.
    [string]$JdkHome
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem

$repo = Split-Path $PSScriptRoot -Parent
$tc = Join-Path $repo '.toolchain'

if (-not $JdkHome) {
    $candidates = Get-ChildItem (Join-Path $tc 'jdk') -Directory -ErrorAction SilentlyContinue
    if (-not $candidates) { throw "В $tc\jdk нет JDK. Сначала подготовь окружение." }
    $JdkHome = (Join-Path $tc ("jdk\" + $candidates[0].Name))
}

$srcZip = Join-Path $JdkHome 'lib\src.zip'
if (-not (Test-Path $srcZip)) { throw "Не найден $srcZip (нужен JDK с исходниками, Temurin подходит)." }

$work = Join-Path $tc 'zipfs-patch'
$srcDir = Join-Path $work 'src'
$classDir = Join-Path $work 'classes'
New-Item -ItemType Directory -Force -Path $srcDir, $classDir | Out-Null
Get-ChildItem $srcDir -File | Remove-Item -Force
Get-ChildItem $classDir -File | Remove-Item -Force

$zip = [IO.Compression.ZipFile]::OpenRead($srcZip)
try {
    $count = 0
    foreach ($entry in $zip.Entries) {
        if ($entry.FullName -notlike 'jdk.zipfs/jdk/nio/zipfs/*.java') { continue }
        $reader = New-Object IO.StreamReader($entry.Open())
        try { $text = $reader.ReadToEnd() } finally { $reader.Close() }
        [IO.File]::WriteAllText((Join-Path $srcDir $entry.Name), $text, (New-Object Text.UTF8Encoding($false)))
        $count++
    }
} finally {
    $zip.Dispose()
}
Write-Host "Исходников jdk.zipfs: $count" -ForegroundColor Cyan

$target = Join-Path $srcDir 'ZipFileSystem.java'
$text = [IO.File]::ReadAllText($target)
$old = 'this.readOnly = forceReadOnly || multiReleaseVersion.isPresent() || !Files.isWritable(zfpath);'
$new = 'this.readOnly = forceReadOnly; // PATCHED: Files.isWritable() is broken on this host'
if ($text.Contains($old)) {
    [IO.File]::WriteAllText($target, $text.Replace($old, $new), (New-Object Text.UTF8Encoding($false)))
    Write-Host 'Проверка isWritable заменена.' -ForegroundColor Cyan
} elseif (-not $text.Contains($new)) {
    throw 'Не нашёл строку readOnly в ZipFileSystem.java — JDK другой версии, патч надо переписать.'
}

$sources = Get-ChildItem (Join-Path $srcDir '*.java') | ForEach-Object { $_.FullName }
& (Join-Path $JdkHome 'bin\javac.exe') -d $classDir --patch-module "jdk.zipfs=$srcDir" $sources
if ($LASTEXITCODE -ne 0) { throw "javac упал с кодом $LASTEXITCODE" }

$built = (Get-ChildItem $classDir -Recurse -File).Count
Write-Host "Готово: $built классов в $classDir" -ForegroundColor Green
Write-Host "Проверка: powershell -ExecutionPolicy Bypass -File .\tools\build.ps1" -ForegroundColor Green
