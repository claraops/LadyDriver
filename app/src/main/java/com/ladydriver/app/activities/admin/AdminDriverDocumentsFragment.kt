package com.ladydriver.app.activities.admin

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import android.widget.TextView
import com.ladydriver.app.R
import com.ladydriver.app.databinding.FragmentAdminDriverDocumentsBinding
import com.ladydriver.app.models.DriverDocument
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import com.google.firebase.Timestamp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

class AdminDriverDocumentsFragment : Fragment() {

    private var _binding: FragmentAdminDriverDocumentsBinding? = null
    private val binding get() = _binding!!
    private val repository = FirebaseRepository()
    private var driverId = ""
    private lateinit var adapter: DocAdapter

    companion object {
        fun newInstance(driverId: String) = AdminDriverDocumentsFragment().apply {
            arguments = Bundle().apply { putString("driver_id", driverId) }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentAdminDriverDocumentsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        driverId = arguments?.getString("driver_id") ?: ""

        adapter = DocAdapter(
            onApprove = { doc -> approveDoc(doc) },
            onReject = { doc -> showRejectDialog(doc) },
            onRequest = { doc -> showRequestDialog(doc) },
            onView = { doc -> viewDocument(doc) }
        )
        binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerView.adapter = adapter

        binding.btnValidateAll.setOnClickListener { validateAll() }
        loadDocuments()
    }

    private fun loadDocuments() {
        binding.progressBar.visibility = View.VISIBLE
        lifecycleScope.launch {
            val docs = repository.getAllDriverDocuments(driverId)
            binding.progressBar.visibility = View.GONE
            adapter.submitList(docs)

            val allValid = docs.isNotEmpty() && docs.all { it.statut == Constants.DOC_STATUS_VALIDATED }
            val pendingCount = docs.count { it.statut == Constants.DOC_STATUS_PENDING }
            val validatedCount = docs.count { it.statut == Constants.DOC_STATUS_VALIDATED }
            val rejectedCount = docs.count { it.statut == Constants.DOC_STATUS_REJECTED }
            val profileStatus = repository.getDriverData(driverId).getOrNull()?.statutProfil.orEmpty()

            binding.tvGlobalStatus.text =
                "$validatedCount/${docs.size} valides | $pendingCount en attente | $rejectedCount rejetes"
            binding.tvGlobalStatus.setTextColor(
                if (allValid) Color.parseColor("#10B981")
                else if (rejectedCount > 0) Color.parseColor("#EF4444")
                else Color.parseColor("#F59E0B")
            )
            binding.tvProfileRule.text = "Profil chauffeur : ${profileStatusLabel(profileStatus)}. " +
                "Validation automatique dès que tous les documents envoyés sont valides."
        }
    }

    private fun adminId(): String = repository.getCurrentUser()?.uid ?: ""

    private fun profileStatusLabel(status: String): String = when (status) {
        Constants.DRIVER_PROFILE_VALIDATED -> "Validé"
        Constants.DRIVER_PROFILE_PENDING -> "En vérification"
        Constants.DRIVER_PROFILE_REJECTED -> "Rejeté"
        Constants.DRIVER_PROFILE_SUSPENDED -> "Suspendu"
        Constants.DRIVER_PROFILE_DOCS_REQUESTED -> "Documents complémentaires demandés"
        else -> if (status.isBlank()) "Inconnu" else status
    }

    private fun approveDoc(doc: DriverDocument) {
        lifecycleScope.launch {
            val result = repository.reviewDriverDocument(
                doc.id, Constants.DOC_STATUS_VALIDATED, "", adminId()
            )
            Toast.makeText(
                requireContext(),
                if (result.isSuccess) "Document validé — profil recalculé automatiquement"
                else "Échec de la validation : ${result.exceptionOrNull()?.message}",
                Toast.LENGTH_SHORT
            ).show()
            loadDocuments()
        }
    }

    private fun showRejectDialog(doc: DriverDocument) {
        val input = EditText(requireContext()).apply { hint = "Motif du rejet..."; setPadding(48, 32, 48, 32) }
        AlertDialog.Builder(requireContext())
            .setTitle("Rejeter le document")
            .setView(input)
            .setPositiveButton("Rejeter") { _, _ ->
                lifecycleScope.launch {
                    repository.reviewDriverDocument(
                        doc.id, Constants.DOC_STATUS_REJECTED, input.text.toString(), adminId()
                    )
                    loadDocuments()
                }
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun showRequestDialog(doc: DriverDocument) {
        val input = EditText(requireContext()).apply { hint = "Precisions..."; setPadding(48, 32, 48, 32) }
        AlertDialog.Builder(requireContext())
            .setTitle("Demander un document complementaire")
            .setView(input)
            .setPositiveButton("Demander") { _, _ ->
                lifecycleScope.launch {
                    repository.reviewDriverDocument(
                        doc.id,
                        Constants.DOC_STATUS_ADDITIONAL_REQUESTED,
                        input.text.toString(),
                        adminId()
                    )
                    loadDocuments()
                }
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun validateAll() {
        lifecycleScope.launch {
            val docs = repository.getAllDriverDocuments(driverId)
            val pending = docs.filter { it.statut == Constants.DOC_STATUS_PENDING }
            if (pending.isEmpty()) {
                Toast.makeText(requireContext(), "Aucun document en attente", Toast.LENGTH_SHORT).show()
                return@launch
            }
            var ok = 0
            pending.forEach { doc ->
                if (repository.reviewDriverDocument(
                        doc.id, Constants.DOC_STATUS_VALIDATED, "", adminId()
                    ).isSuccess) ok++
            }
            Toast.makeText(
                requireContext(),
                "$ok/${pending.size} document(s) validé(s). Le profil est recalculé après chaque validation.",
                Toast.LENGTH_SHORT
            ).show()
            loadDocuments()
        }
    }

    private fun viewDocument(doc: DriverDocument) {
        if (doc.url.isBlank()) {
            Toast.makeText(requireContext(), "Document introuvable", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(doc.url)))
        } catch (e: Exception) {
            Toast.makeText(requireContext(), "Impossible d'ouvrir le document", Toast.LENGTH_SHORT).show()
        }
    }

    inner class DocAdapter(
        private val onApprove: (DriverDocument) -> Unit,
        private val onReject: (DriverDocument) -> Unit,
        private val onRequest: (DriverDocument) -> Unit,
        private val onView: (DriverDocument) -> Unit
    ) : RecyclerView.Adapter<DocAdapter.ViewHolder>() {

        private var docs = listOf<DriverDocument>()

        fun submitList(list: List<DriverDocument>) { docs = list; notifyDataSetChanged() }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            return ViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_admin_doc, parent, false))
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(docs[position])
        override fun getItemCount() = docs.size

        inner class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            private val tvDocType: TextView = v.findViewById(R.id.tvDocType)
            private val tvDocStatus: TextView = v.findViewById(R.id.tvDocStatus)
            private val tvUploadDate: TextView = v.findViewById(R.id.tvUploadDate)
            private val tvAdminComment: TextView = v.findViewById(R.id.tvAdminComment)
            private val btnView: View = v.findViewById(R.id.btnViewDoc)
            private val layoutActions: View = v.findViewById(R.id.layoutActions)
            private val btnApprove: View = v.findViewById(R.id.btnApproveDoc)
            private val btnReject: View = v.findViewById(R.id.btnRejectDoc)
            private val btnRequest: View = v.findViewById(R.id.btnRequestDoc)

            fun bind(doc: DriverDocument) {
                tvDocType.text = Constants.DOCUMENT_TYPE_NAMES[doc.type] ?: doc.type

                val (statusText, statusColor) = when (doc.statut) {
                    Constants.DOC_STATUS_VALIDATED -> "Valide" to Color.parseColor("#10B981")
                    Constants.DOC_STATUS_REJECTED -> "Rejete" to Color.parseColor("#EF4444")
                    Constants.DOC_STATUS_ADDITIONAL_REQUESTED -> "Complementaire" to Color.parseColor("#3B82F6")
                    else -> "En attente" to Color.parseColor("#F59E0B")
                }
                tvDocStatus.text = statusText
                tvDocStatus.setTextColor(statusColor)

                val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
                tvUploadDate.text = "Envoye le ${sdf.format(doc.dateUpload.toDate())}"

                if (doc.commentaireAdmin.isNotBlank()) {
                    tvAdminComment.text = doc.commentaireAdmin
                    tvAdminComment.visibility = View.VISIBLE
                } else {
                    tvAdminComment.visibility = View.GONE
                }

                btnView.setOnClickListener { onView(doc) }

                if (doc.statut == Constants.DOC_STATUS_PENDING) {
                    layoutActions.visibility = View.VISIBLE
                    btnApprove.setOnClickListener { onApprove(doc) }
                    btnReject.setOnClickListener { onReject(doc) }
                    btnRequest.setOnClickListener { onRequest(doc) }
                } else {
                    layoutActions.visibility = View.GONE
                }
            }
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
