package com.example.data

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ReportExporter {

    fun exportAndSharePdf(
        context: Context,
        schoolName: String,
        periodLabel: String,
        presentPct: Float,
        latePct: Float,
        absentPct: Float,
        classRates: List<Pair<String, Float>>,
        students: List<Student>
    ): Result<String> = runCatching {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val file = File(dir, "SMART_ATTEND_Report_${periodLabel}_$stamp.pdf")

        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas

        val headerPaint = Paint().apply {
            color = Color.parseColor("#153A8A")
            isAntiAlias = true
        }
        val titlePaint = Paint().apply {
            color = Color.WHITE
            textSize = 22f
            isFakeBoldText = true
            isAntiAlias = true
        }
        val subPaint = Paint().apply {
            color = Color.parseColor("#DCE1FF")
            textSize = 12f
            isAntiAlias = true
        }
        val headingPaint = Paint().apply {
            color = Color.parseColor("#191B23")
            textSize = 15f
            isFakeBoldText = true
            isAntiAlias = true
        }
        val bodyPaint = Paint().apply {
            color = Color.parseColor("#434654")
            textSize = 12f
            isAntiAlias = true
        }
        val accentPaint = Paint().apply {
            color = Color.parseColor("#2457D6")
            textSize = 13f
            isFakeBoldText = true
            isAntiAlias = true
        }

        canvas.drawRect(0f, 0f, 595f, 108f, headerPaint)
        canvas.drawText("SMART ATTEND — $schoolName", 40f, 50f, titlePaint)
        val genDate = SimpleDateFormat("MMM dd, yyyy • hh:mm a", Locale.US).format(Date())
        canvas.drawText("$periodLabel Attendance Summary  |  Generated $genDate", 40f, 78f, subPaint)

        var y = 148f
        canvas.drawText("Overall Breakdown", 40f, y, headingPaint)
        y += 28f
        canvas.drawText(
            String.format(Locale.US, "Present: %.1f%%    Late: %.1f%%    Absent: %.1f%%", presentPct, latePct, absentPct),
            40f, y, accentPaint
        )
        y += 38f

        canvas.drawText("Class-Wise Attendance", 40f, y, headingPaint)
        y += 24f
        classRates.forEach { (cls, pct) ->
            canvas.drawText("Grade $cls", 48f, y, bodyPaint)
            canvas.drawText(String.format(Locale.US, "%.1f%%", pct), 220f, y, accentPaint)
            y += 20f
        }

        y += 24f
        canvas.drawText("Student Roster (${students.size} enrolled)", 40f, y, headingPaint)
        y += 24f
        students.take(22).forEach { s ->
            canvas.drawText("#${s.roll}  ${s.name}  (Grade ${s.classSection})", 48f, y, bodyPaint)
            canvas.drawText("${s.attendanceRate}%", 490f, y, accentPaint)
            y += 18f
        }

        doc.finishPage(page)
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()

        shareFile(context, file, "application/pdf", "Share SMART ATTEND PDF Report")
        file.name
    }

    fun exportAndShareCsv(
        context: Context,
        schoolName: String,
        periodLabel: String,
        students: List<Student>
    ): Result<String> = runCatching {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val file = File(dir, "SMART_ATTEND_Report_${periodLabel}_$stamp.csv")

        val csv = buildString {
            appendLine("School,Period,Roll,Name,Class,Parent Phone,Attendance Rate %,Present Days,Total Days")
            students.forEach { s ->
                val escSchool = csvCell(schoolName)
                val escName = csvCell(s.name)
                val escPhone = csvCell(s.parentPhone)
                appendLine("$escSchool,$periodLabel,${s.roll},$escName,${s.classSection},$escPhone,${s.attendanceRate},${s.presentDays},${s.totalDays}")
            }
        }
        file.writeText(csv)
        shareFile(context, file, "text/csv", "Share SMART ATTEND CSV Report")
        file.name
    }

    private fun csvCell(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        return "\"$escaped\""
    }

    private fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
