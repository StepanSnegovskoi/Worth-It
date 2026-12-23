package com.metes.worthit.intent

import android.net.Uri

sealed interface AppIntentEvent {
    data class Image(val imageUri: Uri) : AppIntentEvent
    data object Ignored : AppIntentEvent
}
