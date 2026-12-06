package com.ninjahex.lightify.data

import com.ninjahex.lightify.model.Track
import com.ninjahex.lightify.model.UserSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class LightifyRepository {
    companion object {
        const val SUPABASE_URL = "https://tpmpdwnxrgjormzcgioh.supabase.co"
        const val SUPABASE_ANON_KEY = "sb_publishable_h-k2wA7ULsWK3SHO-BUzQw_rrbPQuWH"
        const val YOUTUBE_API_KEY = "AIzaSyB7eJx98u9ofEEGaTsl_r4ujJlN05ukcg4"
        const val AUDIUS_HOST = "https://discoveryprovider.audius.co"
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun signIn(email: String, password: String): Result<UserSession> = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("email", email).put("password", password).toString()
            val req = Request.Builder()
                .url("$SUPABASE_URL/auth/v1/token?grant_type=password")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Content-Type", "application/json")
                .post(body.toRequestBody(jsonType))
                .build()
            client.newCall(req).execute().use { res ->
                val text = res.body?.string().orEmpty()
                val json = JSONObject(text)
                if (!res.isSuccessful) {
                    val msg = json.optString("error_description")
                        .ifEmpty { json.optString("msg", "Login failed") }
                    return@withContext Result.failure(Exception(msg))
                }
                val token = json.getString("access_token")
                val user = json.getJSONObject("user")
                val uid = user.getString("id")
                val uEmail = user.optString("email", email)
                val admin = checkAdmin(token, uid)
                Result.success(UserSession(token, uid, uEmail, admin))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun signUp(email: String, password: String): Result<UserSession> = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("email", email).put("password", password).toString()
            val req = Request.Builder()
                .url("$SUPABASE_URL/auth/v1/signup")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Content-Type", "application/json")
                .post(body.toRequestBody(jsonType))
                .build()
            client.newCall(req).execute().use { res ->
                val text = res.body?.string().orEmpty()
                val json = JSONObject(text)
                if (!res.isSuccessful) {
                    val msg = json.optString("msg", "Sign up failed")
                    return@withContext Result.failure(Exception(msg))
                }
                val token = json.optString("access_token", "")
                if (token.isEmpty()) {
                    return@withContext Result.failure(Exception("Account created! Confirm email in Supabase or log in."))
                }
                val user = json.getJSONObject("user")
                val uid = user.getString("id")
                Result.success(UserSession(token, uid, email, false))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun checkAdmin(token: String, userId: String): Boolean {
        return try {
            val req = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/admins?user_id=eq.$userId&select=user_id")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return false
                val arr = JSONArray(res.body?.string().orEmpty())
                arr.length() > 0
            }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun fetchOriginalTracks(token: String): List<Track> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/tracks?select=*&order=created_at.desc")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext emptyList()
                val arr = JSONArray(res.body?.string().orEmpty())
                val list = mutableListOf<Track>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val audioPath = o.optString("audio_path", "")
                    val coverPath = o.optString("cover_path", "").ifEmpty { null }
                    val signedAudio = if (audioPath.isNotEmpty()) createSignedUrl(token, audioPath) else ""
                    val signedCover = if (coverPath != null) createSignedUrl(token, coverPath) else null
                    list.add(
                        Track(
                            id = o.optString("id"),
                            title = o.optString("title", "Untitled"),
                            artist = o.optString("artist", "Lightify Artist"),
                            genre = o.optString("genre", "Original"),
                            source = "supabase",
                            streamUrl = signedAudio,
                            audioPath = audioPath,
                            coverUrl = signedCover,
                            coverPath = coverPath,
                            releaseDate = o.optString("release_date", "")
                        )
                    )
                }
                list
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun createSignedUrl(token: String, path: String): String {
        return try {
            val body = JSONObject().put("expiresIn", 3600).toString()
            val req = Request.Builder()
                .url("$SUPABASE_URL/storage/v1/object/sign/music/$path")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Content-Type", "application/json")
                .post(body.toRequestBody(jsonType))
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return ""
                val json = JSONObject(res.body?.string().orEmpty())
                val signed = json.optString("signedURL", "")
                if (signed.startsWith("http")) signed else "$SUPABASE_URL/storage/v1$signed"
            }
        } catch (_: Exception) {
            ""
        }
    }

    suspend fun uploadOriginalTrack(
        token: String,
        userId: String,
        title: String,
        artist: String,
        genre: String,
        releaseDate: String,
        audioBytes: ByteArray,
        audioFileName: String,
        audioMime: String,
        coverBytes: ByteArray?,
        coverFileName: String?,
        coverMime: String?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val stamp = System.currentTimeMillis()
            val cleanAudioName = audioFileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val audioPath = "$userId/${stamp}_$cleanAudioName"

            val upAudioReq = Request.Builder()
                .url("$SUPABASE_URL/storage/v1/object/music/$audioPath")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Content-Type", audioMime)
                .post(audioBytes.toRequestBody(audioMime.toMediaType()))
                .build()

            client.newCall(upAudioReq).execute().use { res ->
                if (!res.isSuccessful) {
                    return@withContext Result.failure(Exception("Audio upload failed (${res.code})"))
                }
            }

            var coverPath: String? = null
            if (coverBytes != null && coverFileName != null) {
                val cleanCover = coverFileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                coverPath = "$userId/${stamp}_cover_$cleanCover"
                val upCoverReq = Request.Builder()
                    .url("$SUPABASE_URL/storage/v1/object/music/$coverPath")
                    .addHeader("apikey", SUPABASE_ANON_KEY)
                    .addHeader("Authorization", "Bearer $token")
                    .addHeader("Content-Type", coverMime ?: "image/jpeg")
                    .post(coverBytes.toRequestBody((coverMime ?: "image/jpeg").toMediaType()))
                    .build()
                client.newCall(upCoverReq).execute().close()
            }

            val row = JSONObject()
                .put("title", title)
                .put("artist", artist)
                .put("genre", genre.ifEmpty { JSONObject.NULL })
                .put("release_date", releaseDate)
                .put("audio_path", audioPath)
                .put("cover_path", coverPath ?: JSONObject.NULL)
                .toString()

            val insReq = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/tracks")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Content-Type", "application/json")
                .addHeader("Prefer", "return=minimal")
                .post(row.toRequestBody(jsonType))
                .build()

            client.newCall(insReq).execute().use { res ->
                if (!res.isSuccessful) {
                    return@withContext Result.failure(Exception("Database insert failed (${res.code})"))
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteOriginalTrack(token: String, track: Track): Boolean = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/tracks?id=eq.${track.id}")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", "Bearer $token")
                .delete()
                .build()
            client.newCall(req).execute().use { it.isSuccessful }
        } catch (_: Exception) {
            false
        }
    }

    // Native background-playable global catalog via Audius public API
    suspend fun fetchGlobalTrending(): List<Track> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("$AUDIUS_HOST/v1/tracks/trending?app_name=Lightify&limit=20")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext emptyList()
                parseAudiusTracks(JSONObject(res.body?.string().orEmpty()))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun searchGlobalMusic(query: String): List<Track> = withContext(Dispatchers.IO) {
        try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val req = Request.Builder()
                .url("$AUDIUS_HOST/v1/tracks/search?query=$encoded&app_name=Lightify&limit=25")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext emptyList()
                parseAudiusTracks(JSONObject(res.body?.string().orEmpty()))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseAudiusTracks(json: JSONObject): List<Track> {
        val data = json.optJSONArray("data") ?: return emptyList()
        val list = mutableListOf<Track>()
        for (i in 0 until data.length()) {
            val o = data.getJSONObject(i)
            val id = o.optString("id")
            if (id.isEmpty()) continue
            val user = o.optJSONObject("user")
            val artwork = o.optJSONObject("artwork")
            val cover = artwork?.optString("480x480")
                ?.ifEmpty { artwork.optString("150x150") }
            list.add(
                Track(
                    id = "aud_$id",
                    title = o.optString("title", "Unknown Track"),
                    artist = user?.optString("name", "Global Artist") ?: "Global Artist",
                    genre = o.optString("genre", "Global"),
                    source = "audius",
                    streamUrl = "$AUDIUS_HOST/v1/tracks/$id/stream?app_name=Lightify",
                    coverUrl = cover
                )
            )
        }
        return list
    }
}
