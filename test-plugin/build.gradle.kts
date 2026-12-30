plugins {
    java
}

val paperApiVersion = "1.21-R0.1-SNAPSHOT"

dependencies {
    implementation(rootProject.sourceSets.named("core").get().output)
    implementation(rootProject.sourceSets.main.get().output)
    compileOnly("io.papermc.paper:paper-api:$paperApiVersion")
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
    options.encoding = "UTF-8"
}

tasks.jar {
    archiveBaseName.set("tolmach-test-plugin")
    from(rootProject.sourceSets.named("core").get().output)
    from(rootProject.sourceSets.main.get().output)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}
