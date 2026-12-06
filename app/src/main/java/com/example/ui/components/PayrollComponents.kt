package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.CalculatedPayslip
import com.example.domain.MedicalLeaveType
import com.example.domain.formatEuro
import com.example.ui.theme.MonoAmountLarge
import com.example.ui.theme.MonoAmountMedium
import com.example.ui.theme.MonoAmountSmall

@Composable
fun LedgerCard(
  modifier: Modifier = Modifier,
  containerColor: Color = MaterialTheme.colorScheme.surface,
  borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
  content: @Composable ColumnScope.() -> Unit,
) {
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    color = containerColor,
    border = BorderStroke(1.dp, borderColor),
    tonalElevation = 1.dp,
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
      content = content,
    )
  }
}

@Composable
fun SectionHeaderRow(
  icon: ImageVector,
  title: String,
  subtitle: String? = null,
  trailing: @Composable (() -> Unit)? = null,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(
      modifier = Modifier.weight(1f),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier = Modifier
          .size(34.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(18.dp),
        )
      }
      Spacer(modifier = Modifier.width(12.dp))
      Column {
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        if (!subtitle.isNullOrBlank()) {
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
    if (trailing != null) {
      Spacer(modifier = Modifier.width(8.dp))
      trailing()
    }
  }
}

@Composable
fun StatusBadge(
  text: String,
  containerColor: Color,
  contentColor: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(8.dp),
    color = containerColor,
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      color = contentColor,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
    )
  }
}

@Composable
fun DecimalNumberField(
  value: String,
  onValueChange: (String) -> Unit,
  label: String,
  modifier: Modifier = Modifier,
  suffix: String? = null,
  isInteger: Boolean = false,
) {
  OutlinedTextField(
    value = value,
    onValueChange = { raw ->
      val filtered = if (isInteger) {
        raw.filter { it.isDigit() }
      } else {
        raw.replace(',', '.').filterIndexed { index, ch ->
          ch.isDigit() || (ch == '.' && raw.replace(',', '.').indexOf('.') == index)
        }
      }
      onValueChange(filtered)
    },
    label = { Text(label) },
    suffix = suffix?.let { { Text(it) } },
    singleLine = true,
    keyboardOptions = KeyboardOptions(
      keyboardType = if (isInteger) KeyboardType.Number else KeyboardType.Decimal,
    ),
    modifier = modifier,
  )
}

@Composable
fun BoundDecimalField(
  numericValue: Double?,
  onNumericValueChange: (Double?) -> Unit,
  label: String,
  modifier: Modifier = Modifier,
  suffix: String? = null,
  allowBlank: Boolean = false,
  minValue: Double = 0.0,
  maxValue: Double = Double.MAX_VALUE,
) {
  fun formatInitial(v: Double?): String = when {
    v == null -> ""
    v % 1.0 == 0.0 -> v.toInt().toString()
    else -> v.toString()
  }

  var text by remember { mutableStateOf(formatInitial(numericValue)) }

  LaunchedEffect(numericValue) {
    val parsed = text.toDoubleOrNull()
    val matches = if (numericValue == null) {
      text.isBlank()
    } else {
      parsed != null && kotlin.math.abs(parsed - numericValue) < 0.0001
    }
    if (!matches && !(text.isBlank() && !allowBlank && numericValue == 0.0)) {
      text = formatInitial(numericValue)
    }
  }

  DecimalNumberField(
    value = text,
    onValueChange = { raw ->
      text = raw
      if (raw.isBlank()) {
        onNumericValueChange(if (allowBlank) null else 0.0)
      } else {
        raw.toDoubleOrNull()?.let { v ->
          onNumericValueChange(v.coerceIn(minValue, maxValue))
        }
      }
    },
    label = label,
    suffix = suffix,
    modifier = modifier,
  )
}

