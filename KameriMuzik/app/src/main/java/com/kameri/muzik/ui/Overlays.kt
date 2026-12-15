package com.kameri.muzik.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.kameri.muzik.data.Track

/** Açık bir çalma listesi ekranının neyi gösterdiği. */
sealed interface ListRef {
    data class User(val id: Long) : ListRef
    data object Recent : ListRef
    data object MostPlayed : ListRef
    data object Favorites : ListRef
    data object Fresh : ListRef
    data object FavLow : ListRef
    data object Forgotten : ListRef
}

/** Alttan açılan paneller ve diyaloglar. */
sealed interface Sheet {
    /** Bir parçanın seçenekleri. [inList] ve [index] liste ekranından açıldıysa dolu. */
    data class TrackActions(val track: Track, val inList: Long? = null, val index: Int = -1) : Sheet
    data class AddToPlaylist(val tracks: List<Track>) : Sheet
    data class NewPlaylist(val initial: List<Track> = emptyList()) : Sheet
    data class Rename(val id: Long) : Sheet
    data class ConfirmDelete(val id: Long) : Sheet
    data object Settings : Sheet
    data object SleepTimer : Sheet
    data object Speed : Sheet
    data object Queue : Sheet
    data object Lyrics : Sheet
    data object Equalizer : Sheet
    data class RadioSearch(val popular: Boolean) : Sheet
    data object RadioUrl : Sheet
    data object PodcastSearch : Sheet
    data object PodcastUrl : Sheet
    data class PodcastDetail(val id: String) : Sheet
    data object Ezan : Sheet
    data object AiList : Sheet
    data object AiKey : Sheet
    data object Health : Sheet
}

@Stable
class Overlays {
    var sheet by mutableStateOf<Sheet?>(null)
        private set
    var openList by mutableStateOf<ListRef?>(null)

    fun show(value: Sheet) {
        sheet = value
    }

    fun close() {
        sheet = null
    }
}

val LocalOverlays = staticCompositionLocalOf { Overlays() }
