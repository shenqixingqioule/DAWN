# 运行环境自检（Windows，自带 PowerShell 即可执行）
#   powershell -NoProfile -ExecutionPolicy Bypass -File ai\tools\preflight.ps1

$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $PSScriptRoot

function Show([string]$Name, [bool]$Ok, [string]$Detail) {
    $flag = if ($Ok) { '[ OK ]' } else { '[ -- ]' }
    Write-Host ("  {0} {1,-18} {2}" -f $flag, $Name, $Detail)
}

Write-Host ""
Write-Host "  Mindustry 破晓 · 环境自检"
Write-Host "  项目目录: $root"
Write-Host ""

$ps = $PSVersionTable.PSVersion
Show 'PowerShell' ($ps.Major -ge 5) ("版本 " + $ps.ToString())

$java = Get-Command java -ErrorAction SilentlyContinue
Show 'java 运行时' ($null -ne $java) ($(if ($java) { $java.Source } else { '不在 PATH（游戏自带 JRE 仍可运行模组）' }))

$javac = Get-Command javac -ErrorAction SilentlyContinue
Show 'javac 编译器' ($null -ne $javac) ($(if ($javac) { $javac.Source } else { '缺失：仅影响重新编译，不影响运行' }))

$node = Get-Command node -ErrorAction SilentlyContinue
if ($node) {
    try { $nv = (& node --version) 2>$null } catch { $nv = '' }
    Show 'Node.js' $true ($nv + '  ' + $node.Source)
} else {
    Show 'Node.js' $false '缺失：可用免安装 PowerShell 方案或云端'
}

$python = Get-Command python -ErrorAction SilentlyContinue
Show 'Python' ($null -ne $python) ($(if ($python) { $python.Source } else { '可选，仅作为静态服务器备选' }))

$classes = (Get-ChildItem $root -Recurse -Filter *.class -ErrorAction SilentlyContinue | Measure-Object).Count
Show '已编译 class' ($classes -gt 0) ($classes.ToString() + ' 个（已随项目提供）')

$model = Join-Path $root 'model\intent-model.json'
Show '预置模型' (Test-Path -LiteralPath $model) ($(if (Test-Path -LiteralPath $model) { (Get-Item $model).Length.ToString() + ' 字节' } else { '缺失，首次启动会自举训练' }))

$gh = Join-Path $root 'data\github\repos.json'
Show 'GitHub 快照' (Test-Path -LiteralPath $gh) ($(if (Test-Path -LiteralPath $gh) { (Get-Item $gh).Length.ToString() + ' 字节' } else { '缺失，可运行采集工具生成' }))

$port = 8099
$free = $true
try {
    $l = New-Object System.Net.Sockets.TcpListener([System.Net.IPAddress]::Loopback, $port)
    $l.Start()
    $l.Stop()
} catch { $free = $false }
Show "端口 $port" $free ($(if ($free) { '可用' } else { '被占用：可能已有实例在运行' }))

$browsers = @()
foreach ($p in @(
    "$env:ProgramFiles\Google\Chrome\Application\chrome.exe",
    "${env:ProgramFiles(x86)}\Google\Chrome\Application\chrome.exe",
    "${env:ProgramFiles(x86)}\Microsoft\Edge\Application\msedge.exe",
    "$env:ProgramFiles\Microsoft\Edge\Application\msedge.exe"
)) {
    if (Test-Path -LiteralPath $p) { $browsers += (Split-Path $p -Leaf) }
}
Show '浏览器' ($browsers.Count -gt 0) ($(if ($browsers.Count) { ($browsers -join ', ') } else { '未检测到 Chrome/Edge' }))

Write-Host ""
Write-Host "  结论"
Write-Host "  ------------------------------------------------------------"
Write-Host "  1. 游戏内 AI：看 class 与 model 两项。均为 OK 时，安装模组即可运行，"
Write-Host "     不需要 javac，也不需要 Node（Mindustry 自带 JRE）。"
Write-Host "  2. 资料库页面：优先运行 ai\web\启动-无Node.bat（纯 PowerShell 服务，"
Write-Host "     无需 Node）；也可以双击 启动.bat 使用 Node 版。"
Write-Host "  3. 重新编译 Java：javac 缺失时，下载便携版 JDK 解压后直接用其 bin\javac.exe。"
Write-Host "  4. GitHub 采集：Node 缺失时，用 GitHub Actions 或在线 IDE 运行采集脚本。"
Write-Host ""
