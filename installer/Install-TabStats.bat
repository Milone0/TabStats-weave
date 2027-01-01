@echo off
rem TabStats installer for Lunar Client 1.8.9 (Windows).
rem Double-click it. It installs TabStats and sets Lunar's JVM argument.
rem The PowerShell part below the "#ps-start" line does the work; run it again to update.
setlocal
set "TABSTATS_INSTALLER=%~f0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -Command "$s = [IO.File]::ReadAllText($env:TABSTATS_INSTALLER); $i = $s.IndexOf([char]10 + '#ps' + '-start'); & ([scriptblock]::Create($s.Substring($i + 1)))"
set "CODE=%ERRORLEVEL%"
echo.
if not defined TABSTATS_NO_PAUSE pause
exit /b %CODE%
#ps-start
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12

$McVersion  = '1.8.9'
$ReleaseApi = 'https://api.github.com/repos/Milone0/TabStats-weave/releases/latest'

# Java calls %USERPROFILE% user.home.
$UserHome   = $env:USERPROFILE
$Here       = Split-Path -Parent $env:TABSTATS_INSTALLER
$LunarDb    = Join-Path $UserHome '.lunarclient\db\profiles.db'
$InstallDir = Join-Path $UserHome '.tabstats'
$WeaveMods  = Join-Path $UserHome '.weave\mods'

# Lunar keeps its profiles, JVM arguments included, in SQLite. Windows ships winsqlite3.dll.
Add-Type -TypeDefinition @'
using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;

public sealed class TabStatsDb : IDisposable {
    const string Lib = "winsqlite3.dll";
    const int ROW = 100, DONE = 101;
    static readonly IntPtr Transient = new IntPtr(-1);

    [DllImport(Lib, CallingConvention = CallingConvention.StdCall)]
    static extern int sqlite3_open16([MarshalAs(UnmanagedType.LPWStr)] string file, out IntPtr db);
    [DllImport(Lib, CallingConvention = CallingConvention.StdCall)]
    static extern int sqlite3_close(IntPtr db);
    [DllImport(Lib, CallingConvention = CallingConvention.StdCall)]
    static extern int sqlite3_busy_timeout(IntPtr db, int ms);
    [DllImport(Lib, CallingConvention = CallingConvention.StdCall)]
    static extern int sqlite3_prepare16_v2(IntPtr db, [MarshalAs(UnmanagedType.LPWStr)] string sql, int bytes, out IntPtr stmt, IntPtr tail);
    [DllImport(Lib, CallingConvention = CallingConvention.StdCall)]
    static extern int sqlite3_bind_text16(IntPtr stmt, int index, [MarshalAs(UnmanagedType.LPWStr)] string value, int bytes, IntPtr destructor);
    [DllImport(Lib, CallingConvention = CallingConvention.StdCall)]
    static extern int sqlite3_step(IntPtr stmt);
    [DllImport(Lib, CallingConvention = CallingConvention.StdCall)]
    static extern int sqlite3_column_count(IntPtr stmt);
    [DllImport(Lib, CallingConvention = CallingConvention.StdCall)]
    static extern IntPtr sqlite3_column_text16(IntPtr stmt, int column);
    [DllImport(Lib, CallingConvention = CallingConvention.StdCall)]
    static extern int sqlite3_finalize(IntPtr stmt);
    [DllImport(Lib, CallingConvention = CallingConvention.StdCall)]
    static extern IntPtr sqlite3_errmsg16(IntPtr db);

    IntPtr db;

    public TabStatsDb(string file) {
        if (sqlite3_open16(file, out db) != 0) throw new Exception("Cannot open " + file + ": " + Error());
        sqlite3_busy_timeout(db, 5000);
    }

    string Error() { return Marshal.PtrToStringUni(sqlite3_errmsg16(db)); }

    // Runs one statement; ? placeholders take args in order. Returns the rows, NULL read as "".
    public List<string[]> Run(string sql, params string[] args) {
        IntPtr stmt;
        if (sqlite3_prepare16_v2(db, sql, -1, out stmt, IntPtr.Zero) != 0) throw new Exception(Error());
        try {
            for (int i = 0; i < args.Length; i++) sqlite3_bind_text16(stmt, i + 1, args[i], -1, Transient);
            var rows = new List<string[]>();
            int rc;
            while ((rc = sqlite3_step(stmt)) == ROW) {
                var row = new string[sqlite3_column_count(stmt)];
                for (int c = 0; c < row.Length; c++) row[c] = Marshal.PtrToStringUni(sqlite3_column_text16(stmt, c)) ?? "";
                rows.Add(row);
            }
            if (rc != DONE) throw new Exception(Error());
            return rows;
        } finally {
            sqlite3_finalize(stmt);
        }
    }

