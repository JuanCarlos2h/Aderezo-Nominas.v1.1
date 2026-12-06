package com.example

import com.example.data.local.PayrollConceptEntity
import com.example.data.local.SalaryCategoryEntity
import com.example.data.local.TableAttachmentParser
import com.example.domain.ConceptDraftAdjustment
import com.example.domain.PayrollCalculator
import com.example.domain.PayslipDraftInput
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
}
