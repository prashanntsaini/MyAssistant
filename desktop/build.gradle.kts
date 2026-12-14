plugins {
    kotlin("jvm") version "2.0.21"
    application
}

// The Mind, Life and Special logic is shared with the Android app: these files are copied from there at build time.
val syncShared by tasks.registering(Copy::class) {
    val src = "../app/src/main/java/com/myassistant"
    from("$src/device") { include("LifeStore.kt", "SpecialStore.kt") }
    from("$src/data") { include("Lang.kt", "Spelling.kt") }
    into(layout.buildDirectory.dir("shared"))
}

kotlin {
    sourceSets {
        named("main") { kotlin.srcDir(layout.buildDirectory.dir("shared")) }
    }
}
tasks.named("compileKotlin") { dependsOn(syncShared) }

application {
    mainClass.set("mevora.MainKt")
    applicationName = "Mevora"
}
