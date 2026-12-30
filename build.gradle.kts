plugins {
    `java-library`
    `maven-publish`
}

val paperApiVersion = "1.21-R0.1-SNAPSHOT"
val gsonVersion = "2.11.0"
val junitVersion = "5.11.4"
val mockitoVersion = "5.25.0"

allprojects {
    group = "me.seetch"
    version = "2.0.0"

    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/")
    }
}

java {
    withSourcesJar()
    withJavadocJar()
}

// Strict compile-time separation: core has zero Bukkit/Paper/Adventure dependencies.
val core: SourceSet by sourceSets.creating {
    java.srcDir("src/core/java")
    resources.srcDir("src/core/resources")
}

// Core tests also run without Bukkit/Paper on the classpath.
val coreTest: SourceSet by sourceSets.creating {
    java.srcDir("src/coreTest/java")
    resources.srcDir("src/coreTest/resources")
    compileClasspath += core.output
    runtimeClasspath += output + compileClasspath
}

// Compilable README examples verified by check/CI.
val examples: SourceSet by sourceSets.creating {
    java.srcDir("src/examples/java")
    compileClasspath += core.output + sourceSets.main.get().output
    runtimeClasspath += output + compileClasspath
}

sourceSets.main {
    compileClasspath += core.output
    runtimeClasspath += core.output
}

sourceSets.test {
    compileClasspath += core.output
    runtimeClasspath += core.output
}

configurations {
    named("coreCompileOnly") {
        // Gson is provided at runtime by Paper.
    }
    named("coreTestImplementation") {
        extendsFrom(named("coreImplementation").get())
    }
    named("examplesCompileOnly") {
        extendsFrom(compileOnly.get())
    }
}

dependencies {
    "coreCompileOnly"("com.google.code.gson:gson:$gsonVersion")

    compileOnly("io.papermc.paper:paper-api:$paperApiVersion")

    "coreTestImplementation"("com.google.code.gson:gson:$gsonVersion")
    "coreTestImplementation"(platform("org.junit:junit-bom:$junitVersion"))
    "coreTestImplementation"("org.junit.jupiter:junit-jupiter")
    "coreTestRuntimeOnly"("org.junit.platform:junit-platform-launcher")

    testImplementation("io.papermc.paper:paper-api:$paperApiVersion")
    testImplementation(platform("org.junit:junit-bom:$junitVersion"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.mockito:mockito-core:$mockitoVersion")
    testImplementation("org.mockito:mockito-junit-jupiter:$mockitoVersion")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:deprecation", "-Xlint:unchecked"))
}

val coreTestTask = tasks.register<Test>("coreTest") {
    description = "Runs Bukkit-independent core unit tests."
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    testClassesDirs = coreTest.output.classesDirs
    classpath = coreTest.runtimeClasspath
    useJUnitPlatform()
}

tasks.test {
    useJUnitPlatform()
    // Needed on Java 21+ for Mockito inline mock maker without warnings.
    jvmArgs("-XX:+EnableDynamicAgentLoading")
}

tasks.check {
    dependsOn(coreTestTask)
    dependsOn(tasks.named("compileExamplesJava"))
}

tasks.jar {
    from(core.output)
    archiveBaseName.set("tolmach")
}

tasks.named<Jar>("sourcesJar") {
    from(core.allJava)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    archiveBaseName.set("tolmach")
}

tasks.javadoc {
    source(core.allJava)
    classpath += core.compileClasspath + core.output
    options {
        encoding = "UTF-8"
        (this as StandardJavadocDocletOptions).apply {
            charSet = "UTF-8"
            docEncoding = "UTF-8"
            addStringOption("Xdoclint:none", "-quiet")
            addStringOption("-release", "21")
        }
    }
}

tasks.named<Jar>("javadocJar") {
    archiveBaseName.set("tolmach")
}

publishing {
    publications {
        create<MavenPublication>("mavenJava") {
            groupId = "me.seetch"
            artifactId = "tolmach"
            version = project.version.toString()
            from(components["java"])

            pom {
                name.set("Tolmach")
                description.set("Server-side Minecraft translation library for Paper and Folia plugins")
                url.set("https://github.com/seetch/tolmach")
                licenses {
                    license {
                        name.set("MIT License")
                        url.set("https://opensource.org/licenses/MIT")
                    }
                }
                scm {
                    url.set("https://github.com/seetch/tolmach")
                    connection.set("scm:git:https://github.com/seetch/tolmach.git")
                    developerConnection.set("scm:git:ssh://git@github.com/seetch/tolmach.git")
                }
            }
        }
    }
    repositories {
        maven {
            name = "seetchReleases"
            url = uri("https://repo.seetch.ru/releases")
            credentials {
                username = System.getenv("SEETCH_REPO_USER") ?: System.getenv("MAVEN_USERNAME")
                password = System.getenv("SEETCH_REPO_PASSWORD") ?: System.getenv("MAVEN_PASSWORD")
            }
            authentication {
                create<BasicAuthentication>("basic")
            }
        }
    }
}
