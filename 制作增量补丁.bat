@echo off
chcp 65001 >nul
title CRM 增量补丁制作

set /p PATCH_VERSION=请输入版本号（例如 20260715-01）：
set /p PATCH_SUMMARY=请输入一行更新说明：

powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\release\Build-CrmPatch.ps1" -Version "%PATCH_VERSION%" -Summary "%PATCH_SUMMARY%"
if errorlevel 1 (
  echo.
  echo 补丁制作失败，请查看上方错误。
  pause
  exit /b 1
)

echo.
echo 补丁位于 release\patches\ 目录。
pause
