package com.scripting404.pulseeyemusic.data

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.scripting404.pulseeyemusic.audio.PlayerStateHolder
import com.scripting404.pulseeyemusic.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

object MusicRepository {
    // Hanya MP3. Format lain (flac, wav, m4a, ogg, dll) sengaja tidak dimasukkan.
    private val supportedExtensions = setOf("mp3")

    private fun isMp3(name: String?): Boolean = name?.endsWith(".mp3", ignoreCase = true) == true
    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var scanJob: Job? = null
    private var mediaObserver: ContentObserver? = null
    private var watchJob: Job? = null

    /**
     * Starts real-time monitoring of MediaStore + Android storage so newly added audio
     * appears automatically without manual rescanning.
     */
    fun startRealTimeWatching(context: Context) {
        val appCtx = context.applicationContext
        if (mediaObserver == null) {
            val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    triggerScan(appCtx)
                }
            }
            try {
                appCtx.contentResolver.registerContentObserver(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    true,
                    obs
                )
                mediaObserver = obs
            } catch (_: Exception) {}
        }

        if (watchJob == null || watchJob?.isActive != true) {
            watchJob = repoScope.launch {
                triggerScan(appCtx)
                // Lightweight periodic check catches files dropped into folders hidden from MediaStore
                while (true) {
                    delay(20_000L)
                    if (!PlayerStateHolder.state.value.scanning) {
                        scanAllDeviceMusicIncremental(appCtx)
                    }
                }
            }
        }
    }

    fun stopRealTimeWatching(context: Context) {
        mediaObserver?.let {
            try { context.applicationContext.contentResolver.unregisterContentObserver(it) } catch (_: Exception) {}
        }
        mediaObserver = null
        watchJob?.cancel()
        watchJob = null
    }

    fun triggerScan(context: Context) {
        val appCtx = context.applicationContext
        scanJob?.cancel()
        scanJob = repoScope.launch {
            scanAllDeviceMusicIncremental(appCtx)
        }
    }

    private suspend fun scanAllDeviceMusicIncremental(context: Context) = withContext(Dispatchers.IO) {
        val seenKeys = HashSet<String>()
        val results = mutableListOf<Track>()

        PlayerStateHolder.setScanStatus(true, "Memindai file MP3...")

        // 1. MediaStore scan (works with READ_MEDIA_AUDIO / READ_EXTERNAL_STORAGE even without DATA column)
        try {
            val projection = buildList {
                add(MediaStore.Audio.Media._ID)
                add(MediaStore.Audio.Media.TITLE)
                add(MediaStore.Audio.Media.DISPLAY_NAME)
                add(MediaStore.Audio.Media.ARTIST)
                add(MediaStore.Audio.Media.ALBUM)
                add(MediaStore.Audio.Media.DURATION)
                add(MediaStore.Audio.Media.SIZE)
                add(MediaStore.Audio.Media.DATA)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(MediaStore.Audio.Media.RELATIVE_PATH)
                }
            }.toTypedArray()

            // Hanya file berekstensi .mp3 (tanpa filter IS_MUSIC, jadi MP3 dari WhatsApp/Download/Telegram tetap muncul)
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                "${MediaStore.Audio.Media.DISPLAY_NAME} LIKE ?",
                arrayOf("%.mp3"),
                "${MediaStore.Audio.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val nameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val durCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val dateCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val relCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH) else -1

                while (cursor.moveToNext()) {
                    val id = if (idCol >= 0) cursor.getLong(idCol) else continue
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                    val dur = if (durCol >= 0) cursor.getLong(durCol) else 0L
                    val path = if (dataCol >= 0) cursor.getString(dataCol) ?: "" else ""
                    val dispName = if (nameCol >= 0) cursor.getString(nameCol) ?: "" else ""
                    val relPath = if (relCol >= 0) cursor.getString(relCol) ?: "" else ""

                    // Pengaman ganda: tolak apa pun yang bukan .mp3
                    if (!isMp3(dispName) && !isMp3(path)) continue

                    // Skip tiny notification blips (< 10KB and < 1s)
                    if (dur in 1..999L && size in 1..15_000L) continue

                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    val dedupKey = if (path.isNotBlank()) path.lowercase() else "uri:$id"
                    if (!seenKeys.add(dedupKey)) continue

                    val cleanTitle = (if (titleCol >= 0) cursor.getString(titleCol) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: dispName.substringBeforeLast(".").takeIf { it.isNotBlank() }
                        ?: File(path).nameWithoutExtension.ifBlank { "Audio $id" }

                    val artist = (if (artistCol >= 0) cursor.getString(artistCol) else null)
                        ?.takeIf { it.isNotBlank() && it != "<unknown>" }
                        ?: "Unknown Artist"

                    val folder = when {
                        path.isNotBlank() -> File(path).parentFile?.name ?: "Storage"
                        relPath.isNotBlank() -> relPath.trimEnd('/').substringAfterLast('/')
                        else -> "Music"
                    }

                    results.add(
                        Track(
                            id = id,
                            title = cleanTitle,
                            artist = artist,
                            album = (if (albumCol >= 0) cursor.getString(albumCol) else null) ?: folder,
                            durationMs = dur,
                            path = path.ifBlank { uri.toString() },
                            uriString = uri.toString(),
                            folderName = folder,
                            sizeBytes = size,
                            dateAddedSec = if (dateCol >= 0) cursor.getLong(dateCol) else 0L
                        )
                    )
                    if (results.size % 25 == 0) {
                        PlayerStateHolder.setTracks(
                            results.sortedByDescending { it.dateAddedSec },
                            scanning = true,
                            status = "Found ${results.size} audio files..."
                        )
                    }
                }
            }
        } catch (_: Exception) {}

        // 2. Direct All-Files Recursive Scan across internal storage + mounted SD cards
        val roots = collectStorageRoots()
        var synthId = -1L
        val allFilesGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else true

        for (root in roots) {
            crawlDirectory(root, depth = 0, maxDepth = 12) { file ->
                val key = file.absolutePath.lowercase()
                if (!seenKeys.add(key)) return@crawlDirectory
                val meta = extractLightMeta(file)
                results.add(
                    Track(
                        id = synthId--,
                        title = meta.first,
                        artist = meta.second,
                        album = file.parentFile?.name ?: "Storage",
                        durationMs = meta.third,
                        path = file.absolutePath,
                        uriString = Uri.fromFile(file).toString(),
                        folderName = file.parentFile?.name ?: "Storage",
                        sizeBytes = file.length(),
                        dateAddedSec = file.lastModified() / 1000L
                    )
                )
                if (results.size % 15 == 0) {
                    PlayerStateHolder.setTracks(
                        results.sortedByDescending { it.dateAddedSec },
                        scanning = true,
                        status = "All-Files scanning... (${results.size})"
                    )
                }
            }
        }

        val sorted = results.sortedByDescending { it.dateAddedSec }
        val statusText = when {
            sorted.isEmpty() && !allFilesGranted -> "Grant All Files Access to scan every folder"
            sorted.isEmpty() -> "Tidak ada file MP3 di perangkat"
            else -> "Live • ${sorted.size} lagu MP3"
        }
        PlayerStateHolder.setTracks(sorted, scanning = false, status = statusText)
    }

    private fun collectStorageRoots(): List<File> {
        val list = linkedSetOf<File>()
        try {
            Environment.getExternalStorageDirectory()?.let { if (it.exists() && it.canRead()) list.add(it) }
        } catch (_: Exception) {}
        try {
            val storageDir = File("/storage")
            storageDir.listFiles()?.forEach { f ->
                if (f.isDirectory && f.canRead() && f.name != "self" && f.name != "knox-emulated") {
                    list.add(f)
                }
            }
        } catch (_: Exception) {}
        return list.toList()
    }

    private fun crawlDirectory(dir: File, depth: Int, maxDepth: Int, onAudio: (File) -> Unit) {
        if (depth > maxDepth) return
        val name = dir.name
        val abs = dir.absolutePath
        if (name.startsWith(".") || abs.contains("/Android/data") || abs.contains("/Android/obb")) return
        val children = try { dir.listFiles() } catch (_: Exception) { null } ?: return
        for (child in children) {
            if (child.isDirectory) {
                crawlDirectory(child, depth + 1, maxDepth, onAudio)
            } else if (child.isFile && child.length() > 12_000L) {
                val ext = child.extension.lowercase()
                if (supportedExtensions.contains(ext)) {
                    onAudio(child)
                }
            }
        }
    }

    private fun extractLightMeta(file: File): Triple<String, String, Long> {
        return try {
            val mmr = MediaMetadataRetriever()
            mmr.setDataSource(file.absolutePath)
            val title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension
            val artist = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown Artist"
            val dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            mmr.release()
            Triple(title, artist, dur)
        } catch (_: Exception) {
            Triple(file.nameWithoutExtension, "Unknown Artist", 0L)
        }
    }
}
