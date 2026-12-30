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
    implementation(libs.spring.boot.starter.jdbc)
    implementation(libs.spring.boot.starter.flyway)
    // It brings the reflection service too, so that grpcurl knows the messages without the .proto file.
    implementation(libs.spring.boot.starter.grpc.server)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(project(":docket-api"))
    implementation(project(":docket-domain"))
    runtimeOnly(libs.flyway.postgresql)
    runtimeOnly(libs.postgresql)

    testImplementation(libs.grpc.inprocess)
    testImplementation(libs.postgresql)
    testImplementation(libs.protobuf.java.util)
    testImplementation(libs.testcontainers.postgresql)
    // The tests file with the fake office over the network. Main code never sees it.
    testImplementation(project(":fake-office"))
}

springBoot {
    // `make explain` has a main function of its own.
    mainClass = "dev.docket.service.DocketApplicationKt"
}

// The folder with the tariff files is written from here in the settings.
tasks.bootRun { workingDir = rootDir }

tasks.register<JavaExec>("explain") {
    group = "application"
    description = "Explains the duty on one line of goods. Easier to call as make explain."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "dev.docket.service.explain.ExplainKt"
    workingDir = rootDir
    defaultCharacterEncoding = "UTF-8"
}

// One story from the invoice to the release. It is made of the parts of the tests: their database and their office.
tasks.register<JavaExec>("demo") {
    group = "application"
    description = "Files one declaration, and the office loses its answer. Easier to call as make demo."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "dev.docket.service.demo.DemoKt"
    systemProperty("docket.root", rootDir.path)
    defaultCharacterEncoding = "UTF-8"
}

// The tests with a real PostgreSQL. They need Docker, so `make verify` runs them and `make test` does not.
tasks.register<Test>("integrationTest") {
    group = "verification"
    description = "Runs the tests *IT against a PostgreSQL in Docker."
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    filter { includeTestsMatching("*IT") }
    systemProperty("docket.root", rootDir.path)
    // Gradle cannot see the database, so it must not take an earlier green run for an answer.
    outputs.upToDateWhen { false }
    shouldRunAfter(tasks.test)
}

// Long runs with all faults of the office, and an audit after each. `make proof` runs them, and no gate does.
tasks.register<Test>("proof") {
    group = "verification"
    description = "Files invented declarations through all faults. Easier to call as make proof."
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    filter { includeTestsMatching("*Proof") }
    systemProperty("docket.root", rootDir.path)
    listOf("seeds", "commit").forEach { name ->
        providers.gradleProperty("proof.$name").orNull?.let { systemProperty("docket.proof.$name", it) }
    }
    outputs.upToDateWhen { false }
}

tasks.test {
    filter {
        excludeTestsMatching("*IT")
        excludeTestsMatching("*Proof")
    }
    // Some tests read the saved tariff files, or run make and the script, so a change there runs them again.
    systemProperty("docket.root", rootDir.path)
    inputs.files(fileTree(rootDir) { include("tariff/**", "tools/**", "Makefile") })
        .withPathSensitivity(PathSensitivity.RELATIVE)
}
