package com.ladydriver.app.activities.driver

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.storage.FirebaseStorage
import com.ladydriver.app.R
import com.ladydriver.app.databinding.FragmentDriverDocumentsBinding
import com.ladydriver.app.models.DriverDocument
import com.ladydriver.app.repository.FirebaseRepository
import com.ladydriver.app.utils.Constants
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File
import java.util.UUID

class DriverDocumentsFragment : Fragment() {

    private var _binding: FragmentDriverDocumentsBinding? = null
    private val binding get() = _binding!!
    private val repository = FirebaseRepository()
    private val storage = FirebaseStorage.getInstance()
    private var currentUploadType: String? = null
    private var cameraImageUri: Uri? = null
    private lateinit var adapter: DocListAdapter

    private val imagePickerLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) uploadDocument(currentUploadType ?: "", uri)
    }

    private val cameraLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { success: Boolean ->
        if (success && cameraImageUri != null) uploadDocument(currentUploadType ?: "", cameraImageUri!!)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentDriverDocumentsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        adapter = DocListAdapter { docType ->
            showImagePicker(docType)
        }
        binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerView.adapter = adapter

        loadDocumentStatus()
    }

    private fun showImagePicker(type: String) {
        currentUploadType = type
        val options = arrayOf("Prendre une photo", "Choisir depuis la galerie", "Choisir un PDF")
        AlertDialog.Builder(requireContext())
            .setTitle("Ajouter un document")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> openCamera()
                    1 -> imagePickerLauncher.launch("image/*")
                    2 -> pdfPickerLauncher.launch("application/pdf")
                }
            }
            .show()
    }

    private val pdfPickerLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) uploadDocument(currentUploadType ?: "", uri)
    }

    private fun openCamera() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 100)
            return
        }
        val photoFile = File.createTempFile("doc_${UUID.randomUUID()}", ".jpg", requireContext().cacheDir)
        cameraImageUri = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.fileprovider", photoFile)
        cameraLauncher.launch(cameraImageUri!!)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        if (requestCode == 100 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            openCamera()
        }
    }

    private fun uploadDocument(type: String, fileUri: Uri) {
        val currentUser = repository.getCurrentUser() ?: return
        val mimeType = requireContext().contentResolver.getType(fileUri) ?: ""
        val extension = when {
            mimeType.contains("pdf") -> "pdf"
            mimeType.contains("image") -> "jpg"
            else -> "jpg"
        }
        val filename = "${currentUser.uid}/${type}_${UUID.randomUUID()}.$extension"
        val ref = storage.reference.child("documents/$filename")

        Toast.makeText(requireContext(), "Envoi du document...", Toast.LENGTH_SHORT).show()

        lifecycleScope.launch {
            try {
                val taskSnapshot = ref.putFile(fileUri).await()
                if (taskSnapshot.task.isSuccessful) {
                    val downloadUrl = ref.downloadUrl.await()
                    val result = repository.uploadDocument(currentUser.uid, type, downloadUrl.toString())
                    if (result.isSuccess) {
                        Toast.makeText(requireContext(), "Document envoye avec succes", Toast.LENGTH_SHORT).show()
                        loadDocumentStatus()
                    } else {
                        Toast.makeText(requireContext(), "Erreur enregistrement: ${result.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
                    }
                } else {
                    val ex = taskSnapshot.task.exception
                    Toast.makeText(requireContext(), "Erreur upload: ${ex?.message ?: "Upload echoue"}", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                val msg = when {
                    e.message?.contains("does not exist", true) == true ->
                        "Erreur Storage: Verifiez que Firebase Storage est active dans la console Firebase (Projet > Storage)"
                    e.message?.contains("permission", true) == true ->
                        "Erreur permission: Verifiez les regles Storage dans Firebase Console"
                    else -> "Erreur envoi: ${e.message}"
                }
                Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun loadDocumentStatus() {
        val currentUser = repository.getCurrentUser() ?: return
        binding.progressBar.visibility = View.VISIBLE
        lifecycleScope.launch {
            val docs = repository.getAllDriverDocuments(currentUser.uid)
            val driverResult = repository.getDriverData(currentUser.uid)
            val driver = driverResult.getOrNull()

            binding.progressBar.visibility = View.GONE

            val profileStatus = driver?.statutProfil ?: Constants.DRIVER_PROFILE_PENDING
            val statusText = when (profileStatus) {
                Constants.DRIVER_PROFILE_PENDING -> "Profil en attente de validation"
                Constants.DRIVER_PROFILE_VALIDATED -> "Profil valide - vous pouvez passer en ligne"
                Constants.DRIVER_PROFILE_REJECTED -> "Profil rejete"
                Constants.DRIVER_PROFILE_SUSPENDED -> "Profil suspendu"
                Constants.DRIVER_PROFILE_DOCS_REQUESTED -> "Documents complementaires demandes"
                else -> "Statut inconnu"
            }
            val statusColor = when (profileStatus) {
                Constants.DRIVER_PROFILE_VALIDATED -> Color.parseColor("#10B981")
                Constants.DRIVER_PROFILE_REJECTED -> Color.parseColor("#EF4444")
                Constants.DRIVER_PROFILE_SUSPENDED -> Color.parseColor("#6B7280")
                Constants.DRIVER_PROFILE_DOCS_REQUESTED -> Color.parseColor("#3B82F6")
                else -> Color.parseColor("#F59E0B")
            }
            binding.tvProfileStatus.text = statusText

            val validatedCount = docs.count { it.statut == Constants.DOC_STATUS_VALIDATED }
            val totalRequired = Constants.ALL_DOCUMENT_TYPES.size
            if (validatedCount == totalRequired) {
                binding.tvGlobalStatus.text = "Tous les documents sont valides ($validatedCount/$totalRequired)"
                binding.tvGlobalStatus.setBackgroundColor(Color.parseColor("#D1FAE5"))
                binding.tvGlobalStatus.setTextColor(Color.parseColor("#065F46"))
            } else {
                binding.tvGlobalStatus.text = "$validatedCount/$totalRequired documents valides"
                binding.tvGlobalStatus.setBackgroundColor(Color.parseColor("#FEF3C7"))
                binding.tvGlobalStatus.setTextColor(Color.parseColor("#92400E"))
            }

            adapter.submitList(docs)
        }
    }

    inner class DocListAdapter(
        private val onUpload: (String) -> Unit
    ) : RecyclerView.Adapter<DocListAdapter.ViewHolder>() {

        private var docs = listOf<DriverDocument>()

        fun submitList(list: List<DriverDocument>) {
            docs = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            return ViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_driver_document, parent, false))
        }

        override fun getItemCount() = Constants.ALL_DOCUMENT_TYPES.size

        override fun getItemViewType(position: Int) = position

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val docType = Constants.ALL_DOCUMENT_TYPES[position]
            val existingDoc = docs.find { it.type == docType }
            holder.bindWithDocType(docType, existingDoc)
        }

        inner class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            private val tvDocType: TextView = v.findViewById(R.id.tvDocType)
            private val tvDocStatus: TextView = v.findViewById(R.id.tvDocStatus)
            private val tvAdminComment: TextView = v.findViewById(R.id.tvAdminComment)
            private val btnUpload: View = v.findViewById(R.id.btnUpload)

            fun bindWithDocType(docType: String, existingDoc: DriverDocument?) {
                tvDocType.text = Constants.DOCUMENT_TYPE_NAMES[docType] ?: docType

                if (existingDoc != null) {
                    val (statusText, statusColor) = when (existingDoc.statut) {
                        Constants.DOC_STATUS_VALIDATED -> "Valide" to Color.parseColor("#10B981")
                        Constants.DOC_STATUS_REJECTED -> "Rejete" to Color.parseColor("#EF4444")
                        Constants.DOC_STATUS_ADDITIONAL_REQUESTED -> "Complementaire requis" to Color.parseColor("#3B82F6")
                        else -> "En attente" to Color.parseColor("#F59E0B")
                    }
                    tvDocStatus.text = statusText
                    tvDocStatus.setTextColor(statusColor)

                    if (existingDoc.commentaireAdmin.isNotBlank()) {
                        tvAdminComment.text = existingDoc.commentaireAdmin
                        tvAdminComment.visibility = View.VISIBLE
                    } else {
                        tvAdminComment.visibility = View.GONE
                    }

                    if (existingDoc.statut == Constants.DOC_STATUS_VALIDATED) {
                        btnUpload.visibility = View.GONE
                    } else {
                        btnUpload.visibility = View.VISIBLE
                        btnUpload.setOnClickListener { onUpload(docType) }
                    }
                } else {
                    tvDocStatus.text = "Non depose"
                    tvDocStatus.setTextColor(Color.parseColor("#9CA3AF"))
                    tvAdminComment.visibility = View.GONE
                    btnUpload.visibility = View.VISIBLE
                    btnUpload.setOnClickListener { onUpload(docType) }
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
