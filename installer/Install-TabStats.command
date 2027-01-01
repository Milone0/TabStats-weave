#!/bin/bash
# TabStats installer for Lunar Client 1.8.9 (macOS).
# Run it in Terminal:  bash ~/Downloads/Install-TabStats.command
# It installs TabStats and sets Lunar's JVM argument; run it again to update.
# Written for the bash 3.2 and the tools macOS ships: curl, shasum, sqlite3, osascript, unzip.

set -u
set -f            # no globbing when JVM arguments are split on spaces
export LC_ALL=C

McVersion='1.8.9'
ReleaseApi='https://api.github.com/repos/Milone0/TabStats-weave/releases/latest'

UserHome="$HOME"
LunarDb="$UserHome/.lunarclient/db/profiles.db"
InstallDir="$UserHome/.tabstats"
WeaveMods="$UserHome/.weave/mods"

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

# Splits JVM arguments the way Lunar does: on whitespace, except in quotes around an argument or behind = and :
# Puts them into argValues, without the quotes, and argRaws, as they were written.
split_args() {
    local text="$1" value='' raw='' quote='' closed=-2 i c rest open
    argValues=(); argRaws=()
    for ((i = 0; i <= ${#text}; i++)); do
        c="${text:i:1}"
        if [ -z "$c" ] || { [ -z "$quote" ] && [[ $c == [[:space:]] ]]; }; then
            [ -z "$value" ] || { argValues+=("$value"); argRaws+=("$raw"); }
            value=''; raw=''
            continue
        fi
        raw="$raw$c"
        if [ -n "$quote" ]; then
            if [ "$c" = "$quote" ]; then quote=''; closed=$i; else value="$value$c"; fi
            continue
        fi
        open=''
        if [ "$c" = '"' ] || [ "$c" = "'" ]; then
            rest="${text:i+1}"
            case "$value" in ''|*=|*:) open=1 ;; esac
            [ "$closed" -ne $((i - 1)) ] || open=1
            case "$rest" in *"$c"*) ;; *) open='' ;; esac
        fi
        if [ -n "$open" ]; then quote="$c"; else value="$value$c"; fi
    done
}

# The launcher app or the game, which runs on Lunar's own Java under ~/.lunarclient.
lunar_running() {
    pgrep -f 'Lunar Client\.app/Contents/MacOS/' >/dev/null 2>&1 || pgrep -f '/\.lunarclient/jre/' >/dev/null 2>&1
}

printf '%sTabStats installer for Lunar Client %s%s\n' "$Bold" "$McVersion" "$Off"
[ "$(uname -s)" = 'Darwin' ] || fail 'This installer is for macOS. On Windows, use Install-TabStats.bat.'
for tool in curl shasum sqlite3 osascript unzip; do
    command -v "$tool" >/dev/null 2>&1 || fail "$tool is missing; it ships with macOS."
done

# 1. Lunar must be closed: it rewrites its profile database while it runs.
step '[1/4] Checking Lunar Client'
[ -f "$LunarDb" ] || fail "Lunar Client was not found ($LunarDb). Install Lunar Client, launch $McVersion once, quit it and run this again."
tries=0
while lunar_running; do
    tries=$((tries + 1))
    [ "$tries" -le 3 ] && [ -r /dev/tty ] || fail 'Lunar Client is still running. Quit it (Cmd+Q, game and launcher) and run this again.'
    note 'Lunar Client is running. Quit it completely (Cmd+Q on the game and the launcher), then press Enter.'
    read -r _ < /dev/tty
done

# Lunar uses its global arguments only for a profile without any, so they would be lost with the first one.
globalJvm=''
settings="$UserHome/.lunarclient/settings/launcher.json"
if [ -f "$settings" ]; then
    globalJvm="$(json "$settings" '((d.settings || {}).jvmArgs || "").replace(/\s+/g, " ")')" || fail "Cannot read Lunar's settings ($settings)."
fi
profiles="$(db_query "SELECT id, name, IFNULL(jvm_arguments, $(sql_quote "$globalJvm")), IFNULL(lunar_module, '') FROM profiles WHERE game_version = $(sql_quote "$McVersion");" 2>&1)" \
    || fail "Cannot read Lunar's profiles: $profiles"
[ -n "$profiles" ] || fail "Lunar has no $McVersion profile yet. Launch $McVersion once in Lunar, quit it and run this again."
done_ 'Lunar Client found and closed'

# 2. TabStats: the latest release, or a jar next to this file if the user picks it.
step '[2/4] Getting TabStats'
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

# Up to 1.7 TabStats was a mod for Weave Loader, which Lunar cannot start by itself.
unzip -l "$modJar" 'tabstats/agent/Launcher.class' >/dev/null 2>&1 \
    || fail "$modName is an older TabStats that needs Weave Loader. This installer is for newer ones."

