$ErrorActionPreference = 'Stop'
& node scripts/check-current.cjs check_java_module_boundaries.py check-module-menu.cjs check-employee-analysis.cjs
if ($LASTEXITCODE -ne 0) { throw "Employee source regression failed" }
$out = 'tmp/employee-analysis-check'
New-Item -ItemType Directory -Force -Path "$out/system", "$out/framework", "$out/admin" | Out-Null
$libs = @(Get-ChildItem -LiteralPath 'tmp/record-sort-check/lib' -Filter '*.jar' | Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName)
$sys = 'RuoYi-Vue-master/ruoyi-system'
$systemCp = (@("$out/system", "$sys/target/classes", 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
$sources = @('service/impl/CrmCompletedServiceImpl.java','service/impl/CrmForecastServiceImpl.java','service/impl/CrmWeeklyReportServiceImpl.java','service/CrmSignForecastService.java','mapper/CrmWeeklyTrendMapper.java') | ForEach-Object { "$sys/src/main/java/com/ruoyi/system/$_" }
$sources += "$sys/src/test/java/com/ruoyi/system/service/impl/CrmEmployeeAnalysisTest.java"
& javac -encoding UTF-8 -proc:none -cp $systemCp -sourcepath "$sys/src/main/java" -d "$out/system" @sources
if ($LASTEXITCODE -ne 0) { throw 'System isolated compilation failed' }
& java '-Dfile.encoding=UTF-8' -ea -cp $systemCp com.ruoyi.system.service.impl.CrmEmployeeAnalysisTest
if ($LASTEXITCODE -ne 0) { throw 'Employee scope regression failed' }
$frameworkCp = @("$out/framework", $systemCp, 'RuoYi-Vue-master/ruoyi-framework/target/classes') -join ';'
& javac -encoding UTF-8 -proc:none -cp $frameworkCp -d "$out/framework" 'RuoYi-Vue-master/ruoyi-framework/src/main/java/com/ruoyi/framework/config/ResourcesConfig.java' 'RuoYi-Vue-master/ruoyi-framework/src/test/java/com/ruoyi/framework/config/CrmModuleAccessTest.java'
if ($LASTEXITCODE -ne 0) { throw 'Framework isolated compilation failed' }
& java '-Dfile.encoding=UTF-8' -ea -cp $frameworkCp com.ruoyi.framework.config.CrmModuleAccessTest
if ($LASTEXITCODE -ne 0) { throw 'Module role regression failed' }
$adminCp = @("$out/admin", $frameworkCp, 'RuoYi-Vue-master/ruoyi-admin/target/classes') -join ';'
& javac -encoding UTF-8 -proc:none -cp $adminCp -d "$out/admin" 'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmForecastController.java'
if ($LASTEXITCODE -ne 0) { throw 'Admin isolated compilation failed' }