    public void Dispose() {
        if (db != IntPtr.Zero) { sqlite3_close(db); db = IntPtr.Zero; }
    }
}
'@

function Write-Step($text) { Write-Host ''; Write-Host $text -ForegroundColor Cyan }
function Write-Done($text) { Write-Host "  $text" -ForegroundColor Green }
function Write-Note($text) { Write-Host "  $text" -ForegroundColor Yellow }

# Hex hash of a file; plain .NET, as Get-FileHash is missing from some PowerShell setups.
function Get-Hash($algorithm, $path) {
    $hasher = [Security.Cryptography.HashAlgorithm]::Create($algorithm)
    $stream = [IO.File]::OpenRead($path)
    try { ([BitConverter]::ToString($hasher.ComputeHash($stream)) -replace '-', '') } finally { $stream.Dispose(); $hasher.Dispose() }
}

# Downloads to a .part file, checks the hash if one is given, and only then moves it into place.
function Save-Download($url, $dest, $algorithm, $hash) {
    $part = "$dest.part"
    try {
        Invoke-WebRequest -UseBasicParsing -Uri $url -OutFile $part -Headers @{ 'User-Agent' = 'TabStats-Installer' }
    } catch {
        $reason = $_.Exception.Message
        Remove-Item -LiteralPath $part -ErrorAction SilentlyContinue
        throw "Download of $url failed. Check your internet connection and try again. ($reason)"
    }
    if ($hash -and (Get-Hash $algorithm $part) -ne $hash) {
        Remove-Item -LiteralPath $part
        throw "Download of $url is damaged (wrong $algorithm). Try again."
    }
    Move-Item -Force -LiteralPath $part -Destination $dest
}

# Splits JVM arguments the way Lunar does: on whitespace, except in quotes around an argument or behind = and :
function Split-Arguments([string]$text) {
    $value = ''; $start = -1; $quote = ''; $closed = -2
    for ($i = 0; $i -le $text.Length; $i++) {
        $c = if ($i -lt $text.Length) { [string]$text[$i] } else { '' }
        if ($c -eq '' -or (-not $quote -and $c -match '[ \t\r\n]')) {
            if ($value) { [pscustomobject]@{ Value = $value; Raw = $text.Substring($start, $i - $start) } }
            $value = ''; $start = -1
            continue
        }
        if ($start -lt 0) { $start = $i }
        if ($quote) {
            if ($c -eq $quote) { $quote = ''; $closed = $i } else { $value += $c }
        } elseif ($c -match '["'']' -and ($value -match '(^|[=:])$' -or $closed -eq $i - 1) -and $text.IndexOf($c, $i + 1) -ge 0) {
            $quote = $c
        } else {
            $value += $c
        }
    }
}

function Test-LunarRunning {
    [bool](Get-Process -ErrorAction SilentlyContinue | Where-Object {
        $_.ProcessName -eq 'Lunar Client' -or ($_.ProcessName -match '^javaw?$' -and "$($_.Path)" -like '*\.lunarclient\*')
    })
}

