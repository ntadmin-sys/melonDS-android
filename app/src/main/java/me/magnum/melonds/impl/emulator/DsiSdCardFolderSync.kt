package me.magnum.melonds.impl.emulator

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Bridges a user selected folder with the local directory used as the DSi SD card source.
 *
 * The emulator core only understands filesystem paths, so the selected folder is mirrored into
 * a private directory before the emulator starts and the changes are copied back when the
 * emulator is paused or stopped.
 *
 * A manifest of the previously synced files is kept so deletions can be propagated in both
 * directions without touching files that were never part of the sync.
 */
class DsiSdCardFolderSync(private val context: Context) {
    private val mutex = Mutex()
    private val localFolder = File(context.filesDir, "dsi_sd_sync")
    private val manifestFile = File(context.filesDir, "dsi_sd_sync_manifest.json")

    suspend fun importFolder(treeUri: Uri?): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (treeUri == null) {
                return@withContext false
            }

            runCatching {
                val tree = DocumentFile.fromTreeUri(context, treeUri) ?: return@runCatching false
                val syncedFiles = mutableSetOf<String>()

                if (localFolder.exists()) {
                    localFolder.deleteRecursively()
                }
                if (!localFolder.mkdirs() && !localFolder.isDirectory) {
                    return@runCatching false
                }

                copyTreeToLocal(tree, localFolder, "", syncedFiles)
                saveManifest(treeUri, syncedFiles)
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
                val previouslySynced = readManifest(treeUri)
                val syncedFiles = mutableSetOf<String>()

                copyLocalToTree(tree, localFolder, "", syncedFiles)

                // Files that disappeared from the SD card are removed from the synced folder.
                // Only files recorded in the manifest are deleted, so unrelated content is kept.
                (previouslySynced - syncedFiles).forEach { path ->
                    deleteFromTree(tree, path)
                }

                saveManifest(treeUri, syncedFiles)
                true
            }.getOrDefault(false)
        }
    }

    private fun copyTreeToLocal(source: DocumentFile, destination: File, relativePath: String, syncedFiles: MutableSet<String>) {
        source.listFiles().forEach { document ->
            val name = document.name ?: return@forEach
            if (name == "." || name == ".." || name.contains('/')) {
                return@forEach
            }

            val path = if (relativePath.isEmpty()) name else "$relativePath/$name"
            val target = File(destination, name)
            if (document.isDirectory) {
                target.mkdirs()
                copyTreeToLocal(document, target, path, syncedFiles)
            } else if (document.isFile) {
                runCatching {
                    context.contentResolver.openInputStream(document.uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                    syncedFiles.add(path)
                }
            }
        }
    }

    private fun copyLocalToTree(destination: DocumentFile, source: File, relativePath: String, syncedFiles: MutableSet<String>) {
        source.listFiles()?.forEach { file ->
            val path = if (relativePath.isEmpty()) file.name else "$relativePath/${file.name}"
            val existing = destination.findFile(file.name)
            if (file.isDirectory) {
                val directory = existing?.takeIf { it.isDirectory }
                    ?: destination.createDirectory(file.name)
                if (directory != null) {
                    copyLocalToTree(directory, file, path, syncedFiles)
                }
            } else if (file.isFile) {
                val document = existing?.takeIf { it.isFile }
                    ?: destination.createFile("application/octet-stream", file.name)
                if (document != null) {
                    runCatching {
                        context.contentResolver.openOutputStream(document.uri, "wt")?.use { output ->
                            file.inputStream().use { input -> input.copyTo(output) }
                        }
                        syncedFiles.add(path)
                    }
                }
            }
        }
    }

    private fun deleteFromTree(tree: DocumentFile, path: String) {
        val segments = path.split('/')
        var parent = tree
        val parents = mutableListOf<DocumentFile>()

        for (segment in segments.dropLast(1)) {
            val child = parent.findFile(segment)?.takeIf { it.isDirectory } ?: return
            parents.add(child)
            parent = child
        }

        parent.findFile(segments.last())?.delete()

        // Remove directories left empty by the deletion, deepest first
        for (directory in parents.asReversed()) {
            if (directory.listFiles().isNotEmpty()) break
            directory.delete()
        }
    }

    private fun readManifest(treeUri: Uri): Set<String> {
        val json = runCatching {
            if (!manifestFile.isFile) return emptySet()
            JSONObject(manifestFile.readText())
        }.getOrNull() ?: return emptySet()

        if (json.optString("uri") != treeUri.toString()) {
            return emptySet()
        }

        val files = json.optJSONArray("files") ?: return emptySet()
        return buildSet {
            for (index in 0 until files.length()) {
                files.optString(index).takeIf { it.isNotEmpty() }?.let { add(it) }
            }
        }
    }

    private fun saveManifest(treeUri: Uri, files: Set<String>) {
        runCatching {
            val json = JSONObject()
                .put("uri", treeUri.toString())
                .put("files", JSONArray(files.sorted()))
            manifestFile.writeText(json.toString())
        }
    }
}
