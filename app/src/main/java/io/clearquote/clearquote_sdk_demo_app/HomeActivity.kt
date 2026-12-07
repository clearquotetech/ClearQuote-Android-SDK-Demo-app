package io.clearquote.clearquote_sdk_demo_app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.clearquote.assessment.cq_sdk.CQSDKInitializer
import io.clearquote.assessment.cq_sdk.models.CurrentSyncingInspection
import io.clearquote.assessment.cq_sdk.models.OfflineInspection
import io.clearquote.assessment.cq_sdk.models.OfflineInspectionSync
import io.clearquote.clearquote_sdk_demo_app.databinding.ActivityHomeBinding
import io.clearquote.clearquote_sdk_demo_app.databinding.ItemOfflineInspectionBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HomeActivity : AppCompatActivity() {
    // Binding
    private lateinit var binding: ActivityHomeBinding

    // CQ SDK initializer
    private lateinit var cqSDKInitializer: CQSDKInitializer

    // Pending inspections returned by the SDK
    private var quotes: List<OfflineInspection> = emptyList()

    // The one inspection the SDK is uploading, if any
    private var currentSync: CurrentSyncingInspection? = null

    private val uiScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var progressJob: Job? = null
    private var syncReceiver: BroadcastReceiver? = null
    private val offlineInspectionAdapter = OfflineInspectionAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize binding
        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Initialize other vars
        cqSDKInitializer = CQSDKInitializer(this)

        // Horizontal cards. Each card is narrower than the list so the next one peeks in.
        binding.rvOfflineInspections.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.rvOfflineInspections.adapter = offlineInspectionAdapter

        binding.btnBack.setOnClickListener {
            finish()
        }
        binding.btnManualSync.setOnClickListener {
            onManualSync()
        }

        registerSyncReceiver()
    }

    override fun onResume() {
        super.onResume()
        loadOfflineQuotes()
    }

    override fun onDestroy() {
        stopProgressUpdates()
        syncReceiver?.let { unregisterReceiver(it) }
        syncReceiver = null
        uiScope.cancel()
        super.onDestroy()
    }

    private fun loadOfflineQuotes() {
        // List is delivered on the main thread. Progress is read off the main thread.
        cqSDKInitializer.getOfflineInspections { pending ->
            if (isFinishing) return@getOfflineInspections
            quotes = pending
            uiScope.launch {
                currentSync = withContext(Dispatchers.Default) {
                    cqSDKInitializer.currentSyncingInspection()
                }
                showQuotes()
                if (currentSync != null || cqSDKInitializer.offlineInspectionsSyncInProgress()) {
                    startProgressUpdates()
                }
            }
        }
    }

    private fun showQuotes() {
        binding.tvUploadDue.text = uploadDueTitle(quotes.size)
        val isEmpty = quotes.isEmpty()
        binding.tvNoOfflineQuotes.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.rvOfflineInspections.visibility = if (isEmpty) View.GONE else View.VISIBLE
        offlineInspectionAdapter.notifyDataSetChanged()
    }

    private fun onManualSync() {
        val decision = manualSyncDecision(
            pendingCount = quotes.size,
            syncInProgress = cqSDKInitializer.offlineInspectionsSyncInProgress(),
        )
        if (decision.message != null) {
            Toast.makeText(this, decision.message, Toast.LENGTH_LONG).show()
        }
        // A second upload is refused. The running one keeps reporting progress.
        if (!decision.startSync) {
            if (cqSDKInitializer.offlineInspectionsSyncInProgress()) {
                startProgressUpdates()
            }
            return
        }
        cqSDKInitializer.triggerOfflineSync()
        startProgressUpdates()
    }

    private fun startProgressUpdates() {
        if (progressJob?.isActive == true) return
        // currentSyncingInspection() blocks its caller, so this loop stays off the main thread.
        progressJob = uiScope.launch {
            while (isActive) {
                currentSync = withContext(Dispatchers.Default) {
                    cqSDKInitializer.currentSyncingInspection()
                }
                offlineInspectionAdapter.notifyDataSetChanged()
                delay(PROGRESS_POLL_MS)
            }
        }
    }

    private fun stopProgressUpdates() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun registerSyncReceiver() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    OfflineInspectionSync.SYNC_STARTED,
                    OfflineInspectionSync.PROGRESS -> startProgressUpdates()
                    OfflineInspectionSync.SYNC_FINISHED -> {
                        stopProgressUpdates()
                        loadOfflineQuotes()
                    }
                }
            }
        }
        syncReceiver = receiver
        val filter = IntentFilter().apply {
            addAction(OfflineInspectionSync.SYNC_STARTED)
            addAction(OfflineInspectionSync.PROGRESS)
            addAction(OfflineInspectionSync.SYNC_FINISHED)
        }
        ContextCompat.registerReceiver(
            this,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private fun bindDetail(label: android.widget.TextView, value: String?) {
        if (value == null) {
            label.visibility = View.GONE
            label.text = ""
        } else {
            label.visibility = View.VISIBLE
            label.text = value
        }
    }

    private inner class OfflineInspectionAdapter :
        RecyclerView.Adapter<OfflineInspectionAdapter.OfflineInspectionViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): OfflineInspectionViewHolder {
            val itemBinding = ItemOfflineInspectionBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false,
            )
            // Leave a strip of the next card visible.
            val available = parent.width - parent.paddingStart - parent.paddingEnd
            val params = itemBinding.root.layoutParams
            if (params != null && available > 0) {
                params.width = (available * CARD_WIDTH_FRACTION).toInt()
                itemBinding.root.layoutParams = params
            }
            return OfflineInspectionViewHolder(itemBinding)
        }

        override fun getItemCount(): Int = quotes.size

        override fun onBindViewHolder(holder: OfflineInspectionViewHolder, position: Int) {
            holder.bind(quotes[position])
        }

        inner class OfflineInspectionViewHolder(
            private val itemBinding: ItemOfflineInspectionBinding,
        ) : RecyclerView.ViewHolder(itemBinding.root) {

            fun bind(quote: OfflineInspection) {
                val matchesCurrentUpload = currentSync?.localQuoteId == quote.localQuoteId
                val progress = if (matchesCurrentUpload) currentSync?.progress else null
                itemBinding.tvStatus.text = inspectionStatusLabel(
                    matchesCurrentUpload = matchesCurrentUpload,
                    progress = progress,
                )
                bindDetail(
                    itemBinding.tvRegistration,
                    detailOrNull(quote.registrationNumber)?.let { "Registration: $it" },
                )
                bindDetail(
                    itemBinding.tvVin,
                    detailOrNull(quote.vin)?.let { "VIN: $it" },
                )
                bindDetail(
                    itemBinding.tvMakeModel,
                    makeModelLabel(quote.make, quote.model)?.let { "Make and model: $it" },
                )
                bindDetail(
                    itemBinding.tvCreatedOn,
                    detailOrNull(quote.createdOn)?.let { "Created: $it" },
                )
                bindDetail(
                    itemBinding.tvCustomer,
                    detailOrNull(quote.customerName)?.let { "Customer: $it" },
                )
                bindDetail(
                    itemBinding.tvFleetImageType,
                    detailOrNull(quote.fleetImageType)?.let { "Fleet image type: $it" },
                )
            }
        }
    }

    companion object {
        private const val PROGRESS_POLL_MS = 500L
        private const val CARD_WIDTH_FRACTION = 0.86f
    }
}

internal data class ManualSyncDecision(
    val message: String?,
    val startSync: Boolean,
)

internal fun manualSyncDecision(pendingCount: Int, syncInProgress: Boolean): ManualSyncDecision {
    if (pendingCount == 0) {
        return ManualSyncDecision(message = "Nothing to sync", startSync = false)
    }
    if (syncInProgress) {
        return ManualSyncDecision(
            message = "Offline inspections already syncing",
            startSync = false,
        )
    }
    return ManualSyncDecision(message = null, startSync = true)
}

internal fun uploadDueTitle(count: Int): String {
    return "Upload due ($count)"
}

internal fun inspectionStatusLabel(matchesCurrentUpload: Boolean, progress: Int?): String {
    if (matchesCurrentUpload && progress != null) {
        return "Uploading ($progress%)"
    }
    return "Upload due"
}

internal fun detailOrNull(value: String?): String? {
    val trimmed = value?.trim()
    if (trimmed.isNullOrEmpty()) return null
    return trimmed
}

internal fun makeModelLabel(make: String?, model: String?): String? {
    val parts = listOfNotNull(detailOrNull(make), detailOrNull(model))
    if (parts.isEmpty()) return null
    return parts.joinToString(separator = " ")
}
