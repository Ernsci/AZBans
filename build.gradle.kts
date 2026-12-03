plugins {
    java
    id("com.gradleup.shadow") version "9.6.1"
    id("xyz.jpenilla.run-paper") version "3.1.0"
}

group = "me.eren"
version = "1.1.2"

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

configurations.compileClasspath {
    attributes.attribute(org.gradle.api.attributes.java.TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, 25)
}
configurations.testCompileClasspath {
    attributes.attribute(org.gradle.api.attributes.java.TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, 25)
}
configurations.testRuntimeClasspath {
    attributes.attribute(org.gradle.api.attributes.java.TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, 25)
}

dependencies {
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
    options.release.set(21)
}

tasks.processResources {
    val props = mapOf("version" to project.version)
    inputs.properties(props)
    filesMatching("paper-plugin.yml") { expand(props) }
}

tasks.shadowJar {
    archiveClassifier.set("")
    relocate("com.zaxxer.hikari", "me.eren.azbans.libs.hikari")
    relocate("org.xerial", "me.eren.azbans.libs.sqlite")
    relocate("com.mysql", "me.eren.azbans.libs.mysql")
    relocate("com.google.protobuf", "me.eren.azbans.libs.protobuf")
    minimize()
    // Paper provides SLF4J; let Hikari bind to it instead of bundling our own.
    exclude("org/slf4j/**")
    exclude("README.md", "README", "CONTRIBUTING.md", "CONTRIBUTING.mc")
}

tasks.named("jar") { enabled = false }
tasks.named("build") { dependsOn("shadowJar") }

tasks.withType<xyz.jpenilla.runpaper.task.RunServer>().configureEach {
    minecraftVersion("26.3")
}

tasks.test {
    useJUnitPlatform()
}
