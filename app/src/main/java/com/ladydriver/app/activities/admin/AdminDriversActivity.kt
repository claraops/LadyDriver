package com.ladydriver.app.activities.admin

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.ladydriver.app.databinding.ActivityAdminDriversBinding
import com.ladydriver.app.models.Driver
import com.ladydriver.app.models.User
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch

class AdminDriversActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAdminDriversBinding
    private val repository = FirebaseRepository()
    private lateinit var adapter: DriverListAdapter
    private var allItems = listOf<Triple<Driver, User, Float>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAdminDriversBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = DriverListAdapter { driver ->
            val intent = Intent(this, AdminDriverDetailActivity::class.java)
            intent.putExtra("driver_id", driver.userId)
            startActivity(intent)
        }
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter

        setupFilters()
        loadDrivers()
    }

    private fun setupFilters() {
        val filters = listOf("Tous", "En attente", "Valides", "Rejetes", "Suspendus", "Docs demandes")
        binding.spinnerFilter.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, filters)
        when (intent.getStringExtra("profile_filter")) {
            Constants.DRIVER_PROFILE_PENDING -> binding.spinnerFilter.setSelection(1)
            Constants.DRIVER_PROFILE_VALIDATED -> binding.spinnerFilter.setSelection(2)
            Constants.DRIVER_PROFILE_REJECTED -> binding.spinnerFilter.setSelection(3)
            Constants.DRIVER_PROFILE_SUSPENDED -> binding.spinnerFilter.setSelection(4)
            Constants.DRIVER_PROFILE_DOCS_REQUESTED -> binding.spinnerFilter.setSelection(5)
        }
        binding.spinnerFilter.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                filterDrivers(filters[position])
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }
    }

    private fun filterDrivers(filter: String) {
        val filtered = when (filter) {
            "En attente" -> allItems.filter { it.first.statutProfil == "en_attente" }
            "Valides" -> allItems.filter { it.first.statutProfil == "valide" }
            "Rejetes" -> allItems.filter { it.first.statutProfil == "rejete" }
            "Suspendus" -> allItems.filter { it.first.statutProfil == "suspendu" }
            "Docs demandes" -> allItems.filter { it.first.statutProfil == "documents_complementaires_demandes" }
            else -> allItems
        }
        binding.tvCount.text = "${filtered.size} chauffeur(s)"
        adapter.submitList(filtered)
    }

    private fun loadDrivers() {
        binding.progressBar.visibility = View.VISIBLE
        lifecycleScope.launch {
            val drivers = repository.getAllDrivers()
            val items = mutableListOf<Triple<Driver, User, Float>>()
            for (driver in drivers) {
                val user = repository.getUserForDriver(driver.userId)
                val balance = repository.calculateDriverBalance(driver.userId)
                if (user != null) {
                    items.add(Triple(driver, user, balance.toFloat()))
                }
            }
            allItems = items
            binding.progressBar.visibility = View.GONE

            if (items.isEmpty()) {
                binding.tvEmpty.visibility = View.VISIBLE
                binding.recyclerView.visibility = View.GONE
            } else {
                binding.tvEmpty.visibility = View.GONE
                binding.recyclerView.visibility = View.VISIBLE
                filterDrivers(binding.spinnerFilter.selectedItem?.toString() ?: "Tous")
            }
        }
    }
}
