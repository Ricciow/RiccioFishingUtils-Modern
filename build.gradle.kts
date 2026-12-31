import net.fabricmc.loom.api.LoomGradleExtensionAPI
import org.apache.tools.ant.types.Commandline
import org.apache.tools.ant.util.DOMElementWriter

plugins {
    id("net.fabricmc.fabric-loom")
    kotlin("jvm")
    id("com.google.devtools.ksp")
    id("dev.detekt") version "2.0.0-alpha.6"
    id("com.modrinth.minotaur") version "2.10.0"
}

stonecutter {
    properties.tags(current.version)
}

fun getProp(name: String): String {
    if (project.hasProperty(name)) return project.property(name).toString()

    val redirect = project.findProperty("stonecutter.redirect")?.toString()
    if (redirect != null) {
        val redirectedName = "$redirect.$name"
        if (project.hasProperty(redirectedName)) {
            return project.property(redirectedName).toString()
        }
    }
    return project.property(name).toString()
}

version = "${getProp("mod.version")}+${stonecutter.current.version}"
base.archivesName = getProp("mod.id")

if (project.name != rootProject.name && project.name != "processor" && project.findProperty("stonecutter.redirect") == null) {
    modrinth {
        token.set(System.getenv("MODRINTH_TOKEN"))
        projectId.set(System.getenv("MODRINTH_PROJECT_ID"))
        versionNumber.set(project.version.toString())
        versionType.set("release")

        uploadFile.set(tasks.named("jar"))

        gameVersions.add(stonecutter.current.version)
        rootProject.subprojects.forEach {
            if (it.findProperty("stonecutter.redirect")?.toString() == stonecutter.current.version) {
                gameVersions.add(it.name)
            }
        }
        loaders.add("fabric")

        changelog.set(System.getenv("CHANGELOG_BODY"))

        dependencies {
            required.version("fabric-api", getProp("modrinth.fapi_version"))
            required.version("fabric-language-kotlin", getProp("modrinth.kotlin_version"))
            required.version("hypixel-mod-api", getProp("modrinth.hypixel_version"))
        }

        syncBodyFrom.set(rootProject.file("README.md").readText())
    }
}

val requiredJava = when {
    stonecutter.eval(stonecutter.current.version, ">=26.2") -> JavaVersion.VERSION_25
    else -> JavaVersion.VERSION_25
}

val awVersion = when {
    stonecutter.eval(stonecutter.current.version, ">=26.2") -> "26.2"
    else -> stonecutter.current.version
}
val awFileName = "rfu-$awVersion.accesswidener"

repositories {
    /**
     * Restricts dependency search of the given [groups] to the [maven URL][url],
     * improving the setup speed.
     */
    fun strictMaven(url: String, alias: String, vararg groups: String) = exclusiveContent {
        forRepository { maven(url) { name = alias } }
        filter { groups.forEach(::includeGroup) }
    }
    strictMaven("https://www.cursemaven.com", "CurseForge", "curse.maven")
    strictMaven("https://api.modrinth.com/maven", "Modrinth", "maven.modrinth")

    maven("https://pkgs.dev.azure.com/djtheredstoner/DevAuth/_packaging/public/maven/v1") {
        name = "DevAuth"
    }

    maven(url = "https://repo.essential.gg/repository/maven-public") {
        name = "Elementa"
    }

    maven(url = "https://maven.teamresourceful.com/repository/maven-public/") {
        name = "Resourceful Config"
    }

    maven(url = "https://repo.hypixel.net/repository/Hypixel/") {
        name = "Hypixel Api"
    }
}

