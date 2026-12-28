package com.exory550.player.extensions

import androidx.core.view.WindowInsetsCompat
import com.exory550.player.util.PreferenceUtil
import com.exory550.player.util.RetroUtil

fun WindowInsetsCompat?.getBottomInsets(): Int {
    return if (PreferenceUtil.isFullScreenMode) {
        return 0
    } else {
        this?.getInsets(WindowInsetsCompat.Type.systemBars())?.bottom ?: RetroUtil.navigationBarHeight
    }
}
