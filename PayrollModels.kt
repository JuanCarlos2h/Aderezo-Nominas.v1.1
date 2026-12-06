package com.example.domain

import com.example.data.local.PayrollConceptEntity
import com.example.data.local.SalaryCategoryEntity
import com.example.data.local.SeniorityBracketEntity
import java.util.Calendar
import kotlin.math.roundToInt

enum class TableRegime(val code: String, val label: String, val shortLabel: String) {
  FIJO_DISCONTINUO("FIJO_DISCONTINUO", "Contrato / Fijo-Discontinuo", "F. Discontinuo"),
  FIJO_INDEFINIDO("FIJO_INDEFINIDO", "Fijo Indefinido", "Fijo Indefinido"),
  ;

  companion object {
    fun fromCode(code: String): TableRegime =
      entries.firstOrNull { it.code == code } ?: FIJO_DISCONTINUO
  }
}

object RegimeCatalog {
  fun displayLabel(code: String): String = when (code) {
    TableRegime.FIJO_DISCONTINUO.code -> TableRegime.FIJO_DISCONTINUO.label
    TableRegime.FIJO_INDEFINIDO.code -> TableRegime.FIJO_INDEFINIDO.label
    else -> code
  }

  fun shortLabel(code: String): String = when (code) {
    TableRegime.FIJO_DISCONTINUO.code -> TableRegime.FIJO_DISCONTINUO.shortLabel
    TableRegime.FIJO_INDEFINIDO.code -> TableRegime.FIJO_INDEFINIDO.shortLabel
    else -> code
  }

  fun defaultUnitType(code: String): String = when (code) {
    TableRegime.FIJO_DISCONTINUO.code -> "DAILY_LV"
    else -> "MONTHLY"
  }
}

enum class SeniorityRuleType(val code: String, val label: String) {
  PERCENT_PER_PERIOD("PERCENT_PER_PERIOD", "% por periodo (trienio/quinquenio)"),
  FIXED_PER_PERIOD("FIXED_PER_PERIOD", "Importe fijo € por periodo"),
  CUSTOM_BRACKETS("CUSTOM_BRACKETS", "Tabla de tramos por años"),
  ;

  companion object {
    fun fromCode(code: String): SeniorityRuleType =
      entries.firstOrNull { it.code == code } ?: PERCENT_PER_PERIOD
  }
}

enum class ConceptKind(val code: String, val label: String) {
  EARNING_SALARIAL("EARNING_SALARIAL", "Devengo salarial"),
  EARNING_NON_SALARIAL("EARNING_NON_SALARIAL", "Devengo extrasalarial"),
  DEDUCTION_FIXED("DEDUCTION_FIXED", "Deducción fija (€)"),
  DEDUCTION_PERCENT("DEDUCTION_PERCENT", "Deducción (%)"),
  ;

  companion object {
    fun fromCode(code: String): ConceptKind =
      entries.firstOrNull { it.code == code } ?: EARNING_SALARIAL
  }
}

enum class ConceptCalcMode(val code: String, val label: String) {
  FIXED("FIXED", "Importe mensual fijo"),
  PERCENT_OF_BASE("PERCENT_OF_BASE", "% sobre salario base"),
  PER_UNIT("PER_UNIT", "Por unidades (€/ud × uds)"),
  ;

  companion object {
    fun fromCode(code: String): ConceptCalcMode =
      entries.firstOrNull { it.code == code } ?: FIXED
  }
}

data class DailyBreakdown(
  val salarioBase: Double,
  val domingos: Double,
  val festivos: Double,
  val ppPagasExtras: Double,
  val pBeneficios: Double,
  val pConvenio: Double,
  val antiguedad: Double,
  val salario299: Double,
  val unQuintoSabado: Double,
  val salarioDiaTotal: Double,
)

data class ConceptDraftAdjustment(
  val conceptId: Long,
  val enabled: Boolean,
  val units: Double,
  val overrideAmount: Double? = null,
)

data class AdHocConceptDraft(
  val localId: Long,
  val name: String,
  val isDeduction: Boolean,
  val amount: Double,
  val tributaIRPF: Boolean = !isDeduction,
  val cotizaSS: Boolean = !isDeduction,
)

