package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.PayrollDatabase
import com.example.data.local.SalaryTablesRepository
import com.example.ui.CalculatorScreen
import com.example.ui.ConceptsAndCompanyScreen
import com.example.ui.MainViewModel
import com.example.ui.SalaryTablesScreen
import com.example.ui.WelcomeScreen
import com.example.ui.theme.NominaProTheme

private enum class AppDestination(
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
) {
  CALCULATE("Calcular", Icons.Filled.Calculate, Icons.Outlined.Calculate, "nav_calculate"),
  TABLES("Tablas", Icons.Filled.Layers, Icons.Outlined.Layers, "nav_tables"),
  CONCEPTS("Conceptos", Icons.AutoMirrored.Filled.ReceiptLong, Icons.AutoMirrored.Outlined.ReceiptLong, "nav_concepts"),
}

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    val dao = PayrollDatabase.getInstance(applicationContext).payrollDao()
    val repository = SalaryTablesRepository(dao)

    setContent {
      NominaProTheme {
        val viewModel: MainViewModel = viewModel(factory = MainViewModel.Factory(repository))
        var showWelcome by rememberSaveable { mutableStateOf(true) }

        AnimatedContent(
          targetState = showWelcome,
          transitionSpec = {
            (fadeIn(tween(420)) + scaleIn(initialScale = 0.96f, animationSpec = tween(420)))
              .togetherWith(fadeOut(tween(340)) + scaleOut(targetScale = 1.03f, animationSpec = tween(340)))
          },
          label = "welcome_transition",
        ) { isWelcome ->
          if (isWelcome) {
            WelcomeScreen(onContinue = { showWelcome = false })
          } else {
            NominaProApp(viewModel = viewModel)
          }
        }
      }
    }
  }
}

@Composable
fun NominaProApp(viewModel: MainViewModel) {
  var currentDestination by rememberSaveable { mutableStateOf(AppDestination.CALCULATE) }
  val snackbarHostState = remember { SnackbarHostState() }

  val categories by viewModel.categories.collectAsStateWithLifecycle()
  val brackets by viewModel.brackets.collectAsStateWithLifecycle()
  val concepts by viewModel.concepts.collectAsStateWithLifecycle()
  val draftInput by viewModel.draftInput.collectAsStateWithLifecycle()
  val calculatedPayslip by viewModel.calculatedPayslip.collectAsStateWithLifecycle()

  LaunchedEffect(Unit) {
    viewModel.uiMessages.collect { msg ->
      snackbarHostState.showSnackbar(msg)
    }
  }

  BackHandler(enabled = currentDestination != AppDestination.CALCULATE) {
    currentDestination = AppDestination.CALCULATE
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 640.dp

    Scaffold(
      contentWindowInsets = WindowInsets.safeDrawing,
      snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
      bottomBar = {
        if (!useRail) {
          NavigationBar {
            AppDestination.entries.forEach { dest ->
              val selected = currentDestination == dest
              NavigationBarItem(
                selected = selected,
                onClick = { currentDestination = dest },
                icon = {
                  Icon(
                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                    contentDescription = dest.label,
                  )
                },
                label = { Text(dest.label) },
                modifier = Modifier.testTag(dest.testTag),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
      ) {
        if (useRail) {
          NavigationRail(
            modifier = Modifier.fillMaxHeight(),
            containerColor = MaterialTheme.colorScheme.surface,
          ) {
            AppDestination.entries.forEach { dest ->
              val selected = currentDestination == dest
              NavigationRailItem(
                selected = selected,
                onClick = { currentDestination = dest },
                icon = {
                  Icon(
                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                    contentDescription = dest.label,
                  )
                },
                label = { Text(dest.label) },
                modifier = Modifier.testTag(dest.testTag),
              )
            }
          }
        }

        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
          when (currentDestination) {
            AppDestination.CALCULATE -> CalculatorScreen(
              draft = draftInput,
              categories = categories,
              brackets = brackets,
              concepts = concepts,
              calculatedPayslip = calculatedPayslip,
              onUpdateDraft = viewModel::updateDraft,
              onSelectYear = viewModel::selectTableYear,
              onSelectRegimeCode = viewModel::selectRegimeCode,
              onToggleConcept = viewModel::toggleConcept,
              onUpdateConceptUnits = viewModel::updateConceptUnits,
              onUpdateConceptOverride = viewModel::updateConceptOverrideAmount,
              onAddAdHocConcept = viewModel::addAdHocConcept,
              onRemoveAdHocConcept = viewModel::removeAdHocConcept,
              onResetDraft = viewModel::resetTransientDraft,
              onNavigateToTables = { currentDestination = AppDestination.TABLES },
              onNotify = viewModel::notifyMessage,
            )

            AppDestination.TABLES -> SalaryTablesScreen(
              categories = categories,
              brackets = brackets,
              onSaveCategory = viewModel::saveCategory,
              onDeleteCategory = viewModel::deleteCategory,
              onCopyTableWithRaise = viewModel::copyTableWithRaise,
              onDeleteTable = viewModel::deleteTable,
              onRestoreOfficialTables = viewModel::restoreOfficialTables,
              onImportCategories = viewModel::importCategories,
              onImportCategoriesFromUri = viewModel::importCategoriesFromUri,
              onNotify = viewModel::notifyMessage,
            )

            AppDestination.CONCEPTS -> ConceptsAndCompanyScreen(
              concepts = concepts,
              onSaveConcept = viewModel::saveConcept,
              onDeleteConcept = viewModel::deleteConcept,
            )
          }
        }
      }
    }
  }
}
