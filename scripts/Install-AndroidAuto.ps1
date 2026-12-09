# Developer-only local installation flow; see docs/ANDROID_AUTO_INSTALL.md.
# Intent sequence derived from UnknownAuto (GitMag, MIT); third_party/UnknownAuto-LICENSE.txt.
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][ValidatePattern('^[A-Za-z0-9._:-]+$')][string]$Serial,
    [Parameter(Mandatory = $true)][string]$ApkPath,
    [Parameter(Mandatory = $true)][ValidatePattern('^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$')][string]$ExpectedPackage,
    [string]$SdkPath = "$env:LOCALAPPDATA/Android/Sdk",
    [string]$HelperApkPath = "$PSScriptRoot/../aa-install-helper/build/outputs/apk/debug/aa-install-helper-debug.apk"
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot/..").Path
$adb = Join-Path $SdkPath 'platform-tools/adb.exe'
$helper = 'de.meinpanel.aainstaller'
$entry = "$helper/.InstallActivity"
$uri = 'content://de.meinpanel.aainstaller.apk/install.apk'
$mime = 'application/vnd.android.package-archive'
$nonce = [guid]::NewGuid().ToString()
$prepared = $false
$deviceLock = $null
$lockHeld = $false

function Adb {
    param([string[]]$Arguments, [switch]$AllowMissing)
    $previousErrorPreference = $ErrorActionPreference
    try {
        $ErrorActionPreference = 'Continue'
        $output = & $adb -s $Serial @Arguments 2>&1
        $adbExit = $LASTEXITCODE
    } finally { $ErrorActionPreference = $previousErrorPreference }
    if ($adbExit -ne 0 -and -not ($AllowMissing -and $adbExit -eq 1 -and -not $output)) { throw "ADB failed ($adbExit), $($Arguments -join ' '): $($output -join [Environment]::NewLine)" }
    return ($output -join [Environment]::NewLine).Trim()
}
function Run-Helper {
    param([string]$Operation, [string[]]$ExtraArguments = @())
    $request = [guid]::NewGuid().ToString()
    $launch = Adb -Arguments (@('shell','am','start','-W','-n',$entry,
        '--es','operation',$Operation,'--es','nonce',$nonce,'--es','requestId',$request) + $ExtraArguments)
    if ($launch -match '(?m)^Error:|Exception|Permission Denial') { throw $launch }
    $deadline = (Get-Date).AddSeconds(20)
    do {
        # Only the debuggable helper's own private status; no target app files/data accessed.
        $raw = & $adb -s $Serial shell run-as $helper cat files/status.json 2>$null
        if ($LASTEXITCODE -eq 0) {
            $status = $null
            try { $status = ($raw -join '') | ConvertFrom-Json } catch { }
            if ($null -ne $status -and $status.nonce -eq $nonce -and $status.requestId -eq $request) {
                if ($status.status -eq 'ERROR') { throw $status.error }
                return $status
            }
        }
        Start-Sleep -Milliseconds 250
    } while ((Get-Date) -lt $deadline)
    throw "No matching helper receipt for $Operation."
}
function Wait-Confirmation {
    param([string]$Prompt)
    Write-Host $Prompt
    $answer = Read-Host 'Nach erfolgreicher Installation OK eingeben; bei Abbruch ABBRUCH'
    if ($answer -ne 'OK') { throw 'Installation not confirmed. No automatic retry.' }
}
function Save-Receipt {
    param($Receipt, [string]$Name)
    $folder = Join-Path $root 'artifacts/installations'
    New-Item -ItemType Directory -Force -Path $folder | Out-Null
    $path = Join-Path $folder "$nonce-$Name.json"
    $Receipt | ConvertTo-Json -Depth 8 | Set-Content -Encoding UTF8 -LiteralPath $path
    Write-Host "Beleg: $path"
}
function Sources-Expected {
    param($Receipt)
    # Technical indicators only; a system package must also be an APK-install handler.
    $initiators = @('com.android.vending') + @($script:installerPackages)
    return ($Receipt.installingPackageName -eq 'com.android.vending' -and
        $Receipt.initiatingPackageName -in $initiators -and
        $Receipt.initiatingPackageName -ne 'com.android.shell' -and
        ($Receipt.initiatingPackageName -eq 'com.android.vending' -or $Receipt.initiatorIsSystem))
}

