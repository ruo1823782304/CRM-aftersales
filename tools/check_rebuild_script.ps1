# Run: pwsh -NoProfile -File tools/check_rebuild_script.ps1
# Fake Maven/npm commands exercise the BAT without building or starting services.
$ErrorActionPreference = 'Stop'
$source = Join-Path $PSScriptRoot '../1打包与启动/一键重新构建.bat'
$testRoot = Join-Path ([IO.Path]::GetTempPath()) ('crm rebuild check-' + [guid]::NewGuid().ToString('N'))
$savedPath = $env:PATH
$savedLog = $env:CRM_REBUILD_CHECK_LOG
$utf8 = [Text.UTF8Encoding]::new($false)
try {
    New-Item -ItemType Directory -Path "$testRoot/1打包与启动", "$testRoot/frontend/node_modules", "$testRoot/RuoYi-Vue-master", "$testRoot/bin" -Force | Out-Null
    Copy-Item -LiteralPath $source -Destination "$testRoot/1打包与启动/一键重新构建.bat"
    Set-Content -LiteralPath "$testRoot/frontend/package.json" -Value '{}'
    Set-Content -LiteralPath "$testRoot/RuoYi-Vue-master/pom.xml" -Value '<project />'
    $env:PATH = "$testRoot/bin;$savedPath"
    $env:CRM_REBUILD_CHECK_LOG = "$testRoot/commands.log"
    foreach ($case in @(@{ Backend = 0; Frontend = 0 }, @{ Backend = 2; Frontend = 0 }, @{ Backend = 0; Frontend = 3 })) {
        foreach ($tool in @('mvn', 'npm')) {
            $code = if ($tool -eq 'mvn') { $case.Backend } else { $case.Frontend }
            $fake = "@echo off`r`necho $tool %*>>`"%CRM_REBUILD_CHECK_LOG%`"`r`necho %CD%>>`"%CRM_REBUILD_CHECK_LOG%`"`r`nexit /b $code`r`n"
            [IO.File]::WriteAllText("$testRoot/bin/$tool.cmd", $fake, $utf8)
        }
        Remove-Item -LiteralPath $env:CRM_REBUILD_CHECK_LOG -ErrorAction SilentlyContinue
        $command = 'call "' + "$testRoot/1打包与启动/一键重新构建.bat" + '" <nul'
        $output = (& $env:ComSpec /d /c $command | Out-String)
        $result = $LASTEXITCODE
        $expected = if ($case.Backend -eq 0 -and $case.Frontend -eq 0) { 0 } else { 1 }
        if ($result -ne $expected) { throw "Unexpected exit code $result (expected $expected): $output" }
        $commands = Get-Content -LiteralPath $env:CRM_REBUILD_CHECK_LOG -Encoding UTF8
        if ($commands[0] -ne 'mvn clean package -DskipTests' -or $commands[1] -ne "$testRoot\RuoYi-Vue-master") {
            throw "Incorrect backend command or working directory: $commands"
        }
        if ($case.Backend -ne 0) {
            if ($commands.Count -ne 2) { throw 'Frontend must not run after backend failure' }
        } elseif ($commands.Count -ne 4 -or $commands[2] -ne 'npm run build' -or $commands[3] -ne "$testRoot\frontend") {
            throw "Incorrect frontend command or working directory: $commands"
        }
    }
    Write-Host 'PASS: build order, arguments, directories with spaces, success, backend failure, frontend failure'
} finally {
    $env:PATH = $savedPath
    $env:CRM_REBUILD_CHECK_LOG = $savedLog
    $resolved = [IO.Path]::GetFullPath($testRoot)
    $tempPrefix = [IO.Path]::GetFullPath([IO.Path]::GetTempPath()).TrimEnd('\') + '\'
    if (-not $resolved.StartsWith($tempPrefix, [StringComparison]::OrdinalIgnoreCase) -or [IO.Path]::GetFileName($resolved) -notmatch '^crm rebuild check-[a-f0-9]{32}$') {
        throw "Refusing cleanup outside the temporary check directory: $resolved"
    }
    if (Test-Path -LiteralPath $resolved) { Remove-Item -LiteralPath $resolved -Recurse -Force }
}
