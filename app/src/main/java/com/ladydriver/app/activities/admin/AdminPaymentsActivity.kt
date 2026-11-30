package com.ladydriver.app.activities.admin

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ladydriver.app.R
import com.ladydriver.app.databinding.ActivityAdminPaymentsBinding
import com.ladydriver.app.models.Payment
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AdminPaymentsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAdminPaymentsBinding
    private val repository = FirebaseRepository()
    private lateinit var adapter: PaymentsAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAdminPaymentsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = PaymentsAdapter()
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter

        loadPayments()
    }

    private fun loadPayments() {
        binding.progressBar.visibility = View.VISIBLE
        lifecycleScope.launch {
            val payments = repository.getAllPayments()
            binding.progressBar.visibility = View.GONE

            val totalPlatform = payments.sumOf { it.commissionPlateforme }
            val totalPaid = payments.sumOf { it.montant }
            binding.tvTotalPlatform.text = Constants.formatAmount(totalPlatform)
            binding.tvTotalPaid.text = Constants.formatAmount(totalPaid)
            binding.tvPaymentCount.text = "${payments.size}"

            if (payments.isEmpty()) {
                binding.tvEmpty.visibility = View.VISIBLE
                binding.recyclerView.visibility = View.GONE
            } else {
                binding.tvEmpty.visibility = View.GONE
                binding.recyclerView.visibility = View.VISIBLE
                adapter.submitList(payments)
            }
        }
    }

    class PaymentsAdapter : RecyclerView.Adapter<PaymentsAdapter.ViewHolder>() {
        private var payments = listOf<Payment>()
        private val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

        fun submitList(list: List<Payment>) {
            payments = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_admin_payment, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            holder.bind(payments[position])
        }

        override fun getItemCount() = payments.size

        inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val tvMethodName: TextView = itemView.findViewById(R.id.tvMethodName)
            private val tvDate: TextView = itemView.findViewById(R.id.tvDate)
            private val tvRideId: TextView = itemView.findViewById(R.id.tvRideId)
            private val tvAmount: TextView = itemView.findViewById(R.id.tvAmount)
            private val tvStatus: TextView = itemView.findViewById(R.id.tvStatus)

            fun bind(payment: Payment) {
                tvMethodName.text = when (payment.methode) {
                    "especes" -> "Espèces"
                    "orange" -> "Orange Money"
                    "mtn" -> "MTN MoMo"
                    "carte" -> "Carte bancaire"
                    "portefeuille" -> "Portefeuille"
                    else -> payment.methode
                }
                tvDate.text = dateFormat.format(Date(payment.dateCreation.toDate().time))
                tvRideId.text = "Course: ${payment.rideId.take(8)}..."
                tvAmount.text = Constants.formatAmount(payment.montant.coerceAtLeast(0.0))
                tvStatus.text = when (payment.statut) {
                    "reussi" -> "Capturé"
                    "autorise" -> "Pré-autorisé"
                    "en_attente" -> "Espèces à régler"
                    "en_cours" -> "En cours"
                    "libere" -> "Libéré"
                    "echec" -> "Échec"
                    else -> payment.statut
                }
                tvStatus.setTextColor(when (payment.statut) {
                    "reussi" -> android.graphics.Color.parseColor("#10B981")
                    "autorise", "en_cours" -> android.graphics.Color.parseColor("#2563EB")
                    "libere" -> android.graphics.Color.parseColor("#64748B")
                    "en_attente" -> android.graphics.Color.parseColor("#F59E0B")
                    "echec" -> android.graphics.Color.parseColor("#EF4444")
                    else -> android.graphics.Color.GRAY
                })
            }
        }
    }
}
