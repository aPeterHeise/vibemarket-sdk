plugins { alias(libs.plugins.kotlin.jvm) }
repositories { mavenCentral() }
version = "0.4.1"
group = "de.pheise"
dependencies {
    compileOnly(libs.json)
    implementation(libs.coroutines)
    implementation(libs.annotations)
    testImplementation(libs.json)
    testImplementation(platform(libs.junit.bom))
    testImplementation(kotlin("test"))
    testRuntimeOnly(libs.junit.launcher)
}
tasks.test { useJUnitPlatform() }
kotlin {
    jvmToolchain(17)
    // Keep the library metadata readable by existing Kotlin 2.2 consumers.
    compilerOptions.languageVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_2)
}
