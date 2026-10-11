package com.ladydriver.app.activities.driver

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.ladydriver.app.databinding.ActivityDriverEarningsBinding
import com.ladydriver.app.repository.FirebaseRepository
import kotlinx.coroutines.launch

class DriverEarningsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDriverEarningsBinding
    private val repository = FirebaseRepository()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDriverEarningsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupToolbar()
        loadEarnings()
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
                    binding.tvBalance.text = String.format("%.2f €", d.argentDisponible)
                    binding.tvTotalEarned.text = String.format("%.2f €", d.argentGagne)
                    binding.tvTotalRides.text = "${d.nombreCourses} courses"
                    binding.tvWeeklyRides.text = "${d.nombreCourses} total"
                } else {
                    Toast.makeText(this@DriverEarningsActivity, "Impossible de charger les gains", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
