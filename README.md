# Clay Golems
# [DOWNLOAD](https://modrinth.com/plugin/foodsize](https://modrinth.com/mod/clay_golems)
<img src="assets/clay-golems-icon.png" alt="Clay Golems icon" width="128">

Build a clay golem with a carved pumpkin. Raw golems look for shelter when it rains; fired golems patrol your fence, ring a bell to warn you, and fight monsters.

<!-- Add the gameplay GIF at this path before publishing. -->
<img src="assets/clay-golems-in-game.gif" alt="Clay Golems gameplay preview">

## Getting started

| Put a carved pumpkin on… | What you get | Repair it with… |
| --- | --- | --- |
| A clay block | Raw clay golem | A clay ball |
| A plain terracotta block | Fired clay golem | A brick |

Place the carved pumpkin last. Each repair item restores up to four hearts to a damaged golem.

### Raw golems

Raw golems do not fight. When it rains, they look for reachable shelter nearby, including under glass, and wait there until the rain stops. If they cannot reach cover, they still take rain damage. Water damages them too.

### Fired golems

- **Patrol:** A fired golem can walk around the outside of a closed vanilla fence or wall on roughly level ground. Leave a clear path along the outside. If it cannot find a complete route, it stays near where you built it.
- **Alarm:** If the golem spots a distant threat and can reach a bell within 48 blocks, it rings once for that alert. If the threat is already close, it fights immediately. A bell is optional.
- **Combat:** Fired golems can attack zombies, skeletons, slimes, and magma cubes, and those mobs can start the fight too. Creepers are excluded. On Normal, it deals 4–6 damage per hit before armor.

## Installation

Install Fabric Loader and Fabric API. Put **one** Clay Golems JAR matching your Minecraft version in your profile's `mods` folder. Remove the older Clay Golems JAR when upgrading. For multiplayer, install the matching mod and Fabric API on the server and each client.

| Minecraft Java | JAR suffix (1.0.12) | Java | Tested Fabric API |
| --- | --- | --- | --- |
| 1.21.11 | `+mc1.21.11.jar` | 21 | `0.141.7+1.21.11` |
| 26.1, 26.1.1, 26.1.2 | `+mc26.1.x.jar` | 25 | `0.155.5+26.1.2` |
| 26.2 | `+mc26.2.jar` | 25 | `0.161.2+26.2` |
| 26.3 | `+mc26.3.jar` | 25 | `0.170.0+26.3` |
| 26.4, 26.4.1 | `+mc26.4.x.jar` | 25 | `0.170.0+26.4.1` |

Fabric Loader 0.20.1 was used for testing. The 1.21.11 JAR does not work on 26.x.

## Build from source

**Minecraft 1.21.11** requires JDK 21 and Gradle 9.2.1.

```bash
cd minecraft-1.21.11
gradle build
```

Look for the mod JAR in `minecraft-1.21.11/build/libs/`.

**Minecraft 26.x** requires JDK 25 and Python 3.11 or newer. Run this from the repository root:

```bash
python3 minecraft-26/build.py --java-home /path/to/jdk-25 --target 26.4.x
```

Use `26.1.x`, `26.2`, `26.3`, or `26.4.x` for `--target`. Omit it to build all four. Output goes to `minecraft-26/build/`.
