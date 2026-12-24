#!/bin/bash
# TabStats installer for Lunar Client 1.8.9 (macOS).
# Run it in Terminal:  bash ~/Downloads/Install-TabStats.command
# It sets up Weave Loader, TabStats and Lunar's JVM argument; run it again to update.
# Written for the bash 3.2 and the tools macOS ships: curl, shasum, sqlite3, osascript.

set -u
set -f            # no globbing when JVM arguments are split on spaces
export LC_ALL=C

McVersion='1.8.9'
WeaveVersion='1.4.0'
WeaveSha256='1c8ac25f1be054feb2f15ccfdd8af9a499896db200cf9643da0df3bc7efa0256'
WeaveUrl="https://github.com/Weave-MC/Weave-Loader/releases/download/$WeaveVersion/Weave-Loader-Agent-$WeaveVersion.jar"
ReleaseApi='https://api.github.com/repos/Milone0/TabStats-weave/releases/latest'
MojangIndex='https://piston-meta.mojang.com/mc/game/version_manifest_v2.json'

# Weave looks everything up under user.home; the vanilla jar where the Mojang launcher keeps it.
UserHome="$HOME"
LunarDb="$UserHome/.lunarclient/db/profiles.db"
WeaveDir="$UserHome/.weave"
ModsDir="$WeaveDir/mods/$McVersion"
AgentDir="$WeaveDir/loader"
VanillaDir="$UserHome/Library/Application Support/minecraft/versions/$McVersion"

# The folder this file is in; empty when it is piped into bash.
Here=''
if [ -n "${BASH_SOURCE[0]:-}" ] && [ -f "${BASH_SOURCE[0]}" ]; then
    Here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
fi

Sep=$'\037'
Tmp="$(mktemp -d "${TMPDIR:-/tmp}/tabstats.XXXXXX")" || exit 1
trap 'rm -rf "$Tmp"' EXIT

Cyan=$'\033[36m'; Green=$'\033[32m'; Yellow=$'\033[33m'; Red=$'\033[31m'; Bold=$'\033[1m'; Off=$'\033[0m'
step() { printf '\n%s%s%s\n' "$Cyan" "$1" "$Off"; }
done_() { printf '  %s%s%s\n' "$Green" "$1" "$Off"; }
note() { printf '  %s%s%s\n' "$Yellow" "$1" "$Off"; }

# Waits for Enter, so a window opened by double-click stays readable.
pause() {
    if [ -z "${TABSTATS_NO_PAUSE:-}" ] && [ -r /dev/tty ]; then
        printf '\nPress Enter to close.'
        read -r _ < /dev/tty
    fi
}

fail() {
    printf '\n%sInstallation failed: %s%s\n' "$Red" "$1" "$Off"
    pause
    exit 1
}

lower() { printf '%s' "$1" | tr '[:upper:]' '[:lower:]'; }

# Hex hash of a file: file_hash <1|256> <file>.
file_hash() { shasum -a "$1" "$2" | awk '{print $1}'; }

# Downloads to a .part file, checks the hash if one is given, and only then moves it into place.
download() { # url dest [shasum-algorithm hash]
    local url="$1" dest="$2" algorithm="${3:-}" want="${4:-}" part="$2.part"
    curl -fsSL --retry 2 -A 'TabStats-Installer' -o "$part" "$url" || { rm -f "$part"; fail "Download of $url failed. Check your internet connection and try again."; }
    if [ -n "$want" ] && [ "$(file_hash "$algorithm" "$part")" != "$(lower "$want")" ]; then
        rm -f "$part"
        fail "Download of $url is damaged (wrong SHA-$algorithm). Try again."
    fi
    mv -f "$part" "$dest" || fail "Cannot write $dest."
}

# Evaluates a JavaScript expression over the JSON file's content `d`; macOS has no jq.
json() { # file expression
    osascript -l JavaScript -e '
ObjC.import("Foundation");
function run(argv) {
    var s = $.NSString.stringWithContentsOfFileEncodingError(argv[0], $.NSUTF8StringEncoding, null);
    var d = JSON.parse(ObjC.unwrap(s));
    var r = eval(argv[1]);
    return r == null ? "" : String(r);
}' "$1" "$2"
}

