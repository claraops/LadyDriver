package com.ladydriver.app.activities.passenger

import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.setPadding
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ladydriver.app.databinding.ActivityFavoriteAddressesBinding
import com.ladydriver.app.databinding.ItemFavoriteAddressBinding
import com.ladydriver.app.models.FavoriteAddress
import com.ladydriver.app.repository.FirebaseRepository
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

class FavoriteAddressesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityFavoriteAddressesBinding
    private val repository = FirebaseRepository()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFavoriteAddressesBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.btnAdd.setOnClickListener { showAddDialog() }
        loadFavorites()
    }

    private fun loadFavorites() {
        val uid = repository.getCurrentUser()?.uid ?: return
        lifecycleScope.launch {
            val favorites = repository.getFavoriteAddresses(uid)
            binding.recyclerView.adapter = FavoriteAdapter(favorites) { fav ->
                lifecycleScope.launch {
                    repository.deleteFavoriteAddress(uid, fav.id)
                    loadFavorites()
                }
            }
            binding.tvEmpty.visibility = if (favorites.isEmpty()) View.VISIBLE else View.GONE
            binding.recyclerView.visibility = if (favorites.isEmpty()) View.GONE else View.VISIBLE
        }
    }

    private fun showAddDialog() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), 0, dp(24), 0)
        }
        val etLabel = EditText(this).apply {
            hint = "Libellé (ex : Maison, Bureau)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isSingleLine = true
        }
        val etAdresse = EditText(this).apply {
            hint = "Adresse complète"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 2
        }
        root.addView(etLabel)
        root.addView(etAdresse)

        AlertDialog.Builder(this)
            .setTitle("Nouvelle adresse favorite")
            .setView(root)
            .setPositiveButton("Enregistrer") { _, _ ->
                val label = etLabel.text.toString().trim()
                val adresse = etAdresse.text.toString().trim()
                if (label.isEmpty() || adresse.isEmpty()) {
                    Toast.makeText(this, "Veuillez remplir le libellé et l'adresse", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                saveFavorite(label, adresse)
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun saveFavorite(label: String, adresse: String) {
        lifecycleScope.launch {
            val location = withContext(Dispatchers.IO) {
                try {
                    val geocoder = android.location.Geocoder(this@FavoriteAddressesActivity)
                    geocoder.getFromLocationName(adresse, 1)?.firstOrNull()
                } catch (e: Exception) {
                    null
                }
            }
            if (location == null) {
                Toast.makeText(this@FavoriteAddressesActivity, "Adresse introuvable, vérifiez la saisie", Toast.LENGTH_LONG).show()
                return@launch
            }
            val uid = repository.getCurrentUser()?.uid ?: return@launch
            val result = repository.addFavoriteAddress(
                uid,
                FavoriteAddress(label = label, adresse = adresse, lat = location.latitude, lng = location.longitude)
            )
            if (result.isSuccess) {
                Toast.makeText(this@FavoriteAddressesActivity, "Adresse enregistrée", Toast.LENGTH_SHORT).show()
                loadFavorites()
            } else {
                Toast.makeText(this@FavoriteAddressesActivity, "Erreur : ${result.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    inner class FavoriteAdapter(
        private val favorites: List<FavoriteAddress>,
        private val onDelete: (FavoriteAddress) -> Unit
    ) : RecyclerView.Adapter<FavoriteAdapter.ViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val binding = ItemFavoriteAddressBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return ViewHolder(binding)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            holder.bind(favorites[position])
        }

        override fun getItemCount() = favorites.size

        inner class ViewHolder(private val binding: ItemFavoriteAddressBinding) :
            RecyclerView.ViewHolder(binding.root) {
            fun bind(fav: FavoriteAddress) {
                binding.tvLabel.text = fav.label.ifBlank { "Adresse" }
                binding.tvAdresse.text = fav.adresse
                binding.btnDelete.setOnClickListener { onDelete(fav) }
            }
        }
    }
}