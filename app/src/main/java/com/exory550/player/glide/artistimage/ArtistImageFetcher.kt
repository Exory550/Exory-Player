package com.exory550.player.glide.artistimage

import android.content.Context
import com.exory550.player.glide.audiocover.openLocalCover
import com.exory550.player.network.DeezerService
import com.bumptech.glide.Priority
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.data.DataFetcher
import okhttp3.OkHttpClient
import java.io.InputStream


/** Exory Player is offline: an artist is shown with the cover of one of their albums. */
class ArtistImageFetcher(
    private val context: Context,
    private val deezerService: DeezerService,
    val model: ArtistImage,
    private val okhttp: OkHttpClient
) : DataFetcher<InputStream> {

    private var stream: InputStream? = null
    private var isCancelled = false

    override fun getDataClass(): Class<InputStream> {
        return InputStream::class.java
    }

    override fun getDataSource(): DataSource {
        return DataSource.LOCAL
    }

    override fun loadData(priority: Priority, callback: DataFetcher.DataCallback<in InputStream>) {
        stream = model.artist.albums.asSequence()
            .takeWhile { !isCancelled }
            .mapNotNull {
                val song = it.safeGetFirstSong()
                openLocalCover(context, song.data, song.albumId)
            }
            .firstOrNull()
        callback.onDataReady(stream)
    }

    override fun cleanup() {
        runCatching { stream?.close() }
    }

    override fun cancel() {
        isCancelled = true
    }
}
