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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.BuildConfig
import com.example.data.remote.AppReleaseConfig
import com.example.data.remote.AppSettingsConfig
import com.example.data.remote.CloudUserRepository
import com.example.data.remote.TrialPolicy
import com.example.data.remote.UserProfile
import com.example.data.remote.WhatsAppOtpService
import com.example.ui.components.DecimalNumberField
import com.example.ui.components.LedgerCard
import com.example.ui.components.SectionHeaderRow
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoAmountLarge
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminScreen(
  users: List<UserProfile>,
  appSettings: AppSettingsConfig,
  appRelease: AppReleaseConfig?,
  cloudRepository: CloudUserRepository,
  onNotify: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var searchQuery by remember { mutableStateOf("") }
  var tablesLockedInput by remember(appSettings.tablesLocked) { mutableStateOf(appSettings.tablesLocked) }
  var lockMessageInput by remember(appSettings.lockMessage) { mutableStateOf(appSettings.lockMessage) }
  var whatsappGroupUrlInput by remember(appSettings.whatsappGroupUrl) { mutableStateOf(appSettings.whatsappGroupUrl) }

  var releaseCodeText by remember(appRelease?.latestVersionCode) {
    mutableStateOf(((appRelease?.latestVersionCode ?: BuildConfig.VERSION_CODE.toLong()) + 1L).toString())
  }
  var releaseNameText by remember(appRelease?.latestVersionName) {
    mutableStateOf(if (appRelease != null) "${appRelease.latestVersionName}.1" else "1.1")
  }
  var releaseNotesText by remember(appRelease?.releaseNotes) {
    mutableStateOf(appRelease?.releaseNotes ?: "Actualización de tablas salariales y mejoras de cálculo.")
  }
  var releaseUrlText by remember(appRelease?.downloadUrl) {
    mutableStateOf(appRelease?.downloadUrl.orEmpty())
  }
  var releaseMandatory by remember(appRelease?.mandatoryUpdate) {
    mutableStateOf(appRelease?.mandatoryUpdate ?: false)
  }

  var issuedCodeDialog by remember { mutableStateOf<Pair<UserProfile, String>?>(null) }

  val filteredUsers = remember(users, searchQuery) {
    val q = searchQuery.trim().lowercase()
    if (q.isEmpty()) {
      users
    } else {
      users.filter {
        it.username.lowercase().contains(q) ||
          it.phoneNumber.lowercase().contains(q) ||
          it.googleEmail.lowercase().contains(q)
      }
    }
  }

  val totalUsers = users.size
  val verifiedCount = users.count { it.verified }
  val pendingCount = users.count { !it.verified && it.verificationStatus != "BLOCKED" }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      LedgerCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)) {
        SectionHeaderRow(
          icon = Icons.Default.AdminPanelSettings,
          title = "Panel de Administración",
          subtitle = "Control único de usuarios WhatsApp, bloqueo de tablas y actualizaciones",
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          AdminStatPill("Total usuarios", "$totalUsers", Modifier.weight(1f))
          AdminStatPill("Verificados", "$verifiedCount", Modifier.weight(1f))
          AdminStatPill("Pendientes", "$pendingCount", Modifier.weight(1f))
        }
      }
    }

    item {
      LedgerCard {
        SectionHeaderRow(
          icon = Icons.Default.Lock,
          title = "Bloqueo de Tablas Salariales",
          subtitle = "Impide que los usuarios modifiquen, borren o adjunten tablas",
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = if (tablesLockedInput) "Tablas BLOQUEADAS para usuarios" else "Tablas editables por usuarios",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
          )
          Switch(
            checked = tablesLockedInput,
            onCheckedChange = { tablesLockedInput = it },
            modifier = Modifier.testTag("admin_tables_lock_switch"),
          )
        }
        OutlinedTextField(
          value = lockMessageInput,
          onValueChange = { lockMessageInput = it },
          label = { Text("Mensaje informativo de bloqueo") },
          maxLines = 2,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = whatsappGroupUrlInput,
          onValueChange = { whatsappGroupUrlInput = it },
          label = { Text("Enlace del grupo de WhatsApp (desbloqueos)") },
          placeholder = { Text("https://chat.whatsapp.com/...") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("admin_whatsapp_group_input"),
        )
        Button(
          onClick = {
            scope.launch {
              cloudRepository.adminUpdateTableLock(tablesLockedInput, lockMessageInput, whatsappGroupUrlInput)
                .onSuccess { onNotify("Configuración de tablas y grupo WhatsApp guardada.") }
                .onFailure { onNotify(it.message ?: "No se pudo guardar la configuración.") }
            }
          },
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("admin_save_lock_button"),
        ) {
          Text("Guardar configuración")
        }
      }
    }

    item {
      LedgerCard {
        SectionHeaderRow(
          icon = Icons.Default.SystemUpdate,
          title = "Enviar Actualización de la App",
          subtitle = "Versión instalada actual: v${BuildConfig.VERSION_NAME} (código ${BuildConfig.VERSION_CODE})",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          DecimalNumberField(
            value = releaseCodeText,
            onValueChange = { releaseCodeText = it },
            label = "Código versión",
            isInteger = true,
            modifier = Modifier.weight(1f),
          )
          OutlinedTextField(
            value = releaseNameText,
            onValueChange = { releaseNameText = it },
            label = { Text("Nombre (ej. 1.2)") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
        }
        OutlinedTextField(
          value = releaseUrlText,
          onValueChange = { releaseUrlText = it },
          label = { Text("Enlace HTTPS de descarga (Play Store / APK)") },
          placeholder = { Text("https://...") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = releaseNotesText,
          onValueChange = { releaseNotesText = it },
          label = { Text("Novedades para los usuarios") },
          minLines = 2,
          maxLines = 4,
          modifier = Modifier.fillMaxWidth(),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Actualización obligatoria",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
          )
          Switch(
            checked = releaseMandatory,
            onCheckedChange = { releaseMandatory = it },
          )
        }
        Button(
          onClick = {
            val code = releaseCodeText.toIntOrNull() ?: 0
            scope.launch {
              cloudRepository.adminPublishAppRelease(
                latestVersionCode = code,
                latestVersionName = releaseNameText,
                releaseNotes = releaseNotesText,
                downloadUrl = releaseUrlText,
                mandatoryUpdate = releaseMandatory,
              ).onSuccess {
                onNotify("Actualización v$releaseNameText publicada a todos los usuarios.")
              }.onFailure {
                onNotify(it.message ?: "No se pudo publicar la actualización.")
              }
            }
          },
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("admin_publish_release_button"),
        ) {
          Text("Publicar actualización")
        }
      }
    }

    item {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        label = { Text("Buscar usuario o teléfono") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
    }

    items(filteredUsers, key = { it.userId }) { user ->
      LedgerCard {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.Top,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(user.username, style = MaterialTheme.typography.titleMedium)
            Text(
              text = "${user.phoneNumber} · ${user.googleEmail}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              StatusBadge(
                text = when {
                  user.verified -> "Desbloqueado"
                  user.verificationStatus == "BLOCKED" -> "Bloqueado"
                  TrialPolicy.isTrialExpired(user) -> "Prueba 24h agotada"
                  else -> "Prueba: ${TrialPolicy.formatRemaining(TrialPolicy.remainingTrialMillis(user))}"
                },
                containerColor = when {
                  user.verified -> MaterialTheme.colorScheme.primaryContainer
                  user.verificationStatus == "BLOCKED" || TrialPolicy.isTrialExpired(user) -> MaterialTheme.colorScheme.errorContainer
                  else -> MaterialTheme.colorScheme.secondaryContainer
                },
                contentColor = when {
                  user.verified -> MaterialTheme.colorScheme.onPrimaryContainer
                  user.verificationStatus == "BLOCKED" || TrialPolicy.isTrialExpired(user) -> MaterialTheme.colorScheme.onErrorContainer
                  else -> MaterialTheme.colorScheme.onSecondaryContainer
                },
              )
              StatusBadge(
                text = "App vCode ${user.appVersionCode}",
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              if (user.role == "ADMIN") {
                StatusBadge(
                  text = "ADMIN",
                  containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                  contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                )
              }
            }
          }
        }

        if (user.role != "ADMIN") {
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Button(
              onClick = {
                scope.launch {
                  cloudRepository.adminIssueWhatsAppCode(user.userId)
                    .onSuccess { code ->
                      issuedCodeDialog = user to code
                      WhatsAppOtpService.openAdminWhatsApp(
                        context = context,
                        phoneKeyDigits = user.phoneKey,
                        username = user.username,
                        code = code,
                      )
                    }
                    .onFailure {
                      onNotify(it.message ?: "No se pudo generar el código.")
                    }
                }
              },
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
              Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Enviar WhatsApp")
            }

            val isBlocked = user.verificationStatus == "BLOCKED"
            OutlinedButton(
              onClick = {
                scope.launch {
                  cloudRepository.adminSetUserBlocked(user.userId, !isBlocked)
                    .onSuccess {
                      onNotify(if (isBlocked) "Usuario ${user.username} reactivado." else "Usuario ${user.username} bloqueado.")
                    }
                    .onFailure { onNotify(it.message ?: "Error al actualizar usuario.") }
                }
              },
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
              colors = ButtonDefaults.outlinedButtonColors(
                contentColor = if (isBlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
              ),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
              Icon(
                if (isBlocked) Icons.Default.CheckCircle else Icons.Default.Block,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(if (isBlocked) "Reactivar" else "Bloquear")
            }
          }
          if (!user.verified && user.verificationStatus != "BLOCKED") {
            Spacer(modifier = Modifier.height(6.dp))
            Button(
              onClick = {
                scope.launch {
                  cloudRepository.adminVerifyUserDirectly(user.userId)
                    .onSuccess { onNotify("Usuario ${user.username} desbloqueado para siempre.") }
                    .onFailure { onNotify(it.message ?: "No se pudo desbloquear al usuario.") }
                }
              },
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
              Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Desbloquear usuario definitivamente")
            }
          }
        }
      }
    }

    item { Spacer(modifier = Modifier.height(24.dp)) }
  }

  val activeDialog = issuedCodeDialog
  if (activeDialog != null) {
    val (targetUser, code) = activeDialog
    AlertDialog(
      onDismissRequest = { issuedCodeDialog = null },
      title = { Text("Código para ${targetUser.username}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Se ha activado el código de verificación válido durante 24 horas para ${targetUser.phoneNumber}:",
            style = MaterialTheme.typography.bodySmall,
          )
          Text(
            text = code,
            style = MonoAmountLarge,
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = "Si WhatsApp no se abrió automáticamente, pulsa «Abrir WhatsApp».",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      },
      confirmButton = {
        Button(onClick = {
          val opened = WhatsAppOtpService.openAdminWhatsApp(
            context = context,
            phoneKeyDigits = targetUser.phoneKey,
            username = targetUser.username,
            code = code,
          )
          if (!opened) {
            onNotify("No se encontró WhatsApp instalado. Comparte el código $code con ${targetUser.phoneNumber}.")
          }
        }) {
          Text("Abrir WhatsApp")
        }
      },
      dismissButton = {
        TextButton(onClick = { issuedCodeDialog = null }) { Text("Cerrar") }
      },
    )
  }
}

@Composable
private fun AdminStatPill(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = MaterialTheme.colorScheme.surface,
    shape = MaterialTheme.shapes.small,
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
      Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}
