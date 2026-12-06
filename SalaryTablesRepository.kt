package com.example.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.InputStream
import kotlin.math.roundToInt

class SalaryTablesRepository(private val dao: PayrollDao) {
  val categories: Flow<List<SalaryCategoryEntity>> = dao.observeCategories()
  val seniorityBrackets: Flow<List<SeniorityBracketEntity>> = dao.observeSeniorityBrackets()
  val concepts: Flow<List<PayrollConceptEntity>> = dao.observeConcepts()
  val companyConfig: Flow<CompanyConfigEntity> =
    dao.observeCompanyConfig().map { it ?: CompanyConfigEntity() }

  suspend fun ensureStarterDataLoaded() {
    if (dao.countCompanyConfig() == 0) {
      dao.upsertCompanyConfig(CompanyConfigEntity())
    }
    if (dao.countCategories() == 0) {
      dao.insertCategories(official2026And2027Categories())
      dao.insertBrackets(defaultGeneralBrackets())
      if (dao.countConcepts() == 0) {
        dao.insertConcepts(defaultConcepts())
      }
    }
  }

  suspend fun restoreOfficialTables() {
    dao.deleteAllCategories()
    dao.deleteAllBrackets()
    dao.insertCategories(official2026And2027Categories())
    dao.insertBrackets(defaultGeneralBrackets())
  }

  /**
   * Applies a percentage raise from 2026 Fijo-Discontinuo categories into 2027 (default +3.00%, matching
   * the official 2027 Fijo Indefinido increase in the Convenio PDF).
   */
  suspend fun regenerate2027From2026(regime: String, raisePercent: Double): Int =
    copyTableWithRaise(
      sourceYear = 2026,
      sourceRegime = regime,
      targetYear = 2027,
      targetRegime = regime,
      raisePercent = raisePercent,
    )

  suspend fun copyTableWithRaise(
    sourceYear: Int,
    sourceRegime: String,
    targetYear: Int,
    targetRegime: String,
    raisePercent: Double,
  ): Int {
    val cleanTargetRegime = targetRegime.trim().ifBlank { sourceRegime }
    val source = dao.getCategoriesByYearAndRegime(sourceYear, sourceRegime)
    if (source.isEmpty()) return 0
    val factor = 1.0 + (raisePercent / 100.0)
    val raiseSign = if (raisePercent >= 0) "+" else ""
    val noteSuffix = if (raisePercent == 0.0) {
      "Copia de $sourceYear"
    } else {
      "Subida $raiseSign${String.format(java.util.Locale.GERMAN, "%.2f", raisePercent)}% sobre $sourceYear"
    }
    val copied = source.map { cat ->
      cat.copy(
        id = 0L,
        regime = cleanTargetRegime,
        tableYear = targetYear,
        baseSalary = round2(cat.baseSalary * factor),
        sundaysAmount = round2(cat.sundaysAmount * factor),
        holidaysAmount = round2(cat.holidaysAmount * factor),
        extraPaysDailyAmount = round2(cat.extraPaysDailyAmount * factor),
        plusConvenio = round2(cat.plusConvenio * factor),
        notes = if (cat.notes.isBlank()) noteSuffix else "${cat.notes.replace(sourceYear.toString(), targetYear.toString())} · $noteSuffix",
      )
    }
    dao.deleteCategoriesByYearAndRegime(targetYear, cleanTargetRegime)
    dao.insertCategories(copied)
    return copied.size
  }

  suspend fun deleteTable(year: Int, regime: String) {
    dao.deleteCategoriesByYearAndRegime(year, regime)
  }

  suspend fun saveCategory(category: SalaryCategoryEntity): Long = dao.insertCategory(category)

  suspend fun deleteCategory(id: Long) {
    dao.deleteBracketsForCategory(id)
    dao.deleteCategoryById(id)
  }

