@echo off
rem TabStats installer for Lunar Client 1.8.9 (Windows).
rem Double-click it. It sets up Weave Loader, TabStats and Lunar's JVM argument.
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

$McVersion    = '1.8.9'
$WeaveVersion = '1.4.0'
$WeaveSha256  = '1c8ac25f1be054feb2f15ccfdd8af9a499896db200cf9643da0df3bc7efa0256'
$WeaveUrl     = "https://github.com/Weave-MC/Weave-Loader/releases/download/$WeaveVersion/Weave-Loader-Agent-$WeaveVersion.jar"
$ReleaseApi   = 'https://api.github.com/repos/Milone0/TabStats-weave/releases/latest'
$MojangIndex  = 'https://piston-meta.mojang.com/mc/game/version_manifest_v2.json'

# Weave looks everything up under user.home, which is %USERPROFILE% on Windows.
$UserHome   = $env:USERPROFILE
$Here       = Split-Path -Parent $env:TABSTATS_INSTALLER
$LunarDb    = Join-Path $UserHome '.lunarclient\db\profiles.db'
$WeaveDir   = Join-Path $UserHome '.weave'
$ModsDir    = Join-Path $WeaveDir "mods\$McVersion"
$AgentDir   = Join-Path $WeaveDir 'loader'
$VanillaDir = Join-Path $UserHome "AppData\Roaming\.minecraft\versions\$McVersion"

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

function Test-LunarRunning {
    [bool](Get-Process -ErrorAction SilentlyContinue | Where-Object {
        $_.ProcessName -eq 'Lunar Client' -or ($_.ProcessName -match '^javaw?$' -and "$($_.Path)" -like '*\.lunarclient\*')
    })
}

