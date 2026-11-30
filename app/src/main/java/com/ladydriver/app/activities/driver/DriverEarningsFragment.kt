package com.ladydriver.app.activities.driver

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.ladydriver.app.data.MobileMoneyClient
import com.ladydriver.app.databinding.FragmentDriverEarningsBinding
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch

class DriverEarningsFragment : Fragment() {

    private var _binding: FragmentDriverEarningsBinding? = null
    private val binding get() = _binding!!
    private val repository = FirebaseRepository()
    private var availableBalance = 0.0
    private var userPhone = ""

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentDriverEarningsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.btnWithdraw.setOnClickListener { openWithdrawDialog() }
        loadEarnings()
    }

    private fun openWithdrawDialog() {
        if (availableBalance < Constants.MIN_PAYOUT_XAF) {
            Toast.makeText(
                requireContext(),
                "Solde insuffisant : minimum ${Constants.formatAmount(Constants.MIN_PAYOUT_XAF)}",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        PayoutDialog.show(
            context = requireContext(),
            owner = viewLifecycleOwner,
            available = availableBalance,
            prefillPhone = userPhone,
            onSuccess = {
                Toast.makeText(requireContext(), "Demande de retrait envoyée", Toast.LENGTH_LONG).show()
                loadEarnings()
            }
        )
    }

    private fun loadEarnings() {
        lifecycleScope.launch {
            val currentUser = repository.getCurrentUser() ?: return@launch
            val driver = repository.getDriverData(currentUser.uid)
            if (driver.isSuccess) {
                val d = driver.getOrNull()!!
                availableBalance = d.argentDisponible
                binding.tvBalance.text = Constants.formatAmount(d.argentDisponible)
                binding.tvTotalEarned.text = Constants.formatAmount(d.argentGagne)
                binding.tvTotalRides.text = "${d.nombreCourses} courses"
                binding.tvWeeklyRides.text = "${d.nombreCourses} total"
            } else {
                Toast.makeText(requireContext(), "Impossible de charger les gains", Toast.LENGTH_SHORT).show()
            }
            repository.getUserData(currentUser.uid).getOrNull()?.let { userPhone = it.telephone }
            promptPendingCashPayments(currentUser.uid)
        }
    }

    /**
     * Propose à la chauffeuse de confirmer les courses réglées en espèces
     * dont le paiement est encore en attente. Seul le serveur crédite ensuite
     * son solde (endpoint confirmCashPayment).
     */
    private fun promptPendingCashPayments(driverId: String) {
        lifecycleScope.launch {
            val pending = repository.getPendingCashPayments(driverId)
            if (pending.isEmpty()) return@launch
            val payment = pending.first()
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Paiement en espèces")
                .setMessage(
                    "Confirmez-vous avoir reçu ${Constants.formatAmount(payment.montant)} " +
                        "en espèces pour cette course ?"
                )
                .setNegativeButton("Plus tard", null)
                .setPositiveButton("Oui, reçu") { _, _ ->
                    lifecycleScope.launch {
                        MobileMoneyClient.confirmCashPayment(payment.id)
                            .onSuccess {
                                Toast.makeText(
                                    requireContext(),
                                    "Paiement confirmé, gains crédités",
                                    Toast.LENGTH_SHORT
                                ).show()
                                loadEarnings()
                            }
                            .onFailure { error ->
                                Toast.makeText(
                                    requireContext(),
                                    error.message ?: "Confirmation impossible",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                    }
                }
                .show()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
