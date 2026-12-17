package com.barbershop.crm.core.utils

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.barbershop.crm.data.models.CashClosingReportDto
import com.barbershop.crm.data.models.ClosingBarberSummaryDto
import java.io.File
import java.io.FileOutputStream

object ClosingPdfUtils {

    fun generateBarberPdf(
        context: Context,
        report: CashClosingReportDto,
        summary: ClosingBarberSummaryDto?,
        salonName: String
    ): Uri? {
        return try {
            val dir = File(context.filesDir, "invoices")
            if (!dir.exists()) dir.mkdirs()

            val bId = summary?.barberId
            val barberName = summary?.barberName ?: report.barberName ?: "Barbero"
            val services = if (bId != null) report.services.filter { it.barberId == bId } else report.services

            val pdfFile = File(dir, "liquidacion_barbero_${report.id}_${bId ?: 0}.pdf")
            val doc = PdfDocument()
            val pageHeight = maxOf(842, 340 + services.size * 28)
            val pageInfo = PdfDocument.PageInfo.Builder(595, pageHeight, 1).create()
            val page = doc.startPage(pageInfo)
            val canvas = page.canvas

            val headerPaint = Paint().apply { color = Color.parseColor("#0F172A") }
            val titlePaint = Paint().apply {
                color = Color.parseColor("#F59E0B")
                textSize = 20f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val whitePaint = Paint().apply { color = Color.WHITE; textSize = 12f }
            val boldPaint = Paint().apply {
                color = Color.parseColor("#0F172A")
                textSize = 13f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint().apply { color = Color.parseColor("#334155"); textSize = 10.5f }
            val linePaint = Paint().apply { color = Color.parseColor("#CBD5E1"); strokeWidth = 1f }

            canvas.drawRect(0f, 0f, 595f, 95f, headerPaint)
            canvas.drawText(salonName, 32f, 40f, titlePaint)
            canvas.drawText("Liquidación de Barbero · $barberName · Cierre #${report.id}", 32f, 68f, whitePaint)

            var y = 126f
            val totalEarned = summary?.totalBarberEarnings ?: report.totalBarberPayouts
            val held = summary?.moneyHeldByBarber ?: 0.0
            val netDebt = summary?.netDebtAmount ?: totalEarned
            val saldoLine = when (summary?.debtor) {
                "shop_owes_barber" -> "ENTREGAR AL BARBERO: ${formatPrice(netDebt)}"
                "barber_owes_shop" -> "BARBERO DEBE ENTREGAR: ${formatPrice(netDebt)}"
                else -> "SALDO SALDADO: \$0"
            }

            canvas.drawText(saldoLine, 32f, y, boldPaint)
            y += 20f
            canvas.drawText(
                "Ganancia total barbero: ${formatPrice(totalEarned)}  |  Retenido: ${formatPrice(held)}  |  Cortes: ${services.size}",
                32f,
                y,
                bodyPaint
            )
            y += 18f
            canvas.drawLine(32f, y, 563f, y, linePaint)
            y += 20f

            canvas.drawText("Fecha", 32f, y, boldPaint)
            canvas.drawText("Servicio", 115f, y, boldPaint)
            canvas.drawText("Total", 390f, y, boldPaint)
            canvas.drawText("Ganó Barbero", 470f, y, boldPaint)
            y += 10f
            canvas.drawLine(32f, y, 563f, y, linePaint)
            y += 16f

            services.forEach { s ->
                val dateTxt = s.createdAt?.take(16)?.replace("T", " ") ?: ""
                canvas.drawText(dateTxt, 32f, y, bodyPaint)
                canvas.drawText(s.serviceName.take(36), 115f, y, bodyPaint)
                canvas.drawText(formatPrice(s.price), 390f, y, bodyPaint)
                canvas.drawText(formatPrice(s.barberEarnings), 470f, y, bodyPaint)
                y += 22f
            }

            doc.finishPage(page)
            FileOutputStream(pdfFile).use { out -> doc.writeTo(out) }
            doc.close()

            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
        } catch (e: Exception) {
            Toast.makeText(context, "Error generando PDF: ${e.message}", Toast.LENGTH_LONG).show()
            null
        }
    }

    fun generateOwnerPdf(
        context: Context,
        report: CashClosingReportDto,
        salonName: String
    ): Uri? {
        return try {
            val dir = File(context.filesDir, "invoices")
            if (!dir.exists()) dir.mkdirs()

            val pdfFile = File(dir, "liquidacion_dueno_${report.id}.pdf")
            val doc = PdfDocument()
            val pageHeight = maxOf(842, 360 + report.services.size * 26)
            val pageInfo = PdfDocument.PageInfo.Builder(595, pageHeight, 1).create()
            val page = doc.startPage(pageInfo)
            val canvas = page.canvas

            val headerPaint = Paint().apply { color = Color.parseColor("#0F172A") }
            val titlePaint = Paint().apply {
                color = Color.parseColor("#F59E0B")
                textSize = 20f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val whitePaint = Paint().apply { color = Color.WHITE; textSize = 12f }
            val boldPaint = Paint().apply {
                color = Color.parseColor("#0F172A")
                textSize = 12.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint().apply { color = Color.parseColor("#334155"); textSize = 10f }
            val linePaint = Paint().apply { color = Color.parseColor("#CBD5E1"); strokeWidth = 1f }

            canvas.drawRect(0f, 0f, 595f, 95f, headerPaint)
            canvas.drawText(salonName, 32f, 40f, titlePaint)
            canvas.drawText("Reporte Dueño / Salón · Cierre #${report.id}", 32f, 68f, whitePaint)

            var y = 126f
            canvas.drawText(
                "Bruto: ${formatPrice(report.totalGrossRevenue)}  |  Barberos: ${formatPrice(report.totalBarberPayouts)}  |  Ganancia Dueño: ${formatPrice(report.netAdminProfit)}",
                32f,
                y,
                boldPaint
            )
            y += 18f
            canvas.drawLine(32f, y, 563f, y, linePaint)
            y += 20f

            canvas.drawText("Barbero", 32f, y, boldPaint)
            canvas.drawText("Servicio", 145f, y, boldPaint)
            canvas.drawText("Total", 345f, y, boldPaint)
            canvas.drawText("Barbero", 420f, y, boldPaint)
            canvas.drawText("Dueño", 498f, y, boldPaint)
            y += 10f
            canvas.drawLine(32f, y, 563f, y, linePaint)
            y += 16f

            report.services.forEach { s ->
                canvas.drawText(s.barberName.take(16), 32f, y, bodyPaint)
                canvas.drawText(s.serviceName.take(28), 145f, y, bodyPaint)
                canvas.drawText(formatPrice(s.price), 345f, y, bodyPaint)
                canvas.drawText(formatPrice(s.barberEarnings), 420f, y, bodyPaint)
                canvas.drawText(formatPrice(s.shopEarnings), 498f, y, bodyPaint)
                y += 20f
            }

            doc.finishPage(page)
            FileOutputStream(pdfFile).use { out -> doc.writeTo(out) }
            doc.close()

            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
        } catch (e: Exception) {
            Toast.makeText(context, "Error generando PDF: ${e.message}", Toast.LENGTH_LONG).show()
            null
        }
    }

    fun sharePdf(context: Context, uri: Uri, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Enviar $title por WhatsApp o PDF"))
    }
}
