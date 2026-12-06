package com.ninjahex.lightify

import android.Manifest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.ninjahex.lightify.model.Track
import com.ninjahex.lightify.ui.LightifyViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BgDark = Color(0xFF050814)
private val CardGlass = Color(0xFF101936)
private val BarDark = Color(0xFF0A1026)
private val BlueAccent = Color(0xFF3D8BFF)
private val CyanAccent = Color(0xFF52E0FF)
private val TextMuted = Color(0xFF9FB0D0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        }
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = CyanAccent,
                    secondary = BlueAccent,
                    background = BgDark,
                    surface = CardGlass,
                    onBackground = Color.White,
                    onSurface = Color.White
                )
            ) {
                LightifyApp()
            }
        }
    }
}

@Composable
fun LightifyApp(vm: LightifyViewModel = viewModel()) {
    val session = vm.session
    if (session == null) {
        AuthScreen(vm)
    } else {
        MainShell(vm)
    }
}

@Composable
fun AuthScreen(vm: LightifyViewModel) {
    var isAdminTab by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF102A6B), BgDark))
            )
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(CardGlass.copy(alpha = 0.9f))
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(24.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Brush.linearGradient(listOf(CyanAccent, BlueAccent))),
                    contentAlignment = Alignment.Center
                ) {
                    Text("≋", color = BgDark, fontWeight = FontWeight.Black, fontSize = 20.sp)
                }
                Spacer(Modifier.width(10.dp))
                Text("Lightify", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(BgDark.copy(alpha = 0.6f))
                    .padding(4.dp)
            ) {
                listOf("Listener" to false, "Admin" to true).forEach { (label, adminFlag) ->
                    val active = isAdminTab == adminFlag
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(if (active) Color.White.copy(alpha = 0.15f) else Color.Transparent)
                            .clickable {
                                isAdminTab = adminFlag
                                if (adminFlag) creating = false
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label, fontWeight = FontWeight.SemiBold, color = if (active) Color.White else TextMuted)
                    }
                }
            }

            Text(
                text = when {
                    isAdminTab -> "Admin Log In"
                    creating -> "Create Account"
                    else -> "Log In"
                },
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )

            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Email") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = pass,
                onValueChange = { pass = it },
                label = { Text("Password") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )

            if (vm.authError.isNotEmpty()) {
                Text(vm.authError, color = Color(0xFFFF8A8A), fontSize = 13.sp)
            }

            Button(
                onClick = { vm.login(email, pass, !isAdminTab && creating) },
                enabled = !vm.authLoading && email.isNotBlank() && pass.length >= 6,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = BgDark)
            ) {
                Text(if (vm.authLoading) "Please wait..." else if (!isAdminTab && creating) "Sign Up" else "Log In", fontWeight = FontWeight.Bold)
            }

            if (!isAdminTab) {
                TextButton(onClick = { creating = !creating }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(if (creating) "Already have an account? Log in" else "Create a listener account", color = CyanAccent)
                }
            }
        }
    }
}

@Composable
fun MainShell(vm: LightifyViewModel) {
    val isAdmin = vm.session?.isAdmin == true
    var showFullPlayer by remember { mutableStateOf(false) }

    if (showFullPlayer && vm.currentTrack != null) {
        FullPlayerScreen(vm = vm, onClose = { showFullPlayer = false })
        return
    }

    Scaffold(
        containerColor = BgDark,
        bottomBar = {
            Column(Modifier.background(BarDark)) {
                vm.currentTrack?.let { track ->
                    MiniPlayerBar(vm = vm, track = track, onExpand = { showFullPlayer = true })
                }
                NavigationBar(containerColor = BarDark, tonalElevation = 0.dp) {
                    NavigationBarItem(
                        selected = vm.selectedTab == 0,
                        onClick = { vm.selectedTab = 0 },
                        icon = { Icon(Icons.Rounded.Home, "Home") },
                        label = { Text("Home") }
                    )
                    NavigationBarItem(
                        selected = vm.selectedTab == 1,
                        onClick = { vm.selectedTab = 1 },
                        icon = { Icon(Icons.Rounded.Search, "Search") },
                        label = { Text("Search") }
                    )
                    NavigationBarItem(
                        selected = vm.selectedTab == 2,
                        onClick = { vm.selectedTab = 2 },
                        icon = { Icon(Icons.Rounded.Favorite, "Library") },
                        label = { Text("Library") }
                    )
                    if (isAdmin) {
                        NavigationBarItem(
                            selected = vm.selectedTab == 3,
                            onClick = { vm.selectedTab = 3 },
                            icon = { Icon(Icons.Rounded.AdminPanelSettings, "Admin") },
                            label = { Text("Admin") }
                        )
                    }
                }
            }
        }
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            when (vm.selectedTab) {
                0 -> HomeScreen(vm)
                1 -> SearchScreen(vm)
                2 -> LibraryScreen(vm)
                3 -> if (isAdmin) AdminScreen(vm) else HomeScreen(vm)
            }
        }
    }
}

