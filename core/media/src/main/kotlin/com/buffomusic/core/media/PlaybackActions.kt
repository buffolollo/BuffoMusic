package com.buffomusic.core.media

import android.os.Bundle
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.SessionCommand

/**
 * Custom session commands used by the Android Auto "extras" menu.
 *
 * Media3 converts custom-layout buttons backed by custom [SessionCommand]s into
 * PlaybackStateCompat custom actions, which is what the car renders. The commands must
 * also be exposed to controllers in [LibrarySessionCallback.onConnect].
 */
@UnstableApi
object PlaybackActions {
    const val ACTION_TOGGLE_FAVORITE = "com.buffomusic.action.TOGGLE_FAVORITE"
    const val ACTION_TOGGLE_SHUFFLE = "com.buffomusic.action.TOGGLE_SHUFFLE"

    val TOGGLE_FAVORITE = SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY)
    val TOGGLE_SHUFFLE = SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY)
}