try {
    Write-Host 'TabStats installer for Lunar Client 1.8.9' -ForegroundColor White

    # 1. Lunar must be closed: it rewrites its profile database while it runs.
    Write-Step '[1/4] Checking Lunar Client'
    if (-not (Test-Path -LiteralPath $LunarDb)) {
        throw "Lunar Client was not found ($LunarDb). Install Lunar Client, launch 1.8.9 once, close it and run this again."
    }
    $tries = 0
    while (Test-LunarRunning) {
        if (++$tries -gt 3) { throw 'Lunar Client is still running. Close it and run this again.' }
        Write-Note 'Lunar Client is running. Close it completely (game and launcher, also the tray icon), then press Enter.'
        [void](Read-Host)
    }
    # Lunar uses its global arguments only for a profile without any, so they would be lost with the first one.
    $globalJvm = ''
    $settings = Join-Path $UserHome '.lunarclient\settings\launcher.json'
    if (Test-Path -LiteralPath $settings) {
        try { $globalJvm = "$((Get-Content -Raw -Encoding UTF8 -LiteralPath $settings | ConvertFrom-Json).settings.jvmArgs)" }
        catch { throw "Cannot read Lunar's settings ($settings): $($_.Exception.Message)" }
    }
    $db = New-Object TabStatsDb $LunarDb
    try {
        $profiles = $db.Run("SELECT id, name, IFNULL(jvm_arguments, ?), IFNULL(lunar_module, '') FROM profiles WHERE game_version = ?", $globalJvm, $McVersion)
    } finally { $db.Dispose() }
    if ($profiles.Count -eq 0) {
        throw "Lunar has no $McVersion profile yet. Launch $McVersion once in Lunar, close it and run this again."
    }
    Write-Done 'Lunar Client found and closed'

    # 2. TabStats: the latest release, or a jar next to this file if the user picks it.
    Write-Step '[2/4] Getting TabStats'
    $local = Get-ChildItem -LiteralPath $Here -Filter 'TabStats-*.jar' -File |
        Where-Object { $_.Name -notlike '*-sources*' } | Sort-Object LastWriteTime -Descending | Select-Object -First 1
    $useLocal = $false
    $problem = $null
    try {
        $release = Invoke-RestMethod -UseBasicParsing -Uri $ReleaseApi -Headers @{ 'User-Agent' = 'TabStats-Installer' }
        $asset = $release.assets | Where-Object { $_.name -like 'TabStats-*.jar' -and $_.name -notlike '*-sources*' } | Select-Object -First 1
        if (-not $asset) { $problem = 'The latest TabStats release has no jar to download.' }
    } catch {
        $problem = "Cannot reach GitHub to find the latest TabStats release. Check your internet connection. ($($_.Exception.Message))"
    }
    if ($problem) {
        if (-not $local) { throw $problem }
        $useLocal = $true
        Write-Note $problem
        Write-Note "Using $($local.Name) from this folder instead - it may be older."
    }
    # Asks only when there is a choice; TABSTATS_NO_PAUSE means nobody is there to answer.
    if ($local -and -not $useLocal -and -not $env:TABSTATS_NO_PAUSE) {
        Write-Host "  Found $($local.Name) next to the installer."
        Write-Host "  The latest release on GitHub is $($asset.name)."
        $answer = Read-Host '  Press Enter for the latest release, or type L to use the local file'
        $useLocal = "$answer".Trim() -eq 'L'
    }
    if ($useLocal) {
        $modName = $local.Name
        $modJar = $local.FullName
        Write-Done "Using $modName from this folder"
    } else {
        $modName = $asset.name
        $modJar = Join-Path $env:TEMP $modName
        $sha = if ("$($asset.digest)" -like 'sha256:*') { "$($asset.digest)".Substring(7) } else { $null }
        Save-Download $asset.browser_download_url $modJar 'SHA256' $sha
        Write-Done "Downloaded $modName ($($release.tag_name))"
    }

    # Up to 1.7 TabStats was a mod for Weave Loader, which Lunar cannot start by itself.
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [IO.Compression.ZipFile]::OpenRead($modJar)
    try { $startable = [bool]$zip.GetEntry('tabstats/agent/Launcher.class') } finally { $zip.Dispose() }
    if (-not $startable) { throw "$modName is an older TabStats that needs Weave Loader. This installer is for newer ones." }

    # 3. One jar, always under the same name, as that is in Lunar's settings.
    Write-Step '[3/4] Installing TabStats'
    New-Item -ItemType Directory -Force -Path $InstallDir | Out-Null
    # Lunar splits the JVM arguments on spaces, so the jar's path must not contain one. Java reads the
    # argument in the system's code page, where a letter from another one is lost, and then does not start:
    # so nothing but plain ASCII.
    # Against spaces the folder gets its short 8.3 name, in the argument only, as Move-Item cannot deal with
    # one. That does not help against letters, as Java turns it back into the long name.
    $argDir = $InstallDir
    if ($argDir -match '\s' -and $argDir -notmatch '[^\x20-\x7E]') {
        $argDir = (New-Object -ComObject Scripting.FileSystemObject).GetFolder($InstallDir).ShortPath
    }
    if ($argDir -match '[^\x21-\x7E]') {
        # Everybody may write to ProgramData, and what is in this folder is run: so only for this user
        $sid = [Security.Principal.WindowsIdentity]::GetCurrent().User.Value
        $InstallDir = $argDir = Join-Path $env:ProgramData "TabStats-$sid"
        $folder = New-Item -ItemType Directory -Force -Path $InstallDir
        $owner = $folder.GetAccessControl().GetOwner([Security.Principal.SecurityIdentifier]).Value
        # A folder made as administrator belongs to the group of them
        if (($folder.Attributes -band [IO.FileAttributes]::ReparsePoint) -or ($sid, 'S-1-5-32-544') -notcontains $owner) {
            throw "$InstallDir belongs to somebody else. Delete it and run this again."
        }
        & icacls.exe $InstallDir /inheritance:r /grant:r "*${sid}:(OI)(CI)F" '*S-1-5-18:(OI)(CI)F' '*S-1-5-32-544:(OI)(CI)F' | Out-Null
        if ($LASTEXITCODE -ne 0) { throw "Cannot protect $InstallDir from other users." }
    }
    if ($argDir -match '[^\x21-\x7E]') { throw "Found no path without spaces or special letters for TabStats ($argDir)." }
    $target = Join-Path $InstallDir 'TabStats.jar'
    Copy-Item -Force -LiteralPath $modJar -Destination "$target.new"
    # What /ts update put there; it would be started instead when it is newer than a local file picked here.
    if (Test-Path -LiteralPath "$target.update") { Remove-Item -Force -LiteralPath "$target.update" }
    Move-Item -Force -LiteralPath "$target.new" -Destination $target
    $agentArg = '-javaagent:' + ("$argDir\TabStats.jar" -replace '\\', '/')
    Write-Done "Installed $modName to $target"

    # 4. The JVM argument, per 1.8.9 profile so other versions start without TabStats.
    Write-Step '[4/4] Adding TabStats to Lunar'
    # TabStats used to be a mod for Weave. Weave goes, unless the user has other mods for it.
    $modFolders = @($WeaveMods) + @($profiles | ForEach-Object {
        Split-Arguments $_[2] | ForEach-Object { if ($_.Value -match '^-Dweave\.mods\.directory=(.+)$') { $Matches[1] } }
    })
    $weaveJars = @(foreach ($dir in $modFolders | ForEach-Object { $_; "$_\$McVersion" }) {
        if (Test-Path -LiteralPath $dir) { Get-ChildItem -LiteralPath $dir -Filter '*.jar' -File }
    })
    # The same folder may be in there twice, written in another way
    $weaveJars = @($weaveJars | Sort-Object -Property FullName -Unique)
    $oldJars = @($weaveJars | Where-Object { $_.Name -like 'TabStats*' })
    $keepWeave = $weaveJars.Count -gt $oldJars.Count
    $replaced = if ($keepWeave) { 'tabstats' } else { 'tabstats|weave' }
    if (Test-LunarRunning) { throw 'Lunar Client was started meanwhile. Close it and run this again.' }
    $stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
    foreach ($suffix in '', '-wal', '-shm') {
        if (Test-Path -LiteralPath "$LunarDb$suffix") {
            Copy-Item -LiteralPath "$LunarDb$suffix" -Destination "$LunarDb.tabstats-$stamp$suffix"
        }
    }
    $db = New-Object TabStatsDb $LunarDb
    try {
        [void]$db.Run('BEGIN IMMEDIATE')
        foreach ($p in $profiles) {
            $id, $name, $jvm, $module = $p
            # Keep the user's own arguments; replace any TabStats or Weave agent, whatever version or path.
            $kept = @(Split-Arguments $jvm | Where-Object { $_.Value -notmatch "^-javaagent:(.*[/\\])?[^/\\]*($replaced)[^/\\]*\.jar(=.*)?`$" } |
                ForEach-Object { $_.Raw })
            $newJvm = (@($kept) + $agentArg) -join ' '
            [void]$db.Run('UPDATE profiles SET jvm_arguments = ? WHERE id = ?', $newJvm, $id)
            Write-Done "Profile '$name': $newJvm"
            # TabStats cannot run on Lunar's Forge module (it finds Forge's method names instead).
            if ($module -like '*forge*') {
                [void]$db.Run("UPDATE profiles SET lunar_module = 'lunar' WHERE id = ?", $id)
                Write-Note "Profile '$name': switched the loader from Forge back to Lunar - TabStats does not run on Forge"
            }
        }
        [void]$db.Run('COMMIT')
    } catch {
        try { [void]$db.Run('ROLLBACK') } catch { }
        throw
    } finally { $db.Dispose() }
    Write-Done "Backup of Lunar's profiles: $LunarDb.tabstats-$stamp"
    if ($keepWeave) { Write-Note 'Kept Weave Loader, as you have other mods for it.' }
    # Last, so that the old version still runs if anything before failed
    foreach ($jar in $oldJars) {
        if (-not (Test-Path -LiteralPath $jar.FullName)) { continue }
        try {
            Remove-Item -Force -LiteralPath $jar.FullName
            Write-Note "Removed the old $($jar.FullName)"
        } catch {
            if ($keepWeave) { throw "Cannot delete the old $($jar.FullName). Delete it by hand, or the new TabStats stays off. ($($_.Exception.Message))" }
            Write-Note "Cannot delete the old $($jar.FullName). It is not used any more."
        }
    }

    Write-Host ''
    Write-Host 'Done!' -ForegroundColor Green
    Write-Host "Start Lunar Client and launch $McVersion with the normal Lunar loader (not Forge)."
    Write-Host 'Hold Tab in a Bedwars, Duels or Skywars lobby; /ts opens the settings.'
    Write-Host 'To update TabStats later, type /ts update in game or run this installer again.'
    exit 0
} catch {
    Write-Host ''
    Write-Host "Installation failed: $($_.Exception.Message)" -ForegroundColor Red
    exit 1
}
