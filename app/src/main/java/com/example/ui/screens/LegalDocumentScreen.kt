package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Update
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.legal.LegalDocType
import com.example.legal.LegalDocuments
import com.example.ui.theme.DeepPurple
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.SoftLilac
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun TermsOfUseScreen(
  acceptedVersion: String?,
  acceptedAtFormatted: String?,
  onBack: () -> Unit,
  onAccept: () -> Unit,
) {
  LegalDocumentScreen(
    docType = LegalDocType.TERMS,
    acceptedVersion = acceptedVersion,
    acceptedAtFormatted = acceptedAtFormatted,
    onBack = onBack,
    onAccept = onAccept,
  )
}

@Composable
fun PrivacyPolicyScreen(
  acceptedVersion: String?,
  acceptedAtFormatted: String?,
  onBack: () -> Unit,
  onAccept: () -> Unit,
) {
  LegalDocumentScreen(
    docType = LegalDocType.PRIVACY,
    acceptedVersion = acceptedVersion,
    acceptedAtFormatted = acceptedAtFormatted,
    onBack = onBack,
    onAccept = onAccept,
  )
}

@Composable
fun LegalDocumentScreen(
  docType: LegalDocType,
  acceptedVersion: String? = null,
  acceptedAtFormatted: String? = null,
  onBack: () -> Unit,
  onAccept: () -> Unit,
) {
  BackHandler(onBack = onBack)

  val isTerms = docType == LegalDocType.TERMS
  val title = if (isTerms) "Termos de Uso" else "Política de Privacidade"
  val sections =
    if (isTerms) LegalDocuments.termsOfUseSections else LegalDocuments.privacyPolicySections

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(Brush.verticalGradient(colors = listOf(Color(0xFF140B29), ObsidianBg)))
        .windowInsetsPadding(WindowInsets.safeDrawing),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier = Modifier.fillMaxSize().widthIn(max = 600.dp),
    ) {
      // Top Header
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onBack,
          modifier = Modifier.size(48.dp).testTag("legal_top_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Voltar",
            tint = TextPrimary,
          )
        }
        Icon(
          imageVector = if (isTerms) Icons.Default.Description else Icons.Default.PrivacyTip,
          contentDescription = null,
          tint = SoftLilac,
          modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
          )
          Text(
            text =
              "Versão ${LegalDocuments.CURRENT_TERMS_VERSION} • Atualizado em ${LegalDocuments.TERMS_UPDATED_DATE}",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
          )
        }
      }

      // Scrollable legal content
      Column(
        modifier =
          Modifier.weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (!acceptedVersion.isNullOrBlank()) {
          Surface(
            color = Color(0xFF0E3329),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color(0xFF34D399).copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = Color(0xFF34D399),
                modifier = Modifier.size(18.dp),
              )
              Text(
                text =
                  if (!acceptedAtFormatted.isNullOrBlank())
                    "Você aceitou a versão v$acceptedVersion em $acceptedAtFormatted"
                  else "Versão aceita: v$acceptedVersion",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFA7F3D0),
                fontWeight = FontWeight.SemiBold,
              )
            }
          }
        }

        sections.forEach { section ->
          Surface(
            color = ObsidianCard,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Color(0xFF332452)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = section.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.ExtraBold,
                color = SoftLilac,
              )
              Text(
                text = section.body,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                lineHeight = 21.sp,
              )
            }
          }
        }
        Spacer(modifier = Modifier.height(8.dp))
      }

      // Bottom Footer Buttons ("Voltar" & "Aceito")
      Surface(
        color = Color(0xFF0D0818),
        border = BorderStroke(1.dp, Color(0xFF2D2047)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          OutlinedButton(
            onClick = onBack,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.2.dp, SoftLilac.copy(alpha = 0.6f)),
            modifier =
              Modifier.weight(1f)
                .height(52.dp)
                .testTag(if (isTerms) "terms_back_button" else "privacy_back_button"),
          ) {
            Text("Voltar", color = TextPrimary, fontWeight = FontWeight.Bold)
          }

          Button(
            onClick = onAccept,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = DeepPurple),
            modifier =
              Modifier.weight(1f)
                .height(52.dp)
                .testTag(if (isTerms) "terms_accept_button" else "privacy_accept_button"),
          ) {
            Text("Aceito", color = Color.White, fontWeight = FontWeight.Bold)
          }
        }
      }
    }
  }
}

@Composable
fun TermsUpdatedGateScreen(
  onOpenTerms: () -> Unit,
  onOpenPrivacy: () -> Unit,
  onAcceptAndContinue: () -> Unit,
  isBusy: Boolean,
) {
  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(Color(0xE606040B))
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(24.dp)
        .testTag("terms_updated_gate"),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      color = ObsidianCard,
      shape = RoundedCornerShape(24.dp),
      border = BorderStroke(1.5.dp, SoftLilac.copy(alpha = 0.65f)),
      modifier =
        Modifier.fillMaxWidth()
          .widthIn(max = 460.dp)
          .clickable(enabled = !isBusy) { onAcceptAndContinue() },
    ) {
      Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Icon(
          imageVector = Icons.Default.Update,
          contentDescription = null,
          tint = SoftLilac,
          modifier = Modifier.size(44.dp),
        )

        Text(
          text = "Termos Atualizados (v${LegalDocuments.CURRENT_TERMS_VERSION})",
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.ExtraBold,
          color = TextPrimary,
          textAlign = TextAlign.Center,
        )

        Text(
          text = "Atualizamos nossos termos, toque para aceitar e continuar usando",
          style = MaterialTheme.typography.bodyLarge,
          color = Color(0xFFE9D5FF),
          textAlign = TextAlign.Center,
          fontWeight = FontWeight.SemiBold,
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedButton(
            onClick = onOpenTerms,
            enabled = !isBusy,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, SoftLilac.copy(alpha = 0.6f)),
            modifier = Modifier.weight(1f).height(48.dp).testTag("gate_read_terms_button"),
          ) {
            Text("Termos de Uso", color = SoftLilac, fontSize = 13.sp, fontWeight = FontWeight.Bold)
          }

          OutlinedButton(
            onClick = onOpenPrivacy,
            enabled = !isBusy,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, SoftLilac.copy(alpha = 0.6f)),
            modifier = Modifier.weight(1f).height(48.dp).testTag("gate_read_privacy_button"),
          ) {
            Text("Privacidade", color = SoftLilac, fontSize = 13.sp, fontWeight = FontWeight.Bold)
          }
        }

        Button(
          onClick = onAcceptAndContinue,
          enabled = !isBusy,
          shape = RoundedCornerShape(16.dp),
          colors = ButtonDefaults.buttonColors(containerColor = DeepPurple),
          modifier =
            Modifier.fillMaxWidth()
              .height(54.dp)
              .testTag("gate_accept_terms_button"),
        ) {
          Text(
            text = if (isBusy) "Salvando aceite..." else "Aceitar e continuar usando",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
          )
        }
      }
    }
  }
}
