package com.ladydriver.app.activities.admin

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ladydriver.app.R
import com.ladydriver.app.databinding.FragmentAdminDriverFinanceBinding
import com.ladydriver.app.models.Payment
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

class AdminDriverFinanceFragment : Fragment() {

    private var _binding: FragmentAdminDriverFinanceBinding? = null
    private val binding get() = _binding!!
    private val repository = FirebaseRepository()
    private var driverId = ""

    companion object {
        fun newInstance(driverId: String) = AdminDriverFinanceFragment().apply {
            arguments = Bundle().apply { putString("driver_id", driverId) }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentAdminDriverFinanceBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        driverId = arguments?.getString("driver_id") ?: ""

        binding.btnRecalculate.setOnClickListener {
            lifecycleScope.launch {
                val balance = repository.calculateDriverBalance(driverId)
                loadData()
                Toast.makeText(requireContext(), "Solde recalculé : ${Constants.formatAmount(balance.coerceAtLeast(0.0))}", Toast.LENGTH_SHORT).show()
            }
        }
        loadData()
    }

    private fun loadData() {
        lifecycleScope.launch {
            val driver = repository.getDriverData(driverId)
            if (driver.isSuccess) {
                val d = driver.getOrNull()!!
                binding.tvBalance.text = Constants.formatAmount(d.argentDisponible.coerceAtLeast(0.0))
                binding.tvTotalEarned.text = Constants.formatAmount(d.argentGagne.coerceAtLeast(0.0))
                binding.tvPaidRides.text = "${d.nombreCourses} courses"
            }

            val payments = repository.getDriverEarnings(driverId)
            binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
            binding.recyclerView.adapter = PaymentAdapter(payments)
        }
    }

    inner class PaymentAdapter(private val payments: List<Payment>) : RecyclerView.Adapter<PaymentAdapter.ViewHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_admin_driver_ride, parent, false)
            return ViewHolder(v)
        }
        override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(payments[position])
        override fun getItemCount() = payments.size

        inner class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            private val tvDate: TextView = v.findViewById(R.id.tvDate)
            private val tvStatus: TextView = v.findViewById(R.id.tvStatus)
            private val tvClientName: TextView = v.findViewById(R.id.tvClientName)
            private val tvAmount: TextView = v.findViewById(R.id.tvAmount)
            private val tvFrom: TextView = v.findViewById(R.id.tvFrom)
            private val tvTo: TextView = v.findViewById(R.id.tvTo)

            fun bind(payment: Payment) {
                val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                tvDate.text = sdf.format(payment.dateCreation.toDate())
                tvStatus.text = when (payment.statut) {
                    "reussi" -> "Paye"
                    "en_attente" -> "En attente"
                    else -> "Echec"
                }
                tvStatus.setTextColor(when (payment.statut) {
                    "reussi" -> android.graphics.Color.parseColor("#10B981")
                    "en_attente" -> android.graphics.Color.parseColor("#F59E0B")
                    else -> android.graphics.Color.parseColor("#EF4444")
                })
                tvClientName.text = "Course ${payment.rideId.take(8)}"
                tvAmount.text = "+${Constants.formatAmount(payment.montantChauffeur.coerceAtLeast(0.0))}"
                tvFrom.text = ""
                tvTo.text = ""
            }
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
