import org.springframework.boot.gradle.plugin.SpringBootPlugin

plugins {
    // Trap T9: Kotlin classes are final. This plugin opens the ones that Spring must extend.
    alias(libs.plugins.kotlin.spring)
    alias(libs.plugins.spring.boot)
}

dependencies {
    implementation(platform(SpringBootPlugin.BOM_COORDINATES))
    implementation(libs.spring.boot.starter)
}
