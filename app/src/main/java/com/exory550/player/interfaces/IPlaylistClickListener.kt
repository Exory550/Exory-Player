package com.exory550.player.interfaces

import android.view.View
import com.exory550.player.db.PlaylistWithSongs

interface IPlaylistClickListener {
    fun onPlaylistClick(playlistWithSongs: PlaylistWithSongs, view: View)
}