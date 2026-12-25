package io.github.qingying.domain

import org.json.JSONObject

/** Small application-facing seam for the native web-data adapter. */
interface NativeCommandPort {
    suspend fun call(command: String, payload: JSONObject = JSONObject()): JSONObject
}
