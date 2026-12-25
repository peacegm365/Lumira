package io.github.qingying.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.qingying.presentation.BlockTarget
import io.github.qingying.presentation.QingyingViewModel
import java.util.Locale
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonDefaults
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole

@Composable
internal fun BlockedWordsEditor(vm: QingyingViewModel, target: BlockTarget, backdrop: Backdrop) {
    var show by remember { mutableStateOf(false) }
    val input = rememberTextFieldState()
    val words = vm.blockedWords.words(target)
    BasicComponent(title = target.title, summary = "${words.size} 个词", onClick = {
        input.setTextAndPlaceCursorAtEnd(""); show = true
    }, endActions = { Text("›") })
    GlassDialog(show = show, title = target.title, backdrop = backdrop, renderInRootScaffold = false,
        summary = "每次添加一个词，匹配到时隐藏对应内容。通用词同时作用于视频文案、评论和弹幕。",
        onDismissRequest = { show = false }) {
        Column(Modifier.fillMaxWidth()) {
            if (words.isEmpty()) {
                Text("还没有屏蔽词", Modifier.fillMaxWidth().padding(vertical = 20.dp), color = androidx.compose.ui.graphics.Color.Gray)
            } else LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                items(words, key = { it.lowercase(Locale.ROOT) }) { word ->
                    BasicComponent(title = word, onClick = { vm.removeBlockedWord(target, word) },
                        endActions = { Text("删除", color = top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.primary) })
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InputLine(input, "添加一个屏蔽词", Modifier.weight(1f), maxLength = 80)
                GlassButton("添加", {
                    vm.addBlockedWord(target, input.text.toString())
                    input.setTextAndPlaceCursorAtEnd("")
                }, enabled = input.text.toString().isNotBlank(), colors = GlassDialogButtonDefaults.buttonColors(GlassDialogButtonRole.Primary))
            }
            GlassDialogButton(onClick = { show = false }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("完成") }
        }
    }
}
