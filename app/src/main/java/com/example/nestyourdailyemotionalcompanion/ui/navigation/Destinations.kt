package com.example.nestyourdailyemotionalcompanion.ui.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
sealed interface Destination : NavKey {
    @Serializable
    data object Dashboard : Destination
    
    @Serializable
    data object Survey : Destination

    @Serializable
    data object AICompanion : Destination

    @Serializable
    data object TextCompanion : Destination

    @Serializable
    data object BrainDump : Destination

    @Serializable
    data object Today : Destination

    @Serializable
    data object Tasks : Destination

    @Serializable
    data object Events : Destination

    @Serializable
    data object Memories : Destination

    @Serializable
    data object Conversations : Destination

    @Serializable
    data object Insights : Destination

    @Serializable
    data object Profile : Destination

    @Serializable
    data object Login : Destination

    @Serializable
    data object Register : Destination
}
