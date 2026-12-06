package com.example.data.local

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.Locale
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory

data class ParsedTableResult(
  val categories: List<SalaryCategoryEntity>,
  val sourceSummary: String,
)

object TableAttachmentParser {

  fun parseStream(
    inputStream: InputStream,
    fileName: String?,
    targetYear: Int,
    targetRegime: String,
    defaultUnitType: String,
  ): Result<ParsedTableResult> {
    return runCatching {
      val bytes = inputStream.readBytes()
      if (bytes.isEmpty()) {
        error("El archivo seleccionado está vacío.")
      }
      val lowerName = fileName.orEmpty().lowercase(Locale.ROOT)
      val isZip = bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()

      if (lowerName.endsWith(".xlsx") || isZip) {
        val rows = readXlsxRows(ByteArrayInputStream(bytes))
        if (rows.isEmpty()) {
          error("No se encontraron filas con datos en el archivo Excel (.xlsx).")
        }
        val categories = mapRowsToCategories(
          rows = rows,
          targetYear = targetYear,
          targetRegime = targetRegime,
          defaultUnitType = defaultUnitType,
        )
        if (categories.isEmpty()) {
          error("No se pudieron interpretar categorías válidas del Excel. Usa la plantilla o revisa las columnas (Categoría, Salario Base, Plus/Prima).")
        }
        ParsedTableResult(
          categories = categories,
          sourceSummary = "${fileName ?: "Excel (.xlsx)"} · ${categories.size} categorías",
        )
      } else {
        val text = decodeTextBytes(bytes)
        val categories = parseDelimitedRowsToCategories(
          rawText = text,
          targetYear = targetYear,
          targetRegime = targetRegime,
          defaultUnitType = defaultUnitType,
        )
        if (categories.isEmpty()) {
          error("No se encontraron filas válidas. Formato esperado: Código;Categoría;SalarioBase;PlusConvenio;Pagas")
        }
        ParsedTableResult(
          categories = categories,
          sourceSummary = "${fileName ?: "Archivo de texto"} · ${categories.size} categorías",
        )
      }
    }
  }

  fun parseText(
    rawText: String,
    targetYear: Int,
    targetRegime: String,
    defaultUnitType: String,
  ): Result<ParsedTableResult> {
    return runCatching {
      val categories = parseDelimitedRowsToCategories(
        rawText = rawText,
        targetYear = targetYear,
        targetRegime = targetRegime,
        defaultUnitType = defaultUnitType,
      )
      if (categories.isEmpty()) {
        error("No se encontraron filas válidas. Usa: Código;Categoría;SalarioBase;Plus;Pagas")
      }
      ParsedTableResult(
        categories = categories,
        sourceSummary = "Texto pegado · ${categories.size} categorías",
      )
    }
  }

  fun buildTemplateCsv(unitType: String): String = when (unitType) {
    "DAILY_LV" -> buildString {
      appendLine("Codigo;Categoria;SalarioBase;Domingos;Festivos;PPPagasExtras;PlusConvenio;BeneficiosPct;Pagas")
      appendLine("FD-MAE;Maestro;38,85;6,76;1,82;7,80;9,59;10;2")
      appendLine("FD-PEO;Peon;34,87;6,06;1,63;7,00;10,48;10;2")
    }
    "DAILY_NATURAL" -> buildString {
      appendLine("Codigo;Categoria;SalarioBase;PrimaConvenio;Pagas;TipoAntiguedad;AnosTramo;ValorAntiguedad;TipoUnidad")
      appendLine("OB-MAE;Maestro (Diario Fijo);38,85;9,60;2;PERCENT;3;5,0;DAILY_NATURAL")
      appendLine("OB-PEO;Peon (Diario Fijo);34,87;10,49;2;PERCENT;3;5,0;DAILY_NATURAL")
    }
    else -> buildString {
      appendLine("Codigo;Categoria;SalarioBase;PrimaConvenio;Pagas;TipoAntiguedad;AnosTramo;ValorAntiguedad;TipoUnidad")
      appendLine("CAT-01;Oficial de Primera;1142,46;467,33;2;PERCENT;3;5,0;MONTHLY")
      appendLine("CAT-02;Auxiliar Administrativo;1078,16;372,12;2;PERCENT;3;5,0;MONTHLY")
    }
  }

