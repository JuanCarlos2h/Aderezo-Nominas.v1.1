package com.example.ui

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.ParsedTableResult
import com.example.data.local.SalaryCategoryEntity
import com.example.data.local.SeniorityBracketEntity
import com.example.data.local.TableAttachmentParser
import com.example.domain.PayrollCalculator
import com.example.domain.RegimeCatalog
import com.example.domain.SeniorityRuleType
import com.example.domain.TableRegime
import com.example.domain.formatEuro
import com.example.ui.components.DecimalNumberField
import com.example.ui.components.LedgerCard
import com.example.ui.components.SectionHeaderRow
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoAmountMedium
import com.example.ui.theme.MonoAmountSmall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SalaryTablesScreen(
  categories: List<SalaryCategoryEntity>,
  brackets: List<SeniorityBracketEntity>,
  onSaveCategory: (SalaryCategoryEntity) -> Unit,
  onDeleteCategory: (SalaryCategoryEntity) -> Unit,
  onCopyTableWithRaise: (sourceYear: Int, sourceRegime: String, targetYear: Int, targetRegime: String, raisePercent: Double) -> Unit,
  onDeleteTable: (year: Int, regime: String) -> Unit,
  onRestoreOfficialTables: () -> Unit,
  onImportCategories: (rawText: String, replaceExisting: Boolean, targetYear: Int, targetRegime: String, defaultUnitType: String) -> Unit,
  onImportCategoriesFromUri: (contentResolver: ContentResolver, uri: Uri, replaceExisting: Boolean, targetYear: Int, targetRegime: String, defaultUnitType: String, onDone: (Boolean) -> Unit) -> Unit,
  onNotify: (String) -> Unit,
  tablesReadOnly: Boolean = true,
  lockMessage: String = "Las tablas salariales están bloqueadas por el administrador para evitar modificaciones.",
  modifier: Modifier = Modifier,
) {
  val availableYears = remember(categories) {
    categories.map { it.tableYear }.distinct().sorted().ifEmpty { listOf(2023, 2024, 2025, 2026, 2027) }
  }
  val availableRegimes = remember(categories) {
    val defaults = listOf(TableRegime.FIJO_DISCONTINUO.code, TableRegime.CONTRATO.code, TableRegime.FIJO_INDEFINIDO.code)
    val extras = categories.map { it.regime }.distinct().filter { it !in defaults }
    defaults + extras
  }

  var selectedYear by remember { mutableIntStateOf(2026) }
  var selectedRegimeCode by remember { mutableStateOf(TableRegime.FIJO_DISCONTINUO.code) }

  LaunchedEffect(availableYears) {
    if (selectedYear !in availableYears && availableYears.isNotEmpty()) {
      selectedYear = availableYears.first()
    }
  }
  LaunchedEffect(availableRegimes) {
    if (selectedRegimeCode !in availableRegimes && availableRegimes.isNotEmpty()) {
      selectedRegimeCode = availableRegimes.first()
    }
  }

  var editingCategory by remember { mutableStateOf<SalaryCategoryEntity?>(null) }
  var showAttachSheet by remember { mutableStateOf(false) }
  var showCopyRaiseDialog by remember { mutableStateOf(false) }
  var showRestoreConfirm by remember { mutableStateOf(false) }
  var showDeleteTableConfirm by remember { mutableStateOf(false) }

  val filteredCategories = remember(categories, selectedYear, selectedRegimeCode) {
    categories.filter { it.tableYear == selectedYear && it.regime == selectedRegimeCode }
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    floatingActionButton = {
      if (!tablesReadOnly) {
        FloatingActionButton(
          onClick = {
            val defaultUnit = RegimeCatalog.defaultUnitType(selectedRegimeCode)
            editingCategory = SalaryCategoryEntity(
              code = if (selectedRegimeCode == TableRegime.CONTRATO.code) "CT-${filteredCategories.size + 1}" else if (defaultUnit == "DAILY_LV") "FD-${filteredCategories.size + 1}" else "CAT-${filteredCategories.size + 1}",
              name = "",
              regime = selectedRegimeCode,
              tableYear = selectedYear,
              unitType = defaultUnit,
              baseSalary = if (defaultUnit == "DAILY_LV") 34.87 else 1100.0,
              sundaysAmount = if (defaultUnit == "DAILY_LV") 6.06 else 0.0,
              holidaysAmount = if (defaultUnit == "DAILY_LV") 1.63 else 0.0,
              extraPaysDailyAmount = if (defaultUnit == "DAILY_LV") 7.00 else 0.0,
              benefitsPct = 10.0,
              plusConvenio = if (defaultUnit == "DAILY_LV") 10.48 else 300.0,
              includeSaturdayFifth = defaultUnit == "DAILY_LV",
              seniorityType = SeniorityRuleType.CONVENIO_4_3.code,
              seniorityPeriodYears = 4,
              sortOrder = filteredCategories.size + 1,
            )
          },
          modifier = Modifier.testTag("add_category_fab"),
        ) {
          Icon(Icons.Default.Add, contentDescription = "Añadir categoría")
        }
      }
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        LedgerCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)) {
          SectionHeaderRow(
            icon = if (tablesReadOnly) Icons.Default.Lock else Icons.Default.Layers,
            title = if (tablesReadOnly) "Tablas Salariales (Bloqueadas)" else "Tablas Salariales",
            subtitle = "${availableYears.size} años · ${availableRegimes.size} tablas oficiales del Convenio",
            trailing = {
              if (!tablesReadOnly) {
                IconButton(onClick = { showRestoreConfirm = true }) {
                  Icon(Icons.Default.Restore, contentDescription = "Restaurar tablas oficiales")
                }
              }
            },
          )

          Text("Año", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            availableYears.forEach { year ->
              FilterChip(
                selected = selectedYear == year,
                onClick = { selectedYear = year },
                label = { Text("$year") },
              )
            }
          }

          Text("Tabla / Convenio", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            availableRegimes.forEach { regimeCode ->
              FilterChip(
                selected = selectedRegimeCode == regimeCode,
                onClick = { selectedRegimeCode = regimeCode },
                label = { Text(RegimeCatalog.shortLabel(regimeCode)) },
              )
            }
          }

          if (tablesReadOnly) {
            Surface(
              color = MaterialTheme.colorScheme.secondaryContainer,
              shape = MaterialTheme.shapes.small,
              modifier = Modifier.fillMaxWidth().testTag("tables_locked_banner"),
            ) {
              Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  Icons.Default.Lock,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSecondaryContainer,
                  modifier = Modifier.size(18.dp),
                )
                Text(
                  text = lockMessage,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSecondaryContainer,
                  modifier = Modifier.weight(1f),
                )
              }
            }
          } else {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = { showAttachSheet = true },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("attach_table_button"),
              ) {
                Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Adjuntar tabla")
              }
              FilledTonalButton(
                onClick = { showCopyRaiseDialog = true },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("copy_raise_table_button"),
              ) {
                Icon(Icons.AutoMirrored.Filled.TrendingUp, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Copiar / Subida")
              }
            }

            if (filteredCategories.isNotEmpty()) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "${filteredCategories.size} categorías en ${RegimeCatalog.shortLabel(selectedRegimeCode)} ($selectedYear)",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(onClick = { showDeleteTableConfirm = true }) {
                  Icon(
                    Icons.Default.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.error,
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("Borrar tabla", color = MaterialTheme.colorScheme.error)
                }
              }
            }
          }
        }
      }

      if (filteredCategories.isEmpty()) {
        item {
          LedgerCard {
            Text(
              text = "No hay categorías en «${RegimeCatalog.shortLabel(selectedRegimeCode)}» para el año $selectedYear.",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium,
            )
            Text(
              text = if (tablesReadOnly) {
                "Las tablas están bloqueadas en modo solo lectura por el administrador."
              } else {
                "Pulsa «Adjuntar tabla» para importar un archivo Excel (.xlsx), CSV o texto, o «+» para crear una categoría manual."
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      items(filteredCategories, key = { it.id }) { category ->
        LedgerCard {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                StatusBadge(
                  text = category.code,
                  containerColor = MaterialTheme.colorScheme.primaryContainer,
                  contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                StatusBadge(
                  text = category.tableYear.toString(),
                  containerColor = MaterialTheme.colorScheme.secondaryContainer,
                  contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                if (category.hasAprilOctoberExtras) {
                  StatusBadge(
                    text = "Abril y Octubre",
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                  )
                }
              }
              Spacer(modifier = Modifier.height(6.dp))
              Text(category.name, style = MaterialTheme.typography.titleMedium)
              if (category.notes.isNotBlank()) {
                Text(
                  text = category.notes,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            if (!tablesReadOnly) {
              Row {
                IconButton(onClick = { editingCategory = category }) {
                  Icon(Icons.Default.Edit, contentDescription = "Editar categoría")
                }
                IconButton(onClick = { onDeleteCategory(category) }) {
                  Icon(
                    Icons.Default.DeleteOutline,
                    contentDescription = "Eliminar categoría",
                    tint = MaterialTheme.colorScheme.error,
                  )
                }
              }
            }
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

          if (category.unitType == "DAILY_LV") {
            val d0 = PayrollCalculator.computeDailyBreakdown(category, 0.0)
            val d5 = PayrollCalculator.computeDailyBreakdown(category, 5.0)
            val d10 = PayrollCalculator.computeDailyBreakdown(category, 10.0)
            Text(
              text = "Base: ${formatEuro(d0.salarioBase)} · Dom: ${formatEuro(d0.domingos)} · Fest: ${formatEuro(d0.festivos)} · P.Pagas: ${formatEuro(d0.ppPagasExtras)} · P.Conv: ${formatEuro(d0.pConvenio)}",
              style = MonoAmountSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("0% Ant. (Día)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formatEuro(d0.salarioDiaTotal), style = MonoAmountMedium, color = MaterialTheme.colorScheme.primary)
              }
              Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("5% Ant. (Día)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formatEuro(d5.salarioDiaTotal), style = MonoAmountMedium, color = MaterialTheme.colorScheme.primary)
              }
              Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text("10% Ant. (Día)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formatEuro(d10.salarioDiaTotal), style = MonoAmountMedium, color = MaterialTheme.colorScheme.secondary)
              }
            }
          } else {
            val unitSuffix = if (category.unitType == "DAILY_NATURAL") "/día" else "/mes"
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("Base ($unitSuffix)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formatEuro(category.baseSalary), style = MonoAmountMedium, color = MaterialTheme.colorScheme.primary)
              }
              Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Benef. (${category.benefitsPct.toInt()}%)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formatEuro(PayrollCalculator.round2(category.baseSalary * category.benefitsPct / 100.0)), style = MonoAmountMedium)
              }
              Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text("Prima ($unitSuffix)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formatEuro(category.plusConvenio), style = MonoAmountMedium)
              }
            }
          }
        }
      }

      item { Spacer(modifier = Modifier.height(72.dp)) }
    }
  }

  val catToEdit = editingCategory
  if (catToEdit != null && !tablesReadOnly) {
    CategoryEditorSheet(
      initial = catToEdit,
      onDismiss = { editingCategory = null },
      onSave = { saved ->
        onSaveCategory(saved)
        editingCategory = null
      },
    )
  }

  if (showCopyRaiseDialog) {
    CopyOrRaiseTableDialog(
      sourceYear = selectedYear,
      sourceRegimeCode = selectedRegimeCode,
      availableRegimes = availableRegimes,
      onDismiss = { showCopyRaiseDialog = false },
      onConfirm = { targetYear, targetRegime, pct ->
        onCopyTableWithRaise(selectedYear, selectedRegimeCode, targetYear, targetRegime, pct)
        selectedYear = targetYear
        selectedRegimeCode = targetRegime
        showCopyRaiseDialog = false
      },
    )
  }

  if (showAttachSheet) {
    AttachTableSheet(
      initialYear = selectedYear,
      initialRegimeCode = selectedRegimeCode,
      availableRegimes = availableRegimes,
      onDismiss = { showAttachSheet = false },
      onImportCategories = { text, replace, year, regime, unitType ->
        onImportCategories(text, replace, year, regime, unitType)
        selectedYear = year
        selectedRegimeCode = regime
        showAttachSheet = false
      },
      onImportUriConfirmed = { contentResolver, uri, replace, year, regime, unitType ->
        onImportCategoriesFromUri(contentResolver, uri, replace, year, regime, unitType) { success ->
          if (success) {
            selectedYear = year
            selectedRegimeCode = regime
            showAttachSheet = false
          }
        }
      },
      onNotify = onNotify,
    )
  }

  if (showRestoreConfirm) {
    AlertDialog(
      onDismissRequest = { showRestoreConfirm = false },
      title = { Text("Restaurar tablas oficiales") },
      text = {
        Text("Se restaurarán las tablas oficiales del Convenio 2023–2027 y se eliminarán las tablas adicionales o cambios manuales.")
      },
      confirmButton = {
        Button(onClick = {
          onRestoreOfficialTables()
          selectedYear = 2026
          selectedRegimeCode = TableRegime.FIJO_DISCONTINUO.code
          showRestoreConfirm = false
        }) {
          Text("Restaurar")
        }
      },
      dismissButton = {
        TextButton(onClick = { showRestoreConfirm = false }) { Text("Cancelar") }
      },
    )
  }

  if (showDeleteTableConfirm) {
    AlertDialog(
      onDismissRequest = { showDeleteTableConfirm = false },
      title = { Text("Eliminar tabla") },
      text = {
        Text("¿Seguro que quieres borrar todas las categorías de «${RegimeCatalog.shortLabel(selectedRegimeCode)}» ($selectedYear)?")
      },
      confirmButton = {
        Button(
          onClick = {
            onDeleteTable(selectedYear, selectedRegimeCode)
            showDeleteTableConfirm = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        ) {
          Text("Eliminar")
        }
      },
      dismissButton = {
        TextButton(onClick = { showDeleteTableConfirm = false }) { Text("Cancelar") }
      },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CopyOrRaiseTableDialog(
  sourceYear: Int,
  sourceRegimeCode: String,
  availableRegimes: List<String>,
  onDismiss: () -> Unit,
  onConfirm: (targetYear: Int, targetRegime: String, raisePct: Double) -> Unit,
) {
  var targetYearText by remember { mutableStateOf((sourceYear + 1).toString()) }
  var pctText by remember { mutableStateOf("3.0") }
  var useCustomName by remember { mutableStateOf(false) }
  var selectedTargetRegime by remember { mutableStateOf(sourceRegimeCode) }
  var customRegimeName by remember { mutableStateOf("") }

  val resolvedTargetRegime = if (useCustomName) customRegimeName.trim() else selectedTargetRegime
  val targetYear = targetYearText.toIntOrNull()

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Copiar o subir tabla") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          "Origen: ${RegimeCatalog.shortLabel(sourceRegimeCode)} ($sourceYear). Indica el año destino, nombre de tabla y el % de incremento (usa 0 para copiar sin cambios).",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          DecimalNumberField(
            value = targetYearText,
            onValueChange = { targetYearText = it },
            label = "Año destino",
            isInteger = true,
            modifier = Modifier.weight(1f),
          )
          DecimalNumberField(
            value = pctText,
            onValueChange = { pctText = it },
            label = "Subida %",
            suffix = "%",
            modifier = Modifier.weight(1f),
          )
        }
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          availableRegimes.forEach { code ->
            FilterChip(
              selected = !useCustomName && selectedTargetRegime == code,
              onClick = {
                useCustomName = false
                selectedTargetRegime = code
              },
              label = { Text(RegimeCatalog.shortLabel(code)) },
            )
          }
          FilterChip(
            selected = useCustomName,
            onClick = { useCustomName = true },
            label = { Text("+ Otra tabla") },
          )
        }
        if (useCustomName) {
          OutlinedTextField(
            value = customRegimeName,
            onValueChange = { customRegimeName = it },
            label = { Text("Nombre de la nueva tabla") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val y = targetYear ?: (sourceYear + 1)
          onConfirm(y, resolvedTargetRegime.ifBlank { sourceRegimeCode }, pctText.toDoubleOrNull() ?: 0.0)
        },
        enabled = targetYear != null && targetYear in 2000..2099 && (!useCustomName || customRegimeName.isNotBlank()),
      ) {
        Text("Guardar tabla")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AttachTableSheet(
  initialYear: Int,
  initialRegimeCode: String,
  availableRegimes: List<String>,
  onDismiss: () -> Unit,
  onImportCategories: (String, Boolean, Int, String, String) -> Unit,
  onImportUriConfirmed: (ContentResolver, Uri, Boolean, Int, String, String) -> Unit,
  onNotify: (String) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var sourceTab by remember { mutableIntStateOf(0) } // 0 = Archivo, 1 = Pegar texto
  var yearText by remember { mutableStateOf(initialYear.toString()) }
  var useNewTableName by remember { mutableStateOf(false) }
  var selectedRegimeCode by remember { mutableStateOf(initialRegimeCode) }
  var newTableName by remember { mutableStateOf("") }
  var defaultUnitType by remember { mutableStateOf(RegimeCatalog.defaultUnitType(initialRegimeCode)) }
  var replaceExisting by remember { mutableStateOf(false) }

  var selectedFileUri by remember { mutableStateOf<Uri?>(null) }
  var selectedFileName by remember { mutableStateOf<String?>(null) }
  var previewResult by remember { mutableStateOf<Result<ParsedTableResult>?>(null) }
  var rawText by remember {
    mutableStateOf(TableAttachmentParser.buildTemplateCsv(defaultUnitType))
  }

  val targetYear = yearText.toIntOrNull()?.coerceIn(2000, 2099) ?: initialYear
  val targetRegime = if (useNewTableName) newTableName.trim() else selectedRegimeCode

  fun refreshFilePreview(uri: Uri, name: String?) {
    scope.launch {
      val parsed = withContext(Dispatchers.IO) {
        runCatching {
          context.contentResolver.openInputStream(uri)?.use { stream ->
            TableAttachmentParser.parseStream(
              inputStream = stream,
              fileName = name,
              targetYear = targetYear,
              targetRegime = targetRegime.ifBlank { TableRegime.FIJO_DISCONTINUO.code },
              defaultUnitType = defaultUnitType,
            ).getOrThrow()
          } ?: error("No se pudo abrir el archivo.")
        }
      }
      previewResult = parsed
    }
  }

  LaunchedEffect(selectedFileUri, defaultUnitType, targetYear, targetRegime) {
    val uri = selectedFileUri
    if (uri != null) {
      refreshFilePreview(uri, selectedFileName)
    }
  }

  val openDocumentLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) {
      selectedFileUri = uri
      val name = resolveUriDisplayName(context.contentResolver, uri)
      selectedFileName = name
      refreshFilePreview(uri, name)
    }
  }

  val saveExcelTemplateLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
  ) { uri ->
    if (uri != null) {
      scope.launch {
        runCatching {
          withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri)?.use { out ->
              TableAttachmentParser.writeTemplateXlsx(out, defaultUnitType)
            } ?: error("No se pudo escribir la plantilla")
          }
        }.onSuccess {
          onNotify("Plantilla Excel guardada. Rellénala y vuelve a adjuntarla aquí.")
        }.onFailure {
          onNotify("No se pudo guardar la plantilla Excel.")
        }
      }
    }
  }

  val saveCsvTemplateLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("text/csv")
  ) { uri ->
    if (uri != null) {
      scope.launch {
        runCatching {
          withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri)?.use { out ->
              out.write(TableAttachmentParser.buildTemplateCsv(defaultUnitType).toByteArray(StandardCharsets.UTF_8))
            } ?: error("No se pudo escribir la plantilla")
          }
        }.onSuccess {
          onNotify("Plantilla CSV guardada.")
        }.onFailure {
          onNotify("No se pudo guardar la plantilla CSV.")
        }
      }
    }
  }

  ModalBottomSheet(onDismissRequest = onDismiss) {
    LazyColumn(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
      contentPadding = PaddingValues(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Text("Adjuntar nueva tabla salarial", style = MaterialTheme.typography.titleLarge)
        Text(
          "Carga un archivo Excel (.xlsx), CSV o texto en una tabla existente o crea una tabla nueva.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      item {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          SegmentedButton(
            selected = sourceTab == 0,
            onClick = { sourceTab = 0 },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
          ) {
            Text("Desde archivo")
          }
          SegmentedButton(
            selected = sourceTab == 1,
            onClick = { sourceTab = 1 },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
          ) {
            Text("Pegar texto")
          }
        }
      }

      item {
        Text("1. Destino de la tabla", style = MaterialTheme.typography.labelLarge)
        Spacer(modifier = Modifier.height(6.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          DecimalNumberField(
            value = yearText,
            onValueChange = { yearText = it },
            label = "Año",
            isInteger = true,
            modifier = Modifier.width(108.dp),
          )
          FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            listOf(2023, 2024, 2025, 2026, 2027, 2028).forEach { y ->
              FilterChip(
                selected = yearText == y.toString(),
                onClick = { yearText = y.toString() },
                label = { Text("$y") },
              )
            }
          }
        }
      }

      item {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          availableRegimes.forEach { code ->
            FilterChip(
              selected = !useNewTableName && selectedRegimeCode == code,
              onClick = {
                useNewTableName = false
                selectedRegimeCode = code
                defaultUnitType = RegimeCatalog.defaultUnitType(code)
              },
              label = { Text(RegimeCatalog.shortLabel(code)) },
            )
          }
          FilterChip(
            selected = useNewTableName,
            onClick = { useNewTableName = true },
            label = { Text("+ Nueva tabla") },
            modifier = Modifier.testTag("new_custom_table_chip"),
          )
        }
        AnimatedVisibility(visible = useNewTableName) {
          OutlinedTextField(
            value = newTableName,
            onValueChange = { newTableName = it },
            label = { Text("Nombre de la nueva tabla (ej. Campaña 2028)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("custom_table_name_input"),
          )
        }
      }

      item {
        Text("Tipo de cálculo por defecto", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          FilterChip(
            selected = defaultUnitType == "DAILY_LV",
            onClick = { defaultUnitType = "DAILY_LV" },
            label = { Text("Día L-V 8h (FD / Contrato)") },
          )
          FilterChip(
            selected = defaultUnitType == "DAILY_NATURAL",
            onClick = { defaultUnitType = "DAILY_NATURAL" },
            label = { Text("Diario Fijo") },
          )
          FilterChip(
            selected = defaultUnitType == "MONTHLY",
            onClick = { defaultUnitType = "MONTHLY" },
            label = { Text("Mensual") },
          )
        }
      }

      if (sourceTab == 0) {
        item {
          LedgerCard {
            Text("2. Selecciona tu archivo (.xlsx, .csv, .txt)", style = MaterialTheme.typography.labelLarge)
            Button(
              onClick = {
                openDocumentLauncher.launch(
                  arrayOf(
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "application/vnd.ms-excel",
                    "text/*",
                    "*/*",
                  )
                )
              },
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("pick_table_file_button"),
            ) {
              Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text(if (selectedFileName == null) "Adjuntar archivo del teléfono" else "Cambiar archivo")
            }

            val preview = previewResult
            if (preview != null) {
              preview.onSuccess { parsed ->
                Surface(
                  color = MaterialTheme.colorScheme.secondaryContainer,
                  shape = MaterialTheme.shapes.small,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                      text = "Archivo listo: ${parsed.sourceSummary}",
                      style = MaterialTheme.typography.labelLarge,
                      color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                      text = parsed.categories.take(4).joinToString(" · ") { "${it.name} (${formatEuro(it.baseSalary)})" },
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                  }
                }
              }.onFailure { err ->
                Surface(
                  color = MaterialTheme.colorScheme.errorContainer,
                  shape = MaterialTheme.shapes.small,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    text = err.message ?: "No se pudo leer el archivo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(10.dp),
                  )
                }
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedButton(
                onClick = { saveExcelTemplateLauncher.launch("Plantilla_Tabla_Salarial.xlsx") },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
              ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Plantilla Excel")
              }
              OutlinedButton(
                onClick = { saveCsvTemplateLauncher.launch("Plantilla_Tabla_Salarial.csv") },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
              ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Plantilla CSV")
              }
            }
          }
        }
      } else {
        item {
          OutlinedTextField(
            value = rawText,
            onValueChange = { rawText = it },
            label = { Text("Pega filas (separadas por ; o tabulador)") },
            minLines = 5,
            maxLines = 9,
            modifier = Modifier.fillMaxWidth().testTag("paste_table_text_input"),
          )
        }
      }

      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Reemplazar si ya existe en $targetYear",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
          )
          Switch(checked = replaceExisting, onCheckedChange = { replaceExisting = it })
        }
      }

      item {
        val canSaveFile = sourceTab == 0 && selectedFileUri != null && previewResult?.isSuccess == true
        val canSaveText = sourceTab == 1 && rawText.isNotBlank()
        val hasValidTarget = !useNewTableName || newTableName.isNotBlank()

        Button(
          onClick = {
            val cleanRegime = targetRegime.ifBlank { TableRegime.FIJO_DISCONTINUO.code }
            if (sourceTab == 0) {
              val uri = selectedFileUri ?: return@Button
              onImportUriConfirmed(
                context.contentResolver,
                uri,
                replaceExisting,
                targetYear,
                cleanRegime,
                defaultUnitType,
              )
            } else {
              onImportCategories(rawText, replaceExisting, targetYear, cleanRegime, defaultUnitType)
            }
          },
          enabled = hasValidTarget && (canSaveFile || canSaveText),
          modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("confirm_attach_table_button"),
        ) {
          Text("Guardar tabla en el dispositivo")
        }
      }
    }
  }
}

