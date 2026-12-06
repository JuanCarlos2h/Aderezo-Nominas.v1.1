package com.example.domain

import com.example.data.local.PayrollConceptEntity
import com.example.data.local.SalaryCategoryEntity
import com.example.data.local.SeniorityBracketEntity
import kotlin.math.roundToInt

object PayrollCalculator {

  fun computeDailyBreakdown(
    category: SalaryCategoryEntity,
    seniorityPct: Double,
  ): DailyBreakdown {
    val base4 = category.baseSalary +
      category.sundaysAmount +
      category.holidaysAmount +
      category.extraPaysDailyAmount
    val antiguedad = round2(base4 * (seniorityPct / 100.0))
    val pBeneficios = round2((base4 + antiguedad) * (category.benefitsPct / 100.0))
    val salario299 = round2(base4 + pBeneficios + category.plusConvenio + antiguedad)
    val unQuintoSabado = if (category.includeSaturdayFifth) {
      round2(salario299 * 52.0 / 247.0)
    } else {
      0.0
    }
    val salarioDia = round2(salario299 + unQuintoSabado)

    return DailyBreakdown(
      salarioBase = category.baseSalary,
      domingos = category.sundaysAmount,
      festivos = category.holidaysAmount,
      ppPagasExtras = category.extraPaysDailyAmount,
      pBeneficios = pBeneficios,
      pConvenio = category.plusConvenio,
      antiguedad = antiguedad,
      salario299 = salario299,
      unQuintoSabado = unQuintoSabado,
      salarioDiaTotal = salarioDia,
    )
  }

  data class NaturalDailyRates(
    val baseDia: Double,
    val antigDia: Double,
    val benefDia: Double,
    val adPersonamDia: Double = 0.0,
    val ppExtraDia: Double,
    val primaDiaLab: Double,
  )

  fun computeNaturalDailyRates(
    category: SalaryCategoryEntity,
    seniorityDailyAmount: Double,
    adPersonamDaily: Double = 0.0,
    adPersonamMonthly: Double = 0.0,
  ): NaturalDailyRates {
    val baseDia = category.baseSalary
    val antigDia = round2(seniorityDailyAmount)
    val benefDia = round2((baseDia + antigDia) * (category.benefitsPct / 100.0))
    val extraDailyBase = baseDia +
      benefDia +
      (if (category.extraPayIncludesSeniority) antigDia else 0.0) +
      adPersonamDaily.coerceAtLeast(0.0)
    val annualExtra = (extraDailyBase * (category.extraPaysCount * 30.0)) +
      (adPersonamMonthly.coerceAtLeast(0.0) * category.extraPaysCount)
    val ppExtraDia = if (category.extraPaysCount > 0) {
      round2(annualExtra / 365.0)
    } else {
      0.0
    }
    return NaturalDailyRates(
      baseDia = baseDia,
      antigDia = antigDia,
      benefDia = benefDia,
      adPersonamDia = round2(adPersonamDaily.coerceAtLeast(0.0)),
      ppExtraDia = ppExtraDia,
      primaDiaLab = category.plusConvenio,
    )
  }

  fun isAdPersonamConceptName(name: String): Boolean {
    val normalized = name.lowercase(java.util.Locale.ROOT)
    return normalized.contains("personam") || normalized.contains("personan")
  }

  data class ConceptAdPersonamContribution(
    val dailyAmount: Double = 0.0,
    val monthlyAmount: Double = 0.0,
  )

  fun resolveConceptAdPersonamContribution(
    draft: PayslipDraftInput,
    category: SalaryCategoryEntity,
    baseSalaryForPercentConcepts: Double,
    workedDays: Int,
    concepts: List<PayrollConceptEntity>,
  ): ConceptAdPersonamContribution {
    if (category.unitType == "DAILY_LV") return ConceptAdPersonamContribution()
    var dailySum = 0.0
    var monthlySum = 0.0
    val monthFactor = (workedDays / 30.0).coerceAtMost(1.0)

    concepts.forEach { concept ->
      if (!isAdPersonamConceptName(concept.name)) return@forEach
      val kind = ConceptKind.fromCode(concept.kind)
      if (kind != ConceptKind.EARNING_SALARIAL && kind != ConceptKind.EARNING_NON_SALARIAL) return@forEach
      val adj = draft.conceptAdjustments[concept.id] ?: resolveConceptDefaultState(concept)
      if (!adj.enabled) return@forEach

      val mode = ConceptCalcMode.fromCode(concept.calcMode)
      val computedAmount = adj.overrideAmount ?: when (mode) {
        ConceptCalcMode.FIXED -> round2(concept.defaultAmount * monthFactor)
        ConceptCalcMode.PERCENT_OF_BASE -> round2(baseSalaryForPercentConcepts * (concept.defaultAmount / 100.0))
        ConceptCalcMode.PER_UNIT -> round2(concept.defaultAmount * adj.units)
      }
      if (computedAmount <= 0.0) return@forEach

      if (category.unitType == "DAILY_NATURAL" &&
        mode == ConceptCalcMode.PER_UNIT &&
        adj.overrideAmount == null &&
        workedDays > 0 &&
        kotlin.math.abs(adj.units - workedDays.toDouble()) < 0.001
      ) {
        dailySum += concept.defaultAmount
      } else {
        monthlySum += computedAmount
      }
    }

    draft.adHocConcepts.forEach { adHoc ->
      if (!adHoc.isDeduction && adHoc.amount > 0.0 && isAdPersonamConceptName(adHoc.name)) {
        monthlySum += round2(adHoc.amount)
      }
    }

    return ConceptAdPersonamContribution(
      dailyAmount = round2(dailySum),
      monthlyAmount = round2(monthlySum),
    )
  }

