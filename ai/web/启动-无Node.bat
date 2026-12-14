@echo off
chcp 65001 >nul
cd /d "%~dp0"

echo 正在以“免安装模式”启动 Mindustry 资料库（不需要 Node.js）...
start "" powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0serve-np.ps1" -Port 8099
timeout /t 2 >nul
start "" http://127.0.0.1:8099/
