# StableBots (Fabric 1.21.11, Java 21)

Server-side mod. Bots are fake players (real skins/inventory/combat) driven by a per-bot "brain".

## Commands (op only; `/stablebots`, `/sb`, and `/un` all work)
- `spawn <name> [team]`, `remove <name|all>`, `respawn <true|false>`
- `teammassspawn <team> <count> [radius]`  -> spawns with the team kit (commander kit rolled by chance, max 1 alive)
- `team <id> kit save` / `commanderkit save`   -> copies YOUR inventory (items, enchants, armor, offhand)
- `team <id> commanderchance <0-100>`
- `team <id> technique <name> <true|false>`    -> STRAFE CRITS SHIELD RANGED HEAL COMBO_BREAK HIT_AND_RUN ARENA LOOT COUNTER MISTAKES COORDINATE TRASH_TALK SPECTATE
- `team <id> talk <0-100>`, `skillcap <0-100>`, `skillboost <-50..50>`, `maxfocus <1-10>`, `info`
- `phrase add <category> <text>` / `list <category>` / `remove <category> <index>`
  Categories: SPAWN GREET FIGHT_START WIN LOSE LOW_HP CHASE DEATH ANSWER IDLE_CHAT COMBO REVENGE RIVAL STREAK TAUNT TEAM_CALL TEAM_HELP
  Placeholders: {player} {bot} {how} {weapon} {record}
- `training start <pairs> [radius]` / `training stop`
- `list`, `reload`, `say <bot> <text>`
- `settings` (list), `settings <key> <value>`, `settings reset` -> chat/behaviour options (reply chance, delays, hear range, silence breaker, bot conversations...)
- `profile <botname>` -> wins/losses, skill, rivals, achievements

## Files (config/stablebots/)
profiles.json (bot history, mastery, opponent memory), teams.json, phrases.json

## Where each feature lives
Trash talk: chat/PhraseBank + BotBrain.say | Memory: data/OpponentRecord | Dynamic skill: ai/SkillModel
Spectating: ai/SpectatorLearning | History/achievements: data/BotProfile + BotBrain.onKill/onDeath
Arena: ai/ArenaScanner | Team coordination: BotManager (focus, maxFocus, commander) | Kits: team/KitDef
Loot: ai/LootIntel | Training: BotManager.startTraining | Combat IQ: ai/CombatIQ | Combos: ai/ComboTracker
Weapon mastery: BotProfile.mastery | Clutch: BotBrain.doClutch | Movement personalities: ai/MovementStyle
Counter-fighting: BotBrain.counterPlan | Mistakes: ai/MistakeEngine

## Porting notes
Written against Yarn names but NOT compiled here. Version-sensitive calls are isolated in
bot/BotPlayer (world(), spawn, tick), bot/FakeConnection, and command/BotCommands.op().
Check gradle.properties against https://fabricmc.net/develop.

## Chat behaviour
chat/ChatDirector: greetings -> GREET, questions -> ANSWER (one bot replies, with typing delay); a repeated player message is mostly ignored (repeatIgnoreChance) and bots never reuse their last 6 phrases; two idle allied bots start a short chat; bots break long silences with IDLE_CHAT.

## Skill sliders (0-100, 50 = neutral)
Global: `/stablebots settings skillReaction|skillAim|skillWebPlacement|skillIQ|skillClutch|skillChatty|skillMace|skillCart <0-100>`
Per team: `/stablebots team <id> skill <reaction|aim|web|iq|clutch|chatty|mace|cart> <0-100>` (`skillreset` clears overrides; team values beat global).
They shift each bot's own dynamic skill by up to +/-0.5, so bots still learn. Chatty scales talking (0 silent, 100 = 2x).
Techniques WEBS, CARTS, MACE_SMASH can be toggled per team. Webs need cobwebs, carts need TNT minecarts, mace smashes need a mace plus wind charges in the bot's inventory (put them in the team kit).

## Teams (new)
- `team <id> massspawn <count> [radius]`  (old `teammassspawn <team> <count>` still works)
- `team <a> fight <b> [count] [distance]`  spawns two sides facing each other, each with its own saved kit
- `team <id> settings`  opens that team's page in the GUI
- `team <id> friendlyfire <true|false>`, `color <name>`, `nametag <true|false>`, `level <beginner|decent|pro|sweaty|auto>`
- Colour / name tag / friendly fire use a vanilla scoreboard team named `sb_<id>`.
- Skill levels keep every bot's effective skill inside a band: beginner 10-35%, decent 35-60%, pro 60-85%, sweaty 85-100%. Bots still learn inside the band; sliders and team skillcap apply on top.

## Settings GUI
`/stablebots settings` opens a chest menu (left click = +/toggle, right click = -):
Team Settings (friendly fire, colour, name tag, skill level, talk, max focus, commander chance, save kit / commander kit from your inventory, techniques, per-team sliders, spawn),
global Skill Sliders, and Chat & Behaviour. `settings list` prints everything as text.

