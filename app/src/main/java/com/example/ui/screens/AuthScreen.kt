package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.auth.AuthLockoutManager
import com.example.auth.EmailAuthHelper
import com.example.auth.EmailAuthResult
import com.example.legal.LegalDocType
import com.example.ui.theme.DeepPurple
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.SoftLilac
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class AuthScreenMode {
  LANDING,
  REGISTER,
  LOGIN,
}

@Composable
fun AuthScreen(
  isGoogleBusy: Boolean,
  externalError: String?,
  onTermsAcceptedRecorded: (Boolean) -> Unit,
  onGoogleClick: () -> Unit,
  onEmailAuthSuccess: (userId: String, name: String, email: String, verificationSent: Boolean) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val lockoutManager = remember(context) { AuthLockoutManager(context) }

  var mode by remember { mutableStateOf(AuthScreenMode.LANDING) }
  var isBusy by remember { mutableStateOf(false) }
  var errorText by remember { mutableStateOf<String?>(null) }
  var infoText by remember { mutableStateOf<String?>(null) }
  var lockSecondsLeft by remember { mutableIntStateOf(lockoutManager.getRemainingLockSeconds()) }

  // Mandatory Terms & Privacy acceptance
  var acceptedTerms by remember { mutableStateOf(false) }
  var activeLegalDoc by remember { mutableStateOf<LegalDocType?>(null) }

  // Register fields
  var regName by remember { mutableStateOf("") }
  var regEmail by remember { mutableStateOf("") }
  var regPassword by remember { mutableStateOf("") }
  var regConfirmPassword by remember { mutableStateOf("") }
  var regShowPass by remember { mutableStateOf(false) }

  // Login fields
  var loginEmail by remember { mutableStateOf("") }
  var loginPassword by remember { mutableStateOf("") }
  var loginShowPass by remember { mutableStateOf(false) }

  LaunchedEffect(externalError) {
    if (!externalError.isNullOrBlank()) {
      errorText = externalError
    }
  }

  LaunchedEffect(lockSecondsLeft) {
    if (lockSecondsLeft > 0) {
      delay(1000L)
      lockSecondsLeft = lockoutManager.getRemainingLockSeconds()
    }
  }

  if (activeLegalDoc != null) {
    LegalDocumentScreen(
      docType = activeLegalDoc!!,
      onBack = { activeLegalDoc = null },
      onAccept = {
        acceptedTerms = true
        onTermsAcceptedRecorded(true)
        activeLegalDoc = null
      },
    )
    return
  }

  val anyBusy = isBusy || isGoogleBusy

  val fieldColors =
    OutlinedTextFieldDefaults.colors(
      focusedBorderColor = NeonPurple,
      unfocusedBorderColor = Color(0xFF3E2D63),
      focusedTextColor = TextPrimary,
      unfocusedTextColor = TextPrimary,
      focusedContainerColor = ObsidianCard,
      unfocusedContainerColor = ObsidianCard,
      focusedLabelColor = SoftLilac,
      unfocusedLabelColor = TextSecondary,
      cursorColor = NeonPurple,
    )

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(
          Brush.verticalGradient(
            colors = listOf(Color(0xFF140B29), ObsidianBg, Color(0xFF0A0614))
          )
        )
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .imePadding(),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier =
        Modifier.fillMaxSize()
          .widthIn(max = 520.dp)
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 24.dp, vertical = 20.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      // Top Logo + Heading
      Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        if (mode != AuthScreenMode.LANDING) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(
              onClick = {
                if (!anyBusy) {
                  errorText = null
                  infoText = null
                  mode = AuthScreenMode.LANDING
                }
              },
              modifier = Modifier.size(48.dp).testTag("auth_back_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Voltar",
                tint = TextPrimary,
              )
            }
            Text(
              text =
                if (mode == AuthScreenMode.REGISTER) "Criar Conta" else "Entrar na Conta",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
              color = TextPrimary,
            )
          }
          Spacer(modifier = Modifier.height(10.dp))
        }

        Box(
          modifier =
            Modifier.size(if (mode == AuthScreenMode.LANDING) 96.dp else 68.dp)
              .clip(RoundedCornerShape(22.dp))
              .border(2.dp, SoftLilac.copy(alpha = 0.65f), RoundedCornerShape(22.dp))
              .background(ObsidianCard),
          contentAlignment = Alignment.Center,
        ) {
          AsyncImage(
            model = "file:///android_asset/editor_logo.jpg",
            contentDescription = "Logo Editor Pro Inho Bahia",
            contentScale = ContentScale.Crop,
            error = painterResource(id = R.drawable.inho_launcher_icon),
            modifier = Modifier.fillMaxSize(),
          )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
          text = "Editor Pro Inho Bahia",
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.ExtraBold,
          color = TextPrimary,
          textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text =
            when (mode) {
              AuthScreenMode.LANDING -> "Entre para salvar seus vídeos"
              AuthScreenMode.REGISTER ->
                "Crie sua conta para ter sua própria Biblioteca de Mídia na nuvem"
              AuthScreenMode.LOGIN -> "Entre para acessar seus vídeos e projetos salvos"
            },
          style = MaterialTheme.typography.bodyLarge,
          color = SoftLilac,
          textAlign = TextAlign.Center,
        )
      }

      Spacer(modifier = Modifier.height(16.dp))

      // Feedback messages
      Column(modifier = Modifier.fillMaxWidth()) {
        if (!errorText.isNullOrBlank()) {
          Surface(
            color = Color(0xFF3F1320),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color(0xFFF87171).copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
          ) {
            Text(
              text = errorText!!,
              color = Color(0xFFFECACA),
              style = MaterialTheme.typography.bodyMedium,
              modifier = Modifier.padding(14.dp),
            )
          }
        }
        if (!infoText.isNullOrBlank()) {
          Surface(
            color = Color(0xFF0E3329),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color(0xFF34D399).copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
          ) {
            Text(
              text = infoText!!,
              color = Color(0xFFA7F3D0),
              style = MaterialTheme.typography.bodyMedium,
              modifier = Modifier.padding(14.dp),
            )
          }
        }
        if (mode == AuthScreenMode.LOGIN && lockSecondsLeft > 0) {
          Surface(
            color = Color(0xFF451A03),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color(0xFFFBBF24)),
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
          ) {
            Text(
              text = "Tentar de novo em 1 minuto (${lockSecondsLeft}s)",
              color = Color(0xFFFDE68A),
              fontWeight = FontWeight.Bold,
              textAlign = TextAlign.Center,
              modifier = Modifier.fillMaxWidth().padding(14.dp),
            )
          }
        }
      }

      // Main Mode Body
      AnimatedContent(targetState = mode, label = "auth_mode_anim") { currentMode ->
        when (currentMode) {
          AuthScreenMode.LANDING -> {
            Column(
              modifier = Modifier.fillMaxWidth(),
              verticalArrangement = Arrangement.spacedBy(14.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              TermsAcceptanceCheckboxRow(
                checked = acceptedTerms,
                onCheckedChange = { checked ->
                  acceptedTerms = checked
                  onTermsAcceptedRecorded(checked)
                },
                onOpenTerms = { activeLegalDoc = LegalDocType.TERMS },
                onOpenPrivacy = { activeLegalDoc = LegalDocType.PRIVACY },
              )

              // Button 1: White Google Button with colorful "G" (locked unless acceptedTerms)
              Button(
                onClick = {
                  errorText = null
                  infoText = null
                  onTermsAcceptedRecorded(true)
                  onGoogleClick()
                },
                enabled = acceptedTerms && !anyBusy,
                shape = RoundedCornerShape(18.dp),
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = Color(0xFF1F2937),
                    disabledContainerColor = Color.White.copy(alpha = 0.35f),
                    disabledContentColor = Color(0xFF6B7280),
                  ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp),
                modifier =
                  Modifier.fillMaxWidth()
                    .height(58.dp)
                    .testTag("auth_google_continue_button"),
              ) {
                if (isGoogleBusy) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = DeepPurple,
                    strokeWidth = 2.5.dp,
                  )
                  Spacer(modifier = Modifier.width(12.dp))
                  Text(
                    text = "Conectando com Google...",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                  )
                } else {
                  ColorfulGoogleGIcon(modifier = Modifier.size(22.dp))
                  Spacer(modifier = Modifier.width(12.dp))
                  Text(
                    text = "Continuar com Google",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                  )
                }
              }

              // Button 2: Criar conta com E-mail e Senha
              OutlinedButton(
                onClick = {
                  errorText = null
                  infoText = null
                  mode = AuthScreenMode.REGISTER
                },
                enabled = !anyBusy,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.5.dp, SoftLilac.copy(alpha = 0.65f)),
                colors =
                  ButtonDefaults.outlinedButtonColors(
                    containerColor = ObsidianCard,
                    contentColor = TextPrimary,
                  ),
                modifier =
                  Modifier.fillMaxWidth()
                    .height(58.dp)
                    .testTag("auth_go_register_button"),
              ) {
                Icon(
                  imageVector = Icons.Default.Email,
                  contentDescription = null,
                  tint = SoftLilac,
                  modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                  text = "Criar conta com E-mail e Senha",
                  fontSize = 15.sp,
                  fontWeight = FontWeight.SemiBold,
                )
              }

              if (!acceptedTerms) {
                Text(
                  text = "Aceite os Termos de Uso e a Política de Privacidade para liberar o botão Continuar.",
                  style = MaterialTheme.typography.bodySmall,
                  color = Color(0xFFFDE68A),
                  textAlign = TextAlign.Center,
                )
              }

              // Below: Já tem conta? Entrar
              TextButton(
                onClick = {
                  errorText = null
                  infoText = null
                  lockSecondsLeft = lockoutManager.getRemainingLockSeconds()
                  mode = AuthScreenMode.LOGIN
                },
                enabled = !anyBusy,
                modifier =
                  Modifier.height(48.dp)
                    .fillMaxWidth()
                    .testTag("auth_go_login_button"),
              ) {
                Text(
                  text = "Já tem conta? Entrar",
                  color = SoftLilac,
                  fontSize = 15.sp,
                  fontWeight = FontWeight.Bold,
                )
              }
            }
          }

          AuthScreenMode.REGISTER -> {
            Column(
              modifier = Modifier.fillMaxWidth(),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              OutlinedTextField(
                value = regName,
                onValueChange = { regName = it },
                label = { Text("Nome") },
                leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = fieldColors,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().testTag("register_name_input"),
              )

              OutlinedTextField(
                value = regEmail,
                onValueChange = { regEmail = it },
                label = { Text("E-mail") },
                leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = fieldColors,
                keyboardOptions =
                  KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next,
                  ),
                modifier = Modifier.fillMaxWidth().testTag("register_email_input"),
              )

              OutlinedTextField(
                value = regPassword,
                onValueChange = { regPassword = it },
                label = { Text("Senha (mínimo 8 caracteres)") },
                leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                trailingIcon = {
                  IconButton(
                    onClick = { regShowPass = !regShowPass },
                    modifier = Modifier.size(48.dp),
                  ) {
                    Icon(
                      imageVector =
                        if (regShowPass) Icons.Default.VisibilityOff
                        else Icons.Default.Visibility,
                      contentDescription = "Mostrar ou ocultar senha",
                    )
                  }
                },
                visualTransformation =
                  if (regShowPass) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = fieldColors,
                keyboardOptions =
                  KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Next,
                  ),
                modifier = Modifier.fillMaxWidth().testTag("register_password_input"),
              )

              OutlinedTextField(
                value = regConfirmPassword,
                onValueChange = { regConfirmPassword = it },
                label = { Text("Confirmar Senha") },
                leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                visualTransformation =
                  if (regShowPass) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = fieldColors,
                keyboardOptions =
                  KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                  ),
                modifier = Modifier.fillMaxWidth().testTag("register_confirm_password_input"),
              )

              TermsAcceptanceCheckboxRow(
                checked = acceptedTerms,
                onCheckedChange = { checked ->
                  acceptedTerms = checked
                  onTermsAcceptedRecorded(checked)
                },
                onOpenTerms = { activeLegalDoc = LegalDocType.TERMS },
                onOpenPrivacy = { activeLegalDoc = LegalDocType.PRIVACY },
              )

              Button(
                onClick = {
                  errorText = null
                  infoText = null
                  isBusy = true
                  onTermsAcceptedRecorded(true)
                  scope.launch {
                    val res =
                      EmailAuthHelper.registerWithEmail(
                        name = regName,
                        email = regEmail,
                        password = regPassword,
                        confirmPassword = regConfirmPassword,
                      )
                    isBusy = false
                    when (res) {
                      is EmailAuthResult.Success -> {
                        onEmailAuthSuccess(
                          res.user.uid,
                          regName.trim(),
                          res.user.email ?: regEmail.trim(),
                          res.verificationEmailSent,
                        )
                      }
                      is EmailAuthResult.Failure -> {
                        errorText = res.message
                      }
                    }
                  }
                },
                enabled = acceptedTerms && !anyBusy,
                shape = RoundedCornerShape(18.dp),
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = DeepPurple,
                    disabledContainerColor = Color(0xFF31224F),
                    disabledContentColor = Color(0xFF9CA3AF),
                  ),
                modifier =
                  Modifier.fillMaxWidth()
                    .height(56.dp)
                    .testTag("register_submit_button"),
              ) {
                if (isBusy) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = Color.White,
                    strokeWidth = 2.5.dp,
                  )
                  Spacer(modifier = Modifier.width(10.dp))
                }
                Text(
                  text = if (isBusy) "Criando conta..." else "Criar Conta e Continuar",
                  fontSize = 16.sp,
                  fontWeight = FontWeight.Bold,
                  color = Color.White,
                )
              }

              TextButton(
                onClick = {
                  errorText = null
                  infoText = null
                  mode = AuthScreenMode.LOGIN
                },
                enabled = !anyBusy,
                modifier = Modifier.fillMaxWidth().height(48.dp),
              ) {
                Text("Já tem conta? Entrar", color = SoftLilac, fontWeight = FontWeight.SemiBold)
              }
            }
          }

          AuthScreenMode.LOGIN -> {
            Column(
              modifier = Modifier.fillMaxWidth(),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              OutlinedTextField(
                value = loginEmail,
                onValueChange = { loginEmail = it },
                label = { Text("E-mail") },
                leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = fieldColors,
                keyboardOptions =
                  KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next,
                  ),
                modifier = Modifier.fillMaxWidth().testTag("login_email_input"),
              )

              OutlinedTextField(
                value = loginPassword,
                onValueChange = { loginPassword = it },
                label = { Text("Senha") },
                leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                trailingIcon = {
                  IconButton(
                    onClick = { loginShowPass = !loginShowPass },
                    modifier = Modifier.size(48.dp),
                  ) {
                    Icon(
                      imageVector =
                        if (loginShowPass) Icons.Default.VisibilityOff
                        else Icons.Default.Visibility,
                      contentDescription = "Mostrar ou ocultar senha",
                    )
                  }
                },
                visualTransformation =
                  if (loginShowPass) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = fieldColors,
                keyboardOptions =
                  KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                  ),
                modifier = Modifier.fillMaxWidth().testTag("login_password_input"),
              )

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
              ) {
                TextButton(
                  onClick = {
                    errorText = null
                    infoText = null
                    isBusy = true
                    scope.launch {
                      val resetRes = EmailAuthHelper.sendPasswordReset(loginEmail)
                      isBusy = false
                      if (resetRes.isSuccess) {
                        infoText =
                          "Link de recuperação enviado para ${loginEmail.trim()}. Verifique sua caixa de entrada e spam."
                      } else {
                        errorText =
                          resetRes.exceptionOrNull()?.message
                            ?: "Erro ao enviar e-mail de recuperação."
                      }
                    }
                  },
                  enabled = !anyBusy,
                  modifier = Modifier.height(48.dp).testTag("login_forgot_password_button"),
                ) {
                  Text(
                    text = "Esqueci minha senha",
                    color = SoftLilac,
                    fontWeight = FontWeight.SemiBold,
                  )
                }
              }

              Button(
                onClick = {
                  errorText = null
                  infoText = null
                  isBusy = true
                  scope.launch {
                    val res =
                      EmailAuthHelper.loginWithEmail(
                        email = loginEmail,
                        password = loginPassword,
                        lockoutManager = lockoutManager,
                      )
                    isBusy = false
                    when (res) {
                      is EmailAuthResult.Success -> {
                        onEmailAuthSuccess(
                          res.user.uid,
                          res.user.displayName ?: loginEmail.trim().substringBefore("@"),
                          res.user.email ?: loginEmail.trim(),
                          false,
                        )
                      }
                      is EmailAuthResult.Failure -> {
                        errorText = res.message
                        if (res.lockSeconds > 0) lockSecondsLeft = res.lockSeconds
                      }
                    }
                  }
                },
                enabled = !anyBusy && lockSecondsLeft <= 0,
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DeepPurple),
                modifier =
                  Modifier.fillMaxWidth()
                    .height(56.dp)
                    .testTag("login_submit_button"),
              ) {
                if (isBusy) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = Color.White,
                    strokeWidth = 2.5.dp,
                  )
                  Spacer(modifier = Modifier.width(10.dp))
                }
                Text(
                  text =
                    when {
                      lockSecondsLeft > 0 -> "Tentar de novo em 1 minuto"
                      isBusy -> "Entrando..."
                      else -> "Entrar"
                    },
                  fontSize = 16.sp,
                  fontWeight = FontWeight.Bold,
                  color = Color.White,
                )
              }

              TextButton(
                onClick = {
                  errorText = null
                  infoText = null
                  mode = AuthScreenMode.REGISTER
                },
                enabled = !anyBusy,
                modifier = Modifier.fillMaxWidth().height(48.dp),
              ) {
                Text(
                  text = "Não tem conta? Criar conta",
                  color = SoftLilac,
                  fontWeight = FontWeight.SemiBold,
                )
              }
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      Text(
        text = "Sem CPF, sem telefone. Seus vídeos ficam salvos apenas na sua conta.",
        style = MaterialTheme.typography.bodySmall,
        color = TextSecondary,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(bottom = 8.dp),
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TermsAcceptanceCheckboxRow(
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  onOpenTerms: () -> Unit,
  onOpenPrivacy: () -> Unit,
) {
  Surface(
    color = ObsidianCard,
    shape = RoundedCornerShape(14.dp),
    border =
      BorderStroke(
        width = 1.dp,
        color = if (checked) NeonPurple else Color(0xFF43326B),
      ),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
      verticalAlignment = Alignment.Top,
    ) {
      Checkbox(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors =
          CheckboxDefaults.colors(
            checkedColor = NeonPurple,
            uncheckedColor = SoftLilac,
            checkmarkColor = Color.White,
          ),
        modifier = Modifier.size(48.dp).testTag("terms_acceptance_checkbox"),
      )

      Column(
        modifier = Modifier.weight(1f).padding(top = 6.dp, end = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(
          text = "Li e aceito os Termos de Uso e a Política de Privacidade",
          style = MaterialTheme.typography.bodySmall,
          color = TextPrimary,
          fontWeight = FontWeight.Medium,
          modifier = Modifier.clickable { onCheckedChange(!checked) },
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = "Ler Termos",
            style = MaterialTheme.typography.labelMedium,
            color = SoftLilac,
            fontWeight = FontWeight.Bold,
            textDecoration = TextDecoration.Underline,
            modifier =
              Modifier.clickable { onOpenTerms() }
                .padding(vertical = 4.dp)
                .testTag("auth_open_terms_link"),
          )
          Text(
            text = "Ler Privacidade",
            style = MaterialTheme.typography.labelMedium,
            color = SoftLilac,
            fontWeight = FontWeight.Bold,
            textDecoration = TextDecoration.Underline,
            modifier =
              Modifier.clickable { onOpenPrivacy() }
                .padding(vertical = 4.dp)
                .testTag("auth_open_privacy_link"),
          )
        }
      }
    }
  }
}

