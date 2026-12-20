# TabStats (Weave port)

Hypixel stats directly in your 1.8.9 tablist: Bedwars, Duels and Skywars.

This is a port of [DirectivesMods/TabStats](https://github.com/DirectivesMods/TabStats)
from Forge to [Weave Loader](https://github.com/Weave-MC/Weave-Loader), so that it runs on
**Lunar Client 1.8.9**. Upstream closes its README with *"This does not work on Lunar - if
someone wants to port it to Weave you may."* - this is that port.

On plain Forge 1.8.9, use upstream instead. Nothing here improves on it.

Curious *why* Lunar cannot load the Forge build, or need to fix a bug?
See [TECHNICAL.md](TECHNICAL.md).

## Requirements

- Lunar Client with Minecraft **1.8.9**
- Optional: a Hypixel API key from the [Developer Dashboard](https://developer.hypixel.net/dashboard)
  (the old in-game `/api new` was removed in 2023). Without one, stats come from the
  [bordic.xyz](https://bordic.xyz) cache: up to about a day old, no winstreaks, and in Duels
  no title or best winstreak. A line above the tab says so, and `/bw` adds the age to each
  player
- The vanilla `1.8.9.jar` at `%APPDATA%\.minecraft\versions\1.8.9\1.8.9.jar`
  — Weave reads it to build its mappings. The installer downloads it from Mojang if it is
  missing; otherwise launch 1.8.9 once in the official Minecraft launcher, or point Weave
  elsewhere with `-Dweave.vanilla.jar.path=...`
- **JDK 17** or newer — only if you build the mod yourself

## Quick install (Windows)

1. Download `Install-TabStats.bat` from the
   [latest release](https://github.com/Milone0/TabStats-weave/releases/latest).
2. Launch 1.8.9 in Lunar once if you never have, then close Lunar completely.
3. Double-click `Install-TabStats.bat`. If Windows warns about an unknown file, choose
   *More info* → *Run anyway*.
4. Start Lunar and launch 1.8.9 with the normal Lunar loader, not Forge.

The installer:

- downloads TabStats from the latest release, or uses a `TabStats-*.jar` lying next to it
- downloads Weave Loader 1.4.0 into `%USERPROFILE%\.weave\loader`, checked against its
  SHA-256
- downloads the vanilla 1.8.9 jar from Mojang, but only if it is missing
- replaces older TabStats jars in `%USERPROFILE%\.weave\mods\1.8.9`
- adds the `-javaagent` argument to every Lunar 1.8.9 profile, in place of any older Weave
  agent, and keeps your other arguments. It switches a profile's loader from Forge back to
  Lunar, because Weave does not run on Forge
- backs up Lunar's profile database first, as
  `%USERPROFILE%\.lunarclient\db\profiles.db.tabstats-<date>`

Run it again to update TabStats. The [manual steps](#install) below do the same by hand,
and are the way on macOS and Linux.

## Get the jar

Download `TabStats-1.3.0-weave.6.jar` from the
[latest release](https://github.com/Milone0/TabStats-weave/releases/latest). That is all
the manual install needs — continue at [Install](#install).

To build it from source instead, e.g. to change something:

```bash
git clone https://github.com/Milone0/TabStats-weave.git
cd TabStats-weave
./gradlew build          # Windows: gradlew.bat build
```

The first run downloads Gradle, the Weave artifacts and the Minecraft libraries, and
remaps the vanilla jar — expect a few minutes. Result: `build/libs/TabStats-1.3.0-weave.6.jar`.

`build` also runs the unit tests in `src/test`, which cover the parts that read Hypixel's chat
(names, `/party list`, `/locraw`) and the column layout. `./gradlew test` runs just those.

If `java` is not on your `PATH`, point Gradle at a JDK explicitly:

```bash
JAVA_HOME=/path/to/jdk-17 ./gradlew build
```

## Install

**1. Get Weave Loader.** Download `Weave-Loader-Agent-1.4.0.jar` from the
[Weave releases](https://github.com/Weave-MC/Weave-Loader/releases) and put it somewhere
permanent — Lunar will reference this exact path on every launch.

**2. Install the mod.** Copy the built jar into Weave's version-specific mods folder
(create it if needed):

| OS | Path |
|---|---|
| Windows | `%USERPROFILE%\.weave\mods\1.8.9\` |
| macOS / Linux | `~/.weave/mods/1.8.9/` |

The `1.8.9` subfolder matters: jars placed directly in `mods/` load on *every* Minecraft
version.

**3. Add the agent to Lunar.** In the Lunar launcher:

- open **Settings**, and turn on **Advanced Mode** in the left sidebar
  — the next field is hidden without it, even from the search box
- go to **Game** and find **JVM Arguments**
- set it to, with your own path:

```
-javaagent:C:/path/to/Weave-Loader-Agent-1.4.0.jar
```

Use forward slashes. The path must not contain spaces — the launcher splits the field on
spaces. Prefer the **profile** field over the global one, so Weave only attaches to 1.8.9
and not to your other versions.

**4. Launch** version 1.8.9 with the module set to **Lunar** — not Forge.

## Use

- `/tabstats` (or `/ts`) opens the menu. *Stats Source...* and *Blacklists...* list their
  sources the same way: the source's name opens its settings, the small button beside it
  turns it on or off, and what is on is written green. What a source is like is said in
  its settings. A source that needs a key is turned on
  only once it accepted the key - without one, the small button leads to the key field.
  - Stats sources, always exactly one in use (*Use* / *In use*):
    - **Bordic** (default): no key, see Requirements; its button says what to expect
    - **Hypixel API**: the key field. A key Hypixel stops accepting switches back to Bordic by
      itself
- join a Bedwars, Duels or Skywars lobby and hold Tab
- scroll with the mouse wheel while Tab is held
- besides the stats, two columns filled while the tab is open. Like every column they
  can be switched off and moved under `/ts` → *Stat Columns...*, per gamemode; `/bw` and
  `/bw shout` leave them out:
  - **HP** (on by default): everyone's health, from the scoreboard objective Hypixel titles
    with a heart; players within render distance also without one
  - **PING** (off by default): Hypixel tells every client in a game that everyone has a
    ping of 1, so this shows the player's *usual* ping instead, e.g. `~126` - the average of
    the latest day [bordic.xyz](https://bordic.xyz) recorded for them. Not every player has
    one. Switching it on sends the UUIDs of the players in your games to bordic.xyz; nothing
    is sent while it is off
- in a pre-game lobby, every player that writes something in chat is added to the tab list
  with their stats, even though the lobby gives them no tab entry — enough to decide
  whether to skip the lobby before it starts. Those rows disappear again once the game
  begins, or when the player leaves
- in a Bed Wars pre-game lobby, a line above the tab list counts the **full parties** that
  joined after you: 2 players in Doubles, 3 in 3v3v3v3, 4 in 4v4v4v4 and 4v4. A party is
  told by its members joining at the same moment; when one of them leaves, the count goes
  down again, and back up if they return. Your own party is not counted, and neither is
  anyone who was in the lobby before you
- `/bw <player>` writes Bedwars stats into your chat, for players that are nowhere near you:
  - `/bw Hans Klaus` — both players, with the stats the menu is set to show, in that order
  - `/bw Hans Klaus fkdr` — only the FKDR of both; name any stats after the players, and
    they are shown in the order you typed them, even ones switched off in the menu
  - `/bw p` — everyone in your party (`/bw p fkdr` for one stat); says so when you are in none
- `/bw shout` *sends* what the tab shows into the chat you are in (team in a game, party
  after `/chat p`): one message per player, team first, then the tab's columns —
  `Red: Hans STAR:412 WS:12 FKDR:3.45 ...`. Plain text only, since players can send neither
  colours nor line breaks, and at most 100 characters per message. Messages go out a second
  apart.
  - `/bw shout` — only the good players of the other teams; what counts as good is set
    under `/ts` → *Shout Settings...* (a minimum per stat, any or all of them)
  - `/bw shout all` (or `.`) — everyone in the game
  - `/bw shout red blue` — everyone in those teams
  - `/bw shout Hans Klaus` — those players; works outside a game too
  - `/shout /bw shout ...` — the same, but to everyone in the game. `/shout` works once a
    minute, so this packs everything into one message (`Red: A | B // Blue: C`) with as
    much as fits; what did not fit is shown only to you
  - *Shout Settings...* can also run `/bw shout` by itself at the start of every game
- *Bed Alert* (menu, off by default): in Bed Wars, a chat line only you see, with a sound,
  when a player of another team comes within 30 blocks of your bed — once per approach,
  again after they went back beyond 36. Invisible players count too; players waiting to
  respawn do not. Stops once your bed is broken. Nothing is sent to the server
- the menu also toggles the mod and the header/footer
- on any server other than Hypixel, and in singleplayer, the mod switches itself off: vanilla
  tab list, no API calls, and `/bw` goes to that server. `/tabstats` still opens the menu
- optional: cheater and sniper tags (Bedwars only, `TAG` column) from blacklists - `/tabstats`
  -> *Blacklists...*. Urchin and Xadia, each with its own key; one or both can be on (*On* /
  *Off*), and the tab shows the most serious tag of either. Keys: Urchin's comes from its bot,
  via the Discord linked on [urchin.gg](https://urchin.gg); xadia.club does not say, its
  Discord (linked there) is the place to ask. In Xadia's settings its tags can
  be limited to verified ones (the default). Without an active blacklist the `TAG` column is
  not drawn

Settings and keys live in `%APPDATA%\.minecraft\tabstats\config.json`, in plaintext.

## Did it work?

`~/.weave/logs/latest.log` should open with:

```
[..] Attached Weave
[..] Discovered 1 total mod files
[..] Weave initialized in ....ms
```

No `Attached Weave` means the JVM argument never reached the game — check
`* Custom JVM Arguments:` in `~/.lunarclient/logs/launcher/main.log`. Further
troubleshooting is in [TECHNICAL.md](TECHNICAL.md#9-debugging).

## Notes

- Not affiliated with or endorsed by Hypixel. API-based stat mods are permitted there.
- Injecting into Lunar Client conflicts with Lunar Client's Terms of Service. Moonsworth
  can break or act against this at any time. Your call.
- License: WTFPL, inherited from upstream. Credits to @exejar, @yabqy and @DirectivesMods
  for TabStats, and to the Weave-MC team for the loader.
