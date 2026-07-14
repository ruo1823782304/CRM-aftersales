@echo off
setlocal EnableExtensions
cd /d "%~dp0"
title CRM Incremental Patch Builder

echo.
echo ========================================
echo       CRM Incremental Patch Builder
echo ========================================
echo.
set /p "PATCH_VERSION=Patch version (example 20260715-01): "
if not defined PATCH_VERSION goto INPUT_ERROR
set /p "PATCH_SUMMARY=Release summary: "
if not defined PATCH_SUMMARY goto INPUT_ERROR

echo.
echo Building patch. Please wait...
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\release\Build-CrmPatch.ps1" -Version "%PATCH_VERSION%" -Summary "%PATCH_SUMMARY%"
set "RESULT=%ERRORLEVEL%"

echo.
if not "%RESULT%"=="0" (
  echo PATCH BUILD FAILED. See the error above.
) else (
  echo PATCH BUILD SUCCEEDED.
  echo Output folder: %~dp0release\patches
)
echo.
pause
exit /b %RESULT%

:INPUT_ERROR
echo.
echo Version and summary are required.
echo.
pause
exit /b 2
