package com.ladydriver.app.activities.driver

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.ladydriver.app.databinding.ActivityDriverEarningsBinding
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch

class DriverEarningsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDriverEarningsBinding
    private val repository = FirebaseRepository()
    private var availableBalance = 0.0
    private var userPhone = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDriverEarningsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupToolbar()
        binding.btnWithdraw.setOnClickListener { openWithdrawDialog() }
        loadEarnings()
    }

    private fun openWithdrawDialog() {
        if (availableBalance < Constants.MIN_PAYOUT_XAF) {
            Toast.makeText(
                this,
                "Solde insuffisant : minimum ${Constants.formatAmount(Constants.MIN_PAYOUT_XAF)}",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        PayoutDialog.show(
            context = this,
            owner = this,
            available = availableBalance,
            prefillPhone = userPhone,
            onSuccess = {
                Toast.makeText(this, "Demande de retrait envoyée", Toast.LENGTH_LONG).show()
                loadEarnings()
            }
        )
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun loadEarnings() {
        lifecycleScope.launch {
            val currentUser = repository.getCurrentUser()
            if (currentUser != null) {
                val driver = repository.getDriverData(currentUser.uid)
                if (driver.isSuccess) {
                    val d = driver.getOrNull()!!
                    availableBalance = d.argentDisponible
                    binding.tvBalance.text = Constants.formatAmount(d.argentDisponible)
                    binding.tvTotalEarned.text = Constants.formatAmount(d.argentGagne)
                    binding.tvTotalRides.text = "${d.nombreCourses} courses"
                    binding.tvWeeklyRides.text = "${d.nombreCourses} total"
                } else {
                    Toast.makeText(this@DriverEarningsActivity, "Impossible de charger les gains", Toast.LENGTH_SHORT).show()
                }
                repository.getUserData(currentUser.uid).getOrNull()?.let { userPhone = it.telephone }
            }
        }
    }
}
