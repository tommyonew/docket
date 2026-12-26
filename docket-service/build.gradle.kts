import org.springframework.boot.gradle.plugin.SpringBootPlugin

plugins {
    // Trap T9: Kotlin classes are final. This plugin opens the ones that Spring must extend.
    alias(libs.plugins.kotlin.spring)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.spring.boot)
}

dependencies {
    implementation(platform(SpringBootPlugin.BOM_COORDINATES))
    implementation(libs.spring.boot.starter)
    implementation(libs.kotlinx.serialization.json)
    implementation(project(":docket-domain"))
}

tasks.test {
    // The golden tests read the saved tariff files, so a new recording runs them again.
    systemProperty("docket.root", rootDir.path)
    inputs.dir(rootDir.resolve("tariff")).withPathSensitivity(PathSensitivity.RELATIVE)
}
