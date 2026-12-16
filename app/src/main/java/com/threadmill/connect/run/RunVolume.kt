package com.threadmill.connect.run

internal class RunVolume(
    private val current: () -> Int,
    private val maximum: () -> Int,
    private val set: (Int) -> Unit,
) {
    private var original: Int? = null

    fun begin(enabled: Boolean) {
        if (!enabled || original != null) return
        try {
            val level = current()
            val minimum = (maximum() + 1) / 2
            if (level < minimum) {
                set(minimum)
                original = level
            }
        } catch (_: SecurityException) {
            // Device policy can prevent volume changes. Keep the workout running.
        }
    }

    fun restore() {
        val level = original ?: return
        original = null
        try {
            set(level)
        } catch (_: SecurityException) {
            // Audio restrictions may have changed during the run.
        }
    }
}
