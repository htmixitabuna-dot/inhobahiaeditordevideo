package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.legal.LegalDocuments
import com.example.ui.theme.DeepPurple
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.SoftLilac
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private enum class ProfileSubScreen {
  MAIN,
  SETTINGS,
  TERMS,
  PRIVACY,
}

@Composable
fun MyAccountScreen(
  name: String,
  email: String,
  photoUrl: String?,
  accountType: String, // "google" | "email"
  isEmailVerified: Boolean,
  driveConnected: Boolean,
  mediaCount: Int,
  projectCount: Int,
  acceptedTermsVersion: String?,
  acceptedTermsAtFormatted: String?,
  isBusy: Boolean,
  statusMessage: String?,
  onBack: () -> Unit,
  onSyncNow: () -> Unit,
  onConnectDrive: () -> Unit,
  onResendVerification: () -> Unit,
  onAcceptCurrentTerms: () -> Unit,
  onSignOut: () -> Unit,
  onConfirmDeleteAccount: () -> Unit,
) {
  var showDeleteDialog by remember { mutableStateOf(false) }
  var subScreen by remember { mutableStateOf(ProfileSubScreen.MAIN) }

  BackHandler {
    when (subScreen) {
      ProfileSubScreen.TERMS,
      ProfileSubScreen.PRIVACY -> subScreen = ProfileSubScreen.SETTINGS
      ProfileSubScreen.SETTINGS -> subScreen = ProfileSubScreen.MAIN
      ProfileSubScreen.MAIN -> if (!isBusy) onBack()
    }
  }

  when (subScreen) {
    ProfileSubScreen.TERMS -> {
      TermsOfUseScreen(
        acceptedVersion = acceptedTermsVersion,
        acceptedAtFormatted = acceptedTermsAtFormatted,
        onBack = { subScreen = ProfileSubScreen.SETTINGS },
        onAccept = {
          onAcceptCurrentTerms()
          subScreen = ProfileSubScreen.SETTINGS
        },
      )
      return
    }

    ProfileSubScreen.PRIVACY -> {
      PrivacyPolicyScreen(
        acceptedVersion = acceptedTermsVersion,
        acceptedAtFormatted = acceptedTermsAtFormatted,
        onBack = { subScreen = ProfileSubScreen.SETTINGS },
        onAccept = {
          onAcceptCurrentTerms()
          subScreen = ProfileSubScreen.SETTINGS
        },
      )
      return
    }

    ProfileSubScreen.SETTINGS -> {
      ProfileSettingsScreen(
        acceptedTermsVersion = acceptedTermsVersion,
        acceptedTermsAtFormatted = acceptedTermsAtFormatted,
        onBack = { subScreen = ProfileSubScreen.MAIN },
        onOpenTerms = { subScreen = ProfileSubScreen.TERMS },
        onOpenPrivacy = { subScreen = ProfileSubScreen.PRIVACY },
      )
      return
    }

    ProfileSubScreen.MAIN -> Unit
  }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(
          Brush.verticalGradient(
            colors = listOf(Color(0xFF140B29), ObsidianBg)
          )
        )
        .windowInsetsPadding(WindowInsets.safeDrawing),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier =
        Modifier.fillMaxSize()
          .widthIn(max = 560.dp)
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // Top Bar
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onBack,
          enabled = !isBusy,
          modifier = Modifier.size(48.dp).testTag("my_account_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Voltar para o editor",
            tint = TextPrimary,
          )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
          text = "Minha Conta (Perfil)",
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          color = TextPrimary,
        )
      }

      // User Card (Foto, Nome, E-mail, Tipo de conta)
      Surface(
        color = ObsidianCard,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, Color(0xFF3E2D63)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(20.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Box(
            modifier =
              Modifier.size(84.dp)
                .clip(CircleShape)
                .background(Color(0xFF2B1B4E))
                .border(2.dp, SoftLilac, CircleShape),
            contentAlignment = Alignment.Center,
          ) {
            if (!photoUrl.isNullOrBlank()) {
              AsyncImage(
                model = photoUrl,
                contentDescription = "Foto de perfil de $name",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
              )
            } else {
              val initial =
                (name.ifBlank { email }.firstOrNull() ?: 'C').uppercaseChar().toString()
              Text(
                text = initial,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = SoftLilac,
              )
            }
          }

          Text(
            text = name.ifBlank { "Criador de Vídeo" },
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )

          Text(
            text = email.ifBlank { "Sem e-mail" },
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )

          Surface(
            color = Color(0xFF251646),
            shape = RoundedCornerShape(99.dp),
            border = BorderStroke(1.dp, SoftLilac.copy(alpha = 0.45f)),
          ) {
            Text(
              text =
                if (accountType == "google") "Tipo de conta: Google"
                else "Tipo de conta: E-mail",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
              color = SoftLilac,
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
          }

          Spacer(modifier = Modifier.height(4.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
          ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Text(
                text = mediaCount.toString(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = TextPrimary,
              )
              Text(
                text = "Vídeos/Mídias",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
              )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Text(
                text = projectCount.toString(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = TextPrimary,
              )
              Text(
                text = "Projetos Salvos",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
              )
            }
          }
        }
      }

      if (accountType == "email" && !isEmailVerified) {
        Surface(
          color = Color(0xFF3B2406),
          shape = RoundedCornerShape(16.dp),
          border = BorderStroke(1.dp, Color(0xFFFBBF24).copy(alpha = 0.6f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Default.MarkEmailUnread,
                contentDescription = null,
                tint = Color(0xFFFDE68A),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "Confirme seu e-mail",
                fontWeight = FontWeight.Bold,
                color = Color(0xFFFDE68A),
              )
            }
            Text(
              text = "Enviamos um link de confirmação para $email para proteger sua Biblioteca.",
              style = MaterialTheme.typography.bodySmall,
              color = Color(0xFFFEF3C7),
            )
            OutlinedButton(
              onClick = onResendVerification,
              enabled = !isBusy,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.height(48.dp).testTag("resend_verification_button"),
            ) {
              Text("Reenviar e-mail de confirmação", color = Color(0xFFFDE68A))
            }
          }
        }
      }

      // Google Drive & Cloud Backup Card
      Surface(
        color = ObsidianCard,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Color(0xFF3E2D63)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector =
                if (driveConnected) Icons.Default.CloudDone else Icons.Default.CloudUpload,
              contentDescription = null,
              tint = if (driveConnected) Color(0xFF34D399) else SoftLilac,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text =
                  if (driveConnected) "Google Drive Conectado ✓"
                  else "Backup no Google Drive",
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
              )
              Text(
                text =
                  if (driveConnected)
                    "Seus vídeos são salvos na pasta 'Biblioteca Editor Pro Inho Bahia' do seu Google Drive."
                  else
                    "Conecte seu Google Drive para guardar uma cópia dos seus vídeos diretamente na sua conta Google.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Button(
              onClick = onSyncNow,
              enabled = !isBusy,
              shape = RoundedCornerShape(14.dp),
              colors = ButtonDefaults.buttonColors(containerColor = DeepPurple),
              modifier =
                Modifier.weight(1f)
                  .height(48.dp)
                  .testTag("my_account_sync_button"),
            ) {
              Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Sincronizar", fontWeight = FontWeight.Bold)
            }

            if (!driveConnected) {
              OutlinedButton(
                onClick = onConnectDrive,
                enabled = !isBusy,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, SoftLilac),
                modifier =
                  Modifier.weight(1f)
                    .height(48.dp)
                    .testTag("my_account_connect_drive_button"),
              ) {
                Text("Permitir Drive", color = SoftLilac, fontWeight = FontWeight.Bold)
              }
            }
          }
        }
      }

      // Perfil > Configurações > Termos e Privacidade entry point
      Surface(
        color = ObsidianCard,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Color(0xFF3E2D63)),
        modifier =
          Modifier.fillMaxWidth()
            .clickable(enabled = !isBusy) { subScreen = ProfileSubScreen.SETTINGS }
            .testTag("profile_settings_button"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(16.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Default.Settings,
            contentDescription = null,
            tint = SoftLilac,
          )
          Spacer(modifier = Modifier.width(12.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Configurações",
              fontWeight = FontWeight.Bold,
              color = TextPrimary,
            )
            Text(
              text = "Termos e Privacidade • Suporte",
              style = MaterialTheme.typography.bodySmall,
              color = TextSecondary,
            )
          }
          Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "Abrir configurações",
            tint = SoftLilac,
          )
        }
      }

      if (!statusMessage.isNullOrBlank()) {
        Surface(
          color = Color(0xFF1F1638),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = statusMessage,
            color = SoftLilac,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(12.dp),
          )
        }
      }

      // Sair da conta
      OutlinedButton(
        onClick = onSignOut,
        enabled = !isBusy,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.2.dp, Color(0xFF6B4FA8)),
        modifier =
          Modifier.fillMaxWidth()
            .height(54.dp)
            .testTag("my_account_sign_out_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.Logout,
          contentDescription = null,
          tint = TextPrimary,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "Sair da conta",
          fontWeight = FontWeight.Bold,
          color = TextPrimary,
        )
      }

      // Excluir minha conta e meus vídeos
      Button(
        onClick = { showDeleteDialog = true },
        enabled = !isBusy,
        shape = RoundedCornerShape(16.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = Color(0xFF7F1D1D),
            contentColor = Color(0xFFFEE2E2),
          ),
        modifier =
          Modifier.fillMaxWidth()
            .height(54.dp)
            .testTag("my_account_delete_account_button"),
      ) {
        if (isBusy) {
          CircularProgressIndicator(
            modifier = Modifier.size(20.dp),
            color = Color.White,
            strokeWidth = 2.dp,
          )
          Spacer(modifier = Modifier.width(8.dp))
        } else {
          Icon(Icons.Default.DeleteForever, contentDescription = null)
          Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
          text = "Excluir minha conta e meus vídeos",
          fontWeight = FontWeight.Bold,
        )
      }

      Spacer(modifier = Modifier.height(12.dp))
    }
  }

  if (showDeleteDialog) {
    AlertDialog(
      onDismissRequest = { if (!isBusy) showDeleteDialog = false },
      containerColor = Color(0xFF170E2B),
      titleContentColor = Color.White,
      textContentColor = Color(0xFFE9D5FF),
      title = {
        Text(
          text = "Excluir conta e todos os vídeos?",
          fontWeight = FontWeight.Bold,
        )
      },
      text = {
        Text(
          "Esta ação é permanente. Sua conta ($email), todos os vídeos da sua Biblioteca, projetos salvos e arquivos na nuvem serão apagados definitivamente."
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showDeleteDialog = false
            onConfirmDeleteAccount()
          },
          colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
          modifier = Modifier.testTag("confirm_delete_account_button"),
        ) {
          Text("Sim, excluir tudo", color = Color.White, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(
          onClick = { showDeleteDialog = false },
          modifier = Modifier.testTag("cancel_delete_account_button"),
        ) {
          Text("Cancelar", color = SoftLilac)
        }
      },
    )
  }
}

