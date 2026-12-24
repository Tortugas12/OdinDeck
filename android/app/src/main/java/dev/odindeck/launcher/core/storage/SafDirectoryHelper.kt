package dev.odindeck.launcher.core.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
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

            return createSubfolderDocument(treeUri, parentId, safeFolder)
        }

        /**
         * Resolves or creates a platform subfolder while reusing existing alias folders
         * (e.g., reusing `gc/` when `ngc` is requested). Creates `canonicalSlug` only if absent.
         */
        fun findOrCreateCanonicalSubfolder(
            treeUri: Uri,
            rawSlug: String,
            parentDocumentId: String? = null,
        ): String? {
            val safeRaw = rawSlug.trim().trim('/')
            val parentId =
                parentDocumentId ?: runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                    ?: return null
            if (safeRaw.isEmpty()) return parentId

            val matched = resolveMatchingSubfolder(listChildren(treeUri, parentId), safeRaw)
            if (matched != null) return matched.documentId

            val canonicalName = PlatformCanonicalizer.canonicalSlug(safeRaw).ifBlank { safeRaw }
            return createSubfolderDocument(treeUri, parentId, canonicalName)
        }

        fun openOrCreateChildDocument(
            treeUri: Uri,
            parentDocumentId: String,
            fileName: String,
            mimeType: String = "application/octet-stream",
            reuseExisting: Boolean = false,
        ): SafEntry? {
            val existing =
                listChildren(treeUri, parentDocumentId)
                    .firstOrNull { !it.isDirectory && it.name.equals(fileName, ignoreCase = true) }
            if (existing != null && reuseExisting) {
                return existing
            }
            if (existing != null) {
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(existing.uri)) }
            }
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocumentId)
            val createdUri =
                runCatching {
                    DocumentsContract.createDocument(
                        context.contentResolver,
                        parentDocUri,
                        mimeType,
                        fileName,
                    )
                }.getOrNull() ?: return null
            val createdDocId = runCatching { DocumentsContract.getDocumentId(createdUri) }.getOrNull() ?: return null
            return SafEntry(
                documentId = createdDocId,
                uri = createdUri.toString(),
                name = fileName,
                mimeType = mimeType,
                sizeBytes = 0L,
                lastModifiedMs = System.currentTimeMillis(),
            )
        }

        fun openOutputStream(
            documentUri: Uri,
            mode: String,
        ): OutputStream? = runCatching { context.contentResolver.openOutputStream(documentUri, mode) }.getOrNull()

        fun openFileDescriptor(
            documentUri: Uri,
            mode: String,
        ): android.os.ParcelFileDescriptor? =
            runCatching { context.contentResolver.openFileDescriptor(documentUri, mode) }.getOrNull()

        fun openInputStream(documentUri: Uri): InputStream? =
            runCatching { context.contentResolver.openInputStream(documentUri) }.getOrNull()

        fun documentExists(uriString: String): Boolean {
            if (uriString.isBlank()) return false
            if (!uriString.startsWith("content://", ignoreCase = true)) {
                return File(uriString).exists()
            }
            return runCatching {
                context.contentResolver
                    .query(
                        Uri.parse(uriString),
                        arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                        null,
                        null,
                        null,
                    )?.use { it.moveToFirst() } ?: false
            }.getOrDefault(false)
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
                        findOrCreateCanonicalSubfolder(treeUri, subfolderName)
                            ?: error("Could not create subfolder '$subfolderName' in selected SAF folder.")
                    }
                val created =
                    openOrCreateChildDocument(
                        treeUri = treeUri,
                        parentDocumentId = parentDocId,
                        fileName = targetFileName,
                        mimeType = mimeType,
                        reuseExisting = false,
                    ) ?: error("Could not create document '$targetFileName' in SAF folder.")

                openOutputStream(Uri.parse(created.uri), "w")?.use { output ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(output, bufferSize = COPY_BUFFER_SIZE)
                    }
                } ?: error("Failed opening SAF output stream for '$targetFileName'.")

                created.uri
            }

        /**
         * Copies every extracted file from `sourceDir` into `<treeUri>/<canonicalPlatformFolder>/<gameFolderName>/`,
         * preserving multi-disc `.chd`/`.bin`/`.cue` + `.m3u` layouts, and returns the primary file's `content://` URI.
         */
        fun copyDirectoryToSaf(
            treeUri: Uri,
            platformSlug: String,
            gameFolderName: String,
            sourceDir: File,
            primaryFileName: String,
        ): Result<String> =
            runCatching {
                val platformDocId =
                    findOrCreateCanonicalSubfolder(treeUri, platformSlug)
                        ?: error("Could not resolve platform subfolder '$platformSlug' in SAF folder.")
                val gameDocId =
                    findOrCreateSubfolder(treeUri, gameFolderName, platformDocId)
                        ?: error("Could not create game subfolder '$gameFolderName' in SAF folder.")

                val files = sourceDir.walkTopDown().filter { it.isFile }.toList()
                require(files.isNotEmpty()) { "Extracted directory '${sourceDir.name}' contains no files." }

                var primaryUri: String? = null
                var largestUri: String? = null
                var largestSize = -1L

                for (file in files) {
                    val parentDocId = resolveNestedParentDocId(treeUri, gameDocId, sourceDir, file)
                    val entry =
                        openOrCreateChildDocument(
                            treeUri = treeUri,
                            parentDocumentId = parentDocId,
                            fileName = file.name,
                            reuseExisting = false,
                        ) ?: error("Could not create SAF document '${file.name}'.")

                    openOutputStream(Uri.parse(entry.uri), "w")?.use { output ->
                        FileInputStream(file).use { input ->
                            input.copyTo(output, bufferSize = COPY_BUFFER_SIZE)
                        }
                    } ?: error("Failed opening SAF output stream for '${file.name}'.")

                    if (file.name.equals(primaryFileName, ignoreCase = true)) {
                        primaryUri = entry.uri
                    }
                    if (file.length() > largestSize) {
                        largestSize = file.length()
                        largestUri = entry.uri
                    }
                }
                primaryUri ?: largestUri ?: error("Failed to copy extracted files into SAF folder.")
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

        private fun createSubfolderDocument(
            treeUri: Uri,
            parentId: String,
            folderName: String,
        ): String? {
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentId)
            val created =
                runCatching {
                    DocumentsContract.createDocument(
                        context.contentResolver,
                        parentUri,
                        DocumentsContract.Document.MIME_TYPE_DIR,
                        folderName,
                    )
                }.getOrNull() ?: return null
            return runCatching { DocumentsContract.getDocumentId(created) }.getOrNull()
        }

        private fun resolveNestedParentDocId(
            treeUri: Uri,
            rootGameDocId: String,
            sourceDir: File,
            file: File,
        ): String {
            val relParent =
                file.parentFile
                    ?.relativeTo(sourceDir)
                    ?.path
                    .orEmpty()
            if (relParent.isBlank() || relParent == ".") return rootGameDocId
            var currentDocId = rootGameDocId
            for (segment in relParent.split(File.separatorChar).filter { it.isNotBlank() }) {
                currentDocId = findOrCreateSubfolder(treeUri, segment, currentDocId)
                    ?: error("Could not create nested SAF folder '$segment'.")
            }
            return currentDocId
        }

        companion object {
            private const val COPY_BUFFER_SIZE = 64 * 1024

            fun resolveMatchingSubfolder(
                children: List<SafEntry>,
                rawSlug: String,
            ): SafEntry? {
                val safeRaw = rawSlug.trim().trim('/')
                if (safeRaw.isEmpty()) return null
                val exact = children.firstOrNull { it.isDirectory && it.name.equals(safeRaw, ignoreCase = true) }
                if (exact != null) return exact
                val canonical = PlatformCanonicalizer.canonicalSlug(safeRaw)
                return children.firstOrNull {
                    it.isDirectory && PlatformCanonicalizer.canonicalSlug(it.name) == canonical
                }
            }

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
