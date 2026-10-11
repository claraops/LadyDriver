package com.ladydriver.app.activities.admin

import android.app.DatePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.Timestamp
import com.ladydriver.app.R
import com.ladydriver.app.databinding.FragmentAdminDriverPayrollBinding
import com.ladydriver.app.models.Payroll
import com.ladydriver.app.models.User
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import com.ladydriver.app.utils.PayrollPdfGenerator
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class AdminDriverPayrollFragment : Fragment() {

    private var _binding: FragmentAdminDriverPayrollBinding? = null
    private val binding get() = _binding!!
    private val repository = FirebaseRepository()
    private var driverId = ""

    companion object {
        fun newInstance(driverId: String) = AdminDriverPayrollFragment().apply {
            arguments = Bundle().apply { putString("driver_id", driverId) }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentAdminDriverPayrollBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        driverId = arguments?.getString("driver_id") ?: ""

        binding.btnGeneratePayroll.setOnClickListener { showGenerateDialog() }
        loadPayrolls()
    }

    private fun showGenerateDialog() {
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_generate_payroll, null)
        val tvDateDebut = dialogView.findViewById<TextView>(R.id.tvDateDebut)
        val tvDateFin = dialogView.findViewById<TextView>(R.id.tvDateFin)

        var selectedDebut: Timestamp? = null
        var selectedFin: Timestamp? = null
        val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())

        tvDateDebut.setOnClickListener {
            val cal = Calendar.getInstance()
            DatePickerDialog(requireContext(), { _, year, month, day ->
                cal.set(year, month, day, 0, 0, 0)
                selectedDebut = Timestamp(cal.time)
                tvDateDebut.text = sdf.format(cal.time)
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
        }

        tvDateFin.setOnClickListener {
            val cal = Calendar.getInstance()
            DatePickerDialog(requireContext(), { _, year, month, day ->
                cal.set(year, month, day, 23, 59, 59)
                selectedFin = Timestamp(cal.time)
                tvDateFin.text = sdf.format(cal.time)
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
        }

        AlertDialog.Builder(requireContext())
            .setView(dialogView)
            .setPositiveButton("Generer") { _, _ ->
                if (selectedDebut != null && selectedFin != null) {
                    generatePayroll(selectedDebut!!, selectedFin!!)
                } else {
                    Toast.makeText(requireContext(), "Veuillez selectionner les dates", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun generatePayroll(dateDebut: Timestamp, dateFin: Timestamp) {
        lifecycleScope.launch {
            val result = repository.generatePayroll(driverId, dateDebut, dateFin, "")
            if (result.isSuccess) {
                Toast.makeText(requireContext(), "Fiche de paie generee", Toast.LENGTH_SHORT).show()
                loadPayrolls()
            } else {
                Toast.makeText(requireContext(), "Erreur: ${result.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun loadPayrolls() {
        lifecycleScope.launch {
            val payrolls = repository.getPayrollsByDriver(driverId)
            binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
            binding.recyclerView.adapter = PayrollAdapter(payrolls)
        }
    }

    inner class PayrollAdapter(private val payrolls: List<Payroll>) : RecyclerView.Adapter<PayrollAdapter.ViewHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            return ViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_admin_payroll, parent, false))
        }
        override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(payrolls[position])
        override fun getItemCount() = payrolls.size

        inner class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            private val tvPeriod: TextView = v.findViewById(R.id.tvPeriod)
            private val tvPayrollStatus: TextView = v.findViewById(R.id.tvPayrollStatus)
            private val tvRidesCount: TextView = v.findViewById(R.id.tvRidesCount)
            private val tvAmount: TextView = v.findViewById(R.id.tvAmount)
            private val tvGeneratedDate: TextView = v.findViewById(R.id.tvGeneratedDate)
            private val tvSentDate: TextView = v.findViewById(R.id.tvSentDate)
            private val btnDownloadPdf: View = v.findViewById(R.id.btnDownloadPdf)
            private val btnSendToDriver: View = v.findViewById(R.id.btnSendToDriver)

            fun bind(payroll: Payroll) {
                val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                tvPeriod.text = "${sdf.format(payroll.periodeDebut.toDate())} - ${sdf.format(payroll.periodeFin.toDate())}"

                val (statusText, statusColor) = when (payroll.statut) {
                    Constants.PAYROLL_STATUS_GENERATED -> "Generee" to android.graphics.Color.parseColor("#F59E0B")
                    Constants.PAYROLL_STATUS_SENT -> "Envoyee" to android.graphics.Color.parseColor("#3B82F6")
                    Constants.PAYROLL_STATUS_PAID -> "Payee" to android.graphics.Color.parseColor("#10B981")
                    else -> payroll.statut to android.graphics.Color.GRAY
                }
                tvPayrollStatus.text = statusText
                tvPayrollStatus.setTextColor(statusColor)
                tvRidesCount.text = "${payroll.nombreCourses}"
                tvAmount.text = String.format("%.2f €", payroll.montantNet.coerceAtLeast(0.0))
                tvGeneratedDate.text = "Generee le ${sdf.format(payroll.dateGeneration.toDate())}"

                if (payroll.dateEnvoi != null) {
                    tvSentDate.text = "Envoyee le ${sdf.format(payroll.dateEnvoi!!.toDate())}"
                    tvSentDate.visibility = View.VISIBLE
                } else {
                    tvSentDate.visibility = View.GONE
                }

                btnDownloadPdf.setOnClickListener { generateAndDownloadPdf(payroll) }
                btnSendToDriver.setOnClickListener { sendToDriver(payroll) }
            }

            private fun generateAndDownloadPdf(payroll: Payroll) {
                lifecycleScope.launch {
                    val user = repository.getUserForDriver(driverId)
                    if (user == null) {
                        Toast.makeText(requireContext(), "Impossible de charger les infos chauffeur", Toast.LENGTH_SHORT).show()
                        return@launch
                    }
                    val file = PayrollPdfGenerator.generatePdf(requireContext(), payroll, user)
                    if (file != null) {
                        val uri = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.fileprovider", file)
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "application/pdf")
                            flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                        }
                        startActivity(Intent.createChooser(intent, "Ouvrir le PDF"))
                    } else {
                        Toast.makeText(requireContext(), "Erreur generation PDF", Toast.LENGTH_SHORT).show()
                    }
                }
            }

            private fun sendToDriver(payroll: Payroll) {
                lifecycleScope.launch {
                    val user = repository.getUserForDriver(driverId)
                    if (user == null) {
                        Toast.makeText(requireContext(), "Impossible de charger les infos chauffeur", Toast.LENGTH_SHORT).show()
                        return@launch
                    }
                    val file = PayrollPdfGenerator.generatePdf(requireContext(), payroll, user)
                    if (file != null) {
                        val bytes = file.readBytes()
                        val uploadResult = repository.uploadPayrollPdf(payroll.id, driverId, bytes)
                        if (uploadResult.isSuccess) {
                            repository.sendPayrollToDriver(payroll.id)
                            Toast.makeText(requireContext(), "Fiche de paie envoyee au chauffeur", Toast.LENGTH_SHORT).show()
                            loadPayrolls()
                        } else {
                            Toast.makeText(requireContext(), "Erreur upload: ${uploadResult.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
