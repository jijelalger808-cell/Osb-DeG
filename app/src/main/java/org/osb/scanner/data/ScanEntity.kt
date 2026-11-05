package org.osb.scanner.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Last scan result of one installed app. Stored only on this device.
 * [hits] is the text produced by HitsCodec.
 */
@Entity(tableName = "scan_results")
data class ScanEntity(
    @PrimaryKey val packageName: String,
    val appLabel: String,
    val versionName: String?,
    val lastUpdateTime: Long,
    val isSystem: Boolean,
    val catalogVersion: Int,
    val dexFilesScanned: Int,
    val hits: String,
    val warnings: String?,
    val error: String?,
    val scannedAt: Long,
)

/** What decides whether a stored result is still valid. */
data class ScanFingerprint(
    val packageName: String,
    val lastUpdateTime: Long,
    val catalogVersion: Int,
)
