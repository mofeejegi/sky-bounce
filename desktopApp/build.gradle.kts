import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

dependencies {
    implementation(project(":shared"))

    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutinesSwing)

    implementation(libs.compose.uiToolingPreview)
}

compose.desktop {
    application {
        mainClass = "app.skybounce.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "app.skybounce"
            packageVersion = "1.0.0"
        }
    }
}
// Offscreen visual check: renders the game screen to PNG files in desktopApp/build/snapshots.
tasks.register<JavaExec>("snapshots") {
    group = "verification"
    description = "Renders game screenshots offscreen (no window needed)."
    mainClass.set("app.skybounce.SnapshotsKt")
    classpath = sourceSets["main"].runtimeClasspath
    args(layout.buildDirectory.dir("snapshots").get().asFile.absolutePath)
    if (project.hasProperty("bench")) args("bench") // time the frame work instead of writing images
    if (project.hasProperty("motion")) args("motion") // measure how smoothly her joints move
    if (project.hasProperty("keepermotion")) args("keepermotion") // ... and the Keeper's
    if (project.hasProperty("poster")) args("poster") // the itch.io cover and its extra screenshot, into gameoff/
    if (project.hasProperty("film")) args("film") // the trailer, into gameoff/ (needs ffmpeg)
    if (project.hasProperty("dashfilm")) args("dashfilm") // the film of the Dash, into cloud9/ (needs ffmpeg, node, Chrome and the web build)
    if (project.hasProperty("pace")) args("pace=" + project.property("pace")) // e.g. -Ppace=0.1: a tenth of every scene of a film
    if (project.hasProperty("only")) args("only=" + project.property("only")) // e.g. -Ponly=tutorial,actions
    jvmArgs("-Djava.awt.headless=true")
}
// Everything needed to draw the game without Gradle, in one folder: art/preview.sh runs it (several can at once).
tasks.register("previewKit") {
    group = "verification"
    description = "Puts the built game into desktopApp/build/preview, for art/preview.sh."
    val parts = sourceSets["main"].runtimeClasspath
    val kit = layout.buildDirectory.dir("preview")
    inputs.files(parts)
    outputs.dir(kit)
    doLast {
        val dir = kit.get().asFile.apply { deleteRecursively(); mkdirs() }
        // (numbered, because libraries of different makers can have files of the same name; folders of classes are kept as folders)
        val names = parts.files.filter { it.exists() }.mapIndexed { i, f -> f.copyRecursively(File(dir, "$i-${f.name}")); "$i-${f.name}" }
        File(dir, "classpath").writeText(names.joinToString("\n"))
    }
}