dependencies {
    minecraft("com.mojang:minecraft:${stonecutter.current.version}")

    implementation("net.fabricmc:fabric-loader:${getProp("deps.fabric_loader")}")
    implementation("net.fabricmc:fabric-language-kotlin:${getProp("fabric_language_kotlin")}")
    implementation("net.fabricmc.fabric-api:fabric-api:${getProp("deps.fabric_api")}")

    val resConfig = "com.teamresourceful.resourcefulconfig:resourcefulconfig-fabric-${getProp("resourceful_mc_version")}:${getProp("resourceful_version")}"
    implementation(resConfig)
    include(resConfig)

    val resConfigKt = "com.teamresourceful.resourcefulconfigkt:resourcefulconfigkt-${getProp("resourcefulkt_mc_version")}-rc-1:${getProp("resourcefulkt_version")}-beta.1"
    implementation(resConfigKt)
    include(resConfigKt)

    val univCraft = "gg.essential:universalcraft-${getProp("universalcraft_mc_version")}-fabric:${getProp("universalcraft_version")}"
    implementation(univCraft)
    include(univCraft)

    val elementa = "gg.essential:elementa:${getProp("elementa_version")}"
    implementation(elementa)
    include(elementa)

    implementation("net.hypixel:mod-api:${getProp("hypixel_mod_api_version")}")

    runtimeOnly("me.djtheredstoner:DevAuth-fabric:${getProp("devauth_version")}")

    ksp(project(":processor"))
}

val hotSwap = providers.gradleProperty("rfu.hotswap").getOrElse("true").toBoolean()

configure<LoomGradleExtensionAPI> {
    fabricModJsonPath = rootProject.file("src/main/resources/fabric.mod.json")
    accessWidenerPath = rootProject.file("src/main/resources/$awFileName")

    decompilerOptions.named("vineflower") {
        options.put("mark-corresponding-synthetics", "1")
    }

    val modsFolder = project.findProperty("stonecutter.redirect")?.toString() ?: stonecutter.current.version
    runConfigs.all {
        generateRunConfig.set(name == "client" && !hotSwap)
        preferGradleTask.set(true)
        ideConfigFolder.set("Minecraft")

        jvmArguments.addAll(
            "-Dmixin.debug.export=true",
            "-Dfabric.addMods=mods/$modsFolder",
            "-Ddevauth.enabled=true",
            "-Ddevauth.account=main",
            "-Delementa.dev=true"
        )

        runDirectory.set(rootProject.layout.projectDirectory.dir("run"))
    }
    rootProject.file("run/mods/$modsFolder").mkdirs()
}

java {
    withSourcesJar()
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(requiredJava.majorVersion.toInt()))
    }
}