## Smart item requests & trading (trade/)
- **Needs** (`NeedCalculator`): computed from the bot's OWN inventory against the configured loadout (settings `wantSwordTier`, `wantArmorTier`, `wantProtection`, `wantSharpness`, `wantGoldenApples`, `wantTotems`, `wantArrows`, `wantFood`, `wantPotions`, `wantBlocks`, `wantDiamonds`). A piece only counts if ONE item meets both tier and enchant level.
- **Asking**: only when idle and no enemies near; one request per `requestIntervalSeconds`, global gap between all bots, targeted at teammates / known helpers when nearby, urgent wording when low on health, reminders after unanswered asks, gives up after `maxAsksPerNeed` for `giveUpMinutes`. Memory persists in profiles.json (`trade status <bot>`).
- **Chat understanding** (`ItemVocab`): "anyone got spare diamonds?", "I have a Protection IV chestplate", "anyone willing to trade?", "what do you need?". Offers are accepted, rejected or negotiated (lower tier/Protection, unclear tier). Accepted offers make the bot walk to the giver.
- **Verification**: thanks are only sent after the bot's inventory counts actually increase for an item it asked for/accepted; the thanks names the specific enchant/tier only if the inventory now satisfies it. No re-asking right after receiving (`receivedCooldownSeconds`).
- **Giving / swaps**: bots only give surplus (never worn armor, offhand, selected slot, or what their own loadout wants), max `giveLimit` per hand-over with a per-recipient cooldown. Agreed swaps: they receive first, then give back.
- **Permissions** (all in `TradePermissions`): `acceptFromTeammates/Players`, `giveToTeammates` (default on), `giveToPlayers` (default OFF), `allowTrades`; `/stablebots trade allow|deny|clear <player>`, `trade list`. Deny beats everything. Enemy-team bots never trade. Bots never read other players' inventories, and nothing in chat or commands exposes a bot's inventory except through these rules. Allow-listed players are not attacked (`allowlistIsFriendly`).
- Teams can disable it: `team <id> technique trade false`. GUI: Settings > Trading & Requests.

## /stablebot command set (aliases: /stablebots, /sb)
| Command | What it does |
|---|---|
| `summon <name> [team]` | Spawn a bot at your position (`spawn` still works) |
| `remove <name\|all>` | Remove a bot |
| `heal <name\|all>` | Restore health and hunger |
| `equip <name\|all> <kit>` | Give a saved or imported kit |
| `difficulty <level>` / `difficulty <bot> <level>` | beginner, decent, pro, sweaty, auto (easy/normal/hard/expert also work). One argument = all bots |
| `style <style>` / `style <bot> <style>` | balanced, rusher, tank, kiter, trickster |
| `aggressive <on\|off>` / `aggressive <bot> <on\|off>` | off = bot only fights back |
| `follow <player>` / `follow <bot> <player>` / `follow stop [bot]` | Trail a player (never attacks them) |
| `defend <player>` / `defend <bot> <player>` / `defend stop [bot]` | Follow and attack whoever threatens them |
| `train <bot>` / `train stop` | Spawns a sparring partner of similar skill |
| `traits <bot>` | Shows the six combat behavior settings |
| `traits <bot\|all> <trait> <0-100>`, `traits <bot> reset`, `traits <bot> gui` | Edit traits |

Traits (per bot, saved with its profile; every new bot gets its own random spread around 75/65/81/80/75/85):
Aggression (how far away it hunts, how often it presses vs hit-and-runs), Reaction speed (turn speed, combo/ranged response), Aim accuracy,
Movement skill (spacing, strafe unpredictability, jump timing), Defensive intelligence (earlier clutch mode, shielding, dodging drawn bows),
Combat awareness (how far it notices enemies, how fast it re-evaluates targets, peeling for teammates). Styles add small bonuses to these.

## Kits
- `kit save <name>` (or `create`) saves your current inventory (enchants included) to config/stablebots/kits.json
- `kit list`, `kit delete <name>`, `kit reload`, `kit source <path>`
- Kits are also read from another mod's kit file (VexBot): the mod looks in config/vexbot/ (kits.json or a kits folder), or use `kit source <path>`.
  The importer accepts common JSON shapes (see team/KitImporter.java). VexBot's real file format isn't documented, so if your kits don't import, send me the file.
- `team <id> usekit <kit>` / `usecommanderkit <kit>` make a team spawn with a named kit.

## Free for all
`/stablebot ffa <players> [kit]` (also `/stable ffa ...`): spawns 2-40 bots in a ring around you, each on its own one-bot team so everyone fights everyone (you too).
Kit is optional (default iron kit otherwise). Eliminations are announced in chat, eliminated bots don't respawn, last bot standing wins.
`/stablebot ffa status`, `/stablebot ffa stop` (removes the bots).

## Audit fixes (latest)
- Bots now wipe stale saved player data on spawn (old inventory/health/effects/dimension came back from the playerdata file).
- Removal goes through the real disconnect path; names are validated (1-16 letters/digits/_) and can't clash with a real player; bot names are case-insensitive in commands.
- `settings <key> on|off` was silently setting false for "on"; fixed. Numeric settings are clamped to sane ranges.
- Respawned bots keep follow/defend; empty random-name profiles are pruned; inventory scan is one pass; awareness scan is cached (perf with many bots).
