package com.ladydriver.app.activities.support

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.ladydriver.app.R
import com.ladydriver.app.models.SupportTicketMessage
import java.text.SimpleDateFormat
import java.util.Locale

/** Bulles de conversation : les messages du support sont alignés à droite. */
class SupportChatAdapter(
    private val currentRole: String
) : RecyclerView.Adapter<SupportChatAdapter.ViewHolder>() {

    private val messages = mutableListOf<SupportTicketMessage>()
    private val dateFmt = SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE)

    fun submitList(list: List<SupportTicketMessage>) {
        messages.clear()
        messages.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_chat_message, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(messages[position])

    override fun getItemCount() = messages.size

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val root: LinearLayout = itemView.findViewById(R.id.messageRoot)
        private val tvAuthor: TextView = itemView.findViewById(R.id.tvAuthor)
        private val tvBubble: TextView = itemView.findViewById(R.id.tvBubble)
        private val tvTime: TextView = itemView.findViewById(R.id.tvTime)

        fun bind(message: SupportTicketMessage) {
            val mine = message.authorRole == currentRole
            tvAuthor.text = when (message.authorRole) {
                "admin" -> "Support SafeRide"
                "driver" -> "Chauffeur"
                else -> "Vous"
            }
            tvBubble.text = message.message
            tvTime.text = try {
                dateFmt.format(message.date.toDate())
            } catch (e: Exception) {
                ""
            }

            val params = root.layoutParams as android.widget.FrameLayout.LayoutParams
            params.gravity = if (mine) android.view.Gravity.END else android.view.Gravity.START
            root.layoutParams = params

            tvBubble.setBackgroundResource(
                if (mine) R.drawable.bg_chat_out else R.drawable.bg_chat_in
            )
            tvBubble.setTextColor(
                if (mine) Color.WHITE else Color.parseColor("#0F172A")
            )
            val textGravity = if (mine) android.view.Gravity.END else android.view.Gravity.START
            tvAuthor.setGravity(textGravity)
            tvTime.setGravity(textGravity)
        }
    }
}
