package dev.nooir.desktop.compose

import java.nio.file.Files
import java.nio.file.Path

/** Exercise the real updater's extraction against the actual packaged candidate. */
fun main(args: Array<String>) {
    require(args.size == 4)
    val archive = Path.of(args[0]).toAbsolutePath()
    val expected = args[1]
    val destination = Path.of(args[2]).toAbsolutePath()
    val oldMarker = Path.of(args[3]).toAbsolutePath()
    val before = Files.readAllBytes(oldMarker)
    check(ComposePortableInstall.prepare(archive, expected, destination) {} == destination)
    check(Files.isRegularFile(destination.resolve("MihonNooir-Compose-Preview.exe")))
    check(Files.isRegularFile(destination.resolve("backend-java/bin/java.exe")))
    check(Files.readAllBytes(oldMarker).contentEquals(before))
    check(runCatching { ComposePortableInstall.prepare(archive, expected, destination) {} }.isFailure)
    check(Files.readAllBytes(oldMarker).contentEquals(before))
    println("PASS: actual packaged archive prepared by production portable updater; old installation marker retained")
}
