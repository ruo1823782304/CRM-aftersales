param([string]$LibDirectory)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    & node scripts/check-record-sort.cjs
    if ($LASTEXITCODE -ne 0) { throw 'Frontend record sort check failed' }
    $checkDir = Join-Path $repo 'tmp/record-sort-check'
    New-Item -ItemType Directory -Path $checkDir -Force | Out-Null
    if (-not $LibDirectory) {
        $LibDirectory = Join-Path $checkDir 'lib'
        New-Item -ItemType Directory -Path $LibDirectory -Force | Out-Null
        $jarPath = Join-Path $repo 'RuoYi-Vue-master/ruoyi-admin/target/ruoyi-admin.jar'
        if (-not (Test-Path -LiteralPath $jarPath)) { throw 'Build the backend first, or pass -LibDirectory with the existing backend dependency jars.' }
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        $jar = [System.IO.Compression.ZipFile]::OpenRead($jarPath)
        try {
            foreach ($entry in $jar.Entries) {
                if ($entry.FullName.StartsWith('BOOT-INF/lib/') -and $entry.Name.EndsWith('.jar')) {
                    [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, (Join-Path $LibDirectory $entry.Name), $true)
                }
            }
        } finally { $jar.Dispose() }
    }
    $LibDirectory = (Resolve-Path -LiteralPath $LibDirectory).Path
    $classpath = "$checkDir;RuoYi-Vue-master/ruoyi-system/target/classes;RuoYi-Vue-master/ruoyi-common/target/classes;$LibDirectory/*"
    $sources = @(
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/utils/CrmRecordSort.java',
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/domain/CrmPatchAnomaly.java',
        'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/utils/CrmRecordSortTest.java'
    )
    & javac -encoding UTF-8 -cp $classpath -d $checkDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Record sort targeted compilation failed' }
    & java '-Dfile.encoding=UTF-8' -cp $classpath com.ruoyi.system.utils.CrmRecordSortTest $repo
    if ($LASTEXITCODE -ne 0) { throw 'Backend record sort check failed' }
} finally { Pop-Location }