  suspend fun saveBracket(bracket: SeniorityBracketEntity): Long = dao.insertBracket(bracket)

  suspend fun deleteBracket(id: Long) = dao.deleteBracketById(id)

  suspend fun saveConcept(concept: PayrollConceptEntity): Long = dao.insertConcept(concept)

  suspend fun deleteConcept(id: Long) = dao.deleteConceptById(id)

  suspend fun saveCompanyConfig(config: CompanyConfigEntity) = dao.upsertCompanyConfig(config)

  suspend fun importParsedCategories(
    categories: List<SalaryCategoryEntity>,
    replaceExisting: Boolean,
    targetYear: Int,
    targetRegime: String,
    defaultUnitType: String,
  ): Int {
    val cleanRegime = targetRegime.trim().ifBlank { "FIJO_DISCONTINUO" }
    val normalized = categories.mapIndexed { idx, cat ->
      cat.copy(
        id = 0L,
        regime = cleanRegime,
        tableYear = targetYear,
        unitType = cat.unitType.ifBlank { defaultUnitType },
        sortOrder = idx + 1,
      )
    }
    if (replaceExisting) {
      dao.deleteCategoriesByYearAndRegime(targetYear, cleanRegime)
    }
    dao.insertCategories(normalized)
    return normalized.size
  }

  suspend fun importCategoriesFromStream(
    inputStream: InputStream,
    fileName: String?,
    replaceExisting: Boolean,
    targetYear: Int,
    targetRegime: String,
    defaultUnitType: String,
  ): Result<Int> {
    return TableAttachmentParser.parseStream(
      inputStream = inputStream,
      fileName = fileName,
      targetYear = targetYear,
      targetRegime = targetRegime.trim().ifBlank { "FIJO_DISCONTINUO" },
      defaultUnitType = defaultUnitType,
    ).mapCatching { parsed ->
      importParsedCategories(
        categories = parsed.categories,
        replaceExisting = replaceExisting,
        targetYear = targetYear,
        targetRegime = targetRegime,
        defaultUnitType = defaultUnitType,
      )
    }
  }

  suspend fun importCategoriesFromText(
    rawText: String,
    replaceExisting: Boolean,
    targetYear: Int = 2026,
    targetRegime: String = "FIJO_DISCONTINUO",
    defaultUnitType: String = if (targetRegime == "FIJO_DISCONTINUO") "DAILY_LV" else "MONTHLY",
  ): Result<Int> {
    return TableAttachmentParser.parseText(
      rawText = rawText,
      targetYear = targetYear,
      targetRegime = targetRegime.trim().ifBlank { "FIJO_DISCONTINUO" },
      defaultUnitType = defaultUnitType,
    ).mapCatching { parsed ->
      importParsedCategories(
        categories = parsed.categories,
        replaceExisting = replaceExisting,
        targetYear = targetYear,
        targetRegime = targetRegime,
        defaultUnitType = defaultUnitType,
      )
    }
  }

  private fun official2026And2027Categories(): List<SalaryCategoryEntity> {
    val fd2026 = fijoDiscontinuo2026()
    // Official 2027 raise derived directly from PDF 2026 -> 2027 Fijos Indefinidos (+3.00%)
    val fd2027 = fd2026.map { cat ->
      cat.copy(
        tableYear = 2027,
        baseSalary = round2(cat.baseSalary * 1.03),
        sundaysAmount = round2(cat.sundaysAmount * 1.03),
        holidaysAmount = round2(cat.holidaysAmount * 1.03),
        extraPaysDailyAmount = round2(cat.extraPaysDailyAmount * 1.03),
        plusConvenio = round2(cat.plusConvenio * 1.03),
        notes = if (cat.notes.isBlank()) "Subida 2027 (+3,00%)" else "${cat.notes} · Subida 2027 (+3,00%)",
      )
    }
    return fd2026 + fd2027 + fijosIndefinidos2026() + fijosIndefinidos2027()
  }

