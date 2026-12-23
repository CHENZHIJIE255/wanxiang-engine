$ErrorActionPreference = "Stop"
Set-Location -LiteralPath $PSScriptRoot
if (-not $env:PORT) { $env:PORT = "18080" }
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$jarName = "__JAR__"
$jar = Join-Path $PSScriptRoot $jarName
if (-not (Test-Path -LiteralPath $jar)) {
    Write-Error "$jarName not found. Please keep all files in the extracted folder together."
    exit 1
}
$java = Join-Path $PSScriptRoot "jre\bin\java.exe"
if (-not (Test-Path -LiteralPath $java)) {
    if (-not (Get-Command java -ErrorAction SilentlyContinue)) {
        Write-Error "Bundled jre folder is missing and Java 17+ was not found. Keep the jre folder next to run.ps1 or install Java 17 from https://adoptium.net/."
        exit 1
    }
    $java = "java"
}
Write-Host "[Wanxiang] Starting Wanxiang Engine on http://localhost:$env:PORT ..."
Write-Host "[Wanxiang] Press Ctrl+C to stop the server."
Start-Job -ScriptBlock { param($u) Start-Sleep -Seconds 3; Start-Process $u } -ArgumentList "http://localhost:$env:PORT" | Out-Null
& $java -Dfile.encoding=UTF-8 -jar $jar --server.port=$env:PORT
