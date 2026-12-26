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

springBoot {
    // `make explain` has a main function of its own.
    mainClass = "dev.docket.service.DocketApplicationKt"
}

tasks.register<JavaExec>("explain") {
    group = "application"
    description = "Explains the duty on one line of goods. Easier to call as make explain."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "dev.docket.service.explain.ExplainKt"
    workingDir = rootDir
    defaultCharacterEncoding = "UTF-8"
}

tasks.test {
    // Some tests read the saved tariff files, or run make and the script, so a change there runs them again.
    systemProperty("docket.root", rootDir.path)
    inputs.files(fileTree(rootDir) { include("tariff/**", "tools/**", "Makefile") })
        .withPathSensitivity(PathSensitivity.RELATIVE)
}
