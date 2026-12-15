package com.myassistant.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Public release: a new user needs no token typed in. On first start the app asks the server for a free personal
 * token (POST /signup) with a random id that only lives on this phone. Nothing about the person is sent.
 */
object AutoSignup {
    private val client = OkHttpClient.Builder()
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    /** True when a token is saved afterwards. Silent on failure: the app tries again at its next start. */
    suspend fun ensure(store: SettingsStore, baseUrl: String): Boolean = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext false
        if (store.proxyToken().isNotBlank()) return@withContext true
        runCatching {
            val body = JSONObject().put("device", store.deviceId()).toString()
                .toRequestBody("application/json".toMediaType())
            val request = Request.Builder().url(baseUrl.trimEnd('/') + "/signup").post(body).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use false
                val token = JSONObject(response.body?.string().orEmpty()).optString("token")
                if (token.isBlank()) return@use false
                store.setProxyToken(token)
                true
            }
        }.getOrDefault(false)
    }
}
