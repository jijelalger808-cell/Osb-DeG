package org.osb.scanner.scan

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.osb.scanner.core.ApkScanner
import org.osb.scanner.core.GmsCatalog
import org.osb.scanner.core.HitsCodec
import org.osb.scanner.core.ScanOutcome
import org.osb.scanner.data.ScanDao
import org.osb.scanner.data.ScanEntity
import java.io.File

/**
 * Lists installed apps, scans the ones whose stored result is missing or out of date,
 * and keeps results in the local database. Nothing leaves the device.
 */
class ScanRepository(
    private val context: Context,
    private val dao: ScanDao,
) {

    fun observe(): Flow<List<ScanEntity>> = dao.observeAll()

    /**
     * @param force rescan every app in scope, even if its stored result is still valid
     * @param includeSystem also scan apps that ship with, or were updated over, the system image
     * @param onProgress called from a background thread before each app and once at the end
     */
    suspend fun scan(
        force: Boolean,
        includeSystem: Boolean,
        onProgress: (done: Int, total: Int, label: String) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val installed = installedPackages(pm).filter { it.packageName != context.packageName }
        val installedNames = installed.mapTo(HashSet()) { it.packageName }
        val known = dao.fingerprints().associateBy { it.packageName }

        // Forget apps that are no longer installed.
        for (name in known.keys) {
            if (name !in installedNames) dao.delete(name)
        }

        val catalogVersion = GmsCatalog.default.version
        val todo = installed.filter { info ->
            val appInfo = info.applicationInfo ?: return@filter false
            if (!includeSystem && isSystemApp(appInfo)) return@filter false
            val stored = known[info.packageName]
            force ||
                stored == null ||
                stored.lastUpdateTime != info.lastUpdateTime ||
                stored.catalogVersion != catalogVersion
        }

        todo.forEachIndexed { index, info ->
            ensureActive()
            val appInfo = info.applicationInfo ?: return@forEachIndexed
            val label = appInfo.loadLabel(pm).toString()
            onProgress(index, todo.size, label)
            dao.upsert(scanOne(info, appInfo, label, catalogVersion))
        }
        onProgress(todo.size, todo.size, "")
    }

    private fun scanOne(
        info: PackageInfo,
        appInfo: ApplicationInfo,
        label: String,
        catalogVersion: Int,
    ): ScanEntity {
        val files = ArrayList<File>()
        appInfo.sourceDir?.let { files += File(it) }
        appInfo.splitSourceDirs?.forEach { files += File(it) }

        val outcome = try {
            ApkScanner.scan(files)
        } catch (e: Exception) {
            ScanOutcome(0, emptyList(), emptyList(), e.message ?: e.javaClass.simpleName)
        }

        return ScanEntity(
            packageName = info.packageName,
            appLabel = label,
            versionName = info.versionName,
            lastUpdateTime = info.lastUpdateTime,
            isSystem = isSystemApp(appInfo),
            catalogVersion = catalogVersion,
            dexFilesScanned = outcome.dexFilesScanned,
            hits = HitsCodec.encode(outcome.counts),
            warnings = outcome.warnings.takeIf { it.isNotEmpty() }?.joinToString("\n"),
            error = outcome.error,
            scannedAt = System.currentTimeMillis(),
        )
    }

    private fun isSystemApp(appInfo: ApplicationInfo): Boolean =
        appInfo.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0

    private fun installedPackages(pm: PackageManager): List<PackageInfo> =
        if (Build.VERSION.SDK_INT >= 33) installedPackagesApi33(pm) else installedPackagesLegacy(pm)

    private fun installedPackagesApi33(pm: PackageManager): List<PackageInfo> =
        pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))

    @Suppress("DEPRECATION")
    private fun installedPackagesLegacy(pm: PackageManager): List<PackageInfo> =
        pm.getInstalledPackages(0)
}
