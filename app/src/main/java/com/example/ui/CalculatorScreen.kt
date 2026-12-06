package com.example.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.local.PayrollConceptEntity
import com.example.data.local.SalaryCategoryEntity
import com.example.data.local.SeniorityBracketEntity
import com.example.domain.CalculatedPayslip
import com.example.domain.ConceptCalcMode
import com.example.domain.ConceptKind
import com.example.domain.ConvenioRules
import com.example.domain.MedicalLeaveType
import com.example.domain.PayrollCalculator
import com.example.domain.PayslipDraftInput
import com.example.domain.RegimeCatalog
import com.example.domain.calculateYearsOfService
import com.example.domain.daysInMonth
import com.example.domain.defaultWorkingDaysInMonth
import com.example.domain.formatEuro
import com.example.domain.monthNameEs
import com.example.domain.resolveConceptDefaultState
import kotlin.math.roundToInt
import com.example.export.PayrollExcelExporter
import com.example.export.PayrollPdfExporter
import com.example.ui.components.BoundDecimalField
import com.example.ui.components.DecimalNumberField
import com.example.ui.components.LedgerCard
import com.example.ui.components.PayslipBreakdownCard
import com.example.ui.components.SectionHeaderRow
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoAmountMedium
import com.example.ui.theme.MonoAmountSmall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ExportFormat(val label: String, val extension: String, val mimeType: String) {
  PDF("PDF (.pdf)", "pdf", "application/pdf"),
  EXCEL("Excel (.xlsx)", "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalculatorScreen(
  draft: PayslipDraftInput,
  categories: List<SalaryCategoryEntity>,
  brackets: List<SeniorityBracketEntity>,
  concepts: List<PayrollConceptEntity>,
  calculatedPayslip: CalculatedPayslip?,
  onUpdateDraft: ((PayslipDraftInput) -> PayslipDraftInput) -> Unit,
  onSelectYear: (Int) -> Unit,
  onSelectRegimeCode: (String) -> Unit,
  onToggleConcept: (PayrollConceptEntity, Boolean) -> Unit,
  onUpdateConceptUnits: (PayrollConceptEntity, Double) -> Unit,
  onUpdateConceptOverride: (PayrollConceptEntity, Double?) -> Unit,
  onAddAdHocConcept: (String, Boolean, Double, Boolean) -> Unit,
  onRemoveAdHocConcept: (Long) -> Unit,
  onResetDraft: () -> Unit,
  onNavigateToTables: () -> Unit,
  onNotify: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var compactTab by remember { mutableIntStateOf(0) }
  var pendingExportFormat by remember { mutableStateOf<ExportFormat?>(null) }
  var showAdHocDialog by remember { mutableStateOf(false) }
  var showConvenioGuideDialog by remember { mutableStateOf(false) }

  val savePdfLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/pdf")
  ) { uri ->
    val slip = calculatedPayslip ?: return@rememberLauncherForActivityResult
    if (uri != null) {
      scope.launch {
        runCatching {
          withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri)?.use { out ->
              PayrollPdfExporter.writePdf(slip, out)
            } ?: error("No se pudo abrir destino")
          }
        }.onSuccess {
          onNotify("Nómina exportada en PDF correctamente.")
        }.onFailure {
          onNotify("Error al guardar el PDF: ${it.localizedMessage}")
        }
      }
    }
  }

  val saveExcelLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
  ) { uri ->
    val slip = calculatedPayslip ?: return@rememberLauncherForActivityResult
    if (uri != null) {
      scope.launch {
        runCatching {
          withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri)?.use { out ->
              PayrollExcelExporter.writeXlsx(slip, out)
            } ?: error("No se pudo abrir destino")
          }
        }.onSuccess {
          onNotify("Nómina exportada en Excel (.xlsx) correctamente.")
        }.onFailure {
          onNotify("Error al guardar el Excel: ${it.localizedMessage}")
        }
      }
    }
  }

  val availableYears = remember(categories) {
    categories.map { it.tableYear }.distinct().sorted()
  }
  val availableRegimes = remember(categories, draft.selectedYear) {
    val yearRegimes = categories.filter { it.tableYear == draft.selectedYear }.map { it.regime }.distinct()
    val allRegimes = categories.map { it.regime }.distinct()
    yearRegimes.ifEmpty { allRegimes }
  }
  val filteredCategories = remember(categories, draft.selectedYear, draft.selectedRegimeCode) {
    categories.filter { it.tableYear == draft.selectedYear && it.regime == draft.selectedRegimeCode }
      .ifEmpty { categories.filter { it.tableYear == draft.selectedYear } }
      .ifEmpty { categories }
  }

  if (filteredCategories.isEmpty()) {
    Box(
      modifier = modifier.fillMaxSize().padding(24.dp),
      contentAlignment = Alignment.Center,
    ) {
      LedgerCard(modifier = Modifier.widthIn(max = 460.dp)) {
        SectionHeaderRow(
          icon = Icons.Default.TableChart,
          title = "Sin categorías salariales",
          subtitle = "Añade tus tablas salariales para comenzar a calcular nóminas.",
        )
        Button(
          onClick = onNavigateToTables,
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("go_to_tables_button"),
        ) {
          Text("Ir a Tablas Salariales")
        }
      }
    }
    return
  }

  val selectedCategory = filteredCategories.firstOrNull { it.id == draft.selectedCategoryId }
    ?: filteredCategories.first()

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val isExpanded = maxWidth >= 840.dp

    Column(modifier = Modifier.fillMaxSize()) {
      if (!isExpanded) {
        Surface(
          color = MaterialTheme.colorScheme.surface,
          tonalElevation = 1.dp,
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Cálculo de Nómina (${draft.selectedYear})",
                  style = MaterialTheme.typography.titleLarge,
                )
                Text(
                  text = "No se guarda historial · Solo exportación directa",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              IconButton(
                onClick = onResetDraft,
                modifier = Modifier.testTag("reset_calculation_button"),
              ) {
                Icon(Icons.Default.Refresh, contentDescription = "Reiniciar cálculo")
              }
            }
            Spacer(modifier = Modifier.height(8.dp))
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
              SegmentedButton(
                selected = compactTab == 0,
                onClick = { compactTab = 0 },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                modifier = Modifier.testTag("calc_tab_inputs"),
              ) {
                Text("Datos y Conceptos", textAlign = TextAlign.Center)
              }
              SegmentedButton(
                selected = compactTab == 1,
                onClick = { compactTab = 1 },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                modifier = Modifier.testTag("calc_tab_preview"),
              ) {
                Text("Recibo y Exportar", textAlign = TextAlign.Center)
              }
            }
          }
        }
      }

      if (isExpanded) {
        Row(
          modifier = Modifier.weight(1f).fillMaxWidth().padding(16.dp),
          horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          CalculatorInputList(
            draft = draft,
            selectedCategory = selectedCategory,
            categories = filteredCategories,
            availableYears = availableYears,
            availableRegimes = availableRegimes,
            brackets = brackets,
            concepts = concepts,
            onUpdateDraft = onUpdateDraft,
            onSelectYear = onSelectYear,
            onSelectRegimeCode = onSelectRegimeCode,
            onToggleConcept = onToggleConcept,
            onUpdateConceptUnits = onUpdateConceptUnits,
            onUpdateConceptOverride = onUpdateConceptOverride,
            onOpenAdHocDialog = { showAdHocDialog = true },
            onOpenConvenioGuide = { showConvenioGuideDialog = true },
            onRemoveAdHocConcept = onRemoveAdHocConcept,
            onResetDraft = onResetDraft,
            modifier = Modifier.weight(1.05f).fillMaxHeight(),
          )
          LazyColumn(
            modifier = Modifier.weight(0.95f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
          ) {
            if (calculatedPayslip != null) {
              item {
                ExportActionCard(
                  onExportPdf = { pendingExportFormat = ExportFormat.PDF },
                  onExportExcel = { pendingExportFormat = ExportFormat.EXCEL },
                )
              }
              item {
                PayslipBreakdownCard(payslip = calculatedPayslip)
              }
            }
          }
        }
      } else {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
          if (compactTab == 0) {
            CalculatorInputList(
              draft = draft,
              selectedCategory = selectedCategory,
              categories = filteredCategories,
              availableYears = availableYears,
              availableRegimes = availableRegimes,
              brackets = brackets,
              concepts = concepts,
              onUpdateDraft = onUpdateDraft,
              onSelectYear = onSelectYear,
              onSelectRegimeCode = onSelectRegimeCode,
              onToggleConcept = onToggleConcept,
              onUpdateConceptUnits = onUpdateConceptUnits,
              onUpdateConceptOverride = onUpdateConceptOverride,
              onOpenAdHocDialog = { showAdHocDialog = true },
              onOpenConvenioGuide = { showConvenioGuideDialog = true },
              onRemoveAdHocConcept = onRemoveAdHocConcept,
              onResetDraft = onResetDraft,
              modifier = Modifier.fillMaxSize(),
            )
          } else {
            LazyColumn(
              modifier = Modifier.fillMaxSize(),
              contentPadding = PaddingValues(16.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              if (calculatedPayslip != null) {
                item {
                  PayslipBreakdownCard(payslip = calculatedPayslip)
                }
              }
            }
          }
        }

        if (calculatedPayslip != null) {
          Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(
                modifier = Modifier
                  .weight(1f)
                  .clickable { compactTab = 1 },
              ) {
                Text(
                  text = "Líquido estimado",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                  text = formatEuro(calculatedPayslip.liquidoAPercibir),
                  style = MonoAmountMedium,
                  color = MaterialTheme.colorScheme.secondary,
                )
              }
              FilledTonalButton(
                onClick = { pendingExportFormat = ExportFormat.PDF },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag("export_pdf_button"),
              ) {
                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("PDF")
              }
              Button(
                onClick = { pendingExportFormat = ExportFormat.EXCEL },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag("export_excel_button"),
              ) {
                Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Excel")
              }
            }
          }
        }
      }
    }
  }

  val format = pendingExportFormat
  if (format != null && calculatedPayslip != null) {
    ModalBottomSheet(onDismissRequest = { pendingExportFormat = null }) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 20.dp)
          .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text = "Exportar nómina a ${format.label}",
          style = MaterialTheme.typography.titleLarge,
        )
        Text(
          text = "${calculatedPayslip.workerName} · ${calculatedPayslip.periodLabel} · Neto: ${formatEuro(calculatedPayslip.liquidoAPercibir)}",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider()
        Button(
          onClick = {
            pendingExportFormat = null
            scope.launch {
              shareExportFile(context, calculatedPayslip, format, onNotify)
            }
          },
          modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("export_share_action"),
        ) {
          Icon(Icons.Default.Share, contentDescription = null)
          Spacer(modifier = Modifier.width(10.dp))
          Text("Compartir / Abrir directamente")
        }
        OutlinedButton(
          onClick = {
            pendingExportFormat = null
            val safeName = calculatedPayslip.workerName.replace(Regex("[^A-Za-z0-9_-]"), "_").take(24)
            val safePeriod = calculatedPayslip.periodLabel.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val fileName = "Nomina_${safeName}_${safePeriod}.${format.extension}"
            if (format == ExportFormat.PDF) {
              savePdfLauncher.launch(fileName)
            } else {
              saveExcelLauncher.launch(fileName)
            }
          },
          modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("export_save_action"),
        ) {
          Icon(Icons.Default.Download, contentDescription = null)
          Spacer(modifier = Modifier.width(10.dp))
          Text("Guardar archivo en el teléfono")
        }
      }
    }
  }

  if (showAdHocDialog) {
    AddAdHocConceptDialog(
      onDismiss = { showAdHocDialog = false },
      onAdd = { name, isDeduction, amount, tributaIRPF ->
        onAddAdHocConcept(name, isDeduction, amount, tributaIRPF)
        showAdHocDialog = false
      },
    )
  }

  if (showConvenioGuideDialog) {
    ConvenioGuideDialog(
      selectedYear = draft.periodYear,
      onDismiss = { showConvenioGuideDialog = false },
    )
  }
}

