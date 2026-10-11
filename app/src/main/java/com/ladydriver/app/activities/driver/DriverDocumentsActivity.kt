package com.ladydriver.app.activities.driver

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.google.firebase.storage.FirebaseStorage
import com.ladydriver.app.databinding.ActivityDriverDocumentsBinding
import com.ladydriver.app.repository.FirebaseRepository
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File
import java.util.UUID

class DriverDocumentsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDriverDocumentsBinding
    private val repository = FirebaseRepository()
    private val storage = FirebaseStorage.getInstance()

    private var currentUploadType: String? = null
    private var cameraImageUri: Uri? = null

    private val imagePickerLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            uploadDocument(currentUploadType ?: "", uri)
        }
    }

    private val cameraLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        if (success && cameraImageUri != null) {
            uploadDocument(currentUploadType ?: "", cameraImageUri!!)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDriverDocumentsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupToolbar()
        setupButtons()
        loadDocumentStatus()
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupButtons() {
        binding.btnUploadLicense.setOnClickListener { showImagePicker("permis") }
        binding.btnUploadInsurance.setOnClickListener { showImagePicker("assurance") }
        binding.btnUploadRegistration.setOnClickListener { showImagePicker("carte_grise") }
    }

    private fun showImagePicker(type: String) {
        currentUploadType = type
        val options = arrayOf("Prendre une photo", "Choisir depuis la galerie")
        AlertDialog.Builder(this)
            .setTitle("Ajouter un document")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> openCamera()
                    1 -> imagePickerLauncher.launch("image/*")
                }
            }
            .show()
    }

    private fun openCamera() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 100)
            return
        }
        val photoFile = File.createTempFile("doc_${UUID.randomUUID()}", ".jpg", cacheDir)
        cameraImageUri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", photoFile)
        cameraLauncher.launch(cameraImageUri!!)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            openCamera()
        } else {
            Toast.makeText(this, "Permission caméra refusée", Toast.LENGTH_SHORT).show()
        }
    }

    private fun uploadDocument(type: String, imageUri: Uri) {
        val currentUser = repository.getCurrentUser() ?: run {
            Toast.makeText(this, "Veuillez vous connecter", Toast.LENGTH_SHORT).show()
            return
        }

        val mimeType = contentResolver.getType(imageUri) ?: ""
        val extension = if (mimeType.contains("pdf")) "pdf" else "jpg"
        val filename = "${currentUser.uid}/${type}_${UUID.randomUUID()}.$extension"
        val ref = storage.reference.child("documents/$filename")

        Toast.makeText(this, "Envoi du document...", Toast.LENGTH_SHORT).show()

        lifecycleScope.launch {
            try {
                ref.putFile(imageUri).await()
                val downloadUrl = ref.downloadUrl.await()

                val result = repository.uploadDocument(currentUser.uid, type, downloadUrl.toString())
                if (result.isSuccess) {
                    Toast.makeText(this@DriverDocumentsActivity, "Document envoye avec succes", Toast.LENGTH_SHORT).show()
                    loadDocumentStatus()
                } else {
                    Toast.makeText(this@DriverDocumentsActivity, "Erreur enregistrement", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                val msg = when {
                    e.message?.contains("does not exist", true) == true ->
                        "Erreur Storage: Verifiez que Firebase Storage est active dans la console Firebase"
                    else -> "Erreur envoi: ${e.message}"
                }
                Toast.makeText(this@DriverDocumentsActivity, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun loadDocumentStatus() {
        val currentUser = repository.getCurrentUser() ?: return

        lifecycleScope.launch {
            val docs = repository.getDriverDocuments(currentUser.uid)
            var allValid = true

            for (doc in docs) {
                val type = doc["type"] as? String ?: continue
                val status = doc["statut"] as? String ?: ""

                when (type) {
                    "permis" -> updateStatusUI(binding.tvLicenseStatus, status).also { if (it) allValid = false }
                    "assurance" -> updateStatusUI(binding.tvInsuranceStatus, status).also { if (it) allValid = false }
                    "carte_grise" -> updateStatusUI(binding.tvRegistrationStatus, status).also { if (it) allValid = false }
                }
            }

            when {
                docs.isEmpty() -> {
                    binding.tvGlobalStatus.text = "Aucun document téléchargé"
                    binding.tvGlobalStatus.setTextColor(android.graphics.Color.parseColor("#EF4444"))
                }
                allValid -> {
                    binding.tvGlobalStatus.text = "✓ Tous les documents sont validés"
                    binding.tvGlobalStatus.setTextColor(android.graphics.Color.parseColor("#10B981"))
                }
                else -> {
                    binding.tvGlobalStatus.text = "En attente de validation"
                    binding.tvGlobalStatus.setTextColor(android.graphics.Color.parseColor("#F59E0B"))
                }
            }
        }
    }

    private fun updateStatusUI(textView: android.widget.TextView, status: String): Boolean {
        textView.text = when (status) {
            "valide" -> "✓ Validé"
            "refuse" -> "✗ Refusé"
            else -> "⏳ En attente"
        }
        textView.setTextColor(
            when (status) {
                "valide" -> android.graphics.Color.parseColor("#10B981")
                "refuse" -> android.graphics.Color.parseColor("#EF4444")
                else -> android.graphics.Color.parseColor("#F59E0B")
            }
        )
        return status != "valide"
    }
}
