plugins { kotlin("jvm") version "2.2.20" }
repositories { mavenCentral() }
version = "0.4.0"
group = "de.pheise"
dependencies {
    compileOnly("org.json:json:20250517")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    testImplementation("org.json:json:20250517")
    testImplementation(kotlin("test"))
}
kotlin { jvmToolchain(17) }
