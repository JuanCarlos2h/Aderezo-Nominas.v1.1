package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.PayrollConceptEntity
import com.example.domain.ConceptCalcMode
import com.example.domain.ConceptKind
import com.example.domain.formatEuro
import com.example.ui.components.DecimalNumberField
import com.example.ui.components.LedgerCard
import com.example.ui.components.SectionHeaderRow
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoAmountMedium

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ConceptsAndCompanyScreen(
  concepts: List<PayrollConceptEntity>,
  onSaveConcept: (PayrollConceptEntity) -> Unit,
  onDeleteConcept: (PayrollConceptEntity) -> Unit,
  modifier: Modifier = Modifier,
) {
  var editingConcept by remember { mutableStateOf<PayrollConceptEntity?>(null) }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    floatingActionButton = {
      FloatingActionButton(
        onClick = {
          editingConcept = PayrollConceptEntity(
            code = "C0${concepts.size + 1}",
            name = "",
            kind = ConceptKind.EARNING_SALARIAL.code,
            calcMode = ConceptCalcMode.FIXED.code,
            defaultAmount = 50.0,
            defaultUnits = 1.0,
          )
        },
        modifier = Modifier.testTag("add_concept_fab"),
      ) {
        Icon(Icons.Default.Add, contentDescription = "Añadir concepto")
      }
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        LedgerCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)) {
          SectionHeaderRow(
            icon = Icons.AutoMirrored.Filled.ReceiptLong,
            title = "Conceptos de Nómina Guardados",
            subtitle = "Pluses, horas extra, dietas o deducciones guardados en este teléfono",
          )
        }
      }

      items(concepts, key = { it.id }) { concept ->
        val kind = ConceptKind.fromCode(concept.kind)
        val mode = ConceptCalcMode.fromCode(concept.calcMode)
        val isDeduction = kind == ConceptKind.DEDUCTION_FIXED || kind == ConceptKind.DEDUCTION_PERCENT

        LedgerCard {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                StatusBadge(
                  text = concept.code,
                  containerColor = MaterialTheme.colorScheme.primaryContainer,
                  contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                StatusBadge(
                  text = kind.label,
                  containerColor = if (isDeduction) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                  contentColor = if (isDeduction) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                )
              }
              Spacer(modifier = Modifier.height(6.dp))
              Text(concept.name, style = MaterialTheme.typography.titleMedium)
              Text(
                text = mode.label +
                  (if (!isDeduction) if (concept.tributaIRPF) " · Tributa IRPF" else " · Exento IRPF" else ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Row {
              IconButton(onClick = { editingConcept = concept }) {
                Icon(Icons.Default.Edit, contentDescription = "Editar concepto")
              }
              IconButton(onClick = { onDeleteConcept(concept) }) {
                Icon(
                  Icons.Default.DeleteOutline,
                  contentDescription = "Eliminar concepto",
                  tint = MaterialTheme.colorScheme.error,
                )
              }
            }
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = if (concept.activeByDefault) "Activo por defecto" else "Opcional en cálculo",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            val valDisplay = when {
              mode == ConceptCalcMode.PERCENT_OF_BASE || kind == ConceptKind.DEDUCTION_PERCENT -> "${concept.defaultAmount}%"
              mode == ConceptCalcMode.PER_UNIT -> "${formatEuro(concept.defaultAmount)} / ud"
              else -> formatEuro(concept.defaultAmount)
            }
            Text(valDisplay, style = MonoAmountMedium, color = MaterialTheme.colorScheme.primary)
          }
        }
      }

      item { Spacer(modifier = Modifier.height(72.dp)) }
    }
  }

  val conceptToEdit = editingConcept
  if (conceptToEdit != null) {
    ConceptEditorSheet(
      initial = conceptToEdit,
      onDismiss = { editingConcept = null },
      onSave = { saved ->
        onSaveConcept(saved)
        editingConcept = null
      },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConceptEditorSheet(
  initial: PayrollConceptEntity,
  onDismiss: () -> Unit,
  onSave: (PayrollConceptEntity) -> Unit,
) {
  var code by remember { mutableStateOf(initial.code) }
  var name by remember { mutableStateOf(initial.name) }
  var kind by remember { mutableStateOf(ConceptKind.fromCode(initial.kind)) }
  var calcMode by remember { mutableStateOf(ConceptCalcMode.fromCode(initial.calcMode)) }
  var defaultAmountText by remember { mutableStateOf(initial.defaultAmount.toString()) }
  var defaultUnitsText by remember { mutableStateOf(initial.defaultUnits.toString()) }
  var tributaIRPF by remember { mutableStateOf(initial.tributaIRPF) }
  var activeByDefault by remember { mutableStateOf(initial.activeByDefault) }

  ModalBottomSheet(onDismissRequest = onDismiss) {
    LazyColumn(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
      contentPadding = PaddingValues(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Text(
          text = if (initial.id == 0L) "Nuevo Concepto" else "Editar Concepto",
          style = MaterialTheme.typography.titleLarge,
        )
      }
      item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = code,
            onValueChange = { code = it },
            label = { Text("Código") },
            singleLine = true,
            modifier = Modifier.weight(0.35f),
          )
          OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Nombre del concepto") },
            singleLine = true,
            modifier = Modifier.weight(0.65f),
          )
        }
      }
      item {
        Text("Tipo de concepto", style = MaterialTheme.typography.titleSmall)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          ConceptKind.entries.forEach { k ->
            FilterChip(
              selected = kind == k,
              onClick = {
                kind = k
                tributaIRPF = k == ConceptKind.EARNING_SALARIAL
              },
              label = { Text(k.label) },
            )
          }
        }
      }
      if (kind != ConceptKind.DEDUCTION_PERCENT) {
        item {
          Text("Modo de cálculo", style = MaterialTheme.typography.titleSmall)
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ConceptCalcMode.entries.forEach { m ->
              FilterChip(
                selected = calcMode == m,
                onClick = { calcMode = m },
                label = { Text(m.label) },
              )
            }
          }
        }
      }
      item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          val amountLabel = when {
            kind == ConceptKind.DEDUCTION_PERCENT || calcMode == ConceptCalcMode.PERCENT_OF_BASE -> "Porcentaje (%)"
            calcMode == ConceptCalcMode.PER_UNIT -> "Importe por unidad (€)"
            else -> "Importe mensual (€)"
          }
          DecimalNumberField(
            value = defaultAmountText,
            onValueChange = { defaultAmountText = it },
            label = amountLabel,
            modifier = Modifier.weight(1f),
          )
          if (calcMode == ConceptCalcMode.PER_UNIT) {
            DecimalNumberField(
              value = defaultUnitsText,
              onValueChange = { defaultUnitsText = it },
              label = "Unidades base",
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
      if (kind == ConceptKind.EARNING_SALARIAL || kind == ConceptKind.EARNING_NON_SALARIAL) {
        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("Tributa a IRPF", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = tributaIRPF, onCheckedChange = { tributaIRPF = it })
          }
        }
      }
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Activar por defecto al calcular", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
          Switch(checked = activeByDefault, onCheckedChange = { activeByDefault = it })
        }
      }
      item {
        Button(
          onClick = {
            onSave(
              initial.copy(
                code = code.ifBlank { "CON" }.trim(),
                name = name.trim(),
                kind = kind.code,
                calcMode = if (kind == ConceptKind.DEDUCTION_PERCENT) ConceptCalcMode.FIXED.code else calcMode.code,
                defaultAmount = defaultAmountText.toDoubleOrNull() ?: 0.0,
                defaultUnits = defaultUnitsText.toDoubleOrNull() ?: 1.0,
                cotizaSS = kind == ConceptKind.EARNING_SALARIAL,
                tributaIRPF = tributaIRPF,
                activeByDefault = activeByDefault,
              )
            )
          },
          enabled = name.isNotBlank(),
          modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("save_concept_button"),
        ) {
          Text("Guardar concepto en local")
        }
      }
    }
  }
}
