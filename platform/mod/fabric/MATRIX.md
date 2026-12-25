# Fabric - artifact matrix

One shared loader tree, `legacy` plus a `modern` container split by Java release:

```text
fabric/
    build.gradle.kts
    src/                       shared sources with //? version directives
    legacy/
    modern/                    noop container, ships nothing itself
        java_16/
        java_17/
        java_21/
        java_25/
```

Each artifact owns only its `gradle.properties`. The central script reads those
properties and `gradle/pal-mod-preprocess.gradle.kts` copies `src/main/java` into
generated sources, resolving `//?` directives for the representative Minecraft version.

`modern` used to be one artifact compiled only against 26.2, at Java 25, while claiming to
run all the way down to 1.17.1. A Java-25 class file cannot be loaded by the older JVM a
1.17.1 or 1.20.4 server actually runs, so the claimed range and the runnable range never
matched. Each `java_XX` range now compiles against its own representative version, at the
Java release that version actually requires.

## Commands

```text
gradlew :platform:mod:fabric:legacy:build
gradlew :platform:mod:fabric:modern:java_16:build
gradlew :platform:mod:fabric:modern:java_17:build
gradlew :platform:mod:fabric:modern:java_21:build
gradlew :platform:mod:fabric:modern:java_25:build
gradlew build
```

## Artifacts

| Gradle project | Output | Compiles against | Claims Minecraft | Fabric API | Java |
| --- | --- | --- | --- | --- | --- |
| `legacy` | `PAL-Fabric-Legacy` | 1.16.5 | 1.14.4-1.16.5 | 0.42.0+1.16 | 8 |
| `modern:java_16` | `PAL-Fabric-Java16` | 1.17.1 | 1.17-1.17.1 | 0.46.1+1.17 | 16 |
| `modern:java_17` | `PAL-Fabric-Java17` | 1.20.4 | 1.18-1.20.4 | 0.97.3+1.20.4 | 17 |
| `modern:java_21` | `PAL-Fabric-Java21` | 1.21.11 | 1.20.5-1.21.11 | 0.141.6+1.21.11 | 21 |
| `modern:java_25` | `PAL-Fabric-Java25` | 26.2 | 26.1-26.2 | 0.157.0+26.2 | 25 |

1.14.4 is the floor because it is the first release in this tree with official Mojang
mappings. Minecraft ships without obfuscation from 26.1, so only `modern:java_25` sets
`fabric.loom.disableObfuscation=true` and skips `loom.officialMojangMappings()`; the other
three ranges need official mappings the same way `legacy` does.

## The shared tree in the IDE

`src/main/java` is not a source root of `legacy` or `modern`: every range compiles its own
preprocessed copy under `build/generated`, so the tree itself would belong to no module and
the IDE would show it as plain text.

`modern:java_17` declares `pal.ide.shared=true`, so its **main** source set points at the tree
instead of at its own generated copy. The tree then belongs to that range's module and
resolves against its Minecraft classpath. Only one range can claim it, because a
directory belongs to a single IDE module.

`compileJava` is retargeted at `build/generated`, so the jar is what it always was. Only
`delombok`, `javadoc` and `sourcesJar` read the tree directly, and none of them decides
what ships.

Two blocks still resolve against the wrong version, because their active branch was left on
a newer arm: `PALCommands.source` (the `sendSuccess` supplier overload) and the `>=26.1`
block in `FabricTransport`.