data class PayslipDraftInput(
  val workerName: String = "",
  val selectedYear: Int = 2026,
  val selectedRegime: TableRegime = TableRegime.FIJO_DISCONTINUO,
  val selectedRegimeCode: String = selectedRegime.code,
  val selectedCategoryId: Long? = null,
  val directSeniorityPct: Double? = 0.0,
  val useHireDateForSeniority: Boolean = false,
  val hireDay: Int = 1,
  val hireMonth: Int = 1,
  val hireYear: Int = 2021,
  val manualSeniorityYears: Int = 0,
  val periodMonth: Int = Calendar.getInstance().get(Calendar.MONTH) + 1,
  val periodYear: Int = 2026,
  val workedDays: Int = 21,
  val workingDays: Int = 25,
  val extraPaysProrated: Boolean = true,
  val irpfPct: Double = 12.0,
  val contingenciasComunesPct: Double = 4.85,
  val desempleoPct: Double = 1.55,
  val formacionPct: Double = 0.10,
  val adPersonamAmount: Double = 0.0,
  val adPersonamIsDaily: Boolean = true,
  val conceptAdjustments: Map<Long, ConceptDraftAdjustment> = emptyMap(),
  val adHocConcepts: List<AdHocConceptDraft> = emptyList(),
)

data class PayslipLineItem(
  val code: String,
  val name: String,
  val unitsLabel: String,
  val rateOrBaseLabel: String,
  val earningAmount: Double = 0.0,
  val deductionAmount: Double = 0.0,
  val isNonSalarial: Boolean = false,
  val tributaIRPF: Boolean = true,
)

data class CalculatedPayslip(
  val workerName: String,
  val category: SalaryCategoryEntity,
  val periodLabel: String,
  val workedDays: Int,
  val seniorityYears: Int,
  val seniorityDescription: String,
  val dailySummary: DailyBreakdown? = null,
  val extraPaysProrated: Boolean,
  val irpfPct: Double,
  val earningLines: List<PayslipLineItem>,
  val deductionLines: List<PayslipLineItem>,
  val totalSalarial: Double,
  val totalNonSalarial: Double,
  val totalDevengado: Double,
  val baseCotizacion: Double,
  val baseIrpf: Double,
  val totalCotizacionesWorker: Double,
  val irpfAmount: Double,
  val totalDeducciones: Double,
  val liquidoAPercibir: Double,
)

data class SeniorityCalculationResult(
  val years: Int,
  val percentageApplied: Double,
  val fullMonthOrDayAmount: Double,
  val description: String,
)

fun formatEuro(amount: Double): String {
  val sign = if (amount < -0.004) "-" else ""
  val absVal = kotlin.math.abs(amount)
  val totalCents = (absVal * 100.0).roundToInt()
  val whole = totalCents / 100
  val cents = totalCents % 100
  val wholeFormatted = whole.toString().reversed().chunked(3).joinToString(".").reversed()
  return "$sign$wholeFormatted,${cents.toString().padStart(2, '0')} €"
}

fun monthNameEs(month: Int): String = when (month) {
  1 -> "Enero"
  2 -> "Febrero"
  3 -> "Marzo"
  4 -> "Abril"
  5 -> "Mayo"
  6 -> "Junio"
  7 -> "Julio"
  8 -> "Agosto"
  9 -> "Septiembre"
  10 -> "Octubre"
  11 -> "Noviembre"
  12 -> "Diciembre"
  else -> "Mes $month"
}

fun resolveConceptDefaultState(concept: PayrollConceptEntity): ConceptDraftAdjustment =
  ConceptDraftAdjustment(
    conceptId = concept.id,
    enabled = concept.activeByDefault,
    units = concept.defaultUnits,
    overrideAmount = null,
  )

fun calculateYearsOfService(
  hireDay: Int,
  hireMonth: Int,
  hireYear: Int,
  periodMonth: Int,
  periodYear: Int,
): Int {
  var years = periodYear - hireYear
  if (periodMonth < hireMonth || (periodMonth == hireMonth && 28 < hireDay)) {
    years -= 1
  }
  return years.coerceAtLeast(0)
}

fun daysInMonth(month: Int, year: Int): Int {
  val cal = Calendar.getInstance()
  cal.set(Calendar.YEAR, year)
  cal.set(Calendar.MONTH, (month - 1).coerceIn(0, 11))
  cal.set(Calendar.DAY_OF_MONTH, 1)
  return cal.getActualMaximum(Calendar.DAY_OF_MONTH)
}

fun defaultWorkingDaysInMonth(month: Int, year: Int): Int {
  val cal = Calendar.getInstance()
  cal.set(Calendar.YEAR, year)
  cal.set(Calendar.MONTH, (month - 1).coerceIn(0, 11))
  val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
  var working = 0
  for (d in 1..maxDay) {
    cal.set(Calendar.DAY_OF_MONTH, d)
    if (cal.get(Calendar.DAY_OF_WEEK) != Calendar.SUNDAY) {
      working++
    }
  }
  return working
}
