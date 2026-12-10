import java.net.URI
import org.apache.tools.ant.filters.ReplaceTokens
import org.gradle.api.GradleException

// Apply the Java plugin to compile and package the mod.
plugins {
    id("java")
}

val modVersion: String by project
val serverVersion: String by project

group = "HyProTechTeam"
version = modVersion

// Keep compilation and the selected toolchain on the server's Java version.
java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
}

// Compile the project's Java implementation from the main source tree.
sourceSets {
    main {
        java.srcDirs("src/main/java")
    }
}

// Resolve published dependencies from Maven Central and the listed mod repositories.
repositories {
    mavenCentral()
    maven { url = uri("https://cursemaven.com") } // Main repo
    maven { url = uri("https://jitpack.io") } // Can be useful to compatibility
}

// Try an explicit override, common installation locations, and finally a local libs directory.
val roamingHytaleJarSuffix = "Users/${System.getProperty("user.name")}/AppData/Roaming/Hytale/install/release/package/game/latest/Server/HytaleServer.jar"
val hytaleJarCandidates = buildList {
    System.getenv("HYTALE_SERVER_JAR")?.takeIf { it.isNotBlank() }?.let(::File)?.let(::add)
    System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
        ?.let { File(it, "Hytale/install/release/package/game/latest/Server/HytaleServer.jar") }
        ?.let(::add)
    add(File(System.getProperty("user.home"), "AppData/Roaming/Hytale/install/release/package/game/latest/Server/HytaleServer.jar"))
    File.listRoots()?.forEach { root -> add(File(root, roamingHytaleJarSuffix)) }
    add(File(rootDir, "libs/HytaleServer.jar"))
}.distinctBy { it.absolutePath }

// Fail during configuration with all searched paths when the server API is unavailable.
val hytalePath = hytaleJarCandidates.firstOrNull(File::exists) ?: run {
    val targetJar = File(rootDir, "libs/HytaleServer.jar")
    targetJar.parentFile.mkdirs()

    val repoBase = "https://hytale.com"
    val metadataXml = URI("$repoBase/maven-metadata.xml").toURL().readText()
    val latestVersion = Regex("<release>([^<]+)</release>").find(metadataXml)?.groupValues?.get(1)
        ?: Regex("<latest>([^<]+)</latest>").find(metadataXml)?.groupValues?.get(1)
        ?: throw GradleException("Не удалось определить последнюю версию Server из $repoBase/maven-metadata.xml")

    val jarUrl = "$repoBase/$latestVersion/Server-$latestVersion.jar"
    println("Локальный HytaleServer.jar не найден. Скачиваю последнюю версию ($latestVersion) в ${targetJar.absolutePath}...")
    URI(jarUrl).toURL().openStream().use { input ->
        targetJar.outputStream().use { output -> input.copyTo(output) }
    }
    targetJar
}

// Server and optional mod APIs are supplied at runtime; JUnit is used by the test source set.
dependencies {
    compileOnly(files(hytalePath))
    compileOnly(fileTree("libs") {
        include("**/TuTBooKs*.jar", "**/TutBooks*.jar")
    })
    compileOnly("curse.maven:hyui-1431415:7548594")
    testImplementation(platform("org.junit:junit-bom:5.10.0"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// Run tests on the JUnit Platform.
tasks.test {
    useJUnitPlatform()
}

// Compile consistently with Java 25 APIs and UTF-8 source encoding.
tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
    options.encoding = "UTF-8"
}

// ============================================================================
// PACKAGING & MODULAR RELEASE CONFIGURATION
// ============================================================================

val manifestTokens = mapOf(
    "version" to modVersion,
    "serverVersion" to serverVersion
)

// Списки путей, которые вырезаются из Core и уходят в отдельные ZIP-архивы
val protoPaths = listOf(
    "Server/Item/Items/Generators/**",
    "Server/Item/Items/Machines/**",
    "Server/Item/Items/Transfers/**",
    "Server/Item/Items/Workbenchs/**",
    "Server/Item/Items/Plants/**",
    "Server/Drops/**",
    "Ore_Gen/**"
)

val recipesPaths = listOf(
    "Server/Item/Recipes/**",
    "Server/MachineUpgrades/**"
)

// Синхронизируем версию в отладочном src/main/resources/manifest.json для запуска из IDE
tasks.processResources {
    filesMatching("manifest.json") {
        filter<ReplaceTokens>("tokens" to manifestTokens)
    }
}

// Вспомогательная функция для подстановки нужного шаблона manifest.json
fun CopySpec.includeManifest(templateName: String) {
    from("utils/manifests/$templateName") {
        rename { "manifest.json" }
        filter<ReplaceTokens>("tokens" to manifestTokens)
    }
}

// 1. Полная сборка (по умолчанию при запуске ./gradlew build или assemble)
tasks.named<Jar>("jar") {
    archiveBaseName.set("HyProTech")
    exclude("manifest.json")
    includeManifest("full.json")
}

// 2. Кодовое ядро + модели, текстуры и базовые предметы
val coreJar = tasks.register<Jar>("coreJar") {
    archiveBaseName.set("HyProTechCore")
    destinationDirectory.set(layout.buildDirectory.dir("release"))
    from(sourceSets.main.get().output) {
        exclude("manifest.json")
        exclude(protoPaths)
        exclude(recipesPaths)
    }
    includeManifest("core.json")
}

// 3. Архив с прототипами и балансом
val protoZip = tasks.register<Zip>("protoZip") {
    archiveBaseName.set("HyProTechProto")
    destinationDirectory.set(layout.buildDirectory.dir("release"))
    from("src/main/resources") {
        include(protoPaths)
    }
    includeManifest("proto.json")
}

// 4. Архив с рецептами и апгрейдами машин
val recipesZip = tasks.register<Zip>("recipesZip") {
    archiveBaseName.set("HyProTechRecipes")
    destinationDirectory.set(layout.buildDirectory.dir("release"))
    from("src/main/resources") {
        include(recipesPaths)
    }
    includeManifest("recipes.json")
}

// Задача для генерации всех 3 релизных файлов в папку build/release/
tasks.register("buildReleaseArtifacts") {
    dependsOn(coreJar, protoZip, recipesZip)
}
