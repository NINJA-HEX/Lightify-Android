package com.ninjahex.lightify.ui

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import com.ninjahex.lightify.data.LightifyRepository
import com.ninjahex.lightify.model.Track
import com.ninjahex.lightify.model.UserSession
import com.ninjahex.lightify.player.PlaybackService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class LightifyViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = LightifyRepository()
    private val prefs = app.getSharedPreferences("lightify_native", Context.MODE_PRIVATE)

    var session by mutableStateOf<UserSession?>(null)
    var authError by mutableStateOf("")
    var authLoading by mutableStateOf(false)

    var selectedTab by mutableIntStateOf(0) // 0=Home, 1=Search, 2=Library, 3=Admin
    var originalTracks by mutableStateOf<List<Track>>(emptyList())
    var trendingTracks by mutableStateOf<List<Track>>(emptyList())
    var searchResults by mutableStateOf<List<Track>>(emptyList())
    var likedTracks by mutableStateOf<List<Track>>(emptyList())

    var searchQuery by mutableStateOf("")
    var isSearching by mutableStateOf(false)
    var statusMessage by mutableStateOf("")

    var currentTrack by mutableStateOf<Track?>(null)
    var isPlaying by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)
    var positionMs by mutableStateOf(0L)
    var durationMs by mutableStateOf(0L)
    var shuffleEnabled by mutableStateOf(false)
    var repeatEnabled by mutableStateOf(false)

    private var queue: List<Track> = emptyList()
    private var queueIndex = 0
    private var controller: MediaController? = null
    private var searchJob: Job? = null

    init {
        connectPlayer()
        restoreSession()
        viewModelScope.launch {
            while (true) {
                controller?.let { c ->
                    isPlaying = c.isPlaying
                    val dur = c.duration.coerceAtLeast(0L)
                    val pos = c.currentPosition.coerceAtLeast(0L)
                    durationMs = dur
                    positionMs = pos
                    progress = if (dur > 0) (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else 0f
                }
                delay(400)
            }
        }
    }

    private fun connectPlayer() {
        val ctx = getApplication<Application>()
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val future = MediaController.Builder(ctx, token).buildAsync()
        future.addListener({
            controller = future.get()
            controller?.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_ENDED) {
                        if (repeatEnabled) {
                            controller?.seekTo(0)
                            controller?.play()
                        } else {
                            skipNext()
                        }
                    }
                }
            })
        }, MoreExecutors.directExecutor())
    }

    private fun restoreSession() {
        val token = prefs.getString("token", null) ?: return
        val uid = prefs.getString("uid", null) ?: return
        val email = prefs.getString("email", null) ?: return
        val admin = prefs.getBoolean("admin", false)
        session = UserSession(token, uid, email, admin)
        loadAllData()
    }

    fun login(email: String, pass: String, isSignUp: Boolean) {
        viewModelScope.launch {
            authLoading = true
            authError = ""
            val res = if (isSignUp) repo.signUp(email.trim(), pass) else repo.signIn(email.trim(), pass)
            authLoading = false
            res.onSuccess { s ->
                session = s
                prefs.edit()
                    .putString("token", s.accessToken)
                    .putString("uid", s.userId)
                    .putString("email", s.email)
                    .putBoolean("admin", s.isAdmin)
                    .apply()
                loadAllData()
            }.onFailure { e ->
                authError = e.message ?: "Authentication error"
            }
        }
    }

    fun logout() {
        controller?.pause()
        prefs.edit().clear().apply()
        session = null
        currentTrack = null
        selectedTab = 0
    }

    fun loadAllData() {
        val s = session ?: return
        loadLikes(s.userId)
        viewModelScope.launch {
            originalTracks = repo.fetchOriginalTracks(s.accessToken)
        }
        viewModelScope.launch {
            trendingTracks = repo.fetchGlobalTrending()
        }
    }

    fun updateSearch(q: String) {
        searchQuery = q
        searchJob?.cancel()
        if (q.isBlank()) {
            searchResults = emptyList()
            isSearching = false
            return
        }
        searchJob = viewModelScope.launch {
            isSearching = true
            delay(400)
            searchResults = repo.searchGlobalMusic(q.trim())
            isSearching = false
        }
    }

    fun playTrack(list: List<Track>, index: Int) {
        if (list.isEmpty() || index !in list.indices) return
        queue = list
        queueIndex = index
        val track = queue[queueIndex]
        if (track.streamUrl.isBlank()) {
            statusMessage = "Track audio unavailable"
            return
        }
        currentTrack = track
        val meta = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setArtworkUri(track.coverUrl?.let { Uri.parse(it) })
            .build()
        val item = MediaItem.Builder()
            .setUri(track.streamUrl)
            .setMediaMetadata(meta)
            .build()
        controller?.setMediaItem(item)
        controller?.prepare()
        controller?.play()
    }

    fun togglePlayPause() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun skipNext() {
        if (queue.isEmpty()) return
        val nextIdx = if (shuffleEnabled && queue.size > 1) {
            (queueIndex + 1 + (0 until queue.size - 1).random()) % queue.size
        } else {
            (queueIndex + 1) % queue.size
        }
        playTrack(queue, nextIdx)
    }

    fun skipPrevious() {
        if (queue.isEmpty()) return
        val prevIdx = (queueIndex - 1 + queue.size) % queue.size
        playTrack(queue, prevIdx)
    }

    fun seekToFraction(fraction: Float) {
        val dur = durationMs
        if (dur > 0) controller?.seekTo((fraction * dur).toLong())
    }

    fun isLiked(trackId: String): Boolean = likedTracks.any { it.id == trackId }

    fun toggleLike(track: Track) {
        val uid = session?.userId ?: return
        likedTracks = if (isLiked(track.id)) {
            likedTracks.filterNot { it.id == track.id }
        } else {
            listOf(track) + likedTracks
        }
        saveLikes(uid, likedTracks)
    }

    private fun saveLikes(uid: String, list: List<Track>) {
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("artist", t.artist)
                    .put("genre", t.genre)
                    .put("source", t.source)
                    .put("streamUrl", t.streamUrl)
                    .put("coverUrl", t.coverUrl ?: "")
            )
        }
        prefs.edit().putString("likes_$uid", arr.toString()).apply()
    }

    private fun loadLikes(uid: String) {
        val raw = prefs.getString("likes_$uid", null) ?: return
        try {
            val arr = JSONArray(raw)
            val list = mutableListOf<Track>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    Track(
                        id = o.getString("id"),
                        title = o.getString("title"),
                        artist = o.optString("artist", ""),
                        genre = o.optString("genre", ""),
                        source = o.optString("source", "audius"),
                        streamUrl = o.optString("streamUrl", ""),
                        coverUrl = o.optString("coverUrl", "").ifEmpty { null }
                    )
                )
            }
            likedTracks = list
        } catch (_: Exception) { }
    }

    fun uploadTrack(
        title: String,
        artist: String,
        genre: String,
        releaseDate: String,
        audioUri: Uri,
        coverUri: Uri?
    ) {
        val s = session ?: return
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            statusMessage = "Uploading to Supabase..."
            try {
                val audioBytes = ctx.contentResolver.openInputStream(audioUri)?.use { it.readBytes() }
                    ?: throw Exception("Cannot read audio file")
                val audioMime = ctx.contentResolver.getType(audioUri) ?: "audio/mpeg"
                val coverBytes = coverUri?.let { ctx.contentResolver.openInputStream(it)?.use { s -> s.readBytes() } }
                val coverMime = coverUri?.let { ctx.contentResolver.getType(it) }

                val res = repo.uploadOriginalTrack(
                    token = s.accessToken,
                    userId = s.userId,
                    title = title.trim(),
                    artist = artist.trim(),
                    genre = genre.trim(),
                    releaseDate = releaseDate.trim(),
                    audioBytes = audioBytes,
                    audioFileName = "track_${System.currentTimeMillis()}.mp3",
                    audioMime = audioMime,
                    coverBytes = coverBytes,
                    coverFileName = if (coverBytes != null) "cover_${System.currentTimeMillis()}.jpg" else null,
                    coverMime = coverMime
                )
                res.onSuccess {
                    statusMessage = "Uploaded & live!"
                    originalTracks = repo.fetchOriginalTracks(s.accessToken)
                }.onFailure { e ->
                    statusMessage = "Error: ${e.message}"
                }
            } catch (e: Exception) {
                statusMessage = "Upload failed: ${e.message}"
            }
        }
    }

    fun deleteTrack(track: Track) {
        val s = session ?: return
        viewModelScope.launch {
            if (repo.deleteOriginalTrack(s.accessToken, track)) {
                originalTracks = originalTracks.filterNot { it.id == track.id }
                statusMessage = "Deleted"
            }
        }
    }
}
