package com.example.ui

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.PayrollConceptEntity
import com.example.data.local.SalaryCategoryEntity
import com.example.data.local.SalaryTablesRepository
import com.example.data.local.SeniorityBracketEntity
import com.example.domain.AdHocConceptDraft
import com.example.domain.CalculatedPayslip
import com.example.domain.PayrollCalculator
import com.example.domain.PayslipDraftInput
import com.example.domain.RegimeCatalog
import com.example.domain.TableRegime
import com.example.domain.daysInMonth
import com.example.domain.defaultWorkingDaysInMonth
import com.example.domain.resolveConceptDefaultState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MainViewModel(
  private val repository: SalaryTablesRepository,
) : ViewModel() {

  val categories: StateFlow<List<SalaryCategoryEntity>> =
    repository.categories.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val brackets: StateFlow<List<SeniorityBracketEntity>> =
    repository.seniorityBrackets.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val concepts: StateFlow<List<PayrollConceptEntity>> =
    repository.concepts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  private val _draftInput = MutableStateFlow(PayslipDraftInput())
  val draftInput: StateFlow<PayslipDraftInput> = _draftInput.asStateFlow()

  private val _uiMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
  val uiMessages: SharedFlow<String> = _uiMessages.asSharedFlow()

  @Volatile
  private var canModifyTables: Boolean = false

  fun setCanModifyTables(allowed: Boolean) {
    canModifyTables = allowed
  }

  val calculatedPayslip: StateFlow<CalculatedPayslip?> = combine(
    categories,
    brackets,
    concepts,
    _draftInput,
  ) { cats, brks, concs, draft ->
    val regimeCats = cats.filter {
      it.tableYear == draft.selectedYear && it.regime == draft.selectedRegimeCode
    }.ifEmpty {
      cats.filter { it.tableYear == draft.selectedYear }
    }
    val selectedCategory = regimeCats.firstOrNull { it.id == draft.selectedCategoryId }
      ?: regimeCats.firstOrNull()
      ?: cats.firstOrNull()
    if (selectedCategory == null) {
      null
    } else {
      PayrollCalculator.calculate(
        draft = draft,
        category = selectedCategory,
        brackets = brks,
        concepts = concs,
      )
    }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

  init {
    viewModelScope.launch(Dispatchers.IO) {
      repository.ensureStarterDataLoaded()
    }
  }

  fun updateDraft(transform: (PayslipDraftInput) -> PayslipDraftInput) {
    _draftInput.update(transform)
  }

  fun selectTableYear(year: Int) {
    _draftInput.update { current ->
      val currentCode = categories.value.firstOrNull { it.id == current.selectedCategoryId }?.code
      val yearCats = categories.value.filter { it.tableYear == year }
      val sameRegimeCats = yearCats.filter { it.regime == current.selectedRegimeCode }
      val matchingCat = sameRegimeCats.firstOrNull { it.code == currentCode }
        ?: sameRegimeCats.firstOrNull()
        ?: yearCats.firstOrNull()
      val nextRegimeCode = matchingCat?.regime ?: current.selectedRegimeCode
      val newWorkedDays = when {
        matchingCat?.unitType == "DAILY_LV" -> current.workedDays.coerceIn(1, 26)
        matchingCat?.unitType == "DAILY_NATURAL" -> daysInMonth(current.periodMonth, year)
        else -> 30
      }
      current.copy(
        selectedYear = year,
        periodYear = year,
        selectedRegimeCode = nextRegimeCode,
        selectedRegime = TableRegime.fromCode(nextRegimeCode),
        selectedCategoryId = matchingCat?.id,
        workedDays = newWorkedDays,
        workingDays = defaultWorkingDaysInMonth(current.periodMonth, year),
        overrideAprilOctoberExtras = null,
      )
    }
  }

  fun selectRegimeCode(regimeCode: String) {
    _draftInput.update { current ->
      val yearCats = categories.value.filter { it.tableYear == current.selectedYear && it.regime == regimeCode }
      val fallbackCat = yearCats.firstOrNull()
        ?: categories.value.firstOrNull { it.regime == regimeCode }
      val targetYear = fallbackCat?.tableYear ?: current.selectedYear
      val newWorkedDays = when {
        fallbackCat?.unitType == "DAILY_LV" -> 21
        fallbackCat?.unitType == "DAILY_NATURAL" -> daysInMonth(current.periodMonth, targetYear)
        else -> 30
      }
      val newWorkingDays = defaultWorkingDaysInMonth(current.periodMonth, targetYear)
      current.copy(
        selectedYear = targetYear,
        periodYear = targetYear,
        selectedRegimeCode = regimeCode,
        selectedRegime = TableRegime.fromCode(regimeCode),
        selectedCategoryId = fallbackCat?.id,
        workedDays = newWorkedDays,
        workingDays = newWorkingDays,
        overrideAprilOctoberExtras = null,
        includeAnnualFixedPrize = if (fallbackCat?.unitType == "DAILY_LV") false else current.includeAnnualFixedPrize,
      )
    }
  }

  fun selectRegime(regime: TableRegime) {
    selectRegimeCode(regime.code)
  }

  fun toggleConcept(concept: PayrollConceptEntity, enabled: Boolean) {
    _draftInput.update { current ->
      val existing = current.conceptAdjustments[concept.id] ?: resolveConceptDefaultState(concept)
      val updatedMap = current.conceptAdjustments.toMutableMap()
      updatedMap[concept.id] = existing.copy(enabled = enabled)
      current.copy(conceptAdjustments = updatedMap)
    }
  }

  fun updateConceptUnits(concept: PayrollConceptEntity, units: Double) {
    _draftInput.update { current ->
      val existing = current.conceptAdjustments[concept.id] ?: resolveConceptDefaultState(concept)
      val updatedMap = current.conceptAdjustments.toMutableMap()
      updatedMap[concept.id] = existing.copy(units = units.coerceAtLeast(0.0), enabled = true)
      current.copy(conceptAdjustments = updatedMap)
    }
  }

  fun updateConceptOverrideAmount(concept: PayrollConceptEntity, overrideAmount: Double?) {
    _draftInput.update { current ->
      val existing = current.conceptAdjustments[concept.id] ?: resolveConceptDefaultState(concept)
      val updatedMap = current.conceptAdjustments.toMutableMap()
      updatedMap[concept.id] = existing.copy(overrideAmount = overrideAmount, enabled = true)
      current.copy(conceptAdjustments = updatedMap)
    }
  }

  fun addAdHocConcept(
    name: String,
    isDeduction: Boolean,
    amount: Double,
    tributaIRPF: Boolean,
  ) {
    val cleanName = name.trim()
    if (cleanName.isBlank() || amount <= 0.0) return
    _draftInput.update { current ->
      val nextId = (current.adHocConcepts.maxOfOrNull { it.localId } ?: 0L) + 1L
      current.copy(
        adHocConcepts = current.adHocConcepts + AdHocConceptDraft(
          localId = nextId,
          name = cleanName,
          isDeduction = isDeduction,
          amount = amount,
          tributaIRPF = tributaIRPF,
        )
      )
    }
  }

  fun removeAdHocConcept(localId: Long) {
    _draftInput.update { current ->
      current.copy(adHocConcepts = current.adHocConcepts.filterNot { it.localId == localId })
    }
  }

  fun resetTransientDraft() {
    val currentRegimeCode = _draftInput.value.selectedRegimeCode
    val currentYear = _draftInput.value.selectedYear
    val currentMonth = _draftInput.value.periodMonth
    val firstCat = categories.value.firstOrNull {
      it.tableYear == currentYear && it.regime == currentRegimeCode
    }
    val newWorkedDays = when {
      firstCat?.unitType == "DAILY_LV" ||
        currentRegimeCode == TableRegime.FIJO_DISCONTINUO.code ||
        currentRegimeCode == TableRegime.CONTRATO.code -> 21
      firstCat?.unitType == "DAILY_NATURAL" -> daysInMonth(currentMonth, currentYear)
      else -> 30
    }
    _draftInput.value = PayslipDraftInput(
      selectedYear = currentYear,
      selectedRegime = TableRegime.fromCode(currentRegimeCode),
      selectedRegimeCode = currentRegimeCode,
      selectedCategoryId = firstCat?.id,
      workedDays = newWorkedDays,
      workingDays = defaultWorkingDaysInMonth(currentMonth, currentYear),
      periodMonth = currentMonth,
      periodYear = currentYear,
      irpfPct = 12.0,
    )
    _uiMessages.tryEmit("Cálculo reiniciado. Las tablas locales permanecen intactas.")
  }

  fun saveCategory(category: SalaryCategoryEntity) {
    if (!canModifyTables) {
      _uiMessages.tryEmit("Las tablas salariales están bloqueadas por el administrador.")
      return
    }
    viewModelScope.launch(Dispatchers.IO) {
      val id = repository.saveCategory(category)
      _draftInput.update { draft ->
        if (draft.selectedCategoryId == null) draft.copy(selectedCategoryId = id) else draft
      }
      _uiMessages.tryEmit("Categoría «${category.name}» guardada en local.")
    }
  }

  fun deleteCategory(category: SalaryCategoryEntity) {
    if (!canModifyTables) {
      _uiMessages.tryEmit("Las tablas salariales están bloqueadas por el administrador.")
      return
    }
    viewModelScope.launch(Dispatchers.IO) {
      repository.deleteCategory(category.id)
      _uiMessages.tryEmit("Categoría «${category.name}» eliminada.")
    }
  }

  fun copyTableWithRaise(
    sourceYear: Int,
    sourceRegime: String,
    targetYear: Int,
    targetRegime: String,
    raisePercent: Double,
  ) {
    if (!canModifyTables) {
      _uiMessages.tryEmit("Las tablas salariales están bloqueadas por el administrador.")
      return
    }
    viewModelScope.launch(Dispatchers.IO) {
      val count = repository.copyTableWithRaise(
        sourceYear = sourceYear,
        sourceRegime = sourceRegime,
        targetYear = targetYear,
        targetRegime = targetRegime,
        raisePercent = raisePercent,
      )
      val targetLabel = RegimeCatalog.shortLabel(targetRegime.trim().ifBlank { sourceRegime })
      if (count > 0) {
        _uiMessages.tryEmit("Tabla «$targetLabel» ($targetYear) guardada con $count categorías.")
      } else {
        _uiMessages.tryEmit("No hay categorías en «${RegimeCatalog.shortLabel(sourceRegime)}» ($sourceYear) para copiar.")
      }
    }
  }

  fun deleteTable(year: Int, regime: String) {
    if (!canModifyTables) {
      _uiMessages.tryEmit("Las tablas salariales están bloqueadas por el administrador.")
      return
    }
    viewModelScope.launch(Dispatchers.IO) {
      repository.deleteTable(year, regime)
      _uiMessages.tryEmit("Tabla «${RegimeCatalog.shortLabel(regime)}» ($year) eliminada.")
    }
  }

  fun restoreOfficialTables() {
    if (!canModifyTables) {
      _uiMessages.tryEmit("Las tablas salariales están bloqueadas por el administrador.")
      return
    }
    viewModelScope.launch(Dispatchers.IO) {
      repository.restoreOfficialTables()
      _uiMessages.tryEmit("Tablas oficiales del Convenio (2023–2027) restauradas en el dispositivo.")
    }
  }

  fun importCategories(
    rawText: String,
    replaceExisting: Boolean,
    targetYear: Int,
    targetRegime: String,
    defaultUnitType: String = RegimeCatalog.defaultUnitType(targetRegime),
  ) {
    if (!canModifyTables) {
      _uiMessages.tryEmit("Las tablas salariales están bloqueadas por el administrador.")
      return
    }
    viewModelScope.launch(Dispatchers.IO) {
      val cleanRegime = targetRegime.trim().ifBlank { TableRegime.FIJO_DISCONTINUO.code }
      val result = repository.importCategoriesFromText(
        rawText = rawText,
        replaceExisting = replaceExisting,
        targetYear = targetYear,
        targetRegime = cleanRegime,
        defaultUnitType = defaultUnitType,
      )
      result.onSuccess { count ->
        _uiMessages.tryEmit("Tabla «${RegimeCatalog.shortLabel(cleanRegime)}» ($targetYear) adjuntada con $count categorías.")
      }.onFailure { err ->
        _uiMessages.tryEmit(err.message ?: "Error al adjuntar la tabla.")
      }
    }
  }

  fun importCategoriesFromUri(
    contentResolver: ContentResolver,
    uri: Uri,
    replaceExisting: Boolean,
    targetYear: Int,
    targetRegime: String,
    defaultUnitType: String,
    onDone: (Boolean) -> Unit = {},
  ) {
    if (!canModifyTables) {
      _uiMessages.tryEmit("Las tablas salariales están bloqueadas por el administrador.")
      onDone(false)
      return
    }
    viewModelScope.launch(Dispatchers.IO) {
      val cleanRegime = targetRegime.trim().ifBlank { TableRegime.FIJO_DISCONTINUO.code }
      val fileName = resolveDisplayName(contentResolver, uri)
      val result = runCatching {
        contentResolver.openInputStream(uri)?.use { stream ->
          repository.importCategoriesFromStream(
            inputStream = stream,
            fileName = fileName,
            replaceExisting = replaceExisting,
            targetYear = targetYear,
            targetRegime = cleanRegime,
            defaultUnitType = defaultUnitType,
          ).getOrThrow()
        } ?: error("No se pudo leer el archivo seleccionado.")
      }
      result.onSuccess { count ->
        _uiMessages.tryEmit("Archivo adjuntado en «${RegimeCatalog.shortLabel(cleanRegime)}» ($targetYear): $count categorías.")
        onDone(true)
      }.onFailure { err ->
        _uiMessages.tryEmit(err.message ?: "No se pudo leer la tabla del archivo.")
        onDone(false)
      }
    }
  }

  private fun resolveDisplayName(contentResolver: ContentResolver, uri: Uri): String? {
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

  fun saveConcept(concept: PayrollConceptEntity) {
    viewModelScope.launch(Dispatchers.IO) {
      repository.saveConcept(concept)
      _uiMessages.tryEmit("Concepto «${concept.name}» guardado en local.")
    }
  }

  fun deleteConcept(concept: PayrollConceptEntity) {
    viewModelScope.launch(Dispatchers.IO) {
      repository.deleteConcept(concept.id)
      _uiMessages.tryEmit("Concepto «${concept.name}» eliminado.")
    }
  }

  fun notifyMessage(message: String) {
    _uiMessages.tryEmit(message)
  }

  class Factory(private val repository: SalaryTablesRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return MainViewModel(repository) as T
    }
  }
}
