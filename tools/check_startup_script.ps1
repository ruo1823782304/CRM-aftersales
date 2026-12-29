$ErrorActionPreference = 'Stop'
$scriptPath = Join-Path $PSScriptRoot '../启动！/一键启动脚本.bat'
$source = Get-Content -LiteralPath $scriptPath -Raw -Encoding UTF8
if ($source.Contains('```')) { throw 'BAT must not contain Markdown fences' }
$titleIndex = $source.IndexOf('title CRM')
if ($titleIndex -lt 0) { throw 'Missing startup configuration section' }
$setup = $source.Substring(0, $titleIndex)
if ($setup -notmatch 'CRM_DB_PASSWORD') { throw 'Missing database environment setup' }
if ($source -notmatch 'start .*cmd /k "java -jar ruoyi-admin\\target\\ruoyi-admin.jar"') {
    throw 'Backend must inherit the configured environment'
}

# Only run environment setup and a child CMD; never start services or build artifacts.
$checkDirectory = Join-Path ([IO.Path]::GetTempPath()) ('crm-startup-check-' + [guid]::NewGuid().ToString('N'))
[IO.Directory]::CreateDirectory($checkDirectory) | Out-Null
$savedUsername = $env:CRM_DB_USERNAME
$savedPassword = $env:CRM_DB_PASSWORD
try {
    $probePath = Join-Path $checkDirectory 'probe.bat'
    [IO.File]::WriteAllText($probePath, "@echo off`r`nif not `"%CRM_DB_USERNAME%`"==`"%~1`" exit /b 1`r`nif not `"%CRM_DB_PASSWORD%`"==`"%~2`" exit /b 2`r`nexit /b 0`r`n", [Text.Encoding]::ASCII)
    $runnerPath = Join-Path $checkDirectory 'check.bat'
    $runner = $setup + "`r`ncmd /d /c call `"$probePath`" %1 %2`r`nexit /b %errorlevel%`r`n"
    [IO.File]::WriteAllText($runnerPath, ($runner -replace '\r?\n', "`r`n"), [Text.UTF8Encoding]::new($false))
    $env:CRM_DB_USERNAME = $null
    $env:CRM_DB_PASSWORD = $null
    & $env:ComSpec /d /c "call `"$runnerPath`" root 8888"
    if ($LASTEXITCODE -ne 0) { throw 'Default database credentials were not inherited by child CMD' }
    $env:CRM_DB_USERNAME = 'custom_user'
    $env:CRM_DB_PASSWORD = 'custom_password'
    & $env:ComSpec /d /c "call `"$runnerPath`" custom_user custom_password"
    if ($LASTEXITCODE -ne 0) { throw 'Existing database credentials were overwritten' }
    if ($source -notmatch 'http://localhost:3000/' -or $source -notmatch 'nginx.exe -s reload') {
        throw 'Missing port 3000 URL or Nginx configuration reload'
    }
    $urlCommand = [regex]::Match($source, '(?m)^powershell.exe -NoProfile -Command "(.*)"\r?$').Groups[1].Value
    if (-not $urlCommand) { throw 'Missing LAN URL command' }
    $urlBlock = [scriptblock]::Create($urlCommand)
    function Get-NetIPConfiguration { $testAdapters }
    $testAdapters = @(
        @{ IPv4DefaultGateway = '192.168.1.1'; NetAdapter = @{ Status = 'Up' }; IPv4Address = @{ IPAddress = '192.168.1.190' } },
        @{ IPv4DefaultGateway = '10.0.0.1'; NetAdapter = @{ Status = 'Up' }; IPv4Address = @{ IPAddress = '10.0.0.5' } },
        @{ IPv4DefaultGateway = '192.168.1.1'; NetAdapter = @{ Status = 'Up' }; IPv4Address = @{ IPAddress = '192.168.1.190' } },
        @{ IPv4DefaultGateway = '172.16.0.1'; NetAdapter = @{ Status = 'Down' }; IPv4Address = @{ IPAddress = '172.16.0.2' } },
        @{ IPv4DefaultGateway = $null; NetAdapter = @{ Status = 'Up' }; IPv4Address = @{ IPAddress = '172.20.0.2' } }
    )
    $urls = @(& $urlBlock 6>&1 | ForEach-Object { "$_" })
    if ($urls.Count -ne 2 -or $urls[0] -notmatch 'http://10.0.0.5:3000/' -or $urls[1] -notmatch 'http://192.168.1.190:3000/') {
        throw 'LAN links must use active gateways, remove duplicates and include port 3000'
    }
    $testAdapters = @()
    if ((& $urlBlock 6>&1 | Out-String) -notmatch '未检测到') { throw 'Missing offline network hint' }
    Write-Host 'PASS: credentials, port 3000, LAN links, multiple/offline adapters, Nginx reload'
} finally {
    $env:CRM_DB_USERNAME = $savedUsername
    $env:CRM_DB_PASSWORD = $savedPassword
    # Delete only the two temporary files created by this check.
    Remove-Item -LiteralPath (Join-Path $checkDirectory 'probe.bat'), (Join-Path $checkDirectory 'check.bat') -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $checkDirectory
}
