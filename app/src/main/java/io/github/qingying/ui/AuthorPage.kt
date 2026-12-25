package io.github.qingying.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.qingying.domain.Author
import io.github.qingying.domain.Video
import io.github.qingying.presentation.QingyingViewModel
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun AuthorPage(vm: QingyingViewModel, author: Author, close: () -> Unit, open: (Video) -> Unit, relationships: (Author, String) -> Unit) {
    val scroll = MiuixScrollBehavior()
    val backdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    Scaffold(contentWindowInsets = WindowInsets(0), topBar = {
        GlassTopAppBar(title = "", expandable = false, scrollBehavior = scroll,
            isContentScrolled = scroll.state.collapsedFraction * 3f >= 1f, progressiveBlur = true, backdrop = backdrop,
            navigationIcon = { GlassActionIcon(MiuixIcons.Symbol.Back, "返回", close) })
    }) { padding ->
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop).background(MiuixTheme.colorScheme.surface).nestedScroll(scroll.nestedScrollConnection)) {
            VideoGrid(vm, vm.authorFeed, { vm.loadAuthorPosts(refresh = true) }, { vm.loadAuthorPosts(more = true) },
                contentPadding = PaddingValues(top = padding.calculateTopPadding() + 12.dp,
                    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 20.dp),
                header = {
                    GlassCard(Modifier.fillMaxWidth(), insideMargin = PaddingValues(24.dp)) {
                        val profile = vm.authorProfile.takeIf { vm.selectedAuthor?.secId == author.secId }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            AsyncImage(profile?.author?.avatar?.ifBlank { author.avatar } ?: author.avatar, author.name,
                                Modifier.size(72.dp).clip(CircleShape).background(MiuixTheme.colorScheme.secondaryContainer), contentScale = ContentScale.Crop)
                            Column(Modifier.weight(1f)) {
                                Text(profile?.author?.name ?: author.name, style = MiuixTheme.textStyles.title2)
                                profile?.let {
                                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                        Text("${compactCount(it.followers)} 粉丝", Modifier.clickable(enabled = vm.account != null) { relationships(it.author, "followers") },
                                            style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                        Text("${compactCount(it.following)} 关注", Modifier.clickable(enabled = vm.account != null) { relationships(it.author, "following") },
                                            style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                    }
                                }
                            }
                        }
                        profile?.signature?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MiuixTheme.textStyles.body2, modifier = Modifier.padding(top = 16.dp))
                        }
                        if (vm.account != null && profile != null && profile.author.id != vm.account?.author?.id) {
                            GlassButton("私信", { vm.startConversation(profile.author) }, Modifier.fillMaxWidth().padding(top = 12.dp),
                                enabled = "chat:${profile.author.id}" !in vm.busyActions)
                            GlassButton(when (profile.followStatus) { 0 -> "关注"; 2 -> "互相关注"; else -> "已关注" }, vm::toggleFollow,
                                Modifier.fillMaxWidth().padding(top = 16.dp), enabled = "follow:${profile.author.id}" !in vm.busyActions)
                        }
                        vm.authorError?.let {
                            Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(top = 12.dp))
                            GlassButton("重试个人资料", { vm.openAuthor(author) }, Modifier.padding(top = 8.dp))
                        }
                    }
                    Text("作品", Modifier.padding(horizontal = 16.dp, vertical = 12.dp), style = MiuixTheme.textStyles.title4)
                }, open = open)
        }
    }
}
