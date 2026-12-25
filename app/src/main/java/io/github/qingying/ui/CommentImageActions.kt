package io.github.qingying.ui

import androidx.compose.runtime.Composable
import io.github.qingying.domain.Sticker
import io.github.qingying.presentation.QingyingViewModel
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog

internal data class CommentImageAction(val url: String, val sticker: Sticker?)

@Composable
internal fun CommentImageActions(image: CommentImageAction?, vm: QingyingViewModel, backdrop: Backdrop, close: () -> Unit) {
    GlassDialog(show = image != null, title = if (image?.sticker != null) "表情" else "图片", backdrop = backdrop,
        onDismissRequest = close, renderInRootScaffold = false) {
        BasicComponent(title = "保存到相册", onClick = { image?.let { vm.saveImage(it.url) }; close() })
        if (vm.account != null) image?.sticker?.let { sticker ->
            BasicComponent(title = "添加到表情", onClick = { vm.addSticker(sticker); close() })
        }
    }
}
