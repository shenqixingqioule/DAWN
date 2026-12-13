param([string]$OutDir = '')

# 组装可直接托管的静态站点（不需要 Node）：
#   powershell -NoProfile -ExecutionPolicy Bypass -File ai\tools\make-dist.ps1
# 产物：ai\dist\（目录）与 ai\dist.zip（可直接拖到 Netlify Drop / Cloudflare Pages）

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$dist = if ($OutDir) { [System.IO.Path]::GetFullPath($OutDir) } else { Join-Path $root 'dist' }

if (Test-Path -LiteralPath $dist) { Remove-Item -LiteralPath $dist -Recurse -Force }
New-Item -ItemType Directory -Path $dist -Force | Out-Null

foreach ($file in @('index.html', 'app.js', 'worker.js', 'styles.css')) {
    Copy-Item -LiteralPath (Join-Path $root "web\$file") -Destination $dist -Force
}

New-Item -ItemType Directory -Path (Join-Path $dist 'data') -Force | Out-Null
Copy-Item -LiteralPath (Join-Path $root 'web\data\remote.json') -Destination (Join-Path $dist 'data\remote.json') -Force

$github = Join-Path $root 'data\github'
if (Test-Path -LiteralPath $github) {
    Copy-Item -LiteralPath $github -Destination (Join-Path $dist 'data\github') -Recurse -Force
}

$zip = "$dist.zip"
if (Test-Path -LiteralPath $zip) { Remove-Item -LiteralPath $zip -Force }
Compress-Archive -Path (Join-Path $dist '*') -DestinationPath $zip -Force

$size = [math]::Round(((Get-ChildItem $dist -Recurse -File | Measure-Object Length -Sum).Sum / 1MB), 2)
$zipSize = [math]::Round(((Get-Item $zip).Length / 1MB), 2)

Write-Host ""
Write-Host "  静态站点已生成"
Write-Host "  目录: $dist（$size MB）"
Write-Host "  压缩包: $zip（$zipSize MB）"
Write-Host ""
Write-Host "  本地验证（不需要 Node）："
Write-Host "    powershell -ExecutionPolicy Bypass -File ai\web\serve-np.ps1 -Port 8099 -Root ai\dist"
Write-Host ""
Write-Host "  云端部署：把 dist 文件夹或 dist.zip 拖到 https://app.netlify.com/drop"
Write-Host ""
