@echo off
setlocal EnableExtensions
chcp 65001 >nul
title CRM 前后端重新构建
for %%I in ("%~dp0..") do set "CRM_HOME=%%~fI"

echo ========================================
echo   CRM 前后端重新构建
echo ========================================
echo 请先关闭正在运行的 CRM 后端窗口，避免 JAR 被占用。
echo 构建完成后，请使用一键启动脚本启动系统。
echo.

for %%T in (java.exe javac.exe node.exe npm.cmd mvn.cmd) do (
    where %%T >nul 2>&1
    if errorlevel 1 (
        echo [错误] 找不到 %%T，请检查 JDK 17、Node.js、Maven 和 PATH 配置。
        goto failed
    )
)
if not exist "%CRM_HOME%\RuoYi-Vue-master\pom.xml" (
    echo [错误] 找不到后端 pom.xml，请将脚本保留在项目的「1打包与启动」目录。
    goto failed
)
if not exist "%CRM_HOME%\frontend\package.json" (
    echo [错误] 找不到前端 package.json，请检查项目目录。
    goto failed
)
if not exist "%CRM_HOME%\frontend\node_modules\" (
    echo [错误] 前端依赖尚未安装，请先在 frontend 目录执行 npm ci 后重试。
    goto failed
)

echo [1/2] 构建后端，请稍候...
pushd "%CRM_HOME%\RuoYi-Vue-master"
if errorlevel 1 goto failed
call mvn.cmd clean package -DskipTests
if errorlevel 1 (
    popd
    echo [错误] 后端构建失败。
    goto failed
)
popd

echo.
echo [2/2] 构建前端，请稍候...
pushd "%CRM_HOME%\frontend"
if errorlevel 1 goto failed
call npm.cmd run build
if errorlevel 1 (
    popd
    echo [错误] 前端构建失败。
    goto failed
)
popd

echo.
echo [成功] 前后端均已重新构建。
echo 后端产物：%CRM_HOME%\RuoYi-Vue-master\ruoyi-admin\target\ruoyi-admin.jar
echo 前端产物：%CRM_HOME%\frontend\dist
echo 请双击同目录的一键启动脚本.bat，启动后在浏览器按 Ctrl+F5 刷新。
pause
exit /b 0

:failed
echo.
echo [失败] 重新构建已中止，请查看上方错误，修复后重新运行。
pause
exit /b 1
