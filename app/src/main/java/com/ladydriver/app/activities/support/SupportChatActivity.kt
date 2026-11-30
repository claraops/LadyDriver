package com.ladydriver.app.activities.support

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.ladydriver.app.databinding.ActivitySupportChatBinding
import com.ladydriver.app.models.SupportTicket
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

/** Écran de conversation dédié, partagé par les clients et l'administration. */
class SupportChatActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySupportChatBinding
    private val repository = FirebaseRepository()
    private lateinit var adapter: SupportChatAdapter
    private var ticketId = ""
    private var ticket: SupportTicket? = null
    private var isAdmin = false
    private val dateFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySupportChatBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ticketId = intent.getStringExtra("ticket_id").orEmpty()
        isAdmin = intent.getBooleanExtra("is_admin", false)
        if (ticketId.isBlank()) {
            Toast.makeText(this, "Réclamation introuvable", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        binding.toolbar.setNavigationOnClickListener { finish() }
        adapter = SupportChatAdapter(if (isAdmin) "admin" else userRole())
        binding.recyclerView.layoutManager = LinearLayoutManager(this).apply {
            stackFromEnd = true
        }
        binding.recyclerView.adapter = adapter
        binding.btnResolve.visibility = if (isAdmin) View.VISIBLE else View.GONE

        binding.btnSend.setOnClickListener { sendMessage() }
        binding.btnResolve.setOnClickListener { resolveTicket() }

        loadTicket()
    }

    private fun userRole(): String =
        getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE)
            .getString(Constants.PREF_USER_ROLE, "passenger") ?: "passenger"

    private fun loadTicket() {
        binding.progressBar.visibility = View.VISIBLE
        lifecycleScope.launch {
            ticket = repository.getSupportTicketById(ticketId)
            binding.progressBar.visibility = View.GONE
            val current = ticket
            if (current == null) {
                Toast.makeText(this@SupportChatActivity, "Réclamation introuvable", Toast.LENGTH_SHORT).show()
                finish()
                return@launch
            }
            binding.tvSubject.text = current.sujet.ifBlank { "Réclamation" }
            binding.tvMeta.text = listOfNotNull(
                current.userName.ifBlank { current.userId },
                Constants.SUPPORT_CATEGORY_NAMES[current.categorie] ?: current.categorie,
                try { dateFmt.format(current.createdAt.toDate()) } catch (e: Exception) { null },
                current.statut
            ).joinToString(" · ")
            binding.tvOriginal.text = current.message
            adapter.submitList(current.messages)
            binding.recyclerView.scrollToPosition(adapter.itemCount - 1)
        }
    }

    private fun sendMessage() {
        val text = binding.etMessage.text.toString().trim()
        if (text.isBlank()) return
        binding.btnSend.isEnabled = false
        lifecycleScope.launch {
            val result = repository.replySupportTicket(
                ticketId, text, if (isAdmin) "admin" else userRole()
            )
            binding.btnSend.isEnabled = true
            if (result.isSuccess) {
                binding.etMessage.text.clear()
                loadTicket()
            } else {
                Toast.makeText(
                    this@SupportChatActivity,
                    "Erreur : ${result.exceptionOrNull()?.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun resolveTicket() {
        lifecycleScope.launch {
            val result = repository.resolveSupportTicket(ticketId)
            Toast.makeText(
                this@SupportChatActivity,
                if (result.isSuccess) "Réclamation résolue" else "Erreur : ${result.exceptionOrNull()?.message}",
                Toast.LENGTH_SHORT
            ).show()
            if (result.isSuccess) loadTicket()
        }
    }
}
