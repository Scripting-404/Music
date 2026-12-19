package com.scripting404.pulseeyemusic.data

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.scripting404.pulseeyemusic.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object MusicRepository {
    private val supportedExtensions = setOf("mp3", "flac", "wav", "ogg", "m4a", "aac", "opus", "wma", "amr")

    suspend fun scanAllDeviceMusic(context: Context): List<Track> = withContext(Dispatchers.IO) {
        val seenPaths = HashSet<String>()
        val results = mutableListOf<Track>()

        // 1. Fast MediaStore scan (preferred on Android 8-15)
        try {
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.DATA,
                MediaStore.Audio.Media.SIZE
            )
            val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.MIME_TYPE} LIKE 'audio/%'"
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                "${MediaStore.Audio.Media.TITLE} ASC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val path = cursor.getString(dataCol) ?: continue
                    val file = File(path)
                    if (!file.exists()) continue
                    val dur = cursor.getLong(durCol)
                    val size = cursor.getLong(sizeCol)
                    if (dur < 1000L && size < 20_000L) continue
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    seenPaths.add(path.lowercase())
                    results.add(
                        Track(
                            id = id,
                            title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension,
                            artist = cursor.getString(artistCol)?.takeIf { it != "<unknown>" && it.isNotBlank() } ?: "Unknown Artist",
                            album = cursor.getString(albumCol) ?: "Unknown Album",
                            durationMs = dur,
                            path = path,
                            uriString = uri.toString(),
                            folderName = file.parentFile?.name ?: "Root",
                            sizeBytes = size
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }

        // 2. Deep storage fallback crawl (finds audio hidden from MediaStore e.g. Download/Telegram/etc.)
        try {
            val root = Environment.getExternalStorageDirectory()
            if (root != null && root.exists() && root.canRead()) {
                var synthId = -1L
                crawlDirectory(root, depth = 0, maxDepth = 6) { file ->
                    val key = file.absolutePath.lowercase()
                    if (seenPaths.contains(key)) return@crawlDirectory
                    seenPaths.add(key)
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
                            sizeBytes = file.length()
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }

        results.sortedBy { it.title.lowercase() }
    }

    private fun crawlDirectory(dir: File, depth: Int, maxDepth: Int, onAudio: (File) -> Unit) {
        if (depth > maxDepth) return
        val name = dir.name
        if (name.startsWith(".") || name == "Android") return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.isDirectory) {
                crawlDirectory(child, depth + 1, maxDepth, onAudio)
            } else if (child.isFile && child.length() > 25_000L) {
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
                ?.takeIf { it.isNotBlank() } ?: "Unknown Artist"
            val dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            mmr.release()
            Triple(title, artist, dur)
        } catch (_: Exception) {
            Triple(file.nameWithoutExtension, "Unknown Artist", 0L)
        }
    }
}
