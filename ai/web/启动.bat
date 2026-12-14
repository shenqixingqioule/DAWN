@echo off
chcp 65001 >nul
cd /d "%~dp0"

where node >nul 2>nul
if errorlevel 1 (
  echo [错误] 未找到 Node.js，请先安装 Node.js 18 或更高版本。
  pause
  exit /b 1
)

echo 正在启动 Mindustry 资料库：http://127.0.0.1:8099/
start "" node serve.js 8099
timeout /t 2 >nul
start "" http://127.0.0.1:8099/
