package dev.odindeck.launcher.data.drivers

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import com.topjohnwu.superuser.Shell
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.storage.RootLibsuAdapter
import dev.odindeck.launcher.core.storage.ShizukuAdapter
import dev.odindeck.launcher.core.storage.deleteRecursively
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GpuDriverInstaller
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val rootAdapter: RootLibsuAdapter,
        private val shizukuAdapter: ShizukuAdapter,
        private val prefsRepo: ThemePackRepository,
        private val json: Json,
    ) {
        fun detectInstalledTargets(): List<EmulatorDriverTarget> {
            val pm = context.packageManager
            return GpuDriverDefaults.EMULATOR_TARGETS.filter { target ->
                target.packageNames.any { pkg -> isPackageInstalled(pm, pkg) }
            }
        }

        fun hasPrivilegedAccess(): Boolean = rootAdapter.isAvailable() || shizukuAdapter.isAvailable()

        suspend fun getInstallHistory(): List<GpuDriverInstallRecord> {
            val raw = prefsRepo.observePreferences().first().gpuDriverHistoryJson
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                json.decodeFromString(ListSerializer(GpuDriverInstallRecord.serializer()), raw)
            }.getOrDefault(emptyList())
        }

        suspend fun installDriver(
            release: GpuDriverRelease,
            downloadedZip: File,
            targets: List<EmulatorDriverTarget>,
        ): DriverInstallResult =
            withContext(Dispatchers.IO) {
                val validationError = checkZipReady(downloadedZip)
                if (validationError != null) {
                    return@withContext DriverInstallResult.Failure(validationError)
                }
                val prefs = prefsRepo.observePreferences().first()
                val useRoot = rootAdapter.isAvailable()
                val useShizuku = !useRoot && shizukuAdapter.isAvailable()

                val directResult =
                    if (shouldUseSafFallback(useRoot, useShizuku)) {
                        null
                    } else {
                        installToPrivilegedTargets(release, downloadedZip, targets, useRoot)
                    }

                if (directResult != null && (directResult !is DriverInstallResult.Failure || useRoot)) {
                    directResult
                } else {
                    val exportedPath =
                        exportToSafOrDownloads(downloadedZip, release.assetName, prefs.gpuDriverSafTreeUri)
                            ?: return@withContext DriverInstallResult.Failure("Failed to export driver zip to Drivers/")
                    recordSafExport(release, exportedPath)
                    DriverInstallResult.SafFallbackRequired(
                        safFileName = release.assetName,
                        safUri = prefs.gpuDriverSafTreeUri,
                        targetEmulator = targets.firstOrNull(),
                    )
                }
            }

        suspend fun downloadToDriversFolder(
            release: GpuDriverRelease,
            downloadedZip: File,
        ): DriverInstallResult =
            withContext(Dispatchers.IO) {
                val validationError = checkZipReady(downloadedZip)
                if (validationError != null) {
                    return@withContext DriverInstallResult.Failure(validationError)
                }
                val prefs = prefsRepo.observePreferences().first()
                val exportedPath =
                    exportToSafOrDownloads(downloadedZip, release.assetName, prefs.gpuDriverSafTreeUri)
                        ?: return@withContext DriverInstallResult.Failure("Failed to export driver zip to Drivers/")
                recordSafExport(release, exportedPath)
                DriverInstallResult.DownloadedToFolder(
                    safFileName = release.assetName,
                    safUri = prefs.gpuDriverSafTreeUri,
                    installedEmulators = detectInstalledTargets(),
                )
            }

        suspend fun uninstallRecord(record: GpuDriverInstallRecord): Boolean =
            withContext(Dispatchers.IO) {
                val removed =
                    when {
                        record.installedPath.startsWith("content://") ->
                            runCatching {
                                DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(record.installedPath))
                            }.getOrDefault(false)
                        record.installedPath.contains("/Android/data/") && rootAdapter.isAvailable() ->
                            runCatching {
                                val escaped = record.installedPath.replace("'", "'\\''")
                                Shell.cmd("rm -rf '$escaped'").exec().isSuccess
                            }.getOrDefault(false)
                        record.installedPath.contains("/Android/data/") && shizukuAdapter.isAvailable() ->
                            shizukuAdapter.deleteRecursively(record.installedPath)
                        else ->
                            runCatching {
                                val direct = File(record.installedPath)
                                if (direct.exists()) direct.deleteRecursively() else true
                            }.getOrDefault(false)
                    }
                val updated =
                    getInstallHistory().filterNot {
                        it.releaseId == record.releaseId && it.targetEmulatorPackage == record.targetEmulatorPackage
                    }
                saveInstallHistory(updated)
                removed
            }

        suspend fun rollbackRecord(record: GpuDriverInstallRecord): Boolean =
            withContext(Dispatchers.IO) {
                val rollbackPath = record.rollbackZipPath ?: return@withContext false
                val rollbackFile = File(rollbackPath)
                if (!rollbackFile.exists() || !validateDriverZip(rollbackFile)) return@withContext false
                val useRoot = rootAdapter.isAvailable()
                val useShizuku = !useRoot && shizukuAdapter.isAvailable()
                if (!useRoot && !useShizuku) return@withContext false
                val useDirectFs = !record.installedPath.contains("/Android/data/")
                extractAndWriteToDir(rollbackFile, record.installedPath, useDirectFs, useRoot)
            }

        fun pruneOldDownloads(
            keepPerFeed: Int = DEFAULT_KEEP_PER_FEED,
            rootDir: File = File(context.filesDir, DRIVER_CACHE_DIR),
        ): Int {
            if (!rootDir.exists() || keepPerFeed < 0) return 0
            var deletedCount = 0
            val feedDirs = rootDir.listFiles { file -> file.isDirectory } ?: return 0
            for (feedDir in feedDirs) {
                val zips =
                    feedDir
                        .listFiles { file -> file.isFile && file.extension.equals("zip", ignoreCase = true) }
                        ?.sortedByDescending { it.lastModified() }
                        ?: continue
                zips.drop(keepPerFeed).forEach { stale ->
                    if (stale.delete()) deletedCount++
                }
            }
            return deletedCount
        }

        private suspend fun installToPrivilegedTargets(
            release: GpuDriverRelease,
            downloadedZip: File,
            targets: List<EmulatorDriverTarget>,
            useRoot: Boolean,
        ): DriverInstallResult {
            val rollbackFile = cacheRollbackCopy(release, downloadedZip.readBytes())
            val injectedPackages = mutableListOf<String>()
            val newRecords = mutableListOf<GpuDriverInstallRecord>()
            val extRoot = Environment.getExternalStorageDirectory().absolutePath
            val driverSlug = buildDriverSlug(release.assetName)

            for (target in targets) {
                val pkg = resolveInstalledPackage(target) ?: continue
                val destDir = resolveTargetDriverDir(extRoot, pkg, target, driverSlug)
                val written = extractAndWriteToDir(downloadedZip, destDir, target.useExternalStorageRoot, useRoot)
                if (written) {
                    injectedPackages += pkg
                    newRecords +=
                        GpuDriverInstallRecord(
                            releaseId = release.id,
                            feedId = release.feedId,
                            assetName = release.assetName,
                            tagName = release.tagName,
                            targetEmulatorPackage = pkg,
                            installedPath = destDir,
                            rollbackZipPath = rollbackFile?.absolutePath,
                            installedAtEpochMs = System.currentTimeMillis(),
                        )
                }
            }

            if (injectedPackages.isEmpty()) {
                return DriverInstallResult.Failure("Could not write driver to selected emulators")
            }

            saveInstallHistory(getInstallHistory() + newRecords)
            pruneOldDownloads(DEFAULT_KEEP_PER_FEED)
            return DriverInstallResult.Installed(injectedPackages, rollbackFile?.absolutePath)
        }

        private fun extractAndWriteToDir(
            zipFile: File,
            destDir: String,
            useExternalStorageRoot: Boolean,
            useRoot: Boolean,
        ): Boolean {
            val tempDir = File(context.cacheDir, "gpu_extract_${System.nanoTime()}").apply { mkdirs() }
            return try {
                val extractedFiles = extractZipToDir(zipFile, tempDir)
                if (extractedFiles.isEmpty()) return false
                extractedFiles.all { (relativeName, file) ->
                    val destPath = "$destDir/$relativeName"
                    val bytes = file.readBytes()
                    if (useExternalStorageRoot) {
                        writeDirectly(destPath, bytes) || writePrivileged(destPath, bytes, useRoot)
                    } else {
                        writePrivileged(destPath, bytes, useRoot)
                    }
                }
            } finally {
                tempDir.deleteRecursively()
            }
        }

        private fun writeDirectly(
            destPath: String,
            bytes: ByteArray,
        ): Boolean =
            runCatching {
                val outFile = File(destPath)
                outFile.parentFile?.mkdirs()
                outFile.writeBytes(bytes)
                true
            }.getOrDefault(false)

        private fun writePrivileged(
            destPath: String,
            bytes: ByteArray,
            useRoot: Boolean,
        ): Boolean =
            if (useRoot) {
                rootAdapter.writeBytesAtomically(destPath, bytes)
            } else {
                shizukuAdapter.writeBytesAtomically(destPath, bytes)
            }

        private suspend fun recordSafExport(
            release: GpuDriverRelease,
            exportedPath: String,
        ) {
            val record =
                GpuDriverInstallRecord(
                    releaseId = release.id,
                    feedId = release.feedId,
                    assetName = release.assetName,
                    tagName = release.tagName,
                    targetEmulatorPackage = SAF_TARGET_PACKAGE,
                    installedPath = exportedPath,
                    rollbackZipPath = null,
                    installedAtEpochMs = System.currentTimeMillis(),
                )
            saveInstallHistory(getInstallHistory() + record)
        }

        private fun checkZipReady(downloadedZip: File): String? =
            when {
                !downloadedZip.exists() -> "Downloaded zip missing: ${downloadedZip.name}"
                !validateDriverZip(downloadedZip) -> "Invalid driver archive: missing meta.json or .so"
                else -> null
            }

        private fun exportToSafOrDownloads(
            sourceZip: File,
            assetName: String,
            safTreeUri: String?,
        ): String? {
            if (!safTreeUri.isNullOrBlank()) {
                val createdUri =
                    runCatching {
                        val treeUri = Uri.parse(safTreeUri)
                        val docId = DocumentsContract.getTreeDocumentId(treeUri) ?: return null
                        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        val docUri =
                            DocumentsContract.createDocument(
                                context.contentResolver,
                                parentUri,
                                "application/zip",
                                assetName,
                            ) ?: return null
                        context.contentResolver.openOutputStream(docUri)?.use { out ->
                            sourceZip.inputStream().use { input -> input.copyTo(out) }
                        } ?: return null
                        docUri.toString()
                    }.getOrNull()
                if (createdUri != null) return createdUri
            }
            return runCatching {
                val fallbackDir = context.getExternalFilesDir("Drivers") ?: File(context.filesDir, "Drivers")
                fallbackDir.mkdirs()
                val outFile = File(fallbackDir, assetName)
                sourceZip.copyTo(outFile, overwrite = true)
                outFile.absolutePath
            }.getOrNull()
        }

        private fun cacheRollbackCopy(
            release: GpuDriverRelease,
            bytes: ByteArray,
        ): File? =
            runCatching {
                val dir = File(context.filesDir, "$DRIVER_CACHE_DIR/${release.feedId}")
                dir.mkdirs()
                val out = File(dir, release.assetName)
                out.writeBytes(bytes)
                out
            }.getOrNull()

        private suspend fun saveInstallHistory(history: List<GpuDriverInstallRecord>) {
            val encoded = json.encodeToString(ListSerializer(GpuDriverInstallRecord.serializer()), history)
            prefsRepo.updatePreferences { it.copy(gpuDriverHistoryJson = encoded) }
        }

        private fun resolveInstalledPackage(target: EmulatorDriverTarget): String? {
            val pm = context.packageManager
            return target.packageNames.firstOrNull { isPackageInstalled(pm, it) }
        }

        private fun isPackageInstalled(
            pm: PackageManager,
            packageName: String,
        ): Boolean =
            runCatching {
                pm.getPackageInfo(packageName, 0)
                true
            }.getOrDefault(false)

        companion object {
            const val DEFAULT_KEEP_PER_FEED = 3
            const val SAF_TARGET_PACKAGE = "saf:drivers"
            private const val DRIVER_CACHE_DIR = "gpu_drivers"
            private val ZIP_SUFFIX_REGEX = Regex("\\.zip$", RegexOption.IGNORE_CASE)
            private val SLUG_NON_ALNUM_REGEX = Regex("[^A-Za-z0-9]+")

            fun shouldUseSafFallback(
                hasRoot: Boolean,
                hasShizuku: Boolean,
            ): Boolean = !hasRoot && !hasShizuku

            fun buildDriverSlug(assetName: String): String {
                val stripped = assetName.replace(ZIP_SUFFIX_REGEX, "")
                val slug = stripped.replace(SLUG_NON_ALNUM_REGEX, "_").trim('_')
                return slug.ifEmpty { "driver" }
            }

            fun resolveTargetDriverDir(
                extRoot: String,
                packageName: String,
                target: EmulatorDriverTarget,
                driverSlug: String,
            ): String =
                if (target.useExternalStorageRoot) {
                    "$extRoot/${target.relativeDriverDir}/$driverSlug"
                } else {
                    "$extRoot/Android/data/$packageName/files/${target.relativeDriverDir}/$driverSlug"
                }

            fun validateDriverZip(zipFile: File): Boolean {
                if (!zipFile.exists() || !zipFile.isFile) return false
                return runCatching {
                    var hasValidEntry = false
                    ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
                        while (true) {
                            val entry = zis.nextEntry ?: break
                            val normalized = entry.name.replace('\\', '/')
                            if (normalized.contains("..") || normalized.startsWith("/")) {
                                return@runCatching false
                            }
                            if (!entry.isDirectory) {
                                val baseName = normalized.substringAfterLast('/')
                                if (baseName.equals("meta.json", ignoreCase = true) ||
                                    baseName.endsWith(".so", ignoreCase = true)
                                ) {
                                    hasValidEntry = true
                                }
                            }
                            zis.closeEntry()
                        }
                    }
                    hasValidEntry
                }.getOrDefault(false)
            }

            private fun extractZipToDir(
                zipFile: File,
                destDir: File,
            ): List<Pair<String, File>> {
                val extracted = mutableListOf<Pair<String, File>>()
                ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val normalized = entry.name.replace('\\', '/').trimStart('/')
                        if (!entry.isDirectory && !normalized.contains("..") && normalized.isNotBlank()) {
                            val outFile = File(destDir, normalized)
                            outFile.parentFile?.mkdirs()
                            outFile.writeBytes(zis.readBytes())
                            extracted += normalized to outFile
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
                return extracted
            }
        }
    }
