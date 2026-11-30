package com.ladydriver.app.activities.support

import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.ladydriver.app.databinding.ActivityAdminSupportBinding
import com.ladydriver.app.models.SupportTicket
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch

class AdminSupportActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAdminSupportBinding
    private val repository = FirebaseRepository()
    private val adapter = SupportTicketAdapter { ticket -> openTicket(ticket) }
    private var allTickets = listOf<SupportTicket>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAdminSupportBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }

        val filters = listOf("Toutes", "Nouvelles", "En cours", "Résolues")
        binding.spinnerFilter.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, filters)
            .also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }

        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter

        binding.spinnerFilter.setOnItemSelectedListener(object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                applyFilter()
            }

            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        })

        loadTickets()
    }

    private fun activeStatusFilter(): String? = when (binding.spinnerFilter.selectedItemPosition) {
        0 -> null
        1 -> Constants.SUPPORT_STATUS_NEW
        2 -> Constants.SUPPORT_STATUS_IN_PROGRESS
        3 -> Constants.SUPPORT_STATUS_RESOLVED
        else -> null
    }

    private fun loadTickets() {
        lifecycleScope.launch {
            allTickets = repository.getAllSupportTickets()
            applyFilter()
        }
    }

    private fun applyFilter() {
        val filter = activeStatusFilter()
        val list = when (filter) {
            null -> allTickets
            else -> allTickets.filter { it.statut == filter }
        }
        adapter.submitList(list)
        binding.tvCount.text = "${list.size}"
        binding.tvEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun openTicket(ticket: SupportTicket) {
        val intent = android.content.Intent(this, SupportChatActivity::class.java)
        intent.putExtra("ticket_id", ticket.id)
        intent.putExtra("is_admin", true)
        startActivity(intent)
    }
}