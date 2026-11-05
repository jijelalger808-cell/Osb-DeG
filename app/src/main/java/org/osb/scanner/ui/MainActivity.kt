package org.osb.scanner.ui

import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import org.osb.scanner.BuildConfig
import org.osb.scanner.R
import org.osb.scanner.core.DependencyIndex
import org.osb.scanner.core.GmsCatalog
import org.osb.scanner.core.ReportBuilder
import org.osb.scanner.databinding.ActivityMainBinding
import java.io.IOException
import java.time.LocalDate

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val viewModel: MainViewModel by viewModels()

    private val summaryAdapter = SummaryAdapter()
    private val appAdapter = AppAdapter()

    /** Report text waiting for the user to pick where to save it. */
    private var pendingReport: String? = null

    private val createReport = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) writeReport(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Android 15 draws apps edge to edge; keep the toolbar and list clear of the system bars.
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        setSupportActionBar(binding.toolbar)
        binding.list.layoutManager = LinearLayoutManager(this)
        binding.list.adapter = ConcatAdapter(summaryAdapter, appAdapter)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.rows.collect { renderRows(it) } }
                launch { viewModel.progress.collect { renderProgress(it) } }
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        menu.findItem(R.id.action_include_system).isChecked = viewModel.includeSystem.value
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        R.id.action_rescan -> {
            viewModel.rescan()
            true
        }
        R.id.action_include_system -> {
            item.isChecked = !item.isChecked
            viewModel.setIncludeSystem(item.isChecked)
            true
        }
        R.id.action_export -> {
            showExportDialog()
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    private fun renderRows(rows: List<AppRow>) {
        appAdapter.submitList(rows)
        // Before the first result arrives, "0 apps scanned" would be misleading, so show nothing.
        summaryAdapter.text = if (rows.isEmpty()) "" else buildSummary(rows)
    }

    private fun buildSummary(rows: List<AppRow>): String {
        val language = resources.configuration.locales[0].language
        val scanned = rows.filter { it.error == null }
        val index = DependencyIndex.compute(scanned.map { it.counts })
        val withDependency = scanned.count { it.counts.isNotEmpty() }

        val sb = StringBuilder()
        sb.append(getString(R.string.summary_counts, scanned.size, withDependency))
        for (entry in index) {
            sb.append('\n')
            sb.append(
                getString(
                    R.string.summary_line,
                    GmsCatalog.default.label(entry.categoryId, language),
                    entry.appCount,
                ),
            )
        }
        sb.append("\n\n").append(getString(R.string.note_limitations))
        return sb.toString()
    }

    private fun renderProgress(progress: ScanProgress?) {
        if (progress == null) {
            binding.progress.visibility = View.GONE
            supportActionBar?.subtitle = null
            return
        }
        binding.progress.visibility = View.VISIBLE
        binding.progress.max = maxOf(progress.total, 1)
        binding.progress.setProgressCompat(progress.done, true)
        supportActionBar?.subtitle =
            if (progress.total > 0 && progress.label.isNotEmpty()) {
                getString(R.string.scanning_progress, progress.done + 1, progress.total, progress.label)
            } else {
                null
            }
    }

    /**
     * Shows the exact report text before anything is saved. The default report has no
     * app names; the checkbox adds them, and the preview updates to match.
     */
    private fun showExportDialog() {
        val apps = viewModel.reportApps()
        val density = resources.displayMetrics.density
        val padding = (16 * density).toInt()

        val checkbox = CheckBox(this).apply { setText(R.string.export_include_packages) }
        val preview = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setTextIsSelectable(true)
        }
        val scroll = ScrollView(this).apply { addView(preview) }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, 0)
            addView(checkbox)
            addView(
                scroll,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (280 * density).toInt()),
            )
        }

        var current = ""
        fun refresh() {
            current = ReportBuilder.build(
                apps,
                BuildConfig.VERSION_NAME,
                LocalDate.now().toString(),
                checkbox.isChecked,
            )
            preview.text = current
        }
        checkbox.setOnCheckedChangeListener { _, _ -> refresh() }
        refresh()

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.export_title)
            .setView(container)
            .setPositiveButton(R.string.export_save) { _, _ ->
                pendingReport = current
                createReport.launch("osb-scan-report.json")
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun writeReport(uri: Uri) {
        val text = pendingReport
        pendingReport = null
        if (text == null) {
            // The system may have recreated this screen while the file picker was open.
            Toast.makeText(this, R.string.export_lost, Toast.LENGTH_LONG).show()
            return
        }
        try {
            val stream = contentResolver.openOutputStream(uri) ?: throw IOException("cannot open the file")
            stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            Toast.makeText(this, R.string.export_saved, Toast.LENGTH_SHORT).show()
        } catch (e: IOException) {
            Toast.makeText(this, getString(R.string.export_failed, e.message ?: ""), Toast.LENGTH_LONG).show()
        }
    }
}
