package com.example.domain

import com.example.data.local.PayrollConceptEntity
import com.example.data.local.SalaryCategoryEntity
import com.example.data.local.SeniorityBracketEntity
import java.util.Calendar
import kotlin.math.roundToInt

enum class TableRegime(val code: String, val label: String, val shortLabel: String) {
  FIJO_DISCONTINUO("FIJO_DISCONTINUO", "Fijo Discontinuo", "Fijo Discontinuo"),
  CONTRATO("CONTRATO", "Contrato", "Contrato"),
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
    TableRegime.CONTRATO.code -> TableRegime.CONTRATO.label
    TableRegime.FIJO_INDEFINIDO.code -> TableRegime.FIJO_INDEFINIDO.label
    else -> code
  }

  fun shortLabel(code: String): String = when (code) {
    TableRegime.FIJO_DISCONTINUO.code -> TableRegime.FIJO_DISCONTINUO.shortLabel
    TableRegime.CONTRATO.code -> TableRegime.CONTRATO.shortLabel
    TableRegime.FIJO_INDEFINIDO.code -> TableRegime.FIJO_INDEFINIDO.shortLabel
    else -> code
  }

  fun defaultUnitType(code: String): String = when (code) {
    TableRegime.FIJO_DISCONTINUO.code, TableRegime.CONTRATO.code -> "DAILY_LV"
    else -> "MONTHLY"
  }
}

enum class SeniorityRuleType(val code: String, val label: String) {
  CONVENIO_4_3("CONVENIO_4_3", "Convenio: 1 cuatrienio (4a) + 1 trienio (7a) · máx. 10%"),
  PERCENT_PER_PERIOD("PERCENT_PER_PERIOD", "% por periodo (trienio/quinquenio)"),
  FIXED_PER_PERIOD("FIXED_PER_PERIOD", "Importe fijo € por periodo"),
  CUSTOM_BRACKETS("CUSTOM_BRACKETS", "Tabla de tramos por años"),
  ;

  companion object {
    fun fromCode(code: String): SeniorityRuleType =
      entries.firstOrNull { it.code == code } ?: CONVENIO_4_3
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

enum class MedicalLeaveType(val code: String, val label: String, val shortLabel: String) {
  NONE("NONE", "Sin baja médica", "Sin baja"),
  COMMON_ILLNESS("COMMON_ILLNESS", "Baja médica · Enfermedad común / ANL", "Enf. común"),
  WORK_ACCIDENT("WORK_ACCIDENT", "Accidente laboral / Enf. profesional", "Accidente lab."),
  ;

  companion object {
    fun fromCode(code: String): MedicalLeaveType =
      entries.firstOrNull { it.code == code } ?: NONE
  }
}

data class MedicalLeaveSummary(
  val type: MedicalLeaveType,
  val daysInMonth: Int,
  val priorDays: Int,
  val regulatoryBaseDaily: Double,
  val isEstimatedBase: Boolean,
  val daysUnpaid: Int,
  val days60Empresa: Int,
  val days60Inss: Int,
  val days75Inss: Int,
  val totalSubsidyAmount: Double,
  val complementAmount: Double,
  val complementTargetPct: Double,
  val itCotizacionBase: Double,
)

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
  val nightHours: Double = 0.0,
  val toxicityHours: Double = 0.0,
  val halfDietsDays: Int = 0,
  val fullDietsDays: Int = 0,
  val includeAnnualFixedPrize: Boolean = false,
  val overrideAprilOctoberExtras: Boolean? = null,
  val medicalLeaveType: MedicalLeaveType = MedicalLeaveType.NONE,
  val medicalLeaveDaysInMonth: Int = 0,
  val medicalLeavePriorDays: Int = 0,
  val dailyRegulatoryBaseOverride: Double? = null,
  val previousYearOvertimeAmount: Double = 0.0,
  val medicalLeaveComplementTargetPct: Double = 0.0,
  val conceptAdjustments: Map<Long, ConceptDraftAdjustment> = emptyMap(),
  val adHocConcepts: List<AdHocConceptDraft> = emptyList(),
)

object ConvenioRules {
  /** Art. 31: 1.808 h/año en 2023; 1.792 h/año desde 2024 hasta 2027 */
  fun annualWorkHours(year: Int): Int = if (year <= 2023) 1808 else 1792

  /** Art. 32: 0,085 días laborables de vacaciones por día trabajado (L-V) en Fijo Discontinuo / Contrato */
  fun accruedVacationDaysLv(workedDays: Int): Double =
    ((workedDays.coerceAtLeast(0) * 0.085) * 100.0).roundToInt() / 100.0

  /** Art. 44: Media dieta (pernocta en domicilio) según año del Convenio 2023-2027 */
  fun halfDietRate(year: Int): Double = when {
    year <= 2023 -> 25.24
    year == 2024 -> 26.25
    year == 2025 -> 27.17
    year == 2026 -> 27.98
    else -> 28.82
  }

  /** Art. 44: Dieta completa (pernocta fuera de domicilio) según año del Convenio 2023-2027 */
  fun fullDietRate(year: Int): Double = when {
    year <= 2023 -> 43.30
    year == 2024 -> 45.03
    year == 2025 -> 46.61
    year == 2026 -> 48.01
    else -> 49.45
  }

  /** Art. 45: Premio anual para personal fijo al comienzo de las vacaciones */
  fun annualFixedPrize(year: Int, categoryCode: String): Double = when (categoryCode) {
    "EM-JF1", "EM-JF2" -> when {
      year <= 2023 -> 76.21
      year == 2024 -> 79.26
      year == 2025 -> 82.03
      year == 2026 -> 84.49
      else -> 87.02
    }
    "EM-OF1", "EM-OF2" -> when {
      year <= 2023 -> 55.98
      year == 2024 -> 58.22
      year == 2025 -> 60.26
      year == 2026 -> 62.07
      else -> 63.93
    }
    "EM-AUX", "EM-A18" -> when {
      year <= 2023 -> 38.50
      year == 2024 -> 40.04
      year == 2025 -> 41.44
      year == 2026 -> 42.68
      else -> 43.96
    }
    else -> when {
      year <= 2023 -> 36.96
      year == 2024 -> 38.44
      year == 2025 -> 39.78
      year == 2026 -> 40.97
      else -> 42.20
    }
  }
}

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
  val medicalLeaveSummary: MedicalLeaveSummary? = null,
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
