param([string]$AdbPath, [string]$Serial, [switch]$NoBrowser, [switch]$InstallApk)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version 2

function Find-Adb {
    if ($AdbPath) {
        if (!(Test-Path -LiteralPath $AdbPath)) { throw 'The specified adb file does not exist.' }
        return (Resolve-Path -LiteralPath $AdbPath).Path
    }
    $found = Get-Command adb.exe -ErrorAction SilentlyContinue
    if ($found) { return $found.Source }
    $candidates = @(
        (Join-Path $PSScriptRoot 'platform-tools\adb.exe'),
        (Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'),
        (Join-Path $env:LOCALAPPDATA 'HababVoiceMonitor\platform-tools\adb.exe')
    )
    foreach ($candidate in $candidates) { if (Test-Path -LiteralPath $candidate) { return $candidate } }
    Write-Host 'Downloading official Google Android platform-tools (first run only)...'
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    $directory = Join-Path $env:LOCALAPPDATA 'HababVoiceMonitor'
    New-Item -ItemType Directory -Force -Path $directory | Out-Null
    $zip = Join-Path $directory 'platform-tools.zip'
    Invoke-WebRequest -UseBasicParsing -Uri 'https://dl.google.com/android/repository/platform-tools_r37.0.1-win.zip' -OutFile $zip
    if ((Get-FileHash -Algorithm SHA256 -LiteralPath $zip).Hash.ToLowerInvariant() -ne '45f4d63113e895ebde0c90f194099a4676b6ac653bd28d54314a9e022bbc1a99') {
        Remove-Item -LiteralPath $zip
        throw 'Google platform-tools checksum mismatch.'
    }
    Expand-Archive -LiteralPath $zip -DestinationPath $directory -Force
    Remove-Item -LiteralPath $zip
    return (Join-Path $directory 'platform-tools\adb.exe')
}

$adb = Find-Adb
$devices = @(& $adb devices 2>&1 | ForEach-Object {
    if ("$_" -match '^([A-Za-z0-9_.:-]+)\s+device\s*$') { $Matches[1] }
})
if ($Serial) {
    if ($devices -notcontains $Serial) { throw 'Selected phone is not connected/authorized. Run adb devices and accept USB debugging on the phone.' }
} elseif ($devices.Count -eq 1) { $Serial = $devices[0] }
elseif ($devices.Count -eq 0) { throw 'No authorized phone. Connect USB, enable USB debugging and accept the permission on the phone, then run BAT again.' }
else {
    Write-Host 'Connected devices:'
    for ($i = 0; $i -lt $devices.Count; $i++) { Write-Host ("{0}: {1}" -f ($i + 1), $devices[$i]) }
    $selection = 0
    if (![int]::TryParse((Read-Host 'Choose device number'), [ref]$selection) -or $selection -lt 1 -or $selection -gt $devices.Count) { throw 'Invalid device number.' }
    $Serial = $devices[$selection - 1]
}
if ($Serial -notmatch '^[A-Za-z0-9_.:-]+$') { throw 'Invalid device serial.' }

if ($InstallApk) {
    $installed = (& $adb -s $Serial shell dumpsys package ru.habab.home 2>&1) -join "`n"
    $version = 0
    if ($installed -match '\bversionCode=(\d+)') { $version = [int]$Matches[1] }
    if ($version -lt 75) {
        $apk = Join-Path $PSScriptRoot 'habab-home-0.1.75-voice-monitor.apk'
        $expected = [IO.File]::ReadAllText((Join-Path $PSScriptRoot 'apk.sha256')).Trim()
        if ($expected -notmatch '^[0-9a-f]{64}$' -or (Get-FileHash -Algorithm SHA256 -LiteralPath $apk).Hash.ToLowerInvariant() -ne $expected) { throw 'Monitor APK checksum mismatch.' }
        Write-Host 'Updating Habab to the microphone-monitor APK (app data is preserved)...'
        & $adb -s $Serial install -r $apk
        if ($LASTEXITCODE -ne 0) { throw 'APK update failed. Existing app was not uninstalled.' }
        & $adb -s $Serial shell am start -n ru.habab.home/.MainActivity | Out-Null
        Write-Host 'Enable the voice service in Habab on the phone.'
    }
}

$remote = '/sdcard/Android/data/ru.habab.home/files'
# A heartbeat enables metadata for 15 seconds. No second recorder and no raw audio.
$command = "while true; do if [ -d '$remote' ]; then touch '$remote/voice-monitor.request'; cat '$remote/voice-monitor.json' 2>/dev/null; fi; echo; sleep 0.125; done"
$start = New-Object Diagnostics.ProcessStartInfo
$start.FileName = $adb
$start.Arguments = '-s ' + $Serial + ' shell "' + $command + '"'
$start.UseShellExecute = $false
$start.CreateNoWindow = $true
$start.RedirectStandardOutput = $true
$start.RedirectStandardError = $true
$reader = New-Object Diagnostics.Process
$reader.StartInfo = $start
$listener = $null
$cleanup = $null
try {
    if (!$reader.Start()) { throw 'Could not start ADB.' }
    $errors = $reader.StandardError.ReadToEndAsync()
    $lineTask = $reader.StandardOutput.ReadLineAsync()
    $listener = New-Object Net.Sockets.TcpListener([Net.IPAddress]::Loopback, 0)
    $listener.Start()
    $port = $listener.LocalEndpoint.Port
    $token = [Guid]::NewGuid().ToString('N')
    $url = "http://127.0.0.1:$port/$token/"
    $html = [IO.File]::ReadAllBytes((Join-Path $PSScriptRoot 'voice-monitor.html'))
    $snapshot = '{"error":"waiting"}'
    $lastSequence = ''
    $received = [DateTime]::UtcNow
    $lastRequest = [DateTime]::UtcNow
    Write-Host "Phone: $Serial"
    Write-Host "Monitor: $url"
    Write-Host 'Keep this window open. Close the browser tab to stop after 30 seconds.'
    if (!$NoBrowser) { Start-Process $url }
    while (([DateTime]::UtcNow - $lastRequest).TotalSeconds -lt 30) {
        # Bound processing, so a fast or broken producer cannot starve HTTP.
        for ($i = 0; $i -lt 20 -and $null -ne $lineTask -and $lineTask.IsCompleted; $i++) {
            $line = $lineTask.GetAwaiter().GetResult()
            if ($null -eq $line) { $lineTask = $null; break }
            if ($line.Length -gt 0 -and $line.Length -lt 16384) {
                try {
                    $row = $line | ConvertFrom-Json
                    if ($row.schema -eq 1 -and @($row.bins_db).Count -eq 24) {
                        $key = "$($row.session):$($row.sequence)"
                        if ($key -ne $lastSequence) {
                            $snapshot = $line; $received = [DateTime]::UtcNow; $lastSequence = $key
                        }
                    }
                } catch { } # Empty/old/incomplete files never become valid measurements.
            }
            $lineTask = $reader.StandardOutput.ReadLineAsync()
        }
        if ($listener.Pending()) {
            $client = $listener.AcceptTcpClient()
            try {
                $client.ReceiveTimeout = 1000; $client.SendTimeout = 1000
                $stream = $client.GetStream()
                # Read only the request line, with a fixed bound and timeout.
                $requestBytes = New-Object 'Collections.Generic.List[byte]'
                while ($requestBytes.Count -lt 2048) {
                    $b = $stream.ReadByte()
                    if ($b -lt 0 -or $b -eq 10) { break }
                    $requestBytes.Add([byte]$b)
                }
                $request = [Text.Encoding]::ASCII.GetString($requestBytes.ToArray()).Trim()
                $status = '200 OK'; $type = 'application/json; charset=utf-8'
                if ($request -eq "GET /$token/ HTTP/1.1" -or $request -eq "GET /$token/ HTTP/1.0") {
                    $body = $html; $type = 'text/html; charset=utf-8'; $lastRequest = [DateTime]::UtcNow
                } elseif ($request -eq "GET /$token/snapshot HTTP/1.1" -or $request -eq "GET /$token/snapshot HTTP/1.0") {
                    $lastRequest = [DateTime]::UtcNow
                    $data = $snapshot
                    if ($reader.HasExited) { $data = '{"error":"adb_disconnected"}' }
                    elseif (!$lastSequence) { $data = '{"error":"waiting"}' }
                    elseif (([DateTime]::UtcNow - $received).TotalSeconds -gt 2) { $data = '{"error":"stale"}' }
                    $body = [Text.Encoding]::UTF8.GetBytes($data)
                } else { $status = '404 Not Found'; $body = [byte[]]@() }
                $header = "HTTP/1.1 $status`r`nContent-Type: $type`r`nContent-Length: $($body.Length)`r`nCache-Control: no-store`r`nX-Content-Type-Options: nosniff`r`nConnection: close`r`n`r`n"
                $bytes = [Text.Encoding]::ASCII.GetBytes($header)
                $stream.Write($bytes, 0, $bytes.Length)
                $stream.Write($body, 0, $body.Length)
            } catch { } finally { $client.Close() }
        } else { Start-Sleep -Milliseconds 10 }
    }
} finally {
    if ($listener) { $listener.Stop() }
    if ($reader.Id -and !$reader.HasExited) { $reader.Kill(); $reader.WaitForExit(2000) | Out-Null }
    $reader.Dispose()
    # Only remove our request file; never stop the user's ADB server or Habab.
    $info = New-Object Diagnostics.ProcessStartInfo
    $info.FileName = $adb
    $info.Arguments = '-s ' + $Serial + ' shell rm -f ' + $remote + '/voice-monitor.request'
    $info.UseShellExecute = $false; $info.CreateNoWindow = $true
    $info.RedirectStandardOutput = $true; $info.RedirectStandardError = $true
    try {
        $cleanup = [Diagnostics.Process]::Start($info)
        if (!$cleanup.WaitForExit(2000)) { $cleanup.Kill() }
    } catch { } finally { if ($cleanup) { $cleanup.Dispose() } }
}
