import kotlinx.kover.gradle.plugin.dsl.CoverageUnit

plugins {
    alias(libs.plugins.kover)
}

kotlin {
    // Every declaration says whether other modules may use it.
    explicitApi()
}

// Main code gets no library, so it cannot use Spring, SQL or coroutines (SPEC.md 2.1).
dependencies {
    testImplementation(libs.kotest.property)
    testImplementation(libs.kotlin.compiler)
}

tasks.test {
    // The structure tests read the source of every module, so a change in any of them runs the tests again.
    systemProperty("docket.root", rootDir.path)
    inputs.files(fileTree(rootDir) { include("*/src/**/*.kt", "*/src/**/*.java", "*/src/**/*.sql") })
        .withPathSensitivity(PathSensitivity.RELATIVE)
}

kover {
    reports {
        verify {
            rule("docket-domain is covered") {
                minBound(90, CoverageUnit.LINE)
                minBound(90, CoverageUnit.BRANCH)
            }
        }
    }
}
