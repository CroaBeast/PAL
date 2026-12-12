import org.gradle.api.file.Directory
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.language.jvm.tasks.ProcessResources
import java.nio.charset.StandardCharsets
import java.nio.file.Files

val palMinecraftVersion = findProperty("minecraft.version") as String?

if (palMinecraftVersion != null) {
    // Walks up from the range's own directory to find the loader root that owns
    // src/main/java. legacy/modern/reference are one level down (parentFile); a range
    // nested inside modern (e.g. modern/java_16) is two levels down, so this can't stop
    // at a single parentFile check.
    val loaderRoot = generateSequence(projectDir) { it.parentFile }
        .take(4)
        .firstOrNull { it.resolve("src/main/java").isDirectory }
        ?: projectDir

    fun versionParts(value: String): List<Int> =
        value.split('.', '-', '_')
            .map { part -> part.takeWhile { it.isDigit() } }
            .filter { it.isNotEmpty() }
            .map { it.toInt() }

    fun compareVersion(left: String, right: String): Int {
        val l = versionParts(left)
        val r = versionParts(right)
        val size = maxOf(l.size, r.size)
        for (index in 0 until size) {
            val a = l.getOrElse(index) { 0 }
            val b = r.getOrElse(index) { 0 }
            if (a != b) return a.compareTo(b)
        }
        return 0
    }

    fun matches(condition: String): Boolean {
        val expression = condition.trim().removeSuffix("{").trim()
        val operators = listOf(">=", "<=", ">", "<", "==", "=")
        val operator = operators.firstOrNull { expression.startsWith(it) } ?: "=="
        val target = expression.removePrefix(operator).trim()
        val compared = compareVersion(palMinecraftVersion, target)

        return when (operator) {
            ">=" -> compared >= 0
            "<=" -> compared <= 0
            ">" -> compared > 0
            "<" -> compared < 0
            "=", "==" -> compared == 0
            else -> false
        }
    }

    fun directive(line: String): String? {
        var trimmed = line.trimStart()
        if (trimmed.startsWith("^")) trimmed = trimmed.substring(1)
        if (trimmed.startsWith("*/")) trimmed = trimmed.substring(2)
        if (trimmed.startsWith("///?")) trimmed = trimmed.substring(1)
        if (!trimmed.startsWith("//?")) return null
        return trimmed.substring(3).trim()
    }

    data class Branch(var parentActive: Boolean, var branchMatched: Boolean, var active: Boolean)

    fun uncomment(line: String): String {
        val indentLength = line.indexOfFirst { !it.isWhitespace() }.let { if (it == -1) line.length else it }
        val indent = line.substring(0, indentLength)
        var body = line.substring(indentLength)

        if (body.startsWith("/*") && !body.startsWith("/**")) body = body.substring(2)
        if (body.startsWith("/^")) body = body.substring(2)
        if (body.startsWith("^")) body = body.substring(1)

        return indent + body
            .replace("*///?", "")
            .replace("^///?", "")
    }

    fun preprocess(text: String): String {
        val branches = ArrayDeque<Branch>()
        val output = mutableListOf<String>()

        fun active(): Boolean = branches.lastOrNull()?.active ?: true

        text.lineSequence().forEach { line ->
            val directive = directive(line)
            if (directive != null) {
                when {
                    directive.startsWith("if ") -> {
                        val parentActive = active()
                        val conditionActive = matches(directive.removePrefix("if "))
                        branches.addLast(Branch(parentActive, conditionActive, parentActive && conditionActive))
                    }
                    directive.startsWith("} else if ") -> {
                        val branch = branches.removeLast()
                        val conditionActive = !branch.branchMatched && matches(directive.removePrefix("} else if "))
                        branches.addLast(Branch(
                            branch.parentActive,
                            branch.branchMatched || conditionActive,
                            branch.parentActive && conditionActive
                        ))
                    }
                    directive.startsWith("} else") -> {
                        val branch = branches.removeLast()
                        branches.addLast(Branch(
                            branch.parentActive,
                            true,
                            branch.parentActive && !branch.branchMatched
                        ))
                    }
                    directive == "}" -> branches.removeLast()
                }
                return@forEach
            }

            if (active()) output.add(uncomment(line))
        }

        return output.joinToString(System.lineSeparator()) + System.lineSeparator()
    }

    val generatedJava = layout.buildDirectory.dir("generated/sources/palPreprocess/main/java")
    val preprocessPalSources = tasks.register("preprocessPalSources") {
        val inputDir = loaderRoot.resolve("src/main/java")
        inputs.dir(inputDir)
        projectDir.resolve("src/main/java")
            .takeIf { it.isDirectory }
            ?.let { inputs.dir(it) }
        inputs.property("minecraft.version", palMinecraftVersion)
        outputs.dir(generatedJava)

        doLast {
            val outputDir = generatedJava.get().asFile
            outputDir.deleteRecursively()
            outputDir.mkdirs()

            listOf(inputDir, projectDir.resolve("src/main/java")).filter { it.isDirectory }.forEach { sourceRoot ->
                Files.walk(sourceRoot.toPath()).use { paths ->
                    paths.filter { Files.isRegularFile(it) && it.toString().endsWith(".java") }.forEach { source ->
                        val relative = sourceRoot.toPath().relativize(source)
                        val target = outputDir.toPath().resolve(relative)
                        Files.createDirectories(target.parent)
                        val processed = preprocess(Files.readString(source, StandardCharsets.UTF_8))
                        Files.writeString(target, processed, StandardCharsets.UTF_8)
                    }
                }
            }
        }
    }

    // A range that declares pal.ide.only produces nothing. It exists because the loader's
    // shared src/main/java is not a source root of any artifact range: each of those
    // compiles its own preprocessed copy, so the IDE has no module to hang the shared tree
    // on and shows it as plain text. This range takes that tree as its own source set,
    // pinned to the Minecraft version the tree's active branches are written against, and
    // disables every output task so a build does exactly the work it did before.
    val ideOnly = (findProperty("pal.ide.only") as String?).toBoolean()

    extensions.configure<SourceSetContainer>("sourceSets") {
        named("main") {
            if (ideOnly)
                java.setSrcDirs(listOf(loaderRoot.resolve("src/main/java")))
            else
                java.srcDir(generatedJava.map(Directory::getAsFile))
        }
    }

    // The loader's src/main/resources is shared by every range under it. Registering it
    // as a resource srcDir makes each range claim the same directory, and since a
    // directory can only belong to one IDE module the tree ends up displayed as some
    // other module's resource root. Feeding processResources directly produces the same
    // jar without any range owning the directory.
    if (loaderRoot != projectDir) {
        tasks.named<ProcessResources>("processResources") {
            from(loaderRoot.resolve("src/main/resources"))
        }
    }

    if (ideOnly) {
        tasks.matching {
            it.name in setOf(
                "compileJava", "processResources", "classes", "delombok", "javadoc",
                "jar", "sourcesJar", "javadocJar", "shadowJar", "remapJar", "remapSourcesJar"
            )
        }.configureEach {
            enabled = false
        }
    } else {
        tasks.named("compileJava") {
            dependsOn(preprocessPalSources)
        }

        tasks.matching { it.name in setOf("sourcesJar", "javadoc", "delombok") }.configureEach {
            dependsOn(preprocessPalSources)
        }
    }
}
