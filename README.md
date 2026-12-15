# WagerXP

Wager raw Minecraft experience points on Roulette, Slots, and optional Blackjack. Enter a wager at the table and see your available XP, committed stake, and net result in the game menu. Winnings go straight into the player's experience bar.

## Install

Use Minecraft 1.12.2, Java 8, and Forge. Install the required v11 game dependency and WagerXP on the server and each client. The release JAR contains WagerXP code and resources. [Required game dependency](https://www.curseforge.com/minecraft/mc-mods/casinocraft)

## Play

- Right-click a supported machine to play. Sneak-right-click an unlocked machine or use its configured key to open its setup menu.
- Enter the XP cost per bet, payline, or base hand. In Roulette, use **Place wager** to commit the selected spot and **End turn** to pass to the next player.
- Slots starts with one payline. Additional paylines each cost the base wager. Press **Spin**, then **Hold reel** for each reel. The server chooses the stop after each hold and uses the machine's original reels and pay table.
- Blackjack's split and double actions each cost one additional base wager. The table's game rules determine the award.

Server owners can edit the `server.enabledGames` list in `config/wagerxp.cfg` and restart. Defaults are `roulette` and `slots`. Add `blackjack` to enable it. An empty list disables XP play.

The server completes paid rounds when players close the screen, disconnect, or the server shuts down normally. Inactivity passes Roulette turns, holds remaining slot reels, and stands on Blackjack hands. A death forfeits an unresolved wager. If the server stops abruptly, it keeps committed debits and completed credits from the player record and discards unfinished rounds. XP awards are capped by Minecraft 1.12.2's integer XP limit.

## Build

Use JDK 8. Place the unmodified `CasinoCraft_1.12.2_v11.jar` one directory above the project, or pass its path with `-PcasinoCraftJar=<path>`. The dependency is required for Forge development runs. The Gradle build remaps it for the development classpath.

```powershell
.\gradlew.bat build
```

The release is `build/libs/WagerXP-1.0.jar`. `runClient` and `runServer` use separate directories under `run/`.

WagerXP by MechGaming. The required dependency and its assets are by Epidra and are installed separately.
