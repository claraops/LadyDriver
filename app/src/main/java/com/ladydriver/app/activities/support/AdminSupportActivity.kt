package com.ladydriver.app.activities.support

import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.ladydriver.app.databinding.ActivityAdminSupportBinding
import com.ladydriver.app.models.SupportTicket
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

class AdminSupportActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAdminSupportBinding
    private val repository = FirebaseRepository()
    private val adapter = SupportTicketAdapter { ticket -> showTicketDialog(ticket) }
    private var allTickets = listOf<SupportTicket>()
    private val dateFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE)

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

    private fun showTicketDialog(ticket: SupportTicket) {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), 0, dp(24), 0)
        }
        ticket.messages.forEach { msg ->
            val roleLabel = when (msg.authorRole) {
                "admin" -> "Support"
                "driver" -> "Chauffeur"
                else -> "Client"
            }
            content.addView(TextView(this).apply {
                text = "$roleLabel · ${dateFmt.format(msg.date.toDate())}"
                setTextColor(Color.parseColor("#9CA3AF"))
                textSize = 12f
                setPadding(0, dp(8), 0, 0)
            })
            content.addView(TextView(this).apply {
                text = msg.message
                setTextColor(Color.parseColor("#1F2937"))
                textSize = 15f
                setPadding(0, dp(2), 0, dp(16))
            })
        }

        val author = ticket.userName.ifBlank { ticket.userId }
        content.addView(TextView(this).apply {
            text = "De : $author (${ticket.userRole}) · ${Constants.SUPPORT_CATEGORY_NAMES[ticket.categorie] ?: ticket.categorie} · Ouverte ${dateFmt.format(ticket.createdAt.toDate())} · Statut : ${ticket.statut}"
            setTextColor(Color.parseColor("#9CA3AF"))
            textSize = 12f
            setPadding(0, 0, 0, dp(8))
        }, 0)

        val etReply = EditText(this).apply {
            hint = "Répondre au client..."
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 2
            setBackgroundColor(Color.parseColor("#F3F4F6"))
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        content.addView(etReply)

        val builder = AlertDialog.Builder(this)
            .setTitle(ticket.sujet)
            .setView(content)
            .setPositiveButton("Répondre") { _, _ ->
                val reply = etReply.text.toString().trim()
                if (reply.isNotEmpty()) {
                    lifecycleScope.launch {
                        val result = repository.replySupportTicket(ticket.id, reply, "admin")
                        Toast.makeText(this@AdminSupportActivity,
                            if (result.isSuccess) "Réponse envoyée" else "Erreur : ${result.exceptionOrNull()?.message}",
                            Toast.LENGTH_SHORT).show()
                        loadTickets()
                    }
                }
            }
            .setNegativeButton("Fermer", null)

        if (ticket.statut != Constants.SUPPORT_STATUS_RESOLVED) {
            builder.setNeutralButton("Clôturer") { _, _ ->
                lifecycleScope.launch {
                    repository.resolveSupportTicket(ticket.id)
                    Toast.makeText(this@AdminSupportActivity, "Réclamation clôturée", Toast.LENGTH_SHORT).show()
                    loadTickets()
                }
            }
        }
        builder.show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}