  /**
   * Exact BOP Sevilla Nº 92 (15/05/2026) tables for Contrato & Fijos Discontinuos (L-V 8h).
   */
  private fun fijoDiscontinuo2026(): List<SalaryCategoryEntity> = listOf(
    fdCat(1, "FD-MAE", "Maestro", 38.85, 6.76, 1.82, 7.80, 9.59, "Tabla BOP 2026 · Jornada 8h L-V"),
    fdCat(2, "FD-OF1", "Oficiales de Primera", 36.53, 6.35, 1.71, 7.33, 10.03, "Tabla BOP 2026 · Jornada 8h L-V"),
    fdCat(3, "FD-OF2", "Oficiales de Segunda", 36.53, 6.35, 1.71, 7.33, 9.53, "Incluye Oficial de balsa y/o depuración (Comisión Paritaria)"),
    fdCat(4, "FD-AYU", "Ayudantes Especialistas", 35.93, 6.25, 1.68, 7.21, 9.66, "Incluye Especialistas, Salmuerista, Etiquetadora y Carretillero"),
    fdCat(5, "FD-PEO", "Peones / Escogedores / Operarios / Limpieza", 34.87, 6.06, 1.63, 7.00, 10.48, "Incluye Peón, Encargados equipos/monitores, Boteros, Pesadores, Alimentadores, Escogedores, Desgüesadores, Rellenadores, Operarios y Limpieza"),
    fdCat(6, "FD-APR", "Aprendices (1º-4º año) y Pinches (16-17 años)", 28.75, 5.00, 1.35, 5.77, 10.48, "Tabla BOP 2026 · Jornada 8h L-V"),
  )

  private fun fdCat(
    order: Int,
    code: String,
    name: String,
    base: Double,
    dom: Double,
    fest: Double,
    ppPagas: Double,
    pConv: Double,
    notes: String,
  ): SalaryCategoryEntity = SalaryCategoryEntity(
    code = code,
    name = name,
    regime = "FIJO_DISCONTINUO",
    tableYear = 2026,
    unitType = "DAILY_LV",
    baseSalary = base,
    sundaysAmount = dom,
    holidaysAmount = fest,
    extraPaysDailyAmount = ppPagas,
    benefitsPct = 10.0,
    plusConvenio = pConv,
    includeSaturdayFifth = true,
    extraPaysCount = 2,
    extraPayIncludesSeniority = true,
    seniorityType = "PERCENT_PER_PERIOD",
    seniorityPeriodYears = 3,
    seniorityValue = 5.0,
    maxSeniorityPeriods = 2,
    notes = notes,
    sortOrder = order,
  )

