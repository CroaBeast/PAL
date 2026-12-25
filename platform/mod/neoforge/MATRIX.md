# NeoForge - artifact matrix

One shared loader tree, a `modern` container split by Java release:

```text
neoforge/
    build.gradle.kts
    src/                       shared sources with //? version directives
    modern/                    noop container, ships nothing itself
        java_21/
        java_25/
```

Each artifact owns only its `gradle.properties`. The central script reads those properties
and `gradle/pal-mod-preprocess.gradle.kts` copies `src/main/java` into generated sources,
resolving `//?` directives for the representative Minecraft version.

`modern` used to be one artifact compiled only against 26.2, at Java 25, while claiming to
run all the way down to 1.20.6. A Java-25 class file cannot be loaded by the older JVM a
1.21.11 server actually runs, so the claimed range and the runnable range never matched.
NeoForge never needed a Java-17 bracket the way Fabric and Forge do: it starts at 1.20.6,
which already requires Java 21.

## Commands

```text
gradlew :platform:mod:neoforge:modern:java_21:build
gradlew :platform:mod:neoforge:modern:java_25:build
gradlew build
```

## Artifacts

| Gradle project | Output | Compiles against | Claims Minecraft | NeoForge | Java |
| --- | --- | --- | --- | --- | --- |
| `modern:java_21` | `PAL-NeoForge-Java21` | 1.21.11 | 1.21-1.21.11 | 21.11.45 | 21 |
| `modern:java_25` | `PAL-NeoForge-Java25` | 26.2 | 26.1-26.2 | 26.2.0.59 | 25 |

NeoForge starts at 1.20.6, but `modern:java_21` claims only from 1.21: NeoForge's own
version tracks the Minecraft minor digit (`20.6.x` for 1.20.6, `21.y.x` for every 1.21.y),
and PAL's `neoforge` dependency floor tracks that major, so a real 1.20.6 server (major 20)
rejects the jar outright (`requires neoforge 21 or above`), confirmed by
`local-network/scripts/boot-test.ps1`. 1.20.6 has no covering artifact. Below 1.20.6 is a
different payload shape and is not covered by either NeoForge artifact. Minecraft ships
without obfuscation from 26.1, so only `modern:java_25` sets
`fabric.loom.disableObfuscation=true` and skips `loom.officialMojangMappings()`;
`modern:java_21` needs official mappings.

## The shared tree in the IDE

`src/main/java` is not a source root of either range: both compile their own preprocessed
copy under `build/generated`, so the tree itself would belong to no module and the IDE would
show it as plain text.

`modern:java_21` declares `pal.ide.shared=true`, so its **main** source set points at the tree
instead of at its own generated copy. The tree then belongs to that range's module and
resolves against its Minecraft classpath. Only one range can claim it, because a
directory belongs to a single IDE module.

`compileJava` is retargeted at `build/generated`, so the jar is what it always was. Only
`delombok`, `javadoc` and `sourcesJar` read the tree directly, and none of them decides
what ships.
