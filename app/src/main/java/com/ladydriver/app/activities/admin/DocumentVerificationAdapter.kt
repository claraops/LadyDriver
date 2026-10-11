package com.ladydriver.app.activities.admin

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.ladydriver.app.R
import com.ladydriver.app.utils.Constants
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PendingDocumentItem(
    val docId: String,
    val driverId: String,
    val driverName: String,
    val docType: String,
    val docTypeName: String,
    val statut: String,
    val url: String,
    val commentaire: String,
    val dateUploadMillis: Long
)

class DocumentVerificationAdapter(
    private val onApprove: (PendingDocumentItem) -> Unit,
    private val onReject: (PendingDocumentItem) -> Unit,
    private val onView: (PendingDocumentItem) -> Unit
) : RecyclerView.Adapter<DocumentVerificationAdapter.ViewHolder>() {

    private var documents = listOf<PendingDocumentItem>()

    fun submitList(list: List<PendingDocumentItem>) {
        documents = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_document_verification, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(documents[position])
    }

    override fun getItemCount(): Int = documents.size

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvDriverId: TextView = itemView.findViewById(R.id.tvDriverId)
        private val tvDocType: TextView = itemView.findViewById(R.id.tvDocType)
        private val tvStatus: TextView = itemView.findViewById(R.id.tvStatus)
        private val tvUploadDate: TextView = itemView.findViewById(R.id.tvUploadDate)
        private val tvAdminComment: TextView = itemView.findViewById(R.id.tvAdminComment)
        private val btnView: Button = itemView.findViewById(R.id.btnView)
        private val btnApprove: Button = itemView.findViewById(R.id.btnApprove)
        private val btnReject: Button = itemView.findViewById(R.id.btnReject)

        fun bind(item: PendingDocumentItem) {
            tvDriverId.text = if (item.driverName.isNotBlank()) "Chauffeur: ${item.driverName}" else "Chauffeur: ${item.driverId.take(8)}..."
            tvDocType.text = item.docTypeName
            tvStatus.text = "Statut: ${item.statut}"

            val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
            tvUploadDate.text = "Envoye le ${sdf.format(Date(item.dateUploadMillis))}"

            if (item.commentaire.isNotBlank()) {
                tvAdminComment.text = "Commentaire admin: ${item.commentaire}"
                tvAdminComment.visibility = View.VISIBLE
            } else {
                tvAdminComment.visibility = View.GONE
            }

            btnView.setOnClickListener { onView(item) }
            btnApprove.setOnClickListener { onApprove(item) }
            btnReject.setOnClickListener { onReject(item) }
        }
    }
}