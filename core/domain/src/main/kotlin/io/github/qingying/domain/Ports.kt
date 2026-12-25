package io.github.qingying.domain

interface Diagnostics {
    fun log(message: String)
}

interface MediaRepository {
    suspend fun save(urls: List<String>, video: Boolean)
    suspend fun cacheSticker(source: String, destinationPath: String)
}

interface AuthorPageRepository {
    suspend fun read(source: String, accountId: String, secId: String): AuthorPageSnapshot?
    suspend fun writeProfile(source: String, accountId: String, secId: String, profile: Account)
    suspend fun writeFeed(source: String, accountId: String, secId: String, feed: Feed)
}
