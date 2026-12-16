package com.threadmill.connect.run

import org.junit.Assert.assertEquals
import org.junit.Test

class RunVolumeTest {
    private var level = 0
    private var maximum = 15
    private val changes = mutableListOf<Int>()
    private val volume = RunVolume({ level }, { maximum }) {
        level = it
        changes.add(it)
    }

    @Test
    fun roundsUpAndRestoresMuteOnlyOnce() {
        volume.begin(true)
        assertEquals(8, level)
        volume.restore()
        volume.restore()
        assertEquals(listOf(8, 0), changes)
    }

    @Test
    fun leavesDisabledAndLoudEnoughRunsAlone() {
        maximum = 16
        volume.begin(false)
        volume.restore()
        for (start in listOf(8, 12)) {
            level = start
            volume.begin(true)
            volume.restore()
        }
        assertEquals(emptyList<Int>(), changes)
    }

    @Test
    fun remembersTheOriginalLevelForEachRun() {
        for (start in listOf(7, 3)) {
            level = start
            volume.begin(true)
            level = 2
            volume.begin(true)
            volume.restore()
            assertEquals(start, level)
        }
        assertEquals(listOf(8, 7, 8, 3), changes)
    }

    @Test
    fun deniedBoostDoesNotScheduleARestore() {
        var attempts = 0
        val restricted = RunVolume({ 1 }, { 15 }) {
            attempts++
            throw SecurityException()
        }
        restricted.begin(true)
        restricted.restore()
        assertEquals(1, attempts)
    }
}
