package com.ladydriver.app.models

import com.google.firebase.Timestamp
import java.io.Serializable

data class SupportTicket(
    var id: String = "",
    var userId: String = "",
    var userName: String = "",
    var userRole: String = "passenger",
    var categorie: String = "",
    var sujet: String = "",
    var message: String = "",
    var statut: String = "nouveau",
    var messages: List<SupportTicketMessage> = emptyList(),
    var createdAt: Timestamp = Timestamp.now(),
    var updatedAt: Timestamp = Timestamp.now()
) : Serializable

data class SupportTicketMessage(
    var authorId: String = "",
    var authorRole: String = "passenger",
    var message: String = "",
    var date: Timestamp = Timestamp.now()
) : Serializable