package com.exory550.player.interfaces

import com.exory550.player.model.Album
import com.exory550.player.model.Artist
import com.exory550.player.model.Genre

interface IHomeClickListener {
    fun onAlbumClick(album: Album)

    fun onArtistClick(artist: Artist)

    fun onGenreClick(genre: Genre)
}