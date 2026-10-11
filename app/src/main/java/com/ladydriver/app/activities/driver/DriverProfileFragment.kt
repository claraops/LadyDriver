package com.ladydriver.app.activities.driver

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.ladydriver.app.R
import com.ladydriver.app.activities.auth.LoginActivity
import com.ladydriver.app.activities.support.SupportActivity
import com.ladydriver.app.databinding.FragmentDriverProfileBinding
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File
import java.util.UUID

class DriverProfileFragment : Fragment() {

    private var _binding: FragmentDriverProfileBinding? = null
    private val binding get() = _binding!!
    private val repository = FirebaseRepository()
    private val storage = com.google.firebase.storage.FirebaseStorage.getInstance()

    private val imagePickerLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) uploadPhoto(uri)
    }

    private val cameraLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { success: Boolean ->
        if (success && cameraImageUri != null) uploadPhoto(cameraImageUri!!)
    }
    private var cameraImageUri: Uri? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentDriverProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        loadUserInfo()
        setupClickListeners()
    }

    override fun onResume() {
        super.onResume()
        loadUserInfo()
    }

    private fun loadUserInfo() {
        val currentUser = repository.getCurrentUser() ?: return
        lifecycleScope.launch {
            val userResult = repository.getUserData(currentUser.uid)
            if (userResult.isSuccess) {
                val user = userResult.getOrNull()!!
                val fullName = "${user.prenom} ${user.nom}"
                val initials = if (user.prenom.isNotBlank() && user.nom.isNotBlank()) {
                    "${user.prenom.first()}${user.nom.first()}".uppercase()
                } else { fullName.take(2).uppercase() }
                binding.tvAvatar.setImageDrawable(initialAvatar(initials))
                if (user.photoUrl.isNotBlank()) {
                    try {
                        com.bumptech.glide.Glide.with(requireContext())
                            .load(user.photoUrl)
                            .circleCrop()
                            .placeholder(initialAvatar(initials))
                            .into(binding.tvAvatar)
                    } catch (_: Exception) {
                        binding.tvAvatar.setImageDrawable(initialAvatar(initials))
                    }
                }
                binding.tvName.text = fullName
                binding.tvEmail.text = user.email
                binding.tvPhone.text = user.telephone.ifBlank { "Numero non renseigne" }
            }

            val driverResult = repository.getDriverData(currentUser.uid)
            if (driverResult.isSuccess) {
                val driver = driverResult.getOrNull()!!
                binding.tvName.text = driver.nomComplet.ifBlank { binding.tvName.text }
                updateProfileStatusBanner(driver.statutProfil)
            }
        }
    }

    private fun updateProfileStatusBanner(status: String) {
        val banner = binding.tvProfileStatusBanner
        val (text, color) = when (status) {
            Constants.DRIVER_PROFILE_PENDING -> "Profil en attente de validation" to android.graphics.Color.parseColor("#F59E0B")
            Constants.DRIVER_PROFILE_VALIDATED -> "Profil valide" to android.graphics.Color.parseColor("#10B981")
            Constants.DRIVER_PROFILE_REJECTED -> "Profil rejete" to android.graphics.Color.parseColor("#EF4444")
            Constants.DRIVER_PROFILE_SUSPENDED -> "Profil suspendu" to android.graphics.Color.parseColor("#6B7280")
            Constants.DRIVER_PROFILE_DOCS_REQUESTED -> "Documents complementaires demandes" to android.graphics.Color.parseColor("#3B82F6")
            else -> return
        }
        banner.text = text
        banner.setBackgroundColor(color)
        banner.visibility = View.VISIBLE
    }

    private fun setupClickListeners() {
        binding.tvAvatar.setOnClickListener { showPhotoPicker() }
        binding.layoutEditProfile.setOnClickListener { showEditProfileDialog() }
        binding.layoutPayment.setOnClickListener {
            Toast.makeText(requireContext(), "Paiement : Virement bancaire", Toast.LENGTH_SHORT).show()
        }
        binding.layoutHistory.setOnClickListener {
            startActivity(Intent(requireContext(), com.ladydriver.app.activities.passenger.PassengerHistoryActivity::class.java))
        }
        binding.layoutSettings.setOnClickListener {
            Toast.makeText(requireContext(), "Paramètres (bientôt disponible)", Toast.LENGTH_SHORT).show()
        }
        binding.layoutSupport.setOnClickListener {
            startActivity(Intent(requireContext(), SupportActivity::class.java))
        }
        binding.layoutLogout.setOnClickListener {
            AlertDialog.Builder(requireContext())
                .setTitle("Déconnexion")
                .setMessage("Voulez-vous vous déconnecter ?")
                .setPositiveButton("Se déconnecter") { _, _ ->
                    lifecycleScope.launch {
                        try { repository.logout(); requireActivity().getSharedPreferences(Constants.PREF_NAME, 0).edit().clear().apply() } catch (_: Exception) {}
                        startActivity(Intent(requireContext(), LoginActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK })
                        requireActivity().finish()
                    }
                }
                .setNegativeButton("Annuler", null)
                .show()
        }
        binding.layoutDeleteAccount.setOnClickListener { confirmDeleteAccount() }
    }

    private fun confirmDeleteAccount() {
        AlertDialog.Builder(requireContext())
            .setTitle("Supprimer mon compte")
            .setMessage("Voulez-vous vraiment supprimer définitivement votre compte ? Cette action est irréversible et effacera vos documents et cours.")
            .setPositiveButton("Supprimer") { _, _ ->
                val currentUser = repository.getCurrentUser() ?: return@setPositiveButton
                lifecycleScope.launch {
                    try { repository.deleteUser(currentUser.uid) } catch (_: Exception) {}
                    requireActivity().getSharedPreferences(Constants.PREF_NAME, 0).edit().clear().apply()
                    startActivity(Intent(requireContext(), LoginActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    })
                    requireActivity().finish()
                }
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun showPhotoPicker() {
        val options = arrayOf("Prendre une photo", "Choisir depuis la galerie")
        AlertDialog.Builder(requireContext())
            .setTitle("Photo de profil")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> openCamera()
                    1 -> imagePickerLauncher.launch("image/*")
                }
            }
            .show()
    }

    private fun openCamera() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 200)
            return
        }
        val photoFile = File.createTempFile("avatar_${UUID.randomUUID()}", ".jpg", requireContext().cacheDir)
        cameraImageUri = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.fileprovider", photoFile)
        cameraLauncher.launch(cameraImageUri!!)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        if (requestCode == 200 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) openCamera()
    }

    private fun uploadPhoto(uri: Uri) {
        val currentUser = repository.getCurrentUser() ?: return
        val ref = storage.reference.child("avatars/${currentUser.uid}_${UUID.randomUUID()}.jpg")

        lifecycleScope.launch {
            try {
                ref.putFile(uri).await()
                val downloadUrl = ref.downloadUrl.await()
                repository.updateUserProfilePhoto(currentUser.uid, downloadUrl.toString())
                Toast.makeText(requireContext(), "Photo de profil mise à jour", Toast.LENGTH_SHORT).show()
                loadUserInfo()
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Erreur : ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showEditProfileDialog() {
        val currentUser = repository.getCurrentUser() ?: return
        lifecycleScope.launch {
            val userResult = repository.getUserData(currentUser.uid)
            if (userResult.isFailure) return@launch
            val user = userResult.getOrNull()!!

            val builder = AlertDialog.Builder(requireContext())
            builder.setTitle("Modifier le profil")

            val view = layoutInflater.inflate(R.layout.dialog_edit_profile, null)
            val etPrenom = view.findViewById<EditText>(R.id.etPrenom)
            val etNom = view.findViewById<EditText>(R.id.etNom)
            val etTelephone = view.findViewById<EditText>(R.id.etTelephone)

            etPrenom.setText(user.prenom)
            etNom.setText(user.nom)
            etTelephone.setText(user.telephone)

            builder.setView(view)
            builder.setPositiveButton("Enregistrer") { _, _ ->
                val updates = mutableMapOf<String, Any>()
                if (etPrenom.text.toString().trim() != user.prenom) updates["prenom"] = etPrenom.text.toString().trim()
                if (etNom.text.toString().trim() != user.nom) updates["nom"] = etNom.text.toString().trim()
                if (etTelephone.text.toString().trim() != user.telephone) updates["telephone"] = etTelephone.text.toString().trim()

                if (updates.isNotEmpty()) {
                    lifecycleScope.launch {
                        val result = repository.updateUser(currentUser.uid, updates)
                        if (result.isSuccess) {
                            Toast.makeText(requireContext(), "Profil mis à jour", Toast.LENGTH_SHORT).show()
                            loadUserInfo()
                        } else {
                            Toast.makeText(requireContext(), "Erreur: ${result.exceptionOrNull()?.message}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            builder.setNegativeButton("Annuler", null)
            builder.show()
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }

    private fun initialAvatar(initials: String): android.graphics.drawable.Drawable {
        val size = 128
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val bg = Paint().apply {
            isAntiAlias = true
            color = ContextCompat.getColor(requireContext(), R.color.blue_primary)
        }
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, bg)
        val textPaint = Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.WHITE
            textSize = 44f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        val y = (size / 2f) - ((textPaint.descent() + textPaint.ascent()) / 2f)
        canvas.drawText(initials, size / 2f, y, textPaint)
        return BitmapDrawable(requireContext().resources, bitmap)
    }
}