@Composable
fun HomeScreen(vm: LightifyViewModel) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(vertical = 16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Lightify", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                    Text(vm.session?.email.orEmpty(), color = TextMuted, fontSize = 12.sp)
                }
                IconButton(onClick = { vm.logout() }) {
                    Icon(Icons.Rounded.Logout, "Log out", tint = TextMuted)
                }
            }
        }

        val featured = vm.originalTracks.firstOrNull() ?: vm.trendingTracks.firstOrNull()
        if (featured != null) {
            item {
                val playList = if (vm.originalTracks.isNotEmpty()) vm.originalTracks else vm.trendingTracks
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Brush.horizontalGradient(listOf(BlueAccent.copy(alpha = 0.45f), CyanAccent.copy(alpha = 0.15f))))
                        .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TrackArtwork(featured.coverUrl, size = 84)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (featured.source == "supabase") "LIGHTIFY ORIGINAL" else "FEATURED TRACK",
                            color = CyanAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(featured.title, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(featured.artist, color = TextMuted, fontSize = 13.sp, maxLines = 1)
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { vm.playTrack(playList, 0) },
                            colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = BgDark),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Play Now", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (vm.originalTracks.isNotEmpty()) {
            item {
                Text("Lightify Originals", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(vm.originalTracks) { idx, track ->
                        HorizontalTrackCard(track = track, onPlay = { vm.playTrack(vm.originalTracks, idx) })
                    }
                }
            }
        }

        item {
            Text("Trending Worldwide", fontSize = 19.sp, fontWeight = FontWeight.Bold)
        }

        itemsIndexed(vm.trendingTracks) { idx, track ->
            TrackListRow(
                track = track,
                liked = vm.isLiked(track.id),
                onPlay = { vm.playTrack(vm.trendingTracks, idx) },
                onLike = { vm.toggleLike(track) }
            )
        }
    }
}

@Composable
fun SearchScreen(vm: LightifyViewModel) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Search", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = vm.searchQuery,
            onValueChange = { vm.updateSearch(it) },
            placeholder = { Text("Songs, artists, phonk, Malayalam...") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            singleLine = true,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(14.dp))

        if (vm.isSearching) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = CyanAccent)
            }
        } else {
            val list = if (vm.searchQuery.isBlank()) vm.trendingTracks else vm.searchResults
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(list) { idx, track ->
                    TrackListRow(
                        track = track,
                        liked = vm.isLiked(track.id),
                        onPlay = { vm.playTrack(list, idx) },
                        onLike = { vm.toggleLike(track) }
                    )
                }
            }
        }
    }
}

@Composable
fun LibraryScreen(vm: LightifyViewModel) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Liked Songs", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        Text("${vm.likedTracks.size} saved tracks", color = TextMuted, fontSize = 13.sp)
        Spacer(Modifier.height(14.dp))
        if (vm.likedTracks.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Tap ♥ on any song to save it here.", color = TextMuted)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(vm.likedTracks) { idx, track ->
                    TrackListRow(
                        track = track,
                        liked = true,
                        onPlay = { vm.playTrack(vm.likedTracks, idx) },
                        onLike = { vm.toggleLike(track) }
                    )
                }
            }
        }
    }
}

@Composable
fun AdminScreen(vm: LightifyViewModel) {
    var title by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("") }
    val todayStr = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    var releaseDate by remember { mutableStateOf(todayStr) }
    var audioUri by remember { mutableStateOf<Uri?>(null) }
    var coverUri by remember { mutableStateOf<Uri?>(null) }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { audioUri = it }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { coverUri = it }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Admin Studio", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
            Text("Publish original music to Supabase", color = TextMuted, fontSize = 13.sp)
        }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(CardGlass)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Song Title") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text("Artist Name") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = genre, onValueChange = { genre = it }, label = { Text("Genre") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = releaseDate, onValueChange = { releaseDate = it }, label = { Text("Release Date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth())

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { audioPicker.launch("audio/*") }, modifier = Modifier.weight(1f)) {
                        Text(if (audioUri != null) "Audio Selected ✓" else "Pick Audio")
                    }
                    OutlinedButton(onClick = { coverPicker.launch("image/*") }, modifier = Modifier.weight(1f)) {
                        Text(if (coverUri != null) "Cover Selected ✓" else "Pick Cover")
                    }
                }

                if (vm.statusMessage.isNotEmpty()) {
                    Text(vm.statusMessage, color = CyanAccent, fontSize = 13.sp)
                }

                Button(
                    onClick = {
                        val a = audioUri ?: return@Button
                        vm.uploadTrack(title, artist, genre, releaseDate, a, coverUri)
                        title = ""; artist = ""; genre = ""; audioUri = null; coverUri = null
                    },
                    enabled = title.isNotBlank() && artist.isNotBlank() && audioUri != null,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = BgDark)
                ) {
                    Text("Upload & Release", fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            Text("Uploaded Originals (${vm.originalTracks.size})", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        itemsIndexed(vm.originalTracks) { idx, track ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardGlass)
                    .clickable { vm.play
