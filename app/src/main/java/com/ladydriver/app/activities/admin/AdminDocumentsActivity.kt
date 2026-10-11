package com.ladydriver.app.activities.admin

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.firebase.Timestamp
import com.ladydriver.app.databinding.ActivityAdminDocumentsBinding
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch

class AdminDocumentsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAdminDocumentsBinding
    private val repository = FirebaseRepository()
    private lateinit var adapter: DocumentVerificationAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAdminDocumentsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupToolbar()
        setupRecyclerView()
        loadPendingDocuments()
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupRecyclerView() {
        adapter = DocumentVerificationAdapter(
            onApprove = { item -> approveDocument(item) },
            onReject = { item -> showRejectDialog(item) },
            onView = { item -> viewDocument(item.url) }
        )
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter
    }

    private fun adminId(): String = repository.getCurrentUser()?.uid ?: ""

    private fun loadPendingDocuments() {
        binding.progressBar.visibility = View.VISIBLE
        lifecycleScope.launch {
            val rawDocs = repository.getPendingDocuments()
            val items = rawDocs.map { doc ->
                val driverId = doc["driverId"] as? String ?: ""
                val type = doc["type"] as? String ?: ""
                val statut = doc["statut"] as? String ?: ""
                val dateUpload = doc["dateUpload"] as? Timestamp
                PendingDocumentItem(
                    docId = doc["docId"] as? String ?: "",
                    driverId = driverId,
                    driverName = "",
                    docType = type,
                    docTypeName = Constants.DOCUMENT_TYPE_NAMES[type] ?: type,
                    statut = statut,
                    url = doc["url"] as? String ?: "",
                    commentaire = doc["commentaireAdmin"] as? String ?: "",
                    dateUploadMillis = dateUpload?.toDate()?.time ?: 0L
                )
            }

            val uniqueDriverIds = items.map { it.driverId }.filter { it.isNotBlank() }.distinct()
            val names = HashMap<String, String>()
            for (id in uniqueDriverIds) {
                names[id] = repository.getUserForDriver(id)?.let { user ->
                    listOf(user.prenom, user.nom).filter { it.isNotBlank() }.joinToString(" ")
                } ?: ""
            }

            binding.progressBar.visibility = View.GONE
            val enriched = items.map { it.copy(driverName = names[it.driverId] ?: "") }

            if (enriched.isEmpty()) {
                binding.tvNoDocuments.visibility = View.VISIBLE
                binding.recyclerView.visibility = View.GONE
            } else {
                binding.tvNoDocuments.visibility = View.GONE
                binding.recyclerView.visibility = View.VISIBLE
                adapter.submitList(enriched)
            }
        }
    }

    private fun approveDocument(item: PendingDocumentItem) {
        lifecycleScope.launch {
            val result = repository.updateDocumentStatus(item.docId, Constants.DOC_STATUS_VALIDATED, "", adminId())
            if (result.isSuccess) repository.validateDriverProfile(item.driverId, adminId())
            Toast.makeText(this@AdminDocumentsActivity, "Document valide", Toast.LENGTH_SHORT).show()
            loadPendingDocuments()
        }
    }

    private fun showRejectDialog(item: PendingDocumentItem) {
        val input = EditText(this).apply {
            hint = "Motif du refus..."
            setPadding(48, 32, 48, 32)
        }
        AlertDialog.Builder(this)
            .setTitle("Refuser le document de ${item.driverName.ifBlank { "ce chauffeur" }}")
            .setView(input)
            .setPositiveButton("Refuser") { _, _ ->
                lifecycleScope.launch {
                    val motif = input.text.toString().ifBlank { "Document non conforme" }
                    val result = repository.updateDocumentStatus(item.docId, Constants.DOC_STATUS_REJECTED, motif, adminId())
                    if (result.isSuccess) repository.validateDriverProfile(item.driverId, adminId())
                    Toast.makeText(this@AdminDocumentsActivity, "Document refuse", Toast.LENGTH_SHORT).show()
                    loadPendingDocuments()
                }
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun viewDocument(url: String) {
        if (url.isBlank()) {
            Toast.makeText(this, "Document introuvable", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            Toast.makeText(this, "Impossible d'ouvrir le document", Toast.LENGTH_SHORT).show()
        }
    }
}