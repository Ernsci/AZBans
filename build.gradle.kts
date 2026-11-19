plugins {
    java
    id("com.gradleup.shadow") version "9.6.1"
    id("xyz.jpenilla.run-paper") version "3.1.0"
}

group = "me.eren"
version = "1.1.0"

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

val proguardTools by configurations.creating

val licenseKey: String = (findProperty("licenseKey") as? String) ?: "CHANGE-ME-AT-BUILD"
val licenseGenDir = layout.buildDirectory.dir("generated-licenses/java").get().asFile.absolutePath
sourceSets { getByName("main").java.srcDirs(licenseGenDir) }
val generateLicenseKeys by tasks.registering {
    group = "build"
    inputs.property("licenseKey", licenseKey)
    inputs.property("packageName", "me.eren.advancedbans.license")
    outputs.dir(licenseGenDir)
    doLast {
        val out = File(licenseGenDir, "me/eren/advancedbans/license/LicenseConfig.java")
        out.parentFile.mkdirs()
        out.writeText(
            "package me.eren.advancedbans.license;\n" +
            "public final class LicenseConfig {\n" +
            "  public static final String LICENSE_KEY = \"" + licenseKey.replace("\\", "\\\\").replace("\"", "\\\"") + "\";\n" +
            "  private LicenseConfig() {}\n" +
            "}\n"
        )
    }
}
tasks.named("compileJava") { dependsOn(generateLicenseKeys) }

dependencies {
    proguardTools("com.guardsquare:proguard-base:7.10.0")
    compileOnly("io.papermc.paper:paper-api:26.3.build.244-stable")

    implementation("com.zaxxer:HikariCP:7.1.0")
    runtimeOnly("org.xerial:sqlite-jdbc:3.54.1.0")
    runtimeOnly("com.mysql:mysql-connector-j:26.10.0")

    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(25)
}

tasks.processResources {
    val props = mapOf("version" to project.version)
    inputs.properties(props)
    filesMatching("paper-plugin.yml") { expand(props) }
}

tasks.shadowJar {
    archiveClassifier.set("")
    relocate("com.zaxxer.hikari", "me.eren.advancedbans.libs.hikari")
    relocate("org.xerial", "me.eren.advancedbans.libs.sqlite")
    relocate("com.mysql", "me.eren.advancedbans.libs.mysql")
    relocate("com.google.protobuf", "me.eren.advancedbans.libs.protobuf")
    minimize()
    // Paper provides SLF4J; let Hikari bind to it instead of bundling our own.
    exclude("org/slf4j/**")
}

tasks.named("jar") { enabled = false }
tasks.named("build") { dependsOn("shadowJar") }

// Ships the obfuscated jar to customer/ for sale. Source (src/, build.gradle.kts)
// stays in the repo; customers get only this obfuscated jar + docs.


val obfuscateJar by tasks.registering(JavaExec::class) {
    dependsOn("shadowJar")
    group = "build"
    classpath = proguardTools
    val outDir = layout.buildDirectory.dir("libs-obf").get().asFile.absolutePath
    args("-injars build/libs/AdvancedBans-${project.version}.jar -outjars $outDir/AdvancedBans-${project.version}.jar -libraryjars")
    args(configurations.getByName("compileClasspath").files.map { it.absolutePath }.joinToString(":"))
    args("-libraryjars")
    args(File(System.getProperty("java.home"), "jmods").listFiles { f -> f.name.endsWith(".jmod") }!!.map { it.absolutePath }.joinToString(":"))
    args("-include proguard-rules.pro")
    mainClass.set("proguard.ProGuard")
}

tasks.withType<xyz.jpenilla.runpaper.task.RunServer>().configureEach {
    minecraftVersion("26.3")
}

tasks.test {
    useJUnitPlatform()
}
