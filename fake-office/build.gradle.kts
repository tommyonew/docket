import org.springframework.boot.gradle.plugin.SpringBootPlugin

plugins {
    alias(libs.plugins.kotlin.serialization)
}

// Must not depend on docket-domain: the office may not share an error with the service (SPEC.md 2.1).
dependencies {
    implementation(platform(SpringBootPlugin.BOM_COORDINATES))
    implementation(libs.kotlinx.serialization.json)
}

tasks.register<JavaExec>("office") {
    group = "application"
    description = "Runs the fake customs office. Easier to call as make office."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "dev.docket.office.MainKt"
}
