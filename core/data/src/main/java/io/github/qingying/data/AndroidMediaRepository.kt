package io.github.qingying.data

import android.content.Context
import io.github.qingying.domain.MediaRepository
import java.io.File

class AndroidMediaRepository(context: Context) : MediaRepository {
    private val appContext = context.applicationContext

    override suspend fun save(urls: List<String>, video: Boolean) {
        MediaDownloads.save(appContext, urls, video)
    }

    override suspend fun cacheSticker(source: String, destinationPath: String) {
        MediaDownloads.cacheSticker(appContext, source, File(destinationPath))
    }
}
