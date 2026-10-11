package com.ladydriver.app.activities.support

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.ladydriver.app.databinding.ItemSupportTicketBinding
import com.ladydriver.app.models.SupportTicket
import com.ladydriver.app.utils.Constants
import java.text.SimpleDateFormat
import java.util.Locale

class SupportTicketAdapter(
    private val onTicketClick: (SupportTicket) -> Unit
) : RecyclerView.Adapter<SupportTicketAdapter.ViewHolder>() {

    private var tickets = listOf<SupportTicket>()

    fun submitList(list: List<SupportTicket>) {
        tickets = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemSupportTicketBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(tickets[position])
    }

    override fun getItemCount(): Int = tickets.size

    inner class ViewHolder(private val binding: ItemSupportTicketBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(ticket: SupportTicket) {
            binding.tvSujet.text = ticket.sujet
            binding.tvCategorie.text = Constants.SUPPORT_CATEGORY_NAMES[ticket.categorie] ?: ticket.categorie
            binding.tvLastMessage.text = ticket.messages.lastOrNull()?.message ?: ticket.message

            val dateFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE)
            val date = dateFmt.format(ticket.updatedAt.toDate())
            val author = ticket.userName.ifBlank { "Utilisateur" }
            binding.tvMeta.text = "$author · ${ticket.messages.size} message(s) · $date"

            val (label, color) = when (ticket.statut) {
                Constants.SUPPORT_STATUS_NEW -> "Nouvelle" to Color.parseColor("#F59E0B")
                Constants.SUPPORT_STATUS_IN_PROGRESS -> "En cours" to Color.parseColor("#1E88E5")
                Constants.SUPPORT_STATUS_RESOLVED -> "Résolue" to Color.parseColor("#10B981")
                else -> ticket.statut to Color.parseColor("#6B7280")
            }
            binding.tvStatut.text = label
            binding.tvStatut.backgroundTintList = ColorStateList.valueOf(color)

            binding.root.setOnClickListener { onTicketClick(ticket) }
        }
    }
}