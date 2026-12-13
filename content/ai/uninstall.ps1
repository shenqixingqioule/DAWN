param([switch]$Force)

$ErrorActionPreference = "SilentlyContinue"
$here = Split-Path -Parent $MyInvocation.MyCommand.Path

function Test-Owned([string]$path) {
    if (-not (Test-Path -LiteralPath $path)) { return $false }
    if (Test-Path -LiteralPath (Join-Path $path ".dawn-ai-root")) { return $true }
    $manifest = Join-Path $path "manifest.json"
    if (Test-Path -LiteralPath $manifest) {
        $text = Get-Content -LiteralPath $manifest -Raw -Encoding UTF8
        if ($text -match "dawn-record/1") { return $true }
    }
    return $false
}

function Remove-Owned([string]$path) {
    if (-not (Test-Path -LiteralPath $path)) { return }
    if (-not (Test-Owned $path)) {
        Write-Host "[skip] not owned by this mod: $path"
        return
    }
    if (-not $Force) {
        $answer = Read-Host "Delete $path ? (y/N)"
        if ($answer -ne "y" -and $answer -ne "Y") {
            Write-Host "[skip] $path"
            return
        }
    }
    Remove-Item -LiteralPath $path -Recurse -Force
    Write-Host "[removed] $path"
}

Write-Host "== 破晓 AI 卸载清理 =="

# 1) 自定义根目录（paths.properties 中的 root=）
$cfg = Join-Path $here "paths.properties"
if (Test-Path -LiteralPath $cfg) {
    foreach ($line in Get-Content -LiteralPath $cfg -Encoding UTF8) {
        if ($line -match '^\s*root\s*=\s*(.+)$') {
            $custom = $Matches[1].Trim()
            if ($custom -ne "") {
                $full = [System.IO.Path]::GetFullPath($custom).TrimEnd('\')
                $self = [System.IO.Path]::GetFullPath($here).TrimEnd('\')
                if ($full -ne $self) { Remove-Owned $full }
            }
        }
    }
}

# 2) 旧版本可能写在游戏数据目录或系统临时目录里的残留
$candidates = @()
if ($env:APPDATA)      { $candidates += (Join-Path $env:APPDATA "Mindustry\dawn-ai") }
if ($env:LOCALAPPDATA) { $candidates += (Join-Path $env:LOCALAPPDATA "Mindustry\dawn-ai") }
if ($env:TEMP)         { $candidates += (Join-Path $env:TEMP "dawn-ai") }
foreach ($c in $candidates) { Remove-Owned $c }

# 3) 删除模组内的 AI 目录（模型、采集数据、本脚本自身）
Write-Host "Remove AI directory: $here"
Remove-Item -LiteralPath $here -Recurse -Force

Write-Host ""
Write-Host "Done. Models, records and caches are gone."
Write-Host "This mod writes no registry keys, installs no services and has no external dependencies."
Write-Host "You can now delete the mod folder itself."
