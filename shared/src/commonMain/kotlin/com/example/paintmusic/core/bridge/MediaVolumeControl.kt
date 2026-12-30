package com.example.paintmusic.core.bridge

/** El dispositivo administra el nivel y presenta su propio control multimedia. */
class MediaVolumeControl(
    private val minimum: Int,
    private val maximum: Int,
    private val readIndex: () -> Int,
    val showPanel: () -> Unit,
) {
    private val steps = maximum - minimum

    init {
        require(steps > 0)
    }

    fun read(): Float = (readIndex().coerceIn(minimum, maximum) - minimum).toFloat() / steps
}
