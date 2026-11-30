package com.ladydriver.app.data

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/** Dialogue unique de partage de trajet : copier, envoyer à un contact, révoquer. */
object TripShareUi {

    const val REQUEST_PICK_CONTACT = 2407

    fun open(activity: AppCompatActivity, rideId: String) {
        val saved = TripShareClient.savedLink(activity, rideId)
        if (saved != null) {
            showDialog(activity, rideId, saved)
            return
        }
        activity.lifecycleScope.launch {
            val result = TripShareClient.createLink(rideId)
            if (result.isFailure) {
                Toast.makeText(
                    activity,
                    "Partage indisponible : ${result.exceptionOrNull()?.message}",
                    Toast.LENGTH_LONG
                ).show()
                return@launch
            }
            val url = result.getOrNull()!!
            TripShareClient.saveLink(activity, rideId, url)
            showDialog(activity, rideId, url)
        }
    }

    private fun showDialog(activity: AppCompatActivity, rideId: String, url: String) {
        val actions = arrayOf("Copier le lien", "Envoyer à un contact", "Révoquer le lien")
        AlertDialog.Builder(activity)
            .setTitle("Suivi en direct")
            .setMessage("Ce lien permet de suivre votre course jusqu'à sa fin. Il sera désactivé automatiquement à la fin du trajet.")
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> {
                        val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Lien de suivi", url))
                        Toast.makeText(activity, "Lien copié", Toast.LENGTH_SHORT).show()
                    }
                    1 -> {
                        val pick = Intent(Intent.ACTION_PICK, ContactsContract.Contacts.CONTENT_URI)
                        activity.startActivityForResult(pick, REQUEST_PICK_CONTACT)
                    }
                    2 -> activity.lifecycleScope.launch {
                        val result = TripShareClient.revokeLink(url)
                        if (result.isSuccess) {
                            TripShareClient.clearLink(activity, rideId)
                            Toast.makeText(activity, "Lien de suivi révoqué", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(
                                activity,
                                "Révocation impossible : ${result.exceptionOrNull()?.message}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            }
            .setNegativeButton("Fermer", null)
            .show()
    }

    fun handleContactResult(activity: AppCompatActivity, rideId: String, requestCode: Int, data: Intent?) {
        if (requestCode != REQUEST_PICK_CONTACT || data == null) return
        val contactUri = data.data ?: return
        val phone = phoneForContact(activity, contactUri)
        val url = TripShareClient.savedLink(activity, rideId) ?: return
        val text = "Suivez ma course LadyDriver en direct :\n$url"
        if (phone.isNullOrBlank()) {
            Toast.makeText(activity, "Aucun numéro pour ce contact", Toast.LENGTH_SHORT).show()
            return
        }
        val sms = Intent(Intent.ACTION_SENDTO).apply {
            this.data = Uri.parse("smsto:$phone")
            putExtra("sms_body", text)
        }
        runCatching { activity.startActivity(sms) }.onFailure {
            Toast.makeText(activity, "Aucune application SMS disponible", Toast.LENGTH_SHORT).show()
        }
    }

    private fun phoneForContact(context: Context, contactUri: Uri): String? {
        val projection = arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER)
        var cursor: Cursor? = null
        return try {
            cursor = context.contentResolver.query(contactUri, projection, null, null, null)
            if (cursor != null && cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                if (index >= 0) cursor.getString(index) else null
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            cursor?.close()
        }
    }
}