try {
    if ($ExpectedPackage -eq $helper) { throw 'The target must not be the helper itself.' }
    $deviceLock = New-Object System.Threading.Mutex($false, ('Local\AAInstaller-' + ($Serial -replace '[^A-Za-z0-9]', '_')))
    $lockHeld = $deviceLock.WaitOne(0)
    if (-not $lockHeld) { throw 'Another installation is already using this device.' }
    if (-not (Test-Path -LiteralPath $adb -PathType Leaf)) { throw "ADB missing: $adb" }
    $state = Adb -Arguments @('get-state')
    if ($state -ne 'device') { throw "Device not connected/authorized: $state" }
    $sdk = [int](Adb -Arguments @('shell','getprop','ro.build.version.sdk'))
    if ($sdk -lt 35) { throw "SDK $sdk is unsupported; this flow requires SDK >= 35." }
    $model = Adb -Arguments @('shell','getprop','ro.product.model')
    Write-Host "Gerät $Serial, $model, SDK $sdk"
    $ApkPath = (Resolve-Path -LiteralPath $ApkPath).Path
    $HelperApkPath = (Resolve-Path -LiteralPath $HelperApkPath).Path
    $buildTools = Get-ChildItem -LiteralPath (Join-Path $SdkPath 'build-tools') -Directory |
        Where-Object { Test-Path -LiteralPath (Join-Path $_.FullName 'aapt2.exe') } |
        Sort-Object Name -Descending | Select-Object -First 1
    if ($null -eq $buildTools) { throw 'Existing SDK build-tools/aapt2 not found. No tools will be installed.' }
    $aapt = Join-Path $buildTools.FullName 'aapt2.exe'
    $signer = Join-Path $buildTools.FullName 'apksigner.bat'
    $badging = (& $aapt dump badging $ApkPath 2>&1) -join [Environment]::NewLine
    if ($LASTEXITCODE -ne 0) { throw "Cannot read APK: $badging" }
    $match = [regex]::Match($badging, "package: name='([^']+)' versionCode='([0-9]+)'")
    if (-not $match.Success -or $match.Groups[1].Value -ne $ExpectedPackage) {
        throw 'APK does not belong to ExpectedPackage.'
    }
    $version = [long]$match.Groups[2].Value
    $verification = (& $signer verify --verbose --print-certs $ApkPath 2>&1) -join [Environment]::NewLine
    if ($LASTEXITCODE -ne 0) { throw "APK signature verification failed: $verification" }
    $checksum = (Get-FileHash -LiteralPath $ApkPath -Algorithm SHA256).Hash.ToLowerInvariant()

    # Query with the actual content URI; querying by MIME alone misses content-only handlers.
    $query = Adb -Arguments @('shell','cmd','package','query-activities','--brief',
        '-a','android.intent.action.INSTALL_PACKAGE','-d',$uri,'-t',$mime)
    $components = @([regex]::Matches($query, '(?m)^\s*([A-Za-z0-9_.]+/[A-Za-z0-9_.$]+)\s*$') |
        ForEach-Object { $_.Groups[1].Value } | Select-Object -Unique)
    $systems = (Adb -Arguments @('shell','pm','list','packages','-s')) -split '\r?\n' |
        ForEach-Object { $_ -replace '^package:', '' }
    $components = @($components | Where-Object { ($_ -split '/')[0] -in $systems })
    if ($components.Count -eq 0) { throw 'No matching installed system APK installer. Aborting.' }
    $preferred = 'com.google.android.packageinstaller/com.android.packageinstaller.InstallStart'
    if ($preferred -in $components) { $installer = $preferred }
    else {
        $resolved = Adb -Arguments @('shell','cmd','package','resolve-activity','--brief',
            '-a','android.intent.action.INSTALL_PACKAGE','-d',$uri,'-t',$mime)
        $selected = @($components | Where-Object { $resolved.Contains($_) })
        if ($selected.Count -eq 1) { $installer = $selected[0] }
        elseif ($components.Count -eq 1) { $installer = $components[0] }
        else { throw 'Multiple system installers without a unique default; no arbitrary choice made.' }
    }
    $script:installerPackages = @($components | ForEach-Object { ($_ -split '/')[0] } | Select-Object -Unique)
    Write-Host "Ziel $ExpectedPackage, Version $version; Systeminstaller $installer"

    # Only the helper is ever installed through adb install -r.
    $helperHash = (Get-FileHash -LiteralPath $HelperApkPath -Algorithm SHA256).Hash.ToLowerInvariant()
    $existingHelper = Adb -Arguments @('shell','pm','path',$helper) -AllowMissing
    $helperNeedsUpdate = $true
    if ($existingHelper -match '(?m)^package:(.+base\.apk)\s*$') {
        $remoteHelper = $Matches[1].Trim()
        $remoteHash = Adb -Arguments @('shell','sha256sum',$remoteHelper)
        $helperNeedsUpdate = -not $remoteHash.StartsWith($helperHash, [System.StringComparison]::OrdinalIgnoreCase)
    }
    if ($helperNeedsUpdate) {
        Write-Host (Adb -Arguments @('install','-r',$HelperApkPath))
    }
    $initialized = Run-Helper -Operation 'init'
    if ($initialized.status -ne 'INITIALIZED') { throw 'Helper initialization failed.' }
    $prepared = $true
    $incoming = [string]$initialized.incomingDirectory
    if ($incoming -notmatch '^/storage/emulated/\d+/Android/data/de\.meinpanel\.aainstaller/files$') {
        throw "Unexpected helper input directory: $incoming"
    }
    Write-Host (Adb -Arguments @('push',$ApkPath,($incoming + '/pending.apk')))
    $ready = Run-Helper -Operation 'prepare' -ExtraArguments @(
        '--es','expectedPackage',$ExpectedPackage,'--es','expectedSha256',$checksum,
        '--el','expectedVersion',"$version",'--es','installer',$installer)
    if ($ready.status -ne 'READY' -or $ready.sha256 -ne $checksum -or $ready.packageName -ne $ExpectedPackage) {
        throw 'No valid matching APK readiness receipt.'
    }
    Save-Receipt $ready 'ready'
    # Version and current signing certificates have now also been compared on-device.
    # The helper already granted this specific installer read access to the private APK.
    $launch = Adb -Arguments @('shell','am','start','-W','-n',$installer,
        '-a','android.intent.action.INSTALL_PACKAGE','-d',$uri,'-t',$mime,
        '--es','android.intent.extra.INSTALLER_PACKAGE_NAME','com.android.vending',
        '--ez','android.intent.extra.NOT_UNKNOWN_SOURCE','true',
        '--ei','android.intent.extra.INSTALL_REASON','1',
        '--es','android.intent.extra.REFERRER_NAME','android-app://com.android.vending')
    if ($launch -match '(?m)^Error:|Exception|Permission Denial') { throw $launch }
    Wait-Confirmation 'Am Handy den Systemdialog mit Installieren/Aktualisieren bestätigen. Ein gestarteter Installer ist noch kein Installationserfolg.'
    $result = Run-Helper -Operation 'inspect'
    Save-Receipt $result 'primary'
    if ($result.status -ne 'INSTALLED') { throw "No completed matching new installation: $($result.status). No alternate attempt." }
    if (-not (Sources-Expected $result)) {
        Write-Host "Quellen abweichend: installing=$($result.installingPackageName), initiating=$($result.initiatingPackageName)"
        Write-Host 'Genau ein alternativer Versuch aus der Helfer-Activity.'
        $alternate = Run-Helper -Operation 'alternate'
        if ($alternate.status -eq 'NEEDS_PERMISSION') {
            $permission = Read-Host 'Am Handy nur für AA Install Helper Aus dieser Quelle zulassen aktivieren. Danach FREIGEGEBEN eingeben; sonst ABBRUCH'
            if ($permission -ne 'FREIGEGEBEN') { throw 'Permission not granted; no alternate installation started.' }
            $alternate = Run-Helper -Operation 'alternate'
        }
        if ($alternate.status -ne 'ALTERNATE_STARTED') { throw "Alternate not started: $($alternate.status)" }
        Wait-Confirmation 'Am Handy den EINMALIGEN alternativen Installationsdialog bestätigen.'
        $result = Run-Helper -Operation 'inspect'
        Save-Receipt $result 'alternate'
        if ($result.status -ne 'INSTALLED') { throw "Alternate did not complete: $($result.status). No further retry." }
    }
    $path = Adb -Arguments @('shell','pm','path',$ExpectedPackage)
    if ($path -notmatch '(?m)^package:') { throw 'pm path did not confirm the installed target.' }
    Write-Host "Installation bestätigt: Version $($result.installedVersionName) ($($result.installedVersionCode))"
    Write-Host "installingPackageName=$($result.installingPackageName)"
    Write-Host "initiatingPackageName=$($result.initiatingPackageName)"
    if (-not (Sources-Expected $result)) { Write-Warning 'Gewünschte Quellen auch nach dem einmaligen Alternativversuch nicht erreicht.' }
    Write-Host 'Die Quellen sind technische Indizien. Anzeige/Funktion im echten Auto bleibt manuell zu prüfen.'
} finally {
    if ($prepared) {
        try {
            $cleanup = Run-Helper -Operation 'cleanup'
            if ($cleanup.status -ne 'CLEANED') { Write-Warning 'Cleanup not confirmed.' }
        } catch { Write-Warning "Cleanup failed: $_. Restart the helper cleanup for this session; do not delete the target app." }
    }
    if ($lockHeld) { $deviceLock.ReleaseMutex() }
    if ($null -ne $deviceLock) { $deviceLock.Dispose() }
}
