param([int]$Port = 8099, [string]$Root = '')

# 无 Node 的静态服务器：只用 Windows 自带的 .NET / PowerShell
# 用法：powershell -NoProfile -ExecutionPolicy Bypass -File serve-np.ps1 -Port 8099 [-Root ai\dist]

$ErrorActionPreference = 'Stop'

function Resolve-Dir([string]$p) {
  if ([System.IO.Path]::IsPathRooted($p)) { return [System.IO.Path]::GetFullPath($p) }
  $aiRoot = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
  $parent = Split-Path $aiRoot -Parent
  foreach ($base in @((Get-Location).Path, $aiRoot, $parent)) {
    $candidate = [System.IO.Path]::GetFullPath((Join-Path $base $p))
    if (Test-Path -LiteralPath $candidate) { return $candidate }
  }
  return [System.IO.Path]::GetFullPath((Join-Path (Get-Location).Path $p))
}

$root = if ($Root) {
  Resolve-Dir $Root
} else {
  [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
}

$webIndex = Join-Path $root 'web\index.html'
if (Test-Path $webIndex) { $redirect = '/web/index.html' }
else { $webIndex = Join-Path $root 'index.html'; $redirect = '/index.html' }

$mime = @{
  '.html'  = 'text/html; charset=utf-8'
  '.css'   = 'text/css; charset=utf-8'
  '.js'    = 'text/javascript; charset=utf-8'
  '.json'  = 'application/json; charset=utf-8'
  '.jsonl' = 'text/plain; charset=utf-8'
  '.gz'    = 'application/gzip'
  '.webmanifest' = 'application/manifest+json; charset=utf-8'
  '.svg'   = 'image/svg+xml'
  '.png'   = 'image/png'
  '.ico'   = 'image/x-icon'
  '.txt'   = 'text/plain; charset=utf-8'
}

function Send-Response {
  param($Stream, [int]$Code, [string]$Reason, [string]$Type, [byte[]]$Body, [string]$Extra = '')
  $head = "HTTP/1.1 $Code $Reason`r`nContent-Type: $Type`r`nContent-Length: $($Body.Length)`r`nCache-Control: no-cache`r`nConnection: close`r`n$Extra`r`n"
  $bytes = [System.Text.Encoding]::ASCII.GetBytes($head)
  $Stream.Write($bytes, 0, $bytes.Length)
  if ($Body.Length -gt 0) { $Stream.Write($Body, 0, $Body.Length) }
  $Stream.Flush()
}

$listener = New-Object System.Net.Sockets.TcpListener([System.Net.IPAddress]::Loopback, $Port)
$listener.Start()

Write-Host ""
Write-Host "  Mindustry 资料库（免安装模式）"
Write-Host "  http://127.0.0.1:$Port/"
Write-Host "  目录: $root"
Write-Host "  按 Ctrl+C 停止"
Write-Host ""

while ($true) {
  $client = $listener.AcceptTcpClient()
  try {
    $stream = $client.GetStream()
    $reader = New-Object System.IO.StreamReader($stream, [System.Text.Encoding]::ASCII, $false, 1024, $true)
    $requestLine = $reader.ReadLine()
    if ([string]::IsNullOrWhiteSpace($requestLine)) { $client.Close(); continue }

    while ($true) {
      $line = $reader.ReadLine()
      if ([string]::IsNullOrEmpty($line)) { break }
    }

    $parts = $requestLine.Split(' ')
    $method = if ($parts.Length -ge 1) { $parts[0] } else { 'GET' }
    $rawPath = if ($parts.Length -ge 2) { $parts[1] } else { '/' }
    $path = [System.Uri]::UnescapeDataString($rawPath.Split('?')[0])

    if ($path -eq '/' -or $path -eq '/web' -or $path -eq '/web/') {
      $body = [System.Text.Encoding]::UTF8.GetBytes('Redirecting')
      Send-Response $stream 302 'Found' 'text/plain; charset=utf-8' $body "Location: $redirect`r`n"
      continue
    }

    $rel = $path.TrimStart('/').Replace('/', [System.IO.Path]::DirectorySeparatorChar)
    $file = [System.IO.Path]::GetFullPath((Join-Path $root $rel))

    if (-not $file.StartsWith($root, [System.StringComparison]::OrdinalIgnoreCase)) {
      Send-Response $stream 403 'Forbidden' 'text/plain; charset=utf-8' ([System.Text.Encoding]::UTF8.GetBytes('Forbidden'))
      continue
    }

    if (-not (Test-Path -LiteralPath $file -PathType Leaf)) {
      $ext = [System.IO.Path]::GetExtension($file)
      if ($ext -and $ext -ne '.html') {
        Send-Response $stream 404 'Not Found' 'text/plain; charset=utf-8' ([System.Text.Encoding]::UTF8.GetBytes('Not Found'))
        continue
      }
      $file = $webIndex
    }

    $ext = [System.IO.Path]::GetExtension($file).ToLowerInvariant()
    $type = $mime[$ext]
    if (-not $type) { $type = 'application/octet-stream' }
    $bytes = [System.IO.File]::ReadAllBytes($file)

    if ($method -eq 'HEAD') {
      Send-Response $stream 200 'OK' $type ([byte[]]@())
    } else {
      Send-Response $stream 200 'OK' $type $bytes
    }
  } catch {
    # 单个连接异常不影响后续请求
  } finally {
    try { $client.Close() } catch { }
  }
}
