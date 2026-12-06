package com.example.export

import android.content.Context
import com.example.domain.CalculatedPayslip
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object PayrollExcelExporter {

  fun createTempExcelFile(context: Context, payslip: CalculatedPayslip): File {
    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
    val safeName = payslip.workerName.replace(Regex("[^A-Za-z0-9_-]"), "_").take(28)
    val safePeriod = payslip.periodLabel.replace(Regex("[^A-Za-z0-9_-]"), "_")
    val file = File(dir, "Nomina_${safeName}_${safePeriod}.xlsx")
    FileOutputStream(file).use { out ->
      writeXlsx(payslip, out)
    }
    return file
  }

  fun writeXlsx(payslip: CalculatedPayslip, outputStream: OutputStream) {
    val sheetXml = buildSheetXml(payslip)

    ZipOutputStream(outputStream).use { zip ->
      writeEntry(zip, "[Content_Types].xml", CONTENT_TYPES_XML)
      writeEntry(zip, "_rels/.rels", RELS_XML)
      writeEntry(zip, "xl/_rels/workbook.xml.rels", WORKBOOK_RELS_XML)
      writeEntry(zip, "xl/workbook.xml", WORKBOOK_XML)
      writeEntry(zip, "xl/styles.xml", STYLES_XML)
      writeEntry(zip, "xl/worksheets/sheet1.xml", sheetXml)
    }
  }

  private fun writeEntry(zip: ZipOutputStream, name: String, content: String) {
    zip.putNextEntry(ZipEntry(name))
    zip.write(content.toByteArray(StandardCharsets.UTF_8))
    zip.closeEntry()
  }

  private fun buildSheetXml(payslip: CalculatedPayslip): String {
    val rows = StringBuilder()
    var r = 1

    fun addRow(cells: List<CellSpec>) {
      rows.append("<row r=\"$r\">")
      cells.forEach { cell ->
        val ref = "${colLetter(cell.col)}$r"
        when (cell.value) {
          is Double -> {
            val numStr = String.format(Locale.US, "%.2f", cell.value)
            rows.append("<c r=\"$ref\" s=\"${cell.style}\"><v>$numStr</v></c>")
          }
          else -> {
            val escaped = escapeXml(cell.value.toString())
            rows.append("<c r=\"$ref\" t=\"inlineStr\" s=\"${cell.style}\"><is><t>$escaped</t></is></c>")
          }
        }
      }
      rows.append("</row>")
      r++
    }

    addRow(listOf(CellSpec(0, "RECIBO DE NÓMINA - ${payslip.periodLabel.uppercase()}", 1)))
    addRow(listOf(CellSpec(0, "Trabajador/a:", 4), CellSpec(1, payslip.workerName, 0), CellSpec(2, "Tabla:", 4), CellSpec(3, "${payslip.category.tableYear}", 0)))
    addRow(listOf(CellSpec(0, "Categoría:", 4), CellSpec(1, payslip.category.name, 0), CellSpec(2, "Antigüedad:", 4), CellSpec(3, payslip.seniorityDescription, 0)))
    addRow(listOf(CellSpec(0, "Días liquidados:", 4), CellSpec(1, "${payslip.workedDays} días", 0), CellSpec(2, "Total Bruto:", 4), CellSpec(3, payslip.totalDevengado, 5)))
    addRow(listOf(CellSpec(0, "IRPF aplicado:", 4), CellSpec(1, "${payslip.irpfPct}%", 0), CellSpec(2, "Base IRPF:", 4), CellSpec(3, payslip.baseIrpf, 5)))
    val itSummary = payslip.medicalLeaveSummary
    if (itSummary != null) {
      addRow(
        listOf(
          CellSpec(0, "Baja / AT:", 4),
          CellSpec(1, itSummary.type.shortLabel, 0),
          CellSpec(2, "Días baja (previos):", 4),
          CellSpec(3, "${itSummary.daysInMonth}d (${itSummary.priorDays}d prev.)", 0),
        )
      )
      addRow(
        listOf(
          CellSpec(0, "B.R. Diaria IT:", 4),
          CellSpec(1, itSummary.regulatoryBaseDaily, 5),
          CellSpec(2, "Base Cotiz. SS:", 4),
          CellSpec(3, payslip.baseCotizacion, 5),
        )
      )
    }
    r++

    // I. Devengos
    addRow(
      listOf(
        CellSpec(0, "CÓDIGO", 3),
        CellSpec(1, "I. DEVENGOS", 3),
        CellSpec(2, "UNIDADES / BASE", 3),
        CellSpec(3, "IMPORTE (€)", 3),
      )
    )
    payslip.earningLines.forEach { line ->
      addRow(
        listOf(
          CellSpec(0, line.code, 0),
          CellSpec(1, line.name, 0),
          CellSpec(2, "${line.unitsLabel} · ${line.rateOrBaseLabel}", 0),
          CellSpec(3, line.earningAmount, 5),
        )
      )
    }
    addRow(
      listOf(
        CellSpec(0, "", 4),
        CellSpec(1, "A. TOTAL DEVENGADO (SALARIO BRUTO)", 4),
        CellSpec(2, "", 4),
        CellSpec(3, payslip.totalDevengado, 6),
      )
    )
    r++

    // II. Deducciones
    addRow(
      listOf(
        CellSpec(0, "CÓDIGO", 3),
        CellSpec(1, "II. DEDUCCIONES", 3),
        CellSpec(2, "TIPO / BASE", 3),
        CellSpec(3, "IMPORTE (€)", 3),
      )
    )
    payslip.deductionLines.forEach { line ->
      addRow(
        listOf(
          CellSpec(0, line.code, 0),
          CellSpec(1, line.name, 0),
          CellSpec(2, "${line.unitsLabel} sobre ${line.rateOrBaseLabel}", 0),
          CellSpec(3, line.deductionAmount, 5),
        )
      )
    }
    addRow(
      listOf(
        CellSpec(0, "", 4),
        CellSpec(1, "B. TOTAL A DEDUCIR", 4),
        CellSpec(2, "", 4),
        CellSpec(3, payslip.totalDeducciones, 6),
      )
    )
    r++

    // Net Pay Highlight
    addRow(
      listOf(
        CellSpec(0, "", 7),
        CellSpec(1, "LÍQUIDO TOTAL A PERCIBIR (NETO = A - B)", 7),
        CellSpec(2, if (payslip.extraPaysProrated) "Pagas prorrateadas" else "Pagas no prorrateadas", 7),
        CellSpec(3, payslip.liquidoAPercibir, 8),
      )
    )

    return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <cols>
    <col min="1" max="1" width="14" customWidth="1"/>
    <col min="2" max="2" width="38" customWidth="1"/>
    <col min="3" max="3" width="28" customWidth="1"/>
    <col min="4" max="4" width="20" customWidth="1"/>
  </cols>
  <sheetData>
    $rows
  </sheetData>
</worksheet>"""
  }

  private data class CellSpec(val col: Int, val value: Any, val style: Int)

  private fun colLetter(index: Int): String = ('A' + index).toString()

  private fun escapeXml(input: String): String =
    input
      .replace("&", "&amp;")
      .replace("<", "&lt;")
      .replace(">", "&gt;")
      .replace("\"", "&quot;")
      .replace("'", "&apos;")

  private const val CONTENT_TYPES_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
</Types>"""

  private const val RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

  private const val WORKBOOK_RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

  private const val WORKBOOK_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="Nómina" sheetId="1" r:id="rId1"/>
  </sheets>
</workbook>"""

  private const val STYLES_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <numFmts count="1">
    <numFmt numFmtId="164" formatCode="#,##0.00\ &quot;€&quot;"/>
  </numFmts>
  <fonts count="4">
    <font><sz val="11"/><name val="Calibri"/><color rgb="FF102033"/></font>
    <font><b/><sz val="11"/><name val="Calibri"/><color rgb="FF102033"/></font>
    <font><b/><sz val="12"/><name val="Calibri"/><color rgb="FFFFFFFF"/></font>
    <font><b/><sz val="12"/><name val="Calibri"/><color rgb="FF097A54"/></font>
  </fonts>
  <fills count="4">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF0F2942"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFECFDF5"/></patternFill></fill>
  </fills>
  <borders count="2">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border>
      <left style="thin"><color rgb="FFDDE4EE"/></left>
      <right style="thin"><color rgb="FFDDE4EE"/></right>
      <top style="thin"><color rgb="FFDDE4EE"/></top>
      <bottom style="thin"><color rgb="FFDDE4EE"/></bottom>
    </border>
  </borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="9">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0"/>
    <xf numFmtId="0" fontId="2" fillId="2" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="0" borderId="1" xfId="0"/>
    <xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1"/>
    <xf numFmtId="164" fontId="1" fillId="0" borderId="1" xfId="0" applyNumberFormat="1"/>
    <xf numFmtId="0" fontId="3" fillId="3" borderId="1" xfId="0"/>
    <xf numFmtId="164" fontId="3" fillId="3" borderId="1" xfId="0" applyNumberFormat="1"/>
  </cellXfs>
</styleSheet>"""
}
