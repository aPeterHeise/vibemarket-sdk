plugins { kotlin("jvm") }
repositories { mavenCentral() }
dependencies {
    implementation(project(":"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    implementation("org.json:json:20250517")
    testImplementation("junit:junit:4.13.2")
}
kotlin { jvmToolchain(17) }
tasks.register<Jar>("standalone") {
    archiveFileName.set("vibemarket-java-0.1.0.jar")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(sourceSets.main.get().output)
    dependsOn(configurations.runtimeClasspath)
    from({ configurations.runtimeClasspath.get().map { zipTree(it) } })
    exclude("**/module-info.class","META-INF/*.SF","META-INF/*.DSA","META-INF/*.RSA")
}
