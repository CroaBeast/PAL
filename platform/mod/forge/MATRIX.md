# Forge - artifact matrix

One shared loader tree, `legacy` plus a `modern` container split by Java release:

```text
forge/
    build.gradle.kts
    src/                       shared sources with //? version directives
    legacy/
    modern/                    noop container, ships nothing itself
        java_17/
        java_21/
        java_25/
    reference/                 IDE only, ships nothing
```

Each artifact owns only its `gradle.properties`. The central script reads those
properties and `gradle/pal-mod-preprocess.gradle.kts` copies `src/main/java` into
generated sources, resolving `//?` directives for the representative Minecraft version.

`modern` used to be one artifact compiled only against 26.2, at Java 25, while claiming to
run all the way down to 1.20.2. A Java-25 class file cannot be loaded by the older JVM a
1.20.4 or 1.21.11 server actually runs, so the claimed range and the runnable range never
matched. Each `java_XX` range now compiles against its own representative version, at the
Java release that version actually requires. `legacy`'s own Java 17 (1.18.2-1.20.1, Forge
40.x) is a different artifact from `modern:java_17` (1.20.2-1.20.4, Forge 49.x) on purpose:
the two spans need different Forge major versions, and the shared tree already branches on
1.20.2 for reasons unrelated to Java.

## Commands

```text
gradlew :platform:mod:forge:legacy:build
gradlew :platform:mod:forge:modern:java_17:build
gradlew :platform:mod:forge:modern:java_21:build
gradlew :platform:mod:forge:modern:java_25:build
gradlew build
```

## Artifacts

| Gradle project | Output | Compiles against | Claims Minecraft | Forge | Java |
| --- | --- | --- | --- | --- | --- |
| `legacy` | `PAL-Forge-Legacy` | 1.18.2 | 1.18.2-1.20.1 | 40.3.11 | 17 |
| `modern:java_17` | `PAL-Forge-Java17` | 1.20.4 | 1.20.4 | 49.2.0 | 17 |
| `modern:java_21` | `PAL-Forge-Java21` | 1.21.11 | 1.20.5-1.21.11 | 61.2.0 | 21 |
| `modern:java_25` | `PAL-Forge-Java25` | 26.2 | 26.1-26.2 | 65.1.1 | 25 |

Forge 1.17.1 and older need a different event/networking surface and are not covered by
this Legacy artifact. `modern:java_17` claims only 1.20.4, not 1.20.2-1.20.4: PAL's own
`forge` dependency floor tracks `forge.version`'s major (49), and Forge 49.x only ever
shipped for 1.20.4 - a real 1.20.2 server tops out at Forge 48.x and rejects the jar
outright (`needs forge 49 or above`), confirmed by `local-network/scripts/boot-test.ps1`.
1.20.2-1.20.3 have no covering artifact.

Minecraft ships without obfuscation from 26.1, so only `modern:java_25` sets
`fabric.loom.disableObfuscation=true` and skips `loom.officialMojangMappings()`; the other
two `modern` ranges need official mappings the same way `legacy` does.

## reference

`src/main/java` is not a source root of `legacy` or `modern`: both compile their own
preprocessed copy under `build/generated`, so no module owned the shared tree and the IDE
showed it as plain text with no resolution. `reference` is a range whose source set *is*
that tree, pinned to 1.20.1 - the version the active branches are written against - so the
IDE resolves it against a matching Minecraft classpath.

It declares `pal.ide.only=true`, which disables `compileJava`, `processResources` and every
jar task, so `gradlew build` does the same work it did before and produces no extra
artifact. It only costs a Minecraft 1.20.1 setup on Gradle sync.

One block still resolves against the wrong version, because its active branch was left on
a 1.20.3+ arm: `PALCommands.source`, the `sendSuccess` supplier overload.
