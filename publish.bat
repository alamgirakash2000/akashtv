@echo off
rem Publishes the release in release\ to GitHub. Double-click it when a release is ready.
rem publish.bat --dry-run prints every git and gh command instead of running it.
setlocal
cd /d "%~dp0"
set "PY=%USERPROFILE%\miniforge3\envs\akashtv\python.exe"
if not exist "%PY%" (
    echo Could not find Python in the conda env akashtv.
    pause
    exit /b 1
)
"%PY%" -I tools\release\publish.py %*
set "CODE=%ERRORLEVEL%"
echo.
if /i not "%~1"=="--dry-run" pause
exit /b %CODE%
