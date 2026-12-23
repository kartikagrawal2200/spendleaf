package com.kapex.spend

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import android.text.TextUtils
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.min

private const val PAGE_WIDTH = 595
private const val PAGE_HEIGHT = 842
private const val MARGIN = 40f
private const val FOOTER_HEIGHT = 28f
private const val TABLE_HEADER_HEIGHT = 26f
private const val TABLE_ROW_HEIGHT = 24f

private fun csvEscape(value: String): String {
    val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
    val escaped = value.replace("\"", "\"\"")
    return if (needsQuotes) "\"$escaped\"" else escaped
}

/**
 * Generates UTF-8 CSV content (with BOM for Microsoft Excel compatibility) for the given date range.
 */
fun buildCsvContent(
    expenses: List<Expense>,
    symbol: String,
    startDate: LocalDate,
    endDate: LocalDate
): String {
    val startEpoch = startDate.toEpochDay()
    val endEpoch = endDate.toEpochDay()
    val filtered = expenses
        .filter { it.epochDay in startEpoch..endEpoch }
        .sortedWith(compareBy<Expense> { it.epochDay }.thenBy { it.id })

    val sb = StringBuilder()
    // UTF-8 BOM helps Excel display currency symbols like ₹, €, and £ accurately.
    sb.append('\uFEFF')
    sb.append("Date,Bill / Note,Category,Amount\r\n")
    filtered.forEach { e ->
        val dateStr = formatUserDate(e.epochDay)
        val noteStr = csvEscape(e.note)
        val catStr = csvEscape(e.category)
        val amtStr = csvEscape(money(symbol, e.amount))
        sb.append("$dateStr,$noteStr,$catStr,$amtStr\r\n")
    }
    val total = filtered.sumOf { it.amount }
    sb.append("Total,,,${csvEscape(money(symbol, total))}\r\n")
    return sb.toString()
}

fun exportAndShareCsv(
    context: Context,
    expenses: List<Expense>,
    symbol: String,
    startDate: LocalDate,
    endDate: LocalDate
) {
    try {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = DateTimeFormatter.ofPattern("yyyyMMdd", Locale.US)
        val fileName = "SpendLeaf_${startDate.format(stamp)}_${endDate.format(stamp)}.csv"
        val file = File(dir, fileName)
        file.writeText(buildCsvContent(expenses, symbol, startDate, endDate), Charsets.UTF_8)
        shareExportFile(
            context = context,
            file = file,
            mimeType = "text/csv",
            subject = "${Brand.APP} Expenses (${formatUserDate(startDate)} - ${formatUserDate(endDate)})"
        )
    } catch (e: Exception) {
        Toast.makeText(context, "Could not export CSV: ${e.message ?: "Unknown error"}", Toast.LENGTH_LONG).show()
    }
}

