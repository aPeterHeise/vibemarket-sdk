plugins { kotlin("jvm") }
repositories { mavenCentral() }
dependencies {
    implementation(project(":"))
    implementation(libs.coroutines)
    implementation(libs.json)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.launcher)
}
tasks.test { useJUnitPlatform() }
kotlin { jvmToolchain(17) }
tasks.register<Jar>("standalone") {
    archiveFileName.set("vibemarket-java-${rootProject.version}.jar")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(sourceSets.main.get().output)
    dependsOn(configurations.runtimeClasspath)
    from({ configurations.runtimeClasspath.get().map { zipTree(it) } })
    exclude("**/module-info.class","META-INF/*.SF","META-INF/*.DSA","META-INF/*.RSA")
}
