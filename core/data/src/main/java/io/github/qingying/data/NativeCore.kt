package io.github.qingying.data

import io.github.qingying.domain.NativeCommandPort
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.annotation.Keep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Keep
object NativeCore {
    init { System.loadLibrary("qingying_core") }
    @JvmStatic external fun initialize(session: String): String
    @JvmStatic external fun execute(command: String, payload: String): String
    @JvmStatic external fun logs(): String
}

/** The session never enters preferences, a backup, or the shared storage. */
private class SessionFile(context: Context, fileName: String) {
    private val file = File(context.noBackupFilesDir, fileName)
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("qingying-session", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("qingying-session",
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun read(): String {
        val input = if (!file.exists()) File(file.parentFile, "account.bin") else file
        if (!input.exists()) return ""
        return try {
            val bytes = input.readBytes()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            cipher.doFinal(bytes.copyOfRange(12, bytes.size)).toString(Charsets.UTF_8)
        } catch (_: Exception) {
            input.delete()
            ""
        }
    }
    fun write(value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val pending = File(file.parentFile, "${file.name}.pending")
        pending.outputStream().use { it.write(cipher.iv + cipher.doFinal(value.toByteArray())) }
        check(pending.renameTo(file)) { "无法保存本机登录状态" }
    }
}

class DouyinRepository(context: Context) : NativeCommandPort {
    private val session = SessionFile(context, "account-web.bin")
    private val requests = Mutex()
    private var initialized = false

    private fun drainNativeLogs(): String {
        val raw = runCatching { NativeCore.logs() }.getOrNull().orEmpty()
        val lines = runCatching { org.json.JSONArray(raw) }.getOrNull()
        if (lines != null) for (index in 0 until lines.length()) {
            AppLogger.log(lines.optString(index))
        }
        return raw
    }

    private fun payloadSummary(payload: JSONObject): String {
        val keys = payload.keys()
        val fields = mutableListOf<String>()
        while (keys.hasNext()) {
            val key = keys.next()
            val sensitive = listOf("token", "cookie", "text", "password", "secret", "session").any {
                key.contains(it, ignoreCase = true)
            }
            fields += if (sensitive) "$key=***" else "$key=${payload.opt(key).toString().take(120)}"
        }
        return fields.joinToString(" ")
    }

    override suspend fun call(command: String, payload: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        // Serialize session-changing responses with persistence, including logout.
        requests.withLock {
            if (!initialized) {
                val result = JSONObject(NativeCore.initialize(session.read()))
                drainNativeLogs()
                check(result.optBoolean("ok")) { result.optString("error", "Rust 数据层初始化失败") }
                initialized = true
            }
            AppLogger.log("→ $command ${payloadSummary(payload)}")
            val reply = JSONObject(NativeCore.execute(command, payload.toString()))
            drainNativeLogs()
            if (reply.has("session")) session.write(reply.getString("session"))
            if (!reply.optBoolean("ok")) {
                val error = reply.optString("error", "请求失败")
                AppLogger.log("← $command 失败: $error")
                error(error)
            }
            reply.optJSONObject("data") ?: JSONObject()
        }
    }
}
