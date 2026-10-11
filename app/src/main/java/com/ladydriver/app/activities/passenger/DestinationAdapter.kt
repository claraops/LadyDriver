package com.ladydriver.app.activities.passenger

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.ladydriver.app.R
import com.ladydriver.app.models.Location as RideLocation

class DestinationAdapter(
    private val items: List<RideLocation>,
    private val subtitleProvider: (RideLocation) -> String,
    private val onSelected: (RideLocation) -> Unit
) : RecyclerView.Adapter<DestinationAdapter.DestinationViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DestinationViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_destination, parent, false)
        return DestinationViewHolder(view)
    }

    override fun onBindViewHolder(holder: DestinationViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount() = items.size

    inner class DestinationViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val title: TextView = itemView.findViewById(R.id.tvTitle)
        private val subtitle: TextView = itemView.findViewById(R.id.tvSubtitle)

        fun bind(item: RideLocation) {
            title.text = item.adresse
            subtitle.text = subtitleProvider(item)
            itemView.setOnClickListener { onSelected(item) }
        }
    }
}
