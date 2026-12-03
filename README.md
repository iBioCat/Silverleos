# Silverfishyr

An ancient cave chameleon for **ModJam 2026 — Echoes of the Past**.

It waits in the dark, blending into nearby stone. Get too close, bring a light, or hit it — and it drops the disguise, spits, then fights up close. The spit leaves an itch that slowly chips health.

A Fabric mod for Minecraft **26.1.2**, animated with **GeckoLib**. Mod id: `silverfishyr`.

## Credits

| | |
| --- | --- |
| Code | [iBioCat](https://github.com/iBioCat) |
| Model and animations | Dimiler |

## Stack

| Component | Version |
| --- | --- |
| Minecraft | 26.1.2 |
| Fabric Loader | 0.20.1 |
| Fabric API | 0.155.2+26.1.2 |
| Fabric Loom | 1.17-SNAPSHOT |
| GeckoLib | 5.5.2 |
| Gradle | 9.5.1 |
| Java | 25 |

## Playing

Rare spawn in caves (no sky light, lower half of the world). Or spawn it:

```
/summon silverfishyr:silverfishyr
```

A Prism pack with the mod, Fabric API, and GeckoLib is on the [latest GitHub release](https://github.com/iBioCat/Silverleos/releases/latest).

The mod name and version sit in the top-left corner of the in-game HUD, so you can tell which
build is loaded without opening the mod list.

## Settings

Press **K** in game, or edit `config/silverfishyr.json` by hand. There is one switch per mob:

```json
{
  "version": 1,
  "mobs": {
    "silverfishyr": true,
    "ionic": true,
    "hollyphant": true
  }
}
```

A mob switched off stops spawning naturally, and that is all: spawn eggs, `/summon` and a
spawner keep working, so trying a mob out does not mean switching it back on. The value is read
on every natural spawn attempt, so a click in the screen takes effect in the world that is
already open.

On a dedicated server the file on the server is the one that matters — the in-game screen only
drives singleplayer, and it says so instead of pretending otherwise.

## Building

Java 25 does not need to be installed: the Gradle toolchain resolver downloads it.

```bash
./gradlew build      # build/libs/silverfishyr-<version>.jar
./gradlew runClient
```

On Windows use `gradlew.bat`. Minecraft 26.x uses official Mojang mappings.

## License

MIT — see [LICENSE](LICENSE).
