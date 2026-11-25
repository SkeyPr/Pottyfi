package com.pottyfi.desktop.playback

/**
 * Proves JavaFX can actually decode what Navidrome serves, before any UI is built on
 * the assumption that it can.
 *
 * Run: gradlew :desktop:playbackSmoke -Purl="<a Subsonic stream url>"
 *
 * Checks the things that would sink the whole approach: that the toolkit starts
 * headlessly, that an HTTP source works, that duration is reported, and that the
 * position actually advances - a player that reports "playing" while frozen at 0:00 is
 * the failure mode worth catching.
 */
fun main(args: Array<String>) {
    val url = args.firstOrNull()
    if (url.isNullOrBlank()) {
        println("  no url given")
        return
    }
    println("  url: ${url.substringBefore("?")}...")

    val playback = Playback()
    var finished = false
    playback.onFinished = { finished = true }
    playback.play(url)

    val deadline = System.currentTimeMillis() + 20_000
    var sawPlaying = false
    var maxPosition = 0L

    while (System.currentTimeMillis() < deadline) {
        Thread.sleep(500)
        val s = playback.state.value
        if (s.error != null) {
            println("  ERROR: ${s.error}")
            break
        }
        if (s.isPlaying) sawPlaying = true
        if (s.positionMs > maxPosition) maxPosition = s.positionMs
        if (maxPosition > 4_000) break          // four seconds of real audio is proof
    }

    val s = playback.state.value
    println("  duration : ${s.durationMs} ms")
    println("  position : $maxPosition ms")
    println("  playing  : $sawPlaying")
    println("  finished : $finished")
    println("  error    : ${s.error ?: "none"}")

    val ok = s.error == null && sawPlaying && maxPosition > 1_000 && s.durationMs > 0
    println(if (ok) "\n  PASS - JavaFX decoded and played it" else "\n  FAIL")

    playback.stop()
    // JavaFX keeps non-daemon threads alive; without this the process hangs.
    javafx.application.Platform.exit()
    kotlin.system.exitProcess(if (ok) 0 else 1)
}
