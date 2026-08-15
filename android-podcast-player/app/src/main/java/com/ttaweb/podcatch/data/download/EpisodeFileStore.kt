package com.ttaweb.podcatch.data.download

import android.content.Context
import android.os.Environment
import java.io.File

/**
 * Owns the on-disk location of downloaded episodes.
 *
 * Files live in app-scoped external storage, which needs no runtime permission and is
 * removed with the app.
 */
class EpisodeFileStore(context: Context) {

    private val appContext = context.applicationContext

    val root: File
        get() = (appContext.getExternalFilesDir(Environment.DIRECTORY_PODCASTS)
            ?: File(appContext.filesDir, "podcasts")).also { it.mkdirs() }

    fun fileFor(episodeId: Long, audioUrl: String): File = File(root, "$episodeId.${extensionOf(audioUrl)}")

    fun partialFileFor(episodeId: Long, audioUrl: String): File =
        File(root, "$episodeId.${extensionOf(audioUrl)}$PARTIAL_SUFFIX")

    fun delete(path: String?): Boolean {
        val file = path?.let(::File) ?: return false
        return file.exists() && file.delete()
    }

    fun usedBytes(): Long = root.listFiles()?.sumOf { it.length() } ?: 0L

    /**
     * Removes files no episode row points at any more — crashes and force-stops leave
     * strays behind. `.part` files are spared: one may belong to a download in flight.
     */
    fun deleteOrphans(knownPaths: Set<String>) {
        root.listFiles()?.forEach { file ->
            if (!file.name.endsWith(PARTIAL_SUFFIX) && file.absolutePath !in knownPaths) {
                file.delete()
            }
        }
    }

    private fun extensionOf(audioUrl: String): String {
        val candidate = audioUrl.substringBefore('?')
            .substringBefore('#')
            .substringAfterLast('.', "")
            .lowercase()
        return if (candidate.length in 2..4 && candidate.all { it.isLetterOrDigit() }) candidate else "mp3"
    }

    private companion object {
        const val PARTIAL_SUFFIX = ".part"
    }
}
