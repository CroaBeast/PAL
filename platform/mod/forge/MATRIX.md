# Forge - artifact matrix

One shared loader tree, `legacy` plus a `modern` container split by Java release:

```text
forge/
    build.gradle.kts
    src/                       shared sources with //? version directives
    legacy/                    noop container, ships nothing itself
        java_8/
        java_16/
        java_17/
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
Java release that version actually requires. Forge keeps one shipped Java 17 artifact in
`legacy` and one in `modern`; the single-version Forge 39.x and 48.x artifacts are not
included.

## Commands

```text
gradlew :platform:mod:forge:legacy:java_17:build
gradlew :platform:mod:forge:legacy:java_8:build
gradlew :platform:mod:forge:legacy:java_16:build
gradlew :platform:mod:forge:modern:java_17:build
gradlew :platform:mod:forge:modern:java_21:build
gradlew :platform:mod:forge:modern:java_25:build
gradlew build
```

## Artifacts

| Gradle project | Output | Compiles against | Claims Minecraft | Forge | Java |
| --- | --- | --- | --- | --- | --- |
| `legacy:java_8` | `PAL-Forge-Legacy-Java8` | 1.16.5 | 1.8.9-1.16.5 | 36.2.42 | 8 |
| `legacy:java_16` | `PAL-Forge-Legacy-Java16` | 1.17.1 | 1.17.1 | 37.1.1 | 16 |
| `legacy:java_17` | `PAL-Forge-Legacy` | 1.18.2 | 1.18.2-1.20.1 | 40.3.11 | 17 |
| `modern:java_17` | `PAL-Forge-Java17` | 1.20.4 | 1.20.4 | 49.2.0 | 17 |
| `modern:java_21` | `PAL-Forge-Java21` | 1.21.11 | 1.20.5-1.21.11 | 61.2.0 | 21 |
| `modern:java_25` | `PAL-Forge-Java25` | 26.2 | 26.1-26.2 | 65.1.1 | 25 |

Forge 1.8.9 through 1.17.1 are declared as legacy range projects grouped by Java release,
so the matrix has a stable place for each older port without creating one module per
single Minecraft version. Forge 1.18.1 tops out at Forge 39.x and Forge 1.20.2 tops out
at Forge 48.x; both remain without shipped artifacts because they would otherwise need
single-version Java 17 modules.
Forge 1.20.3 exists upstream, but the current toolchain cannot resolve its published
development dependency `net.minecraftforge:bootstrap-dev:2.0.0`, so it also remains without
a build-validated artifact here.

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

No unresolved source-version branches are known in the Forge tree.
