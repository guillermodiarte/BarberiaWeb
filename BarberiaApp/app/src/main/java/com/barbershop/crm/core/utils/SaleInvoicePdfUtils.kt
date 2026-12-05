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
import com.barbershop.crm.data.models.ProductSaleDto
import java.io.File
import java.io.FileOutputStream

object SaleInvoicePdfUtils {

    fun generateInvoicePdf(
        context: Context,
        sale: ProductSaleDto,
        salonName: String
    ): Uri? = generateBatchInvoicePdf(context, listOf(sale), salonName)

    fun generateBatchInvoicePdf(
        context: Context,
        sales: List<ProductSaleDto>,
        salonName: String
    ): Uri? {
        if (sales.isEmpty()) return null
        val first = sales.first()
        return try {
            val invoicesDir = File(context.filesDir, "invoices")
            if (!invoicesDir.exists()) invoicesDir.mkdirs()

            val pdfFile = File(invoicesDir, "factura_venta_${first.id}.pdf")
            val doc = PdfDocument()
            val pageHeight = maxOf(842, 340 + sales.size * 58)
            val pageInfo = PdfDocument.PageInfo.Builder(595, pageHeight, 1).create()
            val page = doc.startPage(pageInfo)
            val canvas = page.canvas

            val headerPaint = Paint().apply { color = Color.parseColor("#0F172A") }
            val titlePaint = Paint().apply {
                color = Color.parseColor("#F59E0B")
                textSize = 24f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val whiteBoldPaint = Paint().apply {
                color = Color.WHITE
                textSize = 15f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val whiteSubPaint = Paint().apply {
                color = Color.parseColor("#CBD5E1")
                textSize = 11f
            }
            val sectionPaint = Paint().apply {
                color = Color.parseColor("#0F172A")
                textSize = 14f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint().apply {
                color = Color.parseColor("#334155")
                textSize = 12f
            }
            val totalPaint = Paint().apply {
                color = Color.parseColor("#0F172A")
                textSize = 20f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val linePaint = Paint().apply {
                color = Color.parseColor("#CBD5E1")
                strokeWidth = 1.5f
            }

            // Header
            canvas.drawRect(0f, 0f, 595f, 110f, headerPaint)
            canvas.drawText(salonName, 36f, 48f, titlePaint)
            canvas.drawText("Comprobante de Venta", 36f, 72f, whiteSubPaint)
            canvas.drawText("FACTURA #${first.id.toString().padStart(5, '0')}", 410f, 46f, whiteBoldPaint)
            canvas.drawText(first.createdAt.take(16).replace("T", " "), 410f, 68f, whiteSubPaint)

            var y = 150f
            canvas.drawText("DATOS DEL CLIENTE", 36f, y, sectionPaint)
            y += 24f
            canvas.drawText("Cliente: ${first.customerName ?: "Cliente Ocasional"}", 36f, y, bodyPaint)
            y += 20f
            val phoneTxt = if (!first.customerPhone.isNullOrBlank() && first.customerPhone != "S/T") first.customerPhone else "No registrado"
            canvas.drawText("Teléfono: $phoneTxt", 36f, y, bodyPaint)
            y += 20f
            canvas.drawText("Vendedor: ${first.barberName ?: "Administración"}", 36f, y, bodyPaint)

            y += 28f
            canvas.drawLine(36f, y, 559f, y, linePaint)
            y += 26f

            canvas.drawText("DETALLE DE COMPRA", 36f, y, sectionPaint)
            y += 26f

            var grandTotal = 0.0
            for (sale in sales) {
                canvas.drawText("${sale.productName ?: "Producto"}  x${sale.quantity}", 36f, y, bodyPaint)
                canvas.drawText(formatPrice(sale.totalAmount), 450f, y, sectionPaint)
                y += 18f
                canvas.drawText("Precio unitario: ${formatPrice(sale.unitPrice)}", 36f, y, bodyPaint)

                if (sale.usedPointsDiscount) {
                    y += 18f
                    val promoPaint = Paint().apply {
                        color = Color.parseColor("#059669")
                        textSize = 11f
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    }
                    canvas.drawText("* Descuento aplicado (-${sale.pointsRedeemed} pts)", 36f, y, promoPaint)
                }
                grandTotal += sale.totalAmount
                y += 24f
            }

            y += 10f
            canvas.drawLine(36f, y, 559f, y, linePaint)
            y += 32f

            val payLabel = if (first.paymentMethod == "cash") "Efectivo" else "Transferencia"
            canvas.drawText("Método de pago: $payLabel", 36f, y, bodyPaint)
            canvas.drawText("TOTAL: ${formatPrice(grandTotal)}", 340f, y, totalPaint)

            canvas.drawText("Gracias por su compra — Comprobante interno no fiscal.", 36f, pageHeight - 40f, whiteSubPaint.apply { color = Color.GRAY })

            doc.finishPage(page)
            FileOutputStream(pdfFile).use { out ->
                doc.writeTo(out)
            }
            doc.close()

            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
        } catch (e: Exception) {
            null
        }
    }

    fun openPdf(context: Context, pdfUri: Uri) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(pdfUri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(Intent.createChooser(intent, "Abrir Factura PDF"))
        } catch (e: Exception) {
            Toast.makeText(context, "No se encontró un visor de PDF instalado", Toast.LENGTH_SHORT).show()
        }
    }

    fun sharePdfViaWhatsApp(
        context: Context,
        pdfUri: Uri,
        customerPhone: String?,
        message: String
    ) {
        val cleanDigits = customerPhone?.replace(Regex("[^0-9]"), "") ?: ""
        val waDigits = when {
            cleanDigits.isEmpty() || customerPhone == "S/T" -> ""
            cleanDigits.startsWith("54") -> cleanDigits
            else -> "549$cleanDigits"
        }

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, pdfUri)
            putExtra(Intent.EXTRA_TEXT, message)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (waDigits.isNotEmpty()) {
                putExtra("jid", "$waDigits@s.whatsapp.net")
            }
            setPackage("com.whatsapp")
        }

        try {
            context.startActivity(sendIntent)
        } catch (e: Exception) {
            // Si WhatsApp estándar no está instalado, abrir selector general de compartir
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, pdfUri)
                putExtra(Intent.EXTRA_TEXT, message)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(fallback, "Enviar Factura PDF por WhatsApp"))
        }
    }
}
