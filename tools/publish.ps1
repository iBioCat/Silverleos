<#
.SYNOPSIS
    Выгружает собранную сборку мода на сервер и обновляет манифест.

.DESCRIPTION
    ВНИМАНИЕ: канал Prism закрыт решением владельца (24 ноября 2026), сборки раздаются
    только профилем лаунчера GML — см. order в .cursor/rules/silverfishyr-project.mdc
    («Выпуск»). Этот скрипт нужен только если канал когда-нибудь вернут.

    Полный цикл выпуска: сборка мода -> упаковка .mrpack -> pack.json -> выгрузка по SSH
    -> проверка по HTTP -> короткий отчёт.

    Сервер — тот же VPS, что сайт и панель (Timeweb, 46.229.212.216). Статика лежит
    в docroot Azuriom, nginx отдаёт её напрямую:

        /var/www/azuriom/public/packs/silverfishyr/
            silverfishyr.mrpack          стабильная ссылка, её прописывают в Prism
            pack.json                    манифест последней версии
            1.4.0/silverfishyr-1.4.0.mrpack   версия для отката
            1.4.0/pack.json

    Файл сначала кладётся в tmp/*.part, потом переносится mv — клиент никогда не увидит
    половину архива. Стабильное имя подменяется через mv в том же каталоге (атомарно).

    Версия берётся из gradle.properties и обязана там совпадать с -Version: один источник
    истины, иначе Prism скажет «обновлений нет».

.PARAMETER Version
    Ожидаемая версия. Если указана и не совпадает с gradle.properties — скрипт остановится.

.PARAMETER Changelog
    Текст изменений или путь к файлу с ним. Попадает в pack.json.

.PARAMETER Prerelease
    Выгружает в packs/silverfishyr/rc/<version>/, не трогая стабильную ссылку.

.PARAMETER SkipBuild
    Не собирать заново, взять готовые build\libs и build\dist.

.PARAMETER DryRun
    Собрать и подготовить pack.json, проверить доступ к серверу, но ничего не выгружать.

.PARAMETER Prune
    На сервере оставить только последние -KeepVersions версий (диск занят на 93%).

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File .\tools\publish.ps1 -Changelog "Новые мобы: Ионик и Святослоник"

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File .\tools\publish.ps1 -DryRun
#>

[CmdletBinding()]
param(
    [string]$Version,
    [string]$Changelog = '',
    [switch]$Prerelease,
    [switch]$SkipBuild,
    [switch]$DryRun,
    [switch]$Prune,
    [int]$KeepVersions = 5
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

# --- сервер ---
$HostName = '46.229.212.216'
$SshUser = 'root'
$PackDir = '/var/www/azuriom/public/packs/silverfishyr'
$BaseUrl = "http://$HostName/packs/silverfishyr"

$root = Split-Path -Parent $PSScriptRoot
Push-Location $root

try {
    # ---------------------------------------------------------------- версии
    $props = @{}
    Get-Content (Join-Path $root 'gradle.properties') | ForEach-Object {
        if ($_ -match '^\s*([^#=\s]+)\s*=\s*(.+?)\s*$') { $props[$Matches[1]] = $Matches[2] }
    }
    foreach ($key in 'version', 'minecraft_version', 'loader_version', 'fabric_api_version', 'geckolib_version') {
        if (-not $props.ContainsKey($key)) { throw "В gradle.properties нет ключа '$key'" }
    }

    $modVersion = $props['version']
    if ($Version -and $Version -ne $modVersion) {
        throw "Версия в gradle.properties ($modVersion) не совпадает с -Version ($Version). Подними version в gradle.properties и повтори."
    }
    $Version = $modVersion

    Write-Host "Silverfishyr $Version  (Minecraft $($props['minecraft_version']), Fabric Loader $($props['loader_version']))" -ForegroundColor Cyan

    if ($Prerelease) {
        Write-Host 'Режим предрелиза: стабильная ссылка не меняется' -ForegroundColor Yellow
    }

    # ---------------------------------------------------------------- состояние git
    $git = Join-Path $root '.toolchain\git\cmd\git.exe'
    if (-not (Test-Path $git)) { $git = 'git' }
    try {
        $dirty = (& $git -C $root status --porcelain 2>$null | Measure-Object).Count
        if ($dirty -gt 0) {
            Write-Host "Внимание: в репозитории $dirty незакоммиченных файлов." -ForegroundColor Yellow
            Write-Host "Тег ставь только после коммита, иначе релиз укажет на чужой код." -ForegroundColor DarkGray
        }
    } catch {
        Write-Host 'git недоступен: проверку незакоммиченных файлов пропускаю' -ForegroundColor DarkGray
    }

    # ---------------------------------------------------------------- сборка
    if (-not $SkipBuild) {
        Write-Host "`n[1/6] Собираю мод..." -ForegroundColor Yellow
        & (Join-Path $PSScriptRoot 'build.ps1')
        if ($LASTEXITCODE -ne 0) { throw "build.ps1 завершился с кодом $LASTEXITCODE" }

        Write-Host "`n[2/6] Упаковываю .mrpack..." -ForegroundColor Yellow
        & (Join-Path $PSScriptRoot 'build-mrpack.ps1') -SkipBuild
        if ($LASTEXITCODE -ne 0) { throw "build-mrpack.ps1 завершился с кодом $LASTEXITCODE" }
    } else {
        Write-Host "`n[1/6] Сборка пропущена (-SkipBuild)" -ForegroundColor DarkGray
        Write-Host "[2/6] Упаковка пропущена (-SkipBuild)" -ForegroundColor DarkGray
    }

    $mrpack = Join-Path $root 'build\dist\silverfishyr.mrpack'
    if (-not (Test-Path $mrpack)) { throw "Нет собранного пака: $mrpack" }

    $size = (Get-Item $mrpack).Length
    $sha = (Get-FileHash $mrpack -Algorithm SHA256).Hash.ToLowerInvariant()

    # ---------------------------------------------------------------- манифест
    Write-Host "`n[3/6] Пишу pack.json..." -ForegroundColor Yellow

    if ($Changelog -and (Test-Path $Changelog)) {
        $Changelog = ([IO.File]::ReadAllText((Resolve-Path $Changelog), [Text.Encoding]::UTF8)).Trim()
    }
    if (-not $Changelog) {
        $Changelog = "Silverfishyr $Version"
    }

    $versionPath = if ($Prerelease) { "rc/$Version" } else { $Version }
    $stableName = 'silverfishyr.mrpack'
    $versionedName = "silverfishyr-$Version.mrpack"
    $manifestUrl = if ($Prerelease) { "$BaseUrl/rc/$Version/$versionedName" } else { "$BaseUrl/$stableName" }

    $pack = [ordered]@{
        schema      = '1'
        name        = 'Silverfishyr'
        version     = $Version
        publishedAt = (Get-Date).ToUniversalTime().ToString('yyyy-MM-ddTHH:mm:ssZ')
        mrpack      = [ordered]@{
            file   = if ($Prerelease) { $versionedName } else { $stableName }
            size   = $size
            sha256 = $sha
            url    = $manifestUrl
        }
        game        = [ordered]@{
            minecraft       = $props['minecraft_version']
            loader          = 'fabric'
            loaderVersion   = $props['loader_version']
            modrinthFormat  = 1
        }
        deps        = [ordered]@{
            'fabric-api' = $props['fabric_api_version']
            'geckolib'   = $props['geckolib_version']
        }
        changelog   = $Changelog
    }
    if ($Prerelease) { $pack['prerelease'] = $true }

    $packJsonLocal = Join-Path $root 'build\dist\pack.json'
    # UTF-8 без BOM: сервер отдаёт файл как есть, а PS 5.1 читает BOM-файлы криво.
    [IO.File]::WriteAllText($packJsonLocal, ($pack | ConvertTo-Json -Depth 10), (New-Object Text.UTF8Encoding($false)))

    Write-Host "      пак:    $([math]::Round($size / 1MB, 2)) МБ" -ForegroundColor DarkGray
    Write-Host "      sha256: $sha" -ForegroundColor DarkGray
    Write-Host "      url:    $manifestUrl" -ForegroundColor DarkGray

    # ---------------------------------------------------------------- ssh
    $knownHostsDir = Join-Path $env:TEMP 'sh9'
    New-Item -ItemType Directory -Force -Path $knownHostsDir | Out-Null
    $sshOpt = @(
        '-o', 'BatchMode=yes',
        '-o', 'StrictHostKeyChecking=no',
        '-o', 'LogLevel=ERROR',
        '-o', "UserKnownHostsFile=$knownHostsDir\known_hosts",
        '-o', 'ConnectTimeout=15'
    )
    $target = "$SshUser@$HostName"

    Write-Host "`n[4/6] Проверяю SSH..." -ForegroundColor Yellow
    $remote = & ssh @sshOpt $target 'echo ssh-ok; df -h /var | tail -1'
    if ($LASTEXITCODE -ne 0 -or ($remote -join "`n") -notmatch 'ssh-ok') {
        throw 'SSH недоступен: проверь ключ и доступ к серверу'
    }
    $remote | Where-Object { $_ -notmatch 'ssh-ok' } | ForEach-Object { Write-Host "      $_" -ForegroundColor DarkGray }

    if ($DryRun) {
        Write-Host "`n[5/6] DryRun: выгрузка пропущена" -ForegroundColor Yellow
        Write-Host "  было бы: scp $mrpack -> ${target}:$PackDir/tmp/$versionedName.part" -ForegroundColor DarkGray
        Write-Host "  было бы: pack.json -> $PackDir/$versionPath/pack.json" -ForegroundColor DarkGray
        $head = ((& curl.exe -sSI "$BaseUrl/$stableName" 2>$null) -join "`n")
        if ($head -match 'HTTP/\S+\s+(\d+)') {
            Write-Host "  сейчас на сервере: HTTP $($Matches[1])" -ForegroundColor DarkGray
            if ($head -match 'Content-Length:\s*(\d+)') {
                Write-Host "  текущий размер: $($Matches[1]) байт" -ForegroundColor DarkGray
            }
        } else {
            Write-Host '  стабильной ссылки на сервере пока нет' -ForegroundColor DarkGray
        }
        Write-Host "`nГотово (dry run). Манифест локально: $packJsonLocal" -ForegroundColor Green
        return
    }

    # ---------------------------------------------------------------- выгрузка
    Write-Host "`n[5/6] Выгружаю..." -ForegroundColor Yellow

    & ssh @sshOpt $target "mkdir -p '$PackDir/$versionPath' '$PackDir/tmp'"
    if ($LASTEXITCODE -ne 0) { throw 'Не удалось создать каталоги на сервере' }

    $tmpRemote = "$PackDir/tmp/$versionedName.part"
    & scp @sshOpt $mrpack "${target}:$tmpRemote"
    if ($LASTEXITCODE -ne 0) { throw "scp пака завершился с кодом $LASTEXITCODE" }

    & scp @sshOpt $packJsonLocal "${target}:$PackDir/tmp/pack.json.part"
    if ($LASTEXITCODE -ne 0) { throw "scp манифеста завершился с кодом $LASTEXITCODE" }

    # Предрелиз не трогает ни стабильный пак, ни корневой манифест: иначе сайт
    # объявлял бы версию, которой нет по стабильной ссылке.
    $stableSwap = if ($Prerelease) {
        ''
    } else {
        @"
cp -f '$versionPath/$versionedName' '$stableName.new'
mv -f '$stableName.new' '$stableName'
cp -f '$versionPath/pack.json' 'pack.json.new'
mv -f 'pack.json.new' 'pack.json'
"@
    }

    $pruneBlock = if ($Prune) {
        @"
# оставляем только KeepVersions последних каталогов версий
ls -1d */ 2>/dev/null | grep -E '^[0-9]+\.[0-9]+\.[0-9]+/$' | sort -V | head -n -$KeepVersions | xargs -r rm -rf
"@
    } else {
        ''
    }

    $remoteScript = @"
