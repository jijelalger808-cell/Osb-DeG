package org.osb.scanner.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.osb.scanner.core.AppReport
import org.osb.scanner.core.CategoryCount
import org.osb.scanner.core.Coverage
import org.osb.scanner.core.HitsCodec
import org.osb.scanner.data.ScanDatabase
import org.osb.scanner.data.ScanEntity
import org.osb.scanner.scan.ScanRepository

data class ScanProgress(val done: Int, val total: Int, val label: String)

data class AppRow(
    val packageName: String,
    val label: String,
    val counts: List<CategoryCount>,
    val dexFiles: Int,
    val error: String?,
    val isSystem: Boolean,
    val coverage: Coverage,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ScanRepository(application, ScanDatabase.get(application).dao())

    private val _includeSystem = MutableStateFlow(false)
    val includeSystem: StateFlow<Boolean> = _includeSystem.asStateFlow()

    private val _progress = MutableStateFlow<ScanProgress?>(null)
    val progress: StateFlow<ScanProgress?> = _progress.asStateFlow()

    /** Apps with the most categories first; apps that failed to scan go last. */
    val rows: StateFlow<List<AppRow>> =
        combine(repository.observe(), _includeSystem) { entities, includeSystem ->
            entities.asSequence()
                .filter { includeSystem || !it.isSystem }
                .map { it.toRow() }
                .sortedWith(ROW_ORDER)
                .toList()
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var scanJob: Job? = null

    /** True from the moment a full rescan is requested until one scan finishes without being cancelled. */
    private var forcePending = false

    init {
        startScan(force = false)
    }

    fun rescan() = startScan(force = true)

    fun setIncludeSystem(value: Boolean) {
        if (_includeSystem.value == value) return
        _includeSystem.value = value
        startScan(force = false)
    }

    /** Current rows in the shape the exported report needs. */
    fun reportApps(): List<AppReport> =
        rows.value.map {
            AppReport(it.packageName, it.label, it.counts, it.error, it.coverage, it.isSystem)
        }

    private fun startScan(force: Boolean) {
        // A rescan that gets interrupted (by toggling system apps, say) must not be forgotten.
        if (force) forcePending = true
        val previous = scanJob
        scanJob = viewModelScope.launch {
            // Wait for the previous scan to stop so its cleanup cannot hide this scan's progress.
            previous?.cancelAndJoin()
            try {
                repository.scan(forcePending, _includeSystem.value) { done, total, label ->
                    _progress.value = ScanProgress(done, total, label)
                }
                forcePending = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Scan failed", e)
            } finally {
                _progress.value = null
            }
        }
    }

    private fun ScanEntity.toRow() = AppRow(
        packageName = packageName,
        label = appLabel,
        counts = HitsCodec.decode(hits),
        dexFiles = dexFilesScanned,
        error = error,
        isSystem = isSystem,
        coverage = Coverage.of(dexFilesScanned, !warnings.isNullOrEmpty(), error),
    )

    private companion object {
        const val TAG = "OSBScanner"

        val ROW_ORDER: Comparator<AppRow> = compareBy<AppRow>(
            { it.error != null },
            { -it.counts.size },
            { -it.counts.sumOf { c -> c.definedClasses + c.referencedOnlyTypes } },
            { it.label.lowercase() },
        )
    }
}