@Composable
private fun ExportActionCard(
  onExportPdf: () -> Unit,
  onExportExcel: () -> Unit,
) {
  LedgerCard {
    SectionHeaderRow(
      icon = Icons.Default.Description,
      title = "Exportación directa",
      subtitle = "Genera el documento sin guardar la nómina en el dispositivo",
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      FilledTonalButton(
        onClick = onExportPdf,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("desktop_export_pdf"),
      ) {
        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text("Exportar PDF")
      }
      Button(
        onClick = onExportExcel,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("desktop_export_excel"),
      ) {
        Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text("Exportar Excel")
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CalculatorInputList(
  draft: PayslipDraftInput,
  selectedCategory: SalaryCategoryEntity,
  categories: List<SalaryCategoryEntity>,
  availableYears: List<Int>,
  availableRegimes: List<String>,
  brackets: List<SeniorityBracketEntity>,
  concepts: List<PayrollConceptEntity>,
  onUpdateDraft: ((PayslipDraftInput) -> PayslipDraftInput) -> Unit,
  onSelectYear: (Int) -> Unit,
  onSelectRegimeCode: (String) -> Unit,
  onToggleConcept: (PayrollConceptEntity, Boolean) -> Unit,
  onUpdateConceptUnits: (PayrollConceptEntity, Double) -> Unit,
  onUpdateConceptOverride: (PayrollConceptEntity, Double?) -> Unit,
  onOpenAdHocDialog: () -> Unit,
  onOpenConvenioGuide: () -> Unit,
  onRemoveAdHocConcept: (Long) -> Unit,
  onResetDraft: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var categoryDropdownExpanded by remember { mutableStateOf(false) }
  var monthDropdownExpanded by remember { mutableStateOf(false) }
  var showContributionRates by remember { mutableStateOf(false) }

  val computedYears = if (draft.useHireDateForSeniority) {
    calculateYearsOfService(
      hireDay = draft.hireDay,
      hireMonth = draft.hireMonth,
      hireYear = draft.hireYear,
      periodMonth = draft.periodMonth,
      periodYear = draft.periodYear,
    )
  } else {
    draft.manualSeniorityYears
  }

  val liveSeniority = remember(selectedCategory, brackets, computedYears, draft.directSeniorityPct) {
    PayrollCalculator.resolveSeniorityPercentage(
      category = selectedCategory,
      brackets = brackets,
      yearsOfService = computedYears,
      directPctOverride = draft.directSeniorityPct,
    )
  }
  val liveHourlyRates = remember(selectedCategory, liveSeniority, draft.periodYear) {
    PayrollCalculator.computeHourlyPlusRates(
      category = selectedCategory,
      seniority = liveSeniority,
      periodYear = draft.periodYear,
    )
  }
  val liveDaily = remember(selectedCategory, liveSeniority.percentageApplied) {
    if (selectedCategory.unitType == "DAILY_LV") {
      PayrollCalculator.computeDailyBreakdown(selectedCategory, liveSeniority.percentageApplied)
    } else {
      null
    }
  }
  val liveNaturalRates = remember(
    selectedCategory,
    liveSeniority.fullMonthOrDayAmount,
    draft.adPersonamAmount,
    draft.adPersonamIsDaily,
    draft.workedDays,
    draft.medicalLeaveType,
    draft.medicalLeaveDaysInMonth,
    draft.conceptAdjustments,
    draft.adHocConcepts,
    concepts,
  ) {
    if (selectedCategory.unitType == "DAILY_NATURAL") {
      val minDays = if (draft.medicalLeaveType != MedicalLeaveType.NONE && draft.medicalLeaveDaysInMonth > 0) 0 else 1
      val safeWorked = draft.workedDays.coerceIn(minDays, 31)
      val baseTotal = PayrollCalculator.round2(selectedCategory.baseSalary * safeWorked)
      val conceptAd = PayrollCalculator.resolveConceptAdPersonamContribution(
        draft = draft,
        category = selectedCategory,
        baseSalaryForPercentConcepts = baseTotal,
        workedDays = safeWorked,
        concepts = concepts,
      )
      val draftDia = if (draft.adPersonamIsDaily) draft.adPersonamAmount.coerceAtLeast(0.0) else 0.0
      val draftMes = if (!draft.adPersonamIsDaily) draft.adPersonamAmount.coerceAtLeast(0.0) else 0.0
      PayrollCalculator.computeNaturalDailyRates(
        category = selectedCategory,
        seniorityDailyAmount = liveSeniority.fullMonthOrDayAmount,
        adPersonamDaily = draftDia + conceptAd.dailyAmount,
        adPersonamMonthly = draftMes + conceptAd.monthlyAmount,
      )
    } else {
      null
    }
  }
  val liveEstimatedBr = remember(
    draft,
    selectedCategory,
    liveSeniority,
    concepts,
  ) {
    PayrollCalculator.computeEstimatedDailyRegulatoryBase(
      draft = draft,
      category = selectedCategory,
      seniority = liveSeniority,
      concepts = concepts,
    )
  }

  LazyColumn(
    modifier = modifier,
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer,
      ) {
        Box(modifier = Modifier.fillMaxWidth().heightIn(min = 104.dp)) {
          Image(
            painter = painterResource(id = R.drawable.img_payroll_hero),
            contentDescription = "Banner de cálculo de nóminas",
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
          )
          Box(
            modifier = Modifier
              .matchParentSize()
              .background(
                Brush.horizontalGradient(
                  listOf(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.93f),
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                  )
                )
              )
          )
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.Center,
          ) {
            Text(
              text = "${RegimeCatalog.shortLabel(draft.selectedRegimeCode)} · ${draft.selectedYear}",
              style = MaterialTheme.typography.titleMedium,
              color = Color.White,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = "${availableYears.size} años y ${availableRegimes.size} tablas guardadas en local. Exporta directo a PDF o Excel.",
              style = MaterialTheme.typography.bodySmall,
              color = Color.White.copy(alpha = 0.9f),
            )
          }
        }
      }
    }

    // 1. Régimen y Año de Tabla
    item {
      LedgerCard {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Tabla y Año Aplicado", style = MaterialTheme.typography.titleMedium)
          TextButton(onClick = onResetDraft) { Text("Limpiar") }
        }

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          availableYears.forEach { year ->
            FilterChip(
              selected = draft.selectedYear == year,
              onClick = { onSelectYear(year) },
              label = { Text("Año $year") },
              modifier = Modifier.testTag("year_${year}_btn"),
            )
          }
        }

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          availableRegimes.forEach { regimeCode ->
            FilterChip(
              selected = draft.selectedRegimeCode == regimeCode,
              onClick = { onSelectRegimeCode(regimeCode) },
              label = { Text(RegimeCatalog.shortLabel(regimeCode)) },
              modifier = Modifier.testTag("regime_$regimeCode"),
            )
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
        ) {
          TextButton(
            onClick = onOpenConvenioGuide,
            modifier = Modifier.testTag("convenio_guide_button"),
          ) {
            Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Guía Convenio 2023–2027 (Art. 31–45)")
          }
        }
      }
    }

    // 2. Trabajador, Categoría y Antigüedad (sin DNI ni NSS)
    item {
      LedgerCard {
        SectionHeaderRow(
          icon = Icons.Default.Badge,
          title = "Trabajador, Categoría y Antigüedad",
          subtitle = "Datos puntuales (no se almacenan)",
        )

        OutlinedTextField(
          value = draft.workerName,
          onValueChange = { valStr -> onUpdateDraft { it.copy(workerName = valStr) } },
          label = { Text("Nombre del trabajador/a") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("worker_name_input"),
        )

        ExposedDropdownMenuBox(
          expanded = categoryDropdownExpanded,
          onExpandedChange = { categoryDropdownExpanded = it },
        ) {
          OutlinedTextField(
            value = "${selectedCategory.code} · ${selectedCategory.name}",
            onValueChange = {},
            readOnly = true,
            label = { Text("Categoría profesional") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryDropdownExpanded) },
            modifier = Modifier
              .menuAnchor(MenuAnchorType.PrimaryNotEditable)
              .fillMaxWidth()
              .testTag("category_dropdown"),
          )
          ExposedDropdownMenu(
            expanded = categoryDropdownExpanded,
            onDismissRequest = { categoryDropdownExpanded = false },
          ) {
            categories.forEach { cat ->
              DropdownMenuItem(
                text = {
                  Column {
                    Text(cat.name, fontWeight = FontWeight.Medium)
                    val priceInfo = when (cat.unitType) {
                      "DAILY_LV" -> "Salario día (0%): ${formatEuro(PayrollCalculator.computeDailyBreakdown(cat, 0.0).salarioDiaTotal)}"
                      "DAILY_NATURAL" -> "Base día: ${formatEuro(cat.baseSalary)} · Prima: ${formatEuro(cat.plusConvenio)}"
                      else -> "Base mes: ${formatEuro(cat.baseSalary)} · Prima: ${formatEuro(cat.plusConvenio)}"
                    }
                    Text(
                      priceInfo,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                },
                onClick = {
                  onUpdateDraft { current ->
                    val nextWorked = when (cat.unitType) {
                      "DAILY_NATURAL" -> daysInMonth(current.periodMonth, current.periodYear)
                      "MONTHLY" -> 30
                      else -> current.workedDays.coerceIn(1, 26)
                    }
                    val nextWorking = if (cat.unitType == "DAILY_NATURAL") {
                      defaultWorkingDaysInMonth(current.periodMonth, current.periodYear)
                    } else {
                      current.workingDays
                    }
                    current.copy(
                      selectedCategoryId = cat.id,
                      workedDays = nextWorked,
                      workingDays = nextWorking,
                      overrideAprilOctoberExtras = null,
                      includeAnnualFixedPrize = if (cat.unitType == "DAILY_LV") false else current.includeAnnualFixedPrize,
                    )
                  }
                  categoryDropdownExpanded = false
                },
              )
            }
          }
        }

        if (selectedCategory.notes.isNotBlank()) {
          Text(
            text = selectedCategory.notes,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Text("Antigüedad aplicable", style = MaterialTheme.typography.titleSmall)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          listOf(0.0, 5.0, 10.0).forEach { pct ->
            FilterChip(
              selected = draft.directSeniorityPct == pct,
              onClick = { onUpdateDraft { it.copy(directSeniorityPct = pct) } },
              label = { Text("${pct.toInt()}%") },
            )
          }
          FilterChip(
            selected = draft.directSeniorityPct == null,
            onClick = { onUpdateDraft { it.copy(directSeniorityPct = null) } },
            label = { Text("Por años") },
          )
        }

        AnimatedVisibility(visible = draft.directSeniorityPct == null) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = "Art. 39 Convenio: 1 cuatrienio a los 4 años (5%) + 1 trienio a los 7 años (10% máx.).",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              FilterChip(
                selected = !draft.useHireDateForSeniority,
                onClick = { onUpdateDraft { it.copy(useHireDateForSeniority = false) } },
                label = { Text("Años directos") },
              )
              FilterChip(
                selected = draft.useHireDateForSeniority,
                onClick = { onUpdateDraft { it.copy(useHireDateForSeniority = true) } },
                label = { Text("Fecha de alta") },
              )
            }
            if (!draft.useHireDateForSeniority) {
              DecimalNumberField(
                value = draft.manualSeniorityYears.toString(),
                onValueChange = { str ->
                  onUpdateDraft { it.copy(manualSeniorityYears = str.toIntOrNull()?.coerceIn(0, 60) ?: 0) }
                },
                label = "Años de antigüedad cumplidos",
                suffix = "años",
                isInteger = true,
                modifier = Modifier.fillMaxWidth().testTag("seniority_years_input"),
              )
            } else {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                DecimalNumberField(
                  value = draft.hireDay.toString(),
                  onValueChange = { str ->
                    onUpdateDraft { it.copy(hireDay = str.toIntOrNull()?.coerceIn(1, 31) ?: 1) }
                  },
                  label = "Día",
                  isInteger = true,
                  modifier = Modifier.weight(0.8f),
                )
                DecimalNumberField(
                  value = draft.hireMonth.toString(),
                  onValueChange = { str ->
                    onUpdateDraft { it.copy(hireMonth = str.toIntOrNull()?.coerceIn(1, 12) ?: 1) }
                  },
                  label = "Mes",
                  isInteger = true,
                  modifier = Modifier.weight(0.8f),
                )
                DecimalNumberField(
                  value = draft.hireYear.toString(),
                  onValueChange = { str ->
                    onUpdateDraft { it.copy(hireYear = str.toIntOrNull()?.coerceIn(1960, 2035) ?: 2020) }
                  },
                  label = "Año alta",
                  isInteger = true,
                  modifier = Modifier.weight(1.2f),
                )
              }
            }
          }
        }

        if (selectedCategory.unitType != "DAILY_LV") {
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("AD Personan (Fijo Indefinido)", style = MaterialTheme.typography.titleSmall)
            Text(
              text = "Válido para el cálculo de las P.P. pagas extras diarias / mensuales.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (selectedCategory.unitType == "DAILY_NATURAL") {
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                FilterChip(
                  selected = draft.adPersonamIsDaily,
                  onClick = { onUpdateDraft { it.copy(adPersonamIsDaily = true) } },
                  label = { Text("Importe diario (€/día)") },
                )
                FilterChip(
                  selected = !draft.adPersonamIsDaily,
                  onClick = { onUpdateDraft { it.copy(adPersonamIsDaily = false) } },
                  label = { Text("Importe mensual (€/mes)") },
                )
              }
            }
            val isDailyAd = selectedCategory.unitType == "DAILY_NATURAL" && draft.adPersonamIsDaily
            BoundDecimalField(
              numericValue = draft.adPersonamAmount,
              onNumericValueChange = { v ->
                onUpdateDraft { it.copy(adPersonamAmount = (v ?: 0.0).coerceAtLeast(0.0)) }
              },
              label = if (isDailyAd) "AD Personan (€/día natural)" else "AD Personan (€/mes)",
              suffix = if (isDailyAd) "€/día" else "€",
              minValue = 0.0,
              maxValue = 20000.0,
              modifier = Modifier.fillMaxWidth().testTag("ad_personam_input"),
            )
          }
        }

        if (liveDaily != null) {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "SALARIO DÍA (${liveSeniority.percentageApplied.toInt()}% ant.)",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onTertiaryContainer,
                  modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                Text(
                  text = "${formatEuro(liveDaily.salarioDiaTotal)} / día",
                  style = MonoAmountMedium,
                  color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
              }
              Text(
                text = "Salario 299 días: ${formatEuro(liveDaily.salario299)} + 1/5 sábado: ${formatEuro(liveDaily.unQuintoSabado)}",
                style = MonoAmountSmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
              )
              val vacDays = ConvenioRules.accruedVacationDaysLv(draft.workedDays)
              val vacFormatted = String.format(java.util.Locale.GERMAN, "%.2f", vacDays)
              Text(
                text = "Vacaciones devengadas (Art. 32): $vacFormatted días lab. · Jornada ${ConvenioRules.annualWorkHours(draft.periodYear)} h",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.88f),
              )
            }
          }
        }
        if (liveNaturalRates != null) {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "TARIFAS DIARIAS (${liveSeniority.percentageApplied.toInt()}% ant.)",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onTertiaryContainer,
                  modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                Text(
                  text = "P.P. Extra: ${formatEuro(liveNaturalRates.ppExtraDia)}/día",
                  style = MonoAmountMedium,
                  color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
              }
              val adPart = if (liveNaturalRates.adPersonamDia > 0.0) {
                " + AD Pers. ${formatEuro(liveNaturalRates.adPersonamDia)}"
              } else if (draft.adPersonamAmount > 0.0 && !draft.adPersonamIsDaily) {
                " + AD Pers. ${formatEuro(draft.adPersonamAmount)}/mes"
              } else {
                ""
              }
              Text(
                text = "Base ${formatEuro(liveNaturalRates.baseDia)} + Ant. ${formatEuro(liveNaturalRates.antigDia)} + Benef. ${formatEuro(liveNaturalRates.benefDia)}$adPart · Prima: ${formatEuro(liveNaturalRates.primaDiaLab)}/día lab.",
                style = MonoAmountSmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
              )
            }
          }
        }
      }
    }

    // 3. Periodo, Días Trabajados e IRPF
    item {
      LedgerCard {
        SectionHeaderRow(
          icon = Icons.Default.CalendarMonth,
          title = "Periodo, Días e IRPF",
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          ExposedDropdownMenuBox(
            expanded = monthDropdownExpanded,
            onExpandedChange = { monthDropdownExpanded = it },
            modifier = Modifier.weight(1.3f),
          ) {
            OutlinedTextField(
              value = monthNameEs(draft.periodMonth),
              onValueChange = {},
              readOnly = true,
              label = { Text("Mes") },
              trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = monthDropdownExpanded) },
              modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
            )
            ExposedDropdownMenu(
              expanded = monthDropdownExpanded,
              onDismissRequest = { monthDropdownExpanded = false },
            ) {
              (1..12).forEach { m ->
                DropdownMenuItem(
                  text = { Text(monthNameEs(m)) },
                  onClick = {
                    onUpdateDraft { current ->
                      if (selectedCategory.unitType == "DAILY_NATURAL") {
                        current.copy(
                          periodMonth = m,
                          workedDays = daysInMonth(m, current.periodYear),
                          workingDays = defaultWorkingDaysInMonth(m, current.periodYear),
                        )
                      } else {
                        current.copy(periodMonth = m)
                      }
                    }
                    monthDropdownExpanded = false
                  },
                )
              }
            }
          }

          DecimalNumberField(
            value = draft.periodYear.toString(),
            onValueChange = { str ->
              val y = str.toIntOrNull()?.coerceIn(2000, 2099) ?: 2026
              onUpdateDraft { current ->
                if (selectedCategory.unitType == "DAILY_NATURAL") {
                  current.copy(
                    periodYear = y,
                    workedDays = daysInMonth(current.periodMonth, y),
                    workingDays = defaultWorkingDaysInMonth(current.periodMonth, y),
                  )
                } else {
                  current.copy(periodYear = y)
                }
              }
            },
            label = "Año",
            isInteger = true,
            modifier = Modifier.weight(0.9f),
          )
        }

        val maxDays = when (selectedCategory.unitType) {
          "DAILY_LV" -> 26
          "DAILY_NATURAL" -> 31
          else -> 30
        }
        val daysLabel = when (selectedCategory.unitType) {
          "DAILY_LV" -> "Días trabajados"
          "DAILY_NATURAL" -> "Días naturales"
          else -> "Días liquidados"
        }

        val hasMedicalLeave = draft.medicalLeaveType != MedicalLeaveType.NONE && draft.medicalLeaveDaysInMonth > 0
        val minWorkedDays = if (hasMedicalLeave) 0 else 1

        if (selectedCategory.unitType == "DAILY_NATURAL") {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            DecimalNumberField(
              value = draft.workedDays.toString(),
              onValueChange = { str ->
                onUpdateDraft { it.copy(workedDays = str.toIntOrNull()?.coerceIn(minWorkedDays, maxDays) ?: minWorkedDays) }
              },
              label = daysLabel,
              suffix = "días",
              isInteger = true,
              modifier = Modifier.weight(1f).testTag("worked_days_input"),
            )
            DecimalNumberField(
              value = draft.workingDays.toString(),
              onValueChange = { str ->
                onUpdateDraft { it.copy(workingDays = str.toIntOrNull()?.coerceIn(0, 31) ?: 0) }
              },
              label = "Días laborables",
              suffix = "días",
              isInteger = true,
              modifier = Modifier.weight(1f).testTag("working_days_input"),
            )
          }
          BoundDecimalField(
            numericValue = draft.irpfPct,
            onNumericValueChange = { v ->
              onUpdateDraft { it.copy(irpfPct = (v ?: 0.0).coerceIn(0.0, 60.0)) }
            },
            label = "Retención IRPF",
            suffix = "%",
            minValue = 0.0,
            maxValue = 60.0,
            modifier = Modifier.fillMaxWidth().testTag("irpf_input"),
          )
          Text(
            text = "Base, antigüedad, beneficios y P.P. pagas extras se aplican sobre días naturales; la Prima Convenio sobre días laborables.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            DecimalNumberField(
              value = draft.workedDays.toString(),
              onValueChange = { str ->
                onUpdateDraft { it.copy(workedDays = str.toIntOrNull()?.coerceIn(minWorkedDays, maxDays) ?: minWorkedDays) }
              },
              label = daysLabel,
              suffix = "días",
              isInteger = true,
              modifier = Modifier.weight(1f).testTag("worked_days_input"),
            )
            BoundDecimalField(
              numericValue = draft.irpfPct,
              onNumericValueChange = { v ->
                onUpdateDraft { it.copy(irpfPct = (v ?: 0.0).coerceIn(0.0, 60.0)) }
              },
              label = "Retención IRPF",
              suffix = "%",
              minValue = 0.0,
              maxValue = 60.0,
              modifier = Modifier.weight(1f).testTag("irpf_input"),
            )
          }
        }

        if (selectedCategory.unitType != "DAILY_LV") {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Prorratear pagas extras", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
              Text(
                "Incluye ${selectedCategory.extraPaysCount} pagas/año en el abono mensual",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = draft.extraPaysProrated,
              onCheckedChange = { checked -> onUpdateDraft { it.copy(extraPaysProrated = checked) } },
              modifier = Modifier.testTag("prorrate_switch"),
            )
          }

          val effectiveAprilOctober = draft.overrideAprilOctoberExtras ?: selectedCategory.hasAprilOctoberExtras
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
              Text(
                text = "P.P. Extradiarias (Abril y Octubre)",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
              )
              Text(
                text = if (selectedCategory.hasAprilOctoberExtras) {
                  "Art. 38: activa por defecto en ${selectedCategory.code} (2 pagas extras adicionales)"
                } else {
                  "Art. 38: opcional para personal anterior al 31/03/2014 o pacto"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = effectiveAprilOctober,
              onCheckedChange = { checked -> onUpdateDraft { it.copy(overrideAprilOctoberExtras = checked) } },
              modifier = Modifier.testTag("april_october_switch"),
            )
          }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Deducciones aplicadas",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = "Cont. Comunes ${draft.contingenciasComunesPct}% · Desempleo ${draft.desempleoPct}% · Formación ${draft.formacionPct}%",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          TextButton(
            onClick = { showContributionRates = !showContributionRates },
            modifier = Modifier.testTag("toggle_deduction_rates"),
          ) {
            Text(if (showContributionRates) "Ocultar" else "Editar %")
          }
        }

        AnimatedVisibility(visible = showContributionRates) {
          Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              BoundDecimalField(
                numericValue = draft.contingenciasComunesPct,
                onNumericValueChange = { v ->
                  onUpdateDraft { it.copy(contingenciasComunesPct = (v ?: 0.0).coerceIn(0.0, 25.0)) }
                },
                label = "Cont. Comunes",
                suffix = "%",
                minValue = 0.0,
                maxValue = 25.0,
                modifier = Modifier.weight(1f).testTag("cc_pct_input"),
              )
              BoundDecimalField(
                numericValue = draft.desempleoPct,
                onNumericValueChange = { v ->
                  onUpdateDraft { it.copy(desempleoPct = (v ?: 0.0).coerceIn(0.0, 15.0)) }
                },
                label = "Desempleo",
                suffix = "%",
                minValue = 0.0,
                maxValue = 15.0,
                modifier = Modifier.weight(1f).testTag("desempleo_pct_input"),
              )
            }
            BoundDecimalField(
              numericValue = draft.formacionPct,
              onNumericValueChange = { v ->
                onUpdateDraft { it.copy(formacionPct = (v ?: 0.0).coerceIn(0.0, 10.0)) }
              },
              label = "Formación Profesional",
              suffix = "%",
              minValue = 0.0,
              maxValue = 10.0,
              modifier = Modifier.fillMaxWidth().testTag("formacion_pct_input"),
            )
          }
        }
      }
    }

    // 3B. Baja Médica y Accidente Laboral (IT / AT)
    item {
      val monthTotalDays = daysInMonth(draft.periodMonth, draft.periodYear).coerceIn(28, 31)
      LedgerCard {
        SectionHeaderRow(
          icon = Icons.Default.MedicalServices,
          title = "Baja Médica y Accidente Laboral",
          subtitle = "Incapacidad temporal según LGSS y Convenio 2023–2027",
        )

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          MedicalLeaveType.entries.forEach { leaveType ->
            FilterChip(
              selected = draft.medicalLeaveType == leaveType,
              onClick = {
                onUpdateDraft { current ->
                  if (leaveType == MedicalLeaveType.NONE) {
                    val restoredWorked = if (current.workedDays == 0) {
                      when (selectedCategory.unitType) {
                        "DAILY_LV" -> 21
                        "DAILY_NATURAL" -> daysInMonth(current.periodMonth, current.periodYear)
                        else -> 30
                      }
                    } else {
                      current.workedDays
                    }
                    val restoredWorking = if (selectedCategory.unitType == "DAILY_NATURAL" && current.workingDays == 0) {
                      defaultWorkingDaysInMonth(current.periodMonth, current.periodYear)
                    } else {
                      current.workingDays
                    }
                    current.copy(
                      medicalLeaveType = MedicalLeaveType.NONE,
                      medicalLeaveDaysInMonth = 0,
                      medicalLeavePriorDays = 0,
                      workedDays = restoredWorked,
                      workingDays = restoredWorking,
                    )
                  } else {
                    val initialLeaveDays = if (current.medicalLeaveDaysInMonth <= 0) 5 else current.medicalLeaveDaysInMonth
                    current.copy(
                      medicalLeaveType = leaveType,
                      medicalLeaveDaysInMonth = initialLeaveDays.coerceIn(1, monthTotalDays),
                    )
                  }
                }
              },
              label = { Text(leaveType.shortLabel) },
              modifier = Modifier.testTag("leave_type_${leaveType.code}"),
            )
          }
        }

        AnimatedVisibility(visible = draft.medicalLeaveType != MedicalLeaveType.NONE) {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val legalHint = if (draft.medicalLeaveType == MedicalLeaveType.COMMON_ILLNESS) {
              "LGSS Enf. común / ANL: Días 1–3 sin subsidio (0%); días 4–15 al 60% (Empresa); días 16–20 al 60% (INSS/Mutua); desde día 21 al 75%. Art. 37: la Prima Convenio solo se devenga por días trabajados."
            } else {
              "LGSS Accidente laboral / EP: El día del accidente se abona como trabajado; desde el día siguiente percibe el 75% de la B.R. (Mutua), sumando horas extra del año anterior."
            }
            Text(
              text = legalHint,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              DecimalNumberField(
                value = draft.medicalLeaveDaysInMonth.toString(),
                onValueChange = { str ->
                  onUpdateDraft { current ->
                    val nextLeave = str.toIntOrNull()?.coerceIn(0, monthTotalDays) ?: 0
                    val nextWorked = if (nextLeave == 0 && current.workedDays == 0) 1 else current.workedDays
                    current.copy(medicalLeaveDaysInMonth = nextLeave, workedDays = nextWorked)
                  }
                },
                label = "Días de baja (mes)",
                suffix = "días",
                isInteger = true,
                modifier = Modifier.weight(1f).testTag("leave_days_input"),
              )
              DecimalNumberField(
                value = draft.medicalLeavePriorDays.toString(),
                onValueChange = { str ->
                  onUpdateDraft { it.copy(medicalLeavePriorDays = str.toIntOrNull()?.coerceIn(0, 365) ?: 0) }
                },
                label = "Días previos acum.",
                suffix = "días",
                isInteger = true,
                modifier = Modifier.weight(1f).testTag("leave_prior_days_input"),
              )
            }

            if (draft.medicalLeaveDaysInMonth > 0) {
              OutlinedButton(
                onClick = {
                  onUpdateDraft { current ->
                    val leaveDays = current.medicalLeaveDaysInMonth.coerceIn(0, monthTotalDays)
                    when (selectedCategory.unitType) {
                      "DAILY_NATURAL" -> {
                        val remainingNat = (monthTotalDays - leaveDays).coerceIn(0, monthTotalDays)
                        val monthWorking = defaultWorkingDaysInMonth(current.periodMonth, current.periodYear)
                        val remainingWorking = ((monthWorking * remainingNat.toDouble()) / monthTotalDays.toDouble())
                          .roundToInt()
                          .coerceIn(0, remainingNat)
                        current.copy(workedDays = remainingNat, workingDays = remainingWorking)
                      }
                      "MONTHLY" -> {
                        val remaining = (30 - leaveDays).coerceIn(0, 30)
                        current.copy(workedDays = remaining)
                      }
                      else -> {
                        val monthWorkingLv = defaultWorkingDaysInMonth(current.periodMonth, current.periodYear).coerceAtMost(26)
                        val leaveLv = ((leaveDays * 5.0) / 7.0).roundToInt()
                        val remainingLv = (monthWorkingLv - leaveLv).coerceIn(0, 26)
                        current.copy(workedDays = remainingLv)
                      }
                    }
                  }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("adjust_worked_days_for_leave_btn"),
              ) {
                Text("Ajustar días trabajados al resto del mes")
              }
            }

            Surface(
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = "B.R. diaria estimada",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                  )
                  Text(
                    text = "${formatEuro(liveEstimatedBr)} / día",
                    style = MonoAmountSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                  )
                }
                if (selectedCategory.unitType == "DAILY_LV") {
                  Text(
                    text = "Art. 248.1.c LGSS (Fijo Discontinuo/Contrato): base L-V convertida a día natural (× 5/7).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                  )
                }
              }
            }

            BoundDecimalField(
              numericValue = draft.dailyRegulatoryBaseOverride,
              onNumericValueChange = { v ->
                onUpdateDraft { it.copy(dailyRegulatoryBaseOverride = v?.takeIf { it > 0.0 }) }
              },
              label = "B.R. diaria manual (opcional, nómina anterior)",
              suffix = "€/día",
              allowBlank = true,
              minValue = 0.0,
              maxValue = 5000.0,
              modifier = Modifier.fillMaxWidth().testTag("leave_br_override_input"),
            )

            if (draft.medicalLeaveType == MedicalLeaveType.WORK_ACCIDENT && draft.dailyRegulatoryBaseOverride == null) {
              BoundDecimalField(
                numericValue = draft.previousYearOvertimeAmount,
                onNumericValueChange = { v ->
                  onUpdateDraft { it.copy(previousYearOvertimeAmount = (v ?: 0.0).coerceIn(0.0, 50000.0)) }
                },
                label = "Horas extra año anterior (AT, ÷ 365)",
                suffix = "€",
                minValue = 0.0,
                maxValue = 50000.0,
                modifier = Modifier.fillMaxWidth().testTag("leave_prev_overtime_input"),
              )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
              text = "Complemento de empresa en IT",
              style = MaterialTheme.typography.titleSmall,
            )
            Text(
              text = "El Convenio Aderezo 2023–2027 no fija complemento obligatorio de empresa en IT (Art. 26 reserva de puesto; Art. 19 Fijo Discontinuo). Puedes activar complemento al 100% si existe pacto de empresa.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              FilterChip(
                selected = draft.medicalLeaveComplementTargetPct < 1.0,
                onClick = { onUpdateDraft { it.copy(medicalLeaveComplementTargetPct = 0.0) } },
                label = { Text("Según Ley / Convenio (0%)") },
                modifier = Modifier.testTag("leave_complement_none"),
              )
              FilterChip(
                selected = draft.medicalLeaveComplementTargetPct >= 99.0,
                onClick = { onUpdateDraft { it.copy(medicalLeaveComplementTargetPct = 100.0) } },
                label = { Text("Pacto empresa hasta 100%") },
                modifier = Modifier.testTag("leave_complement_100"),
              )
            }
          }
        }
      }
    }

    // 4. Pluses y Dietas oficiales del Convenio
    item {
      LedgerCard {
        SectionHeaderRow(
          icon = Icons.Default.Schedule,
          title = "Pluses y Dietas del Convenio",
          subtitle = "Jornada anual ${liveHourlyRates.annualWorkHours} h (Art. 31) · Tarifas ${draft.periodYear}",
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          BoundDecimalField(
            numericValue = draft.nightHours,
            onNumericValueChange = { v ->
              onUpdateDraft { it.copy(nightHours = (v ?: 0.0).coerceIn(0.0, 300.0)) }
            },
            label = "Horas nocturnas",
            suffix = "h",
            minValue = 0.0,
            maxValue = 300.0,
            modifier = Modifier.weight(1f).testTag("night_hours_input"),
          )
          BoundDecimalField(
            numericValue = draft.toxicityHours,
            onNumericValueChange = { v ->
              onUpdateDraft { it.copy(toxicityHours = (v ?: 0.0).coerceIn(0.0, 300.0)) }
            },
            label = "Horas toxicidad",
            suffix = "h",
            minValue = 0.0,
            maxValue = 300.0,
            modifier = Modifier.weight(1f).testTag("toxicity_hours_input"),
          )
        }
        Text(
          text = "Nocturnidad 25% (22h–06h, Art. 42): ${formatEuro(liveHourlyRates.nightHourBonus)}/h · Toxicidad 10% piri-piri/jalapeño (Art. 41): ${formatEuro(liveHourlyRates.toxicityHourBonus)}/h",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        val halfDietRate = ConvenioRules.halfDietRate(draft.periodYear)
        val fullDietRate = ConvenioRules.fullDietRate(draft.periodYear)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          DecimalNumberField(
            value = draft.halfDietsDays.toString(),
            onValueChange = { str ->
              onUpdateDraft { it.copy(halfDietsDays = str.toIntOrNull()?.coerceIn(0, 31) ?: 0) }
            },
            label = "Media dieta",
            suffix = "días",
            isInteger = true,
            modifier = Modifier.weight(1f).testTag("half_diets_input"),
          )
          DecimalNumberField(
            value = draft.fullDietsDays.toString(),
            onValueChange = { str ->
              onUpdateDraft { it.copy(fullDietsDays = str.toIntOrNull()?.coerceIn(0, 31) ?: 0) }
            },
            label = "Dieta completa",
            suffix = "días",
            isInteger = true,
            modifier = Modifier.weight(1f).testTag("full_diets_input"),
          )
        }
        Text(
          text = "Viajes y desplazamientos ${draft.periodYear} (Art. 44): media ${formatEuro(halfDietRate)}/día · completa ${formatEuro(fullDietRate)}/día (exentas IRPF)",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (selectedCategory.unitType != "DAILY_LV") {
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          val prizeAmt = ConvenioRules.annualFixedPrize(draft.periodYear, selectedCategory.code)
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
              Text(
                text = "Premio anual Trabajadores Fijos (Art. 45)",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
              )
              Text(
                text = "${formatEuro(prizeAmt)} en ${draft.periodYear} (abonable al comienzo de vacaciones)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = draft.includeAnnualFixedPrize,
              onCheckedChange = { checked -> onUpdateDraft { it.copy(includeAnnualFixedPrize = checked) } },
              modifier = Modifier.testTag("annual_fixed_prize_switch"),
            )
          }
        }
      }
    }

    // 5. Conceptos adicionales
    item {
      LedgerCard {
        SectionHeaderRow(
          icon = Icons.Default.Tune,
          title = "Otros conceptos en nómina",
          subtitle = "Pluses, horas extra, dietas o anticipos",
          trailing = {
            FilledTonalButton(
              onClick = onOpenAdHocDialog,
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
              modifier = Modifier.heightIn(min = 40.dp).testTag("add_adhoc_concept_button"),
            ) {
              Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Puntual")
            }
          },
        )

        if (concepts.isEmpty() && draft.adHocConcepts.isEmpty()) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              "No hay conceptos adicionales guardados.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        concepts.forEach { concept ->
          val state = draft.conceptAdjustments[concept.id] ?: resolveConceptDefaultState(concept)
          val kind = ConceptKind.fromCode(concept.kind)
          val mode = ConceptCalcMode.fromCode(concept.calcMode)
          val isDeduction = kind == ConceptKind.DEDUCTION_FIXED || kind == ConceptKind.DEDUCTION_PERCENT

          Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (state.enabled) {
              MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            } else {
              MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Text(
                      text = concept.name,
                      style = MaterialTheme.typography.bodyMedium,
                      fontWeight = FontWeight.SemiBold,
                    )
                    StatusBadge(
                      text = if (isDeduction) "Deducción" else "Devengo",
                      containerColor = if (isDeduction) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                      contentColor = if (isDeduction) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                  }
                  val baseHint = when (mode) {
                    ConceptCalcMode.FIXED -> "${formatEuro(concept.defaultAmount)} / mes"
                    ConceptCalcMode.PERCENT_OF_BASE -> "${concept.defaultAmount}% sobre salario base"
                    ConceptCalcMode.PER_UNIT -> "${formatEuro(concept.defaultAmount)} / unidad"
                  }
                  Text(
                    text = "${concept.code} · $baseHint",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Switch(
                  checked = state.enabled,
                  onCheckedChange = { checked -> onToggleConcept(concept, checked) },
                )
              }

              AnimatedVisibility(visible = state.enabled) {
                Column(
                  modifier = Modifier.fillMaxWidth(),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  if (mode == ConceptCalcMode.PER_UNIT) {
                    BoundDecimalField(
                      numericValue = state.units,
                      onNumericValueChange = { v ->
                        onUpdateConceptUnits(concept, v ?: 0.0)
                      },
                      label = "Unidades",
                      modifier = Modifier.fillMaxWidth(),
                    )
                  }
                  BoundDecimalField(
                    numericValue = state.overrideAmount,
                    onNumericValueChange = { v ->
                      onUpdateConceptOverride(concept, v)
                    },
                    label = "Importe manual (€ opcional)",
                    suffix = "€",
                    allowBlank = true,
                    modifier = Modifier.fillMaxWidth(),
                  )
                }
              }
            }
          }
        }

        if (draft.adHocConcepts.isNotEmpty()) {
          HorizontalDivider()
          Text("Conceptos puntuales (solo para esta exportación)", style = MaterialTheme.typography.labelMedium)
          draft.adHocConcepts.forEach { adHoc ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(adHoc.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                  if (adHoc.isDeduction) "Deducción puntual: -${formatEuro(adHoc.amount)}" else "Devengo puntual: +${formatEuro(adHoc.amount)}",
                  style = MaterialTheme.typography.bodySmall,
                  color = if (adHoc.isDeduction) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                )
              }
              IconButton(onClick = { onRemoveAdHocConcept(adHoc.localId) }) {
                Icon(Icons.Default.DeleteOutline, contentDescription = "Quitar concepto puntual")
              }
            }
          }
        }
      }
    }

    item { Spacer(modifier = Modifier.height(12.dp)) }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddAdHocConceptDialog(
  onDismiss: () -> Unit,
  onAdd: (String, Boolean, Double, Boolean) -> Unit,
) {
  var name by remember { mutableStateOf("") }
  var amountText by remember { mutableStateOf("") }
  var isDeduction by remember { mutableStateOf(false) }
  var tributaIRPF by remember { mutableStateOf(true) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Concepto puntual") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          "Solo se aplica a este cálculo y no se guarda en la base local.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          FilterChip(
            selected = !isDeduction,
            onClick = { isDeduction = false },
            label = { Text("Devengo (+)") },
          )
          FilterChip(
            selected = isDeduction,
            onClick = { isDeduction = true },
            label = { Text("Deducción (-)") },
          )
        }
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Descripción") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        DecimalNumberField(
          value = amountText,
          onValueChange = { amountText = it },
          label = "Importe (€)",
          suffix = "€",
          modifier = Modifier.fillMaxWidth(),
        )
        if (!isDeduction) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("Tributa a IRPF", style = MaterialTheme.typography.bodySmall)
            Switch(checked = tributaIRPF, onCheckedChange = { tributaIRPF = it })
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val amt = amountText.toDoubleOrNull() ?: 0.0
          if (name.isNotBlank() && amt > 0.0) {
            onAdd(name, isDeduction, amt, tributaIRPF)
          }
        },
        enabled = name.isNotBlank() && (amountText.toDoubleOrNull() ?: 0.0) > 0.0,
      ) {
        Text("Añadir")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancelar")
      }
    },
  )
}