# 3. One jar, always under the same name, as that is in Lunar's settings.
step '[3/4] Installing TabStats'
# Lunar splits the JVM arguments on spaces, so the jar's path must not contain one.
case "$InstallDir" in
    *[[:space:]]*) InstallDir="/Users/Shared/TabStats-$(id -u)" ;;
esac
mkdir -p "$InstallDir" || fail "Cannot create $InstallDir."
# What is in there is run, and everybody may write to /Users/Shared: so only for this user
[ -O "$InstallDir" ] && [ ! -L "$InstallDir" ] || fail "$InstallDir belongs to somebody else. Delete it and run this again."
chmod 700 "$InstallDir" || fail "Cannot protect $InstallDir from other users."
target="$InstallDir/TabStats.jar"
cp -f "$modJar" "$target.new" || fail "Cannot copy TabStats to $InstallDir."
# What /ts update put there; it would be started instead when it is newer than a local file picked here.
rm -f "$target.update" || fail "Cannot delete $target.update."
mv -f "$target.new" "$target" || fail "Cannot copy TabStats to $target."
agentArg="-javaagent:$target"
done_ "Installed $modName to $target"

# 4. The JVM argument, per 1.8.9 profile so other versions start without TabStats.
step '[4/4] Adding TabStats to Lunar'
# TabStats used to be a mod for Weave. Weave goes, unless the user has other mods for it.
oldJars=()
keepWeave=''
modFolders="$WeaveMods"
while IFS="$Sep" read -r id name jvm module; do
    split_args "$jvm"
    for token in ${argValues[@]+"${argValues[@]}"}; do
        case "$token" in -Dweave.mods.directory=?*) modFolders="$modFolders
${token#*=}" ;; esac
    done
done <<< "$profiles"
set +f
while IFS= read -r folder; do
    [ -n "$folder" ] || continue
    for jar in "$folder"/*.jar "$folder/$McVersion"/*.jar; do
        [ -f "$jar" ] || continue
        case "$(lower "$(basename "$jar")")" in
            tabstats*) oldJars+=("$jar") ;;
            *) keepWeave=1 ;;
        esac
    done
done <<< "$modFolders"
set -f
lunar_running && fail 'Lunar Client was started meanwhile. Quit it and run this again.'
stamp="$(date +%Y%m%d-%H%M%S)"
for suffix in '' '-wal' '-shm'; do
    if [ -f "$LunarDb$suffix" ]; then
        cp -p "$LunarDb$suffix" "$LunarDb.tabstats-$stamp$suffix" || fail "Cannot back up $LunarDb$suffix."
    fi
done

# Keep the user's own arguments; replace any TabStats or Weave agent, whatever version or path.
replaced='tabstats|weave'
[ -z "$keepWeave" ] || replaced='tabstats'
agentRe='^-javaagent:(.*[/\\])?[^/\\]*('"$replaced"')[^/\\]*\.jar(=.*)?$'
sql="BEGIN IMMEDIATE;"
report=''
while IFS="$Sep" read -r id name jvm module; do
    [ -n "$id" ] || continue
    newJvm=''
    shopt -s nocasematch
    split_args "$jvm"
    for ((i = 0; i < ${#argValues[@]}; i++)); do
        [[ ${argValues[i]} =~ $agentRe ]] && continue
        newJvm="$newJvm${argRaws[i]} "
    done
    shopt -u nocasematch
    newJvm="$newJvm$agentArg"
    sql="$sql
UPDATE profiles SET jvm_arguments = $(sql_quote "$newJvm") WHERE id = $(sql_quote "$id");"
    report="$report  ${Green}Profile '$name': $newJvm${Off}
"
    # TabStats cannot run on Lunar's Forge module (it finds Forge's method names instead).
    case "$(lower "$module")" in
        *forge*)
            sql="$sql
UPDATE profiles SET lunar_module = 'lunar' WHERE id = $(sql_quote "$id");"
            report="$report  ${Yellow}Profile '$name': switched the loader from Forge back to Lunar - TabStats does not run on Forge${Off}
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
[ -z "$keepWeave" ] || note 'Kept Weave Loader, as you have other mods for it.'
# Last, so that the old version still runs if anything before failed
for jar in ${oldJars[@]+"${oldJars[@]}"}; do
    if rm -f "$jar"; then
        note "Removed the old $jar"
    elif [ -n "$keepWeave" ]; then
        fail "Cannot delete the old $jar. Delete it by hand, or the new TabStats stays off."
    else
        note "Cannot delete the old $jar. It is not used any more."
    fi
done

printf '\n%sDone!%s\n' "$Green" "$Off"
echo "Start Lunar Client and launch $McVersion with the normal Lunar loader (not Forge)."
echo 'Hold Tab in a Bedwars, Duels or Skywars lobby; /ts opens the settings.'
echo 'To update TabStats later, type /ts update in game or run this installer again.'
pause
exit 0
