package com.ladydriver.app.activities.driver

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.ladydriver.app.data.MobileMoneyClient
import com.ladydriver.app.databinding.DialogWithdrawBinding
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch

/**
 * Boîte de dialogue de retrait des gains.
 *
 * La demande part vers `requestDriverPayout` : le serveur vérifie le solde réel
 * (driverBalances), réserve le montant puis déclenche le décaissement. Le client
 * ne peut jamais s'auto-créditer.
 */
object PayoutDialog {

    fun show(
        context: Context,
        owner: LifecycleOwner,
        available: Double,
        prefillPhone: String,
        onSuccess: () -> Unit
    ) {
        val binding = DialogWithdrawBinding.inflate(LayoutInflater.from(context))
        binding.radioOrange.isChecked = true
        binding.etPhone.setText(prefillPhone)
        binding.etAmount.setText(
            if (available >= Constants.MIN_PAYOUT_XAF) available.toInt().toString() else ""
        )

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle("Retirer mes gains")
            .setView(binding.root)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Demander", null)
            .create()

        dialog.setOnShowListener {
            val positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            positive.setOnClickListener {
                binding.tvError.visibility = View.GONE

                val amount = binding.etAmount.text?.toString()?.trim()?.toDoubleOrNull()
                if (amount == null || amount <= 0) {
                    showError(binding, "Saisissez un montant valide.")
                    return@setOnClickListener
                }
                if (amount < Constants.MIN_PAYOUT_XAF) {
                    showError(binding, "Le retrait minimum est de ${Constants.formatAmount(Constants.MIN_PAYOUT_XAF)}.")
                    return@setOnClickListener
                }
                if (amount > available) {
                    showError(binding, "Solde insuffisant (disponible : ${Constants.formatAmount(available)}).")
                    return@setOnClickListener
                }

                val phone = normalizePhone(binding.etPhone.text?.toString().orEmpty())
                if (phone == null) {
                    showError(binding, "Numéro Mobile Money invalide (ex. 6XX XXX XXX).")
                    return@setOnClickListener
                }

                val provider = if (binding.radioMtn.isChecked) {
                    Constants.PAYMENT_METHOD_MTN
                } else {
                    Constants.PAYMENT_METHOD_ORANGE
                }

                positive.isEnabled = false
                positive.text = "Envoi…"

                owner.lifecycleScope.launch {
                    MobileMoneyClient.requestPayout(amount, provider, phone)
                        .onSuccess {
                            dialog.dismiss()
                            onSuccess()
                        }
                        .onFailure { error ->
                            positive.isEnabled = true
                            positive.text = "Demander"
                            showError(binding, error.message ?: "La demande de retrait a échoué.")
                        }
                }
            }
        }

        dialog.show()
    }

    private fun showError(binding: DialogWithdrawBinding, message: String) {
        binding.tvError.text = message
        binding.tvError.visibility = View.VISIBLE
    }

    private fun normalizePhone(raw: String): String? {
        var digits = raw.filter { it.isDigit() }
        if (digits.startsWith("00237")) digits = digits.substring(5)
        if (digits.startsWith("237")) digits = digits.substring(3)
        return if (digits.length == 9 && digits.startsWith("6")) digits else null
    }
}