if (hotSwap) {
    val compileAgent = tasks.register<JavaCompile>("compileHotSwapAgent") {
        group = "development"
        description = "Compiles the RFU HotSwap agent"
        source(rootProject.file("gradle/hotswap"))
        classpath = files()
        destinationDirectory.set(layout.buildDirectory.dir("hotswap/classes"))
    }
    val agent = tasks.register<Jar>("hotSwapAgent") {
        group = "development"
        description = "Packages the RFU HotSwap agent into a JAR for runClient"
        from(compileAgent.flatMap { it.destinationDirectory })
        destinationDirectory.set(layout.buildDirectory.dir("hotswap"))
        archiveFileName.set("rfu-hotswap.jar")
        manifest.attributes("Premain-Class" to "dev.rfu.HotSwapAgent", "Can-Redefine-Classes" to "true")
    }
    val agentArg = "-javaagent:${agent.get().archiveFile.get().asFile}"
    val client = tasks.named<JavaExec>("runClient") {
        dependsOn(agent)
        javaLauncher.set(javaToolchains.launcherFor {
            languageVersion.set(JavaLanguageVersion.of(requiredJava.majorVersion.toInt()))
            vendor.set(JvmVendorSpec.matching("JetBrains"))
        })
    }
    val classesDirs = sourceSets.main.get().output.classesDirs.files
        .joinToString(File.pathSeparator) { it.absolutePath }
    loom.runConfigs.named("client") {
        jvmArguments.add("-XX:+AllowEnhancedClassRedefinition")
        jvmArguments.add(agentArg)
        jvmArguments.add("-Drfu.hotswap.classes=$classesDirs")
        mixinAgent.set(providers.gradleProperty("rfu.hotswap.mixins").getOrElse("true").toBoolean())
    }

    // IDEA delegates Application profiles back to Gradle. A JAR profile keeps the JVM
    // options visible to its debugger while Gradle still compiles the selected version.
    val launcher = tasks.register<Jar>("hotSwapLauncher") {
        group = "development"
        description = "Creates the IntelliJ launcher for the Minecraft client"
        destinationDirectory.set(layout.buildDirectory.dir("hotswap"))
        archiveFileName.set("rfu-client.jar")
        val paths = client.map { run ->
            run.classpath.files.joinToString(" ") { file ->
                val uri = file.toURI().toASCIIString()
                if (file.extension == "jar" || uri.endsWith('/')) uri else "$uri/"
            }
        }
        manifest.attributes("Main-Class" to client.flatMap { it.mainClass }, "Class-Path" to paths)
    }
    val versionPath = project.path
    val root = rootProject.projectDir
    tasks.matching { it.name == "ideaSyncTask" }.configureEach {
        enabled = true
        dependsOn(agent, launcher, "configureClientLaunch")
        doLast {
            val run = client.get()
            val jbr = run.javaLauncher.get().metadata.installationPath.asFile
            val jar = launcher.get().archiveFile.get().asFile
            val args = run.jvmArgumentProviders.flatMap { it.asArguments() }
                .filterNot { it.startsWith("@") }
                .map { if (it == agentArg) "$it=idea" else it }
            val xml = DOMElementWriter()
            val name = "Minecraft Client ($versionPath)"
            val fileName = name.replace(Regex("[^a-zA-Z0-9_]"), "_") + versionPath.replace(':', '_')
            val output = root.resolve(".idea/runConfigurations/$fileName.xml")
            output.parentFile.mkdirs()
            output.writeText("""
                <component name="ProjectRunConfigurationManager">
                  <configuration default="false" name="$name" type="JarApplication" folderName="Minecraft">
                    <option name="JAR_PATH" value="${xml.encode(jar.invariantSeparatorsPath)}" />
                    <option name="ALTERNATIVE_JRE_PATH_ENABLED" value="true" />
                    <option name="ALTERNATIVE_JRE_PATH" value="${xml.encode(jbr.invariantSeparatorsPath)}" />
                    <option name="VM_PARAMETERS" value="${xml.encode(Commandline.toString(args.toTypedArray()))}" />
                    <option name="WORKING_DIRECTORY" value="${'$'}PROJECT_DIR${'$'}/run" />
                    <method v="2">
                      <option name="Gradle.BeforeRunTask" enabled="true" tasks="$versionPath:classes $versionPath:hotSwapAgent $versionPath:hotSwapLauncher $versionPath:configureClientLaunch" externalProjectPath="${'$'}PROJECT_DIR${'$'}" />
                    </method>
                  </configuration>
                </component>
            """.trimIndent())
        }
    }
}

kotlin {
    jvmToolchain(requiredJava.majorVersion.toInt())

    sourceSets {
        main {
            kotlin.srcDir("build/generated/ksp/main/kotlin")
        }
    }
}

tasks {
    processResources {
        duplicatesStrategy = DuplicatesStrategy.INCLUDE
        inputs.property("id", getProp("mod.id"))
        inputs.property("name", getProp("mod.name"))
        inputs.property("version", project.version)
        inputs.property("minecraft", getProp("mod.mc_dep"))
        inputs.property("fabric_language_kotlin", getProp("fabric_language_kotlin"))
        inputs.property("hypixel_mod_api", getProp("hypixel_mod_api_version"))
        inputs.property("aw_file", awFileName)

        val props = mapOf(
            "id" to getProp("mod.id"),
            "name" to getProp("mod.name"),
            "version" to project.version,
            "minecraft" to getProp("mod.mc_dep"),
            "fabric_language_kotlin" to getProp("fabric_language_kotlin"),
            "hypixel_mod_api" to getProp("hypixel_mod_api_version"),
            "aw_file" to awFileName
        )

        filesMatching("fabric.mod.json") { expand(props) }

        val mixinJava = "JAVA_${requiredJava.majorVersion}"
        filesMatching("*.mixins.json") { expand("java" to mixinJava) }

        from(rootProject.file("CHANGELOG.md")) {
            rename { "changelog.md" }
        }

        from(rootProject.file("src/main/resources/$awFileName")) {
            rename { "rfu.accesswidener" }
        }
    }

    clean {
        delete(rootProject.layout.buildDirectory.file("libs/${base.archivesName.get()}-${version}.jar"))
    }

    val isPrimary = project.name != rootProject.name && project.name != "processor" && project.findProperty("stonecutter.redirect") == null

    named("jar", Jar::class) {
        if (isPrimary) destinationDirectory.set(rootProject.layout.buildDirectory.dir("libs"))
    }
}
