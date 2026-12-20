# TabStats (Weave port)

Hypixel stats directly in your 1.8.9 tablist: Bedwars, Duels and Skywars.

This is a port of [DirectivesMods/TabStats](https://github.com/DirectivesMods/TabStats)
from Forge to [Weave Loader](https://github.com/Weave-MC/Weave-Loader), so that it runs on
**Lunar Client 1.8.9**. Upstream closes its README with *"This does not work on Lunar - if
someone wants to port it to Weave you may."* - this is that port.

Curious *why* Lunar cannot load the Forge build, or need to fix a bug?
See [TECHNICAL.md](TECHNICAL.md).

## Quick install (Windows)

**You need:**

- Windows. On a Mac, see [Quick install (macOS)](#quick-install-macos)
- Lunar Client with Minecraft **1.8.9**, launched at least once

**Download:** [`Install-TabStats.bat`](https://github.com/Milone0/TabStats-weave/raw/main/installer/Install-TabStats.bat)
— if the browser shows the file as text, right-click the link and choose *Save link as...*.

**What you do:**

1. Close Lunar completely: the game, the launcher, and the tray icon.
2. Double-click `Install-TabStats.bat`. If Windows warns about an unknown file, choose
   *More info* → *Run anyway*.
3. Start Lunar and launch 1.8.9 with the normal Lunar loader, not Forge.

To update TabStats later, run it again.

**What the installer does by itself:**

- downloads TabStats from the [latest release](https://github.com/Milone0/TabStats-weave/releases/latest),
  or uses a `TabStats-*.jar` lying next to it
- downloads Weave Loader 1.4.0 into `%USERPROFILE%\.weave\loader`, checked against its
  SHA-256
- downloads the vanilla 1.8.9 jar from Mojang, which Weave needs, but only if it is missing
- puts TabStats into `%USERPROFILE%\.weave\mods\1.8.9` and removes older TabStats jars there
- adds Weave to every Lunar 1.8.9 profile (the `-javaagent` JVM argument). It keeps your other
  arguments and replaces an older Weave entry. If a profile is set to Forge, it switches it
  back to the Lunar loader, because Weave does not run on Forge
- backs up Lunar's profile list first, as
  `%USERPROFILE%\.lunarclient\db\profiles.db.tabstats-<date>`

## Quick install (macOS)

**You need:**

- Lunar Client with Minecraft **1.8.9**, launched at least once

**Download:** [`Install-TabStats.command`](https://github.com/Milone0/TabStats-weave/raw/main/installer/Install-TabStats.command)
— if the browser shows the file as text, right-click the link and choose *Download Linked File*
(Safari) or *Save link as...*.

**What you do:**

1. Quit Lunar completely: Cmd+Q on the game and on the launcher.
2. Open **Terminal** (Cmd+Space, type *Terminal*) and run:

   ```bash
   bash ~/Downloads/Install-TabStats.command
   ```

   If you saved it elsewhere, type `bash ` and drag the file into the Terminal window.
   Double-clicking it does not work as downloaded: macOS refuses to run it.
3. Start Lunar and launch 1.8.9 with the normal Lunar loader, not Forge.

To update TabStats later, run it again.

It does the same as the Windows installer, with macOS paths: Weave goes to
`~/.weave/loader`, TabStats to `~/.weave/mods/1.8.9`, the vanilla jar (if missing) to
`~/Library/Application Support/minecraft/versions/1.8.9`, and the backup of Lunar's profile
list to `~/.lunarclient/db/profiles.db.tabstats-<date>`. It uses only tools that come with
macOS.

## Manual install

**You need:**

- Lunar Client with Minecraft **1.8.9**
- The vanilla `1.8.9.jar`, at
  `%APPDATA%\.minecraft\versions\1.8.9\1.8.9.jar` on Windows and
  `~/Library/Application Support/minecraft/versions/1.8.9/1.8.9.jar` on macOS. Weave reads it to build its
  mappings. If it is missing, launch 1.8.9 once in the official Minecraft launcher, or point
  Weave elsewhere with `-Dweave.vanilla.jar.path=...`

**1. Get Weave Loader.** Download `Weave-Loader-Agent-1.4.0.jar` from the
[Weave releases](https://github.com/Weave-MC/Weave-Loader/releases) and put it somewhere
permanent. Lunar uses this exact path on every launch.

**2. Install the mod.** Download `TabStats-1.3.0-weave.7.jar` from the
[latest release](https://github.com/Milone0/TabStats-weave/releases/latest). Copy it into
Weave's mods folder for 1.8.9 (create the folder if needed), and delete any older TabStats
jar there:

| OS | Path |
|---|---|
| Windows | `%USERPROFILE%\.weave\mods\1.8.9\` |
| macOS / Linux | `~/.weave/mods/1.8.9/` |

The `1.8.9` subfolder matters: jars placed directly in `mods/` load on *every* Minecraft
version.

**3. Add Weave to Lunar.** In the Lunar launcher:

- open **Settings**, and turn on **Advanced Mode** in the left sidebar. The JVM field is
  hidden without it. Once the argument is saved, you can turn Advanced Mode off again
- open your **1.8.9 profile's** settings and find **JVM Arguments**. The profile's field
  is better than the global one under *Settings → Game*, because then Weave attaches only
  to 1.8.9
- set it to, with your own path:

```
-javaagent:C:/path/to/Weave-Loader-Agent-1.4.0.jar
```

Use forward slashes. The path must not contain spaces, because the launcher splits the
field on spaces.

**4. Launch** version 1.8.9 with the module set to **Lunar**, not Forge.

### Build from source

Building needs **JDK 17** or newer:

```bash
git clone https://github.com/Milone0/TabStats-weave.git
cd TabStats-weave
./gradlew build          # Windows: gradlew.bat build
```

The first run downloads Gradle, the Weave artifacts and the Minecraft libraries, and remaps
the vanilla jar, which takes a few minutes. The result is
`build/libs/TabStats-1.3.0-weave.7.jar`. `build` also runs the unit tests; `./gradlew test`
runs only the tests. If `java` is not on your `PATH`, run
`JAVA_HOME=/path/to/jdk-17 ./gradlew build`.

## Use

Join a Bedwars, Duels or Skywars lobby on Hypixel and hold **Tab**. Scroll with the mouse
wheel while Tab is held.

### Commands

| Command | What it does |
|---|---|
| `/tabstats` or `/ts` | opens the menu |
| `/ts where` | says whether TabStats is active where you are, and why |
| `/bw <player> [player ...]` | Bedwars stats of those players in your chat |
| `/bw <player> ... <stat> ...` | only those stats, in the order you typed them, e.g. `/bw Hans Klaus fkdr wlr` |
| `/bw p [stat ...]` | everyone in your party |
| `/bw shout` | *sends* the good players of the other teams into the chat you are in (team chat in a game, party chat after `/chat p`). What counts as good is set under *Shout Settings...* |
| `/bw shout all` (or `.`) | the same, for everyone in the game |
| `/bw shout red blue` | the same, for those teams |
| `/bw shout Hans Klaus` | the same, for those players; works outside a game too |
| `/shout /bw shout ...` | the same, to everyone in the game, packed into one message. `/shout` works once a minute |

`/bw` on its own lists the commands and all stat names.

### Menu (`/ts`)

- **Stats Source...**: where stats come from; always exactly one is in use.
  - **Bordic** (default): no key needed. Stats are up to about a day old, have no
    winstreaks, and in Duels no title or best winstreak. Players Bordic does not know show no
    stats.
  - **Hypixel API**: live and complete stats. It needs your own key from the
    [Developer Dashboard](https://developer.hypixel.net/dashboard). A key that Hypixel stops
    accepting switches back to Bordic by itself.
- **Blacklists...**: cheater and sniper tags in a `TAG` column (Bedwars only), from **Urchin**
  and **Xadia**. Each needs its own key; its settings say where to get one.
- **Stat Columns...**: which columns are shown and in what order, per gamemode. This
  includes **HP** (everyone's health, on by default) and **PING** (a player's usual ping,
  off by default; Hypixel shows everyone with a ping of 1).
- **Shout Settings...**: what counts as a good player for `/bw shout`. It can also shout at
  the start of every game by itself.
- **Bed Alert** (off by default): in Bed Wars, a sound and a chat line only you see when a
  player of another team comes within 30 blocks of your bed.
- **Mod** and **Header/Footer**: switch the mod or the tab's header and footer on or off.

In *Stats Source...* and *Blacklists...*, a source's name opens its settings, the small
button beside it turns it on or off, and whatever is on is written green.

### Good to know

- In a pre-game lobby, players who write in chat are added to the tab with their stats. In
  Bed Wars, a line above the tab counts the full parties that joined after you.
- Outside Hypixel, the mod switches itself off; `/ts` still opens the menu.
- Bordic and the PING column send the UUIDs of the players in your games to
  [bordic.xyz](https://bordic.xyz). Active blacklists send them to Urchin or Xadia.
- Settings and keys are stored in `%APPDATA%\.minecraft\tabstats\config.json`, in plain text.

## Did it work?

`~/.weave/logs/latest.log` should open with:

```
[..] Attached Weave
[..] Discovered 1 total mod files
[..] Weave initialized in ....ms
```

If `Attached Weave` is missing, the JVM argument never reached the game. Check
`* Custom JVM Arguments:` in `~/.lunarclient/logs/launcher/main.log`. More troubleshooting
is in [TECHNICAL.md](TECHNICAL.md#9-debugging).

## Notes

- Not affiliated with or endorsed by Hypixel. API-based stat mods are permitted there.
- Injecting into Lunar Client conflicts with Lunar Client's Terms of Service. Moonsworth
  can break or act against this at any time. Your call.
- License: WTFPL, inherited from upstream. Credits to @exejar, @yabqy and @DirectivesMods
  for TabStats, and to the Weave-MC team for the loader.
