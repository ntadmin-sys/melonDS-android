package me.magnum.melonds.impl.emulator

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Bridges a user selected folder with the local directory used as the DSi SD card source.
 *
 * The emulator core only understands filesystem paths, so the selected folder is mirrored into
 * a private directory before the emulator starts and the changes are copied back once it stops.
 */
class DsiSdCardFolderSync(private val context: Context) {
    private val mutex = Mutex()
    private val localFolder = File(context.filesDir, "dsi_sd_sync")

    suspend fun importFolder(treeUri: Uri?): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (treeUri == null) {
                return@withContext false
            }

            runCatching {
                val tree = DocumentFile.fromTreeUri(context, treeUri) ?: return@runCatching false
                if (localFolder.exists()) {
                    localFolder.deleteRecursively()
                }
                if (!localFolder.mkdirs() && !localFolder.isDirectory) {
                    return@runCatching false
                }

                copyTreeToLocal(tree, localFolder)
                true
            }.getOrDefault(false)
        }
    }

    suspend fun exportFolder(treeUri: Uri?): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (treeUri == null || !localFolder.isDirectory) {
                return@withContext false
            }

            runCatching {
                val tree = DocumentFile.fromTreeUri(context, treeUri) ?: return@runCatching false
                copyLocalToTree(tree, localFolder)
                true
            }.getOrDefault(false)
        }
    }

    private fun copyTreeToLocal(source: DocumentFile, destination: File) {
        source.listFiles().forEach { document ->
            val name = document.name ?: return@forEach
            if (name == "." || name == ".." || name.contains('/')) {
                return@forEach
            }

            val target = File(destination, name)
            if (document.isDirectory) {
                target.mkdirs()
                copyTreeToLocal(document, target)
            } else if (document.isFile) {
                runCatching {
                    context.contentResolver.openInputStream(document.uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            }
        }
    }

    private fun copyLocalToTree(destination: DocumentFile, source: File) {
        source.listFiles()?.forEach { file ->
            val existing = destination.findFile(file.name)
            if (file.isDirectory) {
                val directory = existing?.takeIf { it.isDirectory }
                    ?: destination.createDirectory(file.name)
                if (directory != null) {
                    copyLocalToTree(directory, file)
                }
            } else if (file.isFile) {
                val document = existing?.takeIf { it.isFile }
                    ?: destination.createFile("application/octet-stream", file.name)
                if (document != null) {
                    runCatching {
                        context.contentResolver.openOutputStream(document.uri, "wt")?.use { output ->
                            file.inputStream().use { input -> input.copyTo(output) }
                        }
                    }
                }
            }
        }
    }
}
