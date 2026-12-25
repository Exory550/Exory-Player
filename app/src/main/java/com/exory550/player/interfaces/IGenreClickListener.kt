package com.exory550.player.interfaces

import android.view.View
import com.exory550.player.model.Genre

interface IGenreClickListener {
    fun onClickGenre(genre: Genre, view: View)
}