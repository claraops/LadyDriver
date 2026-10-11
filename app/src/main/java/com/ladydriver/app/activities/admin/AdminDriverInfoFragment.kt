package com.ladydriver.app.activities.admin

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.ladydriver.app.R
import com.ladydriver.app.databinding.FragmentAdminDriverInfoBinding
import com.ladydriver.app.models.Driver
import com.ladydriver.app.models.User
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import com.google.firebase.Timestamp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

class AdminDriverInfoFragment : Fragment() {

    private var _binding: FragmentAdminDriverInfoBinding? = null
    private val binding get() = _binding!!
    private val repository = FirebaseRepository()
    private var driverId = ""
    private var driver: Driver? = null

    companion object {
        fun newInstance(driverId: String) = AdminDriverInfoFragment().apply {
            arguments = Bundle().apply { putString("driver_id", driverId) }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentAdminDriverInfoBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        driverId = arguments?.getString("driver_id") ?: ""
        loadData()

        binding.btnValidate.setOnClickListener { showConfirmDialog("Valider le profil ?", "valide") }
        binding.btnReject.setOnClickListener { showMotifDialog("Rejeter le profil", "rejete") }
        binding.btnSuspend.setOnClickListener { showMotifDialog("Suspendre le profil", "suspendu") }
        binding.btnRequestDocs.setOnClickListener { showMotifDialog("Demander documents complementaires", "documents_complementaires_demandes") }
    }

    private fun loadData() {
        lifecycleScope.launch {
            val user = repository.getUserForDriver(driverId)
            val d = repository.getDriverData(driverId)
            if (user != null && d.isSuccess) {
                driver = d.getOrNull()!!
                binding.tvFullName.text = "${user.prenom} ${user.nom}"
                binding.tvPhone.text = user.telephone
                binding.tvEmail.text = user.email
                binding.tvLicense.text = driver?.numeroLicence
                binding.tvRating.text = String.format("%.1f (%d avis)", driver?.noteMoyenne ?: 0f, driver?.nombreAvis ?: 0)

                val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                binding.tvRegistrationDate.text = sdf.format(user.dateInscription.toDate())
                val validationDate = driver?.dateValidationProfil
                binding.tvValidationDate.text = if (validationDate != null) sdf.format(validationDate.toDate()) else "Non valide"

                updateStatusBanner(driver?.statutProfil ?: Constants.DRIVER_PROFILE_PENDING)
            }
        }
    }

    private fun updateStatusBanner(status: String) {
        val (text, color) = when (status) {
            Constants.DRIVER_PROFILE_PENDING -> "En attente de validation" to Color.parseColor("#F59E0B")
            Constants.DRIVER_PROFILE_VALIDATED -> "Profil valide" to Color.parseColor("#10B981")
            Constants.DRIVER_PROFILE_REJECTED -> "Profil rejete" to Color.parseColor("#EF4444")
            Constants.DRIVER_PROFILE_SUSPENDED -> "Profil suspendu" to Color.parseColor("#6B7280")
            Constants.DRIVER_PROFILE_DOCS_REQUESTED -> "Documents complementaires demandes" to Color.parseColor("#3B82F6")
            else -> "Statut inconnu" to Color.GRAY
        }
        binding.tvProfileStatusBanner.text = text
        binding.tvProfileStatusBanner.setTextColor(Color.WHITE)
        binding.tvProfileStatusBanner.setBackgroundColor(color)
    }

    private fun showConfirmDialog(message: String, action: String) {
        AlertDialog.Builder(requireContext())
            .setTitle("Confirmation")
            .setMessage(message)
            .setPositiveButton("Confirmer") { _, _ -> executeAction(action, "") }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun showMotifDialog(title: String, action: String) {
        val input = EditText(requireContext()).apply {
            hint = "Motif..."
            setPadding(48, 32, 48, 32)
        }
        AlertDialog.Builder(requireContext())
            .setTitle(title)
            .setView(input)
            .setPositiveButton("Confirmer") { _, _ -> executeAction(action, input.text.toString()) }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun executeAction(action: String, motif: String) {
        lifecycleScope.launch {
            when (action) {
                "valide" -> repository.validateDriverProfile(driverId, "")
                "rejete" -> repository.rejectDriverProfile(driverId, motif, "")
                "suspendu" -> repository.suspendDriverProfile(driverId, motif, "")
                "documents_complementaires_demandes" -> repository.requestAdditionalDocumentsForProfile(driverId, motif, "")
            }
            Toast.makeText(requireContext(), "Action effectuee", Toast.LENGTH_SHORT).show()
            loadData()
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
