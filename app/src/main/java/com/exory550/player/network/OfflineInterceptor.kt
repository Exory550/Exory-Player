package com.exory550.player.network

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/** Exory Player has no internet permission, so every request fails as "offline". */
object OfflineInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response = throw IOException("Offline")
}