try {
    Write-Host 'TabStats installer for Lunar Client 1.8.9' -ForegroundColor White

    # 1. Lunar must be closed: it rewrites its profile database while it runs.
    Write-Step '[1/6] Checking Lunar Client'
    if (-not (Test-Path -LiteralPath $LunarDb)) {
        throw "Lunar Client was not found ($LunarDb). Install Lunar Client, launch 1.8.9 once, close it and run this again."
    }
    $tries = 0
    while (Test-LunarRunning) {
        if (++$tries -gt 3) { throw 'Lunar Client is still running. Close it and run this again.' }
        Write-Note 'Lunar Client is running. Close it completely (game and launcher, also the tray icon), then press Enter.'
        [void](Read-Host)
    }
    $db = New-Object TabStatsDb $LunarDb
    try {
        $profiles = $db.Run("SELECT id, name, IFNULL(jvm_arguments, ''), IFNULL(lunar_module, '') FROM profiles WHERE game_version = ?", $McVersion)
    } finally { $db.Dispose() }
    if ($profiles.Count -eq 0) {
        throw "Lunar has no $McVersion profile yet. Launch $McVersion once in Lunar, close it and run this again."
    }
    Write-Done 'Lunar Client found and closed'

    # 2. TabStats: the latest release, or a jar next to this file if the user picks it.
    Write-Step '[2/6] Getting TabStats'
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

    # 3. Weave Loader, pinned to a version TabStats is tested with.
    Write-Step "[3/6] Getting Weave Loader $WeaveVersion"
    $agent = Join-Path $AgentDir "Weave-Loader-Agent-$WeaveVersion.jar"
    if ((Test-Path -LiteralPath $agent) -and (Get-Hash 'SHA256' $agent) -eq $WeaveSha256) {
        Write-Done 'Already there'
    } else {
        New-Item -ItemType Directory -Force -Path $AgentDir | Out-Null
        Save-Download $WeaveUrl $agent 'SHA256' $WeaveSha256
        Write-Done "Saved to $agent"
    }
    # Lunar splits the JVM arguments on spaces, so the agent's path must not contain one. Java reads the
    # argument in the system's code page, where a letter from another one is lost, and then does not start:
    # so nothing but plain ASCII.
    # Against spaces the folder gets its short 8.3 name; the file keeps its own, so a rerun still knows it.
    # That does not help against letters, as Java turns it back into the long name.
    $agentPath = $agent
    if ($agentPath -match '\s' -and $agentPath -notmatch '[^\x20-\x7E]') {
        $shortDir = (New-Object -ComObject Scripting.FileSystemObject).GetFolder($AgentDir).ShortPath
        $agentPath = Join-Path $shortDir (Split-Path -Leaf $agent)
    }
    if ($agentPath -match '[^\x21-\x7E]') {
        $spareDir = Join-Path $env:ProgramData 'TabStats-Weave'
        New-Item -ItemType Directory -Force -Path $spareDir | Out-Null
        $agentPath = Join-Path $spareDir (Split-Path -Leaf $agent)
        Copy-Item -Force -LiteralPath $agent -Destination $agentPath
    }
    if ($agentPath -match '[^\x21-\x7E]') { throw "Found no path without spaces or special letters for Weave ($agentPath)." }
    $agentArg = '-javaagent:' + ($agentPath -replace '\\', '/')

    # 4. Weave builds its name mappings from the vanilla jar.
    Write-Step "[4/6] Checking the vanilla Minecraft $McVersion jar"
    $vanillaJar = Join-Path $VanillaDir "$McVersion.jar"
    if (Test-Path -LiteralPath $vanillaJar) {
        Write-Done 'Already there'
    } else {
        try {
            $index = Invoke-RestMethod -UseBasicParsing -Uri $MojangIndex
        } catch {
            throw "Cannot reach Mojang to download the vanilla jar. Check your internet connection and try again. ($($_.Exception.Message))"
        }
        $entry = $index.versions | Where-Object { $_.id -eq $McVersion } | Select-Object -First 1
        if (-not $entry) { throw "Mojang does not list $McVersion." }
        New-Item -ItemType Directory -Force -Path $VanillaDir | Out-Null
        $versionJson = Join-Path $VanillaDir "$McVersion.json"
        Save-Download $entry.url $versionJson 'SHA1' $entry.sha1
        $client = (Get-Content -Raw -LiteralPath $versionJson | ConvertFrom-Json).downloads.client
        Save-Download $client.url $vanillaJar 'SHA1' $client.sha1
        Write-Done "Downloaded from Mojang to $vanillaJar"
    }

    # 5. The mod itself. Weave loads both mods folders, so any other TabStats jar would load twice.
    # Copied first: the chosen jar may itself lie in one of them. The old jars are renamed before the
    # new one gets its name, so when one of them cannot be, everything is left as it was.
    Write-Step '[5/6] Installing TabStats'
    New-Item -ItemType Directory -Force -Path $ModsDir | Out-Null
    $target = Join-Path $ModsDir $modName
    $aside = @()
    try {
        Copy-Item -Force -LiteralPath $modJar -Destination "$target.new"
        $old = @(Get-ChildItem -LiteralPath $ModsDir -Filter 'TabStats*.jar' -File)
        $old += @(Get-ChildItem -LiteralPath (Split-Path -Parent $ModsDir) -Filter 'TabStats*.jar' -File)
        foreach ($jar in $old) {
            try {
                Move-Item -Force -LiteralPath $jar.FullName -Destination "$($jar.FullName).old"
            } catch {
                throw "Cannot replace the old $($jar.FullName). Delete it by hand and run this again. ($($_.Exception.Message))"
            }
            $aside += $jar.FullName
        }
        Move-Item -Force -LiteralPath "$target.new" -Destination $target
    } catch {
        foreach ($path in $aside) { Move-Item -Force -LiteralPath "$path.old" -Destination $path -ErrorAction SilentlyContinue }
        Remove-Item -Force -LiteralPath "$target.new" -ErrorAction SilentlyContinue
        throw
    }
    foreach ($path in $aside) {
        try {
            Remove-Item -Force -LiteralPath "$path.old"
        } catch {
            Write-Note "Cannot delete $path.old. Weave does not load it, so it does no harm."
        }
        # Told apart by name, not by path: Windows may spell the same folder in its short 8.3 form.
        if ((Split-Path -Leaf $path) -ne $modName) { Write-Note "Removed the old $path" }
    }
    Write-Done "Installed to $target"

    # 6. The JVM argument, per 1.8.9 profile so other versions start without Weave.
    Write-Step '[6/6] Adding Weave to Lunar'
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
            # Keep the user's own arguments; replace any Weave agent, whatever version or path.
            $kept = @($jvm -split '\s+' | Where-Object { $_ -and $_ -notmatch '^-javaagent:(.*[/\\])?[^/\\]*weave[^/\\]*\.jar$' })
            $newJvm = (@($kept) + $agentArg) -join ' '
            [void]$db.Run('UPDATE profiles SET jvm_arguments = ? WHERE id = ?', $newJvm, $id)
            Write-Done "Profile '$name': $newJvm"
            # Weave cannot run on Lunar's Forge module (it finds Forge's method names instead).
            if ($module -like '*forge*') {
                [void]$db.Run("UPDATE profiles SET lunar_module = 'lunar' WHERE id = ?", $id)
                Write-Note "Profile '$name': switched the loader from Forge back to Lunar - Weave does not run on Forge"
            }
        }
        [void]$db.Run('COMMIT')
    } catch {
        try { [void]$db.Run('ROLLBACK') } catch { }
        throw
    } finally { $db.Dispose() }
    Write-Done "Backup of Lunar's profiles: $LunarDb.tabstats-$stamp"

    Write-Host ''
    Write-Host 'Done!' -ForegroundColor Green
    Write-Host "Start Lunar Client and launch $McVersion with the normal Lunar loader (not Forge)."
    Write-Host 'Hold Tab in a Bedwars, Duels or Skywars lobby; /ts opens the settings.'
    Write-Host 'To update TabStats later, run this installer again.'
    exit 0
} catch {
    Write-Host ''
    Write-Host "Installation failed: $($_.Exception.Message)" -ForegroundColor Red
    exit 1
}
