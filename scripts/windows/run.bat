@echo off
setlocal
cd /d "%~dp0"
chcp 65001 >nul
if "%PORT%"=="" set "PORT=18080"
title Wanxiang Engine - port %PORT%
set "JAR=__JAR__"
set "JAVA_EXE=%~dp0jre\bin\java.exe"
if not exist "%JAVA_EXE%" (
  where java >nul 2>nul
  if errorlevel 1 (
    echo [Wanxiang] Java 17+ was not found and the bundled jre folder is missing.
    echo Please keep the jre folder next to run.bat, or install Java 17 from https://adoptium.net/ and run again.
    echo.
    pause
    exit /b 1
  )
  set "JAVA_EXE=java"
)
echo [Wanxiang] Starting Wanxiang Engine on http://localhost:%PORT% ...
echo [Wanxiang] The browser will open automatically. Press Ctrl+C to stop the server.
start "" /min cmd /c "timeout /t 3 /nobreak >nul && start http://localhost:%PORT%"
"%JAVA_EXE%" -Dfile.encoding=UTF-8 -jar "%JAR%" --server.port=%PORT%
echo.
echo [Wanxiang] Server stopped.
pause
