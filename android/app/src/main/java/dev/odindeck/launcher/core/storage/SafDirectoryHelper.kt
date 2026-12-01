package dev.odindeck.launcher.core.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileInputStream
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

data class SafEntry(
    val documentId: String,
    val uri: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
) {
    val isDirectory: Boolean
        get() = mimeType == DocumentsContract.Document.MIME_TYPE_DIR
}

/**
 * Least-privilege Android Storage Access Framework (SAF) helper.
 * Uses single-IPC ContentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(...))
 * rather than slow per-file DocumentFile.listFiles() IPC calls.
 */
@Singleton
class SafDirectoryHelper
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        fun persistTreePermission(treeUri: Uri) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching {
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
            }
        }

        fun hasPersistedPermission(treeUriString: String?): Boolean {
            if (treeUriString.isNullOrBlank()) return false
            val target = Uri.parse(treeUriString)
            return context.contentResolver.persistedUriPermissions.any { perm ->
                perm.uri == target && perm.isReadPermission
            }
        }

        fun resolveTreeDisplayName(treeUri: Uri): String {
            val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            if (!docId.isNullOrBlank()) {
                val cleaned = docId.substringAfter(':', docId).trim('/')
                if (cleaned.isNotBlank()) return cleaned
            }
            return treeUri.lastPathSegment?.substringAfter(':', treeUri.lastPathSegment.orEmpty()).orEmpty()
        }

        /**
         * Single-IPC directory listing for a SAF tree or subdirectory document ID.
         */
        fun listChildren(
            treeUri: Uri,
            parentDocumentId: String? = null,
        ): List<SafEntry> {
            val parentId =
                parentDocumentId ?: runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                    ?: return emptyList()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
            val projection =
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                )
            val results = mutableListOf<SafEntry>()
            runCatching {
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                    val modIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    while (cursor.moveToNext()) {
                        val docId = cursor.getString(idIdx) ?: continue
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        results.add(
                            SafEntry(
                                documentId = docId,
                                uri = docUri.toString(),
                                name = cursor.getString(nameIdx).orEmpty(),
                                mimeType = cursor.getString(mimeIdx).orEmpty(),
                                sizeBytes = if (cursor.isNull(sizeIdx)) 0L else cursor.getLong(sizeIdx),
                                lastModifiedMs = if (cursor.isNull(modIdx)) 0L else cursor.getLong(modIdx),
                            ),
                        )
                    }
                }
            }
            return results
        }

        fun findOrCreateSubfolder(
            treeUri: Uri,
            folderName: String,
            parentDocumentId: String? = null,
        ): String? {
            val safeFolder = folderName.trim().trim('/')
            val parentId =
                parentDocumentId ?: runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                    ?: return null
            if (safeFolder.isEmpty()) return parentId

            val existing =
                listChildren(treeUri, parentId)
                    .firstOrNull { it.isDirectory && it.name.equals(safeFolder, ignoreCase = true) }
            if (existing != null) return existing.documentId

            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentId)
            val created =
                runCatching {
                    DocumentsContract.createDocument(
                        context.contentResolver,
                        parentUri,
                        DocumentsContract.Document.MIME_TYPE_DIR,
                        safeFolder,
                    )
                }.getOrNull() ?: return null
            return runCatching { DocumentsContract.getDocumentId(created) }.getOrNull()
        }

        /**
         * Streams a finished staged file into `<treeUri>/<subfolderName>/<targetFileName>` (or flat when subfolderName is null)
         * and returns the persisted `content://` document URI string.
         */
        fun copyFileToSaf(
            treeUri: Uri,
            subfolderName: String?,
            sourceFile: File,
            targetFileName: String = sourceFile.name,
            mimeType: String = "application/octet-stream",
        ): Result<String> =
            runCatching {
                val parentDocId =
                    if (subfolderName.isNullOrBlank()) {
                        DocumentsContract.getTreeDocumentId(treeUri)
                    } else {
                        findOrCreateSubfolder(treeUri, subfolderName)
                            ?: error("Could not create subfolder '$subfolderName' in selected SAF folder.")
                    }
                // Replace existing file with same display name cleanly
                listChildren(treeUri, parentDocId)
                    .firstOrNull { !it.isDirectory && it.name.equals(targetFileName, ignoreCase = true) }
                    ?.let { existing ->
                        runCatching { DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(existing.uri)) }
                    }

                val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
                val createdUri =
                    DocumentsContract.createDocument(
                        context.contentResolver,
                        parentDocUri,
                        mimeType,
                        targetFileName,
                    ) ?: error("Could not create document '$targetFileName' in SAF folder.")

                context.contentResolver.openOutputStream(createdUri, "w")?.use { output ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(output, bufferSize = COPY_BUFFER_SIZE)
                    }
                } ?: error("Failed opening SAF output stream for '$targetFileName'.")

                createdUri.toString()
            }

        fun deleteDocument(uriOrPath: String): Boolean {
            if (uriOrPath.startsWith("content://", ignoreCase = true)) {
                return runCatching {
                    DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(uriOrPath))
                }.getOrDefault(false)
            }
            val file = File(uriOrPath)
            return if (file.exists()) file.deleteRecursively() else true
        }

        fun stagingDirForTask(taskId: String): File = File(File(context.filesDir, "download_staging"), taskId).apply { mkdirs() }

        companion object {
            private const val COPY_BUFFER_SIZE = 64 * 1024

            /**
             * RFC 3986 path-segment URL encoder safe for both Android runtime and JVM unit tests.
             * Properly encodes spaces as `%20`, `#` as `%23`, etc. so RomM content URLs never break.
             */
            fun encodeUrlPathSegment(segment: String): String =
                URLEncoder
                    .encode(segment, "UTF-8")
                    .replace("+", "%20")
                    .replace("%21", "!")
                    .replace("%27", "'")
                    .replace("%28", "(")
                    .replace("%29", ")")
                    .replace("%7E", "~")
        }
    }
