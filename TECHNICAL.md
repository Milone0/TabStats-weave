# TabStats on Lunar Client — technical notes

Everything a maintainer needs: why the Forge build cannot work on Lunar, how TabStats gets
in, what the port changed and why, and how to debug it. Claims here were verified against
the shipped bytecode and runtime logs on Lunar Client 1.8.9 (2026-09), not inferred from
documentation.

## 1. Why Lunar's Forge module cannot load this mod

Lunar Client ships a real Forge 1.8.9 and offers a `Forge` module in its launcher, so the
obvious approach is to drop the Forge jar into a mods folder. It does not work, and no
folder, manifest tweak or launcher setting changes that.

What Lunar ships in `~/.lunarclient/offline/multiver/`:

- `Forge_v1_8.jar` — the genuine Forge universal jar: FML, `forge.srg`,
  `deobfuscation_data-1.8.9.lzma`, `ClientCommandHandler`, `RenderGameOverlayEvent`
- `forge-0.1.0-SNAPSHOT-all.jar` — Lunar's `com.moonsworth.lunar.forge` integration,
  containing `forge/mcp_searge_1.8.9.kin`, an SRG mapping table that even includes
  `field_175196_v`, the field this mod reflects on
- `lunar-platform-mappings-v1_8.jar` — `v1_8_inflight_forge.kin`

So the pieces are all present. The module still refuses. Decompiled
(`RuntimeForgeIchorModule`, obfuscated names replaced with readable ones):

```java
public List<IchorMod> getMods(LaunchArgs args) {
    IchorAPI.doNotCacheClasses();
    Mode mode = Mode.from(args...);
    ArrayList<IchorMod> list = new ArrayList<>();
    if (mode == FORGE || mode == OPTIFORGE) {
        addLoadingPlugin("net.minecraftforge.fml.relauncher.FMLCorePlugin");
        addLoadingPlugin("net.minecraftforge.classloading.FMLForgePlugin");
    }
    return list;          // always empty; no directory is ever scanned
}
```

Three findings, together conclusive:

1. The contributed mod list is **hardcoded empty**. Only the two FML core plugins are
   registered.
2. The method holding the string `Loading local mod file ` is `private synthetic` — a
   lambda body that nothing in the class calls. Dead code, apparently inherited from the
   Fabric module. That is why the line never appears in any log.
3. Mods are registered by explicit `(name, class)` pair:
   `loadMod(args, name, modClass, ModDiscoverer)` → `ModContainerFactory.build(...)` →
   `Loader.instance().mods.add(container)`. The only mod name referenced anywhere in the
   module is `com/replaymod/`.

Consistent with that, Ichor exposes `ichor.fabric.localModPath` and no Forge counterpart
(the full property list can be grepped out of `genesis-0.1.0-SNAPSHOT-all.jar`), and
Lunar documents custom mod loading as Fabric-only, 1.16.5+.

FML's own directory scan does run and logs `Searching …\.minecraft\mods for mods`, which
is misleading: the result is never turned into mod containers. The counter stays at
`Forge Mod Loader has identified 4 mods to load` — `mcp, FML, Forge, replaymod` — whether
or not a jar is present.

