package org.openmw.modDownloader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object NexusInfo {
    val hourlylimit by mutableStateOf(500)
    var hourlyremaining by mutableStateOf(0)
    val dailylimit by mutableStateOf(20000)
    var dailyremaining by mutableStateOf(0)
    var isPremium by mutableStateOf(false)

    // Helper properties
    val hourlyPercentage: Float
        get() = if (hourlylimit > 0) hourlyremaining.toFloat() / hourlylimit else 1f

    val dailyPercentage: Float
        get() = if (dailylimit > 0) dailyremaining.toFloat() / dailylimit else 1f

    val isNearLimit: Boolean
        get() = hourlyPercentage < 0.2f || dailyPercentage < 0.2f
}
