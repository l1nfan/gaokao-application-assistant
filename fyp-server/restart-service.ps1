# Rebuild and restart a microservice.
# Usage:
#   .\restart-service.ps1 -Module data-service -Port 8082 -HealthPath /api/data/ping
#   .\restart-service.ps1 -Module recommend-service -Port 8083 -HealthPath /api/recommend/ping
#   .\restart-service.ps1 -Module user-service -Port 8081 -HealthPath /api/user/ping
#   .\restart-service.ps1 -Module gaokao-gateway -Port 8080 -HealthPath /actuator/health
param(
    [Parameter(Mandatory = $true)][string]$Module,
    [Parameter(Mandatory = $true)][int]$Port,
    [string]$HealthPath = "",
    [switch]$SkipBuild
)

$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
Set-Location $root

# Stop old process BEFORE building, otherwise Windows locks target/*.jar and Maven cannot overwrite it.
$jarDir = Join-Path $root (Join-Path $Module 'target')
$jar = $null
if (Test-Path $jarDir) {
    $jar = Get-ChildItem $jarDir -Filter '*.jar' |
        Where-Object { $_.Name -notlike '*-sources*' -and $_.Name -notlike '*-javadoc*' } |
        Select-Object -First 1
}
if ($jar) {
    # Match by jar file name (unique per module); command lines may use forward or back slashes.
    Get-CimInstance Win32_Process -Filter "Name='java.exe'" |
        Where-Object { $_.CommandLine -like ('*' + $jar.Name + '*') } |
        ForEach-Object { Write-Host "[stop] PID $($_.ProcessId)"; Stop-Process -Id $_.ProcessId -Force }
    Start-Sleep -Seconds 1
}

if (-not $SkipBuild) {
    Write-Host "[build] mvn -DskipTests -pl $Module -am package"
    mvn -DskipTests -pl $Module -am package 2>&1 | Select-Object -Last 6
    if ($LASTEXITCODE -ne 0) { throw "Maven build failed: $Module" }
    $jar = Get-ChildItem $jarDir -Filter '*.jar' |
        Where-Object { $_.Name -notlike '*-sources*' -and $_.Name -notlike '*-javadoc*' } |
        Select-Object -First 1
}
if (-not $jar) { throw "Executable jar not found for module: $Module" }

# Load fyp-server/.env into the current process environment.
$envFile = Join-Path $root '.env'
if (Test-Path $envFile) {
    Get-Content $envFile | ForEach-Object {
        if ($_ -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)$') {
            [Environment]::SetEnvironmentVariable($matches[1], $matches[2].Trim().Trim('"').Trim("'"), 'Process')
        }
    }
}

$java = 'java'
if ($env:JAVA_HOME) { $java = Join-Path $env:JAVA_HOME 'bin\java.exe' }
if (-not (Test-Path $java)) { $java = 'java' }
$log = Join-Path $env:TEMP ($Module + '.log')
$err = Join-Path $env:TEMP ($Module + '.err.log')
$jarPath = Join-Path $jarDir $jar.Name

# Windows PowerShell 5.1 sometimes does not pass Process env vars reliably to Java.
# Use a temporary .cmd wrapper that sets required env vars explicitly, then starts Java.
$cmdFile = Join-Path $env:TEMP ('start-' + $Module + '.cmd')
$cmdLines = @('@echo off')
if ($env:MYSQL_PASSWORD) { $cmdLines += ('set "MYSQL_PASSWORD=' + $env:MYSQL_PASSWORD + '"') }
if ($env:INTERNAL_TOKEN) { $cmdLines += ('set "INTERNAL_TOKEN=' + $env:INTERNAL_TOKEN + '"') }
if ($env:DEEPSEEK_API_KEY) { $cmdLines += ('set "DEEPSEEK_API_KEY=' + $env:DEEPSEEK_API_KEY + '"') }
if ($env:AI_BASE_URL) { $cmdLines += ('set "AI_BASE_URL=' + $env:AI_BASE_URL + '"') }
if ($env:AI_MODEL) { $cmdLines += ('set "AI_MODEL=' + $env:AI_MODEL + '"') }
if ($env:AI_TIMEOUT_SECONDS) { $cmdLines += ('set "AI_TIMEOUT_SECONDS=' + $env:AI_TIMEOUT_SECONDS + '"') }
if ($env:MAIL_ENABLED) { $cmdLines += ('set "MAIL_ENABLED=' + $env:MAIL_ENABLED + '"') }
if ($env:MAIL_HOST) { $cmdLines += ('set "MAIL_HOST=' + $env:MAIL_HOST + '"') }
if ($env:MAIL_PORT) { $cmdLines += ('set "MAIL_PORT=' + $env:MAIL_PORT + '"') }
if ($env:MAIL_USERNAME) { $cmdLines += ('set "MAIL_USERNAME=' + $env:MAIL_USERNAME + '"') }
if ($env:MAIL_AUTH_CODE) { $cmdLines += ('set "MAIL_AUTH_CODE=' + $env:MAIL_AUTH_CODE + '"') }
if ($env:MAIL_FROM) { $cmdLines += ('set "MAIL_FROM=' + $env:MAIL_FROM + '"') }
if ($env:CAPTCHA_MOCK) { $cmdLines += ('set "CAPTCHA_MOCK=' + $env:CAPTCHA_MOCK + '"') }
$cmdLines += ('"' + $java + '" -jar "' + $jarPath + '" --server.port=' + $Port + ' > "' + $log + '" 2> "' + $err + '"')
Set-Content -LiteralPath $cmdFile -Value $cmdLines -Encoding ascii
$proc = Start-Process -FilePath 'cmd.exe' -ArgumentList @('/c', ('"' + $cmdFile + '"')) `
    -WorkingDirectory $root -WindowStyle Hidden -PassThru
Write-Host "[start] $Module wrapperPID=$($proc.Id) port=$Port log=$log env(MYSQL_PASSWORD=$([bool]$env:MYSQL_PASSWORD),INTERNAL_TOKEN=$([bool]$env:INTERNAL_TOKEN))"

$health = if ($HealthPath) {
    'http://127.0.0.1:' + $Port + $HealthPath
} else {
    'http://127.0.0.1:' + $Port + '/actuator/health'
}
for ($i = 1; $i -le 90; $i++) {
    Start-Sleep -Milliseconds 1000
    $code = & curl.exe --noproxy '*' -s -o NUL -w '%{http_code}' --max-time 2 $health 2>$null
    if ($code -eq '200') {
        Write-Host "[ok] $health after ${i}s"
        exit 0
    }
}
Write-Host "[fail] $Module not ready within 90s, log tail:"
Get-Content $log -Tail 40 -ErrorAction SilentlyContinue
exit 1
