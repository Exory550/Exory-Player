package com.exory550.player.glide.audiocover

import android.content.Context
import android.media.MediaMetadataRetriever
import com.exory550.player.util.MusicUtil
import java.io.ByteArrayInputStream
import java.io.InputStream

/** Cover of a song: embedded picture, then a cover file in its folder, then the system's. */
fun openLocalCover(context: Context, filePath: String, albumId: Long): InputStream? {
    val retriever = MediaMetadataRetriever()
    val embedded = try {
        retriever.setDataSource(filePath)
        retriever.embeddedPicture
    } catch (e: Exception) {
        null
    } finally {
        retriever.release()
    }
    if (embedded != null) return ByteArrayInputStream(embedded)

    val fromFiles = runCatching { AudioFileCoverUtils.fallback(filePath) }.getOrNull()
    if (fromFiles != null) return fromFiles

    if (albumId < 0) return null
    return runCatching {
        context.contentResolver.openInputStream(MusicUtil.getMediaStoreAlbumCoverUri(albumId))
    }.getOrNull()
}
