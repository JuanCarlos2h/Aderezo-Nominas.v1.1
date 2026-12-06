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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.PayrollDatabase
import com.example.data.local.SalaryTablesRepository
import com.example.data.remote.AppReleaseConfig
import com.example.data.remote.AppSettingsConfig
import com.example.data.remote.CloudProfileState
import com.example.data.remote.CloudUserRepository
import com.example.data.remote.TrialPolicy
import com.example.data.remote.UserProfile
import com.example.data.remote.WhatsAppOtpService
import com.example.ui.AdminScreen
import com.example.ui.CalculatorScreen
import com.example.ui.ConceptsAndCompanyScreen
import com.example.ui.GoogleAuthGateScreen
import com.example.ui.MainViewModel
import com.example.ui.MandatoryUpdateDialog
import com.example.ui.SalaryTablesScreen
import com.example.ui.UpdateAvailableBanner
import com.example.ui.UserRegistrationAndWhatsAppScreen
import com.example.ui.WelcomeScreen
import com.example.ui.attemptAutoGoogleSignIn
import com.example.ui.launchValidatedHttpsUrl
import com.example.ui.signOutCompletely
import com.example.ui.theme.NominaProTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

private enum class AppDestination(
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
) {
  CALCULATE("Calcular", Icons.Filled.Calculate, Icons.Outlined.Calculate, "nav_calculate"),
  TABLES("Tablas", Icons.Filled.Layers, Icons.Outlined.Layers, "nav_tables"),
  CONCEPTS("Conceptos", Icons.AutoMirrored.Filled.ReceiptLong, Icons.AutoMirrored.Outlined.ReceiptLong, "nav_concepts"),
  ADMIN("Admin", Icons.Filled.AdminPanelSettings, Icons.Outlined.AdminPanelSettings, "nav_admin"),
}

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    val dao = PayrollDatabase.getInstance(applicationContext).payrollDao()
    val repository = SalaryTablesRepository(dao)

    setContent {
      NominaProTheme {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var showWelcome by rememberSaveable { mutableStateOf(true) }
        var currentUser by remember { mutableStateOf<FirebaseUser?>(Firebase.auth.currentUser) }

        DisposableEffect(Unit) {
          val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
          }
          Firebase.auth.addAuthStateListener(listener)
          onDispose {
            Firebase.auth.removeAuthStateListener(listener)
          }
        }

        LaunchedEffect(Unit) {
          attemptAutoGoogleSignIn(context)
        }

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
            val activeUser = currentUser
            if (activeUser == null) {
              GoogleAuthGateScreen()
            } else {
              key(activeUser.uid) {
                val cloudRepository = remember(activeUser.uid) { CloudUserRepository(applicationContext) }
                val isAdmin = remember(activeUser.uid, activeUser.email, activeUser.isEmailVerified) {
                  cloudRepository.isCurrentUserAdmin()
                }
                val profileFlow = remember(activeUser.uid) { cloudRepository.observeUserProfile(activeUser.uid) }
                val settingsFlow = remember(activeUser.uid) { cloudRepository.observeAppSettings() }
                val releaseFlow = remember(activeUser.uid) { cloudRepository.observeAppRelease() }
                val adminUsersFlow = remember(activeUser.uid, isAdmin) {
                  if (isAdmin) cloudRepository.observeAllUsersForAdmin() else flowOf(emptyList())
                }

                val profileState by profileFlow
                  .collectAsStateWithLifecycle(initialValue = CloudProfileState.Loading)
                val appSettings by settingsFlow
                  .collectAsStateWithLifecycle(initialValue = AppSettingsConfig(tablesLocked = true))
                val appRelease by releaseFlow
                  .collectAsStateWithLifecycle(initialValue = null)

                val loadedProfile = (profileState as? CloudProfileState.Loaded)?.profile
                var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(loadedProfile?.userId, loadedProfile?.verified) {
                  while (true) {
                    nowMs = System.currentTimeMillis()
                    delay(60_000L)
                  }
                }

                val isTrialExpired = loadedProfile != null && !isAdmin &&
                  TrialPolicy.isTrialExpired(loadedProfile, nowMs)
                val requiresCodeGate = loadedProfile == null ||
                  loadedProfile.verificationStatus == "BLOCKED" ||
                  isTrialExpired ||
                  (!loadedProfile.verified && (loadedProfile.verificationStatus == "CODE_SENT" || WhatsAppOtpService.isCloudApiConfigured()))

                if (requiresCodeGate) {
                  UserRegistrationAndWhatsAppScreen(
                    profileState = profileState,
                    appSettings = appSettings,
                    isTrialExpired = isTrialExpired,
                    cloudRepository = cloudRepository,
                    googleEmail = activeUser.email.orEmpty(),
                    onSignedOut = { currentUser = Firebase.auth.currentUser },
                  )
                } else {
                  LaunchedEffect(loadedProfile.appVersionCode) {
                    cloudRepository.syncAppVersionIfNeeded(loadedProfile)
                  }

                  val viewModel: MainViewModel = viewModel(
                    key = activeUser.uid,
                    factory = MainViewModel.Factory(repository),
                  )
                  val canModifyTables = !appSettings.tablesLocked || isAdmin
                  LaunchedEffect(canModifyTables) {
                    viewModel.setCanModifyTables(canModifyTables)
                  }

                  val allUsers by adminUsersFlow
                    .collectAsStateWithLifecycle(initialValue = emptyList())

                  NominaProApp(
                    viewModel = viewModel,
                    userProfile = loadedProfile,
                    nowMs = nowMs,
                    isAdmin = isAdmin,
                    appSettings = appSettings,
                    appRelease = appRelease,
                    allUsersForAdmin = allUsers,
                    cloudRepository = cloudRepository,
                    onSignOut = {
                      scope.launch {
                        signOutCompletely(context)
                        currentUser = Firebase.auth.currentUser
                      }
                    },
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun NominaProApp(
  viewModel: MainViewModel,
  userProfile: UserProfile,
  nowMs: Long,
  isAdmin: Boolean,
  appSettings: AppSettingsConfig,
  appRelease: AppReleaseConfig?,
  allUsersForAdmin: List<UserProfile>,
  cloudRepository: CloudUserRepository,
  onSignOut: () -> Unit,
) {
  val context = LocalContext.current
  val visibleDestinations = remember(isAdmin) {
    if (isAdmin) {
      AppDestination.entries
    } else {
      AppDestination.entries.filter { it != AppDestination.ADMIN }
    }
  }

  var currentDestination by rememberSaveable { mutableStateOf(AppDestination.CALCULATE) }
  LaunchedEffect(isAdmin) {
    if (!isAdmin && currentDestination == AppDestination.ADMIN) {
      currentDestination = AppDestination.CALCULATE
    }
  }

  var dismissedVersionCode by rememberSaveable { mutableStateOf(0L) }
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

  val activeRelease = appRelease
  val hasNewerRelease = activeRelease != null && activeRelease.latestVersionCode > BuildConfig.VERSION_CODE
  if (hasNewerRelease && activeRelease.mandatoryUpdate) {
    MandatoryUpdateDialog(
      release = activeRelease,
      onOpenDownload = { url ->
        if (!launchValidatedHttpsUrl(context, url)) {
          viewModel.notifyMessage("Enlace de actualización no válido.")
        }
      },
      onSignOut = onSignOut,
    )
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 640.dp

    Scaffold(
      contentWindowInsets = WindowInsets.safeDrawing,
      snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
      bottomBar = {
        if (!useRail) {
          NavigationBar {
            visibleDestinations.forEach { dest ->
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
            visibleDestinations.forEach { dest ->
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

        Column(modifier = Modifier.weight(1f).fillMaxSize()) {
          Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              val statusSummary = if (!userProfile.verified && !isAdmin) {
                val remaining = TrialPolicy.formatRemaining(
                  TrialPolicy.remainingTrialMillis(userProfile, nowMs),
                )
                "${userProfile.username} · Prueba 24h ($remaining) · v${BuildConfig.VERSION_NAME}"
              } else {
                "${userProfile.username} · ${userProfile.phoneNumber} · v${BuildConfig.VERSION_NAME}"
              }
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
              ) {
                Icon(
                  imageVector = Icons.Default.VerifiedUser,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = statusSummary,
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Medium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              if (!userProfile.verified && !isAdmin && appSettings.whatsappGroupUrl.startsWith("https://")) {
                IconButton(
                  onClick = {
                    if (!WhatsAppOtpService.openWhatsAppGroup(context, appSettings.whatsappGroupUrl)) {
                      viewModel.notifyMessage("No se pudo abrir el grupo de WhatsApp.")
                    }
                  },
                  modifier = Modifier.testTag("top_whatsapp_group_button"),
                ) {
                  Icon(
                    imageVector = Icons.Default.Groups,
                    contentDescription = "Grupo de WhatsApp",
                    tint = MaterialTheme.colorScheme.primary,
                  )
                }
              }
              IconButton(
                onClick = onSignOut,
                modifier = Modifier.testTag("sign_out_button"),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                  contentDescription = "Cerrar sesión",
                )
              }
            }
          }

          if (hasNewerRelease && !activeRelease.mandatoryUpdate && dismissedVersionCode != activeRelease.latestVersionCode) {
            UpdateAvailableBanner(
              release = activeRelease,
              onDismiss = { dismissedVersionCode = activeRelease.latestVersionCode },
              onOpenDownload = { url ->
                if (!launchValidatedHttpsUrl(context, url)) {
                  viewModel.notifyMessage("Enlace de actualización no válido.")
                }
              },
            )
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
                tablesReadOnly = appSettings.tablesLocked && !isAdmin,
                lockMessage = appSettings.lockMessage,
              )

              AppDestination.CONCEPTS -> ConceptsAndCompanyScreen(
                concepts = concepts,
                onSaveConcept = viewModel::saveConcept,
                onDeleteConcept = viewModel::deleteConcept,
              )

              AppDestination.ADMIN -> AdminScreen(
                users = allUsersForAdmin,
                appSettings = appSettings,
                appRelease = appRelease,
                cloudRepository = cloudRepository,
                onNotify = viewModel::notifyMessage,
              )
            }
          }
        }
      }
    }
  }
}
