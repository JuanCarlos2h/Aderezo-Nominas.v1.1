package com.example.export

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.domain.CalculatedPayslip
import com.example.domain.formatEuro
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

object PayrollPdfExporter {
  private const val PAGE_WIDTH = 595
  private const val PAGE_HEIGHT = 842
  private const val MARGIN = 34f

  fun createTempPdfFile(context: Context, payslip: CalculatedPayslip): File {
    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
    val safeName = payslip.workerName.replace(Regex("[^A-Za-z0-9_-]"), "_").take(28)
    val safePeriod = payslip.periodLabel.replace(Regex("[^A-Za-z0-9_-]"), "_")
    val file = File(dir, "Nomina_${safeName}_${safePeriod}.pdf")
    FileOutputStream(file).use { out ->
      writePdf(payslip, out)
    }
    return file
  }

  fun writePdf(payslip: CalculatedPayslip, outputStream: OutputStream) {
    val document = PdfDocument()
    var pageNumber = 1
    var page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
    var canvas = page.canvas

    val navyPaint = Paint().apply { color = Color.rgb(15, 41, 66); isAntiAlias = true }
    val emeraldBgPaint = Paint().apply { color = Color.rgb(236, 253, 245); isAntiAlias = true }
    val lightBgPaint = Paint().apply { color = Color.rgb(244, 247, 251); isAntiAlias = true }
    val borderPaint = Paint().apply {
      color = Color.rgb(210, 220, 232)
      style = Paint.Style.STROKE
      strokeWidth = 1f
      isAntiAlias = true
    }

    val titlePaint = Paint().apply {
      color = Color.WHITE
      textSize = 15f
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
      isAntiAlias = true
    }
    val subtitleWhitePaint = Paint().apply {
      color = Color.rgb(210, 226, 242)
      textSize = 9.5f
      isAntiAlias = true
    }
    val sectionTitlePaint = Paint().apply {
      color = Color.rgb(15, 41, 66)
      textSize = 10.5f
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
      isAntiAlias = true
    }
    val labelPaint = Paint().apply {
      color = Color.rgb(82, 101, 122)
      textSize = 8.5f
      isAntiAlias = true
    }
    val bodyPaint = Paint().apply {
      color = Color.rgb(16, 32, 51)
      textSize = 9.2f
      isAntiAlias = true
    }
    val bodyBoldPaint = Paint().apply {
      color = Color.rgb(16, 32, 51)
      textSize = 9.2f
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
      isAntiAlias = true
    }
    val monoPaint = Paint().apply {
      color = Color.rgb(16, 32, 51)
      textSize = 9.2f
      typeface = Typeface.MONOSPACE
      textAlign = Paint.Align.RIGHT
      isAntiAlias = true
    }
    val monoBoldPaint = Paint().apply {
      color = Color.rgb(15, 41, 66)
      textSize = 9.8f
      typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
      textAlign = Paint.Align.RIGHT
      isAntiAlias = true
    }

    // Header Banner
    canvas.drawRoundRect(RectF(MARGIN, 28f, PAGE_WIDTH - MARGIN, 86f), 8f, 8f, navyPaint)
    canvas.drawText("RECIBO DE NÓMINA", MARGIN + 14f, 50f, titlePaint)
    canvas.drawText(
      "Tabla salarial ${payslip.category.tableYear} · ${payslip.category.code}",
      MARGIN + 14f,
      67f,
      subtitleWhitePaint,
    )
    val periodPaint = Paint(titlePaint).apply {
      textSize = 12f
      textAlign = Paint.Align.RIGHT
    }
    canvas.drawText(payslip.periodLabel.uppercase(), PAGE_WIDTH - MARGIN - 14f, 53f, periodPaint)
    val daysPaint = Paint(subtitleWhitePaint).apply { textAlign = Paint.Align.RIGHT }
    val daysBannerText = if (payslip.medicalLeaveSummary != null) {
      "${payslip.workedDays}d act. + ${payslip.medicalLeaveSummary.daysInMonth}d IT"
    } else {
      "${payslip.workedDays} días liquidados"
    }
    canvas.drawText(daysBannerText, PAGE_WIDTH - MARGIN - 14f, 69f, daysPaint)

    var y = 98f

    // Worker summary box (no DNI, no NSS, no Company info)
    val boxHeight = 64f
    canvas.drawRoundRect(RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + boxHeight), 6f, 6f, lightBgPaint)
    canvas.drawRoundRect(RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + boxHeight), 6f, 6f, borderPaint)

    canvas.drawText("TRABAJADOR / A", MARGIN + 12f, y + 16f, sectionTitlePaint)
    canvas.drawText(truncate(payslip.workerName, 56), MARGIN + 12f, y + 32f, bodyBoldPaint)
    canvas.drawText(
      "Categoría: ${truncate(payslip.category.name, 42)}   ·   Antigüedad: ${truncate(payslip.seniorityDescription, 34)}",
      MARGIN + 12f,
      y + 49f,
      labelPaint,
    )

    y += boxHeight + 10f

    val itSummary = payslip.medicalLeaveSummary
    if (itSummary != null) {
      val itBoxHeight = 40f
      canvas.drawRoundRect(RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + itBoxHeight), 6f, 6f, lightBgPaint)
      canvas.drawRoundRect(RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + itBoxHeight), 6f, 6f, borderPaint)
      val priorText = if (itSummary.priorDays > 0) " (${itSummary.priorDays}d previos)" else ""
      canvas.drawText(
        "IT / ACCIDENTE: ${itSummary.type.shortLabel} · ${itSummary.daysInMonth} días en el mes$priorText",
        MARGIN + 12f,
        y + 15f,
        bodyBoldPaint,
      )
      canvas.drawText(
        "B.R. diaria (${if (itSummary.isEstimatedBase) "estimada" else "manual"}): ${formatEuro(itSummary.regulatoryBaseDaily)}/día · Base Cotiz. SS: ${formatEuro(payslip.baseCotizacion)}",
        MARGIN + 12f,
        y + 31f,
        labelPaint,
      )
      y += itBoxHeight + 12f
    } else {
      y += 6f
    }

    fun ensureSpace(needed: Float) {
      if (y + needed > PAGE_HEIGHT - 44f) {
        document.finishPage(page)
        pageNumber++
        page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
        canvas = page.canvas
        y = 40f
      }
    }

    fun drawTableHeader(title: String, valueColumnTitle: String) {
      ensureSpace(44f)
      canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 20f, navyPaint)
      val whiteHeader = Paint(bodyBoldPaint).apply { color = Color.WHITE; textSize = 9.5f }
      val whiteRight = Paint(whiteHeader).apply { textAlign = Paint.Align.RIGHT }
      canvas.drawText("CÓD.", MARGIN + 8f, y + 13.5f, whiteHeader)
      canvas.drawText(title, MARGIN + 52f, y + 13.5f, whiteHeader)
      canvas.drawText("BASE / UDS", PAGE_WIDTH - MARGIN - 105f, y + 13.5f, whiteRight)
      canvas.drawText(valueColumnTitle, PAGE_WIDTH - MARGIN - 8f, y + 13.5f, whiteRight)
      y += 22f
    }

    // I. DEVENGOS
    drawTableHeader("I. DEVENGOS", "IMPORTE")
    payslip.earningLines.forEachIndexed { idx, line ->
      ensureSpace(20f)
      if (idx % 2 == 1) {
        canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 18f, lightBgPaint)
      }
      canvas.drawText(line.code, MARGIN + 8f, y + 12.5f, labelPaint)
      canvas.drawText(truncate(line.name, 42), MARGIN + 52f, y + 12.5f, bodyPaint)
      val rightInfo = Paint(labelPaint).apply { textAlign = Paint.Align.RIGHT }
      canvas.drawText("${line.unitsLabel} · ${line.rateOrBaseLabel}", PAGE_WIDTH - MARGIN - 105f, y + 12.5f, rightInfo)
      canvas.drawText(formatEuro(line.earningAmount), PAGE_WIDTH - MARGIN - 8f, y + 12.5f, monoPaint)
      canvas.drawLine(MARGIN, y + 18f, PAGE_WIDTH - MARGIN, y + 18f, borderPaint)
      y += 18f
    }

    ensureSpace(24f)
    canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 21f, lightBgPaint)
    canvas.drawText("A. TOTAL DEVENGADO (SALARIO BRUTO)", MARGIN + 8f, y + 14f, bodyBoldPaint)
    canvas.drawText(formatEuro(payslip.totalDevengado), PAGE_WIDTH - MARGIN - 8f, y + 14f, monoBoldPaint)
    canvas.drawLine(MARGIN, y + 21f, PAGE_WIDTH - MARGIN, y + 21f, borderPaint)
    y += 30f

    // II. DEDUCCIONES
    drawTableHeader("II. DEDUCCIONES", "IMPORTE")
    if (payslip.deductionLines.isEmpty()) {
      ensureSpace(20f)
      canvas.drawText("Sin deducciones aplicadas", MARGIN + 52f, y + 12.5f, labelPaint)
      canvas.drawLine(MARGIN, y + 18f, PAGE_WIDTH - MARGIN, y + 18f, borderPaint)
      y += 18f
    } else {
      payslip.deductionLines.forEachIndexed { idx, line ->
        ensureSpace(20f)
        if (idx % 2 == 1) {
          canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 18f, lightBgPaint)
        }
        canvas.drawText(line.code, MARGIN + 8f, y + 12.5f, labelPaint)
        canvas.drawText(truncate(line.name, 42), MARGIN + 52f, y + 12.5f, bodyPaint)
        val rightInfo = Paint(labelPaint).apply { textAlign = Paint.Align.RIGHT }
        canvas.drawText("${line.unitsLabel} sobre ${line.rateOrBaseLabel}", PAGE_WIDTH - MARGIN - 105f, y + 12.5f, rightInfo)
        canvas.drawText(formatEuro(line.deductionAmount), PAGE_WIDTH - MARGIN - 8f, y + 12.5f, monoPaint)
        canvas.drawLine(MARGIN, y + 18f, PAGE_WIDTH - MARGIN, y + 18f, borderPaint)
        y += 18f
      }
    }

    ensureSpace(24f)
    canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 21f, lightBgPaint)
    canvas.drawText("B. TOTAL A DEDUCIR", MARGIN + 8f, y + 14f, bodyBoldPaint)
    canvas.drawText(formatEuro(payslip.totalDeducciones), PAGE_WIDTH - MARGIN - 8f, y + 14f, monoBoldPaint)
    canvas.drawLine(MARGIN, y + 21f, PAGE_WIDTH - MARGIN, y + 21f, borderPaint)
    y += 30f

    // III. LIQUIDO A PERCIBIR
    ensureSpace(80f)
    canvas.drawRoundRect(RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 48f), 6f, 6f, emeraldBgPaint)
    val emeraldStroke = Paint(borderPaint).apply { color = Color.rgb(14, 159, 110); strokeWidth = 1.4f }
    canvas.drawRoundRect(RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 48f), 6f, 6f, emeraldStroke)

    val netLabelPaint = Paint(sectionTitlePaint).apply { color = Color.rgb(9, 122, 84); textSize = 11.5f }
    val netValuePaint = Paint(monoBoldPaint).apply { color = Color.rgb(9, 122, 84); textSize = 16f }
    canvas.drawText("LÍQUIDO TOTAL A PERCIBIR (NETO = A - B)", MARGIN + 14f, y + 20f, netLabelPaint)
    val footerMetrics = if (kotlin.math.abs(payslip.baseCotizacion - payslip.totalDevengado) > 0.009) {
      "Bruto: ${formatEuro(payslip.totalDevengado)} · Base SS: ${formatEuro(payslip.baseCotizacion)} · IRPF: ${formatEuro(payslip.baseIrpf)} (${payslip.irpfPct}%)"
    } else {
      "Total Bruto: ${formatEuro(payslip.totalDevengado)} · Base IRPF: ${formatEuro(payslip.baseIrpf)} (${payslip.irpfPct}%)"
    }
    canvas.drawText(
      footerMetrics,
      MARGIN + 14f,
      y + 36f,
      labelPaint,
    )
    canvas.drawText(formatEuro(payslip.liquidoAPercibir), PAGE_WIDTH - MARGIN - 14f, y + 30f, netValuePaint)

    y += 72f
    ensureSpace(40f)
    canvas.drawText("Recibí (Firma del Trabajador/a)", PAGE_WIDTH - MARGIN - 160f, y, labelPaint)
    canvas.drawLine(PAGE_WIDTH - MARGIN - 160f, y + 28f, PAGE_WIDTH - MARGIN - 10f, y + 28f, borderPaint)

    val footerPaint = Paint(labelPaint).apply { textSize = 7.5f }
    canvas.drawText(
      "Documento generado localmente con Aderezo-Nominas · Cálculo puntual sin almacenamiento",
      MARGIN,
      PAGE_HEIGHT - 20f,
      footerPaint,
    )

    document.finishPage(page)
    document.writeTo(outputStream)
    document.close()
  }

  private fun truncate(text: String, maxChars: Int): String =
    if (text.length <= maxChars) text else text.take(maxChars - 1) + "…"
}
