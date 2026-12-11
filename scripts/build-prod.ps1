# 生产构建：打包后端 jar + 前端 dist
# 用法：powershell -ExecutionPolicy Bypass -File scripts/build-prod.ps1
$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot

Write-Host '== 构建后端 ==' -ForegroundColor Cyan
Push-Location (Join-Path $Root 'fyp-server')
try {
    mvn -DskipTests package
    if ($LASTEXITCODE -ne 0) { throw 'Maven 构建失败' }
} finally {
    Pop-Location
}

Write-Host '== 构建前端 ==' -ForegroundColor Cyan
Push-Location (Join-Path $Root 'fyp-web')
try {
    npm ci
    if ($LASTEXITCODE -ne 0) { throw 'npm ci 失败' }
    npm run build
    if ($LASTEXITCODE -ne 0) { throw '前端构建失败' }
} finally {
    Pop-Location
}

Write-Host "`n构建完成：" -ForegroundColor Green
Write-Host "  后端：fyp-server\\*-service\\target\\*.jar"
Write-Host "  前端：fyp-web\\dist"
Write-Host "前端可用静态服务器或 nginx 托管 dist；接口反向代理到网关 8080。"
