@echo off
setlocal
cd /d "%~dp0\.."
if "%PORT%"=="" set PORT=18080
chcp 65001 >nul
if not exist "target\lingdi-engine-0.1.0.jar" (
  echo 未找到 target\lingdi-engine-0.1.0.jar，请先执行 mvn -q -DskipTests package
  exit /b 1
)
java -Dfile.encoding=UTF-8 -jar target\lingdi-engine-0.1.0.jar --server.port=%PORT%
