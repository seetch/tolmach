plugins {
    java
}

val jmhVersion = "1.37"
val gsonVersion = "2.11.0"

dependencies {
    implementation(rootProject.sourceSets.named("core").get().output)
    implementation("com.google.code.gson:gson:$gsonVersion")
    implementation("org.openjdk.jmh:jmh-core:$jmhVersion")
    annotationProcessor("org.openjdk.jmh:jmh-generator-annprocess:$jmhVersion")
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
    options.encoding = "UTF-8"
}

tasks.register<JavaExec>("jmh") {
    group = "benchmark"
    description = "Runs JMH benchmarks comparing mlang 1.1.0 baseline and Tolmach 2.0.0."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("org.openjdk.jmh.Main")
    args(
        "-rf", "json",
        "-rff", layout.buildDirectory.file("reports/jmh/results.json").get().asFile.absolutePath,
        "-prof", "gc"
    )
}