  fun writeTemplateXlsx(outputStream: OutputStream, unitType: String) {
    val lines = buildTemplateCsv(unitType).lines().filter { it.isNotBlank() }
    val rowsXml = StringBuilder()
    lines.forEachIndexed { rIdx, line ->
      val r = rIdx + 1
      val cols = line.split(';')
      rowsXml.append("<row r=\"$r\">")
      cols.forEachIndexed { cIdx, rawVal ->
        val ref = "${colLetter(cIdx)}$r"
        val style = if (rIdx == 0) 1 else 0
        val numVal = if (rIdx > 0 && cIdx >= 2) parseFlexibleNumber(rawVal) else null
        if (numVal != null) {
          rowsXml.append("<c r=\"$ref\" s=\"$style\"><v>${String.format(Locale.US, "%.2f", numVal)}</v></c>")
        } else {
          rowsXml.append("<c r=\"$ref\" t=\"inlineStr\" s=\"$style\"><is><t>${escapeXml(rawVal)}</t></is></c>")
        }
      }
      rowsXml.append("</row>")
    }

    val sheetXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <sheetData>$rowsXml</sheetData>
</worksheet>"""

    ZipOutputStream(outputStream).use { zip ->
      writeZipEntry(zip, "[Content_Types].xml", CONTENT_TYPES_XML)
      writeZipEntry(zip, "_rels/.rels", RELS_XML)
      writeZipEntry(zip, "xl/_rels/workbook.xml.rels", WORKBOOK_RELS_XML)
      writeZipEntry(zip, "xl/workbook.xml", WORKBOOK_XML)
      writeZipEntry(zip, "xl/styles.xml", TEMPLATE_STYLES_XML)
      writeZipEntry(zip, "xl/worksheets/sheet1.xml", sheetXml)
    }
  }

  private fun decodeTextBytes(bytes: ByteArray): String {
    val utf8 = bytes.toString(StandardCharsets.UTF_8).removePrefix("\uFEFF")
    return if (utf8.contains('\uFFFD')) {
      bytes.toString(Charsets.ISO_8859_1).removePrefix("\uFEFF")
    } else {
      utf8
    }
  }

  private fun parseDelimitedRowsToCategories(
    rawText: String,
    targetYear: Int,
    targetRegime: String,
    defaultUnitType: String,
  ): List<SalaryCategoryEntity> {
    val lines = rawText.lines()
      .map { it.trim() }
      .filter { it.isNotBlank() && !it.startsWith("#") }
    if (lines.isEmpty()) return emptyList()

    val rows = lines.map { line ->
      val delimiter = detectDelimiter(line)
      splitDelimitedLine(line, delimiter)
    }
    return mapRowsToCategories(
      rows = rows,
      targetYear = targetYear,
      targetRegime = targetRegime,
      defaultUnitType = defaultUnitType,
    )
  }

  private fun detectDelimiter(line: String): Char = when {
    line.contains(';') -> ';'
    line.contains('\t') -> '\t'
    else -> ','
  }

  private fun splitDelimitedLine(line: String, delimiter: Char): List<String> {
    val result = mutableListOf<String>()
    val current = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < line.length) {
      val ch = line[i]
      when {
        ch == '"' -> {
          if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
            current.append('"')
            i++
          } else {
            inQuotes = !inQuotes
          }
        }
        ch == delimiter && !inQuotes -> {
          result.add(current.toString().trim())
          current.clear()
        }
        else -> current.append(ch)
      }
      i++
    }
    result.add(current.toString().trim())
    return result
  }

  private fun mapRowsToCategories(
    rows: List<List<String>>,
    targetYear: Int,
    targetRegime: String,
    defaultUnitType: String,
  ): List<SalaryCategoryEntity> {
    val nonEmptyRows = rows.filter { row -> row.any { it.isNotBlank() } }
    if (nonEmptyRows.isEmpty()) return emptyList()

    val firstRow = nonEmptyRows.first()
    val headerMap = detectHeaderMapping(firstRow)
    val dataRows = if (headerMap != null) nonEmptyRows.drop(1) else nonEmptyRows

    val parsed = mutableListOf<SalaryCategoryEntity>()
    dataRows.forEachIndexed { index, cols ->
      if (cols.size < 2) return@forEachIndexed

      if (headerMap != null) {
        val rawName = headerMap.nameIdx?.let { cols.getOrNull(it)?.trim() }.orEmpty()
        val rawCode = headerMap.codeIdx?.let { cols.getOrNull(it)?.trim() }.orEmpty()
        val base = headerMap.baseIdx?.let { cols.getOrNull(it) }?.let(::parseFlexibleNumber) ?: return@forEachIndexed
        if (rawName.isBlank() || base <= 0.0) return@forEachIndexed

        val code = rawCode.ifBlank { "CAT-${index + 1}" }
        val sundays = headerMap.sundaysIdx?.let { cols.getOrNull(it) }?.let(::parseFlexibleNumber) ?: 0.0
        val holidays = headerMap.holidaysIdx?.let { cols.getOrNull(it) }?.let(::parseFlexibleNumber) ?: 0.0
        val ppExtras = headerMap.ppExtrasIdx?.let { cols.getOrNull(it) }?.let(::parseFlexibleNumber) ?: 0.0
        val plus = headerMap.plusIdx?.let { cols.getOrNull(it) }?.let(::parseFlexibleNumber) ?: 0.0
        val benefits = headerMap.benefitsIdx?.let { cols.getOrNull(it) }?.let(::parseFlexibleNumber) ?: 10.0
        val extraPays = headerMap.extraPaysIdx?.let { cols.getOrNull(it) }?.let(::parseFlexibleNumber)?.toInt() ?: 2
        val rawSenType = headerMap.seniorityTypeIdx?.let { cols.getOrNull(it) }.orEmpty().uppercase(Locale.ROOT)
        val senType = when {
          rawSenType.contains("FIJ") || rawSenType.contains("FIX") || rawSenType.contains("EUR") -> "FIXED_PER_PERIOD"
          rawSenType.contains("TRAM") || rawSenType.contains("BRACK") -> "CUSTOM_BRACKETS"
          else -> "PERCENT_PER_PERIOD"
        }
        val periodYears = headerMap.periodYearsIdx?.let { cols.getOrNull(it) }?.let(::parseFlexibleNumber)?.toInt()?.coerceAtLeast(1) ?: 3
        val senVal = headerMap.seniorityValueIdx?.let { cols.getOrNull(it) }?.let(::parseFlexibleNumber) ?: 5.0
        val rowUnitType = headerMap.unitTypeIdx?.let { cols.getOrNull(it) }?.trim()?.uppercase(Locale.ROOT)
        val unitType = when {
          rowUnitType in setOf("DAILY_LV", "DAILY_NATURAL", "MONTHLY") -> rowUnitType!!
          sundays > 0.0 || holidays > 0.0 || ppExtras > 0.0 -> "DAILY_LV"
          else -> defaultUnitType
        }

        parsed.add(
          SalaryCategoryEntity(
            code = code,
            name = rawName,
            regime = targetRegime,
            tableYear = targetYear,
            unitType = unitType,
            baseSalary = base,
            sundaysAmount = sundays,
            holidaysAmount = holidays,
            extraPaysDailyAmount = ppExtras,
            benefitsPct = benefits,
            plusConvenio = plus,
            includeSaturdayFifth = unitType == "DAILY_LV",
            extraPaysCount = extraPays.coerceIn(0, 6),
            seniorityType = senType,
            seniorityPeriodYears = periodYears,
            seniorityValue = senVal,
            sortOrder = index + 1,
          )
        )
      } else {
        // Headerless positional fallback:
        // If row starts with numeric col 1 -> Name;Base;Plus...
        // Else if col 2 is numeric -> Code;Name;Base;...
        val maybeCol1Num = cols.getOrNull(1)?.let(::parseFlexibleNumber)
        val maybeCol2Num = cols.getOrNull(2)?.let(::parseFlexibleNumber)
        if (maybeCol1Num == null && maybeCol2Num == null) {
          // Likely an unrecognized header row on index 0; skip it safely
          return@forEachIndexed
        }

        val hasCode = maybeCol1Num == null && maybeCol2Num != null
        val code = if (hasCode) cols[0].ifBlank { "CAT-${index + 1}" } else "CAT-${index + 1}"
        val name = (if (hasCode) cols[1] else cols[0]).trim()
        val offset = if (hasCode) 2 else 1

        val base = cols.getOrNull(offset)?.let(::parseFlexibleNumber) ?: return@forEachIndexed
        if (name.isBlank() || base <= 0.0) return@forEachIndexed

        if (defaultUnitType == "DAILY_LV" && cols.size >= offset + 5 &&
          cols.getOrNull(offset + 1)?.let(::parseFlexibleNumber) != null &&
          cols.getOrNull(offset + 2)?.let(::parseFlexibleNumber) != null &&
          cols.getOrNull(offset + 3)?.let(::parseFlexibleNumber) != null &&
          cols.getOrNull(offset + 4)?.let(::parseFlexibleNumber) != null
        ) {
          // Positional DAILY_LV: Base;Domingos;Festivos;PPPagas;PlusConvenio;[Benef%];[Pagas]
          val dom = parseFlexibleNumber(cols[offset + 1]) ?: 0.0
          val fest = parseFlexibleNumber(cols[offset + 2]) ?: 0.0
          val pp = parseFlexibleNumber(cols[offset + 3]) ?: 0.0
          val plus = parseFlexibleNumber(cols[offset + 4]) ?: 0.0
          val benef = cols.getOrNull(offset + 5)?.let(::parseFlexibleNumber) ?: 10.0
          val pagas = cols.getOrNull(offset + 6)?.let(::parseFlexibleNumber)?.toInt() ?: 2
          parsed.add(
            SalaryCategoryEntity(
              code = code,
              name = name,
              regime = targetRegime,
              tableYear = targetYear,
              unitType = "DAILY_LV",
              baseSalary = base,
              sundaysAmount = dom,
              holidaysAmount = fest,
              extraPaysDailyAmount = pp,
              benefitsPct = benef,
              plusConvenio = plus,
              includeSaturdayFifth = true,
              extraPaysCount = pagas.coerceIn(0, 6),
              sortOrder = index + 1,
            )
          )
        } else {
          val plus = cols.getOrNull(offset + 1)?.let(::parseFlexibleNumber) ?: 0.0
          val extraPays = cols.getOrNull(offset + 2)?.let(::parseFlexibleNumber)?.toInt() ?: 2
          val rawType = cols.getOrNull(offset + 3)?.uppercase(Locale.ROOT) ?: "PERCENT"
          val seniorityType = when {
            rawType.contains("FIJ") || rawType.contains("FIX") || rawType.contains("EUR") -> "FIXED_PER_PERIOD"
            rawType.contains("TRAM") || rawType.contains("BRACK") -> "CUSTOM_BRACKETS"
            else -> "PERCENT_PER_PERIOD"
          }
          val periodYears = cols.getOrNull(offset + 4)?.let(::parseFlexibleNumber)?.toInt()?.coerceAtLeast(1) ?: 3
          val seniorityValue = cols.getOrNull(offset + 5)?.let(::parseFlexibleNumber) ?: 5.0
          val rowUnitType = cols.getOrNull(offset + 6)?.trim()?.uppercase(Locale.ROOT)
          val unitType = if (rowUnitType in setOf("DAILY_LV", "DAILY_NATURAL", "MONTHLY")) {
            rowUnitType!!
          } else {
            defaultUnitType
          }

          parsed.add(
            SalaryCategoryEntity(
              code = code,
              name = name,
              regime = targetRegime,
              tableYear = targetYear,
              unitType = unitType,
              baseSalary = base,
              benefitsPct = 10.0,
              plusConvenio = plus,
              includeSaturdayFifth = unitType == "DAILY_LV",
              extraPaysCount = extraPays.coerceIn(0, 6),
              seniorityType = seniorityType,
              seniorityPeriodYears = periodYears,
              seniorityValue = seniorityValue,
              sortOrder = index + 1,
            )
          )
        }
      }
    }
    return parsed
  }

  private data class HeaderMapping(
    val codeIdx: Int? = null,
    val nameIdx: Int? = null,
    val baseIdx: Int? = null,
    val sundaysIdx: Int? = null,
    val holidaysIdx: Int? = null,
    val ppExtrasIdx: Int? = null,
    val plusIdx: Int? = null,
    val benefitsIdx: Int? = null,
    val extraPaysIdx: Int? = null,
    val seniorityTypeIdx: Int? = null,
    val periodYearsIdx: Int? = null,
    val seniorityValueIdx: Int? = null,
    val unitTypeIdx: Int? = null,
  )

  private fun detectHeaderMapping(row: List<String>): HeaderMapping? {
    val norm = row.map { normalizeHeader(it) }
    val hasTextHeader = norm.any {
      it.contains("categor") || it.contains("puesto") || it.contains("nombre") ||
        it.contains("salario") || it == "base" || it.contains("plus") || it.contains("prima")
    }
    if (!hasTextHeader) return null

    fun findIdx(vararg keywords: String): Int? =
      norm.indexOfFirst { h -> keywords.any { kw -> h.contains(kw) } }.takeIf { it >= 0 }

    val nameIdx = findIdx("categor", "puesto", "nombre", "descripcion")
    val baseIdx = findIdx("salariobase", "salario", "base")
    if (nameIdx == null || baseIdx == null) return null

    return HeaderMapping(
      codeIdx = findIdx("cod"),
      nameIdx = nameIdx,
      baseIdx = baseIdx,
      sundaysIdx = findIdx("doming"),
      holidaysIdx = findIdx("festiv"),
      ppExtrasIdx = findIdx("pppagas", "pagasextras", "ppextra", "prorrata"),
      plusIdx = findIdx("plus", "prima", "convenio"),
      benefitsIdx = findIdx("benef"),
      extraPaysIdx = norm.indexOfFirst { it == "pagas" || it == "numpagas" || it == "extrapays" }.takeIf { it >= 0 },
      seniorityTypeIdx = findIdx("tipoantig", "antiguedadtipo"),
      periodYearsIdx = findIdx("anostramo", "trienio", "anos"),
      seniorityValueIdx = findIdx("valorantig", "valor"),
      unitTypeIdx = findIdx("tipounidad", "unittype", "modalidad"),
    )
  }

  private fun normalizeHeader(raw: String): String {
    val decomposed = Normalizer.normalize(raw.lowercase(Locale.ROOT), Normalizer.Form.NFD)
    return decomposed
      .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
      .replace(Regex("[^a-z0-9]"), "")
  }

  fun parseFlexibleNumber(raw: String?): Double? {
    if (raw.isNullOrBlank()) return null
    val cleaned = raw
      .replace("€", "")
      .replace("%", "")
      .replace("\u00A0", "")
      .replace(" ", "")
      .trim()
    if (cleaned.isEmpty()) return null

    val hasComma = cleaned.contains(',')
    val hasDot = cleaned.contains('.')
    val normalized = when {
      hasComma && hasDot -> {
        if (cleaned.lastIndexOf(',') > cleaned.lastIndexOf('.')) {
          cleaned.replace(".", "").replace(',', '.')
        } else {
          cleaned.replace(",", "")
        }
      }
      hasComma -> cleaned.replace(',', '.')
      else -> cleaned
    }
    return normalized.toDoubleOrNull()
  }

  private fun readXlsxRows(inputStream: InputStream): List<List<String>> {
    val entries = mutableMapOf<String, ByteArray>()
    ZipInputStream(inputStream).use { zip ->
      var entry = zip.nextEntry
      while (entry != null) {
        if (!entry.isDirectory) {
          entries[entry.name.lowercase(Locale.ROOT)] = zip.readBytes()
        }
        entry = zip.nextEntry
      }
    }

    val sharedStrings = entries["xl/sharedstrings.xml"]?.let(::parseSharedStrings).orEmpty()
    val sheetEntryName = entries.keys
      .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
      .sorted()
      .firstOrNull()
      ?: return emptyList()

    val sheetBytes = entries[sheetEntryName] ?: return emptyList()
    return parseWorksheetXml(sheetBytes, sharedStrings)
  }

  private fun parseSharedStrings(bytes: ByteArray): List<String> {
    val strings = mutableListOf<String>()
    val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
    val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
    val siNodes = doc.documentElement.childNodes
    for (i in 0 until siNodes.length) {
      val siNode = siNodes.item(i)
      if (siNode.nodeType == Node.ELEMENT_NODE && localTagName(siNode) == "si") {
        strings.add(collectTextElements(siNode))
      }
    }
    return strings
  }

  private fun collectTextElements(node: Node): String {
    val sb = StringBuilder()
    val children = node.childNodes
    for (i in 0 until children.length) {
      val child = children.item(i)
      if (child.nodeType == Node.ELEMENT_NODE) {
        if (localTagName(child) == "t") {
          sb.append(child.textContent.orEmpty())
        } else {
          sb.append(collectTextElements(child))
        }
      }
    }
    return sb.toString()
  }

  private fun parseWorksheetXml(bytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
    val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))

    val rootChildren = doc.documentElement.childNodes
    for (i in 0 until rootChildren.length) {
      val sheetData = rootChildren.item(i)
      if (sheetData.nodeType != Node.ELEMENT_NODE || localTagName(sheetData) != "sheetData") continue

      val rowNodes = sheetData.childNodes
      for (r in 0 until rowNodes.length) {
        val rowNode = rowNodes.item(r)
        if (rowNode.nodeType != Node.ELEMENT_NODE || localTagName(rowNode) != "row") continue

        val currentRowCells = mutableMapOf<Int, String>()
        var nextFallbackCol = 0
        val cellNodes = rowNode.childNodes
        for (c in 0 until cellNodes.length) {
          val cellNode = cellNodes.item(c)
          if (cellNode.nodeType != Node.ELEMENT_NODE || localTagName(cellNode) != "c") continue
          val cellEl = cellNode as Element
          val cellType = cellEl.getAttribute("t")
          val ref = cellEl.getAttribute("r")
          val colIdx = if (ref.isNotBlank()) columnIndexFromRef(ref) else nextFallbackCol
          nextFallbackCol = colIdx + 1

          val raw = extractCellText(cellEl)
          val resolved = when (cellType) {
            "s" -> raw.toIntOrNull()?.let { idx -> sharedStrings.getOrNull(idx) } ?: raw
            else -> raw
          }
          if (resolved.isNotEmpty() && colIdx >= 0) {
            currentRowCells[colIdx] = resolved
          }
        }
        if (currentRowCells.isNotEmpty()) {
          val maxCol = currentRowCells.keys.maxOrNull() ?: -1
          rows.add((0..maxCol).map { idx -> currentRowCells[idx].orEmpty() })
        }
      }
    }
    return rows
  }

  private fun extractCellText(cellEl: Element): String {
    val children = cellEl.childNodes
    for (i in 0 until children.length) {
      val child = children.item(i)
      if (child.nodeType == Node.ELEMENT_NODE) {
        when (localTagName(child)) {
          "v" -> return child.textContent.orEmpty().trim()
          "is" -> return collectTextElements(child).trim()
        }
      }
    }
    return ""
  }

  private fun localTagName(node: Node): String =
    node.localName ?: node.nodeName.substringAfter(':')

  private fun columnIndexFromRef(ref: String): Int {
    var col = 0
    for (ch in ref) {
      if (ch in 'A'..'Z') {
        col = col * 26 + (ch - 'A' + 1)
      } else if (ch in 'a'..'z') {
        col = col * 26 + (ch - 'a' + 1)
      } else {
        break
      }
    }
    return (col - 1).coerceAtLeast(0)
  }

  private fun colLetter(index: Int): String = ('A' + index).toString()

  private fun escapeXml(input: String): String =
    input
      .replace("&", "&amp;")
      .replace("<", "&lt;")
      .replace(">", "&gt;")
      .replace("\"", "&quot;")
      .replace("'", "&apos;")

  private fun writeZipEntry(zip: ZipOutputStream, name: String, content: String) {
    zip.putNextEntry(java.util.zip.ZipEntry(name))
    zip.write(content.toByteArray(StandardCharsets.UTF_8))
    zip.closeEntry()
  }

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
    <sheet name="Plantilla Tabla" sheetId="1" r:id="rId1"/>
  </sheets>
</workbook>"""

  private const val TEMPLATE_STYLES_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="2">
    <font><sz val="11"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><name val="Calibri"/></font>
  </fonts>
  <fills count="2">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
  </fills>
  <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="2">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0"/>
  </cellXfs>
</styleSheet>"""
}
