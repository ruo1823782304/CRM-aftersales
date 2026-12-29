[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$Version,
    [Parameter(Mandatory = $true)][string]$Summary,
    [switch]$DependencyUpdate,
    [switch]$InitializeDependencyBaseline,
    [switch]$ForceDirty,
    [switch]$KeepWork
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$repo = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..\..')).Path
. (Join-Path $PSScriptRoot 'ReleaseCommon.ps1')

if (-not (Test-PatchVersion -Version $Version))
{
    throw 'Patch version must use YYYYMMDD-NN, for example 20260715-01'
}
if ([string]::IsNullOrWhiteSpace($Summary))
{
    throw 'Release summary cannot be empty'
}
foreach ($tool in @('java', 'mvn', 'npm', 'git', 'tar', 'python'))
{
    Assert-Command -Name $tool
}

$work = Join-Path $repo "release\work\$Version"
$payload = Join-Path $work 'payload'
$output = Join-Path $repo 'release\patches'
$archive = Join-Path $output "patch-$Version.tar.gz"
$sidecar = Join-Path $output "patch-$Version.sha256"
$baselineFile = Join-Path $PSScriptRoot 'dependency-baseline.sha256'
$success = $false

function Write-Utf8NoBom
{
    param([string]$Path, [string]$Content)
    [IO.File]::WriteAllText($Path, $Content, [Text.UTF8Encoding]::new($false))
}

function Copy-DirectoryContent
{
    param([string]$Source, [string]$Destination)
    New-Item -ItemType Directory -Path $Destination -Force | Out-Null
    Get-ChildItem -LiteralPath $Source -Force | ForEach-Object {
        Copy-Item -LiteralPath $_.FullName -Destination $Destination -Recurse -Force
    }
}

function New-TarGzipFromDirectory
{
    param([string]$Source, [string]$Destination)
    $entries = @(Get-ChildItem -LiteralPath $Source -Force | Select-Object -ExpandProperty Name)
    if ($entries.Count -eq 0)
    {
        throw "Cannot archive an empty directory: $Source"
    }
    for ($attempt = 1; $attempt -le 2; $attempt++)
    {
        Remove-Item -LiteralPath $Destination -Force -ErrorAction SilentlyContinue
        & tar -czf $Destination -C $Source @entries
        if ($LASTEXITCODE -eq 0)
        {
            return
        }
        if ($attempt -lt 2)
        {
            Write-Host 'Archive input changed during packaging; retrying once...' -ForegroundColor Yellow
            Start-Sleep -Seconds 1
        }
    }
    throw "Archive creation failed after retry: $Destination"
}

try
{
    # Fail before building if the published catalog and either migration source drift apart.
    & python (Join-Path $repo 'scripts\check_field_schema.py')
    if ($LASTEXITCODE -ne 0) { throw 'Field configuration schema check failed; patch was not built' }

    Remove-Item -LiteralPath $work -Recurse -Force -ErrorAction SilentlyContinue
    New-Item -ItemType Directory -Path $payload, $output -Force | Out-Null

    $dirtyRows = @(& git -C $repo status --porcelain)
    if ($LASTEXITCODE -ne 0)
    {
        throw 'Cannot read Git worktree status'
    }
    $gitDirty = $dirtyRows.Count -gt 0
    if ($gitDirty -and -not $ForceDirty)
    {
        $buildInputRows = @($dirtyRows | Where-Object {
            $path = $_.Substring(3).Trim('"')
            $path -match '^(02_crm_schema\.sql|03_crm_init_data\.sql|RuoYi-Vue-master/|frontend/)'
        })
        Write-Host 'The build inputs contain uncommitted changes:' -ForegroundColor Yellow
        $buildInputRows | ForEach-Object { Write-Host "  $_" }
        $notPackagedCount = $dirtyRows.Count - $buildInputRows.Count
        if ($notPackagedCount -gt 0)
        {
            Write-Host "$notPackagedCount other documentation, tool, or output paths are not shown and are not copied." -ForegroundColor DarkGray
        }
        Write-Host 'Package scope: compiled backend, frontend dist, 02/03 SQL, manifest, and release notes.' -ForegroundColor Cyan
        Write-Host 'PRD, Word/PDF files, output/doc, and other project documents are NOT copied into the patch.' -ForegroundColor Cyan
        $answer = Read-Host 'Build the patch from the current source code? (y/N)'
        if ($answer -notin @('y', 'Y'))
        {
            throw 'Patch build cancelled by user'
        }
    }

    Write-Host '[1/6] Building and testing backend...'
    Push-Location (Join-Path $repo 'RuoYi-Vue-master')
    try
    {
        & mvn -pl ruoyi-admin -am clean package
        if ($LASTEXITCODE -ne 0) { throw 'Backend build or tests failed' }
    }
    finally
    {
        Pop-Location
    }

    Write-Host '[2/6] Building frontend...'
    Push-Location (Join-Path $repo 'frontend')
    try
    {
        & npm run build
        if ($LASTEXITCODE -ne 0) { throw 'Frontend build failed' }
    }
    finally
    {
        Pop-Location
    }

    $fatJar = Join-Path $repo 'RuoYi-Vue-master\ruoyi-admin\target\ruoyi-admin.jar'
    $frontendDist = Join-Path $repo 'frontend\dist'
    $schemaSql = Join-Path $repo '02_crm_schema.sql'
    $initSql = Join-Path $repo '03_crm_init_data.sql'
    foreach ($required in @($fatJar, $frontendDist, $schemaSql, $initSql))
    {
        if (-not (Test-Path -LiteralPath $required)) { throw "Required build artifact is missing: $required" }
    }

    Write-Host '[3/6] Extracting Spring Boot runtime...'
    $extracted = Join-Path $work 'extracted'
    & java '-Djarmode=tools' -jar $fatJar extract --destination $extracted
    if ($LASTEXITCODE -ne 0) { throw 'Spring Boot runtime extraction failed' }
    $applicationJar = Join-Path $extracted 'ruoyi-admin.jar'
    $extractedLib = Join-Path $extracted 'lib'
    if (-not (Test-Path -LiteralPath $applicationJar -PathType Leaf) -or -not (Test-Path -LiteralPath $extractedLib -PathType Container))
    {
        throw 'Extracted runtime is missing ruoyi-admin.jar or lib/'
    }

    $fingerprint = Get-DependencyFingerprint -LibDirectory $extractedLib
    if ($InitializeDependencyBaseline)
    {
        Write-Utf8NoBom -Path $baselineFile -Content ($fingerprint + "`n")
    }
    if (-not (Test-Path -LiteralPath $baselineFile -PathType Leaf))
    {
        throw 'Dependency baseline is missing; run once with -InitializeDependencyBaseline'
    }
    $baseline = (Get-Content -LiteralPath $baselineFile -Raw).Trim()
    if (-not $DependencyUpdate -and $fingerprint -ne $baseline)
    {
        throw 'Third-party dependencies changed; use -DependencyUpdate to build a dependency update package'
    }

    Write-Host '[4/6] Assembling patch payload...'
    $backendRoot = Join-Path $payload 'backend'
    $backendLib = Join-Path $backendRoot 'lib'
    $frontendRoot = Join-Path $payload 'frontend'
    $sqlRoot = Join-Path $payload 'sql'
    New-Item -ItemType Directory -Path $backendLib, $frontendRoot, $sqlRoot -Force | Out-Null
    Copy-Item -LiteralPath $applicationJar -Destination (Join-Path $backendRoot 'ruoyi-admin.jar') -Force
    if ($DependencyUpdate)
    {
        Copy-DirectoryContent -Source $extractedLib -Destination $backendLib
    }
    else
    {
        $internalJars = @(Get-ChildItem -LiteralPath $extractedLib -File -Filter 'ruoyi-*.jar')
        if ($internalJars.Count -eq 0) { throw 'No internal ruoyi modules were found in the extracted runtime' }
        $internalJars | ForEach-Object { Copy-Item -LiteralPath $_.FullName -Destination $backendLib -Force }
    }

    $frontendArchive = Join-Path $frontendRoot 'dist.tar.gz'
    New-TarGzipFromDirectory -Source $frontendDist -Destination $frontendArchive
    Copy-Item -LiteralPath $schemaSql -Destination (Join-Path $sqlRoot '02_crm_schema.sql') -Force
    Copy-Item -LiteralPath $initSql -Destination (Join-Path $sqlRoot '03_crm_init_data.sql') -Force
    Write-Utf8NoBom -Path (Join-Path $payload 'release-notes.txt') -Content ($Summary.Trim() + "`n")

    $gitCommit = (& git -C $repo rev-parse HEAD).Trim()
    if ($LASTEXITCODE -ne 0) { throw 'Cannot read Git commit hash' }
    $manifest = [ordered]@{
        formatVersion = 1
        patchVersion = $Version
        patchType = $(if ($DependencyUpdate) { 'dependency-update' } else { 'normal' })
        createdAt = [DateTimeOffset]::Now.ToString('o')
        gitCommit = $gitCommit
        gitDirty = $gitDirty
        dependencyFingerprint = $fingerprint
        database = [ordered]@{
            schemaSha256 = Get-Sha256 -Path $schemaSql
            initDataSha256 = Get-Sha256 -Path $initSql
        }
        summary = $Summary.Trim()
    }
    $manifestJson = $manifest | ConvertTo-Json -Depth 5
    Write-Utf8NoBom -Path (Join-Path $payload 'manifest.json') -Content ($manifestJson + "`n")
    Write-ChecksumsFile -Root $payload -OutputFile (Join-Path $payload 'checksums.sha256')

    Write-Host '[5/6] Archiving and verifying patch...'
    Remove-Item -LiteralPath $archive, $sidecar -Force -ErrorAction SilentlyContinue
    New-TarGzipFromDirectory -Source $payload -Destination $archive
    Write-Utf8NoBom -Path $sidecar -Content ("$(Get-Sha256 -Path $archive)  $(Split-Path $archive -Leaf)`n")

    $manifestTool = Join-Path $repo 'deploy\incremental\manifest_tool.py'
    & python $manifestTool validate-archive $archive
    if ($LASTEXITCODE -ne 0) { throw 'Patch archive path validation failed' }
    $verify = Join-Path $work 'verify'
    New-Item -ItemType Directory -Path $verify -Force | Out-Null
    & tar -xzf $archive -C $verify
    if ($LASTEXITCODE -ne 0) { throw 'Patch verification extraction failed' }
    & python $manifestTool validate-archive (Join-Path $verify 'frontend\dist.tar.gz')
    if ($LASTEXITCODE -ne 0) { throw 'Frontend archive path validation failed' }
    foreach ($row in Get-Content -LiteralPath (Join-Path $verify 'checksums.sha256'))
    {
        if ($row -notmatch '^([0-9a-f]{64})  (.+)$') { throw "Invalid checksum row: $row" }
        $expected = $Matches[1]
        $relative = $Matches[2].Replace('/', [IO.Path]::DirectorySeparatorChar)
        $target = Join-Path $verify $relative
        if (-not (Test-Path -LiteralPath $target -PathType Leaf)) { throw "Patch file is missing: $relative" }
        $actual = Get-Sha256 -Path $target
        if ($actual -ne $expected) { throw "Patch checksum mismatch: $relative" }
    }

    if ($DependencyUpdate)
    {
        Write-Utf8NoBom -Path $baselineFile -Content ($fingerprint + "`n")
    }

    $sizeMb = [math]::Round((Get-Item -LiteralPath $archive).Length / 1MB, 2)
    Write-Host '[6/6] Patch build completed' -ForegroundColor Green
    Write-Host "Version: $Version"
    Write-Host "Type: $($manifest.patchType)"
    Write-Host "Size: $sizeMb MB"
    Write-Host "Archive: $archive"
    Write-Host "Checksum: $sidecar"
    $success = $true
}
catch
{
    Remove-Item -LiteralPath $archive, $sidecar -Force -ErrorAction SilentlyContinue
    throw
}
finally
{
    if ($success -and -not $KeepWork)
    {
        Remove-Item -LiteralPath $work -Recurse -Force -ErrorAction SilentlyContinue
    }
}