Ruled out experimentally, each with a launch and a log check: `.minecraft\mods`,
`.minecraft\mods\1.8.9`, `profiles\1.8\mods\`, `…\mods\forge-1.8.9\`,
`…\mods\ichor-1.8.9\`, the launcher's own "install mod" UI, and a rebuilt jar whose
manifest was stripped to `Manifest-Version: 1.0` (ruling out `ModSide`, `ForceloadAsMod`
and `TweakOrder: 0` as the cause).

**Lunar's Forge 1.8.9 module exists to run Lunar's own Forge-based integrations, chiefly
ReplayMod — not third-party mods.**

The agent (§2) cannot fill that gap either. That module runs on SRG names (`func_71407_l`), so none of
the hooks would fit. Weave crashes there for the same reason (2026-12).

## 2. How TabStats gets into Lunar

A Java agent is loaded by the JVM, before any code of Lunar runs and without Lunar having a say. TabStats is
such an agent: the jar named in `-javaagent:` is all there is. Up to 1.7 it was a mod for
[Weave Loader](https://github.com/Weave-MC/Weave-Loader), which does the same for any mod. Of Weave, TabStats
used six small hooks, while its users had to get the loader and a vanilla jar for mappings that changed
nothing (§3). The way in is modelled on what Weave does; no code was taken from it, as it is GPL.

Three parts, in one jar:

| In the jar | Source | What | Loaded by |
|---|---|---|---|
| `tabstats/agent/Launcher.class` | `src/agent` | picks the newest version and unpacks it | the JVM, from the jar in the argument |
| `inner/agent.jar` | `src/agent` | gets the mod into the game and sets the hooks; contains ASM | a loader of its own |
| `inner/mod.jar` | `src/main` | the mod | Lunar's loader, together with Minecraft |

**If a Lunar update breaks something, only `src/agent/java/tabstats/agent` has to change**, in one of two files:

- `Lunar.java`: what Lunar itself does. The property that turns off its class cache, the class the game begins
  with, and how the mod gets into its class loader.
- `MinecraftHooks.java`: the table of the methods in Minecraft that are hooked.

`src/main` only knows `tabstats.event`, and the two meet in `tabstats.event.GameHooks`, which the hooks call.
Since they know each other by name only, `MinecraftHooksTest` checks that they fit. `~/.tabstats/agent.log` says how far
it got, with one line per hook (§9).

Step by step:

1. **`Launcher.premain`** runs before Lunar. It sets `tabstats.jar`, looks for `<jar>.update` (§8, `/ts update`) and
   unpacks `inner/*.jar` of the newer one to `~/.tabstats/cache`, under names made from their content. What
   was not used for 7 days is deleted there.
2. It loads `Agent` with a class loader that has the JDK as its parent and not the classpath, where Lunar has an ASM of its
   own.
3. `Lunar.prepare` sets `ichor.prebakeClasses=false`. Lunar would otherwise take changed classes out of a cache, past
   the hooks. Weave does the same.
4. When `net/minecraft/client/main/Main` is loaded, its loader is the one of the game: `GenesisClassLoader`, a
   `URLClassLoader` with a public `addURL`. `Lunar.addToGame` adds `mod.jar` with it and looks up `GameHooks` once. If that
   fails there are no hooks, so the game runs as if TabStats was not installed.
5. `MinecraftHooks` adds its calls to each class as it is loaded, after Lunar's own changes. What is not found is
   logged as `MISSING` and left out.
6. At the end of `Minecraft.startGame()` the first hook starts the mod (§6).

| Hook | Place | Event |
|---|---|---|
| `gameStarted` | `Minecraft.startGame`, end | none, calls `TabStats.start` |
| `tick` | `Minecraft.runTick`, end | `TickEvent.Post` |
| `mouse` | `Minecraft.runTick`, start of `while (Mouse.next())` | `MouseEvent` |
| `chatReceived` | `GuiNewChat.printChatMessageWithOptionalDeletion`, start | `ChatEvent.Received` |
| `chatSent` | `EntityPlayerSP.sendChatMessage`, start | `ChatEvent.Sent` |
| `packetSent` | `NetworkManager.sendPacket`, both, start | `PacketEvent.Send` |
| `packetReceived` | `NetworkManager.channelRead0`, start | `PacketEvent.Receive` |

`EventBus` catches what a listener throws and logs it once per listener method. In Weave it went on into Minecraft, where it
ended the connection or the game.

**Next to Weave**, for users with other mods: both agents change the same classes one after the other, and the hook behind
`Mouse.next()` keeps that call and the jump after it together because Weave puts its code behind the two. Not tried in the game yet. If an old
TabStats still lies in `~/.weave/mods` while Weave runs, the agent stays off and says so in its log, as two copies would
get in each other's way.

Unlike Weave, TabStats does not hide the `-javaagent` argument from `RuntimeMXBean.getInputArguments()`. Lunar read it in
one place when this was written, a report about garbage collection (2027-01).

## 3. Mappings — the reason this port was cheap

The single most important fact:

> **Lunar Client ships Minecraft deobfuscated.** Below 1.16.5 it runs under MCP *named*
> mappings — `net.minecraft.client.Minecraft`, `getMinecraft()`, `thePlayer`,
> `GuiPlayerTabOverlay.renderPlayerlist`. Only Lunar's *own* code
> (`com.moonsworth.lunar.*`) is obfuscated.

Confirmed by Lunar's `.kin` tables, which map `net/minecraft/...` onto `net/minecraft/...`, and by
the mod itself, which was compiled against those names and runs.

Namespaces involved:

| Namespace | Members look like | Who uses it |
|---|---|---|
| `official` | `ave`, `bib` | the vanilla jar on disk |
| `mcp-srg` | `func_71410_x`, `field_71439_g` | production Forge mods |
| `mcp-named` | `getMinecraft`, `thePlayer` | **Lunar 1.8.9 runtime, and this source tree** |

The TabStats *source* is written in MCP-named (upstream builds with
`de.oceanlabs.mcp:mcp_stable:22-1.8.9`; Essential Loom only reobfuscates to SRG at
package time). Lunar's runtime is also MCP-named, so nothing is remapped: the classes are
compiled against a Minecraft jar with those names and run as they are.

**Consequence: no SRG-to-named rewrite of the sources was needed.** That was expected to be
the bulk of the work and it disappeared entirely.

Never mixin or reflect into `com.moonsworth.lunar.*`: its obfuscation is re-randomised on
Lunar updates. Hooking only `net.minecraft.*` is what makes this port survive them.

## 4. What the port changed

This is about the first port, which ran on Weave. Since the agent replaced it, `tabstats.event` and
`tabstats.command.CommandBus` stand where the table says Weave; the names of the events stayed.

Roughly 90% of the code — `playerapi/**`, most of `render/StatsTab`, `config/**`,
`gui/**`, `util/**` — is untouched, because it only talks to `net.minecraft.*`, Gson,
Apache HttpClient and LWJGL. Only the Forge glue was replaced.

| File | Change | Why |
|---|---|---|
| `TabStats.java` | `@Mod` + three `@Mod.EventHandler` → `ModInitializer`; `MinecraftForge.EVENT_BUS` → `EventBus`; `ClientCommandHandler.instance.registerCommand` → `CommandBus.register` | Weave entrypoint model |
| `listener/GameOverlayListener.java` | dropped the `RenderGameOverlayEvent.Pre` handler; overlay swap moved into a `TickEvent.Post` handler; render logic extracted into `renderTab(Scoreboard, ScoreObjective)` | see §5 |
| `render/StatsTab.java` | added a `renderPlayerlist(int, Scoreboard, ScoreObjective)` override; removed `@SideOnly(Side.CLIENT)` | see §5 |
| `listener/GuiOpenListener.java`, `playerapi/WorldLoader.java` | `TickEvent.ClientTickEvent` + `if (phase != Phase.END) return;` → `TickEvent.Post` | Weave splits Pre/Post into distinct event types instead of a phase field |
| `listener/InputListener.java` | `MouseEvent.dwheel` → `MouseEvent.getDWheel()`; `mc` resolved per call instead of in a field | Kotlin `@get:JvmName`; field init would run too early |
| `command/TabStatsCommand.java` | `CommandBase` → Weave `Command("tabstats", "ts")`, `processCommand` → `execute(String[])` | Weave command bus. Note `args[0]` is the command name itself |
| `util/Reflect.java` | **new** — replaces Forge's `ReflectionHelper`, also used by `gui/MaskedGuiTextField` | that class ships with Forge and does not exist here |
| `util/References.java` | Blossom `@ID@`/`@NAME@`/`@VERSION@` tokens → literals; later replaced by `util/BuildInfo`, which `build.gradle.kts` generates from `gradle.properties` | the Blossom plugin was dropped |
| `gui/AbstractApiKeyGui.java`, `gui/TabStatsGui.java` | removed `throws IOException` from the `keyTyped` / `mouseClicked` overrides | see §6 |
| `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties` | Essential Loom + Blossom + pack200 → `net.weavemc.gradle`; dropped `loom.platform`; deleted `mcmod.info` and `install.local.gradle.kts` | Loom builds Forge jars; the install script depended on Loom's `remapJar` |

`util/Reflect.java` resolves a field by trying each candidate name in order, walking up the
class hierarchy, and — as a last resort — by unique declared type. That fallback exists
because a bytecode remapper never rewrites reflection *name strings*: if a future Lunar
build renamed the field, the name lookup would silently fail while the type lookup still
finds it. Names are tried MCP-first (`overlayPlayerList`), SRG second
(`field_175196_v`), which is the order that matters on Lunar.

## 5. How the tab list is replaced

The Forge build cancelled exactly one HUD element:

```java
@SubscribeEvent
public void onOverlayRender(RenderGameOverlayEvent.Pre event) {
    if (event.type != ElementType.PLAYER_LIST) return;
    ...
    event.setCanceled(true);          // then draw our own
}
```

There is no such event here, and Weave's covered the whole HUD. The port therefore replaces the
overlay *object* instead, which is also what Seraph (a Weave stats mod for Lunar 1.8.9) does:

1. A `TickEvent.Post` handler writes our `StatsTab` instance into
   `GuiIngame.overlayPlayerList` via reflection, keeping the original in
   `originalOverlay`, and copies the current header/footer across.
2. `StatsTab extends GuiPlayerTabOverlay`, so vanilla `GuiIngame.renderPlayerList` calls
   `renderPlayerlist(width, scoreboard, objective)` **on our object** every frame.
3. Our override delegates to `GameOverlayListener.renderTab(...)`, which resolves the
   gamemode from the scoreboard sidebar, picks the columns and the sort column, and calls
   `renderNewPlayerlist(...)` to lay out and draw the list. It returns `false` when the mod
   is disabled, and the override then calls `super` — the vanilla list.
4. Disabling the mod restores `originalOverlay` from the same tick handler.

Deliberately **no Mixin**: fewer moving parts, no mixin config or access widener, and it
keeps working if Lunar ever subclasses `GuiIngame`, since the reflection walks the
hierarchy. `setAccessible(true)` is enough even though the field is `final` — the JVM
permits writing non-static final fields through reflection once access is granted.

`StatsTab` only draws. `TabRows` puts the rows together every frame - who is listed, in what order,
under what name - as `TabRow`s, and `LiveStats` adds the columns that come from the game itself.
After a win Hypixel lists dozens of copies of a player for some seconds (14 to 47 in recordings), with the same name but
version 2 UUIDs. `TabRows.withoutCopies` leaves them out.

The rows of the player's own team are tinted in the team colour, their own row more strongly. Teams
are read off the tab prefix by `GameTeams`, so teammates waiting to respawn stay tinted. Without a
team, as in a pre-game lobby, only the own row stands out, in a lighter white.

The width argument from vanilla is ignored; `StatsTab` sizes the list itself. The name column
is as wide as the widest name shown, up to a bold `[YOUTUBE]` and 16 characters, and each stat
column as wide as its header or widest value. If the result is wider than the screen - many
columns at a high GUI scale - the whole list is drawn scaled down until it fits.

### Which stat columns are drawn

The game classes (`Bedwars`, `Skywars`, `Duels`) always build their full stat list. What the
tab actually shows is decided one step later by `StatColumnLayout`, edited in `/tabstats` ->
*Stat Columns...*:

- `GameOverlayListener.visibleColumns` takes the gamemode's switched-on columns, in layout
  order. They become the headers, so the headers are there before anyone's stats have loaded.
- `TabRows.resolveRow` looks each row's values up by column key
  (`HPlayer.getGameStatsByKey`), so every value lands under the header of the same name.
- The chat commands reorder and filter the stat list with `StatColumnLayout.apply` instead.

Columns are matched by stat name, trimmed and upper-cased, because DUELS pads `"TITLE"` with
trailing spaces to widen its column. A stat the layout has no entry for is appended rather than
dropped, so a column added in a later version shows up instead of silently disappearing. The
order is stored per gamemode under `StatColumns` in `config.json`.

Each gamemode can also sort the tab by one number column (the *Sort teams* button), stored
under `TabSort` in `config.json`. `TabRows.sortWithinTeams` sorts each team by it, highest
first; the teams keep their order and the spectators stay last. The number is read from the
shown value by `StatFormatting.number`, so `[123✫]` is 123 and `~85` is 85. A row without one -
still loading, a failed lookup, a nick, a winstreak shown as `-` - goes to the bottom of its
team. A live column (below) is offered only while it is shown, as it holds no values otherwise.

`HP`, `PING` and `SEEN` are *live* columns (`StatColumnLayout.isLive`): every gamemode's layout
has them, so they move and toggle like the rest, but no game class produces them. `LiveStats` adds
them to a copy of each row's stat map every frame. The chat commands skip live columns, since
a looked-up player is usually not in the same game.

- `HP` comes from the first objective in the tab list (display slot 0) or under the name tags
  (slot 2) that `HealthLabels` accepts - drawn as hearts, or titled `❤`/`♥`/`hp`/`health`.
  The client is never sent an objective's criteria, so the title is all there is to go by.
  Without one, or with a score of 0, the player entity's health plus absorption, within render
  distance only. A 0 says nothing, as the game creates it itself when it draws a score it was never sent.
  In a pre-game lobby (`GameState`) the column is left out: nobody can lose health there.
- `PING` shows the tab entry's latency when it is above 1. In a Hypixel game it never is, and
  the real latency of other players reaches the client nowhere else, so `PingCache` asks
  `bordic.xyz/api/v2/resources/ping?uuid=` (no key; one entry per day with min/avg/max) and
  shows the latest day's average with a `~`. Lookups start only from the draw loop, so only
  while the column is on and the tab open; at most four at a time, answers kept 30 minutes, a
  minute's pause after any failure. Nicks and non-v4 UUIDs are never sent. The column is off by
  default (`HIDDEN_BY_DEFAULT`) because it sends every co-player's UUID to a third party.
  Players revealed by chat get it as well, since their account is known.
- `SEEN` is the number of games since the start of Minecraft that a player was in, all gamemodes
  together and this one included, from the second on: `×2` gray, `×3` gold, `×5` and up red.
  `Encounters` holds it and `EncounterListener` feeds it from the tab list, also while the column
  is off, which it is by default. A game counts from 5 seconds after its start,
  if that was seen (`GameState`), so a pre-game lobby that is left again
  does not count, nor does coming back into a running game. In a pre-game lobby (`GameState`, so once a
  join line or the countdown was seen) everyone already shows the count the coming game would make,
  whether revealed by chat or listed in the tab. Real accounts go by their v4 UUID;
  nicks by their name, since their UUID belongs to nobody. The player's own nick is left out when
  `SessionStats` saw it being taken. Kept in memory only; nothing is stored or sent anywhere.

### Stats without a Hypixel key

`HypixelAPI.getWholeObject` is the one door every stat lookup goes through (the tab and `/bw`
alike). It asks Hypixel first while `ModConfig.getStatsSource()` is `HYPIXEL`, and otherwise
`BordicStatsAPI`: `api.bordic.xyz/v3/cache/hypixel?uuid=`, no key.

When the chosen source fails, `StatsFallback` asks the other one for that lookup; the stored choice
stays. Bordic falls back on Hypixel only with a stored key that Hypixel has not rejected.

- An outage, a throttle, an error or an unreadable answer falls back. A player Bordic has not
  cached does not (it would cost a request of the key for each), nor does Hypixel's own "no such
  player" or its cooldown for one player.
- A source that cannot be reached at all (`UnreachableException`) goes second for 30 s, so that not every
  lookup runs into the timeout first. As a second choice it is not asked at all in that time. A paused source
  turns lookups down at once anyway.
- When both fail, the chosen source's error counts, or the shorter wait when both ask for one.
- At most 16 requests go to Hypixel at once (`HypixelAPI.SLOTS`), as every player being loaded has a thread of
  their own whatever the source: any lookup may end up waiting for a Bordic batch.
- Players who got cached stats this way keep them until the next world, like any other loaded player. Live stats
  from an earlier game are not replaced by a cached answer that is older; with Hypixel chosen it is asked again every 30 s.

The source is picked in `StatsSourceGui` and stored as `StatsSource` in `config.json`; Bordic is
the default. `HYPIXEL` is only chosen with a key `HypixelAPI.checkKey` accepted (one player
request: 200 or 429 is a known key, 403 an unknown one; Cloudflare in front of the API
reports its own errors as JSON too, so only an answer with a `success` field counts as Hypixel's) - by the *Use* button in the list, which
checks the stored key first, or by `HypixelApiKeyGui` when the list sent the player there for
lack of a key. Both list screens share `SourceListGui` (name button opens the settings, a
narrow button switches the source); keyed settings screens share `CheckedKeyGui`, and keys a
source accepted this session are remembered in `VerifiedKeys`, so turning it on right after
saving does not ask again. On a key screen only *Save* changes anything: *Clear* just empties the
field, and saving it empty removes the key and turns the source off. A source waiting for its key
to be checked is held in `PendingSwitches`, so whatever the player decides in the meantime wins
over an answer that comes late. `getStatsSource()` reports Bordic whenever no key is
stored, and a 403 during play switches the stored source back to Bordic - developer keys expire
after a few days. A config from before the choice existed has no `StatsSource`; if it holds a
key, it is read as `HYPIXEL`, so an update does not quietly swap live stats for cached ones.
bordic.xyz keeps a trimmed copy of Hypixel's player object, so the game classes parse it
unchanged; its JSON nulls are dropped first so a missing stat reads as missing, the way Hypixel
leaves one out. Its `lastUpdated` is carried along as `BordicStatsAPI.AS_OF` and ends up in
`HPlayer.getCachedAt()`, which drives the note above the tab and the age in `/bw`.

What the cache lacks: Duels stats per mode and the active title (`TITLE` stays empty), and the
best Duels winstreak (`BWS`). It does carry the current winstreak of players who show theirs,
but `toWholeObject` drops it: data seen while testing was 2-19 hours old, and a winstreak that
old says nothing about the game at hand. The tab leaves out these columns while Bordic is the
source (`StatsSource.lacks`), and `StatColumnsGui` grays them out; `/bw` and `/duels` show `-`.

bordic.xyz sits behind Cloudflare, which blocks an address that asks too much - every request,
the ping API included, then gets a 403 challenge page. A first test game did exactly that:
sixteen players at once, each failure retried eight times. So:

- Lookups are batched (`BordicBatcher`). Joining a lobby asks for every player within a moment;
  whatever arrives within 200 ms of the first ask goes out as one
  `POST /v3/cache/hypixel {"uuids":[...]}` (compact lowercase UUIDs, at most 100 a request),
  answered as an object keyed by UUID with each value shaped like a single answer. A full lobby
  is one request instead of sixteen. Batches are sent one after another on their own thread
  (`TabStats-Bordic`); each player in the tab waits for their part on a thread of a pool
  of their own (`Handler.scheduleWaiting`), so 80 players are one batch rather than five, and a
  slow bordic.xyz holds up neither the blacklists nor `/bw`'s other work. Should bordic.xyz turn
  the batch down (400/404/405/422), the batches go out one player at a time for the next ten minutes; a
  single player turned down like that is not asked for again.
- Version 2 UUIDs (nicks and NPCs) are not sent to bordic.xyz at all. In a recording every batch was answered
  with a 422, and all that were seen to give up had one in them; that this was the reason is not proven.
- The time of a pause is kept by `Pause`, here as for Hypixel, the pings and the name lookups; a shorter one
  never cuts a longer one short. What calls for one, and for how long, is up to each API.
- A 403 pauses every cache lookup for five minutes and a 429 for its `Retry-After` (else 30 s),
  through the `ApiThrottleException` the tab already waits on. The ping lookup (`PingAPI`)
  keeps to the same pause and closes it on a 403 of its own, so neither keeps a block alive. A 429 there pauses the pings alone, for
  its `Retry-After` but at least a minute.
- An outage (502 and up) pauses the stats lookups for its `Retry-After` (else 10 s), as a pause uses up
  no attempts. Otherwise everyone in the lobby would be given up on after half a minute.
- A player the cache does not have (404, or missing from a batch answer: `NotCachedException`)
  is shown without stats right away instead of being retried - asking again would get the same
  answer.

Changing the key of a source in use, or switching sources, rechecks every player, so cached stats
are replaced as soon as a key works; the key of a source that is off reloads nobody. Abyss, the
other keyless source Mellow uses, refuses clients that do not pose as its own overlay, so it is
not used.

### Blacklist tags

The `TAG` column (Bedwars) is filled by `BlacklistTags` from every tag source that is on
(`TagSource`: Urchin, Xadia; `/tabstats` -> *Blacklists...*). A source counts as active when it
is in the config's `TagSources` list **and** has a key; it gets onto the list only through its
*On* button or its settings screen (`TagSourceSettingsGui`), once the source accepted the key (`checkKey`: one probe lookup,
2xx/429 valid, 401/403 invalid). A config from before the list keeps Urchin on if it had a key.

- Urchin: `POST https://api.urchin.gg/v3/players {"uuids":[...]}`, key in `X-API-Key`.
- Xadia: `POST https://xadia.club/v1/players {"players":[...],"verified_only":..}`, key in
  `X-API-Key`, answered `{"results":[{"query","found","tags":[{"type","label","reason","verified"}]}]}`.
  Matches Xadia's own reference (xadia.club/docs, spec at `/openapi.json`, read 2026-12-20);
  not yet tried against the live API, for want of a key. The key comes from `/key generate`
  with the Xadia Discord bot. Limits: 600 requests per key per 5 minutes, rolling; in a batch
  every player counts as one, and a batch larger than what is left is refused whole with 429.
  Tag types there: `hacker`, `sniper`, `caution`, `risky`, `legit_sniper`, `alt`, at most one
  per player. Mellow calls Risky `possibly_cheating`; both are mapped.

Lookups made within 125 ms share one request per source. Each source's answers are cached apart
for the session, by compact UUID, as its most serious tag or none. A tag is *pending* while no
active source answered and *complete* once all did; `TagCell` shows what is there and asks again
(three times, 15 s apart and growing) for the sources still missing. It needs only the UUID, so players
without stats get their tag too, beside the `?` of a failed lookup, and while the stats source is
paused, or Hypixel has a player on cooldown, the chat already names whoever is tagged. All tags sit on one scale,
the order of `TagKind`
(confirmed > blatant/hacker > closet/risky > sniper > possible > legit sniper > caution/replays
needed > account/alt > anything else; Urchin's short forms as on urchin.gg: S, BC,
CC closet, CCC confirmed, RN); the column shows the top one, the chat announces each source's
tag once per session. Changing a key (in the menu or in `config.json`) or Xadia's verified-only
setting drops that source's answers. `forget` swaps in a new map instead of emptying the old one,
so a lookup still out with the old key writes its answer where nobody reads it. Turning a source on or off reloads the players, since whether a player has a TAG cell
is settled when they are loaded.

### Loading a player

`PlayerLoads` makes sure no player is loaded twice at the same time, which Hypixel would answer
with a refusal. A player is *claimed* before anything starts, and each has at most one `Load`,
which carries its attempt count through all retries (up to eight, after a growing pause). Waiting
because an API asked for it - a throttle, or Hypixel's cooldown for one player - is not an attempt,
so it never ends in a `?`. A world change drops the loads that are waiting; whoever is in the new
world starts afresh. NPCs
and lobby bots, version 2 UUIDs without any data, stay claimed so they are not asked for again.

When a key or source changes, `StatWorld.recheckAllPlayers` releases everyone. Loads still waiting
are dropped; one whose request is out at that moment is only marked as interrupted, and starts
over if what it brings back is of no use any more. A player Hypixel would refuse right now
keeps the old stats on screen until the new ones can be had. Players known only from chat stay
revealed, and the tick loads them again.

Whether a player has to be loaded is decided in one place, `StatWorld.needsLoad`, and every load
starts through `ensureLoaded`. The tick calls it for every player with an entity and, as they have
none, for the players known only from chat. So nothing that lets go of players - a new world,
another key, switching the mod back on (`rerenderTabList`) - has to start their loads again itself.

`loadStats` gets the API, the clock and the scheduling through `LoadEnvironment`, which
`StatWorldLoadTest` replaces to go through the answers an API can give.

That refusal is known in advance: `HypixelAPI` remembers every player it asked for, or was
refused, for 60 s (`COOLDOWNS`), and in that time throws `PlayerCooldownException` without
sending anything. See also *Two kinds of HTTP 429* in §10.

### When stats are loaded again

Players stay cached across worlds, but a winstreak is worthless once a game has ended since it
was loaded. So every world change — on Hypixel, every new game — marks all cached stats as
outdated (`StatWorld.startNewWorld`): each `HPlayer` knows when it was loaded, and anything
older than the current world is loaded again as soon as the player shows up. The old stats stay
on screen until the new ones are in, so nothing blanks out.

Each player gets that reload once per world. A reload that runs out of retries keeps the old
stats instead of falling back to a bare entry, and is not tried again until the next world.
Hypixel refuses the same player for about a minute, so after a very short game the reload
simply waits that minute out. `/bw` follows the same rule: stats from an earlier world are only
handed out while that minute has not passed, since asking again could only fail.

### Players a pre-game lobby hides

A pre-game lobby gives away nobody: no usable tab entry, no named entity. The one moment a
name becomes known is when that player writes something, so `ChatListener` feeds
`ChatEvent.Received` through `ChatNameParser` and hands the name to
`StatWorld.revealFromChat`, which:

1. resolves the name to a UUID against `api.mojang.com` — the Hypixel v2 player endpoint
   takes UUIDs only, and a chat line carries a name. A 404 there means no such account,
   which on Hypixel means a nick: the player is kept under a locally derived placeholder
   UUID and drawn as `[NICKED]`, and no skin is requested for it. So is a name whose account exists
   but was never on Hypixel, once Hypixel itself says so.
2. leaves the stats to the next tick, which loads those players into the same cache as everyone else.

`TabRows.appendChatRevealed` then makes up a `NetworkPlayerInfo` per revealed player and
appends it below the real entries, skipping anyone the server does list. Those rows are
drawn from the API rank instead of a team prefix (they have no team) and get no scoreboard
column (they are not on the scoreboard).

Only a player writing something reveals them. A join line names one too, but Hypixel
anonymises it — a real lobby logs `c8oxqbN5pHN has joined (13/16)!` — so joining reveals
nobody. Party, guild and private messages are rejected as well, since their sender need not
be in this lobby; so are the player's own messages and anyone the server already lists in the
tab list, there being nothing left to uncover there. A reveal then only happens while the
scoreboard sidebar names a supported game, the same condition under which stat columns appear
at all. Whoever writes before `/locraw` is answered, over a second after joining, is kept in `HeldNames`
until it is, and dropped if this turns out to be no game.

What a player line is cannot be read off the colours. Hypixel writes a rankless player as
`§7Name§7: message` and a server label as `§eStore: §b…` — the colon is coloured in both, and
an earlier version of this that insisted on the `§f: ` of a ranked player's line silently
revealed nobody. So the shape carries it: everything before the first `": "`, with bracketed
tags stripped, has to collapse to exactly one token that is a valid username and not one of
the labels in `NON_PLAYER_LABELS`. A rank right in front of the name vouches for it whatever
comes before, as in `Sumo Rookie IV [MVP+] Hans: hi`. A player without a rank but with such a title is not recognised. A stray label that is not on that list costs one bogus row
and two API calls, which is the right way round — the failure that matters is revealing
nobody.

Reveals are retired three ways, because a pre-game lobby does not always sit on its own
world and the game starting is therefore not always a world change:

- `TabRows.appendChatRevealed` drops a player the moment the server lists them in the tab
  list itself, which is exactly what happens when the game starts. Their own entry, drawn
  with the server's formatting, takes over.
- `ChatListener` clears the lot on the game's start and end summary, which also catches
  players who never made it into this game. Hypixel frames that summary with `▬▬▬…` bars,
  but frames other banners the same way - a lobby that rolls a Bed Wars challenge shows a
  `TEAM CHALLENGE ACTIVE!` banner while it is still filling up. So `SummaryBanner` collects
  the lines up to the closing bar and lets a challenge banner pass without clearing anything.
- a world change clears the lot as well, for when the lobby really is left behind.

A quit line drops that one name again.

**The player's own party is the exception to "joining reveals nobody".** A party member's join line
carries the name they play under - the nick, for a nicked one - while a stranger's is made up. The
tab list gives a nicked party member no usable entry in the pre-game lobby (logged 2026-11-30: only
the player's own entry had a valid name), so before this they never showed. `LobbyParties` already
recognises the join group that contains the player's own line; it now hands the other names of that
group to `WorldLoader.revealOwnParty`, which reveals them like a name from chat - a Mojang
404 becomes a `[NICKED]` row. A made-up name is written in `§k`, and never taken for a party member. As the line comes only once, a failed name lookup is repeated. Two guards keep strangers out: nothing is handed out before `/locraw`
has given the team size, and a group bigger than one team is split before anything comes out.
Strangers can arrive in the same moment (logged 2026-12-05: `LtSfGpQWP` right after a party of four,
which hid the party's nick). A party's join lines follow each other, and its members who are not
nicked are listed in the tab under their real names, so the party is taken to be the run of lines
from the first listed member to the last, the player included. Only names inside that run are
handed out, after a 1.5 s pause that gives the tab time to list everyone. If the run is longer than
a team, nothing is handed out. A nick at either end of the run cannot be told from a stranger and
stays hidden. A member who quits and comes back is shown again, and no longer miscounted as a party
of strangers.

### Full parties in the pre-game lobby

The join lines that name nobody still give parties away. `LobbyParties` reads them, and
`StatsTab` shows its count as an extra header line while a Bed Wars pre-game lobby is filling.
It rests on one observation, taken from ~500 logged lobbies: a party is moved in as one, so
its join lines arrive together. Consecutive join lines one second apart were no more frequent
than two or five seconds apart, while the same second was eight times as frequent - so join
lines within `BURST_GAP_MS` (500 ms) of each other - by when they arrived (`ChatArrivals`), not when a
hanging client got to them - form one group, which holds as many full parties as the
team size fits into it.

Leaving is harder. A stranger's quit line carries a *new* made-up name, not the one they joined
under: across 40 logs (up to 2026-12-05) almost no quit name had been seen joining, and the few
that had were real names. Once the counter assumed otherwise; a party of three that came and
left as `ZAs9dwnU`, `E429eM1YMFI`, `s4ynE3o` stayed counted, which looked like the player's own
party being counted. So leaving is told by timing too: quit lines within `BURST_GAP_MS` of each
other form a run, and a run takes as many parties off the count as the team size fits into it -
of those counted before it only, since players who left before a party came were not that party.
On top, the count never exceeds what the players in the lobby (the last join line's count, less
the quits since) minus the player's own party could make up; that bound is never wrong, the
quit runs are a guess - a party that was there before the player came and leaves together
takes a counted one off. The team size is read from the `/locraw` mode (`BEDWARS_<teams>_<players>`); without one
the line is not shown. The group that contains the player's own join line is their own party
and is skipped. If no line names the player, as they were nicked before the mod could see it, the
first group within 2 s of the new world is taken for it, though its names are not revealed: one of them
is the player. Players already in the lobby before the player arrived are never announced,
so they cannot be counted. Counts are dropped on the game's start summary, and when the world
changes - noticed by the counter itself, since the player's own join line arrives in the same
breath as the new world, before the tick that would otherwise notice it.

### Where the player is in a game

`GameState` follows this in one place: the phase (`NONE`, `LOBBY`, `RUNNING`, `OVER`), whether the start was
seen, the player's team, and whether they are respawning or out for good. `ChatListener` feeds it every
tick - ahead of the other listeners, which is why it is registered first - and before and after every chat line, as the first lines of a new world come ahead of its first tick.
`/tabstats where` prints it. A feature that keeps notes of its own drops them when `getWorldId` changes.

- A game starts when its pre-game lobby ends in the same world, or with a team in the tab list, whichever
  comes first; SkyWars also with `Cages opened! FIGHT!`. The start was seen if the player was in the lobby;
  a banner without one starts a game too, but not a seen one.
- A world change ends the game. Within 15 s of a start, and before any team was shown, it may be the move
  into the game itself, so the game goes on unless the new world turns out to be a lobby, or is not
  known to be a game after 30 s. `getLeaves` goes up when a game was left, however that came out.
- While the mod is off nothing is known, and a game found running afterwards was not seen from its start.
- A player waiting to respawn is no spectator: for the 5 s (10 after `/rejoin`) their tab entry is gray like that
  of somebody finally killed, or missing. So the player keeps their team in `GameState` until it was gone for 15 s.
- Teams, and so respawns, are known in Bed Wars only. Anybody's show that a game is on, as the player's own is
  not known under a nick the mod did not see them take. Out is who dies for good by the chat
  (`SessionStats.isOut`), or does not get their team back.

### Shouting stats

`/bw shout` writes what the tab shows into the chat the player is in, one message per player and
one a second (`ChatQueue`); a world change, the final death or the end of the game drops whatever has not been sent. `ShoutRequest` reads
the words behind it: teams, names, `all`, or nothing for the players the rules in `ShoutSettings`
call good. `TabSnapshot` is the tab list at that moment, `ShoutText` builds the lines, `Shouter`
puts it together. A player whose lookup failed is left out unless a blacklist has a tag on them, named or not, and only the player is told -
also when just the good ones are asked for, as nobody can say whether they are.

A minimum for a stat the chosen source lacks (`StatsSource.lacks`: `WS` and `BWS` on Bordic) is skipped, here and in
auto requeue, and grayed out in `RulesGui`. It stays a rule: if there is no other, nobody is good by stats, whereas
without any rule everybody is.

`/sw shout` and `/duels shout` do the same with minimums of their own. They read teams off the tab
prefixes like Bed Wars. Whether team SkyWars and Duels have such prefixes has not been checked; without
them players are listed without a team, teammates included.

`AutoShoutListener` runs the same thing once per Bed Wars game, at its start only, and so only if that
was seen (`GameState.sawStart`): otherwise the player came back into a running game, or the mod was off
when it started. From the moment the tab shows teams it waits 3 s for the
start banner to pass, and up to 12 s for everyone's stats. What it adds to a shout by hand:

- Switched on in a running game, it begins with the next one, also after leaving and coming back.
- At most four lines go out (`MAX_AUTO_LINES`); the rest is shown to the player only.
- In Solo it stays quiet unless *In Solo* is on, since there is no team chat there. The team size
  comes from `/locraw`; without one, a game in which nobody shares a team counts as Solo.
- With *tagged players only* the rules do not matter, just the blacklist tags picked in
  `RuleTagsGui` - by default every cheater and sniper tag. It then waits for the tags as well
  as the stats, and each line has just team, name and the most serious tag, spelled out:
  `Red: Hans Closet Cheater`.

All of it is stored under `Shout` in `config.json`: `AutoShout`, `AutoShoutInSolo`,
`AutoShoutTaggedOnly`, `AutoShoutTags`, `IncludeOwnTeam`, `MatchAll`, `AlwaysShowFlagged`,
`Minimums` (Bed Wars), `MinimumsSkyWars`, `MinimumsDuels`.

### Session stats

`/bw session` prints what `BedwarsSession` counted from the chat since Minecraft was started. The
stats API is no help here: Bordic is up to a day old. `ChatListener` feeds it every line while the
sidebar says Bed Wars. The sidebar is gone for a moment just as a game starts or is joined again, when the start banner
and the line of the rejoin come, so lines wait in `HeldLines` for up to 5 s until it is back:

- `Hans was killed by Klaus. FINAL KILL!` - the first word is the victim; the player's name anywhere
  else in the line makes it their final kill, whatever the kill message cosmetic says.
- `You will respawn in 5 seconds!` - a death that was not final. Death messages differ by cosmetic,
  but this countdown follows every one of them and never a final death. It counts once, when it
  starts. The one after `To leave Bed Wars, type /lobby` does not: that is the player coming back into a
  running game.
- A kill that was not final is told by its shape (`KillLine`, see below), or by its colours: victim in
  their team's colour, gray text, killer in theirs. Final kills and deaths are not part of the KDR, as on Hypixel.
- `BED DESTRUCTION > Blue Bed was ... by Klaus!`, or `Your Bed` for the player's own.
- Start and end are a banner headed `Bed Wars`, or `Bed Wars Ultimate` and the like. The one at the end names
  the winners above `1st Killer`, wrapped inside the same message when they are many; one without that line
  is a start, as its text differs by mode. `TEAM ELIMINATED > Yellow Team` is a loss if that is
  the player's own; while somebody of it is left, it can still win. `To leave Bed Wars, type /lobby` tells that the
  player came back into the game, whether with `/rejoin`, a party warp or by connecting to Hypixel again.

A line with `: ` in it was written by a player and is skipped. `You are now nicked as ...` is
followed, since the lines then name the nick. It is remembered over a restart; one taken without the mod is not known.
All this was checked against some 1,400 logged games from March to December 2026. The logs lack the colours, and
no `/nick` was in them.

`SkywarsSession` and `DuelsSession` do the same for their sidebar title; what all three share is in
`SessionStats`. Both count only between the start and the end of a game, and tell a death by its shape
(`KillLine`): the victim opens the line and the killer ends it, whatever the cosmetic says in between.
In Duels more may follow the killer: `by Klaus and Peter.`, where Hypixel counts the kill for the first,
`by Klaus using Katana.` or `by Klaus into the void`. Quake Duels turns it around: `Klaus consumed Hans`.
One cosmetic writes the whole line backwards, from the full stop on.
Lines known to have that shape without a death (`gifted`, `found`, `scored`) are left out.

- SkyWars starts with `Cages opened! FIGHT!`. The end banner has `Winners - [MVP+] Hans, Klaus` above
  `1st Killer`, or `Winner - Hans`; `You won! Want to play again?` counts as well. There is one death a game.
- Duels starts with a banner naming `Opponent: Hans`. It ends with `Me WINNER!  Klaus` or `Me   Klaus WINNER!`:
  the player's own name is always in front, and the word follows the winner's. Team duels
  have no such line; there `Your Overall Winstreak: 4 -> 5` decides, some 4 s later, or `YOU WON!`. That
  line is missing now and then, so the title counts too: `RED WINS!` against the colour of the own name in the tab. `Bridge Duel - 05:34`
  heads the end banner of every duel. `Me has rejoined.` tells that the player came back, which only works in a team duel.
- Games that do not count are left out. `No stats will be affected in this round!` says so at the start of a duel, and
  `Hans has enabled private game modifiers!` in any private game with modifiers; one without them cannot be
  told in Bed Wars and SkyWars. `Your stats did not change because ...` (`you /duel'ed your opponent!`, `you dueled
  someone in your party!`, `this is a private game!`) takes the game back, each result from the day it was counted on - only in the same
  world, or it would hit the duel before when one was not recognised.

Leaving a game before its end is a loss, and so is disconnecting or closing Minecraft (`SessionStats.leave`). It is taken
back once the player is back in the same game (`comeBack`), which SkyWars does not allow, and final when the next one starts. For a restart in between
the history file notes the day of such a loss under `left`. Leaving is no loss if the end was shown, even if the result was not
understood, if the mod was off meanwhile, or if `/locraw` says that this is a lobby (`mayBeOver`).

Whether a game was left is up to `GameState` (`getLeaves`), as a world change right after the start may
be the move into the game itself. Switching the mod off and on does not end a game for the session.

The Duels formats were checked against 26 logged games, those of SkyWars against 7, all of them Solo. **How team
SkyWars names its winners, and what `/nick` writes, has not been seen in a game of our own.**

`/bw weekly` and `/bw monthly` add up the same results from `GameHistory`, which `SessionStats`
tells each one as it counts it. A snapshot of the API's totals was no option: with Bordic both ends
would be up to a day off. `bedwars-history-<uuid>.json` (`skywars-`, `duels-`), next to `config.json`, holds the counts of one
account by local day; the week starts on Monday. Results are written 5 s after they happen, or when the
game closes, on top of what the file holds by then. Two clients at once need no lock, as
they play on two accounts and so write two files. A file that is not valid JSON gets `.unreadable`
appended to its name, and counting starts over.

### Game Info: bed and obsidian alerts

Both are switched in `GameInfoGui` (`/tabstats` -> *Game Info...*, `BedAlert` and `ObsidianAlert`
in `config.json`), work in Bed Wars only, and print a line only the player sees. They send
nothing. Teams come from `GameTeams`, which reads them off the tab list's prefixes.

**Bed Alert** (`BedAlertListener`) warns, with a sound, when an enemy comes within 30 blocks of
the player's bed, and again only after they were 36 blocks away (`ApproachTracker`). The bed is
the one nearest to the player, looked for within 28 blocks during the first 10 s of the game (`BedWatch`), also while
the alert is off, so that it can be switched on at any time. If it was not found then,
as the player came back into a running game or the whole mod was off, it is looked for again
when they respawn; until then the nearest bed may be anybody's. Once it is broken
the alert is done for that game. A bed whose chunk the client does not have right now
counts as broken only if the chat said so (`BED DESTRUCTION > Your Bed`).

**Obsidian Alert** (`ObsidianAlertListener`, no sound) says `Red has obbi` when there is obsidian
within 4 blocks of another team's bed. Obsidian anywhere else is ignored. It reads the client's own
copy of the map four times a second instead of block change packets, so obsidian placed while its
chunk was not loaded is found once it is; it cannot be known any earlier.

- **Beds**: every loaded chunk is searched once, 4 per tick, from 6 s into the game on, when the map
  has arrived. Beds and teams are noted also while the alert is off.
- **Decoration** (`TeamBeds`): some maps have more beds in the middle, at any height, but never a single one. So a
  bed with another one within 5 blocks is ignored; those of teams are far apart.
- **News** (`ObsidianWatch`): a bed is reported once while any of its obsidian stands. Blocks
  in chunks that are not loaded keep their last known state. Obsidian already there in the first 30 s
  belongs to the map, if the player was there at the start.
- **Whose bed** (`BedOwners`): all beds look alike in 1.8.9, so the team is learned from who spawns
  within 25 blocks of one. At the start, everyone's positions from 1 s on are kept. Once the
  beds are found, a team's first position near one decides. After that every respawn counts (`RespawnWatch`: a player who was in
  no team, or not listed, and is back in it). Their position is read 0.5 s later, as the player may still seem to
  be where they died; one that was not watched, as with the mod off, does not count. Against
  what is known already it takes two respawns that agree. Coming back into a running game, only respawns count. Whether the
  start was seen is up to `GameState`, so leaving a lobby for a running game is none.
- **By exclusion**: if only one team is left whose bed is neither found nor destroyed, a standing bed
  without a team is theirs. Destroyed beds are read from the chat (`BED DESTRUCTION > Blue Bed`). Who is
  still in the tab list does not matter, as a bed might outlast players who left. Only in games watched
  from the start, since earlier lines are missing otherwise.
- Failing all that it says `Someone has obbi`, and names the team in a second line once it is known.
  The player's own team is never reported: back in a running game, a bed without a team is held back
  until it is known which one is the player's own.

Checked against a recording of three games (2026-12-27): all 73 respawns seen from 0.5 s on were within
18 blocks of the own bed. In a later one, `Aqua has obbi` came with the first block Aqua placed at their bed.

### Quality of Life: name mention

`MentionStats` (`MentionStats` in `config.json`, on by default, switched in `QualityOfLifeGui`) writes the
stats of a player who names you in the main lobby of a gamemode, through the same code as that gamemode's
command (`GameStatsCommand.of`). It is a main lobby once `/locraw` has said so (`HypixelLocation.inLobby`), which
leaves out games and their pre-game lobbies. `ChatListener` hands it every message `ChatNameParser` finds a
sender for, so party, guild and private messages are out.

Both the real name and the nick count. The nick is read from `You are now nicked as ...` and kept per account
under `Nicks` in `config.json`, as Hypixel keeps it over a restart too.

`NameMention` compares each word with the name, ignoring case and underscores. It counts letters added,
removed, replaced or swapped, and allows one per 5 characters of the name; names of up to 4 have to be
exact, and in names of up to 6 no letter may be replaced, or `might` would be Night. Neighbouring words are tried together as well (`dark slayer` for `Dark_Slayer`): for names from
6 characters on, and with mistakes only from 8 on, since ordinary sentences would match otherwise.

The lookup starts a moment after the message, as the listener runs before the line is in the chat.

### Quality of Life: auto claim reward

`AutoClaim` (`AutoClaimReward` in `config.json`, off by default) has two halves:

- **The menu** (`DeliveryRun`): starts when the player opens the menu of the Delivery Man. It clicks one item a
  second: the deliveries, then the one that gives the link to the cards. `DeliveryMenu` goes by what the items say,
  not by their slot: a `Daily Reward` with `click` and `link`, `website` or `token` gives the link, anything else with
  `click` and `claim` or `loot` is a delivery (but for surveys and social media). The server closes the menu after
  most clicks (`S2EPacketCloseWindow`, or the book with the link in its place). Then, and after a card was picked,
  `/delivery` opens it again until a look at it finds nothing to click. No such packet comes when the player closes
  it, which ends the run, as do another screen at the time it would be opened, another world, and a menu that does not
  come within 6 seconds. A delivery that is still there at the end gets one more click, and a link that does not come
  is asked for once more. Deliveries that say `Requires <rank>` are clicked if the rank chosen in the settings
  (`Rank`, `HypixelRank`) has it: on a click for a higher one the server closes the menu and says so in the chat,
  which ends the run. So without a chosen rank the feature stays off, also when `config.json` says otherwise, and a
  chosen rank that is too high is told in the chat. With nothing left for that rank and every `Daily Reward` saying
  `You have claimed` for half a second (two after a click in it), the menu is closed and the chat tells so, with the
  time the menu gives (it counts down to midnight in New York).
- **The cards** (`RewardSite`): the link the server writes after a click in the menu is loaded, also if the player clicked. The page
  holds the cards (`window.appData`) and a token (`window.securityToken`) that belongs to its `_csrf` cookie. A card is
  picked with `POST /claim-reward/claim`, as the page's own `app.js` does. Both requests
  carry the headers of a browser (Firefox) instead of the mod's name. Unless the page says `skippable` (a rank), the
  mod waits for as long as the video runs. `RewardRanking` decides, then the rarity, then the amount.

The wording of the menu and the chat lines is from game logs of 2026-12-30 and 2026-12-31. A whole run was last
seen on 2027-01-01. The item for the cards says `Loading...` for up to a second after the menu opened, which is waited for.

### Quality of Life: name completion

`NameCompletionListener` (`NameCompletion` in `config.json`, on by default):

- **Drawing:** There is no event for drawing on top of a screen, so `NameCompletionField` takes the place of
  `GuiChat.inputField`, checked every tick. A field that is not exactly a `GuiTextField` belongs to another mod and stays.
- **Tab:** There is no event for keys. But on Tab `GuiChat` asks its field for the cursor
  before anything else, so the name is filled in there, once per key event. Another Tab takes the next name for what was
  typed before the first. No other completion gets through: Lunar has one at the head of `sendAutocompleteRequest`, so the
  field takes no text while Tab is the key at hand, `GuiChat.foundPlayerNames` is a list that stays empty, or the names would
  be listed in the chat, and the `C14PacketTabComplete` is cancelled. Words of `/bw`, `/sw` and `/duels` come before names
  (`GameStatsCommand.suggestionsFor`). Commands without players, such as `/play`, get no names. After `/msg `
  or `/bw ` something is offered before anything is typed (`KNOWN_NEXT`). A held Tab stays at the name.
- **Names:** `KnownNames` has them in the order they are offered: private messages and party invites of the last 10
  minutes, the party, players the chat revealed in a pre-game lobby, this round, the last round, online friends. A round is
  noted from 5 seconds after its start, as the tab lists made-up names in the lobby. Only supported gamemodes count.
- **Requests:** `/party list` once after joining Hypixel (`PartyTracker`, again if no answer comes), from then on the chat
  tells who joins and leaves. Every later answer, whoever asked for it, takes the place of what was known. `/friend list <page>` after joining as well (`FriendList`), 3 seconds apart and at most 25
  pages. Online friends come first, so it stops at the first one who is offline; `Friend > X joined.` and `left.` tell the
  rest. A page is a single chat message with several lines. It is hidden unless the player typed the command.

The wording of the chat lines is from game logs up to 2026-12-31, but for that of an empty friends list and of a removed
friend, which are guesses.

### Quality of Life: auto requeue

`AutoRequeueListener` (`AutoRequeue` in `config.json`, off by default) queues for another game while a player to get away
from waits in the same pre-game lobby, or while its map is blacklisted. Who that is, `RequeueSettings` tells. It shares `PlayerRules` with `ShoutSettings`,
and its screen for players (`RequeuePlayersGui`) shares `RulesGui`, but the values are its own. With no minimum set nobody counts as good, or no lobby would do.

- **Where**: only while `GameState` says `LOBBY`, and not from 1.5 s before the countdown runs out (`LobbyParties.isStarting`), as
  the command might arrive after the start. After that SkyWars players sit in their cages before a line tells of the start.
  `We don't have enough players! Start cancelled.` lifts it. Once a game was seen in a world,
  nothing is sent there any more.
- **Who**: only players the chat revealed (`TabSnapshot.revealed`). The tab of such a lobby lists the own party, and strangers
  under made-up names. The party is left out, as `KnownNames` and `LobbyParties` know it (also
  nicked: whoever writes under the name of their join line is no stranger); for that `/party list` is sent once
  after joining Hypixel also when name completion is off.
  Their tags are read from `BlacklistTags` directly: the stats bring them along in Bed Wars only. Quit lines carry made-up names,
  so somebody who left still counts until the lobby is left.
- **Party**: Hypixel lets only the leader queue, so nothing is sent while somebody else leads (`KnownNames.isLedByOther`). Who leads is
  told by `/party list`, the lines on joining, warps and changes of leaders, and by `Only the party leader can warp you into a game!`,
  should a command have been sent all the same.
- **Maps**: name and mode come from `/locraw`, about 1 s after joining. `RequeueSettings.mapReason` compares the name without case,
  spaces and signs (`GameMaps.key`). Each gamemode has a blacklist of its own, as some names are in both. A map is checked before the players.
- **Map lists**: `BedwarsMaps` and `SkywarsMaps`, each a `GameMaps` with the maps by the modes they are for. The modes only narrow the list
  on the screen. Castle and 4v4 are left out. Bed Wars is from the source named below, SkyWars from https://hypixel.net/threads/1823467/ (as of
  2026-12-07, without retired maps) with spellings checked against the rotation log, https://hypixel.net/threads/4441814/. Chateau is for
  two modes, and so is Sandwars, which the wiki has in Mini and the thread does not. Duels has no list, and no blacklist.
- **Slow generators**: neither `/locraw` nor the scoreboard tells the speed, so `BedwarsMaps` has a fixed list, from
  https://jaayminecraft.github.io/bedwars/ (`data/maps.json` and `data/seasonal_maps.json`, as of 2026-12-03). Only 8-team maps are
  slow; Lotus, Lotice and Rooftop only in Solo, being medium in Doubles. Medium does not count as slow. The source names no speed for
  Atlas Prime, Echo Ruins, Pantheon, Station, Beldam, Dinner Time and Tidings, so they do not count either.
- **Loaded maps**: `BedwarsMapPage` reads those two files again at every start, and `BedwarsMaps.update` adds their maps to the built-in
  list. A speed they name replaces the built-in one; an empty one or `None` does not. No map is ever taken away. If the page cannot
  be reached, the built-in list stays, until the next start. The result is only in memory. There is no such file for SkyWars.
- **Rest**: after 10 lobbies left with neither a game nor a minute without leaving one in between, it pauses for a minute and says so, or a long blacklist would have
  it send commands without end.
- **How**: `/requeue`, a command of Hypixel itself (no official page names it, but forum posts of 2025 and 2026 do, and other
  overlays send it from pre-game lobbies; `/rq` is only an alias of some mods). It is sent once per lobby, unless it came too fast. If the player is still
  there 4 s later, the chat says `Auto requeue failed: /requeue did not work.`, and it gives up on that lobby. If Hypixel turns it down
  because somebody else leads the party, the chat says so at once and the reason is dropped (`isRefusal`), or leaving the lobby for
  another cause within 10 s would be put down to it.
- **Too fast**: soon after another queue command, the player's own included, Hypixel answers `Please don't spam the command!`. In a recording
  that came 1.7 s after joining. So it waits 4 s after joining a lobby and between two commands. If the answer comes all the same, it
  tries again after the same gap, up to 3 times per lobby (`isTooFast`).
- **Reason**: written into the player's own chat 1 s after the new lobby is reached: name, the stats that met the rules
  (`RequeueSettings.dodgedStats`; with match all, all of them), then every tag with its source and reason, or the nick, if those count.

`Players` and `Maps` are only what comes back when `Enabled` is set, so one of them is always true, even while all of it is off.
Stored under `AutoRequeue`: `Enabled`, `Players`, `Maps`, `SlowGenerators`, `MapBlacklist` (names, Bed Wars), `MapBlacklistSkyWars`, `TaggedOnly`, `Tags`, and the rules under the same names as those of `Shout`.

Requeuing because of a player was tried in a game on 2027-01-01, because of a map not yet.

### Chat lines of the mod

The chat listener sees the mod's own lines like any other, and one shaped like
`[TabStats] scoreboard: BEDWARS` was once looked up as a player. So every line goes through
`OwnChat`, which the listener checks: `tell` puts `[TabStats]` in front, `show` does not. Lines are
recognised by identity; hashing a chat component of 1.8.9 can throw.

## 6. Lifecycle: the one real trap

The agent is there before Minecraft is. Until `Minecraft.startGame()` has run,
`Minecraft.getMinecraft()` returns `null` and `mc.ingameGUI` does not exist. This
mod was full of code that assumed otherwise:

- `GameOverlayListener`, `WorldLoader` and `InputListener` each had
  `private final Minecraft mc = Minecraft.getMinecraft();` as a **field initialiser**
- `GameOverlayListener`'s constructor calls `new StatsTab(this.mc, this.mc.ingameGUI)`

Constructing any of it earlier therefore NPEs. So nothing of the mod runs before the hook at the end of `Minecraft.startGame()`, which is the
equivalent of Forge's `FMLInitializationEvent`. It calls `TabStats.start()`:

```java
private void load() {
    ModConfig.getInstance().init();
    BedwarsMapPage.load();

    this.statWorld = new WorldLoader();
    this.gameOverlayListener = new GameOverlayListener();
    // They are called in this order, and the ChatListener keeps the GameState that the others read
    this.registerListeners(new ChatListener(), statWorld, gameOverlayListener, new GuiOpenListener(),
            new InputListener(), new AutoShoutListener(), new BedAlertListener(),
            new ObsidianAlertListener(), new EncounterListener(), new AutoClaimListener(),
            new NameCompletionListener(), new AutoRequeueListener());

    this.applyModEnabled(ModConfig.getInstance().isModEnabled());

    // Behind the listeners: the ChatListener also reads the commands, and one of them keeps Tab from the server
    CommandBus commands = new CommandBus();
    commands.register(new TabStatsCommand());
    commands.register(GameStatsCommand.all().toArray(new GameStatsCommand[0]));
    EventBus.subscribe(commands);
}
```

**If you add a feature, put anything touching Minecraft into this method, or later.**
This is the most likely source of future NPEs in this codebase.

## 7. Build environment

### Build from source

Building needs **JDK 17** or newer:

```bash
git clone https://github.com/Milone0/TabStats-weave.git
cd TabStats-weave
./gradlew build          # Windows: gradlew.bat build
```

The first run downloads Gradle, the Weave artifacts and the Minecraft libraries, and remaps
the vanilla jar, which takes a few minutes. The result is
`build/libs/TabStats-weave-<version>.jar`. `build` also runs the unit tests; `./gradlew test`
runs only the tests. If `java` is not on your `PATH`, run
`JAVA_HOME=/path/to/jdk-17 ./gradlew build`.

### Notes on the setup

- **Gradle 9.4.0**, run on **JDK 17**
- No Java 8 toolchain is provisioned. `options.release = 8` emits Java 8 bytecode against
  the Java 8 API using the JDK 17 compiler. The reason is a hard incompatibility: the
  `foojay-resolver-convention` version that would download a JDK 8 references
  `JvmVendorSpec.IBM_SEMERU`, which Gradle 9 removed, and fails with
  `NoSuchFieldError: IBM_SEMERU`. Either drop the toolchain (done here) or use a
  Gradle-9-compatible foojay release.
- The Weave **Gradle plugin** is still used, only to get Minecraft with MCP names onto the compile classpath.
  Nothing of it is in the jar. Its artifacts come from `https://gitlab.com/api/v4/projects/80566527/packages/maven`,
  which must be listed in **both** `settings.gradle.kts` (`pluginManagement`) and
  `build.gradle.kts` (`repositories`).
- `throws IOException`: in the mcp-named jar the plugin remaps for compilation,
  `GuiScreen.keyTyped` and `GuiScreen.mouseClicked` do **not** declare `throws IOException`,
  while MCP's own sources do. Three overrides had to drop the clause. This is safe in both
  directions, because `throws` is not part of the JVM method descriptor — the override still
  overrides whatever the runtime class declares.
- Runtime dependencies that are **not** shaded: Gson, Apache HttpClient, commons-lang3,
  Guava and LWJGL. All are vanilla 1.8.9 libraries and verified present on Lunar's runtime
  classpath — no `NoClassDefFoundError` appears in the game log. If a future Lunar build
  trims them, shade with relocation.
- Should a dependency bring newer Gson or HttpClient versions onto the classpath, `build.gradle.kts`
  forces the ones 1.8.9 ships (2.2.4, 4.3.3), as they differ: without `setDefaultSocketConfig` in
  `Http`, 4.3.3 waits for a TLS handshake without any limit, while 4.5 times out.
- The `bundle` task builds the jar to install; `jar` and `agentJar` build the two inside it, in `build/inner`.
- `AgentTest` starts the finished jar with `-javaagent` in a JVM of its own. `FakeLunar` stands in for Lunar there, but the
  Minecraft classes are the real ones, so broken bytecode or a hook without a place fails the build. What it cannot
  show is a change in Lunar.

## 8. Where things live

| Path | What |
|---|---|
| `~/.tabstats/TabStats.jar` | the installed jar, named in the JVM argument |
| `~/.tabstats/TabStats.jar.update` | the version `/ts update` installed, used when newer |
| `~/.tabstats/agent.log` | how TabStats got into the game, from the last start — first place to look |
| `~/.tabstats/cache/` | the unpacked inner jars |
| `~/.lunarclient/logs/launcher/main.log` | launcher log, incl. `* Custom JVM Arguments:` |
| `~/.lunarclient/profiles/1.8/logs/latest.log` | the game log |
| `~/.lunarclient/profiles/1.8/logs/config.xml` | log4j config — **regenerated every launch** |
| `~/.lunarclient/db/profiles.db` | SQLite; per-profile `jvm_arguments` column |
| `~/.lunarclient/settings/launcher.json` | `settings.jvmArgs` (global), `settings.advancedMode` |
| `~/.tabstats/config.json` | mod settings and API keys, plaintext. Up to 2.0.0 it was in `tabstats` in the game folder, and is not taken over from there |
| `~/.tabstats/<gamemode>-history-<uuid>.json` | the counted results of an account |
| `~/.tabstats/recordings/` | what `/ts record` wrote |

**A locked `config.json`** (a virus scanner, a cloud sync) costs nothing. If it cannot be read at the
start, even after a few tries, the mod runs on defaults, tries again every 5 s and writes nothing until
then, as the file may hold keys it does not know. A save that could not read or write the file is made
up for the same way. Settings changed in the menu before the late read give way to those in the file;
keys do not. After three failed retries in a row `ModConfig.retry` says so in the chat, once per
lock and as soon as there is a player to tell. Every save first takes over keys edited in the file
by hand, except for those set in the menu since. Of the other settings it writes only those changed in
the menu since the last save and leaves the rest as the file has them (`ModConfig.merged`), so a hand edit
or a second game running at the same time is not undone. Such an edit takes effect with the next start. A file that can be read but is no valid JSON is
another matter: its keys are picked out and a copy is kept as `config.json.broken`. Everything else is then at its
default, Bordic and no blacklists included. The file is created readable by the user only, and a save
keeps whatever permissions it has.

**The Windows installer** (`installer/Install-TabStats.bat`) is a batch file that runs the
PowerShell script below its `#ps-start` line. It writes `profiles.jvm_arguments` through
`winsqlite3.dll`, which ships with Windows 10 and 11, so it needs nothing installed. It
changes only rows with `game_version = '1.8.9'`. In each row it drops every `-javaagent:`
token naming a jar with "tabstats" in its name, then appends its own. Quotes are read the way the launcher
reads them: around an argument, or behind `=` and `:`. It knows nothing of Weave and of TabStats up to 1.7, which ran on it.
A profile without arguments of its own (`NULL`) uses the global ones of `launcher.json`, `settings.jvmArgs`, until it gets
some. So those are copied into it, or they would be lost. A row whose
`lunar_module` is Forge is set back to `lunar`. Advanced Mode is left alone: the launcher
passes `jvm_arguments` with it switched off too, and only hides the field (verified
2026-12-20 from a clean state: no `~/.weave`, no argument, Advanced Mode off, then the
installer and one launch). Lunar must be closed while it runs, so
the launcher cannot write its own copy of the profiles over the change. The database
is copied to `profiles.db.tabstats-<date>` before the change. The launcher splits the field
on spaces, so a home folder with a space in it is written with its 8.3 short name, in the argument only, as
`Move-Item` fails on one. Java reads the argument in the system's
code page and does not start when a letter is missing there (`Łukasz` on a western Windows), and turns
a short name back into the long one. So with any letter outside ASCII in the path the jar goes to
`%ProgramData%\TabStats-<SID>`, which only this user can write to, as everybody may write to `%ProgramData%` and what
lies in the folder is run. The TabStats jar comes from the latest GitHub release, checked by the
`digest` the API reports. If a `TabStats-*.jar` lies next to the installer, it asks which of the
two to install - Enter takes the release, so an old jar left in the downloads folder does not
downgrade anyone by accident. Without such a jar, or with `TABSTATS_NO_PAUSE` set, it asks
nothing; if GitHub cannot be reached it takes the local jar and says so.
The jar is copied as `TabStats.jar.new` first, and a waiting `.update` is deleted before it takes its name. Releases carry only the jar: the README links the installer
straight from `main` (`raw/main/installer/Install-TabStats.bat`), so one link always serves
the newest installer. `.gitattributes` keeps `*.bat` byte-for-byte (`-text`), so that download
has the CRLF line endings it was tested with.

**The macOS installer** (`installer/Install-TabStats.command`) does the same four steps in
bash 3.2 with only what macOS ships: `curl`, `shasum`, `sqlite3` for the profiles
and `osascript -l JavaScript` to read the GitHub JSON, as there is no `jq`. The
whole profile update goes to one `sqlite3 -bail` run inside `BEGIN IMMEDIATE … COMMIT`, so an
error leaves the database unchanged. Values are written as SQL literals with `'` doubled.
A home folder with a space cannot be shortened as on Windows, so the
jar then goes to `/Users/Shared/TabStats-<uid>/`, for this user only. Lunar counts as running while a
process matches `Lunar Client.app/Contents/MacOS/` (the launcher) or `/.lunarclient/jre/`
(the game). `.gitattributes` forces LF on `*.command`, and git stores the file executable.
A browser download loses that bit and adds quarantine, so the README has it started with
`bash <file>`, which needs neither. Tested on Windows with stand-ins for `uname`, `pgrep`,
`curl`, `sqlite3` and `osascript` (2027-01-01). Not yet tested on a real Mac.

**`/ts update`** (`tabstats.update`) installs a new version while the game runs. Windows keeps the jar of a running agent
locked, so it is not replaced: the new one is put next to it as `<jar>.update`, and on the next start the `Launcher` uses
whichever is newer, by the `Implementation-Version` in the manifest. It closes the jar before the game starts, so the update after
that can replace it. If it cannot be started, the installed version is. The installer deletes it.

That leaves one class an update cannot change: the `Launcher` always comes from the installed jar. What it relies on has to stay
in all later versions: `inner/agent.jar`, `inner/mod.jar`, `Implementation-Version`, `Agent.start(Instrumentation, Path)` and the
property `tabstats.jar`.

`Updater` asks `api.github.com/repos/Milone0/TabStats-weave/releases/latest`.
`Versions` compares only the numbers in the version, left to right, so `1.7.0` also beats the
`1.3.0-weave.9` of the old numbering. The jar is downloaded as `<jar>.download`. Before it gets its name it must match the
asset's `size` and the `sha256` in its `digest`, hold the three parts and say the version of the release. Nothing checks for
updates without a command.

Up to 1.7 `/ts update` only takes jars for Weave. It turns down a release with the agent ("download is not a TabStats jar"),
so those users have to run the installer once.

**Version numbers** are the port's own and say nothing about upstream's. The first number goes up when users have to do
something themselves, as with `2.0.0`, which needs the installer once. A release with a new
feature raises the middle number (`1.7.2` -> `1.8.0`), one with only bug fixes the last (`1.7.0` ->
`1.7.1`). Up to `1.6.0` the jars were built as `1.3.0-weave.1` to `1.3.0-weave.9`, and still call
themselves that in the game:

| Built as | Version | | Built as | Version |
|---|---|---|---|---|
| `1.3.0-weave.1` | `1.0.0` | | `1.3.0-weave.6` | `1.3.0` |
| `1.3.0-weave.2` | `1.1.0` | | `1.3.0-weave.7` | `1.4.0` |
| `1.3.0-weave.3` | `1.2.0` | | `1.3.0-weave.8` | `1.5.0` |
| `1.3.0-weave.4` | `1.2.1` | | `1.3.0-weave.9` | `1.6.0` |
| `1.3.0-weave.5` | `1.2.2` | | | |

## 9. Debugging

**Triage in order.** Each step tells you which layer failed:

| Symptom | Look at | Meaning |
|---|---|---|
| no `~/.tabstats/agent.log`, or an old one | `main.log` → `* Custom JVM Arguments:` | the launcher never passed the agent, or the path is wrong |
| it says `could not start` | the stack trace below it | the jar or `~/.tabstats` cannot be read or written |
| it ends with `Waiting for the game` | `Lunar.FIRST_GAME_CLASS` | Lunar starts the game some other way |
| `Could not deal with net/minecraft/client/main/Main` | `Lunar.addToGame` | the class loader has changed |
| `MISSING` for a hook | `MinecraftHooks.ALL` | the method has changed; what it is for does not work, the rest does |
| no line at all for a hook | `Lunar.prepare` | its class was not loaded yet, or comes from Lunar's cache, past the agent |
| all hooked, `/tabstats` unknown | game log for `TabStats could not start` | the start of the mod threw |
| `/tabstats` works, Tab unchanged | whether `ensureCustomOverlayInjected` succeeded | the overlay field was not found or not written — check `Reflect.field` names |
| Tab renders, all stats empty | game log for `[TabStats]` lines (rejected key, throttling, give-ups); `api.hypixel.net` reachable | API layer, not the loader |
| `NoClassDefFoundError: com/google/gson/...` | §7 | a runtime library vanished from Lunar's classpath |

**Finding bugs in how a game is read:** `/ts record` writes down what the server sent and what the mod made of it. It is in
every release but off, and starts only after `/ts record start`, which warns, and `/ts record confirm`. `/ts record stop` ends it, and
`/ts note <text>` marks a moment in it, for example when something was wrong.

It writes to `~/.tabstats/recordings/<start>.jsonl`. It goes on over
restarts until it is switched off, with a new file of up to 500 MB each time; a full one ends it. Old files are not deleted.
Whenever the player joins a server, the chat says that it is still recording. One JSON object a line, `t` the time and `k` the kind:

- what the server sent: `chat` with its colours, `title`, `hotbar`, `sidebar`, `tab`/`untab`, `positions`
  once a second while a game runs, `block` for beds and obsidian (client changes as well as other blocks are left out)
- what the mod made of it: `game`, `where`, `count` (n is -1 when taken back), `unrated`, `ownBed`, `bed`
  with its owner, `own` chat lines, `http` without headers and tokens, `problem` for every warning in the log
- where the stats came from: `load` per player, `source` when one failed, `detour` while the other source goes first, `tag`, `info`
  for what the log has besides warnings
- what the mod knows, whenever it changed: `settings`, `session` (per gamemode: playing, out, lost ...), `nick`, `ownTeam`, `lobby`,
  `names` (party, contacts, rounds), `friendList`, `maps`, `screen`
- names: `reveal` for players known from the chat, `hidden` for an answer kept out of the chat (right after its `chat` line),
  `partyAsk`/`partyAnswer`, `friends` per page, `mention`, `complete` for every Tab with what was typed
- auto requeue: `map` and `dodge` with the verdict on the map and on each player, `requeueHeld` with what holds it back, `requeue`
  when it acts, rests, fails or is refused
- auto claim: `deliveryMenu` with all items, `deliveryState`, `delivery` for what it does there, `claim` for link, cards and pick
- `world` at the start of each world, with the account, the version and what is switched on; `dropped` for lines lost, `full` at the
  end of a file that got too large
- what the player sent (`sent`) and their remarks (`note`)

The files hold private messages and are never sent anywhere. API keys and the ids of reward links are left out.

Everything that makes it up is in `tabstats.recorder`. The rest of the mod only has single calls of `Recorder`, which do
nothing while it is off, and some `describe()` methods marked "For the recording". To take it out, delete the package with
its tests: the compiler then names every call that is left. Besides those there are `isRecording`/`RECORD` in the config.

**Getting FML/Lunar debug output** — relevant only if you go back to investigating the
Forge path. Lunar passes `-Dlog4j.configurationFile=<profileLogs>/config.xml` and
**rewrites that file on every launch**, so editing it in place is useless. Write your own
copy elsewhere with `<Root level="debug">`, or a targeted
`<Logger name="FML" level="trace"/>`, and override the property in the JVM Arguments field;
a later `-D` on the command line wins. Lunar's Forge module also honours
`-Dichor.forgeDebugMappings=true` and `-Dichor.forgeDebugBinpatch=true`.

**Reproducing the Lunar analysis without a JDK.** Lunar bundles its own JRE 17, which is
enough to run a decompiler:

```bash
JAVA=~/.lunarclient/jre/*/bin/java.exe
curl -sSLO https://github.com/leibnitz27/cfr/releases/download/0.152/cfr-0.152.jar
"$JAVA" -jar cfr-0.152.jar <extracted-class-file> --comments false
```

Lunar's own classes are ProGuard-obfuscated into names built from the letters I, C, H, O, R
— but **string constants survive**, so `grep`-ing extracted class files for readable
strings (`Loading mod `, `mcmod.info`, `ichor.`) locates the interesting classes fast,
before decompiling anything.

## 10. Known risks

- **Lunar updates.** The hooks are only in `net.minecraft.*`, which Lunar keeps deobfuscated and stable. The real
  risk is a change to Genesis/Ichor or its class loader. Weave used to take care of that; now it is fixed in
  `tabstats.agent.Lunar` (§2).
- **Hypixel API auth.** `HypixelAPI` sends the key as an `API-Key` header, the documented
  way; the deprecated `?key=` query parameter is no longer used.
- **Two kinds of HTTP 429.** Hypixel throttles when the key's five-minute window is used up,
  but also when the same player is asked for again within about a minute
  (`You have already looked up this player too recently`). Only the first may close the gate
  for every request; `HypixelAPI` recognises the second by its cause, or by
  `RateLimit-Remaining` still being above 0, and throws `PlayerCooldownException`, which
  retries just that player once its 60 s are over. Treating both alike paused everything for the rest of
  the window whenever `/bw` had just fetched the party, so the pre-game lobby went by without
  stats. A used-up window pauses only the key it belongs to (`KEY_PAUSES`), so a new key works at
  once; a global throttle or an outage pauses every key. The stat world also takes over a fresh `/bw` result by UUID
  (`PlayerLookup.getRecentByUuid`), so that path no longer asks twice at all.
- **`jvm_arguments` lives in SQLite.** A launcher schema migration, or deleting and
  recreating the profile, drops the setting. Running the installer again restores it, or it
  can be entered by hand under Settings → Game → JVM Arguments (needs Advanced Mode). A
  schema change that renames the table or a column breaks the installer. It then stops
  with the SQLite error already in step 1, before it changes anything. The update itself
  runs in one transaction.
- **Global vs per-profile JVM args.** Set globally, the agent is started with *every* Lunar
  version, and stays off when `--version` is not 1.8. Use the profile field.
- **Terms of Service.** Injecting into Lunar Client conflicts with Lunar's ToS; Solar
  Tweaks was shut down in 2023 after a cease-and-desist from Moonsworth. Hypixel permits
  API-based stat mods.
- **API keys are stored in plaintext** in `config.json`, as upstream does.

## 11. Versions this was verified against

| Component | Version |
|---|---|
| Lunar Client | 1.8.9, module `lunar`, launcher 3.7.17-ow, Ichor/Genesis, OptiFine 1.8.9 HD U M6_pre2 |
| Lunar's JRE | Zulu 17.0.18 |
| ASM | 9.9.1 |
| Weave Gradle plugin (build only) | 1.4.0 |
| TabStats upstream | 1.3.0 (`451c5b6`) |
| Build JDK / Gradle | Temurin 17.0.20.1 / Gradle 9.4.0 |
| Decompiler used | CFR 0.152 |
| Date | 2026-09-10 |