  /**
   * Exact PDF Page 5 (2026) tables for Fijos Indefinidos.
   */
  private fun fijosIndefinidos2026(): List<SalaryCategoryEntity> = listOf(
    // Técnicos con Título Superior (Mensual)
    fiMonthly(1, "TS-DIR", "Técnicos Título Superior (Director / Jefe Lab. / Técnico)", 1614.55, 0.0, "Técnicos con Título Superior · Prima convencional"),
    // Técnicos de Grado Medio (Mensual)
    fiMonthly(2, "TM-ING", "Técnicos Grado Medio (Ingeniero / Graduado Social / ATS)", 1404.00, 0.0, "Técnicos de Grado Medio · Prima convencional"),
    // Técnicos No Titulados (Mensual)
    fiMonthly(3, "TN-MAE", "Maestros Cocedores / Contramaestres", 1164.80, 282.17, "Técnicos No Titulados"),
    fiMonthly(4, "TN-ANA", "Analista (Of. Laboratorio)", 1095.85, 274.94, "Técnicos No Titulados"),
    fiMonthly(5, "TN-AUX", "Auxiliares Laboratorios", 1046.76, 268.87, "Técnicos No Titulados"),
    fiMonthly(6, "TN-ASP", "Aspirante Laboratorio (hasta 1 año)", 640.17, 440.63, "Técnicos No Titulados"),
    // Empleados (Mensual)
    fiMonthly(7, "EM-JF1", "Jefe de Primera (Empleados)", 1272.00, 502.46, "Empleados · Mensual"),
    fiMonthly(8, "EM-JF2", "Jefe de Segunda (Empleados)", 1272.00, 431.48, "Empleados · Mensual"),
    fiMonthly(9, "EM-OF1", "Oficiales de Primera (Empleados)", 1109.18, 453.66, "Empleados · Mensual"),
    fiMonthly(10, "EM-OF2", "Oficiales de Segunda (Empleados)", 1109.18, 355.27, "Empleados · Mensual"),
    fiMonthly(11, "EM-AUX", "Auxiliares Administrativos", 1046.76, 361.28, "Empleados · Mensual"),
    fiMonthly(12, "EM-A18", "Auxiliares hasta 18 años", 640.17, 440.63, "Empleados · Mensual"),
    // Subalternos (Mensual)
    fiMonthly(13, "SB-ENG", "Encargados Generales", 1046.76, 361.28, "Subalternos · Mensual"),
    fiMonthly(14, "SB-ENS", "Encargados de Secciones", 1046.76, 345.24, "Subalternos · Mensual"),
    fiMonthly(15, "SB-CAP", "Capataces de Peones", 1046.76, 328.88, "Subalternos · Mensual"),
    fiMonthly(16, "SB-VAR", "Basculeros / Pesadores / Guardas / Ordenanzas", 1046.76, 299.66, "Subalternos · Mensual"),
    fiMonthly(17, "SB-BOT", "Botones hasta 18 años", 640.17, 440.63, "Subalternos · Mensual"),
    // Obreros Fijos Indefinidos (Salario Diario)
    fiDaily(18, "OB-MAE", "Maestro (Obrero Fijo)", 38.85, 9.60, "Obreros Fijos Indefinidos · Salario diario"),
    fiDaily(19, "OB-OF1", "Oficiales de Primera (Obrero Fijo)", 36.53, 10.03, "Obreros Fijos Indefinidos · Salario diario"),
    fiDaily(20, "OB-OF2", "Oficiales de Segunda (Obrero Fijo)", 36.53, 9.54, "Incluye Oficial de balsa y/o depuración"),
    fiDaily(21, "OB-AYU", "Ayudantes Especialistas (Obrero Fijo)", 35.93, 9.67, "Incluye Especialistas, Salmuerista, Etiquetadora y Carretillero"),
    fiDaily(22, "OB-PEO", "Peones / Operarios / Limpieza (Obrero Fijo)", 34.87, 10.49, "Incluye Peones, Encargados equipos, Boteros, Escogedores y Limpieza"),
    fiDaily(23, "OB-APR", "Aprendices (1º-4º año) y Pinches 16-17 (Fijo)", 28.75, 10.49, "Obreros Fijos Indefinidos · Salario diario"),
  )

