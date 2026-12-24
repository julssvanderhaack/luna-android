package io.github.julssvanderhaack.luna.fs

/**
 * How fast an operation goes, from looking at what it has done every so often: a point
 * every quarter of a second for the chart (the last 30 s) and the mean of the last 4 s
 * for the time left, which doesn't jump about like the speed does. Times in milliseconds.
 */
class Rates {
    class Point(val at: Long, val speed: Double)

    private class Sample(val at: Long, val done: Long)

    private val track = ArrayDeque<Point>()
    private val samples = ArrayDeque<Sample>()

    /** Oldest first. */
    val points: List<Point> get() = track

    /** Now, in bytes per second. */
    val speed: Double get() = track.lastOrNull()?.speed ?: 0.0

    val peak: Double get() = track.maxOfOrNull { it.speed } ?: 0.0

    fun sample(now: Long, done: Long) {
        samples.lastOrNull()?.let { last ->
            val dt = now - last.at
            when {
                done < last.done || dt > WINDOW -> {
                    track.clear()
                    samples.clear()
                }
                dt < STEP -> return
                else -> {
                    track.addLast(Point(now, (done - last.done) * 1000.0 / dt))
                    while (now - track.first().at > WINDOW) track.removeFirst()
                }
            }
        }
        samples.addLast(Sample(now, done))
        // by the clock, not by how many: the interval isn't constant
        while (samples.size > 2 && now - samples[1].at >= 4_000) samples.removeFirst()
    }

    private fun mean(): Double? {
        val last = samples.lastOrNull() ?: return null
        val first = samples.first()
        // nothing for two seconds: it's stopped, and any figure would be made up
        val still = samples.asReversed().takeWhile { it.done == last.done }.any { last.at - it.at >= 2_000 }
        if (last.done <= first.done || still) return null
        return (last.done - first.done) * 1000.0 / (last.at - first.at)
    }

    /** Seconds left, 0 when only the end is missing, null if there's no telling yet. */
    fun left(p: Progress): Double? {
        if (p.counting || p.total <= 0) return null
        val left = p.total - p.done
        if (left <= 0) return 0.0
        return left / (mean() ?: return null)
    }

    companion object {
        const val STEP = 250L
        const val WINDOW = 30_000L
    }
}
