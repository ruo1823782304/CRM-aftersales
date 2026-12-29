@echo off
setlocal
chcp 65001 >nul
rem 双击启动不会继承其他 PowerShell 窗口的 $env 设置。
if not defined CRM_DB_USERNAME set "CRM_DB_USERNAME=root"
if not defined CRM_DB_PASSWORD set "CRM_DB_PASSWORD=8888"
title CRM 系统启动

for %%I in ("%~dp0..") do set "CRM_HOME=%%~fI"
if not exist "%CRM_HOME%\frontend\dist\index.html" (
    echo [错误] 前端尚未构建，请在 frontend 目录执行 npm run build。
    goto failed
)
if not exist "%CRM_HOME%\RuoYi-Vue-master\ruoyi-admin\target\ruoyi-admin.jar" (
    echo [错误] 后端 JAR 不存在，请先手动执行 mvn clean package -DskipTests。
    goto failed
)
where java >nul 2>&1
if errorlevel 1 (
    echo [错误] 找不到 Java，请安装 JDK 17 并配置 PATH。
    goto failed
)

echo.
echo ========================================
echo   [1/2] 启动前端（Nginx）
echo ========================================
cd /d D:\nginx
if errorlevel 1 goto failed
nginx.exe -t
if errorlevel 1 goto failed
tasklist | findstr nginx.exe >nul 2>&1
if %errorlevel%==0 (
    nginx.exe -s reload
    if errorlevel 1 goto failed
    echo [OK] Nginx 已在运行，已重载配置。
) else (
    start "" nginx.exe
    timeout /t 1 /nobreak >nul
    tasklist | findstr nginx.exe >nul 2>&1
    if errorlevel 1 (
        echo [错误] Nginx 启动失败，请查看 D:\nginx\logs\error.log
        pause
        exit /b 1
    )
    echo [OK] Nginx 已启动。
)

echo.
echo ========================================
echo   [2/2] 启动后端（Spring Boot JAR）
echo ========================================
cd /d "%CRM_HOME%\RuoYi-Vue-master"
if errorlevel 1 goto failed
netstat -ano | findstr ":8080 " | findstr LISTENING >nul 2>&1
if %errorlevel%==0 (
    echo [提示] 8080 端口已被占用，跳过启动。若登录失败，请检查占用进程。
) else (
    start "CRM 后端（关闭此窗口后端即停）" cmd /k "java -jar ruoyi-admin\target\ruoyi-admin.jar"
    echo [提示] 已打开后端窗口，尚需确认启动结果。
    echo      请等待窗口内出现 "Started RuoYiApplication" 字样即就绪（约 20-40 秒）。
)

echo.
echo ========================================
echo   启动命令已执行，请确认后端窗口无报错
echo ========================================
echo   本机访问:   http://localhost:8088/
powershell.exe -NoProfile -Command "$ips = @(Get-NetIPConfiguration | Where-Object { $_.IPv4DefaultGateway -and $_.NetAdapter.Status -eq 'Up' } | ForEach-Object { $_.IPv4Address.IPAddress } | Sort-Object -Unique); if ($ips.Count -eq 0) { Write-Host '  [提示] 未检测到已连接且有网关的局域网，请检查网络。' } else { $ips | ForEach-Object { Write-Host ('  局域网访问: http://' + $_ + ':8088/') } }"
echo.
echo   关闭"CRM 后端"窗口即可停止后端。
echo.
pause
exit /b 0

:failed
echo [错误] 启动中止，请检查上方错误信息。
pause
exit /b 1