# SQL string literal.
sql_quote() { printf "'%s'" "$(printf '%s' "$1" | sed "s/'/''/g")"; }

# Rows of one query, fields split by $Sep.
db_query() { sqlite3 -bail -batch -noheader -separator "$Sep" -cmd '.timeout 5000' "$LunarDb" "$1"; }
# Runs the SQL script on stdin.
db_script() { sqlite3 -bail -batch -cmd '.timeout 5000' "$LunarDb"; }

# The launcher app or the game, which runs on Lunar's own Java under ~/.lunarclient.
lunar_running() {
    pgrep -f 'Lunar Client\.app/Contents/MacOS/' >/dev/null 2>&1 || pgrep -f '/\.lunarclient/jre/' >/dev/null 2>&1
}

printf '%sTabStats installer for Lunar Client %s%s\n' "$Bold" "$McVersion" "$Off"
[ "$(uname -s)" = 'Darwin' ] || fail 'This installer is for macOS. On Windows, use Install-TabStats.bat.'
for tool in curl shasum sqlite3 osascript; do
    command -v "$tool" >/dev/null 2>&1 || fail "$tool is missing; it ships with macOS."
done

# 1. Lunar must be closed: it rewrites its profile database while it runs.
step '[1/6] Checking Lunar Client'
[ -f "$LunarDb" ] || fail "Lunar Client was not found ($LunarDb). Install Lunar Client, launch $McVersion once, quit it and run this again."
tries=0
while lunar_running; do
    tries=$((tries + 1))
    [ "$tries" -le 3 ] && [ -r /dev/tty ] || fail 'Lunar Client is still running. Quit it (Cmd+Q, game and launcher) and run this again.'
    note 'Lunar Client is running. Quit it completely (Cmd+Q on the game and the launcher), then press Enter.'
    read -r _ < /dev/tty
done

profiles="$(db_query "SELECT id, name, IFNULL(jvm_arguments, ''), IFNULL(lunar_module, '') FROM profiles WHERE game_version = $(sql_quote "$McVersion");" 2>&1)" \
    || fail "Cannot read Lunar's profiles: $profiles"
[ -n "$profiles" ] || fail "Lunar has no $McVersion profile yet. Launch $McVersion once in Lunar, quit it and run this again."
done_ 'Lunar Client found and closed'

# 2. TabStats: the latest release, or a jar next to this file if the user picks it.
step '[2/6] Getting TabStats'
localJar=''
if [ -n "$Here" ]; then
    localJar="$(set +f; ls -t "$Here"/TabStats-*.jar 2>/dev/null | grep -v -- '-sources' | head -n 1)"
fi
asset=''
problem=''
if curl -fsSL --retry 2 -A 'TabStats-Installer' -o "$Tmp/release.json" "$ReleaseApi"; then
    asset="$(json "$Tmp/release.json" '(d.assets || []).filter(function (a) { return /^TabStats-.*\.jar$/.test(a.name) && a.name.indexOf("-sources") < 0; }).map(function (a) { return [a.name, a.browser_download_url, a.digest || ""].join("\t"); })[0]')"
    [ -n "$asset" ] || problem='The latest TabStats release has no jar to download.'
else
    problem='Cannot reach GitHub to find the latest TabStats release. Check your internet connection.'
fi
IFS=$'\t' read -r modName assetUrl digest <<< "$asset"

useLocal=''
if [ -n "$problem" ]; then
    [ -n "$localJar" ] || fail "$problem"
    useLocal=1
    note "$problem"
    note "Using $(basename "$localJar") from this folder instead - it may be older."
elif [ -n "$localJar" ] && [ -z "${TABSTATS_NO_PAUSE:-}" ] && [ -r /dev/tty ]; then
    # Asks only when there is a choice; TABSTATS_NO_PAUSE means nobody is there to answer.
    echo "  Found $(basename "$localJar") next to the installer."
    echo "  The latest release on GitHub is $modName."
    printf '  Press Enter for the latest release, or type L to use the local file: '
    answer=''
    { read -r answer < /dev/tty; } 2>/dev/null
    case "$answer" in [Ll]) useLocal=1 ;; esac
fi

if [ -n "$useLocal" ]; then
    modJar="$localJar"
    modName="$(basename "$modJar")"
    done_ "Using $modName from this folder"
else
    sha=''
    case "$digest" in sha256:*) sha="${digest#sha256:}" ;; esac
    modJar="$Tmp/$modName"
    download "$assetUrl" "$modJar" 256 "$sha"
    done_ "Downloaded $modName ($(json "$Tmp/release.json" 'd.tag_name'))"
fi

# 3. Weave Loader, pinned to a version TabStats is tested with.
step "[3/6] Getting Weave Loader $WeaveVersion"
agent="$AgentDir/Weave-Loader-Agent-$WeaveVersion.jar"
if [ -f "$agent" ] && [ "$(file_hash 256 "$agent")" = "$WeaveSha256" ]; then
    done_ 'Already there'
else
    mkdir -p "$AgentDir" || fail "Cannot create $AgentDir."
    download "$WeaveUrl" "$agent" 256 "$WeaveSha256"
    done_ "Saved to $agent"
fi
# Lunar splits the JVM arguments on spaces, so the agent's path must not contain one.
agentPath="$agent"
case "$agentPath" in
    *[[:space:]]*)
        spareDir='/Users/Shared/TabStats-Weave'
        mkdir -p "$spareDir" && cp -f "$agent" "$spareDir/" || fail "Cannot copy Weave to $spareDir."
        agentPath="$spareDir/$(basename "$agent")"
        ;;
esac
agentArg="-javaagent:$agentPath"

# 4. Weave builds its name mappings from the vanilla jar.
step "[4/6] Checking the vanilla Minecraft $McVersion jar"
vanillaJar="$VanillaDir/$McVersion.jar"
if [ -f "$vanillaJar" ]; then
    done_ 'Already there'
