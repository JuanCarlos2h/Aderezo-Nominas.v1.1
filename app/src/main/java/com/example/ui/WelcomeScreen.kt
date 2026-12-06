package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import kotlinx.coroutines.delay

@Composable
fun WelcomeScreen(
  onContinue: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var showLogo by remember { mutableStateOf(false) }
  var showText by remember { mutableStateOf(false) }
  var showFeatures by remember { mutableStateOf(false) }
  var progressTarget by remember { mutableFloatStateOf(0f) }

  val animatedProgress by animateFloatAsState(
    targetValue = progressTarget,
    animationSpec = tween(durationMillis = 3200, easing = FastOutSlowInEasing),
    label = "welcome_progress",
  )

  LaunchedEffect(Unit) {
    showLogo = true
    delay(180)
    showText = true
    delay(200)
    showFeatures = true
    progressTarget = 1f
    delay(3300)
    onContinue()
  }

  val backgroundGradient = Brush.linearGradient(
    colors = listOf(
      Color(0xFF0E2338),
      Color(0xFF143B3A),
      Color(0xFF1A5A4A),
    ),
    start = Offset.Zero,
    end = Offset(1000f, 1800f),
  )

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(backgroundGradient),
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      drawCircle(
        color = Color(0xFF727D1B).copy(alpha = 0.22f),
        radius = size.minDimension * 0.42f,
        center = Offset(size.width * 0.12f, size.height * 0.14f),
      )
      drawCircle(
        color = Color(0xFF20B7A4).copy(alpha = 0.18f),
        radius = size.minDimension * 0.48f,
        center = Offset(size.width * 0.92f, size.height * 0.78f),
      )
      drawCircle(
        color = Color.White.copy(alpha = 0.05f),
        radius = size.minDimension * 0.30f,
        center = Offset(size.width * 0.80f, size.height * 0.22f),
      )
    }

    Column(
      modifier = Modifier
        .fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 24.dp, vertical = 24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Column(
        modifier = Modifier.widthIn(max = 480.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        AnimatedVisibility(
          visible = showLogo,
          enter = fadeIn(tween(500)) + scaleIn(
            initialScale = 0.72f,
            animationSpec = spring(
              dampingRatio = Spring.DampingRatioMediumBouncy,
              stiffness = Spring.StiffnessLow,
            ),
          ),
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .size(164.dp)
              .shadow(18.dp, RoundedCornerShape(34.dp), clip = false),
          ) {
            Image(
              painter = painterResource(id = R.drawable.logo_welcome),
              contentDescription = "Logotipo de Aderezo Nóminas",
              contentScale = ContentScale.Fit,
              modifier = Modifier.fillMaxSize(),
            )
          }
        }

        Spacer(modifier = Modifier.height(22.dp))

        AnimatedVisibility(
          visible = showText,
          enter = fadeIn(tween(450)) + slideInVertically(
            initialOffsetY = { it / 3 },
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
          ),
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(
              shape = CircleShape,
              color = Color(0xFF20B7A4).copy(alpha = 0.22f),
              border = BorderStroke(1.dp, Color(0xFF7CE8D8).copy(alpha = 0.55f)),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Icon(
                  imageVector = Icons.Default.LockOpen,
                  contentDescription = null,
                  tint = Color(0xFF9DF5E7),
                  modifier = Modifier.size(16.dp),
                )
                Text(
                  text = "APLICACIÓN LIBRE Y GRATUITA",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Bold,
                  color = Color(0xFFD8FFF9),
                )
              }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
              text = "Aderezo Nóminas",
              style = MaterialTheme.typography.displaySmall,
              color = Color.White,
              textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
              text = "Esta es una app libre y sin anuncios. Accede con tu usuario verificado por WhatsApp para consultar tablas salariales oficiales protegidas y calcular tu nómina.",
              style = MaterialTheme.typography.bodyLarge,
              color = Color.White.copy(alpha = 0.88f),
              textAlign = TextAlign.Center,
            )
          }
        }

        Spacer(modifier = Modifier.height(24.dp))

        AnimatedVisibility(
          visible = showFeatures,
          enter = fadeIn(tween(500)) + slideInVertically(
            initialOffsetY = { it / 4 },
            animationSpec = tween(450),
          ),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            WelcomeHighlightRow(
              icon = Icons.Default.TableChart,
              text = "Tablas salariales oficiales del Convenio 2023–2027 protegidas frente a cambios",
            )
            WelcomeHighlightRow(
              icon = Icons.Default.Calculate,
              text = "Cálculo detallado al céntimo con bajas IT/AT y exportación a PDF y Excel",
            )
            WelcomeHighlightRow(
              icon = Icons.Default.VerifiedUser,
              text = "Acceso único verificado por WhatsApp sin usuarios duplicados",
            )

            Spacer(modifier = Modifier.height(12.dp))

            LinearProgressIndicator(
              progress = { animatedProgress },
              modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(CircleShape),
              color = Color(0xFF7CE8D8),
              trackColor = Color.White.copy(alpha = 0.20f),
            )

            Spacer(modifier = Modifier.height(8.dp))

            Button(
              onClick = onContinue,
              colors = ButtonDefaults.buttonColors(
                containerColor = Color.White,
                contentColor = Color(0xFF0E2338),
              ),
              contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .testTag("welcome_enter_button"),
            ) {
              Text(
                text = "Entrar a la aplicación",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
              )
              Spacer(modifier = Modifier.width(8.dp))
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun WelcomeHighlightRow(
  icon: ImageVector,
  text: String,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = Color.White.copy(alpha = 0.10f),
    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = Color(0xFF9DF5E7),
        modifier = Modifier.size(20.dp),
      )
      Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = Color.White.copy(alpha = 0.94f),
        modifier = Modifier.weight(1f),
      )
    }
  }
}
