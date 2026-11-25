<#
.SYNOPSIS
    Собирает мод, подставляя локальный JDK и пропатченный jdk.zipfs.

.DESCRIPTION
    Окружения на этой машине нет из коробки: нет java, нет git, а JDK нужен 25-й.
    Всё, что нужно для сборки, лежит в .toolchain (ставится один раз):

        .toolchain\jdk\...            Temurin JDK 25
        .toolchain\git\cmd\git.exe    MinGit (для git-операций)
        .toolchain\gradle-home        кэш Gradle, Loom и Minecraft
        .toolchain\zipfs-patch        пропатченный jdk.zipfs (см. fix-zipfs.ps1)

    Скрипт поднимает эти пути, добавляет --patch-module для zipfs и вызывает
    gradlew с --no-watch-fs: нативный file-watcher Gradle здесь падает с
    «Couldn't open current thread, error = 5» и ломает lock-файл кэша Loom.

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File .\tools\build.ps1

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File .\tools\build.ps1 -GradleArgs runClient
#>
[CmdletBinding()]
param(
    # Аргументы Gradle. По умолчанию просто build.
    [string[]]$GradleArgs = @('build')
)

$ErrorActionPreference = 'Stop'

$repo = Split-Path $PSScriptRoot -Parent
$tc = Join-Path $repo '.toolchain'

if (-not (Test-Path $tc)) { throw "Нет папки .toolchain — окружение не подготовлено." }

$jdk = Get-ChildItem (Join-Path $tc 'jdk') -Directory -ErrorAction SilentlyContinue |
    Sort-Object Name -Descending | Select-Object -First 1
if (-not $jdk) { throw "Нет JDK в $tc\jdk" }

$env:JAVA_HOME = $jdk.FullName
$env:GRADLE_USER_HOME = Join-Path $tc 'gradle-home'
$env:Path = "$($jdk.FullName)\bin;$(Join-Path $tc 'git\cmd');$env:Path"

$patch = Join-Path $tc 'zipfs-patch\classes'
if (Test-Path $patch) {
    $env:JDK_JAVA_OPTIONS = "--patch-module jdk.zipfs=$patch"
} else {
    Write-Host 'zipfs не пропатчен — сборка, скорее всего, упадёт. Запусти tools\fix-zipfs.ps1.' -ForegroundColor Yellow
}

Push-Location $repo
try {
    # gradlew пишет в stderr даже в мирное время (например, NOTE про JDK_JAVA_OPTIONS), а
    # при $ErrorActionPreference = 'Stop' PowerShell считает это ошибкой и валит весь скрипт
    # до того, как будет прочитан код возврата. Поэтому ровно на вызов Gradle режим
    # ослабляем и судим о результате только по $LASTEXITCODE.
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        & (Join-Path $repo 'gradlew.bat') --no-daemon --no-watch-fs @GradleArgs 2>&1 |
            Tee-Object -FilePath (Join-Path $tc 'build.log')
        $code = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previous
    }
} finally {
    Pop-Location
}

if ($code -ne 0) {
    Write-Host "Сборка упала (код $code). Полный лог: .toolchain\build.log" -ForegroundColor Red
    exit $code
}

$jar = Get-ChildItem (Join-Path $repo 'build\libs') -Filter '*.jar' -ErrorAction SilentlyContinue |
    Where-Object { $_.Name -notlike '*-sources.jar' } |
    Sort-Object LastWriteTime -Descending | Select-Object -First 1
if ($jar) { Write-Host "Готово: $($jar.FullName) ($([math]::Round($jar.Length/1KB)) КБ)" -ForegroundColor Green }