private fun resolveUriDisplayName(contentResolver: ContentResolver, uri: Uri): String? {
  runCatching {
    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
      if (cursor.moveToFirst()) {
        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (idx >= 0) return cursor.getString(idx)
      }
    }
  }
  return uri.lastPathSegment
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CategoryEditorSheet(
  initial: SalaryCategoryEntity,
  onDismiss: () -> Unit,
  onSave: (SalaryCategoryEntity) -> Unit,
) {
  var code by remember { mutableStateOf(initial.code) }
  var name by remember { mutableStateOf(initial.name) }
  var unitType by remember { mutableStateOf(initial.unitType) }
  var baseText by remember { mutableStateOf(initial.baseSalary.toString()) }
  var sundaysText by remember { mutableStateOf(initial.sundaysAmount.toString()) }
  var holidaysText by remember { mutableStateOf(initial.holidaysAmount.toString()) }
  var ppExtrasText by remember { mutableStateOf(initial.extraPaysDailyAmount.toString()) }
  var benefitsPctText by remember { mutableStateOf(initial.benefitsPct.toString()) }
  var plusText by remember { mutableStateOf(initial.plusConvenio.toString()) }
  var includeSab by remember { mutableStateOf(initial.includeSaturdayFifth) }
  var hasAprilOctoberExtras by remember { mutableStateOf(initial.hasAprilOctoberExtras) }
  var notes by remember { mutableStateOf(initial.notes) }

  ModalBottomSheet(onDismissRequest = onDismiss) {
    LazyColumn(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
      contentPadding = PaddingValues(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Text(
          text = if (initial.id == 0L) "Nueva Categoría (${initial.tableYear})" else "Editar Categoría (${initial.tableYear})",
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
            label = { Text("Nombre categoría") },
            singleLine = true,
            modifier = Modifier.weight(0.65f),
          )
        }
      }
      item {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          FilterChip(
            selected = unitType == "DAILY_LV",
            onClick = { unitType = "DAILY_LV"; includeSab = true },
            label = { Text("Día L-V (FD / Contrato)") },
          )
          FilterChip(
            selected = unitType == "MONTHLY",
            onClick = { unitType = "MONTHLY"; includeSab = false },
            label = { Text("Mensual") },
          )
          FilterChip(
            selected = unitType == "DAILY_NATURAL",
            onClick = { unitType = "DAILY_NATURAL"; includeSab = false },
            label = { Text("Diario Fijo") },
          )
        }
      }
      item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          DecimalNumberField(baseText, { baseText = it }, "Salario Base", suffix = "€", modifier = Modifier.weight(1f))
          DecimalNumberField(plusText, { plusText = it }, "Prima / P. Conv.", suffix = "€", modifier = Modifier.weight(1f))
        }
      }
      if (unitType == "DAILY_LV") {
        item {
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DecimalNumberField(sundaysText, { sundaysText = it }, "Domingos", suffix = "€", modifier = Modifier.weight(1f))
            DecimalNumberField(holidaysText, { holidaysText = it }, "Festivos", suffix = "€", modifier = Modifier.weight(1f))
          }
          Spacer(modifier = Modifier.height(8.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DecimalNumberField(ppExtrasText, { ppExtrasText = it }, "P.P. Pagas", suffix = "€", modifier = Modifier.weight(1f))
            DecimalNumberField(benefitsPctText, { benefitsPctText = it }, "% Beneficios", suffix = "%", modifier = Modifier.weight(1f))
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "Incluir 1/5 del Sábado en Salario Día",
              style = MaterialTheme.typography.bodySmall,
              modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Switch(checked = includeSab, onCheckedChange = { includeSab = it })
          }
        }
      } else {
        item {
          DecimalNumberField(benefitsPctText, { benefitsPctText = it }, "Participación Beneficios", suffix = "%", modifier = Modifier.fillMaxWidth())
        }
      }
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Incluir P.P. Extradiarias (Abril y Octubre)",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
          )
          Switch(checked = hasAprilOctoberExtras, onCheckedChange = { hasAprilOctoberExtras = it })
        }
      }
      item {
        OutlinedTextField(
          value = notes,
          onValueChange = { notes = it },
          label = { Text("Notas / Equivalencias") },
          modifier = Modifier.fillMaxWidth(),
        )
      }
      item {
        Button(
          onClick = {
            onSave(
              initial.copy(
                code = code.ifBlank { "CAT" }.trim(),
                name = name.trim(),
                unitType = unitType,
                baseSalary = baseText.toDoubleOrNull() ?: 0.0,
                sundaysAmount = sundaysText.toDoubleOrNull() ?: 0.0,
                holidaysAmount = holidaysText.toDoubleOrNull() ?: 0.0,
                extraPaysDailyAmount = ppExtrasText.toDoubleOrNull() ?: 0.0,
                benefitsPct = benefitsPctText.toDoubleOrNull() ?: 10.0,
                plusConvenio = plusText.toDoubleOrNull() ?: 0.0,
                includeSaturdayFifth = includeSab,
                hasAprilOctoberExtras = hasAprilOctoberExtras,
                notes = notes.trim(),
              )
            )
          },
          enabled = name.isNotBlank() && (baseText.toDoubleOrNull() ?: 0.0) > 0.0,
          modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("save_category_button"),
        ) {
          Text("Guardar en tabla local")
        }
      }
    }
  }
}
