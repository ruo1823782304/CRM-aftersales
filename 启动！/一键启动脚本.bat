```batch
@echo off
chcp 65001 >nul
title CRM 系统启动

echo.
echo ========================================
echo   [1/2] 启动前端（Nginx）
echo ========================================
cd /d D:\nginx
tasklist | findstr nginx.exe >nul 2>&1
if %errorlevel%==0 (
    echo [OK] Nginx 已在运行，跳过启动。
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
cd /d D:\CRM-aftersale\RuoYi-Vue-master
netstat -ano | findstr ":8080 " | findstr LISTENING >nul 2>&1
if %errorlevel%==0 (
    echo [OK] 后端已在运行（8080 端口已被占用），跳过启动。
) else (
    start "CRM 后端（关闭此窗口后端即停）" cmd /k "java -jar ruoyi-admin\target\ruoyi-admin.jar"
    echo [OK] 后端已在独立窗口启动。
    echo      请等待窗口内出现 "Started RuoYiApplication" 字样即就绪（约 20-40 秒）。
)

echo.
echo ========================================
echo   启动完成
echo ========================================
echo   本机访问:   http://localhost/
echo   局域网访问: http://192.168.1.103/
echo.
echo   停止项目: 双击"一键停止.bat"
echo   或关闭"CRM 后端"窗口即停后端，"一键停止.bat"停 Nginx。
echo.
pause
```