  fun resolveSeniorityPercentage(
    category: SalaryCategoryEntity,
    brackets: List<SeniorityBracketEntity>,
    yearsOfService: Int,
    directPctOverride: Double?,
  ): SeniorityCalculationResult {
    if (directPctOverride != null) {
      val pct = directPctOverride.coerceAtLeast(0.0)
      val baseForPct = if (category.unitType == "DAILY_LV") {
        category.baseSalary + category.sundaysAmount + category.holidaysAmount + category.extraPaysDailyAmount
      } else {
        category.baseSalary
      }
      val amt = round2(baseForPct * (pct / 100.0))
      return SeniorityCalculationResult(
        years = yearsOfService,
        percentageApplied = pct,
        fullMonthOrDayAmount = amt,
        description = "${formatPct(pct)}% Antigüedad (tabla)",
      )
    }

    val safeYears = yearsOfService.coerceAtLeast(0)
    val rule = SeniorityRuleType.fromCode(category.seniorityType)

    return when (rule) {
      SeniorityRuleType.CONVENIO_4_3 -> {
        val totalPct = when {
          safeYears >= 7 -> 10.0
          safeYears >= 4 -> 5.0
          else -> 0.0
        }
        val baseForPct = if (category.unitType == "DAILY_LV") {
          category.baseSalary + category.sundaysAmount + category.holidaysAmount + category.extraPaysDailyAmount
        } else {
          category.baseSalary
        }
        val amt = round2(baseForPct * (totalPct / 100.0))
        val desc = when {
          safeYears >= 7 -> "$safeYears años · 1 cuatrienio + 1 trienio (${formatPct(totalPct)}% máx.)"
          safeYears >= 4 -> "$safeYears años · 1 cuatrienio (${formatPct(totalPct)}%)"
          else -> "$safeYears años · Sin tramo (0%)"
        }
        SeniorityCalculationResult(
          years = safeYears,
          percentageApplied = totalPct,
          fullMonthOrDayAmount = amt,
          description = desc,
        )
      }

      SeniorityRuleType.PERCENT_PER_PERIOD -> {
        val periodYears = category.seniorityPeriodYears.coerceAtLeast(1)
        val rawPeriods = safeYears / periodYears
        val periods = if (category.maxSeniorityPeriods > 0) {
          rawPeriods.coerceAtMost(category.maxSeniorityPeriods)
        } else {
          rawPeriods
        }
        val totalPct = periods * category.seniorityValue
        val baseForPct = if (category.unitType == "DAILY_LV") {
          category.baseSalary + category.sundaysAmount + category.holidaysAmount + category.extraPaysDailyAmount
        } else {
          category.baseSalary
        }
        val amt = round2(baseForPct * (totalPct / 100.0))
        SeniorityCalculationResult(
          years = safeYears,
          percentageApplied = totalPct,
          fullMonthOrDayAmount = amt,
          description = "$safeYears años · ${periodLabel(periodYears, periods)} (${formatPct(totalPct)}%)",
        )
      }

      SeniorityRuleType.FIXED_PER_PERIOD -> {
        val periodYears = category.seniorityPeriodYears.coerceAtLeast(1)
        val rawPeriods = safeYears / periodYears
        val periods = if (category.maxSeniorityPeriods > 0) {
          rawPeriods.coerceAtMost(category.maxSeniorityPeriods)
        } else {
          rawPeriods
        }
        val amt = round2(periods * category.seniorityValue)
        SeniorityCalculationResult(
          years = safeYears,
          percentageApplied = 0.0,
          fullMonthOrDayAmount = amt,
          description = "$safeYears años · ${periodLabel(periodYears, periods)} (${formatEuro(category.seniorityValue)}/tramo)",
        )
      }

      SeniorityRuleType.CUSTOM_BRACKETS -> {
        val categoryBrackets = brackets.filter { it.categoryId == category.id }
        val activeBrackets = categoryBrackets.ifEmpty { brackets.filter { it.categoryId == 0L } }
        val matched = activeBrackets
          .sortedBy { it.minYears }
          .lastOrNull { bracket ->
            safeYears >= bracket.minYears && (bracket.maxYears == null || safeYears <= bracket.maxYears)
          }
        if (matched == null) {
          SeniorityCalculationResult(
            years = safeYears,
            percentageApplied = 0.0,
            fullMonthOrDayAmount = 0.0,
            description = "$safeYears años · 0% Antigüedad",
          )
        } else {
          val baseForPct = if (category.unitType == "DAILY_LV") {
            category.baseSalary + category.sundaysAmount + category.holidaysAmount + category.extraPaysDailyAmount
          } else {
            category.baseSalary
          }
          val amt = if (matched.isPercentage) {
            round2(baseForPct * (matched.amountOrPercent / 100.0))
          } else {
            round2(matched.amountOrPercent)
          }
          val pct = if (matched.isPercentage) matched.amountOrPercent else 0.0
          val valueLabel = if (matched.isPercentage) "${formatPct(matched.amountOrPercent)}%" else formatEuro(matched.amountOrPercent)
          SeniorityCalculationResult(
            years = safeYears,
            percentageApplied = pct,
            fullMonthOrDayAmount = amt,
            description = "$safeYears años · ${matched.label} ($valueLabel)",
          )
        }
      }
    }
  }

  data class HourlyPlusRates(
    val annualWorkHours: Int,
    val nightHourBonus: Double,
    val toxicityHourBonus: Double,
  )

  fun computeHourlyPlusRates(
    category: SalaryCategoryEntity,
    seniority: SeniorityCalculationResult,
    periodYear: Int,
  ): HourlyPlusRates {
    val annualHours = ConvenioRules.annualWorkHours(periodYear)
    val baseUnit: Double
    val antigUnit: Double
    val annualUnits: Double
    if (category.unitType == "MONTHLY") {
      baseUnit = category.baseSalary
      antigUnit = seniority.fullMonthOrDayAmount
      annualUnits = 12.0 + category.extraPaysCount.coerceAtLeast(0)
    } else {
      baseUnit = category.baseSalary
      antigUnit = if (category.unitType == "DAILY_LV") {
        round2(category.baseSalary * (seniority.percentageApplied / 100.0))
      } else {
        seniority.fullMonthOrDayAmount
      }
      annualUnits = 365.0 + (category.extraPaysCount.coerceAtLeast(0) * 30.0)
    }
    val annualBaseAnt = (baseUnit + antigUnit) * annualUnits
    val hourlyBaseAnt = annualBaseAnt / annualHours.toDouble()
    val hourlyBaseAntBenef = hourlyBaseAnt * (1.0 + category.benefitsPct / 100.0)
    return HourlyPlusRates(
      annualWorkHours = annualHours,
      nightHourBonus = round2(hourlyBaseAnt * 0.25),
      toxicityHourBonus = round2(hourlyBaseAntBenef * 0.10),
    )
  }

