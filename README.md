# HeadDrop

[![Discord](https://img.shields.io/discord/726505535192694864?style=for-the-badge)](https://discord.gg/fV4P2yMSgR)
[![Release](https://img.shields.io/github/v/release/RRS-9747/HeadDrop?style=for-the-badge)](https://github.com/RRS-9747/HeadDrop/releases/latest)
[![Downloads](https://img.shields.io/spiget/downloads/99976?style=for-the-badge)](https://www.spigotmc.org/resources/%E2%9C%85-headdrop-1-13-1-18-2-fully-customizable.99976/)
[![Rating](https://img.shields.io/spiget/stars/99976?style=for-the-badge)](https://www.spigotmc.org/resources/%E2%9C%85-headdrop-1-13-1-18-2-fully-customizable.99976/)
![](https://img.shields.io/github/languages/code-size/RRS-9747/Headdrop?style=for-the-badge "Code size in bytes")
[![CodeFactor](https://img.shields.io/codefactor/grade/github/RRS-9747/HeadDrop?style=for-the-badge)](https://www.codefactor.io/repository/github/rrs-9747/HeadDrop)<br>

A lightweight, fully customizable player & mob head drop plugin for **Paper** and **Folia** servers.

---

## Features

- **Player & 916 Mob / Variant Heads** — Supports players, mobs, and detailed mob variants (axolotls, bees, cats with collar colors, copper golems, foxes, frogs, frostbite, goats, horses, llamas, pandas, parrots, rabbits, sheep + `jeb_`, shulkers, tropical fish, villagers & zombie villagers, wolves, happy ghasts, nautilus, camel husk, parched, sulfur cube, and more).
- **Flexible Drop Chance & Modifier System** — Per-mob drop toggles & percentages, `ADDITIVE` or `MULTIPLICATIVE` Looting scaling, weapon bonuses (`Weapon-Bonuses`), granular `SpawnReason` multipliers (`Spawn-Modifiers`), permission bonuses (`headdrop.chance.1`–`100` & `headdrop.multiplier.<value>`), timed global boost events (`/hd boost`), charged creeper universal beheading, required weapon whitelist, baby mob toggle, NPC protection, and per-world disabling.
- **Anti-Farm & PvP Controls** — Per-victim PvP drop cooldowns (`Anti-Farm.Player-Cooldown-Seconds`), same-IP/self-kill protection (`Anti-Farm.Block-Same-IP`), direct-to-inventory drops (`Drop-To-Inventory`), anvil rename blocking (`Block-Anvil-Rename`), personal drop/message toggles (`/hd toggle`), and MiniMessage behead broadcasts with weapon hover tooltips (`Behead-Message`).
- **Persistent Names, Lore & Inspection** — Customizable head lore with `{KILLER}`, `{DATE}`, `{WEAPON}`, `{WORLD}`, `{BIOME}`, `{COORDS}`, `{DEATH_CAUSE}`, and PlaceholderAPI support. Display names and lore persist across breaking, water/lava flow, pistons, and explosions — and can be inspected in place via **Shift + Right-Click**.
- **Note Block Sounds** — Configurable mob note block sounds per head.
- **Database & Leaderboard** — Built-in HikariCP SQLite / JDBC storage for head hunter points, exact variant tracking, top-10 leaderboard, and automatic inactive data cleanup.
- **Native Paper & Folia Support** — Region-safe scheduling for Folia and async database/update tasks.
- **Plugin Integrations:**
  - **PlaceholderAPI** — Player points, leaderboard ranks, mob config values, weapon/looting/permission bonuses, and active boost event placeholders.
  - **WorldGuard** — Registers a `HeadDrop` region flag to allow or block head drops per region.
  - **GeyserMC** — Automatically registers custom mob skull textures for Bedrock players.
- **Developer API** — Register custom entity drops via `HeadDropAPI` or listen/modify drops (including exact `getHeadVariant()`) with `HeadDropEvent`.

> **Looking for more?** Check out **[HeadDrop Premium](https://www.spigotmc.org/resources/%E2%9C%85-headdrop-premium-26-fully-customizable.111758/)** on SpigotMC for the Head Browser GUI, 904-Variant HeadDex Collection Book, Drop Particles & Sounds, Head Effects, Achievements, Mob & Player-Placed PvP Bounties, Head Market (with full texture preservation, search, and sorting), Head Fusion, Discord Bot integration, and Web Dashboard.

---

## Installation

1. **Requirements:** Paper or Folia server running **Java 21+**.
2. Download the latest JAR from [GitHub Releases](https://github.com/RRS-9747/HeadDrop/releases/latest), [Modrinth](https://modrinth.com/plugin/headdrop), or [SpigotMC](https://www.spigotmc.org/resources/%E2%9C%85-headdrop-1-13-1-18-2-fully-customizable.99976/).
3. Drop the JAR into your server's `plugins/` folder and restart the server.
4. Edit `plugins/HeadDrop/config.yml` and `plugins/HeadDrop/lang.yml`, then run `/headdrop reload`.

For full configuration details, check the [Wiki](https://github.com/RRS-9747/HeadDrop/wiki).

---

## Commands

| Command | Aliases | Description | Permission |
| --- | --- | --- | --- |
| `/headdrop help` | `/hd help` | Show plugin command help | — |
| `/headdrop reload` | `/hd reload` | Reload `config.yml` and `lang.yml` | `headdrop.reload` |
| `/headdrop leaderboard` | `/hd leaderboard` | View the top 10 head hunters (requires Database) | `headdrop.view.leaderboard` |
| `/headdrop toggle [drops\|messages]` | `/hd toggle` | Toggle personal head drops or behead broadcast messages | `headdrop.toggle` |
| `/headdrop boost <mult> <min> \| stop \| status` | `/hd boost` | Start, inspect, or stop a timed global drop boost event | `headdrop.boost` |
| `/headdrop gui` | `/hd gui` | Open the Head Browser GUI *(Premium)* | `headdrop.gui.view` |
| `/headdrop debug` | `/hd debug` | Generate a `debug.txt` report *(Console only)* | Console |
| `/head [player]` | `/skull [player]` | Get your own or another player's head | `headdrop.head` |

---

## Permissions

| Permission | Description | Default |
| --- | --- | --- |
| `headdrop.admin` | Grants `reload`, `head`, `gui.move`, `notify`, and `boost` | `op` |
| `headdrop.reload` | Reload plugin configuration and language files | `op` |
| `headdrop.head` | Obtain your own or another player's head via `/head` | `op` |
| `headdrop.view.leaderboard` | View `/headdrop leaderboard` | `true` |
| `headdrop.gui.view` | Open the HeadDrop GUI | `true` |
| `headdrop.gui.move` | Take heads from the HeadDrop GUI | `op` |
| `headdrop.killer` | Allow a player to trigger head drops when killing mobs/players | `true` |
| `headdrop.player` | Allow a player to drop their own head on death | `true` |
| `headdrop.toggle` | Toggle personal head drops and behead messages via `/hd toggle` | `true` |
| `headdrop.boost` | Start or stop timed global drop boost events via `/hd boost` | `op` |
| `headdrop.silentbehead` | Suppress global behead broadcasts for this killer | `false` |
| `headdrop.notify` | Receive update notifications on join/check | `op` |
| `headdrop.chance.1` – `headdrop.chance.100` | Add +1% to +100% bonus drop chance when `Enable-Perm-Chance` is enabled | `false` |
| `headdrop.multiplier.<value>` | Multiply drop chance (e.g. `headdrop.multiplier.1.5`) when `Enable-Perm-Multiplier` is enabled | `false` |

---

## PlaceholderAPI

| Placeholder | Description |
| --- | --- |
| `%headdrop_points%` / `%headdrop_headcount%` | Player's total head hunter points |
| `%headdrop_top_name_<rank>%` | Player name at leaderboard rank `<rank>` (e.g., `1`) |
| `%headdrop_top_points_<rank>%` | Points at leaderboard rank `<rank>` |
| `%headdrop_mob_chance_<MOB>%` | Configured drop chance for `<MOB>` (e.g., `ZOMBIE`) |
| `%headdrop_mob_points_<MOB>%` | Configured points for `<MOB>` |
| `%headdrop_mob_enabled_<MOB>%` | Whether head drops are enabled for `<MOB>` |
| `%headdrop_looting_bonus%` | Current Looting bonus from the player's held weapon |
| `%headdrop_perm_bonus%` | Player's additive permission drop chance bonus (`headdrop.chance.<n>`) |
| `%headdrop_perm_multiplier%` | Player's multiplicative permission boost (`headdrop.multiplier.<v>`) |
| `%headdrop_weapon_bonus%` | Configured weapon bonus for the player's held item |
| `%headdrop_total_bonus%` | Combined Looting + permission + weapon additive bonus |
| `%headdrop_boost_multiplier%` | Active global boost event multiplier (`1` if inactive) |
| `%headdrop_boost_remaining%` | Remaining time on the active global boost event |

---

## Developer API

Listen to or modify drops with `HeadDropEvent`:

```java
@EventHandler
public void onHeadDrop(HeadDropEvent event) {
    ItemStack head = event.getHeadItem();
    // Modify head item or cancel the drop:
    // event.setHeadItem(customHead);
    // event.setCancelled(true);
}
```

Or register custom entity head drops with `HeadDropAPI`:

```java
HeadDropAPI.registerEntityDrop(EntityType.ZOMBIE, 25.0f, () -> customHeadItem, 5);
```

---

## Building from Source

Requires **Maven** and **JDK 25** (compiles to Java 21 bytecode via `--release 21`):

```bash
git clone https://github.com/RRS-9747/HeadDrop.git
cd HeadDrop
mvn clean package
```

The shaded plugin JAR will be output to `HeadDrop-Free/target/HeadDrop-Free-<version>.jar`.

---

## Metrics

[![](https://bstats.org/signatures/bukkit/HeadDrop.svg)](https://bstats.org/plugin/bukkit/HeadDrop/13554 "HeadDrop on bStats")
