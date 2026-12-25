package io.github.qingying.data

import io.github.qingying.domain.Diagnostics
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Process
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Lightweight process log kept in the app's private filesDir.
 * Diagnostics are written to files/duanshipin.log and shared only through
 * the explicit share action in settings.
 */
object AppLogger : Diagnostics {
    const val DEFAULT_MAX_BYTES = 1024 * 1024
    private const val MESSAGE_CHAR_CAP = 8000
    private const val PREFS = "logs"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_MAX_BYTES = "max_bytes"
    private const val FILE_NAME = "duanshipin.log"

    private val lock = Any()
    private val format = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "qingying-log-io").apply { isDaemon = true }
    }

    @Volatile var enabled: Boolean = true
        private set
    @Volatile var maxBytes: Int = DEFAULT_MAX_BYTES
        private set

    private var appContext: Context? = null
    private var file: File? = null
    private var writtenBytes = 0L
    private var installed = false

    fun init(context: Context) {
        val app = context.applicationContext
        synchronized(lock) {
            appContext = app
            file = File(app.filesDir, FILE_NAME)
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            enabled = prefs.getBoolean(KEY_ENABLED, true)
            maxBytes = prefs.getInt(KEY_MAX_BYTES, DEFAULT_MAX_BYTES).coerceAtLeast(0)
            if (!installed) {
                installed = true
                val previous = Thread.getDefaultUncaughtExceptionHandler()
                Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                    log("FATAL on thread '${thread.name}': ${error.stackTraceToString()}")
                    previous?.uncaughtException(thread, error) ?: run {
                        Process.killProcess(Process.myPid())
                        kotlin.system.exitProcess(10)
                    }
                }
            }
        }
        if (enabled) {
            val version = runCatching {
                app.packageManager.getPackageInfo(app.packageName, 0).versionName
            }.getOrNull().orEmpty()
            log("=== process start pid=${Process.myPid()} version=$version ===")
        }
    }

    override fun log(message: String) {
        if (!enabled) return
        val capped = if (message.length > MESSAGE_CHAR_CAP) {
            message.take(MESSAGE_CHAR_CAP) + "\n…[单条日志过长已截断]"
        } else {
            message
        }
        synchronized(lock) {
            val target = file ?: return
            val line = "${format.format(Date())} $capped\n"
            runCatching {
                target.parentFile?.mkdirs()
                target.appendText(line)
                writtenBytes += line.toByteArray(Charsets.UTF_8).size
                if (maxBytes > 0 && writtenBytes > maxBytes) {
                    ioExecutor.execute { enforceLimit() }
                }
            }
        }
    }

    fun setEnabled(value: Boolean) {
        val wasActive: Boolean
        synchronized(lock) {
            wasActive = enabled
            enabled = value
        }
        persist(context = appContext) { it.putBoolean(KEY_ENABLED, value) }
        if (value && !wasActive) {
            log("=== logging enabled ===")
            ioExecutor.execute { enforceLimit() }
        }
    }

    fun setMaxBytes(value: Int) {
        val normalized = value.coerceAtLeast(0)
        synchronized(lock) { maxBytes = normalized }
        persist(context = appContext) { it.putInt(KEY_MAX_BYTES, normalized) }
        if (normalized > 0) ioExecutor.execute { enforceLimit() }
    }

    private fun persist(context: Context?, block: (android.content.SharedPreferences.Editor) -> Unit) {
        val app = context ?: return
        val editor = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        block(editor)
        editor.apply()
    }

    private fun enforceLimit() {
        synchronized(lock) {
            val limit = maxBytes
            val target = file ?: return
            if (limit <= 0 || !target.isFile) return
            val length = target.length()
            writtenBytes = length
            if (length <= limit) return
            val keep = (limit / 2).toLong().coerceAtLeast(8 * 1024)
            val tail = runCatching {
                RandomAccessFile(target, "r").use { raf ->
                    val size = raf.length()
                    val start = (size - keep).coerceAtLeast(0)
                    raf.seek(start)
                    val bytes = ByteArray((size - start).toInt())
                    raf.readFully(bytes)
                    bytes
                }
            }.getOrNull() ?: return
            val header = "${format.format(Date())} === log truncated (over size limit) ===\n"
            runCatching {
                target.writeText(header)
                target.appendBytes(tail)
                writtenBytes = header.toByteArray(Charsets.UTF_8).size.toLong() + tail.size
            }
        }
    }

    private fun requireFile(context: Context): File? {
        val target = file ?: return null
        if (!target.isFile) return null
        return target
    }

    suspend fun share(context: Context): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val target = requireFile(context) ?: return@runCatching false
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "流映运行日志")
                clipData = ClipData.newRawUri(null, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            withContext(Dispatchers.Main) { context.startActivity(chooser) }
            true
        }.getOrDefault(false)
    }
}