set -e
cd '$PackDir'
mv 'tmp/$versionedName.part' '$versionPath/$versionedName'
mv 'tmp/pack.json.part' '$versionPath/pack.json'
$stableSwap
$pruneBlock
chown -R www-data:www-data '$PackDir'
chmod 644 '$versionPath/$versionedName' '$versionPath/pack.json'
if [ -f 'pack.json' ]; then chmod 644 'pack.json'; fi
sha256sum '$versionPath/$versionedName'
"@

    $result = & ssh @sshOpt $target $remoteScript
    if ($LASTEXITCODE -ne 0) { throw "Выгрузка на сервере завершилась с кодом $LASTEXITCODE" }
    $remoteSha = ($result | Where-Object { $_ -match '\s' } | Select-Object -Last 1)
    if ($remoteSha -and $remoteSha -notmatch [regex]::Escape($sha.Substring(0, 16))) {
        throw "sha256 на сервере не совпал: $remoteSha"
    }

    # ---------------------------------------------------------------- проверка
    Write-Host "`n[6/6] Проверяю по HTTP..." -ForegroundColor Yellow

    $checkUrl = if ($Prerelease) { "$BaseUrl/rc/$Version/$versionedName" } else { "$BaseUrl/$stableName" }
    $head = ((& curl.exe -sSI $checkUrl) -join "`n")
    if ($head -notmatch 'HTTP/\S+\s+200') { throw "HEAD не вернул 200: $checkUrl" }
    if ($head -notmatch "Content-Length:\s*$size") { throw "Content-Length не совпал с локальным размером ($size)" }

    # Полная проверка: скачиваем обратно и сверяем sha256. 3 МБ, зато ловит усечённую
    # заливку, которую HEAD не увидит.
    $tmpPackFile = Join-Path $env:TEMP 'silverfishyr-download-check.mrpack'
    & curl.exe -sS -o $tmpPackFile $checkUrl
    $gotHash = (Get-FileHash $tmpPackFile -Algorithm SHA256).Hash.ToLowerInvariant()
    Remove-Item $tmpPackFile -Force -ErrorAction SilentlyContinue
    if ($gotHash -ne $sha) { throw "sha256 скачанного файла не совпал: $gotHash" }
    Write-Host '      скачал обратно, sha256 совпал' -ForegroundColor DarkGray

    # манифест читаем через curl + UTF-8: Invoke-RestMethod в PS 5.1 ломает кириллицу
    $packUrl = if ($Prerelease) { "$BaseUrl/rc/$Version/pack.json" } else { "$BaseUrl/pack.json" }
    $tmpPack = Join-Path $env:TEMP "silverfishyr-pack-check.json"
    & curl.exe -sS -o $tmpPack $packUrl
    $servedPack = [IO.File]::ReadAllText($tmpPack, [Text.Encoding]::UTF8) | ConvertFrom-Json
    Remove-Item $tmpPack -Force -ErrorAction SilentlyContinue
    if ($servedPack.version -ne $Version) { throw "На сервере версия $($servedPack.version), ожидалась $Version" }

    Write-Host ''
    Write-Host "Готово: Silverfishyr $Version" -ForegroundColor Green
    Write-Host "  ссылка для Prism: $manifestUrl" -ForegroundColor Green
    Write-Host "  размер: $size байт, sha256: $sha" -ForegroundColor DarkGray
    if (-not $Prerelease) {
        Write-Host '  Prism: правой кнопкой по инстансу -> Изменить -> Modrinth -> Update Pack' -ForegroundColor DarkGray
    }
} finally {
    Pop-Location
}