else
    curl -fsSL --retry 2 -o "$Tmp/manifest.json" "$MojangIndex" || fail 'Cannot reach Mojang to download the vanilla jar. Check your internet connection and try again.'
    entry="$(json "$Tmp/manifest.json" "(function (v) { return v ? v.url + '\t' + v.sha1 : ''; })(d.versions.filter(function (v) { return v.id === '$McVersion'; })[0])")"
    [ -n "$entry" ] || fail "Mojang does not list $McVersion."
    IFS=$'\t' read -r versionUrl versionSha1 <<< "$entry"
    mkdir -p "$VanillaDir" || fail "Cannot create $VanillaDir."
    versionJson="$VanillaDir/$McVersion.json"
    download "$versionUrl" "$versionJson" 1 "$versionSha1"
    client="$(json "$versionJson" "d.downloads.client.url + '\t' + d.downloads.client.sha1")"
    IFS=$'\t' read -r clientUrl clientSha1 <<< "$client"
    download "$clientUrl" "$vanillaJar" 1 "$clientSha1"
    done_ "Downloaded from Mojang to $vanillaJar"
fi

# 5. The mod itself. Weave loads both mods folders, so any other TabStats jar would load twice.
# Copied first: the chosen jar may itself lie in one of them. The old jars are renamed before the
# new one gets its name, so when one of them cannot be, everything is left as it was.
step '[5/6] Installing TabStats'
mkdir -p "$ModsDir" || fail "Cannot create $ModsDir."
target="$ModsDir/$modName"
aside=()
swap_failed() {
    rm -f "$target.new"
    for old in ${aside[@]+"${aside[@]}"}; do mv -f "$old.old" "$old"; done
    fail "$1"
}
cp -f "$modJar" "$target.new" || swap_failed "Cannot copy TabStats to $ModsDir."
set +f
for old in "$ModsDir"/TabStats*.jar "$WeaveDir/mods"/TabStats*.jar; do
    [ -f "$old" ] || continue
    mv -f "$old" "$old.old" || swap_failed "Cannot replace the old $old. Delete it by hand and run this again."
    aside+=("$old")
done
set -f
mv -f "$target.new" "$target" || swap_failed "Cannot copy TabStats to $target."
for old in ${aside[@]+"${aside[@]}"}; do
    rm -f "$old.old" || note "Cannot delete $old.old. Weave does not load it, so it does no harm."
    [ "$old" = "$target" ] || note "Removed the old $old"
done
done_ "Installed to $target"

# 6. The JVM argument, per 1.8.9 profile so other versions start without Weave.
step '[6/6] Adding Weave to Lunar'
lunar_running && fail 'Lunar Client was started meanwhile. Quit it and run this again.'
stamp="$(date +%Y%m%d-%H%M%S)"
for suffix in '' '-wal' '-shm'; do
    if [ -f "$LunarDb$suffix" ]; then
        cp -p "$LunarDb$suffix" "$LunarDb.tabstats-$stamp$suffix" || fail "Cannot back up $LunarDb$suffix."
    fi
done

# Keep the user's own arguments; replace any Weave agent, whatever version or path.
weaveRe='^-javaagent:(.*[/\\])?[^/\\]*weave[^/\\]*\.jar$'
sql="BEGIN IMMEDIATE;"
report=''
while IFS="$Sep" read -r id name jvm module; do
    [ -n "$id" ] || continue
    newJvm=''
    shopt -s nocasematch
    for token in $jvm; do
        [[ $token =~ $weaveRe ]] && continue
        newJvm="$newJvm$token "
    done
    shopt -u nocasematch
    newJvm="$newJvm$agentArg"
    sql="$sql
UPDATE profiles SET jvm_arguments = $(sql_quote "$newJvm") WHERE id = $(sql_quote "$id");"
    report="$report  ${Green}Profile '$name': $newJvm${Off}
"
    # Weave cannot run on Lunar's Forge module (it finds Forge's method names instead).
    case "$(lower "$module")" in
        *forge*)
            sql="$sql
UPDATE profiles SET lunar_module = 'lunar' WHERE id = $(sql_quote "$id");"
            report="$report  ${Yellow}Profile '$name': switched the loader from Forge back to Lunar - Weave does not run on Forge${Off}
"
            ;;
    esac
done <<< "$profiles"
sql="$sql
COMMIT;"
# -bail stops at the first error; the open transaction then rolls back when sqlite3 exits.
out="$(printf '%s\n' "$sql" | db_script 2>&1)" || fail "Cannot update Lunar's profiles, nothing was changed: $out"
printf '%s' "$report"
done_ "Backup of Lunar's profiles: $LunarDb.tabstats-$stamp"

printf '\n%sDone!%s\n' "$Green" "$Off"
echo "Start Lunar Client and launch $McVersion with the normal Lunar loader (not Forge)."
echo 'Hold Tab in a Bedwars, Duels or Skywars lobby; /ts opens the settings.'
echo 'To update TabStats later, run this installer again.'
pause
exit 0
