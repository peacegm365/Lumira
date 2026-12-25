package io.github.qingying.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.qingying.data.*
import io.github.qingying.domain.*
import io.github.qingying.presentation.QingyingViewModel
import kotlinx.coroutines.CancellationException
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun RelationshipUsersPage(vm: QingyingViewModel, author: Author, kind: String, close: () -> Unit) {
    var users by remember { mutableStateOf(emptyList<Author>()) }
    var cursor by remember { mutableStateOf("0") }
    var maxTime by remember { mutableStateOf("0") }
    var more by remember { mutableStateOf(true) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var page by remember { mutableIntStateOf(0) }
    LaunchedEffect(author.id, kind, page) {
        loading = true; error = null
        try {
            val result = vm.relationshipUsers(author, kind, cursor, maxTime)
            users = (users + result.getJSONArray("items").objects().map(Author::parse)).distinctBy { it.id }
            cursor = result.optString("cursor", "0"); maxTime = result.optString("max_time", "0")
            more = result.optBoolean("has_more")
        } catch (failure: Exception) { if (failure is CancellationException) throw failure; error = failure.message }
        finally { loading = false }
    }
    FullScreenPanel(if (kind == "followers") "粉丝" else "关注", close) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            items(users, key = { it.id }) { UserRow(it) { vm.openAuthor(it) } }
            if (loading) item { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { GlassLoadingIndicator() } }
            error?.let { message -> item { GlassButton("$message · 重试", { page++ }, Modifier.fillMaxWidth().padding(12.dp)) } }
            if (!loading && error == null && more) item { GlassButton("加载更多", { page++ }, Modifier.fillMaxWidth().padding(12.dp)) }
            if (!loading && error == null && users.isEmpty()) item { Text("暂无公开用户", Modifier.padding(24.dp)) }
        }
    }
}

@Composable
internal fun UserRow(author: Author, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(16.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        AsyncImage(author.avatar, null, Modifier.size(48.dp).clip(CircleShape).background(MiuixTheme.colorScheme.secondaryContainer), contentScale = ContentScale.Crop)
        Column(Modifier.weight(1f)) {
            Text(author.name, style = MiuixTheme.textStyles.main)
            Text("查看主页", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(top = 4.dp))
        }
    }
}
