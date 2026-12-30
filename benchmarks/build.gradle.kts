import java.net.URI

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

val benchmarkLangFile = layout.buildDirectory.file("data/ru_ru.json")

val downloadBenchmarkData = tasks.register("downloadBenchmarkData") {
    outputs.file(benchmarkLangFile)
    doLast {
        val target = benchmarkLangFile.get().asFile
        if (target.exists() && target.length() > 10_000) {
            return@doLast
        }
        target.parentFile.mkdirs()
        // Official Mojang ru_ru.json asset for Minecraft 26.4.1.
        val url = URI("https://resources.download.minecraft.net/2f/2f31afb6a2e086f7bda8b21abf7cb7b0786a90e8").toURL()
        url.openStream().use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
    }
}

val jmhResultFile = layout.buildDirectory.file("reports/jmh/results.json")

tasks.register<JavaExec>("jmh") {
    group = "benchmark"
    description = "Runs JMH benchmarks comparing v1 baseline and Tolmach 2.0.0."
    dependsOn(downloadBenchmarkData)
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("org.openjdk.jmh.Main")
    systemProperty("tolmach.bench.langFile", benchmarkLangFile.get().asFile.absolutePath)
    doFirst {
        jmhResultFile.get().asFile.parentFile.mkdirs()
    }
    args(
        "-rf", "json",
        "-rff", jmhResultFile.get().asFile.absolutePath,
        "-prof", "gc"
    )
}

tasks.register<JavaExec>("memoryReport") {
    group = "benchmark"
    description = "Measures retained heap footprint per loaded language file."
    dependsOn(downloadBenchmarkData)
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("me.seetch.tolmach.bench.MemoryFootprintReport")
    jvmArgs("-Xms256m", "-Xmx512m")
    args(benchmarkLangFile.get().asFile.absolutePath)
}
