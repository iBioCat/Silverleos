<#
.SYNOPSIS
    Готовит split-джарники Minecraft для Loom в обход его собственного разделителя.

.DESCRIPTION
    Loom разбирает Minecraft на client/common через zipfs, а zipfs считает архив
    «только для чтения», если Files.isWritable() вернул false. На этой машине
    Java возвращает false для любого пути (проверено на JDK 21 и 25, с песочницей
    и без), поэтому сборка падает с «Failed to split minecraft».

    Этот скрипт повторяет логику MinecraftJarSplitter из Loom 1.17:
      common      = (клиентские записи ∩ серверные записи) ∪ общие записи
      client-only = клиентские записи − common ∪ общие записи
    Записи под META-INF/ не сравниваются, вместо манифеста пишется свой.
    Имена файлов и манифест совпадают с тем, что создаёт Loom, поэтому при
    следующем запуске provide() видит готовые джарники и ничего не разбивает.

.EXAMPLE
    .\tools\loom-presplit.ps1

.EXAMPLE
    .\tools\loom-presplit.ps1 -CacheDir "$env:GRADLE_USER_HOME\caches\fabric-loom\26.1.2"
#>
[CmdletBinding()]
param(
    # Каталог кэша Loom для конкретной версии Minecraft.
    [string]$CacheDir
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem

if (-not $CacheDir) {
    $CacheDir = Join-Path $PSScriptRoot '..\.toolchain\gradle-home\caches\fabric-loom\26.1.2'
}

$CacheDir = (Resolve-Path $CacheDir).Path
$clientJar = Join-Path $CacheDir 'minecraft-client.jar'
$serverJar = Join-Path $CacheDir 'minecraft-extracted_server.jar'
$clientOnlyOut = Join-Path $CacheDir 'minecraft-client-only.jar'
$commonOut = Join-Path $CacheDir 'minecraft-common.jar'

foreach ($p in @($clientJar, $serverJar)) {
    if (-not (Test-Path $p)) { throw "Не найден входной jar: $p. Сначала запусти .\gradlew build, чтобы Loom скачал Minecraft." }
}

# Как в Loom: эти записи считаются общими независимо от содержимого.
$sharedEntries = @(
    'version.json'
    'assets/.mcassetsroot'
    'assets/minecraft/lang/en_us.json'
)

function Get-JarEntryNames {
    param([string]$Path)

    $zip = [IO.Compression.ZipFile]::OpenRead($Path)
    try {
        $names = New-Object 'System.Collections.Generic.HashSet[string]'
        foreach ($entry in $zip.Entries) {
            # Каталоги и подписи не участвуют в сравнении.
            if ([string]::IsNullOrEmpty($entry.Name)) { continue }
            if ($entry.FullName.StartsWith('META-INF/')) { continue }
            [void]$names.Add($entry.FullName)
        }
        return $names
    } finally {
        $zip.Dispose()
    }
}

function Write-SplitJar {
    param(
        [string]$SourceJar,
        [string[]]$EntryNames,
        [string]$TargetJar,
        [string]$EnvironmentName
    )

    $source = [IO.Compression.ZipFile]::OpenRead($SourceJar)
    if (Test-Path $TargetJar) { Remove-Item $TargetJar -Force }
    $target = [IO.Compression.ZipFile]::Open($TargetJar, [IO.Compression.ZipArchiveMode]::Create)
    try {
        $wanted = New-Object 'System.Collections.Generic.HashSet[string]'
        foreach ($n in $EntryNames) { [void]$wanted.Add($n) }

        $copied = 0
        foreach ($entry in $source.Entries) {
            if (-not $wanted.Contains($entry.FullName)) { continue }
            $out = $target.CreateEntry($entry.FullName, [IO.Compression.CompressionLevel]::Optimal)
            $inStream = $entry.Open()
            $outStream = $out.Open()
            try { $inStream.CopyTo($outStream) } finally { $outStream.Dispose(); $inStream.Dispose() }
            $copied++
        }

        # Манифест как у Loom: версия и имя окружения.
        $manifest = "Manifest-Version: 1.0`r`nFabric-Loom-Split-Environment-Name: $EnvironmentName`r`n`r`n"
        $bytes = [Text.Encoding]::UTF8.GetBytes($manifest)
        $mEntry = $target.CreateEntry('META-INF/MANIFEST.MF', [IO.Compression.CompressionLevel]::Optimal)
        $mStream = $mEntry.Open()
        try { $mStream.Write($bytes, 0, $bytes.Length) } finally { $mStream.Dispose() }

        Write-Host ("  {0}: {1} записей" -f (Split-Path $TargetJar -Leaf), $copied)
    } finally {
        $target.Dispose()
        $source.Dispose()
    }
}

Write-Host 'Читаю списки записей...' -ForegroundColor Cyan
$clientEntries = Get-JarEntryNames -Path $clientJar
$serverEntries = Get-JarEntryNames -Path $serverJar
Write-Host ("  клиент: {0}, сервер: {1}" -f $clientEntries.Count, $serverEntries.Count)

$common = New-Object 'System.Collections.Generic.HashSet[string]'
foreach ($n in $clientEntries) { if ($serverEntries.Contains($n)) { [void]$common.Add($n) } }
foreach ($s in $sharedEntries) { if ($clientEntries.Contains($s)) { [void]$common.Add($s) } }

$clientOnly = New-Object 'System.Collections.Generic.HashSet[string]'
foreach ($n in $clientEntries) { if (-not $common.Contains($n)) { [void]$clientOnly.Add($n) } }
foreach ($s in $sharedEntries) { if ($clientEntries.Contains($s)) { [void]$clientOnly.Add($s) } }

Write-Host 'Пишу split-джарники...' -ForegroundColor Cyan
Write-SplitJar -SourceJar $serverJar -EntryNames @($common) -TargetJar $commonOut -EnvironmentName 'common'
Write-SplitJar -SourceJar $clientJar -EntryNames @($clientOnly) -TargetJar $clientOnlyOut -EnvironmentName 'client'

$commonMb = (Get-Item $commonOut).Length / 1MB
$clientMb = (Get-Item $clientOnlyOut).Length / 1MB
$summary = 'Готово: common {0:N0} МБ, client-only {1:N0} МБ' -f $commonMb, $clientMb
Write-Host $summary -ForegroundColor Green
