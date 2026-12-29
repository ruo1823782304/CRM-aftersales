param([string]$LibDirectory, [switch]$Database)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $checkDir = Join-Path $repo 'tmp/ai-dialogue-check'
    New-Item -ItemType Directory -Path $checkDir -Force | Out-Null
    if (-not $LibDirectory) { $LibDirectory = Join-Path $repo 'tmp/record-sort-check/lib' }
    if (-not (Test-Path -LiteralPath $LibDirectory)) {
        $LibDirectory = Join-Path $checkDir 'lib'
        New-Item -ItemType Directory -Path $LibDirectory -Force | Out-Null
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        $jar = [System.IO.Compression.ZipFile]::OpenRead((Join-Path $repo 'RuoYi-Vue-master/ruoyi-admin/target/ruoyi-admin.jar'))
        try {
            foreach ($entry in $jar.Entries) {
                if ($entry.FullName.StartsWith('BOOT-INF/lib/') -and $entry.Name.EndsWith('.jar')) {
                    [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, (Join-Path $LibDirectory $entry.Name), $true)
                }
            }
        } finally { $jar.Dispose() }
    }
    $moduleDirs = Get-ChildItem -LiteralPath 'RuoYi-Vue-master' -Directory | ForEach-Object { Join-Path $_.FullName 'target/classes' }
    $classpath = (@($checkDir) + $moduleDirs + @((Join-Path (Resolve-Path -LiteralPath $LibDirectory).Path '*'))) -join ';'
    $sources = @(Get-ChildItem -LiteralPath 'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/agent' -Filter '*.java' | Select-Object -ExpandProperty FullName)
    $sources += @('RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/CrmExcelDates.java',
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/utils/CrmCompletedTemplateConfig.java',
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/agent/CrmAgentDialogueCheck.java',
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/agent/CrmDataCheckTest.java')
    & javac -encoding UTF-8 -cp $classpath -d $checkDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'AI dialogue targeted compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $classpath com.ruoyi.agent.CrmAgentDialogueCheck
    if ($LASTEXITCODE -ne 0) { throw 'AI dialogue check failed' }
    $dataCheckArguments = @('-Dfile.encoding=UTF-8', '-ea', '-cp', $classpath, 'com.ruoyi.agent.CrmDataCheckTest')
    if ($Database) { $dataCheckArguments += '--database' }
    & java @dataCheckArguments
    if ($LASTEXITCODE -ne 0) { throw 'Deterministic data check failed' }
    & node scripts/check-ai-evidence.cjs
    if ($LASTEXITCODE -ne 0) { throw 'AI evidence presentation check failed' }
} finally { Pop-Location }