@Composable
fun ColorfulGoogleGIcon(modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val stroke = size.minDimension * 0.22f
    val inset = stroke / 2f
    val arcSize = Size(size.width - stroke, size.height - stroke)
    val topLeft = Offset(inset, inset)

    // Red top arc
    drawArc(
      color = Color(0xFFEA4335),
      startAngle = -145f,
      sweepAngle = 100f,
      useCenter = false,
      topLeft = topLeft,
      size = arcSize,
      style = Stroke(width = stroke, cap = StrokeCap.Butt),
    )
    // Yellow left arc
    drawArc(
      color = Color(0xFFFBBC05),
      startAngle = 140f,
      sweepAngle = 75f,
      useCenter = false,
      topLeft = topLeft,
      size = arcSize,
      style = Stroke(width = stroke, cap = StrokeCap.Butt),
    )
    // Green bottom arc
    drawArc(
      color = Color(0xFF34A853),
      startAngle = 35f,
      sweepAngle = 105f,
      useCenter = false,
      topLeft = topLeft,
      size = arcSize,
      style = Stroke(width = stroke, cap = StrokeCap.Butt),
    )
    // Blue right arc
    drawArc(
      color = Color(0xFF4285F4),
      startAngle = -5f,
      sweepAngle = 45f,
      useCenter = false,
      topLeft = topLeft,
      size = arcSize,
      style = Stroke(width = stroke, cap = StrokeCap.Butt),
    )
    // Blue horizontal bar
    drawLine(
      color = Color(0xFF4285F4),
      start = Offset(size.width * 0.50f, size.height * 0.50f),
      end = Offset(size.width * 0.96f, size.height * 0.50f),
      strokeWidth = stroke,
      cap = StrokeCap.Butt,
    )
  }
}
