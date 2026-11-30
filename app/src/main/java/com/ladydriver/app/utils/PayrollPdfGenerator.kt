package com.ladydriver.app.utils

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.ladydriver.app.models.Payroll
import com.ladydriver.app.models.User
import com.ladydriver.app.utils.Constants
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Locale

object PayrollPdfGenerator {

    fun generatePdf(
        context: Context,
        payroll: Payroll,
        user: User
    ): File? {
        return try {
            val document = PdfDocument()
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
            val page = document.startPage(pageInfo)
            val canvas: Canvas = page.canvas

            val titlePaint = Paint().apply {
                textSize = 20f
                color = Color.parseColor("#1E88E5")
                isFakeBoldText = true
            }
            val headerPaint = Paint().apply {
                textSize = 14f
                color = Color.parseColor("#333333")
                isFakeBoldText = true
            }
            val textPaint = Paint().apply {
                textSize = 12f
                color = Color.parseColor("#444444")
            }
            val labelPaint = Paint().apply {
                textSize = 11f
                color = Color.parseColor("#888888")
            }
            val linePaint = Paint().apply {
                color = Color.parseColor("#E5E7EB")
                strokeWidth = 1f
            }
            val totalPaint = Paint().apply {
                textSize = 16f
                color = Color.parseColor("#10B981")
                isFakeBoldText = true
            }

            val margin = 40f
            var y = 60f

            canvas.drawText("FICHE DE PAIE", margin, y, titlePaint)
            y += 30f
            canvas.drawLine(margin, y, 595f - margin, y, linePaint)
            y += 30f

            canvas.drawText("SafeRide - LadyDriver", margin, y, headerPaint)
            y += 25f

            val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())

            canvas.drawText("Chauffeur :", margin, y, labelPaint)
            canvas.drawText("${user.prenom} ${user.nom}", margin + 80f, y, textPaint)
            y += 18f
            canvas.drawText("Telephone :", margin, y, labelPaint)
            canvas.drawText(user.telephone.ifBlank { "N/A" }, margin + 80f, y, textPaint)
            y += 18f
            canvas.drawText("Email :", margin, y, labelPaint)
            canvas.drawText(user.email, margin + 80f, y, textPaint)
            y += 30f

            canvas.drawLine(margin, y, 595f - margin, y, linePaint)
            y += 25f

            canvas.drawText("PERIODE", margin, y, headerPaint)
            y += 20f
            canvas.drawText("Du : ${sdf.format(payroll.periodeDebut.toDate())}", margin, y, textPaint)
            y += 16f
            canvas.drawText("Au : ${sdf.format(payroll.periodeFin.toDate())}", margin, y, textPaint)
            y += 30f

            canvas.drawLine(margin, y, 595f - margin, y, linePaint)
            y += 25f

            canvas.drawText("DETAIL", margin, y, headerPaint)
            y += 22f

            canvas.drawText("Nombre de courses :", margin, y, textPaint)
            canvas.drawText("${payroll.nombreCourses}", 595f - margin - 60f, y, textPaint)
            y += 18f

            canvas.drawText("Revenus bruts :", margin, y, textPaint)
            canvas.drawText(Constants.formatAmount(payroll.revenusBruts), 595f - margin - 100f, y, textPaint)
            y += 18f

            canvas.drawText("Primes :", margin, y, textPaint)
            canvas.drawText("+ ${Constants.formatAmount(payroll.primes)}", 595f - margin - 100f, y, textPaint)
            y += 18f

            canvas.drawText("Retenues :", margin, y, textPaint)
            canvas.drawText("- ${Constants.formatAmount(payroll.retenues)}", 595f - margin - 100f, y, textPaint)
            y += 25f

            canvas.drawLine(margin, y, 595f - margin, y, linePaint)
            y += 20f

            canvas.drawText("MONTANT NET :", margin, y, headerPaint)
            canvas.drawText(Constants.formatAmount(payroll.montantNet), 595f - margin - 100f, y, totalPaint)
            y += 40f

            canvas.drawLine(margin, y, 595f - margin, y, linePaint)
            y += 20f

            canvas.drawText("Fiche generee le ${sdf.format(payroll.dateGeneration.toDate())}", margin, y, labelPaint)
            y += 14f
            canvas.drawText("Reference : ${payroll.id.take(16)}", margin, y, labelPaint)

            document.finishPage(page)

            val file = File(context.cacheDir, "fiche_paie_${payroll.id.take(12)}.pdf")
            FileOutputStream(file).use { out ->
                document.writeTo(out)
            }
            document.close()
            file
        } catch (e: Exception) {
            null
        }
    }
}