  fun computeEstimatedDailyRegulatoryBase(
    draft: PayslipDraftInput,
    category: SalaryCategoryEntity,
    seniority: SeniorityCalculationResult,
    concepts: List<PayrollConceptEntity>,
  ): Double {
    val effectiveAprilOctober = draft.overrideAprilOctoberExtras ?: category.hasAprilOctoberExtras
    val baseDaily = when (category.unitType) {
      "DAILY_LV" -> {
        val daily = computeDailyBreakdown(category, seniority.percentageApplied)
        val activeDayTotal = daily.salarioDiaTotal + (if (effectiveAprilOctober) daily.ppPagasExtras else 0.0)
        // Art. 248.1.c LGSS: promedio sobre días naturales en alta (5 días L-V cubren 7 días naturales)
        round2(activeDayTotal * 5.0 / 7.0)
      }

      "DAILY_NATURAL" -> {
        val fullMonthBase = round2(category.baseSalary * 30.0)
        val conceptAd = resolveConceptAdPersonamContribution(
          draft = draft,
          category = category,
          baseSalaryForPercentConcepts = fullMonthBase,
          workedDays = 30,
          concepts = concepts,
        )
        val draftAdDia = if (draft.adPersonamIsDaily) draft.adPersonamAmount.coerceAtLeast(0.0) else 0.0
        val draftAdMes = if (!draft.adPersonamIsDaily) draft.adPersonamAmount.coerceAtLeast(0.0) else 0.0
        val rates = computeNaturalDailyRates(
          category = category,
          seniorityDailyAmount = seniority.fullMonthOrDayAmount,
          adPersonamDaily = draftAdDia + conceptAd.dailyAmount,
          adPersonamMonthly = draftAdMes + conceptAd.monthlyAmount,
        )
        val ppAbrilOctDia = if (effectiveAprilOctober) rates.ppExtraDia else 0.0
        val monthTotalDays = daysInMonth(draft.periodMonth, draft.periodYear).coerceAtLeast(28)
        val monthWorkingDays = defaultWorkingDaysInMonth(draft.periodMonth, draft.periodYear).coerceAtLeast(1)
        val avgPrimaDia = round2(rates.primaDiaLab * monthWorkingDays.toDouble() / monthTotalDays.toDouble())
        round2(
          rates.baseDia +
            rates.antigDia +
            rates.benefDia +
            rates.adPersonamDia +
            (draftAdMes / 30.0) +
            rates.ppExtraDia +
            ppAbrilOctDia +
            avgPrimaDia
        )
      }

      else -> {
        val baseTotal = category.baseSalary
        val antigTotal = if (draft.directSeniorityPct == null && SeniorityRuleType.fromCode(category.seniorityType) == SeniorityRuleType.FIXED_PER_PERIOD) {
          seniority.fullMonthOrDayAmount
        } else {
          round2(baseTotal * (seniority.percentageApplied / 100.0))
        }
        val benefTotal = round2((baseTotal + antigTotal) * (category.benefitsPct / 100.0))
        val primaTotal = category.plusConvenio
        val adPersonamTotal = draft.adPersonamAmount.coerceAtLeast(0.0)
        val conceptAd = resolveConceptAdPersonamContribution(
          draft = draft,
          category = category,
          baseSalaryForPercentConcepts = baseTotal,
          workedDays = 30,
          concepts = concepts,
        )
        val extraUnit = baseTotal +
          benefTotal +
          (if (category.extraPayIncludesSeniority) antigTotal else 0.0) +
          adPersonamTotal +
          conceptAd.monthlyAmount +
          conceptAd.dailyAmount
        val prorrata = if (category.extraPaysCount > 0) round2((extraUnit * category.extraPaysCount) / 12.0) else 0.0
        val ppAbrilOct = if (effectiveAprilOctober) prorrata else 0.0
        val fullMonthlyContribution = baseTotal + antigTotal + benefTotal + primaTotal + adPersonamTotal + prorrata + ppAbrilOct
        round2(fullMonthlyContribution / 30.0)
      }
    }

    val overtimeDaily = if (draft.medicalLeaveType == MedicalLeaveType.WORK_ACCIDENT && draft.previousYearOvertimeAmount > 0.0) {
      round2(draft.previousYearOvertimeAmount / 365.0)
    } else {
      0.0
    }
    return round2(baseDaily + overtimeDaily)
  }

