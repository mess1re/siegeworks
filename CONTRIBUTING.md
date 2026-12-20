# Contributing to Siegeworks

Pull requests are welcome. For fixes you tested in-game, include the steps to
reproduce the bug and the Minecraft version and loader you tested on.

## Code style and project layout

Use four spaces and explicit imports. Keep formatting changes local to the code you touch.

When changing weapon balance, check the [data definitions](src/main/resources/data/siegeworks/definitions)
first. For example, the [culverin](src/main/resources/data/siegeworks/definitions/siege_engines/culverin.json)
sets muzzle velocity and accuracy. The [cannonball](src/main/resources/data/siegeworks/definitions/projectile_physics/cannon_ball.json)
sets mass, material and armor penetration. Changes to the ball affect every gun that fires it.

## Cross-version changes

Stonecutter keeps 1.21.1 active in Git. Edit the shared files under `src` and keep
version guards around the Minecraft calls that differ. The commented-out 1.20.1
branches are still compiled for that target.

For loader-specific calls from shared code, check
[`SiegePlatform`](src/main/java/me/mss1r/siegeworks/platform/SiegePlatform.java)
first. Each `@ExpectPlatform` method needs a matching `SiegePlatformImpl` method
on the loaders that compile it.

Keep references to optional mods inside their integration packages. A reference in
a shared method signature can load a missing class before the mod check runs.

## Testing

Run `sh gradlew build` with JDK 21 to build all four targets. Gradle uses a Java 17
toolchain for 1.20.1. To test local Axiomata changes, pass `-Paxiomata.localDir=/path/to/jars`
to Gradle. Use the directory containing all four Axiomata jars. The shared code
compiles against the Fabric jar even when you only run Forge or NeoForge.

GameTests run separately from `build`. Use `-PgameTestFilter=class.method` to select
shared tests by a case-insensitive name fragment.

```sh
sh gradlew :forge:1.20.1:runGameTestServer :neoforge:1.21.1:runGameTestServer
sh gradlew :fabric:1.20.1:runGameTest :fabric:1.21.1:runGameTest -Penable_recruits_compat_runtime=false
```

Fabric's standalone GameTest server skips the startup hooks that Recruits needs.
Use `runLifecycleTest` for crew and ladder tests on Fabric. On Forge and NeoForge,
pass the same namespaces to `runGameTestServer`.

```sh
sh gradlew :fabric:1.21.1:runLifecycleTest -PgameTestNamespaces=siegeworks_recruits,siegeworks_ladder_regression
```

Keep troop traffic and config migration tests in separate runs from projectile tests.
Troops can intercept shots, and migration fixtures change movement settings.

<details>
<summary>RTS orders and config migration</summary>

The map tests need both Recruits and RTS Command enabled. The development runs
include both by default on Forge and NeoForge.

```sh
sh gradlew :forge:1.20.1:runGameTestServer :neoforge:1.21.1:runGameTestServer \
  -PgameTestNamespaces=siegeworks_rts_regression
```

To test config values before Forge or NeoForge corrects them, use the migration init script.

```sh
sh gradlew :forge:1.20.1:runGameTestServer :neoforge:1.21.1:runGameTestServer \
  -I scripts/config-migration-tests.init.gradle \
  -PgameTestNamespaces=siegeworks_config,siegeworks_config_upgrade \
  -Penable_recruits_compat_runtime=false -Penable_rts_compat_runtime=false
```

On Fabric, run `runLifecycleTest` without a namespace override for migration tests.
Add `-Ptest.globalServerConfigs=false` to exercise per-world configs.

</details>

## Assets

Edit engine models in [Blockbench](src/main/blockbench/models). Export the GeckoLib
model to [geo](src/main/resources/assets/siegeworks/geo). If you change the geometry
or stage assignments, use **File &rarr; Export &rarr; Construction Markup** with
[Axiomata's Build Sections plugin](https://github.com/mess1re/axiomata/tree/0.1.0-beta.11/tools/blockbench)
to `src/main/resources/data/siegeworks/construction/<model>.json`.

For third-party assets, record the source and license in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