  /**
   * Exact PDF Page 6 (2027) tables for Fijos Indefinidos.
   */
  private fun fijosIndefinidos2027(): List<SalaryCategoryEntity> = listOf(
    fiMonthly2027(1, "TS-DIR", "Técnicos Título Superior (Director / Jefe Lab. / Técnico)", 1662.99, 0.0, "Técnicos con Título Superior · 2027 (+3%)"),
    fiMonthly2027(2, "TM-ING", "Técnicos Grado Medio (Ingeniero / Graduado Social / ATS)", 1446.12, 0.0, "Técnicos de Grado Medio · 2027 (+3%)"),
    fiMonthly2027(3, "TN-MAE", "Maestros Cocedores / Contramaestres", 1199.74, 290.64, "Técnicos No Titulados · 2027"),
    fiMonthly2027(4, "TN-ANA", "Analista (Of. Laboratorio)", 1128.73, 283.19, "Técnicos No Titulados · 2027"),
    fiMonthly2027(5, "TN-AUX", "Auxiliares Laboratorios", 1078.16, 276.94, "Técnicos No Titulados · 2027"),
    fiMonthly2027(6, "TN-ASP", "Aspirante Laboratorio (hasta 1 año)", 659.38, 453.85, "Técnicos No Titulados · 2027"),
    fiMonthly2027(7, "EM-JF1", "Jefe de Primera (Empleados)", 1310.16, 517.53, "Empleados · Mensual 2027"),
    fiMonthly2027(8, "EM-JF2", "Jefe de Segunda (Empleados)", 1310.16, 444.42, "Empleados · Mensual 2027"),
    fiMonthly2027(9, "EM-OF1", "Oficiales de Primera (Empleados)", 1142.46, 467.33, "Empleados · Mensual 2027"),
    fiMonthly2027(10, "EM-OF2", "Oficiales de Segunda (Empleados)", 1142.46, 365.93, "Empleados · Mensual 2027"),
    fiMonthly2027(11, "EM-AUX", "Auxiliares Administrativos", 1078.16, 372.12, "Empleados · Mensual 2027"),
    fiMonthly2027(12, "EM-A18", "Auxiliares hasta 18 años", 659.38, 453.85, "Empleados · Mensual 2027"),
    fiMonthly2027(13, "SB-ENG", "Encargados Generales", 1078.16, 372.12, "Subalternos · Mensual 2027"),
    fiMonthly2027(14, "SB-ENS", "Encargados de Secciones", 1078.16, 355.60, "Subalternos · Mensual 2027"),
    fiMonthly2027(15, "SB-CAP", "Capataces de Peones", 1078.16, 338.75, "Subalternos · Mensual 2027"),
    fiMonthly2027(16, "SB-VAR", "Basculeros / Pesadores / Guardas / Ordenanzas", 1078.16, 308.65, "Subalternos · Mensual 2027"),
    fiMonthly2027(17, "SB-BOT", "Botones hasta 18 años", 659.38, 453.85, "Subalternos · Mensual 2027"),
    fiDaily2027(18, "OB-MAE", "Maestro (Obrero Fijo)", 40.02, 9.89, "Obreros Fijos Indefinidos · Salario diario 2027"),
    fiDaily2027(19, "OB-OF1", "Oficiales de Primera (Obrero Fijo)", 37.63, 10.33, "Obreros Fijos Indefinidos · Salario diario 2027"),
    fiDaily2027(20, "OB-OF2", "Oficiales de Segunda (Obrero Fijo)", 37.63, 9.83, "Incluye Oficial de balsa y/o depuración · 2027"),
    fiDaily2027(21, "OB-AYU", "Ayudantes Especialistas (Obrero Fijo)", 37.01, 9.96, "Incluye Especialistas, Salmuerista, Etiquetadora y Carretillero · 2027"),
    fiDaily2027(22, "OB-PEO", "Peones / Operarios / Limpieza (Obrero Fijo)", 35.92, 10.80, "Incluye Peones, Encargados equipos, Boteros, Escogedores y Limpieza · 2027"),
    fiDaily2027(23, "OB-APR", "Aprendices (1º-4º año) y Pinches 16-17 (Fijo)", 29.61, 10.80, "Obreros Fijos Indefinidos · Salario diario 2027"),
  )

  private fun fiMonthly(order: Int, code: String, name: String, base: Double, prima: Double, notes: String) =
    SalaryCategoryEntity(
      code = code,
      name = name,
      regime = "FIJO_INDEFINIDO",
      tableYear = 2026,
      unitType = "MONTHLY",
      baseSalary = base,
      benefitsPct = 10.0,
      plusConvenio = prima,
      extraPaysCount = 2,
      extraPayIncludesSeniority = true,
      seniorityType = "PERCENT_PER_PERIOD",
      seniorityPeriodYears = 3,
      seniorityValue = 5.0,
      maxSeniorityPeriods = 2,
      notes = notes,
      sortOrder = order,
    )

