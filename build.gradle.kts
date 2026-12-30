import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.springframework.boot.gradle.plugin.SpringBootPlugin

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.spring) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kover) apply false
    alias(libs.plugins.spring.boot) apply false
    alias(libs.plugins.protobuf) apply false
}

subprojects {
    apply(plugin = "org.jetbrains.kotlin.jvm")

    extensions.configure<KotlinJvmProjectExtension> {
        jvmToolchain(17)
        compilerOptions {
            allWarningsAsErrors = true
            // Trap T1: without it, a data class with an internal constructor still has a public copy.
            freeCompilerArgs.add("-Xconsistent-data-class-copy-visibility")
        }
    }

    dependencies {
        "testImplementation"(platform(SpringBootPlugin.BOM_COORDINATES))
        "testImplementation"(rootProject.libs.junit.jupiter)
        "testImplementation"(rootProject.libs.kotest.assertions)
        "testRuntimeOnly"(rootProject.libs.junit.launcher)
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        maxHeapSize = "512m"
        // A test that never ends would keep the whole run, and everybody who waits for it. So it fails after a minute.
        systemProperty("junit.jupiter.execution.timeout.testable.method.default", "60 s")
    }
}

// The variant with everything in one jar, so ktlint keeps its own Kotlin compiler.
val ktlint by configurations.creating {
    attributes {
        attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.SHADOWED))
    }
}

dependencies {
    ktlint(libs.ktlint.cli)
}

tasks.register<JavaExec>("ktlintCheck") {
    group = "verification"
    description = "Checks that the Kotlin files have the official format."
    classpath = ktlint
    mainClass = "com.pinterest.ktlint.Main"
    maxHeapSize = "512m"
    jvmArgs("--add-opens=java.base/java.lang=ALL-UNNAMED")
    args("*.kts", "*/*.kts", "*/src/**/*.kt")
}
