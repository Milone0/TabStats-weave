# TabStats-weave

Hypixel stats directly in your 1.8.9 tablist: Bedwars, Duels and Skywars.

This is a port of [DirectivesMods/TabStats](https://github.com/DirectivesMods/TabStats) 1.3.0
from Forge to [Weave Loader](https://github.com/Weave-MC/Weave-Loader), so that it runs on
**Lunar Client 1.8.9**. Upstream closes its README with *"This does not work on Lunar - if
someone wants to port it to Weave you may."* - this is that port.

Curious *why* Lunar cannot load the Forge build, or need to fix a bug?
See [TECHNICAL.md](TECHNICAL.md).




## Quick install

**You need:** Lunar Client with Minecraft **1.8.9**, launched at least once.

**Download** the installer for your system. If the browser shows it as text, right-click
the link and save it (*Save link as...*, in Safari *Download Linked File*).

| Windows | macOS |
|---|---|
| [`Install-TabStats.bat`](https://github.com/Milone0/TabStats-weave/raw/main/installer/Install-TabStats.bat) | [`Install-TabStats.command`](https://github.com/Milone0/TabStats-weave/raw/main/installer/Install-TabStats.command) |

**What you do:**

1. Close Lunar completely: the game and the launcher. On Windows also the tray icon, on
   macOS quit both with Cmd+Q.
2. Run the installer:
   - **Windows:** double-click `Install-TabStats.bat`. If Windows warns about an unknown
     file, choose *More info* → *Run anyway*.
   - **macOS:** open **Terminal** (Cmd+Space, type *Terminal*) and run
     `bash ~/Downloads/Install-TabStats.command`. If you saved it elsewhere, type `bash `
     and drag the file into the window. Double-clicking does not work: macOS refuses to run
     a downloaded script.
3. Start Lunar and launch 1.8.9 with the normal Lunar loader, not Forge.

To update TabStats later, type `/ts update` in game, or run the installer again.

**What the installer does by itself** (`~` is your user folder, `%USERPROFILE%` on Windows):

- downloads TabStats from the [latest release](https://github.com/Milone0/TabStats-weave/releases/latest).
  If a `TabStats-*.jar` lies next to the installer, it asks which of the two to use; without
  internet it takes that one
- downloads Weave Loader 1.4.0 into `~/.weave/loader`, checked against its SHA-256
- downloads the vanilla 1.8.9 jar from Mojang, which Weave needs, but only if it is missing
- puts TabStats into `~/.weave/mods/1.8.9` and removes other TabStats jars there and in
  `~/.weave/mods`, since Weave loads both folders
- adds Weave to every Lunar 1.8.9 profile (the `-javaagent` JVM argument). It keeps your other
  arguments and replaces an older Weave entry. If a profile is set to Forge, it switches it
  back to the Lunar loader, because Weave does not run on Forge
- backs up Lunar's profile list first, as `~/.lunarclient/db/profiles.db.tabstats-<date>`

It needs nothing installed besides Lunar: it uses only what Windows or macOS ship with.




## Manual install

<details>
<summary>Show the steps, if you would rather not use the installer</summary>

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

**2. Install the mod.** Download the `TabStats-weave-*.jar` from the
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

</details>

To build the mod yourself, see [Build from source](TECHNICAL.md#build-from-source).

## Use

Join a Bedwars, Duels or Skywars lobby on Hypixel and hold **Tab**. Scroll with the mouse
wheel while Tab is held.

### Commands

**TabStats itself**

| Command | What it does |
|---|---|
| `/ts` or `/tabstats` | opens the menu |
| `/ts where` | says whether TabStats is active where you are, and why |
| `/ts version` or `/ts v` | shows which version of TabStats you have |
| `/ts checkupdate` | says whether a newer version is out |
| `/ts update` | installs the newest version. It loads the next time you start Minecraft |

**Stats per gamemode**

Every row does the same thing, each command for its own gamemode.

| Bedwars | Skywars | Duels | What it does |
|---|---|---|---|
| `/bw` | `/sw` | `/duels` | lists the commands and all stat names of that gamemode |
| `/bw <player ...>` | `/sw <player ...>` | `/duels <player ...>` | stats of one or more players in your chat |
| `/bw <player ...> <stat ...>` | `/sw <player ...> <stat ...>` | `/duels <player ...> <stat ...>` | only those stats, in the order you typed them, e.g. `/bw Hans Klaus fkdr wlr` |
| `/bw p [stat ...]` | `/sw p [stat ...]` | `/duels p [stat ...]` | everyone in your party, e.g. `/duels p wlr` |
| `/bw session` | `/sw session` | `/duels session` | your own stats since you started Minecraft |
| `/bw session reset` | `/sw session reset` | `/duels session reset` | starts that count from zero again |
| `/bw weekly` | `/sw weekly` | `/duels weekly` | your own stats since Monday, over every start of Minecraft |
| `/bw monthly` | `/sw monthly` | `/duels monthly` | the same since the 1st of the month |
| `/bw shout` | `/sw shout` | `/duels shout` | *sends* the good players of the other teams into the chat you are in (see below) |
| `/bw shout all` (or `.`) | `/sw shout all` (or `.`) | `/duels shout all` (or `.`) | the same, for everyone in the game |
| `/bw shout red blue` | `/sw shout red blue` | `/duels shout red blue` | the same, for those teams |
| `/bw shout Hans Klaus` | `/sw shout Hans Klaus` | `/duels shout Hans Klaus` | the same, for those players; works outside a game too |
| `/shout /bw shout ...` | `/shout /sw shout ...` | `/shout /duels shout ...` | the same, to everyone in the game, packed into one message. `/shout` works once a minute |

- `session`, `weekly` and `monthly` count wins and kills, in Bedwars also finals and beds. Duels
  counts all its modes together.
- `shout` writes into team chat in a game, or party chat after `/chat p`. What counts as good
  is set under *Shout Settings...*

### Menu (`/ts`)

<details>
<summary>Show what each menu entry does</summary>

- **Stats Source...**: where stats come from; always exactly one is in use.
  - **Bordic** (default): no key needed. Stats are up to about a day old and have no
    winstreaks, and in Duels no title, so the tab leaves out those columns
    (`WS`, `BWS`, `TITLE`) and they are grayed out under *Stat Columns...*. Players Bordic does not know show no
    stats.
  - **Hypixel API**: live and complete stats. It needs your own key from the
    [Developer Dashboard](https://developer.hypixel.net/dashboard). A key that Hypixel stops
    accepting switches back to Bordic by itself.
  - If the source in use is down or throttles you, the mod asks the other one until it is back. Falling back on
    Hypixel needs a saved key. Your choice in the menu stays as it is.
- **Blacklists...**: cheater and sniper tags in a `TAG` column (Bedwars only), from **Urchin**
  and **Xadia**. Each needs its own key; its settings say where to get one.
- **Stat Columns...**: which columns are shown and in what order, per gamemode. This
  includes **HP** (everyone's health once the game has started, on by default), **PING** (a player's usual ping,
  off by default; Hypixel shows everyone with a ping of 1) and **SEEN** (how many
  games you shared with a player since you started Minecraft, off by default). **Sort teams**
  sorts each team by one of the columns, highest first, instead of by name.
- **Shout Settings...**: what counts as a good player for `/bw shout`, `/sw shout` and
  `/duels shout`; **For: ...** switches between their rules. With Bordic as the source, rules for `WS` and `BWS` are
  grayed out and skipped; if there is no other rule, nobody counts as good by stats. It can also shout at the start of
  every Bedwars game by itself, 4 players at most. In Solo it only does so with
  **In Solo** switched on (off by default), since everyone in the game would read it.
  **Auto: Tagged only** makes it report players with a blacklist tag instead of good ones, by team,
  name and tag without any stats (`Red: Hans Closet Cheater`), and hides the rules for good ones; *Which tags...* picks the tags that count.
- **Game Info...**: messages during a Bed Wars game that only you see, both off by default.
  **Bed Alert** plays a sound and writes a chat line when a player of another team comes
  within 30 blocks of your bed. **Obsidian Alert** writes a chat line, without a sound, when
  another team's bed has obsidian around it. For a bed too far away you are told once you get closer.
  It says `Someone` until it is known whose bed it is, which the mod learns from where players spawn.
- **Quality of Life...**: small helpers.
  **Name Mention** (on by default) writes the stats of whoever writes your name in the chat of a main lobby,
  at most once a minute per player: like `/bw` in a Bed Wars lobby, `/sw` in a Skywars and `/duels` in a Duels one. Not in
  the lobby where you wait for a game. Case does not matter, and about 80% of the name has to be right:
  one mistake per 5 letters, such as a missing one. In a name of 5 or 6 letters a wrong letter does not count as one:
  `might` is not `Night`. While you are nicked, both your real name and your nick count.
  **Auto Claim Reward** (off by default) picks up everything the Delivery Man has once you click him: it clicks the
  monthly and daily rewards, then picks one of the three cards of the website's daily reward for you. Its name opens
  the settings: choose your rank there first, or it cannot be switched on (`No Rank` is a choice too). The rank
  decides which monthly rewards are clicked. The list below it decides which card is picked: the one that is highest
  in it. Your Reward Tokens are used up too. Hypixel closes the menu after each reward, so the mod opens it again with
  `/delivery`. If you have no rank on Hypixel, you wait for as long as the video would take. Close the menu to stop
  it, or have another screen open when the mod would open it again; a card whose link is in the chat already is still
  picked. When everything is claimed, the chat says so and the menu is closed.
  **Hypixel forbids automation, so this can get you banned.** Use it at your own risk.
  **Name Completion** (on by default) shows the rest of a player name in gray while you type it in the chat, and Tab
  fills it in. It knows who wrote to you or invited you to a party in the last 10 minutes, your party, the players of this
  game and the last one, and your online friends, in this order. It starts with the second letter, in a command with the first,
  and right after `/msg `, `/p invite ` or `/bw `.
  Tab again puts in the next name that fits what you typed. It takes the place of the Tab of Lunar and the server in the
  chat: when the mod knows no name, nothing happens. For this the mod sends a hidden `/party list` when you join Hypixel, and
  reads who of your friends is online.
  **Auto Requeue** (off by default) leaves a pre-game lobby for another game of the same mode when a player you do not
  want to meet is in it, or when you do not like its map. It never leaves a running game, nor does anything in other lobbies.
  Its name opens the settings, with a menu each for players and maps. Switching Auto Requeue off switches both off, and
  switching it on again brings back what was on. With both switched off, Auto Requeue is off too:
  **Players** works like auto shout but is kept apart: good players by a minimum per stat, or **Tagged only** by blacklist tags.
  `WS` and `BWS` are skipped with Bordic here as well.
  **Maps** is a blacklist: click the maps you do not want, or search for them. A map missing in the list can be typed in.
  **Game** switches between the maps of Bed Wars and SkyWars, each with a blacklist of its own. **Mode** lists only the maps of one mode:
  Solo & Doubles or 3s & 4s, in SkyWars Solo & Doubles, Mini or Mega. Maps you typed in are listed under **All**. **This map** puts
  the map you are on right now on the blacklist, or takes it off again.
  **Slow gen** blacklists all Bed Wars maps with slow generators at once. In the list those have a golden star, and blacklisted maps are red.
  Hypixel does not tell which maps are slow, so
  the mod has a list of its own (as of December 2026). With every start it adds new Bed Wars maps and their speed from a
  [list kept by players](https://jaayminecraft.github.io/bedwars/). The SkyWars maps are fixed.
  After 10 lobbies left in a row it rests for a minute.
  The mod cannot tell a private game, or a map you picked yourself, from any other: switch **Maps** off for those.
  In the new lobby your chat says why, only for you: `RQ because of Hans: FKDR:12.3 | Sniper (Urchin: ...)`.
  It names only the stats that reached your minimum, and a tag or nick only if those count.
  If you are still in the same lobby after 4 seconds, your chat says that it failed, and it does not try again there.
  Hypixel hides who is in the lobby, so **only players who write in its chat are recognised**. Your party never
  counts; in a party, only its leader can queue, so it pauses while that is somebody else. An open chat or menu holds it back.
  For this the mod sends the hidden `/party list` too, even with Name Completion off. The mod
  cannot tell when somebody who wrote leaves again, so it may leave a lobby they are no longer in.
  This is automation as well: use it at your own risk.
- **Mod** and **Header/Footer**: switch the mod or the tab's header and footer on or off.

In *Stats Source...* and *Blacklists...*, a source's name opens its settings, the small
button beside it turns it on or off, and whatever is on is written green.

</details>

### Good to know

<details>
<summary>Show details on loading, sessions, SEEN, privacy and where settings are stored</summary>

- A player whose stats are still loading shows `...`; `?` means they could not be loaded,
  and the mod does not ask again until the next game.
- In a game, your own team's rows are tinted in the team colour, your own row the strongest.
- In a pre-game lobby, players who write in chat are added to the tab with their stats. In
  Bed Wars, a line above the tab counts the full parties that joined after you.
- `/bw session`, like `/sw session` and `/duels session`, counts what the game writes in chat, so it is live and needs no key. It starts at
  zero with every start of Minecraft. Your nick is remembered over a restart. If you took it without the mod, nick yourself again,
  or your kills, finals and wins are missed.
- `/bw weekly` and `/bw monthly` add up the same counts, saved per day in
  `tabstats\bedwars-history-<uuid>.json`, one file per account; Skywars and Duels have their own. Only games played with the mod on this computer are in there, and
  only from the version on that brought these commands. `/bw session reset` leaves them alone.
- Leaving a game before it is over counts as a loss, and so does closing Minecraft. In Bed Wars a loss also counts as soon as your whole team is out. When you come back into the same
  game, with `/rejoin` or by connecting to Hypixel again, that loss is taken back and the result counts. Skywars has no way back. Duels started with `/duel` or within
  your party are left out, and so are private games with modifiers, since Hypixel does not count them either.
- `SEEN` helps to spot snipers: `×3` means this is the third game with that player, no matter
  in which gamemodes. It shows from `×2` on and stands out from `×3` on. Your friends and party get
  a number as well. Nicked players are counted by their nick, so a new nick starts over. The count
  starts at zero with every start of Minecraft, and runs while the column is off too.
- Outside Hypixel, the mod switches itself off; `/ts` still opens the menu.
- Bordic and the PING column send the UUIDs of the players in your games, of those you look up, and of those who write your name in a main lobby, to
  [bordic.xyz](https://bordic.xyz). Active blacklists send them to Urchin or Xadia.
  With the Hypixel API as the source, they go to Hypixel instead of the Bordic stats. While one of the two is down,
  they go to the other (to Hypixel only with a saved key).
- Names the tab does not list - typed into a command, or read in the chat of a game or its lobby, or of someone
  who writes your name in a main lobby - are sent to
  Mojang to find the player, and to [playerdb.co](https://playerdb.co) if Mojang does not answer.
- At every start the mod loads the Bed Wars maps from [jaayminecraft.github.io](https://jaayminecraft.github.io/bedwars/). Nothing
  about you or other players is sent along.
- Settings and keys are stored in `tabstats/config.json` in the game folder (`%APPDATA%\.minecraft` on Windows,
  `~/Library/Application Support/minecraft` on macOS), in plain text.

</details>

## Did it work?

<details>
<summary>Show how to check that TabStats loaded</summary>

`~/.weave/logs/latest.log` should open with:

```
[..] Attached Weave
[..] Discovered 1 total mod files
[..] Weave initialized in ....ms
```

If `Attached Weave` is missing, the JVM argument never reached the game. Check
`* Custom JVM Arguments:` in `~/.lunarclient/logs/launcher/main.log`. More troubleshooting
is in [TECHNICAL.md](TECHNICAL.md#9-debugging).

</details>

## Notes

- Not affiliated with or endorsed by Hypixel. API-based stat mods are permitted there.
- Injecting into Lunar Client conflicts with Lunar Client's Terms of Service. Moonsworth
  can break or act against this at any time. Your call.
- License: WTFPL, inherited from upstream. Credits to @exejar, @yabqy and @DirectivesMods
  for TabStats, and to the Weave-MC team for the loader.
