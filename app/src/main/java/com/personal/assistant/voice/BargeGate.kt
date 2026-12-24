package com.personal.assistant.voice

/** Opens after [needed] loud frames in a row. */
class BargeGate(private val level: Double = 2500.0, private val needed: Int = 3) {
    private var loud = 0
    fun feed(rms: Double): Boolean {
        loud = if (rms > level) loud + 1 else 0
        return loud >= needed
    }
}
