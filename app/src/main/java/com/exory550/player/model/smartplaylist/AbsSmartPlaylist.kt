package com.exory550.player.model.smartplaylist

import androidx.annotation.DrawableRes
import com.exory550.player.R
import com.exory550.player.model.AbsCustomPlaylist

abstract class AbsSmartPlaylist(
    name: String,
    @DrawableRes val iconRes: Int = R.drawable.ic_queue_music
) : AbsCustomPlaylist(
    id = PlaylistIdGenerator(name, iconRes),
    name = name
)