@Composable
private fun ConvenioGuideDialog(
  selectedYear: Int,
  onDismiss: () -> Unit,
) {
  val annualHours = ConvenioRules.annualWorkHours(selectedYear)
  val halfDiet = ConvenioRules.halfDietRate(selectedYear)
  val fullDiet = ConvenioRules.fullDietRate(selectedYear)
  val prizeChef = ConvenioRules.annualFixedPrize(selectedYear, "EM-JF1")
  val prizeOfficer = ConvenioRules.annualFixedPrize(selectedYear, "EM-OF1")
  val prizeAux = ConvenioRules.annualFixedPrize(selectedYear, "EM-AUX")
  val prizeWorker = ConvenioRules.annualFixedPrize(selectedYear, "OB-PEO")

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Convenio Aderezo 2023–2027") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "Resumen oficial para el año $selectedYear (Sevilla y Provincia):",
          style = MaterialTheme.typography.labelLarge,
        )
        Text(
          text = "• Art. 19 y 26 Baja Médica / AT: Reserva de puesto de trabajo en IT; en Fijos Discontinuos se mantiene el alta/cotización mientras trabajen llamamientos posteriores y reincorporación al alta. Prima Convenio (Art. 37) solo en días trabajados. Subsidios LGSS: Enf. común 60% (días 4–20) y 75% (día 21+); Accidente laboral 75% desde el día siguiente.",
          style = MaterialTheme.typography.bodySmall,
        )
        Text(
          text = "• Art. 31 Jornada anual: $annualHours horas (1.808 h en 2023; 1.792 h de 2024 a 2027).",
          style = MaterialTheme.typography.bodySmall,
        )
        Text(
          text = "• Art. 32 Vacaciones FD / Contrato: 21 días laborables al año o 0,085 días por cada día trabajado (L-V).",
          style = MaterialTheme.typography.bodySmall,
        )
        Text(
          text = "• Art. 37–38 Pagas Extras: Verano (15 jul.) y Navidad (22 dic.) de 30 días de Salario Base + Antigüedad + 10% Beneficios. Personal anterior al 31/03/2014 en Subalternos, Maestros/Contramaestres y Empleados percibe también Abril y Octubre.",
          style = MaterialTheme.typography.bodySmall,
        )
        Text(
          text = "• Art. 39 Antigüedad: 1 cuatrienio a los 4 años (5%) y 1 trienio a los 7 años (10% máximo).",
          style = MaterialTheme.typography.bodySmall,
        )
        Text(
          text = "• Art. 41 Plus Toxicidad: +10% sobre (Base + Antigüedad + Beneficios) por hora en contacto con piri-piri o jalapeño.",
          style = MaterialTheme.typography.bodySmall,
        )
        Text(
          text = "• Art. 42 Plus Nocturnidad: +25% sobre (Base + Antigüedad) por hora trabajada entre las 22:00 y las 06:00.",
          style = MaterialTheme.typography.bodySmall,
        )
        Text(
          text = "• Art. 44 Dietas ($selectedYear): Media dieta ${formatEuro(halfDiet)} · Dieta completa ${formatEuro(fullDiet)} (exentas IRPF).",
          style = MaterialTheme.typography.bodySmall,
        )
        Text(
          text = "• Art. 45 Premio anual Fijos ($selectedYear): Jefes 1ª/2ª ${formatEuro(prizeChef)} · Oficiales 1ª/2ª ${formatEuro(prizeOfficer)} · Aux. Adm. ${formatEuro(prizeAux)} · Resto Fijos ${formatEuro(prizeWorker)}.",
          style = MaterialTheme.typography.bodySmall,
        )
      }
    },
    confirmButton = {
      Button(onClick = onDismiss) {
        Text("Entendido")
      }
    },
  )
}

private suspend fun shareExportFile(
  context: Context,
  payslip: CalculatedPayslip,
  format: ExportFormat,
  onNotify: (String) -> Unit,
) {
  val result = runCatching {
    withContext(Dispatchers.IO) {
      if (format == ExportFormat.PDF) {
        PayrollPdfExporter.createTempPdfFile(context, payslip)
      } else {
        PayrollExcelExporter.createTempExcelFile(context, payslip)
      }
    }
  }
  result.onSuccess { file ->
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
      type = format.mimeType
      putExtra(Intent.EXTRA_STREAM, uri)
      putExtra(Intent.EXTRA_SUBJECT, "Nómina ${payslip.workerName} - ${payslip.periodLabel}")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(shareIntent, "Exportar nómina (${format.label})"))
  }.onFailure { err ->
    onNotify("No se pudo generar el archivo: ${err.localizedMessage}")
  }
}
