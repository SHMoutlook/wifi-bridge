# 编译单文件托盘 EXE（只用系统自带的 C# 编译器，无需安装任何 SDK）
$ErrorActionPreference = 'Stop'

$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$root = Split-Path -Parent $here
$csc = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'

if (-not (Test-Path $csc)) {
    Write-Error "找不到 csc.exe：$csc"
    exit 1
}

$out = Join-Path $root 'WiFiBridge.exe'
$index = Join-Path $root 'public\index.html'

Write-Host "编译中..." -ForegroundColor Cyan

& $csc /nologo /target:winexe /optimize+ /codepage:65001 `
    /out:"$out" `
    /r:System.dll /r:System.Core.dll /r:System.Drawing.dll /r:System.Windows.Forms.dll `
    /resource:"$index",WiFiBridge.index.html `
    Json.cs Config.cs Util.cs HttpServer.cs Api.cs Discovery.cs Program.cs

if ($LASTEXITCODE -ne 0) {
    Write-Error "编译失败"
    exit $LASTEXITCODE
}

$size = [math]::Round((Get-Item $out).Length / 1KB, 0)
Write-Host "完成：$out  ($size KB)" -ForegroundColor Green