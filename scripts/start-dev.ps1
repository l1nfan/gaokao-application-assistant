# 一键启动本地开发环境（Windows PowerShell）
# 用法：powershell -ExecutionPolicy Bypass -File scripts/start-dev.ps1
$ErrorActionPreference = 'SilentlyContinue'
$Root = Split-Path -Parent $PSScriptRoot
$LogDir = Join-Path $Root '.workbuddy\tmp\runlogs'
New-Item -ItemType Directory -Force $LogDir | Out-Null

function Test-Port([int]$Port) {
    $found = Get-NetTCPConnection -State Listen | Where-Object { $_.LocalPort -eq $Port }
    return [bool]$found
}

function Wait-Http([string]$Url, [int]$Seconds = 60) {
    for ($i = 0; $i -lt $Seconds; $i++) {
        $resp = Invoke-WebRequest -Uri $Url -UseBasicParsing -TimeoutSec 3
        if ($resp -and $resp.StatusCode -ge 200 -and $resp.StatusCode -lt 500) { return $true }
        Start-Sleep -Seconds 1
    }
    return $false
}

Write-Host '== 检查 MySQL / Redis ==' -ForegroundColor Cyan
if (-not (Test-Port 3306)) {
    Start-Service MySQL80
    if (Test-Port 3306) {
        Write-Host 'MySQL80 已启动'
    } else {
        Write-Warning 'MySQL80 未启动：请以管理员权限运行 Start-Service MySQL80'
    }
}

if (-not (Test-Port 6379)) {
    Start-Service Redis
    Start-Sleep -Seconds 2
    if (-not (Test-Port 6379)) {
        $redisHome = $env:REDIS_HOME
        if (-not $redisHome) { $redisHome = 'D:\Dev\Database\Redis' }
        $redisExe = Join-Path $redisHome 'redis-server.exe'
        if (Test-Path $redisExe) {
            Start-Process -FilePath $redisExe -ArgumentList 'redis.windows-service.conf' -WorkingDirectory $redisHome -WindowStyle Hidden -RedirectStandardOutput (Join-Path $LogDir 'redis.out.log') -RedirectStandardError (Join-Path $LogDir 'redis.err.log') | Out-Null
            Write-Host "Redis 服务未启动，已回退为手动进程：$redisExe"
        } else {
            Write-Warning 'Redis 未启动：请安装或启动 Redis 后重试'
        }
    }
}

Write-Host '== 启动后端 ==' -ForegroundColor Cyan
$services = @(
    @{ Module = 'user-service'; Port = 8081; Health = '/api/user/ping' },
    @{ Module = 'data-service'; Port = 8082; Health = '/api/data/ping' },
    @{ Module = 'recommend-service'; Port = 8083; Health = '/api/recommend/ping' },
    @{ Module = 'gaokao-gateway'; Port = 8080; Health = '/actuator/health' }
)
$restart = Join-Path $Root 'fyp-server\restart-service.ps1'
foreach ($svc in $services) {
    if (-not (Test-Port $svc.Port)) {
        Write-Host "启动 $($svc.Module)..."
        & $restart -Module $svc.Module -Port $svc.Port -HealthPath $svc.Health
    } else {
        Write-Host "$($svc.Module) 已在 $($svc.Port) 运行，跳过"
    }
}

Write-Host '== 启动前端 ==' -ForegroundColor Cyan
if (-not (Test-Port 5173)) {
    $web = Join-Path $Root 'fyp-web'
    Start-Process -FilePath 'cmd.exe' -ArgumentList '/c', 'npm run dev -- --host 127.0.0.1 --port 5173' -WorkingDirectory $web -WindowStyle Hidden -RedirectStandardOutput (Join-Path $LogDir 'frontend.out.log') -RedirectStandardError (Join-Path $LogDir 'frontend.err.log') | Out-Null
    Write-Host '前端启动中（Vite 5173）'
} else {
    Write-Host '前端已在 5173 运行，跳过'
}

Write-Host '== 等待服务就绪 ==' -ForegroundColor Cyan
$checks = @(
    @{ Name = 'gateway'; Url = 'http://127.0.0.1:8080/actuator/health' },
    @{ Name = 'user'; Url = 'http://127.0.0.1:8081/api/user/ping' },
    @{ Name = 'data'; Url = 'http://127.0.0.1:8082/api/data/ping' },
    @{ Name = 'recommend'; Url = 'http://127.0.0.1:8083/api/recommend/ping' },
    @{ Name = 'frontend'; Url = 'http://127.0.0.1:5173/' }
)
$ok = $true
foreach ($c in $checks) {
    if (Wait-Http $c.Url 60) {
        Write-Host "  [OK] $($c.Name): $($c.Url)" -ForegroundColor Green
    } else {
        Write-Host "  [FAIL] $($c.Name): $($c.Url)" -ForegroundColor Red
        $ok = $false
    }
}
if ($ok) {
    Write-Host "`n项目已就绪：http://127.0.0.1:5173/" -ForegroundColor Green
} else {
    Write-Host "`n部分服务未就绪，请查看 .workbuddy/tmp/runlogs 或服务日志。" -ForegroundColor Yellow
    exit 1
}
