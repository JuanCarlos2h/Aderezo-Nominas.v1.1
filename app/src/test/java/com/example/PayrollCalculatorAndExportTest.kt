package com.example

import com.example.data.local.PayrollConceptEntity
import com.example.data.local.SalaryCategoryEntity
import com.example.data.local.TableAttachmentParser
import com.example.domain.ConceptDraftAdjustment
import com.example.domain.ConvenioRules
import com.example.domain.MedicalLeaveType
import com.example.domain.PayrollCalculator
import com.example.domain.PayslipDraftInput
import com.example.domain.SeniorityRuleType
import com.example.domain.TableRegime
import com.example.export.PayrollExcelExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class PayrollCalculatorAndExportTest {

  @Test
  fun fijoDiscontinuo2026_maestro_matchesOfficialBopTableToExactCent() {
    val maestro = SalaryCategoryEntity(
      id = 1L,
      code = "FD-MAE",
      name = "Maestro",
      regime = "FIJO_DISCONTINUO",
      tableYear = 2026,
      unitType = "DAILY_LV",
      baseSalary = 38.85,
      sundaysAmount = 6.76,
      holidaysAmount = 1.82,
      extraPaysDailyAmount = 7.80,
      benefitsPct = 10.0,
      plusConvenio = 9.59,
      includeSaturdayFifth = true,
    )

    val d0 = PayrollCalculator.computeDailyBreakdown(maestro, 0.0)
    assertEquals(85.15, d0.salarioDiaTotal, 0.001)

    val d5 = PayrollCalculator.computeDailyBreakdown(maestro, 5.0)
    assertEquals(88.83, d5.salarioDiaTotal, 0.001)

    val d10 = PayrollCalculator.computeDailyBreakdown(maestro, 10.0)
    assertEquals(92.51, d10.salarioDiaTotal, 0.001)
  }

  @Test
  fun calculate_fijoIndefinidoMonthly_irpfOnlyAndExcelExport_succeeds() {
    val jefe1 = SalaryCategoryEntity(
      id = 7L,
      code = "EM-JF1",
      name = "Jefe de Primera (Empleados)",
      regime = "FIJO_INDEFINIDO",
      tableYear = 2027,
      unitType = "MONTHLY",
      baseSalary = 1310.16,
      benefitsPct = 10.0,
      plusConvenio = 517.53,
      extraPaysCount = 2,
    )

    val payslip = PayrollCalculator.calculate(
      draft = PayslipDraftInput(
        workerName = "María López",
        selectedYear = 2027,
        selectedRegime = TableRegime.FIJO_INDEFINIDO,
        selectedCategoryId = 7L,
        directSeniorityPct = 5.0,
        workedDays = 30,
        extraPaysProrated = true,
        irpfPct = 15.0,
      ),
      category = jefe1,
      brackets = emptyList(),
      concepts = emptyList(),
    )

    val ccLine = payslip.deductionLines.first { it.code == "SS-CC" }
    val desLine = payslip.deductionLines.first { it.code == "SS-DES" }
    val fpLine = payslip.deductionLines.first { it.code == "SS-FP" }
    val expectedCc = PayrollCalculator.round2(payslip.baseCotizacion * 0.0485)
    val expectedDes = PayrollCalculator.round2(payslip.baseCotizacion * 0.0155)
    val expectedFp = PayrollCalculator.round2(payslip.baseCotizacion * 0.0010)
    assertEquals(expectedCc, ccLine.deductionAmount, 0.001)
    assertEquals(expectedDes, desLine.deductionAmount, 0.001)
    assertEquals(expectedFp, fpLine.deductionAmount, 0.001)
    assertEquals(
      PayrollCalculator.round2(expectedCc + expectedDes + expectedFp + payslip.irpfAmount),
      payslip.totalDeducciones,
      0.01,
    )
    assertEquals(
      PayrollCalculator.round2(payslip.totalDevengado - payslip.totalDeducciones),
      payslip.liquidoAPercibir,
      0.01,
    )

    val out = ByteArrayOutputStream()
    PayrollExcelExporter.writeXlsx(payslip, out)
    val entries = mutableSetOf<String>()
    ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
      var entry = zip.nextEntry
      while (entry != null) {
        entries.add(entry.name)
        entry = zip.nextEntry
      }
    }
    assertTrue(entries.contains("xl/worksheets/sheet1.xml"))
  }

  @Test
  fun peonFijoIndefinidoNoviembre_ppExtras19860_yPrimaPorDiasLaborables() {
    val peon = SalaryCategoryEntity(
      id = 22L,
      code = "OB-PEO",
      name = "Peones / Operarios / Limpieza (Obrero Fijo)",
      regime = "FIJO_INDEFINIDO",
      tableYear = 2026,
      unitType = "DAILY_NATURAL",
      baseSalary = 34.87,
      benefitsPct = 10.0,
      plusConvenio = 10.49,
      extraPaysCount = 2,
      extraPayIncludesSeniority = true,
    )

    val payslip = PayrollCalculator.calculate(
      draft = PayslipDraftInput(
        workerName = "Juan Pérez",
        selectedYear = 2026,
        selectedRegime = TableRegime.FIJO_INDEFINIDO,
        selectedCategoryId = 22L,
        directSeniorityPct = 5.0,
        periodMonth = 11,
        periodYear = 2026,
        workedDays = 30,
        workingDays = 21,
        extraPaysProrated = true,
        irpfPct = 10.0,
      ),
      category = peon,
      brackets = emptyList(),
      concepts = emptyList(),
    )

    val ppExtraLine = payslip.earningLines.first { it.code == "005" }
    assertEquals(198.60, ppExtraLine.earningAmount, 0.001)

    val primaLine = payslip.earningLines.first { it.code == "004" }
    assertEquals(220.29, primaLine.earningAmount, 0.001)

    assertEquals(4, payslip.deductionLines.size)
    assertEquals("SS-CC", payslip.deductionLines[0].code)
    assertEquals("SS-DES", payslip.deductionLines[1].code)
    assertEquals("SS-FP", payslip.deductionLines[2].code)
    assertEquals("IRPF", payslip.deductionLines[3].code)

    // Verify all percentages apply to Total Bruto (totalDevengado), not Neto
    assertEquals(payslip.totalDevengado, payslip.baseCotizacion, 0.001)
    assertEquals(payslip.totalDevengado, payslip.baseIrpf, 0.001)
    assertEquals(PayrollCalculator.round2(payslip.totalDevengado * 0.0485), payslip.deductionLines[0].deductionAmount, 0.001)
    assertEquals(PayrollCalculator.round2(payslip.totalDevengado * 0.0155), payslip.deductionLines[1].deductionAmount, 0.001)
    assertEquals(PayrollCalculator.round2(payslip.totalDevengado * 0.0010), payslip.deductionLines[2].deductionAmount, 0.001)
    assertEquals(PayrollCalculator.round2(payslip.totalDevengado * 0.10), payslip.deductionLines[3].deductionAmount, 0.001)

    val noProrate = PayrollCalculator.calculate(
      draft = PayslipDraftInput(
        workerName = "Juan Pérez",
        selectedYear = 2026,
        selectedRegime = TableRegime.FIJO_INDEFINIDO,
        selectedCategoryId = 22L,
        directSeniorityPct = 5.0,
        periodMonth = 11,
        periodYear = 2026,
        workedDays = 30,
        workingDays = 21,
        extraPaysProrated = false,
        irpfPct = 10.0,
      ),
      category = peon,
      brackets = emptyList(),
      concepts = emptyList(),
    )
    assertEquals(noProrate.totalDevengado, noProrate.baseCotizacion, 0.001)
    assertEquals(noProrate.totalDevengado, noProrate.baseIrpf, 0.001)
    assertEquals(PayrollCalculator.round2(noProrate.totalDevengado * 0.0485), noProrate.deductionLines[0].deductionAmount, 0.001)
    assertEquals(PayrollCalculator.round2(noProrate.totalDevengado * 0.0155), noProrate.deductionLines[1].deductionAmount, 0.001)
    assertEquals(PayrollCalculator.round2(noProrate.totalDevengado * 0.0010), noProrate.deductionLines[2].deductionAmount, 0.001)
    assertEquals(PayrollCalculator.round2(noProrate.totalDevengado * 0.10), noProrate.deductionLines[3].deductionAmount, 0.001)
    assertEquals(PayrollCalculator.round2(noProrate.totalDevengado - noProrate.totalDeducciones), noProrate.liquidoAPercibir, 0.001)
  }

  @Test
  fun tableAttachmentParser_parsesCsvAndExcelXlsxForCustomTableAndYear() {
    val csv = """
      Codigo;Categoria;SalarioBase;Domingos;Festivos;PPPagasExtras;PlusConvenio;BeneficiosPct;Pagas
      CV-MAE;Maestro Verdeo;40,10;6,95;1,90;8,05;9,95;10;2
      CV-PEO;Peon Verdeo;36,00;6,25;1,70;7,25;10,80;10;2
    """.trimIndent()

    val csvResult = TableAttachmentParser.parseText(
      rawText = csv,
      targetYear = 2028,
      targetRegime = "Campaña Verdeo",
      defaultUnitType = "DAILY_LV",
    ).getOrThrow()

    assertEquals(2, csvResult.categories.size)
    val maestro = csvResult.categories[0]
    assertEquals(2028, maestro.tableYear)
    assertEquals("Campaña Verdeo", maestro.regime)
    assertEquals("DAILY_LV", maestro.unitType)
    assertEquals(40.10, maestro.baseSalary, 0.001)
    assertEquals(6.95, maestro.sundaysAmount, 0.001)
    assertEquals(9.95, maestro.plusConvenio, 0.001)

    val xlsxOut = ByteArrayOutputStream()
    TableAttachmentParser.writeTemplateXlsx(xlsxOut, "MONTHLY")
    val xlsxResult = TableAttachmentParser.parseStream(
      inputStream = ByteArrayInputStream(xlsxOut.toByteArray()),
      fileName = "tabla_2029.xlsx",
      targetYear = 2029,
      targetRegime = "Convenio Oficinas",
      defaultUnitType = "MONTHLY",
    ).getOrThrow()

    assertEquals(2, xlsxResult.categories.size)
    assertEquals("Oficial de Primera", xlsxResult.categories[0].name)
    assertEquals(1142.46, xlsxResult.categories[0].baseSalary, 0.001)
    assertEquals(467.33, xlsxResult.categories[0].plusConvenio, 0.001)
    assertEquals("Convenio Oficinas", xlsxResult.categories[0].regime)
    assertEquals(2029, xlsxResult.categories[0].tableYear)
  }

  @Test
  fun fijoIndefinido_adPersonan_countsTowardPpExtraDiariosAndMonthly() {
    val peon = SalaryCategoryEntity(
      id = 22L,
      code = "OB-PEO",
      name = "Peones / Operarios / Limpieza (Obrero Fijo)",
      regime = "FIJO_INDEFINIDO",
      tableYear = 2026,
      unitType = "DAILY_NATURAL",
      baseSalary = 34.87,
      benefitsPct = 10.0,
      plusConvenio = 10.49,
      extraPaysCount = 2,
      extraPayIncludesSeniority = true,
    )

    // 5.00 €/día AD Personan -> extraDailyBase = 34.87 + 1.74 + 3.66 + 5.00 = 45.27
    // ppExtraDia = round2(45.27 * 60 / 365) = 7.44 €/día -> 30 * 7.44 = 223.20 €
    val dailySlip = PayrollCalculator.calculate(
      draft = PayslipDraftInput(
        workerName = "Juan Pérez",
        selectedYear = 2026,
        selectedRegime = TableRegime.FIJO_INDEFINIDO,
        selectedCategoryId = 22L,
        directSeniorityPct = 5.0,
        periodMonth = 11,
        periodYear = 2026,
        workedDays = 30,
        workingDays = 21,
        extraPaysProrated = true,
        adPersonamAmount = 5.00,
        adPersonamIsDaily = true,
        irpfPct = 10.0,
      ),
      category = peon,
      brackets = emptyList(),
      concepts = emptyList(),
    )
    assertEquals(150.00, dailySlip.earningLines.first { it.code == "006" }.earningAmount, 0.001)
    assertEquals(223.20, dailySlip.earningLines.first { it.code == "005" }.earningAmount, 0.001)

    // Same 150.00 € entered as monthly fixed AD Personan -> (40.27*60 + 150*2) / 365 = 7.44 €/día
    val monthlyEntryDailySlip = PayrollCalculator.calculate(
      draft = PayslipDraftInput(
        workerName = "Juan Pérez",
        selectedYear = 2026,
        selectedRegime = TableRegime.FIJO_INDEFINIDO,
        selectedCategoryId = 22L,
        directSeniorityPct = 5.0,
        periodMonth = 11,
        periodYear = 2026,
        workedDays = 30,
        workingDays = 21,
        extraPaysProrated = true,
        adPersonamAmount = 150.00,
        adPersonamIsDaily = false,
        irpfPct = 10.0,
      ),
      category = peon,
      brackets = emptyList(),
      concepts = emptyList(),
    )
    assertEquals(150.00, monthlyEntryDailySlip.earningLines.first { it.code == "006" }.earningAmount, 0.001)
    assertEquals(223.20, monthlyEntryDailySlip.earningLines.first { it.code == "005" }.earningAmount, 0.001)

    // Custom concept named "AD Personan" in Conceptos also increases P.P. Extra diarios
    val customConcept = PayrollConceptEntity(
      id = 99L,
      code = "C99",
      name = "AD Personan",
      kind = "EARNING_SALARIAL",
      calcMode = "PER_UNIT",
      defaultAmount = 5.00,
      defaultUnits = 30.0,
    )
    val viaConceptSlip = PayrollCalculator.calculate(
      draft = PayslipDraftInput(
        workerName = "Juan Pérez",
        selectedYear = 2026,
        selectedRegime = TableRegime.FIJO_INDEFINIDO,
        selectedCategoryId = 22L,
        directSeniorityPct = 5.0,
        periodMonth = 11,
        periodYear = 2026,
        workedDays = 30,
        workingDays = 21,
        extraPaysProrated = true,
        irpfPct = 10.0,
        conceptAdjustments = mapOf(99L to ConceptDraftAdjustment(99L, enabled = true, units = 30.0)),
      ),
      category = peon,
      brackets = emptyList(),
      concepts = listOf(customConcept),
    )
    assertEquals(150.00, viaConceptSlip.earningLines.first { it.code == "C99" }.earningAmount, 0.001)
    assertEquals(223.20, viaConceptSlip.earningLines.first { it.code == "005" }.earningAmount, 0.001)

    // Monthly Fijo Indefinido with AD Personan
    val jefe1 = SalaryCategoryEntity(
      id = 7L,
      code = "EM-JF1",
      name = "Jefe de Primera (Empleados)",
      regime = "FIJO_INDEFINIDO",
      tableYear = 2027,
      unitType = "MONTHLY",
      baseSalary = 1310.16,
      benefitsPct = 10.0,
      plusConvenio = 517.53,
      extraPaysCount = 2,
    )
    val baseMonthly = PayrollCalculator.calculate(
      draft = PayslipDraftInput(
        selectedYear = 2027,
        selectedRegime = TableRegime.FIJO_INDEFINIDO,
        selectedCategoryId = 7L,
        directSeniorityPct = 5.0,
        workedDays = 30,
        extraPaysProrated = true,
      ),
      category = jefe1,
      brackets = emptyList(),
      concepts = emptyList(),
    )
    val withAdMonthly = PayrollCalculator.calculate(
      draft = PayslipDraftInput(
        selectedYear = 2027,
        selectedRegime = TableRegime.FIJO_INDEFINIDO,
        selectedCategoryId = 7L,
        directSeniorityPct = 5.0,
        workedDays = 30,
        extraPaysProrated = true,
        adPersonamAmount = 150.00,
      ),
      category = jefe1,
      brackets = emptyList(),
      concepts = emptyList(),
    )
    val ppBase = baseMonthly.earningLines.first { it.code == "005" }.earningAmount
    val ppWithAd = withAdMonthly.earningLines.first { it.code == "005" }.earningAmount
    assertEquals(25.00, PayrollCalculator.round2(ppWithAd - ppBase), 0.01)
  }

  @Test
  fun subalternosContramaestreEncargadosCapataces_addPpExtradiariasAbrilOctubre() {
    val subalternoCapataz = SalaryCategoryEntity(
      id = 15L,
      code = "SB-CAP",
      name = "Capataces de Peones",
      regime = "FIJO_INDEFINIDO",
      tableYear = 2026,
      unitType = "MONTHLY",
      baseSalary = 1046.76,
      benefitsPct = 10.0,
      plusConvenio = 328.88,
      extraPaysCount = 2,
      extraPayIncludesSeniority = true,
      hasAprilOctoberExtras = true,
    )
    val contramaestre = SalaryCategoryEntity(
      id = 3L,
      code = "TN-MAE",
      name = "Maestros Cocedores / Contramaestres",
      regime = "FIJO_INDEFINIDO",
      tableYear = 2026,
      unitType = "MONTHLY",
      baseSalary = 1164.80,
      benefitsPct = 10.0,
      plusConvenio = 282.17,
      extraPaysCount = 2,
      extraPayIncludesSeniority = true,
      hasAprilOctoberExtras = true,
    )
    val empleadoRegular = SalaryCategoryEntity(
      id = 7L,
      code = "EM-JF1",
      name = "Jefe de Primera (Empleados)",
      regime = "FIJO_INDEFINIDO",
      tableYear = 2026,
      unitType = "MONTHLY",
      baseSalary = 1272.00,
      benefitsPct = 10.0,
      plusConvenio = 502.46,
      extraPaysCount = 2,
      extraPayIncludesSeniority = true,
      hasAprilOctoberExtras = false,
    )

    val capatazSlip = PayrollCalculator.calculate(
      draft = PayslipDraftInput(
        selectedYear = 2026,
        selectedRegime = TableRegime.FIJO_INDEFINIDO,
        selectedCategoryId = 15L,
        directSeniorityPct = 5.0,
        workedDays = 30,
        extraPaysProrated = true,
      ),
      category = subalternoCapataz,
      brackets = emptyList(),
      concepts = emptyList(),
    )
    val ppExtrasCap = capatazSlip.earningLines.first { it.code == "005" }.earningAmount
    val ppAbrilOctCap = capatazSlip.earningLines.first { it.code == "007" }.earningAmount
    assertEquals(ppExtrasCap, ppAbrilOctCap, 0.001)

    val maestroSlip = PayrollCalculator.calculate(
      draft = PayslipDraftInput(
        selectedYear = 2026,
        selectedRegime = TableRegime.FIJO_INDEFINIDO,
        selectedCategoryId = 3L,
        directSeniorityPct = 0.0,
        workedDays = 30,
        extraPaysProrated = true,
      ),
      category = contramaestre,
      brackets = emptyList(),
      concepts = emptyList(),
    )
    assertEquals(
      maestroSlip.earningLines.first { it.code == "005" }.earningAmount,
      maestroSlip.earningLines.first { it.code == "007" }.earningAmount,
      0.001,
    )

    val regularSlip = PayrollCalculator.calculate(
      draft = PayslipDraftInput(
        selectedYear = 2026,
        selectedRegime = TableRegime.FIJO_INDEFINIDO,
        selectedCategoryId = 7L,
        directSeniorityPct = 5.0,
        workedDays = 30,
        extraPaysProrated = true,
      ),
      category = empleadoRegular,
      brackets = emptyList(),
      concepts = emptyList(),
    )
    assertTrue(regularSlip.earningLines.none { it.code == "007" })
  }

  @Test
  fun contratoAndLaboratorioFijoDiscontinuo_calculateIdenticalToFijoDiscontinuo() {
    val fdAnalista = SalaryCategoryEntity(
      id = 107L,
      code = "FD-ANA",
      name = "Analista (Of. Laboratorio)",
      regime = "FIJO_DISCONTINUO",
      tableYear = 2026,
      unitType = "DAILY_LV",
      baseSalary = 36.53,
      sundaysAmount = 6.35,
      holidaysAmount = 1.71,
      extraPaysDailyAmount = 7.33,
      benefitsPct = 10.0,
      plusConvenio = 11.03,
      includeSaturdayFifth = true,
    )
    val contratoAnalista = fdAnalista.copy(
      id = 207L,
      code = "CT-ANA",
      regime = "CONTRATO",
    )

    val fdSlip = PayrollCalculator.calculate(
      draft = PayslipDraftInput(
        selectedYear = 2026,
        selectedRegime = TableRegime.FIJO_DISCONTINUO,
        selectedRegimeCode = TableRegime.FIJO_DISCONTINUO.code,
        selectedCategoryId = 107L,
        directSeniorityPct = 5.0,
        workedDays = 21,
        irpfPct = 12.0,
      ),
      category = fdAnalista,
      brackets = emptyList(),
      concepts = emptyList(),
    )
    val ctSlip = PayrollCalculator.calculate(
      draft = PayslipDraftInput(
        selectedYear = 2026,
        selectedRegime = TableRegime.CONTRATO,
        selectedRegimeCode = TableRegime.CONTRATO.code,
        selectedCategoryId = 207L,
        directSeniorityPct = 5.0,
        workedDays = 21,
        irpfPct = 12.0,
      ),
      category = contratoAnalista,
      brackets = emptyList(),
      concepts = emptyList(),
    )

    assertEquals(fdSlip.totalDevengado, ctSlip.totalDevengado, 0.001)
    assertEquals(fdSlip.totalDeducciones, ctSlip.totalDeducciones, 0.001)
    assertEquals(fdSlip.liquidoAPercibir, ctSlip.liquidoAPercibir, 0.001)
    assertEquals("DAILY_LV", contratoAnalista.unitType)
  }

  @Test
  fun convenioArt39Seniority_cuatrienioMasTrienio_cappedAt10Percent() {
    val peon = SalaryCategoryEntity(
      id = 5L,
      code = "FD-PEO",
      name = "Peones / Escogedores / Operarios / Limpieza",
      regime = "FIJO_DISCONTINUO",
      tableYear = 2027,
      unitType = "DAILY_LV",
      baseSalary = 35.92,
      sundaysAmount = 6.25,
      holidaysAmount = 1.68,
      extraPaysDailyAmount = 7.21,
      benefitsPct = 10.0,
      plusConvenio = 10.79,
      includeSaturdayFifth = true,
      seniorityType = SeniorityRuleType.CONVENIO_4_3.code,
    )

    assertEquals(0.0, PayrollCalculator.resolveSeniorityPercentage(peon, emptyList(), 3, null).percentageApplied, 0.001)
    assertEquals(5.0, PayrollCalculator.resolveSeniorityPercentage(peon, emptyList(), 4, null).percentageApplied, 0.001)
    assertEquals(5.0, PayrollCalculator.resolveSeniorityPercentage(peon, emptyList(), 6, null).percentageApplied, 0.001)
    assertEquals(10.0, PayrollCalculator.resolveSeniorityPercentage(peon, emptyList(), 7, null).percentageApplied, 0.001)
    assertEquals(10.0, PayrollCalculator.resolveSeniorityPercentage(peon, emptyList(), 15, null).percentageApplied, 0.001)

    // Verify 2027 FD Peón totals against official Convenio page 65 (81.06 / 84.45 / 87.86)
    assertEquals(81.06, PayrollCalculator.computeDailyBreakdown(peon, 0.0).salarioDiaTotal, 0.001)
    assertEquals(84.45, PayrollCalculator.computeDailyBreakdown(peon, 5.0).salarioDiaTotal, 0.001)
    assertEquals(87.86, PayrollCalculator.computeDailyBreakdown(peon, 10.0).salarioDiaTotal, 0.001)
    assertEquals(1.79, ConvenioRules.accruedVacationDaysLv(21), 0.001)
  }

  @Test
  fun convenioPlusesDietasAndPremioAnual_computeAndRespectIrpfRules() {
    val jefe1 = SalaryCategoryEntity(
      id = 7L,
      code = "EM-JF1",
      name = "Jefe de Primera (Empleados)",
      regime = "FIJO_INDEFINIDO",
      tableYear = 2025,
      unitType = "MONTHLY",
      baseSalary = 1234.95,
      benefitsPct = 10.0,
      plusConvenio = 487.83,
      extraPaysCount = 2,
      extraPayIncludesSeniority = true,
      hasAprilOctoberExtras = false,
      seniorityType = SeniorityRuleType.CONVENIO_4_3.code,
    )

    assertEquals(1808, ConvenioRules.annualWorkHours(2023))
    assertEquals(1792, ConvenioRules.annualWorkHours(2025))
    assertEquals(25.24, ConvenioRules.halfDietRate(2023), 0.001)
    assertEquals(49.45, ConvenioRules.fullDietRate(2027), 0.001)
    assertEquals(82.03, ConvenioRules.annualFixedPrize(2025, "EM-JF1"), 0.001)

    val seniority = PayrollCalculator.resolveSeniorityPercentage(jefe1, emptyList(), 7, null)
    val hourly = PayrollCalculator.computeHourlyPlusRates(jefe1, seniority, 2025)
    // Hourly base+antigüedad(10%): ((1234.95 + 123.50) * 14) / 1792 = 10.61289 -> 25% = 2.65 €/h; +10% benef -> 10% = 1.17 €/h
    assertEquals(2.65, hourly.nightHourBonus, 0.01)
    assertEquals(1.17, hourly.toxicityHourBonus, 0.01)

    val payslip = PayrollCalculator.calculate(
      draft = PayslipDraftInput(
        workerName = "Carlos Ruiz",
        selectedYear = 2025,
        selectedRegime = TableRegime.FIJO_INDEFINIDO,
        selectedCategoryId = 7L,
        directSeniorityPct = null,
        manualSeniorityYears = 7,
        periodMonth = 7,
        periodYear = 2025,
        workedDays = 30,
        extraPaysProrated = true,
        nightHours = 10.0,
        toxicityHours = 5.0,
        halfDietsDays = 2,
        fullDietsDays = 1,
        includeAnnualFixedPrize = true,
        overrideAprilOctoberExtras = true,
        irpfPct = 15.0,
      ),
      category = jefe1,
      brackets = emptyList(),
      concepts = emptyList(),
    )

    val nightLine = payslip.earningLines.first { it.code == "C-NOC" }
    val toxLine = payslip.earningLines.first { it.code == "C-TOX" }
    val halfDietLine = payslip.earningLines.first { it.code == "C-MD" }
    val fullDietLine = payslip.earningLines.first { it.code == "C-DC" }
    val prizeLine = payslip.earningLines.first { it.code == "C-PRM" }
    val aprilOctLine = payslip.earningLines.first { it.code == "007" }

    assertEquals(PayrollCalculator.round2(hourly.nightHourBonus * 10.0), nightLine.earningAmount, 0.001)
    assertEquals(PayrollCalculator.round2(hourly.toxicityHourBonus * 5.0), toxLine.earningAmount, 0.001)
    assertEquals(PayrollCalculator.round2(27.17 * 2), halfDietLine.earningAmount, 0.001)
    assertEquals(46.61, fullDietLine.earningAmount, 0.001)
    assertEquals(82.03, prizeLine.earningAmount, 0.001)
    assertEquals(payslip.earningLines.first { it.code == "005" }.earningAmount, aprilOctLine.earningAmount, 0.001)

    // Dietas are non-salarial and IRPF-exempt
    val expectedNonSalarial = PayrollCalculator.round2(halfDietLine.earningAmount + fullDietLine.earningAmount)
    assertEquals(expectedNonSalarial, payslip.totalNonSalarial, 0.001)
    assertEquals(PayrollCalculator.round2(payslip.totalDevengado - expectedNonSalarial), payslip.baseIrpf, 0.01)
    assertEquals(PayrollCalculator.round2(payslip.baseIrpf * 0.15), payslip.irpfAmount, 0.001)
  }

  @Test
  fun medicalLeave_commonIllness_appliesStatutoryTranchesAndContinuationPriorDays() {
    val jefe1 = SalaryCategoryEntity(
      id = 7L,
      code = "EM-JF1",
      name = "Jefe de Primera (Empleados)",
      regime = "FIJO_INDEFINIDO",
      tableYear = 2026,
      unitType = "MONTHLY",
      baseSalary = 1272.00,
      benefitsPct = 10.0,
      plusConvenio = 502.46,
      extraPaysCount = 2,
      extraPayIncludesSeniority = true,
    )

    // Days 1..25 of illness (with 5 active worked days) & manual B.R. 60.00 €/día
    val firstMonth = PayrollCalculator.calculate(
      draft = PayslipDraftInput(
        workerName = "Ana Gómez",
        selectedYear = 2026,
        selectedRegime = TableRegime.FIJO_INDEFINIDO,
        selectedCategoryId = 7L,
        directSeniorityPct = 0.0,
        periodMonth = 10,
        periodYear = 2026,
        workedDays = 5,
        extraPaysProrated = true,
        irpfPct = 10.0,
        medicalLeaveType = MedicalLeaveType.COMMON_ILLNESS,
        medicalLeaveDaysInMonth = 25,
        medicalLeavePriorDays = 0,
        dailyRegulatoryBaseOverride = 60.00,
      ),
      category = jefe1,
      brackets = emptyList(),
      concepts = emptyList(),
    )

    val summary = firstMonth.medicalLeaveSummary!!
    assertEquals(MedicalLeaveType.COMMON_ILLNESS, summary.type)
    assertEquals(3, summary.daysUnpaid)
    assertEquals(12, summary.days60Empresa)
    assertEquals(5, summary.days60Inss)
    assertEquals(5, summary.days75Inss)
    assertEquals(432.00, firstMonth.earningLines.first { it.code == "IT-E60" }.earningAmount, 0.001)
    assertEquals(180.00, firstMonth.earningLines.first { it.code == "IT-M60" }.earningAmount, 0.001)
    assertEquals(225.00, firstMonth.earningLines.first { it.code == "IT-M75" }.earningAmount, 0.001)
    assertEquals(837.00, summary.totalSubsidyAmount, 0.001)
    assertEquals(1500.00, summary.itCotizacionBase, 0.001)
    assertEquals(firstMonth.totalDevengado, firstMonth.baseIrpf, 0.001)
    assertTrue(firstMonth.baseCotizacion > firstMonth.totalDevengado)

    // Continuation month: 0 worked days, 15 prior days, 10 leave days in month -> days 16..25
    val continuation = PayrollCalculator.calculate(
      draft = PayslipDraftInput(
        workerName = "Ana Gómez",
        selectedYear = 2026,
        selectedRegime = TableRegime.FIJO_INDEFINIDO,
        selectedCategoryId = 7L,
        directSeniorityPct = 0.0,
        periodMonth = 11,
        periodYear = 2026,
        workedDays = 0,
        extraPaysProrated = true,
        irpfPct = 10.0,
        medicalLeaveType = MedicalLeaveType.COMMON_ILLNESS,
        medicalLeaveDaysInMonth = 10,
        medicalLeavePriorDays = 15,
        dailyRegulatoryBaseOverride = 60.00,
      ),
      category = jefe1,
      brackets = emptyList(),
      concepts = emptyList(),
    )

    assertEquals(0, continuation.workedDays)
    assertTrue(continuation.earningLines.none { it.code == "001" })
    assertEquals(2, continuation.earningLines.size)
    assertEquals(180.00, continuation.earningLines.first { it.code == "IT-M60" }.earningAmount, 0.001)
    assertEquals(225.00, continuation.earningLines.first { it.code == "IT-M75" }.earningAmount, 0.001)
    assertEquals(405.00, continuation.totalDevengado, 0.001)
    assertEquals(600.00, continuation.baseCotizacion, 0.001)
    assertEquals(405.00, continuation.baseIrpf, 0.001)

    val out = ByteArrayOutputStream()
    PayrollExcelExporter.writeXlsx(continuation, out)
    assertTrue(out.size() > 0)
  }

  @Test
  fun workAccident_applies75PctFromDay1_includesPreviousYearOvertime_andFullCotizacion() {
    val peon = SalaryCategoryEntity(
      id = 22L,
      code = "OB-PEO",
      name = "Peones / Operarios / Limpieza (Obrero Fijo)",
      regime = "FIJO_INDEFINIDO",
      tableYear = 2026,
      unitType = "DAILY_NATURAL",
      baseSalary = 34.87,
      benefitsPct = 10.0,
      plusConvenio = 10.49,
      extraPaysCount = 2,
      extraPayIncludesSeniority = true,
    )

    val baseDraft = PayslipDraftInput(
      workerName = "Luis Torres",
      selectedYear = 2026,
      selectedRegime = TableRegime.FIJO_INDEFINIDO,
      selectedCategoryId = 22L,
      directSeniorityPct = 5.0,
      periodMonth = 11,
      periodYear = 2026,
      workedDays = 0,
      workingDays = 0,
      extraPaysProrated = true,
      irpfPct = 10.0,
      medicalLeaveType = MedicalLeaveType.WORK_ACCIDENT,
      medicalLeaveDaysInMonth = 30,
      previousYearOvertimeAmount = 0.0,
    )
    val seniority = PayrollCalculator.resolveSeniorityPercentage(peon, emptyList(), 0, 5.0)
    val brWithoutOt = PayrollCalculator.computeEstimatedDailyRegulatoryBase(baseDraft, peon, seniority, emptyList())
    val draftWithOt = baseDraft.copy(previousYearOvertimeAmount = 730.00)
    val brWithOt = PayrollCalculator.computeEstimatedDailyRegulatoryBase(draftWithOt, peon, seniority, emptyList())
    assertEquals(PayrollCalculator.round2(brWithoutOt + 2.00), brWithOt, 0.001)

    val slip = PayrollCalculator.calculate(draftWithOt, peon, emptyList(), emptyList())
    assertEquals(0, slip.workedDays)
    // Art. 37 Convenio: Prima Convenio is only paid for real worked days
    assertTrue(slip.earningLines.none { it.code == "004" })
    val atLine = slip.earningLines.first { it.code == "AT-75" }
    assertEquals(PayrollCalculator.round2(brWithOt * 0.75 * 30), atLine.earningAmount, 0.001)
    assertEquals(PayrollCalculator.round2(brWithOt * 30), slip.baseCotizacion, 0.001)
    assertEquals(atLine.earningAmount, slip.baseIrpf, 0.001)
  }

  @Test
  fun fijoDiscontinuo_dailyLv_estimatesNaturalDailyRegulatoryBase_andOptionalCompanyComplement() {
    val maestro = SalaryCategoryEntity(
      id = 1L,
      code = "FD-MAE",
      name = "Maestro",
      regime = "FIJO_DISCONTINUO",
      tableYear = 2026,
      unitType = "DAILY_LV",
      baseSalary = 38.85,
      sundaysAmount = 6.76,
      holidaysAmount = 1.82,
      extraPaysDailyAmount = 7.80,
      benefitsPct = 10.0,
      plusConvenio = 9.59,
      includeSaturdayFifth = true,
    )

    val draftNoComplement = PayslipDraftInput(
      selectedYear = 2026,
      selectedRegime = TableRegime.FIJO_DISCONTINUO,
      selectedCategoryId = 1L,
      directSeniorityPct = 0.0,
      workedDays = 14,
      medicalLeaveType = MedicalLeaveType.COMMON_ILLNESS,
      medicalLeaveDaysInMonth = 10,
      medicalLeavePriorDays = 0,
      medicalLeaveComplementTargetPct = 0.0,
    )
    val seniority = PayrollCalculator.resolveSeniorityPercentage(maestro, emptyList(), 0, 0.0)
    val estimatedBr = PayrollCalculator.computeEstimatedDailyRegulatoryBase(draftNoComplement, maestro, seniority, emptyList())
    assertEquals(60.82, estimatedBr, 0.001) // 85.15 * 5 / 7 = 60.82

    val slipNoComp = PayrollCalculator.calculate(draftNoComplement, maestro, emptyList(), emptyList())
    assertTrue(slipNoComp.earningLines.none { it.code == "IT-CMP" })
    assertEquals(0.0, slipNoComp.medicalLeaveSummary!!.complementAmount, 0.001)

    val slipWithComp = PayrollCalculator.calculate(
      draft = draftNoComplement.copy(medicalLeaveComplementTargetPct = 100.0),
      category = maestro,
      brackets = emptyList(),
      concepts = emptyList(),
    )
    val compLine = slipWithComp.earningLines.first { it.code == "IT-CMP" }
    // 3 unpaid days (3 * 100%) + 7 days at 60% (7 * 40%) = 580% of 60.82 = 352.76
    assertEquals(PayrollCalculator.round2(60.82 * 5.80), compLine.earningAmount, 0.01)
    assertEquals(
      PayrollCalculator.round2(60.82 * 10.0),
      PayrollCalculator.round2(slipWithComp.medicalLeaveSummary!!.totalSubsidyAmount + compLine.earningAmount),
      0.02,
    )
  }
}
