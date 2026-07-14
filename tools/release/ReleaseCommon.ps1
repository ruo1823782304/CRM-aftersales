Set-StrictMode -Version Latest

function Test-PatchVersion
{
    param([Parameter(Mandatory = $true)][string]$Version)
    return $Version -match '^\d{8}-\d{2}$'
}

function Get-Sha256
{
    param([Parameter(Mandatory = $true)][string]$Path)
    return (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToLowerInvariant()
}

function Get-DependencyFingerprint
{
    param([Parameter(Mandatory = $true)][string]$LibDirectory)

    if (-not (Test-Path -LiteralPath $LibDirectory -PathType Container))
    {
        throw "Dependency directory does not exist: $LibDirectory"
    }

    [string[]]$names = @(Get-ChildItem -LiteralPath $LibDirectory -File -Filter '*.jar' |
        Where-Object { $_.Name -notlike 'ruoyi-*.jar' } |
        Select-Object -ExpandProperty Name)
    [Array]::Sort($names, [StringComparer]::Ordinal)
    $lines = $names | ForEach-Object {
        "$(Get-Sha256 -Path (Join-Path $LibDirectory $_))  $_`n"
    }

    $bytes = [Text.Encoding]::UTF8.GetBytes(($lines -join ''))
    $sha = [Security.Cryptography.SHA256]::Create()
    try
    {
        return (($sha.ComputeHash($bytes) | ForEach-Object { $_.ToString('x2') }) -join '')
    }
    finally
    {
        $sha.Dispose()
    }
}

function Write-ChecksumsFile
{
    param(
        [Parameter(Mandatory = $true)][string]$Root,
        [Parameter(Mandatory = $true)][string]$OutputFile
    )

    $rootFull = [IO.Path]::GetFullPath($Root).TrimEnd([IO.Path]::DirectorySeparatorChar)
    $outputFull = [IO.Path]::GetFullPath($OutputFile)
    $rows = Get-ChildItem -LiteralPath $rootFull -File -Recurse |
        Where-Object { [IO.Path]::GetFullPath($_.FullName) -ne $outputFull } |
        Sort-Object -Property FullName |
        ForEach-Object {
            $relative = $_.FullName.Substring($rootFull.Length).TrimStart([IO.Path]::DirectorySeparatorChar).Replace('\', '/')
            "$(Get-Sha256 -Path $_.FullName)  $relative"
        }

    $content = if ($rows.Count -gt 0) { ($rows -join "`n") + "`n" } else { '' }
    [IO.File]::WriteAllText($outputFull, $content, [Text.UTF8Encoding]::new($false))
}

function Assert-Command
{
    param([Parameter(Mandatory = $true)][string]$Name)
    if (-not (Get-Command $Name -ErrorAction SilentlyContinue))
    {
        throw "Required command is missing: $Name"
    }
}
