package io.github.qingying.data

import android.content.Context
import io.github.qingying.domain.Account
import io.github.qingying.domain.AuthorPageRepository
import io.github.qingying.domain.AuthorPageSnapshot
import io.github.qingying.domain.Feed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class FileAuthorPageRepository(context: Context) : AuthorPageRepository {
    private val appContext = context.applicationContext

    override suspend fun read(source: String, accountId: String, secId: String): AuthorPageSnapshot? =
        withContext(Dispatchers.IO) { AuthorPageCache.read(appContext, source, accountId, secId) }

    override suspend fun writeProfile(source: String, accountId: String, secId: String, profile: Account) {
        withContext(Dispatchers.IO) { AuthorPageCache.writeProfile(appContext, source, accountId, secId, profile) }
    }

    override suspend fun writeFeed(source: String, accountId: String, secId: String, feed: Feed) {
        withContext(Dispatchers.IO) { AuthorPageCache.writeFeed(appContext, source, accountId, secId, feed) }
    }
}
