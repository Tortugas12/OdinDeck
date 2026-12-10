package dev.odindeck.launcher.data.drivers

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.storage.RootLibsuAdapter
import dev.odindeck.launcher.core.storage.ShizukuAdapter
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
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
                if (!downloadedZip.exists()) {
                    return@withContext DriverInstallResult.Failure("Downloaded zip missing: ${downloadedZip.name}")
                }
                val prefs = prefsRepo.observePreferences().first()
                val useRoot = rootAdapter.isAvailable()
                val useShizuku = !useRoot && shizukuAdapter.isAvailable()

                if (shouldUseSafFallback(useRoot, useShizuku)) {
                    val savedSaf = exportToSafOrDownloads(downloadedZip, release.assetName, prefs.gpuDriverSafTreeUri)
                    if (!savedSaf) {
                        return@withContext DriverInstallResult.Failure("Failed to export driver zip to Drivers/")
                    }
                    return@withContext DriverInstallResult.SafFallbackRequired(
                        safFileName = release.assetName,
                        safUri = prefs.gpuDriverSafTreeUri,
                        targetEmulator = targets.firstOrNull(),
                    )
                }

                val bytes = downloadedZip.readBytes()
                val rollbackFile = cacheRollbackCopy(release, bytes)
                val injectedPackages = mutableListOf<String>()
                val newRecords = mutableListOf<GpuDriverInstallRecord>()
                val extRoot = Environment.getExternalStorageDirectory().absolutePath

                for (target in targets) {
                    val pkg = resolveInstalledPackage(target) ?: continue
                    val destPath = "$extRoot/Android/data/$pkg/files/${target.relativeDriverDir}/${release.assetName}"
                    val written =
                        if (useRoot) {
                            rootAdapter.writeBytesAtomically(destPath, bytes)
                        } else {
                            shizukuAdapter.writeBytesAtomically(destPath, bytes)
                        }
                    if (written) {
                        injectedPackages += pkg
                        newRecords +=
                            GpuDriverInstallRecord(
                                releaseId = release.id,
                                feedId = release.feedId,
                                assetName = release.assetName,
                                tagName = release.tagName,
                                targetEmulatorPackage = pkg,
                                installedPath = destPath,
                                rollbackZipPath = rollbackFile?.absolutePath,
                                installedAtEpochMs = System.currentTimeMillis(),
                            )
                    }
                }

                if (injectedPackages.isEmpty()) {
                    return@withContext DriverInstallResult.Failure("Could not write driver to selected emulators")
                }

                saveInstallHistory(getInstallHistory() + newRecords)
                pruneOldDownloads(DEFAULT_KEEP_PER_FEED)
                DriverInstallResult.Installed(injectedPackages, rollbackFile?.absolutePath)
            }

        suspend fun uninstallRecord(record: GpuDriverInstallRecord): Boolean =
            withContext(Dispatchers.IO) {
                val removed =
                    runCatching {
                        val direct = File(record.installedPath)
                        if (direct.exists()) direct.delete() else true
                    }.getOrDefault(false)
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
                if (!rollbackFile.exists()) return@withContext false
                val bytes = rollbackFile.readBytes()
                when {
                    rootAdapter.isAvailable() -> rootAdapter.writeBytesAtomically(record.installedPath, bytes)
                    shizukuAdapter.isAvailable() -> shizukuAdapter.writeBytesAtomically(record.installedPath, bytes)
                    else -> false
                }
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

        private fun exportToSafOrDownloads(
            sourceZip: File,
            assetName: String,
            safTreeUri: String?,
        ): Boolean {
            if (!safTreeUri.isNullOrBlank()) {
                val exported =
                    runCatching {
                        val treeUri = Uri.parse(safTreeUri)
                        val docId = DocumentsContract.getTreeDocumentId(treeUri) ?: return false
                        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        val createdUri =
                            DocumentsContract.createDocument(
                                context.contentResolver,
                                parentUri,
                                "application/zip",
                                assetName,
                            ) ?: return false
                        context.contentResolver.openOutputStream(createdUri)?.use { out ->
                            sourceZip.inputStream().use { input -> input.copyTo(out) }
                        } ?: return false
                        true
                    }.getOrDefault(false)
                if (exported) return true
            }
            return runCatching {
                val fallbackDir = context.getExternalFilesDir("Drivers") ?: File(context.filesDir, "Drivers")
                fallbackDir.mkdirs()
                sourceZip.copyTo(File(fallbackDir, assetName), overwrite = true)
                true
            }.getOrDefault(false)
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
            private const val DRIVER_CACHE_DIR = "gpu_drivers"

            fun shouldUseSafFallback(
                hasRoot: Boolean,
                hasShizuku: Boolean,
            ): Boolean = !hasRoot && !hasShizuku
        }
    }
