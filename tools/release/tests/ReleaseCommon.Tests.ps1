$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '..\ReleaseCommon.ps1')

function Assert-Equal([string]$Expected, [string]$Actual, [string]$Message)
{
    if ($Expected -ne $Actual)
    {
        throw "$Message`nExpected: $Expected`nActual:   $Actual"
    }
}

$temp = Join-Path ([IO.Path]::GetTempPath()) ("crm-release-test-" + [guid]::NewGuid())
New-Item -ItemType Directory -Path $temp | Out-Null

try
{
    Set-Content -LiteralPath (Join-Path $temp 'z.jar') -Value 'z' -NoNewline -Encoding Ascii
    Set-Content -LiteralPath (Join-Path $temp 'a.jar') -Value 'a' -NoNewline -Encoding Ascii
    Set-Content -LiteralPath (Join-Path $temp 'ruoyi-system-3.9.2.jar') -Value 'business' -NoNewline -Encoding Ascii

    $first = Get-DependencyFingerprint -LibDirectory $temp
    Assert-Equal $first (Get-DependencyFingerprint -LibDirectory $temp) 'Fingerprint must be deterministic'
    if ($first -notmatch '^[0-9a-f]{64}$')
    {
        throw 'Fingerprint must be a lowercase SHA-256 value'
    }

    Set-Content -LiteralPath (Join-Path $temp 'ruoyi-system-3.9.2.jar') -Value 'changed-business' -NoNewline -Encoding Ascii
    Assert-Equal $first (Get-DependencyFingerprint -LibDirectory $temp) 'Internal ruoyi JARs must not affect the dependency fingerprint'

    Set-Content -LiteralPath (Join-Path $temp 'a.jar') -Value 'changed-dependency' -NoNewline -Encoding Ascii
    if ($first -eq (Get-DependencyFingerprint -LibDirectory $temp))
    {
        throw 'Third-party changes must alter the dependency fingerprint'
    }

    foreach ($version in @('20260715-01', '20261231-99'))
    {
        if (-not (Test-PatchVersion -Version $version))
        {
            throw "Expected a valid version: $version"
        }
    }
    foreach ($version in @('V5.12', '20260715-1', '2026-07-15-01', '20260715-100'))
    {
        if (Test-PatchVersion -Version $version)
        {
            throw "Expected an invalid version: $version"
        }
    }

    $payload = Join-Path $temp 'payload'
    New-Item -ItemType Directory -Path $payload | Out-Null
    Set-Content -LiteralPath (Join-Path $payload 'one.txt') -Value 'one' -NoNewline -Encoding Ascii
    New-Item -ItemType Directory -Path (Join-Path $payload 'sub') | Out-Null
    Set-Content -LiteralPath (Join-Path $payload 'sub\two.txt') -Value 'two' -NoNewline -Encoding Ascii
    $checksums = Join-Path $payload 'checksums.sha256'
    Write-ChecksumsFile -Root $payload -OutputFile $checksums
    $rows = Get-Content -LiteralPath $checksums
    if ($rows.Count -ne 2 -or ($rows -join "`n") -notmatch 'sub/two\.txt')
    {
        throw 'Checksum manifest must contain two normalized payload paths and exclude itself'
    }
    if ([IO.File]::ReadAllBytes($checksums) -contains 13)
    {
        throw 'Checksum manifest must use LF line endings for CentOS'
    }

    Write-Host 'ReleaseCommon.Tests.ps1: PASS'
}
finally
{
    Remove-Item -LiteralPath $temp -Recurse -Force
}