  private fun fiMonthly2027(order: Int, code: String, name: String, base: Double, prima: Double, notes: String) =
    fiMonthly(order, code, name, base, prima, notes).copy(tableYear = 2027)

  private fun fiDaily(order: Int, code: String, name: String, base: Double, prima: Double, notes: String) =
    SalaryCategoryEntity(
      code = code,
      name = name,
      regime = "FIJO_INDEFINIDO",
      tableYear = 2026,
      unitType = "DAILY_NATURAL",
      baseSalary = base,
      benefitsPct = 10.0,
      plusConvenio = prima,
      extraPaysCount = 2,
      extraPayIncludesSeniority = true,
      seniorityType = "PERCENT_PER_PERIOD",
      seniorityPeriodYears = 3,
      seniorityValue = 5.0,
      maxSeniorityPeriods = 2,
      notes = notes,
      sortOrder = order,
    )

  private fun fiDaily2027(order: Int, code: String, name: String, base: Double, prima: Double, notes: String) =
    fiDaily(order, code, name, base, prima, notes).copy(tableYear = 2027)

  private fun defaultGeneralBrackets(): List<SeniorityBracketEntity> = listOf(
    SeniorityBracketEntity(categoryId = 0L, minYears = 0, maxYears = 2, label = "0% Antigüedad (0-2 años)", isPercentage = true, amountOrPercent = 0.0),
    SeniorityBracketEntity(categoryId = 0L, minYears = 3, maxYears = 5, label = "5% Antigüedad (1 trienio)", isPercentage = true, amountOrPercent = 5.0),
    SeniorityBracketEntity(categoryId = 0L, minYears = 6, maxYears = null, label = "10% Antigüedad (2+ trienios)", isPercentage = true, amountOrPercent = 10.0),
  )

  private fun defaultConcepts(): List<PayrollConceptEntity> = listOf(
    PayrollConceptEntity(
      code = "C01",
      name = "Plus Transporte",
      kind = "EARNING_NON_SALARIAL",
      calcMode = "FIXED",
      defaultAmount = 60.00,
      defaultUnits = 1.0,
      isOvertime = false,
      cotizaSS = true,
      tributaIRPF = true,
      activeByDefault = false,
      description = "Compensación desplazamiento",
    ),
    PayrollConceptEntity(
      code = "C02",
      name = "Horas Extraordinarias",
      kind = "EARNING_SALARIAL",
      calcMode = "PER_UNIT",
      defaultAmount = 15.00,
      defaultUnits = 1.0,
      isOvertime = true,
      cotizaSS = true,
      tributaIRPF = true,
      activeByDefault = false,
      description = "Horas extra realizadas en el periodo",
    ),
    PayrollConceptEntity(
      code = "C03",
      name = "Plus Nocturnidad / Turno",
      kind = "EARNING_SALARIAL",
      calcMode = "PER_UNIT",
      defaultAmount = 12.00,
      defaultUnits = 1.0,
      isOvertime = false,
      cotizaSS = true,
      tributaIRPF = true,
      activeByDefault = false,
      description = "Complemento por jornada nocturna o turno",
    ),
    PayrollConceptEntity(
      code = "D01",
      name = "Anticipo Nómina",
      kind = "DEDUCTION_FIXED",
      calcMode = "FIXED",
      defaultAmount = 150.00,
      defaultUnits = 1.0,
      isOvertime = false,
      cotizaSS = false,
      tributaIRPF = false,
      activeByDefault = false,
      description = "Descuento por anticipo ya percibido",
    ),
  )

  private fun round2(value: Double): Double = (value * 100.0).roundToInt() / 100.0
}