@Composable
private fun ProfileSettingsScreen(
  acceptedTermsVersion: String?,
  acceptedTermsAtFormatted: String?,
  onBack: () -> Unit,
  onOpenTerms: () -> Unit,
  onOpenPrivacy: () -> Unit,
) {
  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(Brush.verticalGradient(colors = listOf(Color(0xFF140B29), ObsidianBg)))
        .windowInsetsPadding(WindowInsets.safeDrawing),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier =
        Modifier.fillMaxSize()
          .widthIn(max = 560.dp)
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onBack,
          modifier = Modifier.size(48.dp).testTag("settings_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Voltar para Perfil",
            tint = TextPrimary,
          )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
          text = "Configurações",
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          color = TextPrimary,
        )
      }

      Text(
        text = "Termos e Privacidade",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = SoftLilac,
      )

      Surface(
        color = ObsidianCard,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Color(0xFF3E2D63)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .clickable { onOpenTerms() }
                .padding(16.dp)
                .testTag("settings_open_terms_button"),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Default.Description,
              contentDescription = null,
              tint = SoftLilac,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Termos de Uso",
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
              )
              Text(
                text = "Leia as regras de uso do Editor Pro Inho Bahia",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
              )
            }
            Icon(
              imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
              contentDescription = "Abrir Termos de Uso",
              tint = SoftLilac,
            )
          }

          HorizontalDivider(color = Color(0xFF2E204B))

          Row(
            modifier =
              Modifier.fillMaxWidth()
                .clickable { onOpenPrivacy() }
                .padding(16.dp)
                .testTag("settings_open_privacy_button"),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Default.PrivacyTip,
              contentDescription = null,
              tint = SoftLilac,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Política de Privacidade",
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
              )
              Text(
                text = "Saiba como seus vídeos e dados são protegidos",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
              )
            }
            Icon(
              imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
              contentDescription = "Abrir Política de Privacidade",
              tint = SoftLilac,
            )
          }
        }
      }

      Surface(
        color = ObsidianCard,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFF332452)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = "Registro de Aceite",
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
          )
          Text(
            text =
              if (!acceptedTermsVersion.isNullOrBlank())
                "Versão aceita: v$acceptedTermsVersion" +
                  (if (!acceptedTermsAtFormatted.isNullOrBlank())
                    "\nData e hora: $acceptedTermsAtFormatted"
                  else "")
              else "Versão atual: v${LegalDocuments.CURRENT_TERMS_VERSION}",
            style = MaterialTheme.typography.bodySmall,
            color = SoftLilac,
          )
        }
      }

      Surface(
        color = ObsidianCard,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFF332452)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.padding(16.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Default.Email,
            contentDescription = null,
            tint = SoftLilac,
          )
          Spacer(modifier = Modifier.width(12.dp))
          Column {
            Text(
              text = "E-mail de Suporte",
              fontWeight = FontWeight.Bold,
              color = TextPrimary,
            )
            Text(
              text = LegalDocuments.SUPPORT_EMAIL,
              style = MaterialTheme.typography.bodySmall,
              color = TextSecondary,
            )
          }
        }
      }
    }
  }
}
