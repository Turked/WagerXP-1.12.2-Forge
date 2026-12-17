# WagerXP

WagerXP by MechGaming lets players wager Minecraft XP on player-run tournaments, Roulette, Slots, and Blackjack. Install WagerXP and [CasinoCraft v11](https://www.curseforge.com/minecraft/mc-mods/casinocraft/files/3162517) on the server and each client. Use Minecraft 1.12.2, Forge, and Java 8.

## In-game commands

Use these commands in chat. `/wagerxp` also works in place of `/wagerXP`.

| Command | Who can use it | What it does |
| --- | --- | --- |
| `/wagerXP bracket create` | Any player | Opens the tournament setup screen. |
| `/wagerXP bracket view [name]` | Any player | Opens the named tournament. Leave out the name to open the latest bracket. |
| `/wagerXP bracket dummy` | Operators (level 2+) | Adds a virtual entrant for the current server session. |
| `/wagerXP bracket claim <name>` | Operators (level 2+) | Claims a saved tournament that has no owner. |
| `/wagerXP payout` | Operators (level 2+) | Toggles forced winning outcomes for the operator's new table rounds. Test rounds use real in-game XP. |

## Build

With JDK 8, place `CasinoCraft_1.12.2_v11.jar` one directory above the checkout and run `./gradlew build` (or `gradlew.bat build` on Windows). The release JAR is `build/libs/WagerXP-1.0.jar`.

## License

Copyright © 2026 MechGaming. All rights reserved. See [License.md](License.md).