fun exportAndSharePdf(
    context: Context,
    allExpenses: List<Expense>,
    symbol: String,
    startDate: LocalDate,
    endDate: LocalDate
) {
    val startEpoch = startDate.toEpochDay()
    val endEpoch = endDate.toEpochDay()
    val filtered = allExpenses
        .filter { it.epochDay in startEpoch..endEpoch }
        .sortedWith(compareBy<Expense> { it.epochDay }.thenBy { it.id })

    val refMonth = YearMonth.from(endDate)
    val stats = computePeriodStats(allExpenses, startDate, endDate, refMonth)

    val pdf = PdfDocument()
    try {
        val brandGreen = Color.rgb(11, 122, 94)
        val darkText = Color.rgb(22, 32, 27)
        val mutedText = Color.rgb(75, 88, 82)
        val rowTint = Color.rgb(244, 249, 247)
        val totalBg = Color.rgb(207, 243, 230)
        val borderColor = Color.rgb(212, 224, 218)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = brandGreen
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedText
            textSize = 10f
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkText
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val headerBgPaint = Paint().apply { color = brandGreen }
        val headerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val cellPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkText
            textSize = 10f
        }
        val boldCellPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkText
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val rowBgPaint = Paint().apply { color = rowTint }
        val totalBgPaint = Paint().apply { color = totalBg }
        val linePaint = Paint().apply {
            color = borderColor
            strokeWidth = 1f
        }

        val colDateX = MARGIN + 6f
        val colNoteX = MARGIN + 90f
        val colCatX = MARGIN + 305f
        val colAmtRightX = PAGE_WIDTH - MARGIN - 6f
        val maxContentY = PAGE_HEIGHT - MARGIN - FOOTER_HEIGHT

        var pageNumber = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
        var canvas = page.canvas

        fun drawFooter(c: Canvas, num: Int) {
            c.drawLine(MARGIN, PAGE_HEIGHT - MARGIN - 16f, PAGE_WIDTH - MARGIN, PAGE_HEIGHT - MARGIN - 16f, linePaint)
            c.drawText("${Brand.APP} • ${Brand.COMPANY}", MARGIN, PAGE_HEIGHT - MARGIN - 4f, subtitlePaint)
            val pageText = "Page $num"
            val pw = subtitlePaint.measureText(pageText)
            c.drawText(pageText, PAGE_WIDTH - MARGIN - pw, PAGE_HEIGHT - MARGIN - 4f, subtitlePaint)
        }

        fun drawTableHeader(c: Canvas, topY: Float): Float {
            c.drawRect(MARGIN, topY, PAGE_WIDTH - MARGIN, topY + TABLE_HEADER_HEIGHT, headerBgPaint)
            val baseline = topY + 17f
            c.drawText("Date", colDateX, baseline, headerTextPaint)
            c.drawText("Bill / Note", colNoteX, baseline, headerTextPaint)
            c.drawText("Category", colCatX, baseline, headerTextPaint)
            val amtLabel = "Amount"
            val amtW = headerTextPaint.measureText(amtLabel)
            c.drawText(amtLabel, colAmtRightX - amtW, baseline, headerTextPaint)
            return topY + TABLE_HEADER_HEIGHT
        }

        fun nextPage(repeatHeader: Boolean): Float {
            drawFooter(canvas, pageNumber)
            pdf.finishPage(page)
            pageNumber++
            page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
            canvas = page.canvas
            var newY = MARGIN
            canvas.drawText(
                "${Brand.APP} — Expense Report (${formatUserDate(startDate)} – ${formatUserDate(endDate)})",
                MARGIN,
                newY + 12f,
                subtitlePaint
            )
            newY += 22f
            if (repeatHeader) {
                newY = drawTableHeader(canvas, newY)
            }
            return newY
        }

        // Page 1 header: app name, company, date range
        var y = MARGIN
        canvas.drawText(Brand.APP, MARGIN, y + 18f, titlePaint)
        y += 26f
        canvas.drawText("${Brand.COMPANY}  •  ${Brand.PARENT}", MARGIN, y + 10f, subtitlePaint)
        y += 18f
        canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, linePaint)
        y += 16f
        canvas.drawText("Expense Report", MARGIN, y + 10f, metaPaint)
        y += 16f
        canvas.drawText(
            "Date range: ${formatUserDate(startDate)} – ${formatUserDate(endDate)}",
            MARGIN,
            y + 10f,
            subtitlePaint
        )
        y += 16f

        y = drawTableHeader(canvas, y)

        if (filtered.isEmpty()) {
            canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + TABLE_ROW_HEIGHT, rowBgPaint)
            canvas.drawText("No expenses recorded in this date range.", colDateX, y + 16f, cellPaint)
            y += TABLE_ROW_HEIGHT
        } else {
            filtered.forEachIndexed { index, e ->
                if (y + TABLE_ROW_HEIGHT > maxContentY) {
                    y = nextPage(repeatHeader = true)
                }
                if (index % 2 == 1) {
                    canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + TABLE_ROW_HEIGHT, rowBgPaint)
                }
                val baseline = y + 16f
                val dateText = formatUserDate(e.epochDay)
                val rawNote = e.note.ifBlank { if (e.photoPath != null) "Bill photo" else "-" }
                val noteText = TextUtils.ellipsize(rawNote, cellPaint, 205f, TextUtils.TruncateAt.END).toString()
                val catText = TextUtils.ellipsize(e.category, cellPaint, 95f, TextUtils.TruncateAt.END).toString()
                val amtText = formatExpenseAmount(symbol, e)
                val amtW = cellPaint.measureText(amtText)

                canvas.drawText(dateText, colDateX, baseline, cellPaint)
                canvas.drawText(noteText, colNoteX, baseline, cellPaint)
                canvas.drawText(catText, colCatX, baseline, cellPaint)
                canvas.drawText(amtText, colAmtRightX - amtW, baseline, cellPaint)
                canvas.drawLine(MARGIN, y + TABLE_ROW_HEIGHT, PAGE_WIDTH - MARGIN, y + TABLE_ROW_HEIGHT, linePaint)
                y += TABLE_ROW_HEIGHT
            }
        }

        // Totals row (moves cleanly to next page with repeated header if needed)
        if (y + TABLE_ROW_HEIGHT + 84f > maxContentY) {
            y = nextPage(repeatHeader = true)
        }
        canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + TABLE_ROW_HEIGHT, totalBgPaint)
        val totalBaseline = y + 16f
        canvas.drawText("Total", colDateX, totalBaseline, boldCellPaint)
        canvas.drawText("${filtered.size} ${if (filtered.size == 1) "entry" else "entries"}", colNoteX, totalBaseline, boldCellPaint)
        val totalAmtStr = money(symbol, stats.total)
        val totalAmtW = boldCellPaint.measureText(totalAmtStr)
        canvas.drawText(totalAmtStr, colAmtRightX - totalAmtW, totalBaseline, boldCellPaint)
        y += TABLE_ROW_HEIGHT + 16f

        // Summary box with Monthly Total & Monthly Average per day
        val boxHeight = 68f
        canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + boxHeight, rowBgPaint)
        canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, linePaint)
        canvas.drawLine(MARGIN, y + boxHeight, PAGE_WIDTH - MARGIN, y + boxHeight, linePaint)

        val monthLabel = refMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()))
        canvas.drawText("Period Summary", MARGIN + 10f, y + 18f, metaPaint)
        canvas.drawText("Monthly total ($monthLabel): ${money(symbol, stats.monthlyTotal)}", MARGIN + 10f, y + 37f, cellPaint)
        canvas.drawText("Monthly average per day: ${money(symbol, stats.monthlyAverage)}", MARGIN + 10f, y + 54f, cellPaint)

        // Bill photos section: actual full images (no cropping, aspect ratio preserved), 2 bills per page.
        val billsWithPhotos = filtered.filter { !it.photoPath.isNullOrBlank() }
        if (billsWithPhotos.isNotEmpty()) {
            val slotGap = 14f
            val captionHeight = 40f
            val sectionHeaderHeight = 24f

            var slotIndex = 0
            var photosTopY = 0f
            var slotHeight = 0f

            billsWithPhotos.forEach { expense ->
                if (slotIndex == 0) {
                    val startY = nextPage(repeatHeader = false)
                    canvas.drawText("Bill photos", MARGIN, startY + 14f, metaPaint)
                    photosTopY = startY + sectionHeaderHeight
                    val availableH = maxContentY - photosTopY
                    slotHeight = (availableH - slotGap) / 2f
                }

                val slotTop = photosTopY + slotIndex * (slotHeight + slotGap)
                val slotBottom = slotTop + slotHeight
                val contentWidth = PAGE_WIDTH - MARGIN * 2

                // Card background & border for this bill photo entry
                canvas.drawRect(MARGIN, slotTop, MARGIN + contentWidth, slotBottom, rowBgPaint)
                canvas.drawLine(MARGIN, slotTop, MARGIN + contentWidth, slotTop, linePaint)
                canvas.drawLine(MARGIN, slotBottom, MARGIN + contentWidth, slotBottom, linePaint)
                canvas.drawLine(MARGIN, slotTop, MARGIN, slotBottom, linePaint)
                canvas.drawLine(MARGIN + contentWidth, slotTop, MARGIN + contentWidth, slotBottom, linePaint)

                // Caption: date, note/food item, category, and amount (never the filename)
                val dateLabel = formatUserDate(expense.epochDay)
                val noteLabel = expense.note.ifBlank { "No note" }
                val amountLabel = formatExpenseAmount(symbol, expense)
                val line1 = TextUtils.ellipsize(
                    "$dateLabel  •  $noteLabel",
                    boldCellPaint,
                    contentWidth - 16f,
                    TextUtils.TruncateAt.END
                ).toString()
                val line2 = TextUtils.ellipsize(
                    "Category: ${expense.category}  •  Amount: $amountLabel",
                    cellPaint,
                    contentWidth - 16f,
                    TextUtils.TruncateAt.END
                ).toString()
                canvas.drawText(line1, MARGIN + 8f, slotTop + 15f, boldCellPaint)
                canvas.drawText(line2, MARGIN + 8f, slotTop + 31f, cellPaint)

                val imgBoxLeft = MARGIN + 8f
                val imgBoxTop = slotTop + captionHeight
                val imgBoxRight = MARGIN + contentWidth - 8f
                val imgBoxBottom = slotBottom - 8f
                val imgBoxW = (imgBoxRight - imgBoxLeft).coerceAtLeast(1f)
                val imgBoxH = (imgBoxBottom - imgBoxTop).coerceAtLeast(1f)

                val photoFile = BillPhotoHelper.resolvePhotoFile(context, expense.photoPath)
                var bitmap = photoFile?.let { BillPhotoHelper.decodeBitmapForMaxSide(it, 1200) }
                if (bitmap != null) {
                    try {
                        val bw = bitmap.width.toFloat().coerceAtLeast(1f)
                        val bh = bitmap.height.toFloat().coerceAtLeast(1f)
                        val scale = min(imgBoxW / bw, imgBoxH / bh)
                        val drawW = bw * scale
                        val drawH = bh * scale
                        val dstLeft = imgBoxLeft + (imgBoxW - drawW) / 2f
                        val dstTop = imgBoxTop + (imgBoxH - drawH) / 2f
                        val srcRect = Rect(0, 0, bitmap.width, bitmap.height)
                        val dstRect = RectF(dstLeft, dstTop, dstLeft + drawW, dstTop + drawH)
                        canvas.drawBitmap(bitmap, srcRect, dstRect, null)
                    } finally {
                        bitmap.recycle()
                    }
                } else {
                    val missingMsg = "Photo file not available on this device."
                    val msgW = subtitlePaint.measureText(missingMsg)
                    canvas.drawText(
                        missingMsg,
                        imgBoxLeft + (imgBoxW - msgW) / 2f,
                        imgBoxTop + imgBoxH / 2f,
                        subtitlePaint
                    )
                }

                slotIndex = if (slotIndex == 0) 1 else 0
            }
        }

        drawFooter(canvas, pageNumber)
        pdf.finishPage(page)

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = DateTimeFormatter.ofPattern("yyyyMMdd", Locale.US)
        val fileName = "SpendLeaf_${startDate.format(stamp)}_${endDate.format(stamp)}.pdf"
        val file = File(dir, fileName)
        FileOutputStream(file).use { out ->
            pdf.writeTo(out)
        }
        shareExportFile(
            context = context,
            file = file,
            mimeType = "application/pdf",
            subject = "${Brand.APP} Report (${formatUserDate(startDate)} - ${formatUserDate(endDate)})"
        )
    } catch (e: Exception) {
        Toast.makeText(context, "Could not export PDF: ${e.message ?: "Unknown error"}", Toast.LENGTH_LONG).show()
    } finally {
        pdf.close()
    }
}

private fun shareExportFile(
    context: Context,
    file: File,
    mimeType: String,
    subject: String
) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, subject)
        clipData = ClipData.newRawUri(file.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(sendIntent, "Share ${file.name}")
    try {
        context.startActivity(chooser)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No app available on this device to share files.", Toast.LENGTH_LONG).show()
    } catch (_: Exception) {
        Toast.makeText(context, "Unable to open share sheet.", Toast.LENGTH_LONG).show()
    }
}
