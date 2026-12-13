param(
    [Parameter(Mandatory=$true)][string]$Config,
    [switch]$NoBrowser,
    [switch]$LoginInfo,
    [switch]$Initialize
)
$ErrorActionPreference = 'Stop'
$cfg = Get-Content -LiteralPath $Config -Raw -Encoding UTF8 | ConvertFrom-Json
$loginFile=Join-Path $cfg.state 'login.dpapi'
if ($Initialize -and !(Test-Path -LiteralPath $loginFile)) {
    $secret=[guid]::NewGuid().ToString('N').Substring(0,20)
    ConvertTo-SecureString $secret -AsPlainText -Force | ConvertFrom-SecureString | Set-Content -LiteralPath $loginFile -Encoding ASCII
}
$protectedPassword = Get-Content -LiteralPath $loginFile | ConvertTo-SecureString
$credential = [PSCredential]::new($cfg.username,$protectedPassword)
if ($LoginInfo) {
    Write-Host ('Username: ' + $cfg.username)
    Write-Host ('Password: ' + $credential.GetNetworkCredential().Password)
    return
}
function Has-Port([int]$port) {
    $socket = [Net.Sockets.TcpClient]::new()
    try { $socket.Connect('127.0.0.1',$port); return $true }
    catch { return $false }
    finally { $socket.Dispose() }
}
function Wait-Port([int]$port) {
    for ($i=0; $i -lt 60; $i++) {
        if (Has-Port $port) { return }
        Start-Sleep -Milliseconds 500
    }
    throw "Local port $port did not start. Check the logs in $($cfg.state)."
}
function Start-Helper($exe, $arguments, $directory, $name) {
    $quoted = ($arguments | ForEach-Object { '"' + $_ + '"' }) -join ' '
    Start-Process -FilePath $exe -ArgumentList $quoted -WorkingDirectory $directory -WindowStyle Hidden -RedirectStandardOutput (Join-Path $cfg.state "$name.log") -RedirectStandardError (Join-Path $cfg.state "$name.err")
}
$r = $cfg.runtime
if ($r) {
    if (!(Has-Port $r.dbPort)) {
        Start-Helper $r.mysql @('--no-defaults',"--datadir=$($r.dbDir)",'--bind-address=127.0.0.1',"--port=$($r.dbPort)",'--mysqlx=OFF','--console') $r.dbDir 'database'
        Wait-Port $r.dbPort
    }
    if (!(Has-Port $r.apiPort)) {
        $env:DB_USER=$r.dbUser
        $env:DB_PASSWORD=[IO.File]::ReadAllText($r.dbPasswordFile).Trim()
        $env:JWT_SECRET=[IO.File]::ReadAllText($r.jwtFile).Trim()
        $env:DB_URL=$r.dbUrl
        $env:FFMPEG=$cfg.ffmpeg
        $env:FFPROBE=$cfg.ffprobe
        $env:MEDIA_DIR=$r.media
        $env:PORT=[string]$r.apiPort
        Start-Helper $r.java @('-jar','target/library-1.0.0.jar') (Join-Path $r.project 'backend') 'backend'
        Remove-Item Env:DB_PASSWORD,Env:JWT_SECRET
        Wait-Port $r.apiPort
    }
    if (!(Has-Port $r.webPort)) {
        $env:VIDEO_API=$cfg.api.Substring(0,$cfg.api.Length-4)
        $env:FRAME_STUDIO_URL="http://127.0.0.1:$($cfg.port)"
        Start-Helper $r.node @('node_modules/vite/bin/vite.js','--host','127.0.0.1','--port',"$($r.webPort)",'--strictPort') (Join-Path $r.project 'frontend') 'frontend'
        Wait-Port $r.webPort
    }
}
if ($Initialize) {
    $body=@{username=$cfg.username;password=$credential.GetNetworkCredential().Password} | ConvertTo-Json
    $headers=@{'X-Frame-Request'='1'}
    try {
        $null=Invoke-RestMethod -Method Post -Uri "$($cfg.api)/auth/register" -Headers $headers -Body $body -ContentType 'application/json'
    } catch { if ([int]$_.Exception.Response.StatusCode -ne 409) {throw} }
    $null=Invoke-RestMethod -Method Post -Uri "$($cfg.api)/auth/login" -Headers $headers -Body $body -ContentType 'application/json'
}
if (!(Has-Port $cfg.port)) {
    $env:FRAME_STUDIO_PASSWORD=$credential.GetNetworkCredential().Password
    try { Start-Helper $cfg.node @((Join-Path $PSScriptRoot 'server.mjs'),$Config) $PSScriptRoot 'studio' }
    finally { Remove-Item Env:FRAME_STUDIO_PASSWORD }
    Wait-Port $cfg.port
}
if (!(Has-Port 18478) -and (Test-Path (Join-Path $cfg.state 'python-libs'))) {
    $python = if ($cfg.python) { $cfg.python } else { 'python.exe' }
    $module = Join-Path $PSScriptRoot '../knowledge/server.py'
    Start-Helper $python @('-u',$module,$cfg.state) $cfg.state 'knowledge'
    Wait-Port 18478
}
if (!$NoBrowser) { Start-Process $cfg.site }