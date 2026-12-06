package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "salary_categories")
data class SalaryCategoryEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val code: String,
  val name: String,
  /**
   * "FIJO_DISCONTINUO" (Fijos Discontinuos - Salario Día L-V 8h)
   * | "CONTRATO" (Contrato - Misma tabla y cálculo que Fijo Discontinuo)
   * | "FIJO_INDEFINIDO" (Fijos Indefinidos - Convenio General)
   */
  val regime: String = "FIJO_DISCONTINUO",
  /** Tabla year: 2026 or 2027 */
  val tableYear: Int = 2026,
  /**
   * "DAILY_LV" (Fijo-Discontinuo / Contrato L-V con Domingos/Festivos/P.P.Pagas/Beneficios/P.Convenio/1-5 Sábado)
   * | "DAILY_NATURAL" (Obrero Fijo Indefinido diario)
   * | "MONTHLY" (Técnicos, Empleados y Subalternos Fijos Indefinidos mensuales)
   */
  val unitType: String = "DAILY_LV",
  val baseSalary: Double,
  val sundaysAmount: Double = 0.0,
  val holidaysAmount: Double = 0.0,
  val extraPaysDailyAmount: Double = 0.0,
  /** Participación en beneficios (%) — 10.0% en el convenio */
  val benefitsPct: Double = 10.0,
  /** P. Convenio (FD/Contrato) o Prima (Fijos Indefinidos) */
  val plusConvenio: Double = 0.0,
  /** Ratio 1/5 del sábado para Fijo-Discontinuo / Contrato (52 / 247 ≈ 0.2105263) */
  val includeSaturdayFifth: Boolean = false,
  val extraPaysCount: Int = 2,
  val extraPayIncludesSeniority: Boolean = true,
  /** P.P. Extradiarias adicionales (Abril y Octubre): mismo importe que P.P. Extras en Subalternos, Contramaestres, Encargados y Capataces */
  val hasAprilOctoberExtras: Boolean = false,
  /**
   * "PERCENT_PER_PERIOD" | "FIXED_PER_PERIOD" | "CUSTOM_BRACKETS"
   */
  val seniorityType: String = "PERCENT_PER_PERIOD",
  val seniorityPeriodYears: Int = 3,
  val seniorityValue: Double = 5.0,
  val maxSeniorityPeriods: Int = 2,
  val notes: String = "",
  val sortOrder: Int = 0,
)

@Entity(tableName = "seniority_brackets")
data class SeniorityBracketEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val categoryId: Long = 0L,
  val minYears: Int,
  val maxYears: Int? = null,
  val label: String,
  val isPercentage: Boolean = true,
  val amountOrPercent: Double,
)

@Entity(tableName = "payroll_concepts")
data class PayrollConceptEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val code: String,
  val name: String,
  val kind: String = "EARNING_SALARIAL",
  val calcMode: String = "FIXED",
  val defaultAmount: Double = 0.0,
  val defaultUnits: Double = 1.0,
  val isOvertime: Boolean = false,
  val cotizaSS: Boolean = true,
  val tributaIRPF: Boolean = true,
  val activeByDefault: Boolean = false,
  val description: String = "",
)

@Entity(tableName = "company_config")
data class CompanyConfigEntity(
  @PrimaryKey val id: Int = 1,
  val companyName: String = "Empresa Aceituna de Mesa S.L.",
  val companyCif: String = "B41000000",
  val companyCcc: String = "41/1234567/89",
  val companyAddress: String = "Provincia de Sevilla",
  val convenioName: String = "Convenio Colectivo Aceituna de Mesa (Sevilla)",
  val ssContingenciasComunesPct: Double = 4.70,
  val ssDesempleoIndefinidoPct: Double = 1.55,
  val ssDesempleoTemporalPct: Double = 1.60,
  val ssFormacionProfesionalPct: Double = 0.10,
  val ssMeiPct: Double = 0.13,
  val ssHorasExtraPct: Double = 4.70,
  val defaultIrpfPct: Double = 12.0,
)