  fun calculate(
    draft: PayslipDraftInput,
    category: SalaryCategoryEntity,
    brackets: List<SeniorityBracketEntity>,
    concepts: List<PayrollConceptEntity>,
  ): CalculatedPayslip {
    val seniorityYears = if (draft.useHireDateForSeniority) {
      calculateYearsOfService(
        hireDay = draft.hireDay,
        hireMonth = draft.hireMonth,
        hireYear = draft.hireYear,
        periodMonth = draft.periodMonth,
        periodYear = draft.periodYear,
      )
    } else {
      draft.manualSeniorityYears.coerceAtLeast(0)
    }

    val seniority = resolveSeniorityPercentage(
      category = category,
      brackets = brackets,
      yearsOfService = seniorityYears,
      directPctOverride = draft.directSeniorityPct,
    )

    val earnings = mutableListOf<PayslipLineItem>()
    val customDeductions = mutableListOf<PayslipLineItem>()
    val deferredPercentDeductions = mutableListOf<Pair<PayrollConceptEntity, ConceptDraftAdjustment>>()

    val workedDays: Int
    val baseSalaryForPercentConcepts: Double
    var dailySummary: DailyBreakdown? = null
    var ordinaryIrpfBase = 0.0

    val hasMedicalLeave = draft.medicalLeaveType != MedicalLeaveType.NONE && draft.medicalLeaveDaysInMonth > 0
    val minWorkedDays = if (hasMedicalLeave) 0 else 1

    when (category.unitType) {
      "DAILY_LV" -> {
        workedDays = draft.workedDays.coerceIn(minWorkedDays, 26)
        val daily = computeDailyBreakdown(category, seniority.percentageApplied)
        dailySummary = daily

        val baseTotal = round2(daily.salarioBase * workedDays)
        val domTotal = round2(daily.domingos * workedDays)
        val festTotal = round2(daily.festivos * workedDays)
        val ppPagasTotal = round2(daily.ppPagasExtras * workedDays)
        val pBenefTotal = round2(daily.pBeneficios * workedDays)
        val pConvTotal = round2(daily.pConvenio * workedDays)
        val antigTotal = round2(daily.antiguedad * workedDays)
        val sabTotal = round2(daily.unQuintoSabado * workedDays)

        if (baseTotal > 0.0) earnings.add(PayslipLineItem("001", "Salario Base (${category.code})", "$workedDays días", "${formatEuro(daily.salarioBase)}/día", baseTotal))
        if (domTotal > 0.0) earnings.add(PayslipLineItem("002", "Domingos", "$workedDays días", "${formatEuro(daily.domingos)}/día", domTotal))
        if (festTotal > 0.0) earnings.add(PayslipLineItem("003", "Festivos", "$workedDays días", "${formatEuro(daily.festivos)}/día", festTotal))
        if (ppPagasTotal > 0.0) earnings.add(PayslipLineItem("004", "P.P. Pagas Extras", "$workedDays días", "${formatEuro(daily.ppPagasExtras)}/día", ppPagasTotal))
        if (pBenefTotal > 0.0) earnings.add(PayslipLineItem("005", "Participación Beneficios (${formatPct(category.benefitsPct)}%)", "$workedDays días", "${formatEuro(daily.pBeneficios)}/día", pBenefTotal))
        if (pConvTotal > 0.0) earnings.add(PayslipLineItem("006", "Plus Convenio", "$workedDays días", "${formatEuro(daily.pConvenio)}/día", pConvTotal))
        if (antigTotal > 0.0) {
          earnings.add(PayslipLineItem("007", "Antigüedad (${formatPct(seniority.percentageApplied)}%)", "$workedDays días", "${formatEuro(daily.antiguedad)}/día", antigTotal))
        }
        if (sabTotal > 0.0) {
          earnings.add(PayslipLineItem("008", "1/5 del Sábado", "$workedDays días", "${formatEuro(daily.unQuintoSabado)}/día", sabTotal))
        }
        val effectiveAprilOctober = draft.overrideAprilOctoberExtras ?: category.hasAprilOctoberExtras
        val ppAbrilOctubre = if (effectiveAprilOctober) ppPagasTotal else 0.0
        if (ppAbrilOctubre > 0.0) {
          earnings.add(PayslipLineItem("007", "P.P. Extradiarias (Abril y Octubre)", "$workedDays días", "${formatEuro(daily.ppPagasExtras)}/día", ppAbrilOctubre))
        }

        ordinaryIrpfBase = round2(baseTotal + domTotal + festTotal + ppPagasTotal + pBenefTotal + pConvTotal + antigTotal + sabTotal + ppAbrilOctubre)
        baseSalaryForPercentConcepts = baseTotal
      }

      "DAILY_NATURAL" -> {
        workedDays = draft.workedDays.coerceIn(minWorkedDays, 31)
        val workingDays = draft.workingDays.coerceIn(0, 31)
        val baseTotal = round2(category.baseSalary * workedDays)
        val conceptAdPersonam = resolveConceptAdPersonamContribution(
          draft = draft,
          category = category,
          baseSalaryForPercentConcepts = baseTotal,
          workedDays = workedDays,
          concepts = concepts,
        )
        val draftAdPersonamDia = if (draft.adPersonamIsDaily) draft.adPersonamAmount.coerceAtLeast(0.0) else 0.0
        val draftAdPersonamMes = if (!draft.adPersonamIsDaily) draft.adPersonamAmount.coerceAtLeast(0.0) else 0.0
        val rates = computeNaturalDailyRates(
          category = category,
          seniorityDailyAmount = seniority.fullMonthOrDayAmount,
          adPersonamDaily = draftAdPersonamDia + conceptAdPersonam.dailyAmount,
          adPersonamMonthly = draftAdPersonamMes + conceptAdPersonam.monthlyAmount,
        )

        val antigTotal = round2(rates.antigDia * workedDays)
        val benefTotal = round2(rates.benefDia * workedDays)
        val primaTotal = round2(rates.primaDiaLab * workingDays)
        val adPersonamTotal = if (draft.adPersonamAmount > 0.0 && workedDays > 0) {
          if (draft.adPersonamIsDaily) {
            round2(draftAdPersonamDia * workedDays)
          } else {
            val activeMesFactor = if (hasMedicalLeave && workedDays < 30) workedDays / 30.0 else 1.0
            round2(draftAdPersonamMes * activeMesFactor)
          }
        } else {
          0.0
        }
        val ppExtraTotal = if (draft.extraPaysProrated) round2(rates.ppExtraDia * workedDays) else 0.0

        if (baseTotal > 0.0) earnings.add(PayslipLineItem("001", "Salario Base Diario (${category.code})", "$workedDays días nat.", "${formatEuro(rates.baseDia)}/día", baseTotal))
        if (antigTotal > 0.0) {
          earnings.add(PayslipLineItem("002", "Antigüedad", "$workedDays días nat.", "${formatEuro(rates.antigDia)}/día", antigTotal))
        }
        if (benefTotal > 0.0) {
          earnings.add(PayslipLineItem("003", "Participación Beneficios (${formatPct(category.benefitsPct)}%)", "$workedDays días nat.", "${formatEuro(rates.benefDia)}/día", benefTotal))
        }
        if (primaTotal > 0.0) {
          earnings.add(PayslipLineItem("004", "Prima Convenio", "$workingDays días lab.", "${formatEuro(rates.primaDiaLab)}/día lab.", primaTotal))
        }
        if (adPersonamTotal > 0.0) {
          earnings.add(
            PayslipLineItem(
              code = "006",
              name = "AD Personan",
              unitsLabel = if (draft.adPersonamIsDaily) "$workedDays días nat." else "Mensual",
              rateOrBaseLabel = if (draft.adPersonamIsDaily) "${formatEuro(draftAdPersonamDia)}/día" else "${formatEuro(draftAdPersonamMes)}/mes",
              earningAmount = adPersonamTotal,
            )
          )
        }
        if (draft.extraPaysProrated && ppExtraTotal > 0.0) {
          earnings.add(PayslipLineItem("005", "P.P. Pagas Extras (${category.extraPaysCount}/año)", "$workedDays días nat.", "${formatEuro(rates.ppExtraDia)}/día", ppExtraTotal))
        }
        val effectiveAprilOctober = draft.overrideAprilOctoberExtras ?: category.hasAprilOctoberExtras
        val ppAbrilOctubre = if (draft.extraPaysProrated && effectiveAprilOctober) ppExtraTotal else 0.0
        if (ppAbrilOctubre > 0.0) {
          earnings.add(PayslipLineItem("007", "P.P. Extradiarias (Abril y Octubre)", "$workedDays días nat.", "${formatEuro(rates.ppExtraDia)}/día", ppAbrilOctubre))
        }

        ordinaryIrpfBase = round2(baseTotal + antigTotal + benefTotal + primaTotal + adPersonamTotal + ppExtraTotal + ppAbrilOctubre)
        baseSalaryForPercentConcepts = baseTotal
      }

      else -> {
        workedDays = draft.workedDays.coerceIn(minWorkedDays, 30)
        val dayFactor = workedDays / 30.0
        val baseTotal = round2(category.baseSalary * dayFactor)
        val antigTotal = if (draft.directSeniorityPct == null && SeniorityRuleType.fromCode(category.seniorityType) == SeniorityRuleType.FIXED_PER_PERIOD) {
          round2(seniority.fullMonthOrDayAmount * dayFactor)
        } else {
          round2(baseTotal * (seniority.percentageApplied / 100.0))
        }
        val benefTotal = round2((baseTotal + antigTotal) * (category.benefitsPct / 100.0))
        val primaTotal = round2(category.plusConvenio * dayFactor)
        val adPersonamTotal = if (draft.adPersonamAmount > 0.0 && workedDays > 0) {
          round2(draft.adPersonamAmount * dayFactor)
        } else {
          0.0
        }
        val conceptAdPersonam = resolveConceptAdPersonamContribution(
          draft = draft,
          category = category,
          baseSalaryForPercentConcepts = baseTotal,
          workedDays = workedDays,
          concepts = concepts,
        )

        if (baseTotal > 0.0) earnings.add(PayslipLineItem("001", "Salario Base (${category.code})", "$workedDays días", formatEuro(category.baseSalary), baseTotal))
        if (antigTotal > 0.0) {
          earnings.add(PayslipLineItem("002", "Antigüedad", "$workedDays días", seniority.description, antigTotal))
        }
        if (benefTotal > 0.0) {
          earnings.add(PayslipLineItem("003", "Participación Beneficios (${formatPct(category.benefitsPct)}%)", "$workedDays días", "-", benefTotal))
        }
        if (primaTotal > 0.0) {
          earnings.add(PayslipLineItem("004", "Prima Convenio", "$workedDays días", formatEuro(category.plusConvenio), primaTotal))
        }
        if (adPersonamTotal > 0.0) {
          earnings.add(PayslipLineItem("006", "AD Personan", "$workedDays días", formatEuro(draft.adPersonamAmount), adPersonamTotal))
        }

        val extraUnit = baseTotal +
          benefTotal +
          (if (category.extraPayIncludesSeniority) antigTotal else 0.0) +
          adPersonamTotal +
          conceptAdPersonam.monthlyAmount +
          conceptAdPersonam.dailyAmount
        val prorrataPagasBase = if (category.extraPaysCount > 0) round2((extraUnit * category.extraPaysCount) / 12.0) else 0.0
        val effectiveAprilOctober = draft.overrideAprilOctoberExtras ?: category.hasAprilOctoberExtras
        val ppAbrilOctubre = if (draft.extraPaysProrated && effectiveAprilOctober) prorrataPagasBase else 0.0
        if (draft.extraPaysProrated && prorrataPagasBase > 0.0) {
          earnings.add(PayslipLineItem("005", "Prorrata Pagas Extras (${category.extraPaysCount}/año)", "$workedDays días", "${category.extraPaysCount}/12", prorrataPagasBase))
        }
        if (ppAbrilOctubre > 0.0) {
          earnings.add(PayslipLineItem("007", "P.P. Extradiarias (Abril y Octubre)", "$workedDays días", "${category.extraPaysCount}/12", ppAbrilOctubre))
        }

        ordinaryIrpfBase = round2(baseTotal + antigTotal + benefTotal + primaTotal + adPersonamTotal + (if (draft.extraPaysProrated) prorrataPagasBase else 0.0) + ppAbrilOctubre)
        baseSalaryForPercentConcepts = baseTotal
      }
    }

    var nonSalarialTotal = 0.0
    var extraConceptsIrpfBase = 0.0

    val hourlyRates = computeHourlyPlusRates(category, seniority, draft.periodYear)
    if (draft.nightHours > 0.0) {
      val nightAmount = round2(hourlyRates.nightHourBonus * draft.nightHours)
      if (nightAmount > 0.0) {
        earnings.add(
          PayslipLineItem(
            code = "C-NOC",
            name = "Plus Nocturnidad 25% (Art. 42)",
            unitsLabel = "${formatUnits(draft.nightHours)} h",
            rateOrBaseLabel = "${formatEuro(hourlyRates.nightHourBonus)}/h",
            earningAmount = nightAmount,
            isNonSalarial = false,
            tributaIRPF = true,
          )
        )
        extraConceptsIrpfBase += nightAmount
      }
    }
    if (draft.toxicityHours > 0.0) {
      val toxAmount = round2(hourlyRates.toxicityHourBonus * draft.toxicityHours)
      if (toxAmount > 0.0) {
        earnings.add(
          PayslipLineItem(
            code = "C-TOX",
            name = "Plus Toxicidad 10% piri-piri/jalapeño (Art. 41)",
            unitsLabel = "${formatUnits(draft.toxicityHours)} h",
            rateOrBaseLabel = "${formatEuro(hourlyRates.toxicityHourBonus)}/h",
            earningAmount = toxAmount,
            isNonSalarial = false,
            tributaIRPF = true,
          )
        )
        extraConceptsIrpfBase += toxAmount
      }
    }
    if (draft.halfDietsDays > 0) {
      val rate = ConvenioRules.halfDietRate(draft.periodYear)
      val halfAmt = round2(rate * draft.halfDietsDays)
      earnings.add(
        PayslipLineItem(
          code = "C-MD",
          name = "Media dieta desplazamiento (Art. 44)",
          unitsLabel = "${draft.halfDietsDays} días",
          rateOrBaseLabel = "${formatEuro(rate)}/día",
          earningAmount = halfAmt,
          isNonSalarial = true,
          tributaIRPF = false,
        )
      )
      nonSalarialTotal += halfAmt
    }
    if (draft.fullDietsDays > 0) {
      val rate = ConvenioRules.fullDietRate(draft.periodYear)
      val fullAmt = round2(rate * draft.fullDietsDays)
      earnings.add(
        PayslipLineItem(
          code = "C-DC",
          name = "Dieta completa pernocta fuera (Art. 44)",
          unitsLabel = "${draft.fullDietsDays} días",
          rateOrBaseLabel = "${formatEuro(rate)}/día",
          earningAmount = fullAmt,
          isNonSalarial = true,
          tributaIRPF = false,
        )
      )
      nonSalarialTotal += fullAmt
    }
    if (draft.includeAnnualFixedPrize && category.unitType != "DAILY_LV") {
      val prizeAmt = ConvenioRules.annualFixedPrize(draft.periodYear, category.code)
      earnings.add(
        PayslipLineItem(
          code = "C-PRM",
          name = "Premio anual Trabajadores Fijos (Art. 45)",
          unitsLabel = "Anual vac.",
          rateOrBaseLabel = formatEuro(prizeAmt),
          earningAmount = prizeAmt,
          isNonSalarial = false,
          tributaIRPF = true,
        )
      )
      extraConceptsIrpfBase += prizeAmt
    }
    val monthFactor = if (workedDays == 0) {
      0.0
    } else if (category.unitType == "DAILY_LV") {
      1.0
    } else {
      (workedDays / 30.0).coerceAtMost(1.0)
    }

    concepts.forEach { concept ->
      val adj = draft.conceptAdjustments[concept.id] ?: resolveConceptDefaultState(concept)
      if (!adj.enabled) return@forEach

      val kind = ConceptKind.fromCode(concept.kind)
      val mode = ConceptCalcMode.fromCode(concept.calcMode)

      val computedAmount = adj.overrideAmount ?: when (mode) {
        ConceptCalcMode.FIXED -> round2(concept.defaultAmount * monthFactor)
        ConceptCalcMode.PERCENT_OF_BASE -> round2(baseSalaryForPercentConcepts * (concept.defaultAmount / 100.0))
        ConceptCalcMode.PER_UNIT -> round2(concept.defaultAmount * adj.units)
      }

      if (computedAmount <= 0.0) return@forEach

      val unitsStr = when (mode) {
        ConceptCalcMode.PER_UNIT -> "${formatUnits(adj.units)} uds"
        ConceptCalcMode.PERCENT_OF_BASE -> "${formatPct(concept.defaultAmount)}%"
        ConceptCalcMode.FIXED -> "$workedDays días"
      }
      val rateStr = when (mode) {
        ConceptCalcMode.PER_UNIT -> formatEuro(concept.defaultAmount)
        ConceptCalcMode.PERCENT_OF_BASE -> formatEuro(baseSalaryForPercentConcepts)
        ConceptCalcMode.FIXED -> formatEuro(concept.defaultAmount)
      }

      when (kind) {
        ConceptKind.EARNING_SALARIAL, ConceptKind.EARNING_NON_SALARIAL -> {
          val isNonSal = kind == ConceptKind.EARNING_NON_SALARIAL
          earnings.add(
            PayslipLineItem(
              code = concept.code,
              name = concept.name,
              unitsLabel = unitsStr,
              rateOrBaseLabel = rateStr,
              earningAmount = computedAmount,
              isNonSalarial = isNonSal,
              tributaIRPF = concept.tributaIRPF,
            )
          )
          if (isNonSal) nonSalarialTotal += computedAmount
          if (concept.tributaIRPF) extraConceptsIrpfBase += computedAmount
        }

        ConceptKind.DEDUCTION_FIXED -> {
          customDeductions.add(
            PayslipLineItem(
              code = concept.code,
              name = concept.name,
              unitsLabel = unitsStr,
              rateOrBaseLabel = rateStr,
              deductionAmount = computedAmount,
            )
          )
        }

        ConceptKind.DEDUCTION_PERCENT -> {
          deferredPercentDeductions.add(concept to adj)
        }
      }
    }

    draft.adHocConcepts.forEachIndexed { idx, adHoc ->
      if (adHoc.amount <= 0.0 || adHoc.name.isBlank()) return@forEachIndexed
      val amt = round2(adHoc.amount)
      if (adHoc.isDeduction) {
        customDeductions.add(
          PayslipLineItem(
            code = "P-D${idx + 1}",
            name = adHoc.name.trim(),
            unitsLabel = "Puntual",
            rateOrBaseLabel = "-",
            deductionAmount = amt,
          )
        )
      } else {
        earnings.add(
          PayslipLineItem(
            code = "P-E${idx + 1}",
            name = adHoc.name.trim(),
            unitsLabel = "Puntual",
            rateOrBaseLabel = "-",
            earningAmount = amt,
            isNonSalarial = !adHoc.tributaIRPF,
            tributaIRPF = adHoc.tributaIRPF,
          )
        )
        if (!adHoc.tributaIRPF) nonSalarialTotal += amt
        if (adHoc.tributaIRPF) extraConceptsIrpfBase += amt
      }
    }

    var medicalLeaveSummary: MedicalLeaveSummary? = null
    if (hasMedicalLeave) {
      val maxMonthDays = daysInMonth(draft.periodMonth, draft.periodYear).coerceIn(28, 31)
      val leaveDays = draft.medicalLeaveDaysInMonth.coerceIn(1, maxMonthDays)
      val priorDays = draft.medicalLeavePriorDays.coerceAtLeast(0)
      val manualBase = draft.dailyRegulatoryBaseOverride?.takeIf { it > 0.0 }
      val isEstimated = manualBase == null
      val regBase = round2(
        manualBase ?: computeEstimatedDailyRegulatoryBase(
          draft = draft,
          category = category,
          seniority = seniority,
          concepts = concepts,
        )
      )

      var daysUnpaid = 0
      var days60Empresa = 0
      var days60Inss = 0
      var days75Inss = 0
      var complementPctSum = 0.0
      val complementTarget = draft.medicalLeaveComplementTargetPct.coerceIn(0.0, 100.0)

      for (i in 1..leaveDays) {
        val absDay = priorDays + i
        val dayStatutoryPct = when (draft.medicalLeaveType) {
          MedicalLeaveType.COMMON_ILLNESS -> when {
            absDay <= 3 -> {
              daysUnpaid++
              0.0
            }
            absDay <= 15 -> {
              days60Empresa++
              60.0
            }
            absDay <= 20 -> {
              days60Inss++
              60.0
            }
            else -> {
              days75Inss++
              75.0
            }
          }
          MedicalLeaveType.WORK_ACCIDENT -> {
            days75Inss++
            75.0
          }
          MedicalLeaveType.NONE -> 0.0
        }
        if (complementTarget > dayStatutoryPct) {
          complementPctSum += (complementTarget - dayStatutoryPct)
        }
      }

      var subsidySum = 0.0
      if (draft.medicalLeaveType == MedicalLeaveType.COMMON_ILLNESS) {
        if (days60Empresa > 0) {
          val amt = round2(regBase * 0.60 * days60Empresa)
          subsidySum += amt
          earnings.add(
            PayslipLineItem(
              code = "IT-E60",
              name = "Subsidio IT Enf. Común 60% (Días 4–15 Empresa)",
              unitsLabel = "$days60Empresa días",
              rateOrBaseLabel = "${formatEuro(regBase)}/día × 60%",
              earningAmount = amt,
              isNonSalarial = false,
              tributaIRPF = true,
            )
          )
          extraConceptsIrpfBase += amt
        }
        if (days60Inss > 0) {
          val amt = round2(regBase * 0.60 * days60Inss)
          subsidySum += amt
          earnings.add(
            PayslipLineItem(
              code = "IT-M60",
              name = "Subsidio IT Enf. Común 60% (Días 16–20 INSS/Mutua)",
              unitsLabel = "$days60Inss días",
              rateOrBaseLabel = "${formatEuro(regBase)}/día × 60%",
              earningAmount = amt,
              isNonSalarial = false,
              tributaIRPF = true,
            )
          )
          extraConceptsIrpfBase += amt
        }
        if (days75Inss > 0) {
          val amt = round2(regBase * 0.75 * days75Inss)
          subsidySum += amt
          earnings.add(
            PayslipLineItem(
              code = "IT-M75",
              name = "Subsidio IT Enf. Común 75% (Día 21+ INSS/Mutua)",
              unitsLabel = "$days75Inss días",
              rateOrBaseLabel = "${formatEuro(regBase)}/día × 75%",
              earningAmount = amt,
              isNonSalarial = false,
              tributaIRPF = true,
            )
          )
          extraConceptsIrpfBase += amt
        }
      } else if (draft.medicalLeaveType == MedicalLeaveType.WORK_ACCIDENT) {
        val amt = round2(regBase * 0.75 * days75Inss)
        subsidySum += amt
        earnings.add(
          PayslipLineItem(
            code = "AT-75",
            name = "Subsidio Accidente Laboral / EP 75% (Mutua)",
            unitsLabel = "$days75Inss días",
            rateOrBaseLabel = "${formatEuro(regBase)}/día × 75%",
            earningAmount = amt,
            isNonSalarial = false,
            tributaIRPF = true,
          )
        )
        extraConceptsIrpfBase += amt
      }

      val complementAmount = if (complementPctSum > 0.0) {
        round2(regBase * (complementPctSum / 100.0))
      } else {
        0.0
      }
      if (complementAmount > 0.0) {
        earnings.add(
          PayslipLineItem(
            code = "IT-CMP",
            name = "Complemento empresa IT (hasta ${formatPct(complementTarget)}%)",
            unitsLabel = "$leaveDays días",
            rateOrBaseLabel = "B.R. ${formatEuro(regBase)}/día",
            earningAmount = complementAmount,
            isNonSalarial = false,
            tributaIRPF = true,
          )
        )
        extraConceptsIrpfBase += complementAmount
      }

      val itCotizacionBase = round2(regBase * leaveDays)
      medicalLeaveSummary = MedicalLeaveSummary(
        type = draft.medicalLeaveType,
        daysInMonth = leaveDays,
        priorDays = priorDays,
        regulatoryBaseDaily = regBase,
        isEstimatedBase = isEstimated,
        daysUnpaid = daysUnpaid,
        days60Empresa = days60Empresa,
        days60Inss = days60Inss,
        days75Inss = days75Inss,
        totalSubsidyAmount = round2(subsidySum),
        complementAmount = complementAmount,
        complementTargetPct = complementTarget,
        itCotizacionBase = itCotizacionBase,
      )
    }

    val totalDevengado = round2(earnings.sumOf { it.earningAmount })
    val totalNonSalarial = round2(nonSalarialTotal)
    val totalSalarial = round2(totalDevengado - totalNonSalarial)
    val baseCotizacion = if (medicalLeaveSummary != null) {
      val activeCotizable = round2(
        earnings
          .filterNot { it.code.startsWith("IT-") || it.code == "AT-75" || it.code == "C-MD" || it.code == "C-DC" }
          .sumOf { it.earningAmount }
      )
      round2(activeCotizable + medicalLeaveSummary.itCotizacionBase)
    } else {
      totalDevengado
    }
    val baseIrpf = round2(ordinaryIrpfBase + extraConceptsIrpfBase)

    deferredPercentDeductions.forEach { (concept, adj) ->
      val pctAmount = adj.overrideAmount ?: round2(totalDevengado * (concept.defaultAmount / 100.0))
      if (pctAmount > 0.0) {
        customDeductions.add(
          PayslipLineItem(
            code = concept.code,
            name = concept.name,
            unitsLabel = "${formatPct(concept.defaultAmount)}%",
            rateOrBaseLabel = formatEuro(totalDevengado),
            deductionAmount = pctAmount,
          )
        )
      }
    }

    val deductions = mutableListOf<PayslipLineItem>()
    val ccAmount = round2(baseCotizacion * (draft.contingenciasComunesPct / 100.0))
    if (draft.contingenciasComunesPct > 0.0 || ccAmount > 0.0) {
      deductions.add(
        PayslipLineItem(
          code = "SS-CC",
          name = "Contingencias Comunes",
          unitsLabel = "${formatPct(draft.contingenciasComunesPct)}%",
          rateOrBaseLabel = formatEuro(baseCotizacion),
          deductionAmount = ccAmount,
        )
      )
    }

    val desempleoAmount = round2(baseCotizacion * (draft.desempleoPct / 100.0))
    if (draft.desempleoPct > 0.0 || desempleoAmount > 0.0) {
      deductions.add(
        PayslipLineItem(
          code = "SS-DES",
          name = "Desempleo",
          unitsLabel = "${formatPct(draft.desempleoPct)}%",
          rateOrBaseLabel = formatEuro(baseCotizacion),
          deductionAmount = desempleoAmount,
        )
      )
    }

    val formacionAmount = round2(baseCotizacion * (draft.formacionPct / 100.0))
    if (draft.formacionPct > 0.0 || formacionAmount > 0.0) {
      deductions.add(
        PayslipLineItem(
          code = "SS-FP",
          name = "Formación Profesional",
          unitsLabel = "${formatPct(draft.formacionPct)}%",
          rateOrBaseLabel = formatEuro(baseCotizacion),
          deductionAmount = formacionAmount,
        )
      )
    }

    val totalCotizacionesWorker = round2(ccAmount + desempleoAmount + formacionAmount)

    val irpfAmount = round2(baseIrpf * (draft.irpfPct / 100.0))
    if (draft.irpfPct > 0.0 || irpfAmount > 0.0) {
      deductions.add(
        PayslipLineItem(
          code = "IRPF",
          name = "Retención I.R.P.F.",
          unitsLabel = "${formatPct(draft.irpfPct)}%",
          rateOrBaseLabel = formatEuro(baseIrpf),
          deductionAmount = irpfAmount,
        )
      )
    }

    deductions.addAll(customDeductions)

    val totalDeducciones = round2(deductions.sumOf { it.deductionAmount })
    val liquidoAPercibir = round2(totalDevengado - totalDeducciones)

    return CalculatedPayslip(
      workerName = draft.workerName.ifBlank { "Trabajador/a sin especificar" },
      category = category,
      periodLabel = "${monthNameEs(draft.periodMonth)} ${draft.periodYear}",
      workedDays = workedDays,
      seniorityYears = seniorityYears,
      seniorityDescription = seniority.description,
      dailySummary = dailySummary,
      extraPaysProrated = if (category.unitType == "DAILY_LV") true else draft.extraPaysProrated,
      irpfPct = draft.irpfPct,
      earningLines = earnings,
      deductionLines = deductions,
      totalSalarial = totalSalarial,
      totalNonSalarial = totalNonSalarial,
      totalDevengado = totalDevengado,
      baseCotizacion = baseCotizacion,
      baseIrpf = baseIrpf,
      totalCotizacionesWorker = totalCotizacionesWorker,
      irpfAmount = irpfAmount,
      totalDeducciones = totalDeducciones,
      liquidoAPercibir = liquidoAPercibir,
      medicalLeaveSummary = medicalLeaveSummary,
    )
  }

  private fun periodLabel(periodYears: Int, count: Int): String = when (periodYears) {
    3 -> if (count == 1) "1 trienio" else "$count trienios"
    5 -> if (count == 1) "1 quinquenio" else "$count quinquenios"
    1 -> if (count == 1) "1 anualidad" else "$count anualidades"
    else -> "$count tramos (${periodYears}a)"
  }

  private fun formatPct(value: Double): String {
    val rounded = round2(value)
    return if (rounded % 1.0 == 0.0) {
      rounded.toInt().toString()
    } else {
      String.format(java.util.Locale.GERMAN, "%.2f", rounded)
    }
  }

  private fun formatUnits(value: Double): String {
    val rounded = round2(value)
    return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString().replace('.', ',')
  }

  fun round2(value: Double): Double = (value * 100.0).roundToInt() / 100.0
}
