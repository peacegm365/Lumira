package io.github.qingying.ui

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ImageSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.widget.EditText
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.viewinterop.AndroidView
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.toBitmap
import io.github.qingying.domain.splitEmojiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Keeps the actual [name] text for the API while Android renders and edits a single image span. */
internal class DouyinEmojiSpan(val name: String, drawable: Drawable) : ImageSpan(drawable, ALIGN_CENTER)

internal class EmojiEditView(context: Context) : EditText(context) {
    var onEdited: ((String, Int, Int) -> Unit)? = null
    var onFocused: ((Boolean) -> Unit)? = null
    var onTapped: (() -> Unit)? = null
    var onSend: (() -> Unit)? = null
    private var syncing = false
    private var images: Map<String, Drawable> = emptyMap()

    init {
        background = null
        gravity = Gravity.TOP or Gravity.START
        setPadding(0, 0, 0, 0)
        setSingleLine(false)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        imeOptions = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        isVerticalScrollBarEnabled = false
        setOnFocusChangeListener { _, focused -> onFocused?.invoke(focused) }
        setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEND) { onSend?.invoke(); true } else false
        }
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (!syncing) {
                    renderEmojis()
                    emitEdit()
                }
            }
        })
    }

    fun bind(value: String, selection: TextRange, emojiImages: Map<String, Drawable>, limit: Int) {
        syncing = true
        if (text.toString() != value) {
            // Programmatic emoji/mention insertion must not replace the EditText or its input connection.
            text.replace(0, text.length, value)
        }
        if (selectionStart != selection.start || selectionEnd != selection.end) {
            setSelection(selection.start.coerceIn(0, text.length), selection.end.coerceIn(0, text.length))
        }
        if (filters.firstOrNull() !is InputFilter.LengthFilter || (filters.first() as InputFilter.LengthFilter).max != limit) {
            filters = arrayOf(InputFilter.LengthFilter(limit))
        }
        images = emojiImages
        renderEmojis()
        syncing = false
        onSelectionChanged(selectionStart, selectionEnd)
    }

    private fun renderEmojis() {
        val editable = text ?: return
        val wasSyncing = syncing
        syncing = true
        editable.getSpans(0, editable.length, DouyinEmojiSpan::class.java).forEach(editable::removeSpan)
        var offset = 0
        splitEmojiText(editable.toString(), images.keys).forEach { part ->
            if (part.emoji) images[part.text]?.constantState?.newDrawable(resources)?.mutate()?.let { drawable ->
                val size = (textSize * 1.25f).toInt().coerceAtLeast(1)
                drawable.setBounds(0, 0, size, size)
                editable.setSpan(DouyinEmojiSpan(part.text, drawable), offset, offset + part.text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            offset += part.text.length
        }
        syncing = wasSyncing
    }

    private fun emitEdit() {
        if (!syncing && selectionStart >= 0 && selectionEnd >= 0) onEdited?.invoke(text.toString(), selectionStart, selectionEnd)
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        if (syncing || selStart < 0 || selEnd < 0) return
        val editable = text ?: return
        var start = selStart
        var end = selEnd
        editable.getSpans(0, editable.length, DouyinEmojiSpan::class.java).forEach { span ->
            val left = editable.getSpanStart(span)
            val right = editable.getSpanEnd(span)
            if (start == end && start > left && start < right) {
                start = if (start - left < right - start) left else right
                end = start
            } else if (start != end) {
                if (start > left && start < right) start = left
                if (end > left && end < right) end = right
            }
        }
        if (start != selStart || end != selEnd) {
            syncing = true
            setSelection(start, end)
            syncing = false
        }
        emitEdit()
    }

    internal fun deleteEmoji(before: Int, after: Int): Boolean {
        if (selectionStart < 0 || selectionEnd < 0) return false
        val editable = text ?: return false
        val selected = selectionStart != selectionEnd
        var start = (minOf(selectionStart, selectionEnd) - if (selected) 0 else before).coerceAtLeast(0)
        var end = (maxOf(selectionStart, selectionEnd) + if (selected) 0 else after).coerceAtMost(editable.length)
        val spans = editable.getSpans(start, end, DouyinEmojiSpan::class.java).filter {
            editable.getSpanStart(it) < end && editable.getSpanEnd(it) > start
        }
        if (spans.isEmpty()) return false
        spans.forEach { start = minOf(start, editable.getSpanStart(it)); end = maxOf(end, editable.getSpanEnd(it)) }
        editable.delete(start, end)
        setSelection(start)
        return true
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        val connection = super.onCreateInputConnection(outAttrs) ?: return null
        return object : InputConnectionWrapper(connection, false) {
            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean =
                deleteEmoji(beforeLength, afterLength) || super.deleteSurroundingText(beforeLength, afterLength)
            override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean =
                deleteEmoji(beforeLength, afterLength) || super.deleteSurroundingTextInCodePoints(beforeLength, afterLength)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        if (keyCode == KeyEvent.KEYCODE_DEL && deleteEmoji(1, 0)) true else super.onKeyDown(keyCode, event)

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            showSoftInputOnFocus = true
            onTapped?.invoke()
        }
        return super.onTouchEvent(event)
    }
}

@Composable
internal fun EmojiEditor(state: TextFieldState, emojis: Map<String, String>, placeholder: String,
    expanded: Boolean, enabled: Boolean, limit: Int, modifier: Modifier = Modifier,
    onReady: (EmojiEditView?) -> Unit, onFocus: (Boolean) -> Unit, onTap: () -> Unit, onSend: () -> Unit) {
    val context = LocalContext.current
    val names = remember(state.text.toString(), emojis) { splitEmojiText(state.text.toString(), emojis.keys)
        .filter { it.emoji }.map { it.text }.distinct().associateWith { emojis.getValue(it) } }
    val images by produceState<Map<String, Drawable>>(emptyMap(), names) {
        value = withContext(Dispatchers.IO) {
            names.mapNotNull { (name, url) ->
                val result = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).build())
                result.image?.let { name to BitmapDrawable(context.resources, it.toBitmap()) }
            }.toMap()
        }
    }
    val color = MiuixTheme.colorScheme.onSurface.toArgb()
    val hintColor = MiuixTheme.colorScheme.onSurfaceVariantSummary.toArgb()
    val cursorColor = MiuixTheme.colorScheme.primary.toArgb()
    val fontSize = with(LocalDensity.current) { MiuixTheme.textStyles.main.fontSize.toPx() }
    AndroidView(modifier = modifier, factory = { EmojiEditView(it).also(onReady) }, onRelease = { onReady(null) }, update = { view ->
        view.onEdited = { text, start, end -> state.edit {
            if (toString() != text) replace(0, length, text)
            selection = TextRange(start.coerceIn(0, length), end.coerceIn(0, length))
        } }
        view.onFocused = onFocus
        view.onTapped = onTap
        view.onSend = onSend
        view.hint = placeholder
        view.maxLines = if (expanded) 5 else 1
        view.isEnabled = enabled
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, fontSize)
        view.setTextColor(color)
        view.setHintTextColor(hintColor)
        view.textCursorDrawable?.mutate()?.setTint(cursorColor)
        view.bind(state.text.toString(), state.selection, images, limit)
    })
}
