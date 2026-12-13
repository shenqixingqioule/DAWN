param([string]$Out = '')

# 生成 iOS 兼容包：去掉 java/main 声明与 ai 目录，只保留纯内容。
# 用法：powershell -ExecutionPolicy Bypass -File ai\tools\build-ios.ps1

$ErrorActionPreference = 'Stop'
$ai = Split-Path $PSScriptRoot -Parent
$modRoot = Split-Path $ai -Parent
$dist = if ($Out) { [System.IO.Path]::GetFullPath($Out) } else { Join-Path $ai 'dist-mobile' }

$manifestPath = Join-Path $modRoot 'mod.hjson'
if (-not (Test-Path -LiteralPath $manifestPath)) {
    Write-Host "找不到 mod.hjson：$manifestPath"
    exit 1
}

$manifest = [System.IO.File]::ReadAllText($manifestPath, [System.Text.Encoding]::UTF8)
$nameMatch = [regex]::Match($manifest, '(?m)^\s*name\s*:\s*(.+?)\s*$')
$modName = if ($nameMatch.Success) { $nameMatch.Groups[1].Value.Trim() } else { 'mod' }

# 去掉 java 与 main 两行（iOS 会拒绝任何 Java 类模组）
$lines = $manifest -split "`r?`n" | Where-Object { $_ -notmatch '^\s*(java|main)\s*:' }
$cleanManifest = ($lines -join "`r`n").TrimEnd() + "`r`n"

if (Test-Path -LiteralPath $dist) { Remove-Item -LiteralPath $dist -Recurse -Force }
$target = Join-Path $dist $modName
New-Item -ItemType Directory -Path $target -Force | Out-Null

$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllText((Join-Path $target 'mod.hjson'), $cleanManifest, $utf8NoBom)

$dirs = @('content', 'bundles', 'sprites', 'sprites-override', 'maps', 'schematics')
$copied = 0
foreach ($dir in $dirs) {
    $source = Join-Path $modRoot $dir
    if (Test-Path -LiteralPath $source) {
        Copy-Item -LiteralPath $source -Destination $target -Recurse -Force
        $copied++
    }
}
$icon = Join-Path $modRoot 'icon.png'
if (Test-Path -LiteralPath $icon) { Copy-Item -LiteralPath $icon -Destination $target -Force }

$zip = Join-Path $ai 'dist-mobile.zip'
if (Test-Path -LiteralPath $zip) { Remove-Item -LiteralPath $zip -Force }
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

# 手动写入 zip，确保条目分隔符是 '/'（iOS 解压工具只认正斜杠）
$zipStream = [System.IO.File]::Open($zip, [System.IO.FileMode]::Create)
$archive = New-Object System.IO.Compression.ZipArchive(
    $zipStream, [System.IO.Compression.ZipArchiveMode]::Create)
try {
    foreach ($file in Get-ChildItem $target -Recurse -File) {
        $relative = $file.FullName.Substring($target.Length + 1).Replace('\', '/')
        $entry = $archive.CreateEntry($relative, [System.IO.Compression.CompressionLevel]::Optimal)
        $entryStream = $entry.Open()
        $input = [System.IO.File]::OpenRead($file.FullName)
        try { $input.CopyTo($entryStream) } finally { $input.Close(); $entryStream.Close() }
    }
} finally {
    $archive.Dispose()
    $zipStream.Close()
}

$classCount = (Get-ChildItem $target -Recurse -Filter *.class -ErrorAction SilentlyContinue | Measure-Object).Count
$size = [math]::Round(((Get-ChildItem $dist -Recurse -File | Measure-Object Length -Sum).Sum / 1MB), 2)
$zipSize = [math]::Round(((Get-Item $zip).Length / 1MB), 2)

Write-Host ""
Write-Host "  移动版（iOS / Android）内容包已生成"
Write-Host "  模组名: $modName"
Write-Host "  目录:   $target（$size MB，包含 $copied 个资源目录）"
Write-Host "  压缩包: $zip（$zipSize MB）"
Write-Host "  class 文件: $classCount（必须为 0）"
Write-Host ""
Write-Host "  已移除: java / main 声明、ai 目录（移动端无法加载 Java 类，AI 助手不可用）"
Write-Host ""
Write-Host "  iPad / Android 安装："
Write-Host "  1) 把 dist-mobile.zip 存到设备（iPad 用“文件”App，Android 用文件管理器）"
Write-Host "  2) 打开 Mindustry → 模组 → 导入模组 → 选择该 zip"
Write-Host "  3) 或解压后把「$modName」文件夹放进 Mindustry/mods/"
Write-Host ""
