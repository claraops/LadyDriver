package com.ladydriver.app.activities.admin

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ladydriver.app.R
import com.ladydriver.app.databinding.ActivityAdminUsersBinding
import com.ladydriver.app.models.User
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch

class AdminUsersActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAdminUsersBinding
    private val repository = FirebaseRepository()
    private lateinit var adapter: UsersAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAdminUsersBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = UsersAdapter(
            onToggleVerify = { user, verified -> toggleVerify(user, verified) },
            onToggleStatus = { user, statut -> toggleStatus(user, statut) },
            onDelete = { user -> confirmDelete(user) }
        )
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter

        loadUsers()
    }

    private fun loadUsers() {
        binding.progressBar.visibility = View.VISIBLE
        lifecycleScope.launch {
            val users = repository.getAllUsers()
            binding.progressBar.visibility = View.GONE
            binding.tvCount.text = "${users.size} utilisateur(s)"
            if (users.isEmpty()) {
                binding.tvEmpty.visibility = View.VISIBLE
                binding.recyclerView.visibility = View.GONE
            } else {
                binding.tvEmpty.visibility = View.GONE
                binding.recyclerView.visibility = View.VISIBLE
                adapter.submitList(users)
            }
        }
    }

    private fun toggleVerify(user: User, verified: Boolean) {
        val uid = user.uid ?: return
        lifecycleScope.launch {
            repository.toggleUserVerification(uid, verified)
            Toast.makeText(this@AdminUsersActivity,
                if (verified) "${user.prenom} vérifié(e)" else "${user.prenom} non vérifié(e)",
                Toast.LENGTH_SHORT).show()
            loadUsers()
        }
    }

    private fun toggleStatus(user: User, statut: String) {
        lifecycleScope.launch {
            val result = repository.setUserStatus(
                user.uid, statut, repository.getCurrentUser()?.uid.orEmpty()
            )
            Toast.makeText(
                this@AdminUsersActivity,
                if (result.isSuccess) {
                    if (statut == Constants.USER_STATUS_BLOCKED) "Compte bloqué" else "Compte activé"
                } else "Échec : ${result.exceptionOrNull()?.message}",
                Toast.LENGTH_SHORT
            ).show()
            loadUsers()
        }
    }

    private fun confirmDelete(user: User) {
        AlertDialog.Builder(this)
            .setTitle("Supprimer l'utilisateur")
            .setMessage("Supprimer ${user.prenom} ${user.nom} ?")
            .setPositiveButton("Supprimer") { _, _ ->
                val uid = user.uid ?: return@setPositiveButton
                lifecycleScope.launch {
                    repository.deleteUser(uid)
                    Toast.makeText(this@AdminUsersActivity, "Utilisateur supprimé", Toast.LENGTH_SHORT).show()
                    loadUsers()
                }
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    class UsersAdapter(
        private val onToggleVerify: (User, Boolean) -> Unit,
        private val onToggleStatus: (User, String) -> Unit,
        private val onDelete: (User) -> Unit
    ) : RecyclerView.Adapter<UsersAdapter.ViewHolder>() {

        private var users = listOf<User>()

        fun submitList(list: List<User>) {
            users = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_admin_user, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            holder.bind(users[position])
        }

        override fun getItemCount() = users.size

        inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val tvInitials: TextView = itemView.findViewById(R.id.tvInitials)
            private val tvName: TextView = itemView.findViewById(R.id.tvName)
            private val tvEmail: TextView = itemView.findViewById(R.id.tvEmail)
            private val tvRole: TextView = itemView.findViewById(R.id.tvRole)
            private val btnToggleVerify: Button = itemView.findViewById(R.id.btnToggleVerify)
            private val btnToggleStatus: Button = itemView.findViewById(R.id.btnToggleStatus)
            private val btnDelete: Button = itemView.findViewById(R.id.btnDelete)

            fun bind(user: User) {
                val fullName = "${user.prenom} ${user.nom}"
                val initials = if (fullName.isNotBlank()) {
                    "${user.prenom.firstOrNull() ?: ""}${user.nom.firstOrNull() ?: ""}".uppercase()
                } else "U"
                tvInitials.text = initials
                tvName.text = fullName
                tvEmail.text = user.email
                val roleLabel = when (user.role) {
                    "driver" -> "Chauffeur"
                    "admin" -> "Admin"
                    else -> "Client"
                }
                tvRole.text = "$roleLabel · ${if (user.statut == Constants.USER_STATUS_BLOCKED) "Bloqué" else "Actif"}"

                btnToggleVerify.text = if (user.estVerifiee) "Vérifié ✓" else "Vérifier"
                btnToggleVerify.isEnabled = !user.estVerifiee

                val isBlocked = user.statut == Constants.USER_STATUS_BLOCKED
                btnToggleStatus.text = if (isBlocked) "Activer" else "Bloquer"
                btnToggleVerify.setOnClickListener {
                    onToggleVerify(user, !user.estVerifiee)
                }
                btnToggleStatus.setOnClickListener {
                    onToggleStatus(
                        user,
                        if (isBlocked) Constants.USER_STATUS_ACTIVE else Constants.USER_STATUS_BLOCKED
                    )
                }
                btnDelete.setOnClickListener { onDelete(user) }
            }
        }
    }
}
