package com.example.auth

import android.content.Context
import android.util.Patterns
import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.auth.auth
import kotlinx.coroutines.tasks.await

class AuthLockoutManager(context: Context) {
  private val prefs =
    context.applicationContext.getSharedPreferences("editor_auth_lockout", Context.MODE_PRIVATE)

  fun getRemainingLockSeconds(): Int {
    val lockedUntil = prefs.getLong("locked_until_ms", 0L)
    val now = System.currentTimeMillis()
    if (lockedUntil <= now) {
      if (lockedUntil > 0L) {
        prefs.edit().putLong("locked_until_ms", 0L).putInt("failed_count", 0).apply()
      }
      return 0
    }
    return (((lockedUntil - now) + 999L) / 1000L).toInt().coerceAtLeast(1)
  }

  fun recordFailedAttempt(): Int {
    val current = prefs.getInt("failed_count", 0) + 1
    if (current >= 3) {
      val until = System.currentTimeMillis() + 60_000L
      prefs.edit().putInt("failed_count", 3).putLong("locked_until_ms", until).apply()
      return 60
    }
    prefs.edit().putInt("failed_count", current).apply()
    return 0
  }

  fun getFailedCount(): Int = prefs.getInt("failed_count", 0)

  fun resetAttempts() {
    prefs.edit().putInt("failed_count", 0).putLong("locked_until_ms", 0L).apply()
  }
}

sealed interface EmailAuthResult {
  data class Success(val user: FirebaseUser, val verificationEmailSent: Boolean = false) :
    EmailAuthResult

  data class Failure(val message: String, val lockSeconds: Int = 0) : EmailAuthResult
}

object EmailAuthHelper {
  fun isValidEmail(email: String): Boolean {
    val trimmed = email.trim()
    return trimmed.isNotEmpty() && Patterns.EMAIL_ADDRESS.matcher(trimmed).matches()
  }

  suspend fun registerWithEmail(
    name: String,
    email: String,
    password: String,
    confirmPassword: String,
  ): EmailAuthResult {
    val cleanName = name.trim()
    val cleanEmail = email.trim()
    if (cleanName.isEmpty()) {
      return EmailAuthResult.Failure("Digite seu nome para criar a conta.")
    }
    if (!isValidEmail(cleanEmail)) {
      return EmailAuthResult.Failure("Digite um e-mail válido.")
    }
    if (password.length < 8) {
      return EmailAuthResult.Failure("A senha precisa ter pelo menos 8 caracteres.")
    }
    if (password != confirmPassword) {
      return EmailAuthResult.Failure("As senhas não coincidem.")
    }

    return try {
      val res = Firebase.auth.createUserWithEmailAndPassword(cleanEmail, password).await()
      val user =
        res.user ?: return EmailAuthResult.Failure("Não foi possível concluir o cadastro.")
      try {
        val profileUpdates =
          UserProfileChangeRequest.Builder().setDisplayName(cleanName).build()
        user.updateProfile(profileUpdates).await()
      } catch (_: Exception) {}

      var sentVerification = false
      try {
        user.sendEmailVerification().await()
        sentVerification = true
      } catch (_: Exception) {}

      EmailAuthResult.Success(user = user, verificationEmailSent = sentVerification)
    } catch (e: Exception) {
      EmailAuthResult.Failure(mapFirebaseAuthError(e))
    }
  }

  suspend fun loginWithEmail(
    email: String,
    password: String,
    lockoutManager: AuthLockoutManager,
  ): EmailAuthResult {
    val rem = lockoutManager.getRemainingLockSeconds()
    if (rem > 0) {
      return EmailAuthResult.Failure(
        message = "Muitas tentativas incorretas. Tentar de novo em 1 minuto (${rem}s).",
        lockSeconds = rem,
      )
    }
    val cleanEmail = email.trim()
    if (!isValidEmail(cleanEmail)) {
      return EmailAuthResult.Failure("Digite um e-mail válido.")
    }
    if (password.isEmpty()) {
      return EmailAuthResult.Failure("Digite sua senha.")
    }

    return try {
      val res = Firebase.auth.signInWithEmailAndPassword(cleanEmail, password).await()
      val user = res.user ?: return EmailAuthResult.Failure("Falha ao entrar.")
      lockoutManager.resetAttempts()
      EmailAuthResult.Success(user = user)
    } catch (e: Exception) {
      val isCredentialError =
        e is FirebaseAuthInvalidCredentialsException ||
          e is FirebaseAuthInvalidUserException ||
          (e as? FirebaseAuthException)?.errorCode in
            setOf("ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL", "ERROR_USER_NOT_FOUND")
      if (isCredentialError) {
        val lockedSecs = lockoutManager.recordFailedAttempt()
        if (lockedSecs > 0) {
          EmailAuthResult.Failure(
            message = "Você errou a senha 3 vezes. Tentar de novo em 1 minuto.",
            lockSeconds = lockedSecs,
          )
        } else {
          val left = 3 - lockoutManager.getFailedCount()
          EmailAuthResult.Failure(
            message = "E-mail ou senha incorretos. Tentativas restantes: $left."
          )
        }
      } else {
        EmailAuthResult.Failure(mapFirebaseAuthError(e))
      }
    }
  }

  suspend fun sendPasswordReset(email: String): Result<Unit> {
    val cleanEmail = email.trim()
    if (!isValidEmail(cleanEmail)) {
      return Result.failure(IllegalArgumentException("Digite um e-mail válido para recuperar a senha."))
    }
    return try {
      Firebase.auth.sendPasswordResetEmail(cleanEmail).await()
      Result.success(Unit)
    } catch (e: Exception) {
      Result.failure(IllegalStateException(mapFirebaseAuthError(e)))
    }
  }

  suspend fun resendVerificationEmail(): Result<Unit> {
    val user = Firebase.auth.currentUser
      ?: return Result.failure(IllegalStateException("Nenhuma conta ativa."))
    return try {
      user.sendEmailVerification().await()
      Result.success(Unit)
    } catch (e: Exception) {
      Result.failure(IllegalStateException(mapFirebaseAuthError(e)))
    }
  }

  fun detectAccountType(user: FirebaseUser?): String {
    if (user == null) return "google"
    val hasGoogle = user.providerData.any { it.providerId == "google.com" }
    return if (hasGoogle) "google" else "email"
  }

  fun mapFirebaseAuthError(e: Exception): String {
    val code = (e as? FirebaseAuthException)?.errorCode
    return when {
      code == "ERROR_OPERATION_NOT_ALLOWED" ||
        e.message?.contains("OPERATION_NOT_ALLOWED", ignoreCase = true) == true ->
        "Login por E-mail/Senha ainda não ativado no Console do Firebase (Authentication > Sign-in method). Use 'Continuar com Google' ou ative E-mail/senha no Console."
      e is FirebaseAuthUserCollisionException || code == "ERROR_EMAIL_ALREADY_IN_USE" ->
        "Este e-mail já está cadastrado. Toque em 'Já tem conta? Entrar'."
      e is FirebaseAuthInvalidCredentialsException ||
        e is FirebaseAuthInvalidUserException ||
        code in setOf("ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL", "ERROR_USER_NOT_FOUND") ->
        "E-mail ou senha incorretos."
      e is FirebaseAuthRecentLoginRequiredException ->
        "Por segurança, saia e entre novamente antes de excluir a conta."
      e is FirebaseNetworkException ->
        "Sem conexão com a internet. Verifique seu Wi-Fi ou dados móveis."
      else -> e.localizedMessage ?: "Não foi possível completar a autenticação."
    }
  }
}
