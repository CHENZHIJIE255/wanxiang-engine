$ErrorActionPreference = "Stop"
Set-Location (Split-Path -Parent $PSScriptRoot)
if (-not $env:PORT) { $env:PORT = "18080" }
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$jar = "target\wanxiang-engine-0.1.0.jar"
if (-not (Test-Path $jar)) {
    Write-Error "未找到 $jar，请先执行 mvn -q -DskipTests package"
    exit 1
}
java -Dfile.encoding=UTF-8 -jar $jar --server.port=$env:PORT