@Composable
fun PayslipBreakdownCard(
  payslip: CalculatedPayslip,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Net Pay Highlight Banner
    Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = MaterialTheme.shapes.medium,
      color = MaterialTheme.colorScheme.secondaryContainer,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
    ) {
      Column(modifier = Modifier.padding(16.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
              text = "LÍQUIDO A PERCIBIR (NETO)",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              fontWeight = FontWeight.Bold,
            )
            val periodSubtitle = if (payslip.medicalLeaveSummary != null) {
              "${payslip.periodLabel} · ${payslip.workedDays} días act. · ${payslip.medicalLeaveSummary.daysInMonth} días IT"
            } else {
              "${payslip.periodLabel} · ${payslip.workedDays} días"
            }
            Text(
              text = periodSubtitle,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
            )
          }
          Text(
            text = formatEuro(payslip.liquidoAPercibir),
            style = MonoAmountLarge,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
          )
        }
        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f))
        Spacer(modifier = Modifier.height(10.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          SummaryMetric(label = "Total Bruto", value = formatEuro(payslip.totalDevengado), modifier = Modifier.weight(1f))
          SummaryMetric(label = "Base IRPF", value = formatEuro(payslip.baseIrpf), modifier = Modifier.weight(1f))
          SummaryMetric(label = "Deducciones", value = "-${formatEuro(payslip.totalDeducciones)}", modifier = Modifier.weight(1f))
        }
        if (payslip.medicalLeaveSummary != null || kotlin.math.abs(payslip.baseCotizacion - payslip.totalDevengado) > 0.009) {
          Spacer(modifier = Modifier.height(8.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            SummaryMetric(
              label = "Base Cotiz. SS",
              value = formatEuro(payslip.baseCotizacion),
              modifier = Modifier.weight(1f),
            )
            val itSummary = payslip.medicalLeaveSummary
            if (itSummary != null) {
              SummaryMetric(
                label = "B.R. Diaria IT",
                value = "${formatEuro(itSummary.regulatoryBaseDaily)}/día",
                modifier = Modifier.weight(1f),
              )
              SummaryMetric(
                label = "Subsidio IT/AT",
                value = formatEuro(itSummary.totalSubsidyAmount + itSummary.complementAmount),
                modifier = Modifier.weight(1f),
              )
            }
          }
        }
      }
    }

    val medicalSummary = payslip.medicalLeaveSummary
    if (medicalSummary != null) {
      LedgerCard(
        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
        borderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
              text = medicalSummary.type.label,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            val priorLabel = if (medicalSummary.priorDays > 0) " · ${medicalSummary.priorDays} días previos" else ""
            Text(
              text = "${medicalSummary.daysInMonth} días de baja en el mes$priorLabel",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          StatusBadge(
            text = if (medicalSummary.isEstimatedBase) "B.R. estimada" else "B.R. manual",
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
          )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        val trancheParts = buildList {
          if (medicalSummary.type == MedicalLeaveType.COMMON_ILLNESS) {
            if (medicalSummary.daysUnpaid > 0) add("Días 1–3 (0%): ${medicalSummary.daysUnpaid}d")
            if (medicalSummary.days60Empresa > 0) add("Días 4–15 (60% Emp.): ${medicalSummary.days60Empresa}d")
            if (medicalSummary.days60Inss > 0) add("Días 16–20 (60% INSS): ${medicalSummary.days60Inss}d")
            if (medicalSummary.days75Inss > 0) add("Día 21+ (75% INSS): ${medicalSummary.days75Inss}d")
          } else {
            add("Subsidio 75% Mutua: ${medicalSummary.days75Inss}d")
          }
        }
        Text(
          text = trancheParts.joinToString(" · "),
          style = MaterialTheme.typography.bodySmall,
          fontWeight = FontWeight.Medium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = "B.R. diaria: ${formatEuro(medicalSummary.regulatoryBaseDaily)}/día · Base cotiz. IT (100%): ${formatEuro(medicalSummary.itCotizacionBase)} · Base SS total: ${formatEuro(payslip.baseCotizacion)}",
          style = MonoAmountSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = "Convenio Aderezo 2023–2027: Reserva de puesto en IT (Art. 26); Fijo Discontinuo mantiene alta/llamamiento (Art. 19); Prima Convenio solo en días trabajados (Art. 37).",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    // I. Devengos
    LedgerCard {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "I. Devengos",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.primary,
        )
        Text(
          text = formatEuro(payslip.totalDevengado),
          style = MonoAmountMedium,
          color = MaterialTheme.colorScheme.secondary,
        )
      }
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      payslip.earningLines.forEach { line ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.Top,
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
              text = line.name,
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium,
            )
            Text(
              text = "${line.code} · ${line.unitsLabel} (${line.rateOrBaseLabel})",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Text(
            text = formatEuro(line.earningAmount),
            style = MonoAmountSmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
      }
    }

    // II. Deducciones
    LedgerCard {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "II. Deducciones",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.primary,
        )
        Text(
          text = "-${formatEuro(payslip.totalDeducciones)}",
          style = MonoAmountMedium,
          color = MaterialTheme.colorScheme.error,
        )
      }
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      if (payslip.deductionLines.isEmpty()) {
        Text(
          text = "Sin deducciones aplicadas",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        payslip.deductionLines.forEach { line ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
              Text(
                text = line.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
              )
              Text(
                text = "${line.unitsLabel} sobre ${line.rateOrBaseLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Text(
              text = "-${formatEuro(line.deductionAmount)}",
              style = MonoAmountSmall,
              color = MaterialTheme.colorScheme.error,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun SummaryMetric(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f),
    )
    Text(
      text = value,
      style = MonoAmountSmall,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.onSecondaryContainer,
    )
  }
}
