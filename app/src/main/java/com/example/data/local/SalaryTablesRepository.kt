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
      dao.insertCategories(official2023To2027Categories())
      dao.insertBrackets(defaultGeneralBrackets())
      if (dao.countConcepts() == 0) {
        dao.insertConcepts(defaultConcepts())
      }
    } else {
      val existing = dao.getAllCategoriesOnce()
      val existingKeys = existing.map { "${it.tableYear}|${it.regime}|${it.code}" }.toSet()
      val allStarter = official2023To2027Categories()
      val missingStarter = allStarter.filter {
        "${it.tableYear}|${it.regime}|${it.code}" !in existingKeys
      }
      if (missingStarter.isNotEmpty()) {
        dao.insertCategories(missingStarter)
      }
      // Non-destructively upgrade old default 3+3 seniority on official starter categories to Art. 39 (4+3 max 10%)
      val officialCodes = allStarter.map { it.code }.toSet()
      existing.filter {
        it.code in officialCodes &&
          it.seniorityType == "PERCENT_PER_PERIOD" &&
          it.seniorityPeriodYears == 3 &&
          it.maxSeniorityPeriods == 2
      }.forEach { legacyCat ->
        dao.insertCategory(
          legacyCat.copy(
            seniorityType = "CONVENIO_4_3",
            seniorityPeriodYears = 4,
          )
        )
      }
    }
  }

  suspend fun restoreOfficialTables() {
    dao.deleteAllCategories()
    dao.deleteAllBrackets()
    dao.insertCategories(official2023To2027Categories())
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
    defaultUnitType: String = com.example.domain.RegimeCatalog.defaultUnitType(targetRegime),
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

  private fun official2023To2027Categories(): List<SalaryCategoryEntity> {
    val fdAll = fijoDiscontinuo2023() +
      fijoDiscontinuo2024() +
      fijoDiscontinuo2025() +
      fijoDiscontinuo2026() +
      fijoDiscontinuo2027()

    val contratoAll = fdAll.map { cat ->
      cat.copy(
        regime = "CONTRATO",
        code = cat.code.replaceFirst("FD-", "CT-"),
      )
    }

    val fiAll = fijosIndefinidos2023() +
      fijosIndefinidos2024() +
      fijosIndefinidos2025() +
      fijosIndefinidos2026() +
      fijosIndefinidos2027()

    return fdAll + contratoAll + fiAll
  }

  private fun fijoDiscontinuo2023(): List<SalaryCategoryEntity> = listOf(
    fdCat(1, "FD-MAE", "Maestro", 35.04, 6.09, 1.64, 7.03, 8.65, "Convenio 2023 · Jornada 8h L-V", 2023),
    fdCat(2, "FD-OF1", "Oficiales de Primera", 32.95, 5.73, 1.54, 6.61, 9.05, "Convenio 2023 · Jornada 8h L-V", 2023),
    fdCat(3, "FD-OF2", "Oficiales de Segunda", 32.95, 5.73, 1.54, 6.61, 8.60, "Incluye Oficial de balsa y/o depuración (Comisión Paritaria)", 2023),
    fdCat(4, "FD-AYU", "Ayudantes Especialistas", 32.40, 5.63, 1.52, 6.50, 8.71, "Incluye Especialistas, Salmuerista, Etiquetadora y Carretillero", 2023),
    fdCat(5, "FD-PEO", "Peones / Escogedores / Operarios / Limpieza", 31.45, 5.47, 1.47, 6.31, 9.46, "Incluye Peón, Encargados equipos/monitores, Boteros, Pesadores, Alimentadores, Escogedores, Desgüesadores, Rellenadores, Operarios y Limpieza", 2023),
    fdCat(6, "FD-APR", "Aprendices (1º-4º año) y Pinches (16-17 años)", 25.93, 4.51, 1.21, 5.20, 9.46, "Convenio 2023 · Jornada 8h L-V", 2023),
    fdLabFromMonthly(7, "FD-ANA", "Analista (Of. Laboratorio)", 988.41, 247.98, 2023),
    fdLabFromMonthly(8, "FD-AUX", "Auxiliares Laboratorios", 944.13, 242.51, 2023),
    fdLabFromMonthly(9, "FD-ASP", "Aspirante Laboratorio (hasta 1 año)", 577.40, 397.43, 2023),
  )

  private fun fijoDiscontinuo2024(): List<SalaryCategoryEntity> = listOf(
    fdCat(1, "FD-MAE", "Maestro", 36.44, 6.34, 1.71, 7.31, 9.00, "Convenio 2024 (+4,0%) · Jornada 8h L-V", 2024),
    fdCat(2, "FD-OF1", "Oficiales de Primera", 34.27, 5.96, 1.60, 6.88, 9.41, "Convenio 2024 (+4,0%) · Jornada 8h L-V", 2024),
    fdCat(3, "FD-OF2", "Oficiales de Segunda", 34.27, 5.96, 1.60, 6.88, 8.94, "Incluye Oficial de balsa y/o depuración (Comisión Paritaria)", 2024),
    fdCat(4, "FD-AYU", "Ayudantes Especialistas", 33.70, 5.86, 1.58, 6.76, 9.06, "Incluye Especialistas, Salmuerista, Etiquetadora y Carretillero", 2024),
    fdCat(5, "FD-PEO", "Peones / Escogedores / Operarios / Limpieza", 32.71, 5.69, 1.53, 6.56, 9.84, "Incluye Peón, Encargados equipos/monitores, Boteros, Pesadores, Alimentadores, Escogedores, Desgüesadores, Rellenadores, Operarios y Limpieza", 2024),
    fdCat(6, "FD-APR", "Aprendices (1º-4º año) y Pinches (16-17 años)", 26.97, 4.69, 1.26, 5.41, 9.84, "Convenio 2024 (+4,0%) · Jornada 8h L-V", 2024),
    fdLabFromMonthly(7, "FD-ANA", "Analista (Of. Laboratorio)", 1027.95, 257.90, 2024),
    fdLabFromMonthly(8, "FD-AUX", "Auxiliares Laboratorios", 981.90, 252.21, 2024),
    fdLabFromMonthly(9, "FD-ASP", "Aspirante Laboratorio (hasta 1 año)", 600.50, 413.33, 2024),
  )

  private fun fijoDiscontinuo2025(): List<SalaryCategoryEntity> = listOf(
    fdCat(1, "FD-MAE", "Maestro", 37.72, 6.56, 1.77, 7.57, 9.31, "Convenio 2025 (+3,5%) · Jornada 8h L-V", 2025),
    fdCat(2, "FD-OF1", "Oficiales de Primera", 35.47, 6.17, 1.66, 7.12, 9.74, "Convenio 2025 (+3,5%) · Jornada 8h L-V", 2025),
    fdCat(3, "FD-OF2", "Oficiales de Segunda", 35.47, 6.17, 1.66, 7.12, 9.25, "Incluye Oficial de balsa y/o depuración (Comisión Paritaria)", 2025),
    fdCat(4, "FD-AYU", "Ayudantes Especialistas", 34.88, 6.07, 1.63, 7.00, 9.38, "Incluye Especialistas, Salmuerista, Etiquetadora y Carretillero", 2025),
    fdCat(5, "FD-PEO", "Peones / Escogedores / Operarios / Limpieza", 33.85, 5.89, 1.58, 6.79, 10.18, "Incluye Peón, Encargados equipos/monitores, Boteros, Pesadores, Alimentadores, Escogedores, Desgüesadores, Rellenadores, Operarios y Limpieza", 2025),
    fdCat(6, "FD-APR", "Aprendices (1º-4º año) y Pinches (16-17 años)", 27.91, 4.85, 1.31, 5.60, 10.18, "Convenio 2025 (+3,5%) · Jornada 8h L-V", 2025),
    fdLabFromMonthly(7, "FD-ANA", "Analista (Of. Laboratorio)", 1063.93, 266.93, 2025),
    fdLabFromMonthly(8, "FD-AUX", "Auxiliares Laboratorios", 1016.27, 261.04, 2025),
    fdLabFromMonthly(9, "FD-ASP", "Aspirante Laboratorio (hasta 1 año)", 621.52, 427.80, 2025),
  )

  /**
   * Exact Convenio 2026 tables for Contrato & Fijos Discontinuos (L-V 8h),
   * including Laboratorio categories adapted to L-V 8h.
   */
  private fun fijoDiscontinuo2026(): List<SalaryCategoryEntity> = listOf(
    fdCat(1, "FD-MAE", "Maestro", 38.85, 6.76, 1.82, 7.80, 9.59, "Convenio 2026 (+3,0%) · Jornada 8h L-V", 2026),
    fdCat(2, "FD-OF1", "Oficiales de Primera", 36.53, 6.35, 1.71, 7.33, 10.03, "Convenio 2026 (+3,0%) · Jornada 8h L-V", 2026),
    fdCat(3, "FD-OF2", "Oficiales de Segunda", 36.53, 6.35, 1.71, 7.33, 9.53, "Incluye Oficial de balsa y/o depuración (Comisión Paritaria)", 2026),
    fdCat(4, "FD-AYU", "Ayudantes Especialistas", 35.93, 6.25, 1.68, 7.21, 9.66, "Incluye Especialistas, Salmuerista, Etiquetadora y Carretillero", 2026),
    fdCat(5, "FD-PEO", "Peones / Escogedores / Operarios / Limpieza", 34.87, 6.06, 1.63, 7.00, 10.48, "Incluye Peón, Encargados equipos/monitores, Boteros, Pesadores, Alimentadores, Escogedores, Desgüesadores, Rellenadores, Operarios y Limpieza", 2026),
    fdCat(6, "FD-APR", "Aprendices (1º-4º año) y Pinches (16-17 años)", 28.75, 5.00, 1.35, 5.77, 10.48, "Convenio 2026 (+3,0%) · Jornada 8h L-V", 2026),
    fdLabFromMonthly(7, "FD-ANA", "Analista (Of. Laboratorio)", 1095.85, 274.94, 2026),
    fdLabFromMonthly(8, "FD-AUX", "Auxiliares Laboratorios", 1046.76, 268.87, 2026),
    fdLabFromMonthly(9, "FD-ASP", "Aspirante Laboratorio (hasta 1 año)", 640.17, 440.63, 2026),
  )

  /**
   * Exact Convenio 2027 (+3,0%) tables for Contrato & Fijos Discontinuos (L-V 8h).
   */
  private fun fijoDiscontinuo2027(): List<SalaryCategoryEntity> = listOf(
    fdCat(1, "FD-MAE", "Maestro", 40.02, 6.96, 1.87, 8.03, 9.88, "Convenio 2027 (+3,0%) · Jornada 8h L-V", 2027),
    fdCat(2, "FD-OF1", "Oficiales de Primera", 37.63, 6.54, 1.76, 7.55, 10.33, "Convenio 2027 (+3,0%) · Jornada 8h L-V", 2027),
    fdCat(3, "FD-OF2", "Oficiales de Segunda", 37.63, 6.54, 1.76, 7.55, 9.82, "Incluye Oficial de balsa y/o depuración (Comisión Paritaria)", 2027),
    fdCat(4, "FD-AYU", "Ayudantes Especialistas", 37.01, 6.44, 1.73, 7.43, 9.95, "Incluye Especialistas, Salmuerista, Etiquetadora y Carretillero", 2027),
    fdCat(5, "FD-PEO", "Peones / Escogedores / Operarios / Limpieza", 35.92, 6.25, 1.68, 7.21, 10.79, "Incluye Peón, Encargados equipos/monitores, Boteros, Pesadores, Alimentadores, Escogedores, Desgüesadores, Rellenadores, Operarios y Limpieza", 2027),
    fdCat(6, "FD-APR", "Aprendices (1º-4º año) y Pinches (16-17 años)", 29.61, 5.15, 1.39, 5.94, 10.79, "Convenio 2027 (+3,0%) · Jornada 8h L-V", 2027),
    fdLabFromMonthly(7, "FD-ANA", "Analista (Of. Laboratorio)", 1128.73, 283.19, 2027),
    fdLabFromMonthly(8, "FD-AUX", "Auxiliares Laboratorios", 1078.16, 276.94, 2027),
    fdLabFromMonthly(9, "FD-ASP", "Aspirante Laboratorio (hasta 1 año)", 659.38, 453.85, 2027),
  )

  private fun fdLabFromMonthly(
    order: Int,
    code: String,
    name: String,
    monthlyBase: Double,
    monthlyPrima: Double,
    year: Int,
  ): SalaryCategoryEntity {
    val base = round2(monthlyBase / 30.0)
    val dom = round2(base * 52.0 / 299.0)
    val fest = round2(base * 14.0 / 299.0)
    val ppPagas = round2(base * 60.0 / 299.0)
    val pConv = round2(monthlyPrima * 12.0 / 299.0)
    return fdCat(order, code, name, base, dom, fest, ppPagas, pConv, "Laboratorio $year · Jornada 8h L-V", year)
  }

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
    year: Int = 2026,
  ): SalaryCategoryEntity = SalaryCategoryEntity(
    code = code,
    name = name,
    regime = "FIJO_DISCONTINUO",
    tableYear = year,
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
    seniorityType = "CONVENIO_4_3",
    seniorityPeriodYears = 4,
    seniorityValue = 5.0,
    maxSeniorityPeriods = 2,
    notes = notes,
    sortOrder = order,
  )

  private fun fijosIndefinidos2023(): List<SalaryCategoryEntity> = listOf(
    fiMonthly(1, "TS-DIR", "Técnicos Título Superior (Director / Subdirector / Jefe Lab. / Técnico)", 1456.26, 0.0, "Técnicos con Título Superior · 2023 · Prima convencional", 2023),
    fiMonthly(2, "TM-ING", "Técnicos Grado Medio (Ingeniero / Graduado Social / ATS)", 1266.36, 0.0, "Técnicos de Grado Medio · 2023 · Prima convencional", 2023),
    fiMonthly(3, "TN-MAE", "Maestros Cocedores / Contramaestres", 1050.61, 254.51, "Técnicos No Titulados · 2023 · P.P. Extradiarias Abril y Octubre", 2023, hasAprilOctoberExtras = true),
    fiMonthly(4, "TN-ANA", "Analista (Of. Laboratorio)", 988.41, 247.98, "Técnicos No Titulados · 2023", 2023),
    fiMonthly(5, "TN-AUX", "Auxiliares Laboratorios", 944.13, 242.51, "Técnicos No Titulados · 2023", 2023),
    fiMonthly(6, "TN-ASP", "Aspirante Laboratorio (hasta 1 año)", 577.40, 397.43, "Técnicos No Titulados · 2023", 2023),
    fiMonthly(7, "EM-JF1", "Jefe de Primera (Empleados)", 1147.30, 453.20, "Empleados · Mensual 2023", 2023),
    fiMonthly(8, "EM-JF2", "Jefe de Segunda (Empleados)", 1147.30, 389.17, "Empleados · Mensual 2023", 2023),
    fiMonthly(9, "EM-OF1", "Oficiales de Primera (Empleados)", 1000.43, 409.23, "Empleados · Mensual 2023", 2023),
    fiMonthly(10, "EM-OF2", "Oficiales de Segunda (Empleados)", 1000.43, 320.44, "Empleados · Mensual 2023", 2023),
    fiMonthly(11, "EM-AUX", "Auxiliares Administrativos", 944.13, 325.87, "Empleados · Mensual 2023", 2023),
    fiMonthly(12, "EM-A18", "Auxiliares hasta 18 años", 577.40, 397.43, "Empleados · Mensual 2023", 2023),
    fiMonthly(13, "SB-ENG", "Encargados Generales", 944.13, 325.87, "Subalternos · Mensual 2023 · Abril y Octubre", 2023, hasAprilOctoberExtras = true),
    fiMonthly(14, "SB-ENS", "Encargados de Secciones", 944.13, 311.39, "Subalternos · Mensual 2023 · Abril y Octubre", 2023, hasAprilOctoberExtras = true),
    fiMonthly(15, "SB-CAP", "Capataces de Peones", 944.13, 296.63, "Subalternos · Mensual 2023 · Abril y Octubre", 2023, hasAprilOctoberExtras = true),
    fiMonthly(16, "SB-VAR", "Basculeros / Pesadores / Almaceneros / Guardas / Conserjes / Ordenanzas / Porteros", 944.13, 270.28, "Subalternos · Mensual 2023 · Abril y Octubre", 2023, hasAprilOctoberExtras = true),
    fiMonthly(17, "SB-BOT", "Botones hasta 18 años", 577.40, 397.43, "Subalternos · Mensual 2023 · Abril y Octubre", 2023, hasAprilOctoberExtras = true),
    fiDaily(18, "OB-MAE", "Maestro (Obrero Fijo)", 35.04, 8.65, "Obreros Fijos Indefinidos · Salario diario 2023", 2023),
    fiDaily(19, "OB-OF1", "Oficiales de Primera (Obrero Fijo)", 32.95, 9.05, "Obreros Fijos Indefinidos · Salario diario 2023", 2023),
    fiDaily(20, "OB-OF2", "Oficiales de Segunda (Obrero Fijo)", 32.95, 8.61, "Incluye Oficial de balsa y/o depuración · 2023", 2023),
    fiDaily(21, "OB-AYU", "Ayudantes Especialistas (Obrero Fijo)", 32.40, 8.72, "Incluye Especialistas, Salmuerista, Etiquetadora y Carretillero · 2023", 2023),
    fiDaily(22, "OB-PEO", "Peones / Operarios / Limpieza (Obrero Fijo)", 31.45, 9.46, "Incluye Peones, Encargados equipos, Boteros, Escogedores y Limpieza · 2023", 2023),
    fiDaily(23, "OB-APR", "Aprendices (1º-4º año) y Pinches 16-17 (Fijo)", 25.93, 9.46, "Obreros Fijos Indefinidos · Salario diario 2023", 2023),
  )

  private fun fijosIndefinidos2024(): List<SalaryCategoryEntity> = listOf(
    fiMonthly(1, "TS-DIR", "Técnicos Título Superior (Director / Subdirector / Jefe Lab. / Técnico)", 1514.51, 0.0, "Técnicos con Título Superior · 2024 (+4%) · Prima convencional", 2024),
    fiMonthly(2, "TM-ING", "Técnicos Grado Medio (Ingeniero / Graduado Social / ATS)", 1317.01, 0.0, "Técnicos de Grado Medio · 2024 (+4%) · Prima convencional", 2024),
    fiMonthly(3, "TN-MAE", "Maestros Cocedores / Contramaestres", 1092.63, 264.69, "Técnicos No Titulados · 2024 · P.P. Extradiarias Abril y Octubre", 2024, hasAprilOctoberExtras = true),
    fiMonthly(4, "TN-ANA", "Analista (Of. Laboratorio)", 1027.95, 257.90, "Técnicos No Titulados · 2024", 2024),
    fiMonthly(5, "TN-AUX", "Auxiliares Laboratorios", 981.90, 252.21, "Técnicos No Titulados · 2024", 2024),
    fiMonthly(6, "TN-ASP", "Aspirante Laboratorio (hasta 1 año)", 600.50, 413.33, "Técnicos No Titulados · 2024", 2024),
    fiMonthly(7, "EM-JF1", "Jefe de Primera (Empleados)", 1193.19, 471.33, "Empleados · Mensual 2024", 2024),
    fiMonthly(8, "EM-JF2", "Jefe de Segunda (Empleados)", 1193.19, 404.74, "Empleados · Mensual 2024", 2024),
    fiMonthly(9, "EM-OF1", "Oficiales de Primera (Empleados)", 1040.45, 425.60, "Empleados · Mensual 2024", 2024),
    fiMonthly(10, "EM-OF2", "Oficiales de Segunda (Empleados)", 1040.45, 333.26, "Empleados · Mensual 2024", 2024),
    fiMonthly(11, "EM-AUX", "Auxiliares Administrativos", 981.90, 338.90, "Empleados · Mensual 2024", 2024),
    fiMonthly(12, "EM-A18", "Auxiliares hasta 18 años", 600.50, 413.33, "Empleados · Mensual 2024", 2024),
    fiMonthly(13, "SB-ENG", "Encargados Generales", 981.90, 338.90, "Subalternos · Mensual 2024 · Abril y Octubre", 2024, hasAprilOctoberExtras = true),
    fiMonthly(14, "SB-ENS", "Encargados de Secciones", 981.90, 323.85, "Subalternos · Mensual 2024 · Abril y Octubre", 2024, hasAprilOctoberExtras = true),
    fiMonthly(15, "SB-CAP", "Capataces de Peones", 981.90, 308.50, "Subalternos · Mensual 2024 · Abril y Octubre", 2024, hasAprilOctoberExtras = true),
    fiMonthly(16, "SB-VAR", "Basculeros / Pesadores / Almaceneros / Guardas / Conserjes / Ordenanzas / Porteros", 981.90, 281.09, "Subalternos · Mensual 2024 · Abril y Octubre", 2024, hasAprilOctoberExtras = true),
    fiMonthly(17, "SB-BOT", "Botones hasta 18 años", 600.50, 413.33, "Subalternos · Mensual 2024 · Abril y Octubre", 2024, hasAprilOctoberExtras = true),
    fiDaily(18, "OB-MAE", "Maestro (Obrero Fijo)", 36.44, 9.00, "Obreros Fijos Indefinidos · Salario diario 2024", 2024),
    fiDaily(19, "OB-OF1", "Oficiales de Primera (Obrero Fijo)", 34.27, 9.41, "Obreros Fijos Indefinidos · Salario diario 2024", 2024),
    fiDaily(20, "OB-OF2", "Oficiales de Segunda (Obrero Fijo)", 34.27, 8.95, "Incluye Oficial de balsa y/o depuración · 2024", 2024),
    fiDaily(21, "OB-AYU", "Ayudantes Especialistas (Obrero Fijo)", 33.70, 9.07, "Incluye Especialistas, Salmuerista, Etiquetadora y Carretillero · 2024", 2024),
    fiDaily(22, "OB-PEO", "Peones / Operarios / Limpieza (Obrero Fijo)", 32.71, 9.84, "Incluye Peones, Encargados equipos, Boteros, Escogedores y Limpieza · 2024", 2024),
    fiDaily(23, "OB-APR", "Aprendices (1º-4º año) y Pinches 16-17 (Fijo)", 26.97, 9.84, "Obreros Fijos Indefinidos · Salario diario 2024", 2024),
  )

  private fun fijosIndefinidos2025(): List<SalaryCategoryEntity> = listOf(
    fiMonthly(1, "TS-DIR", "Técnicos Título Superior (Director / Subdirector / Jefe Lab. / Técnico)", 1567.52, 0.0, "Técnicos con Título Superior · 2025 (+3,5%) · Prima convencional", 2025),
    fiMonthly(2, "TM-ING", "Técnicos Grado Medio (Ingeniero / Graduado Social / ATS)", 1363.11, 0.0, "Técnicos de Grado Medio · 2025 (+3,5%) · Prima convencional", 2025),
    fiMonthly(3, "TN-MAE", "Maestros Cocedores / Contramaestres", 1130.87, 273.95, "Técnicos No Titulados · 2025 · P.P. Extradiarias Abril y Octubre", 2025, hasAprilOctoberExtras = true),
    fiMonthly(4, "TN-ANA", "Analista (Of. Laboratorio)", 1063.93, 266.93, "Técnicos No Titulados · 2025", 2025),
    fiMonthly(5, "TN-AUX", "Auxiliares Laboratorios", 1016.27, 261.04, "Técnicos No Titulados · 2025", 2025),
    fiMonthly(6, "TN-ASP", "Aspirante Laboratorio (hasta 1 año)", 621.52, 427.80, "Técnicos No Titulados · 2025", 2025),
    fiMonthly(7, "EM-JF1", "Jefe de Primera (Empleados)", 1234.95, 487.83, "Empleados · Mensual 2025", 2025),
    fiMonthly(8, "EM-JF2", "Jefe de Segunda (Empleados)", 1234.95, 418.91, "Empleados · Mensual 2025", 2025),
    fiMonthly(9, "EM-OF1", "Oficiales de Primera (Empleados)", 1076.87, 440.50, "Empleados · Mensual 2025", 2025),
    fiMonthly(10, "EM-OF2", "Oficiales de Segunda (Empleados)", 1076.87, 344.92, "Empleados · Mensual 2025", 2025),
    fiMonthly(11, "EM-AUX", "Auxiliares Administrativos", 1016.27, 350.76, "Empleados · Mensual 2025", 2025),
    fiMonthly(12, "EM-A18", "Auxiliares hasta 18 años", 621.52, 427.80, "Empleados · Mensual 2025", 2025),
    fiMonthly(13, "SB-ENG", "Encargados Generales", 1016.27, 350.76, "Subalternos · Mensual 2025 · Abril y Octubre", 2025, hasAprilOctoberExtras = true),
    fiMonthly(14, "SB-ENS", "Encargados de Secciones", 1016.27, 335.18, "Subalternos · Mensual 2025 · Abril y Octubre", 2025, hasAprilOctoberExtras = true),
    fiMonthly(15, "SB-CAP", "Capataces de Peones", 1016.27, 319.30, "Subalternos · Mensual 2025 · Abril y Octubre", 2025, hasAprilOctoberExtras = true),
    fiMonthly(16, "SB-VAR", "Basculeros / Pesadores / Almaceneros / Guardas / Conserjes / Ordenanzas / Porteros", 1016.27, 290.93, "Subalternos · Mensual 2025 · Abril y Octubre", 2025, hasAprilOctoberExtras = true),
    fiMonthly(17, "SB-BOT", "Botones hasta 18 años", 621.52, 427.80, "Subalternos · Mensual 2025 · Abril y Octubre", 2025, hasAprilOctoberExtras = true),
    fiDaily(18, "OB-MAE", "Maestro (Obrero Fijo)", 37.72, 9.32, "Obreros Fijos Indefinidos · Salario diario 2025", 2025),
    fiDaily(19, "OB-OF1", "Oficiales de Primera (Obrero Fijo)", 35.47, 9.74, "Obreros Fijos Indefinidos · Salario diario 2025", 2025),
    fiDaily(20, "OB-OF2", "Oficiales de Segunda (Obrero Fijo)", 35.47, 9.26, "Incluye Oficial de balsa y/o depuración · 2025", 2025),
    fiDaily(21, "OB-AYU", "Ayudantes Especialistas (Obrero Fijo)", 34.88, 9.39, "Incluye Especialistas, Salmuerista, Etiquetadora y Carretillero · 2025", 2025),
    fiDaily(22, "OB-PEO", "Peones / Operarios / Limpieza (Obrero Fijo)", 33.85, 10.18, "Incluye Peones, Encargados equipos, Boteros, Escogedores y Limpieza · 2025", 2025),
    fiDaily(23, "OB-APR", "Aprendices (1º-4º año) y Pinches 16-17 (Fijo)", 27.91, 10.18, "Obreros Fijos Indefinidos · Salario diario 2025", 2025),
  )

  private fun fijosIndefinidos2026(): List<SalaryCategoryEntity> = listOf(
    fiMonthly(1, "TS-DIR", "Técnicos Título Superior (Director / Subdirector / Jefe Lab. / Técnico)", 1614.55, 0.0, "Técnicos con Título Superior · 2026 (+3%) · Prima convencional", 2026),
    fiMonthly(2, "TM-ING", "Técnicos Grado Medio (Ingeniero / Graduado Social / ATS)", 1404.00, 0.0, "Técnicos de Grado Medio · 2026 (+3%) · Prima convencional", 2026),
    fiMonthly(3, "TN-MAE", "Maestros Cocedores / Contramaestres", 1164.80, 282.17, "Técnicos No Titulados · 2026 · P.P. Extradiarias Abril y Octubre", 2026, hasAprilOctoberExtras = true),
    fiMonthly(4, "TN-ANA", "Analista (Of. Laboratorio)", 1095.85, 274.94, "Técnicos No Titulados · 2026", 2026),
    fiMonthly(5, "TN-AUX", "Auxiliares Laboratorios", 1046.76, 268.87, "Técnicos No Titulados · 2026", 2026),
    fiMonthly(6, "TN-ASP", "Aspirante Laboratorio (hasta 1 año)", 640.17, 440.63, "Técnicos No Titulados · 2026", 2026),
    fiMonthly(7, "EM-JF1", "Jefe de Primera (Empleados)", 1272.00, 502.46, "Empleados · Mensual 2026", 2026),
    fiMonthly(8, "EM-JF2", "Jefe de Segunda (Empleados)", 1272.00, 431.48, "Empleados · Mensual 2026", 2026),
    fiMonthly(9, "EM-OF1", "Oficiales de Primera (Empleados)", 1109.18, 453.66, "Empleados · Mensual 2026", 2026),
    fiMonthly(10, "EM-OF2", "Oficiales de Segunda (Empleados)", 1109.18, 355.27, "Empleados · Mensual 2026", 2026),
    fiMonthly(11, "EM-AUX", "Auxiliares Administrativos", 1046.76, 361.28, "Empleados · Mensual 2026", 2026),
    fiMonthly(12, "EM-A18", "Auxiliares hasta 18 años", 640.17, 440.63, "Empleados · Mensual 2026", 2026),
    fiMonthly(13, "SB-ENG", "Encargados Generales", 1046.76, 361.28, "Subalternos · Mensual 2026 · Abril y Octubre", 2026, hasAprilOctoberExtras = true),
    fiMonthly(14, "SB-ENS", "Encargados de Secciones", 1046.76, 345.24, "Subalternos · Mensual 2026 · Abril y Octubre", 2026, hasAprilOctoberExtras = true),
    fiMonthly(15, "SB-CAP", "Capataces de Peones", 1046.76, 328.88, "Subalternos · Mensual 2026 · Abril y Octubre", 2026, hasAprilOctoberExtras = true),
    fiMonthly(16, "SB-VAR", "Basculeros / Pesadores / Almaceneros / Guardas / Conserjes / Ordenanzas / Porteros", 1046.76, 299.66, "Subalternos · Mensual 2026 · Abril y Octubre", 2026, hasAprilOctoberExtras = true),
    fiMonthly(17, "SB-BOT", "Botones hasta 18 años", 640.17, 440.63, "Subalternos · Mensual 2026 · Abril y Octubre", 2026, hasAprilOctoberExtras = true),
    fiDaily(18, "OB-MAE", "Maestro (Obrero Fijo)", 38.85, 9.60, "Obreros Fijos Indefinidos · Salario diario 2026", 2026),
    fiDaily(19, "OB-OF1", "Oficiales de Primera (Obrero Fijo)", 36.53, 10.03, "Obreros Fijos Indefinidos · Salario diario 2026", 2026),
    fiDaily(20, "OB-OF2", "Oficiales de Segunda (Obrero Fijo)", 36.53, 9.54, "Incluye Oficial de balsa y/o depuración · 2026", 2026),
    fiDaily(21, "OB-AYU", "Ayudantes Especialistas (Obrero Fijo)", 35.93, 9.67, "Incluye Especialistas, Salmuerista, Etiquetadora y Carretillero · 2026", 2026),
    fiDaily(22, "OB-PEO", "Peones / Operarios / Limpieza (Obrero Fijo)", 34.87, 10.49, "Incluye Peones, Encargados equipos, Boteros, Escogedores y Limpieza · 2026", 2026),
    fiDaily(23, "OB-APR", "Aprendices (1º-4º año) y Pinches 16-17 (Fijo)", 28.75, 10.49, "Obreros Fijos Indefinidos · Salario diario 2026", 2026),
  )

  private fun fijosIndefinidos2027(): List<SalaryCategoryEntity> = listOf(
    fiMonthly(1, "TS-DIR", "Técnicos Título Superior (Director / Subdirector / Jefe Lab. / Técnico)", 1662.99, 0.0, "Técnicos con Título Superior · 2027 (+3%) · Prima convencional", 2027),
    fiMonthly(2, "TM-ING", "Técnicos Grado Medio (Ingeniero / Graduado Social / ATS)", 1446.12, 0.0, "Técnicos de Grado Medio · 2027 (+3%) · Prima convencional", 2027),
    fiMonthly(3, "TN-MAE", "Maestros Cocedores / Contramaestres", 1199.74, 290.64, "Técnicos No Titulados · 2027 · Abril y Octubre", 2027, hasAprilOctoberExtras = true),
    fiMonthly(4, "TN-ANA", "Analista (Of. Laboratorio)", 1128.73, 283.19, "Técnicos No Titulados · 2027", 2027),
    fiMonthly(5, "TN-AUX", "Auxiliares Laboratorios", 1078.16, 276.94, "Técnicos No Titulados · 2027", 2027),
    fiMonthly(6, "TN-ASP", "Aspirante Laboratorio (hasta 1 año)", 659.38, 453.85, "Técnicos No Titulados · 2027", 2027),
    fiMonthly(7, "EM-JF1", "Jefe de Primera (Empleados)", 1310.16, 517.53, "Empleados · Mensual 2027", 2027),
    fiMonthly(8, "EM-JF2", "Jefe de Segunda (Empleados)", 1310.16, 444.42, "Empleados · Mensual 2027", 2027),
    fiMonthly(9, "EM-OF1", "Oficiales de Primera (Empleados)", 1142.46, 467.33, "Empleados · Mensual 2027", 2027),
    fiMonthly(10, "EM-OF2", "Oficiales de Segunda (Empleados)", 1142.46, 365.93, "Empleados · Mensual 2027", 2027),
    fiMonthly(11, "EM-AUX", "Auxiliares Administrativos", 1078.16, 372.12, "Empleados · Mensual 2027", 2027),
    fiMonthly(12, "EM-A18", "Auxiliares hasta 18 años", 659.38, 453.85, "Empleados · Mensual 2027", 2027),
    fiMonthly(13, "SB-ENG", "Encargados Generales", 1078.16, 372.12, "Subalternos · Mensual 2027 · Abril y Octubre", 2027, hasAprilOctoberExtras = true),
    fiMonthly(14, "SB-ENS", "Encargados de Secciones", 1078.16, 355.60, "Subalternos · Mensual 2027 · Abril y Octubre", 2027, hasAprilOctoberExtras = true),
    fiMonthly(15, "SB-CAP", "Capataces de Peones", 1078.16, 338.75, "Subalternos · Mensual 2027 · Abril y Octubre", 2027, hasAprilOctoberExtras = true),
    fiMonthly(16, "SB-VAR", "Basculeros / Pesadores / Almaceneros / Guardas / Conserjes / Ordenanzas / Porteros", 1078.16, 308.65, "Subalternos · Mensual 2027 · Abril y Octubre", 2027, hasAprilOctoberExtras = true),
    fiMonthly(17, "SB-BOT", "Botones hasta 18 años", 659.38, 453.85, "Subalternos · Mensual 2027 · Abril y Octubre", 2027, hasAprilOctoberExtras = true),
    fiDaily(18, "OB-MAE", "Maestro (Obrero Fijo)", 40.02, 9.89, "Obreros Fijos Indefinidos · Salario diario 2027", 2027),
    fiDaily(19, "OB-OF1", "Oficiales de Primera (Obrero Fijo)", 37.63, 10.33, "Obreros Fijos Indefinidos · Salario diario 2027", 2027),
    fiDaily(20, "OB-OF2", "Oficiales de Segunda (Obrero Fijo)", 37.63, 9.83, "Incluye Oficial de balsa y/o depuración · 2027", 2027),
    fiDaily(21, "OB-AYU", "Ayudantes Especialistas (Obrero Fijo)", 37.01, 9.96, "Incluye Especialistas, Salmuerista, Etiquetadora y Carretillero · 2027", 2027),
    fiDaily(22, "OB-PEO", "Peones / Operarios / Limpieza (Obrero Fijo)", 35.92, 10.80, "Incluye Peones, Encargados equipos, Boteros, Escogedores y Limpieza · 2027", 2027),
    fiDaily(23, "OB-APR", "Aprendices (1º-4º año) y Pinches 16-17 (Fijo)", 29.61, 10.80, "Obreros Fijos Indefinidos · Salario diario 2027", 2027),
  )

  private fun fiMonthly(
    order: Int,
    code: String,
    name: String,
    base: Double,
    prima: Double,
    notes: String,
    year: Int = 2026,
    hasAprilOctoberExtras: Boolean = false,
  ) = SalaryCategoryEntity(
    code = code,
    name = name,
    regime = "FIJO_INDEFINIDO",
    tableYear = year,
    unitType = "MONTHLY",
    baseSalary = base,
    benefitsPct = 10.0,
    plusConvenio = prima,
    extraPaysCount = 2,
    extraPayIncludesSeniority = true,
    hasAprilOctoberExtras = hasAprilOctoberExtras,
    seniorityType = "CONVENIO_4_3",
    seniorityPeriodYears = 4,
    seniorityValue = 5.0,
    maxSeniorityPeriods = 2,
    notes = notes,
    sortOrder = order,
  )

  private fun fiDaily(
    order: Int,
    code: String,
    name: String,
    base: Double,
    prima: Double,
    notes: String,
    year: Int = 2026,
  ) = SalaryCategoryEntity(
    code = code,
    name = name,
    regime = "FIJO_INDEFINIDO",
    tableYear = year,
    unitType = "DAILY_NATURAL",
    baseSalary = base,
    benefitsPct = 10.0,
    plusConvenio = prima,
    extraPaysCount = 2,
    extraPayIncludesSeniority = true,
    seniorityType = "CONVENIO_4_3",
    seniorityPeriodYears = 4,
    seniorityValue = 5.0,
    maxSeniorityPeriods = 2,
    notes = notes,
    sortOrder = order,
  )

  private fun defaultGeneralBrackets(): List<SeniorityBracketEntity> = listOf(
    SeniorityBracketEntity(categoryId = 0L, minYears = 0, maxYears = 3, label = "0% Antigüedad (0-3 años)", isPercentage = true, amountOrPercent = 0.0),
    SeniorityBracketEntity(categoryId = 0L, minYears = 4, maxYears = 6, label = "5% Antigüedad (1 cuatrienio · 4-6 años)", isPercentage = true, amountOrPercent = 5.0),
    SeniorityBracketEntity(categoryId = 0L, minYears = 7, maxYears = null, label = "10% Antigüedad (1 cuatrienio + 1 trienio · máx.)", isPercentage = true, amountOrPercent = 10.0),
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
      description = "Horas extra realizadas en el periodo (Art. 34)",
    ),
    PayrollConceptEntity(
      code = "C03",
      name = "Plus Turno / Puesto",
      kind = "EARNING_SALARIAL",
      calcMode = "PER_UNIT",
      defaultAmount = 12.00,
      defaultUnits = 1.0,
      isOvertime = false,
      cotizaSS = true,
      tributaIRPF = true,
      activeByDefault = false,
      description = "Complemento de turno o puesto",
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
