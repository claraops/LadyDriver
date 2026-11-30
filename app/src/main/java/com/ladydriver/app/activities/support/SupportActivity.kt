package com.ladydriver.app.activities.support

import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.ladydriver.app.databinding.ActivitySupportBinding
import com.ladydriver.app.models.SupportTicket
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch

class SupportActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySupportBinding
    private val repository = FirebaseRepository()
    private val adapter = SupportTicketAdapter { ticket -> openTicket(ticket) }
    private var tickets = listOf<SupportTicket>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySupportBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }

        val categories = Constants.SUPPORT_CATEGORIES.map { Constants.SUPPORT_CATEGORY_NAMES[it] ?: it }
        binding.spinnerCategory.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, categories)
            .also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }

        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter

        binding.btnEnvoyer.setOnClickListener { submitTicket() }
        loadTickets()
    }

    private fun userRole(): String =
        getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE)
            .getString(Constants.PREF_USER_ROLE, "passenger") ?: "passenger"

    private fun loadTickets() {
        val uid = repository.getCurrentUser()?.uid ?: return
        lifecycleScope.launch {
            tickets = repository.getUserSupportTickets(uid)
            adapter.submitList(tickets)
            binding.tvEmpty.visibility = if (tickets.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun submitTicket() {
        val categoryKey = Constants.SUPPORT_CATEGORIES[binding.spinnerCategory.selectedItemPosition]
        val sujet = binding.etSujet.text.toString().trim()
        val message = binding.etMessage.text.toString().trim()
        if (sujet.isEmpty() || message.isEmpty()) {
            Toast.makeText(this, "Veuillez renseigner le sujet et le message", Toast.LENGTH_SHORT).show()
            return
        }
        lifecycleScope.launch {
            val result = repository.createSupportTicket(categoryKey, sujet, message, userRole())
            if (result.isSuccess) {
                Toast.makeText(this@SupportActivity, "Demande envoyée", Toast.LENGTH_SHORT).show()
                binding.etSujet.text.clear()
                binding.etMessage.text.clear()
                loadTickets()
            } else {
                Toast.makeText(this@SupportActivity, "Erreur : ${result.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun openTicket(ticket: SupportTicket) {
        val intent = android.content.Intent(this, SupportChatActivity::class.java)
        intent.putExtra("ticket_id", ticket.id)
        intent.putExtra("is_admin", false)
        startActivity(intent)
    }
}