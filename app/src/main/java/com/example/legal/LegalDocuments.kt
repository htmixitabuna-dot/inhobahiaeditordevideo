package com.example.legal

import android.content.Context
import com.example.data.UserProfileDoc
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class LegalSection(
  val title: String,
  val body: String,
)

enum class LegalDocType {
  TERMS,
  PRIVACY,
}

object LegalDocuments {
  const val CURRENT_TERMS_VERSION = "1.0.0"
  const val TERMS_UPDATED_DATE = "07/12/2026"
  const val SUPPORT_EMAIL = "htmixitabuna@gmail.com"

  val termsOfUseSections =
    listOf(
      LegalSection(
        title = "1. SOBRE O APP",
        body =
          "Este aplicativo é uma ferramenta de edição de vídeo. O usuário é responsável por todo conteúdo que ele cria, edita, sobe e publica.",
      ),
      LegalSection(
        title = "2. CONTA DO USUÁRIO",
        body =
          "Para usar o app, o usuário deve criar uma conta com Google ou E-mail. O usuário é responsável por manter sua senha segura e não compartilhar sua conta.",
      ),
      LegalSection(
        title = "3. ARMAZENAMENTO",
        body =
          "Os vídeos, fotos e áudios do usuário ficam salvos na conta Google dele e/ou no armazenamento vinculado a conta dele. O aplicativo não se responsabiliza por vídeos apagados pelo próprio usuário ou por falta de espaço na conta Google do usuário.",
      ),
      LegalSection(
        title = "4. CONTEÚDO PROIBIDO",
        body =
          "É proibido subir, editar ou compartilhar conteúdo ilegal, pornográfico envolvendo menores, violento, que incentive crime, discurso de ódio ou que viole direitos autorais de terceiros. Contas que violarem podem ser suspensas sem aviso.",
      ),
      LegalSection(
        title = "5. DIREITOS AUTORAIS",
        body =
          "O usuário declara que tem direito de usar os vídeos, músicas e imagens que ele sobe. O app não se responsabiliza por uso indevido de conteúdo de terceiros.",
      ),
      LegalSection(
        title = "6. DISPONIBILIDADE",
        body =
          "O app pode ficar fora do ar para manutenção, atualização ou falha de internet. Não garantimos funcionamento 100% do tempo.",
      ),
      LegalSection(
        title = "7. CONTA DE TESTE",
        body =
          "Durante o período de testes, o app pode ter erros, lentidão e perda temporária de dados. O usuário testador entende que o app ainda está em desenvolvimento.",
      ),
      LegalSection(
        title = "8. CANCELAMENTO",
        body =
          "O usuário pode excluir sua conta a qualquer momento em Perfil > Excluir minha conta. Ao excluir, todos os seus vídeos da Biblioteca serão apagados.",
      ),
      LegalSection(
        title = "9. MUDANÇA NOS TERMOS",
        body =
          "Podemos atualizar os termos a qualquer momento. O usuário será avisado dentro do app.",
      ),
      LegalSection(
        title = "10. CONTATO",
        body =
          "Para dúvidas, suporte ou denúncia, usar o e-mail de suporte dentro do app: $SUPPORT_EMAIL",
      ),
    )

  val privacyPolicySections =
    listOf(
      LegalSection(
        title = "1. QUAIS DADOS COLETAMOS",
        body =
          "Nome, foto de perfil, e-mail, ID da conta, vídeos e arquivos que o usuário sobe para editar, e dados de uso do app como cliques e erros para melhorar o app.",
      ),
      LegalSection(
        title = "2. PARA QUE USAMOS",
        body =
          "Para criar a conta, mostrar a Biblioteca do usuário, salvar os projetos dele, corrigir erros e melhorar a experiência.",
      ),
      LegalSection(
        title = "3. ONDE FICAM OS DADOS",
        body =
          "Os vídeos ficam salvos na conta Google do próprio usuário e no Firebase Storage, em pasta separada por usuário. Nenhum usuário tem acesso aos vídeos de outro usuário.",
      ),
      LegalSection(
        title = "4. NÃO VENDEMOS DADOS",
        body =
          "Não vendemos, alugamos ou compartilhamos os dados pessoais e vídeos do usuário com terceiros para propaganda.",
      ),
      LegalSection(
        title = "5. COMPARTILHAMENTO NECESSÁRIO",
        body =
          "Só compartilhamos dados com serviços essenciais para o app funcionar, como Google Firebase para login e armazenamento e serviços de transcrição de voz para gerar legendas.",
      ),
      LegalSection(
        title = "6. COOKIES E ANALYTICS",
        body =
          "Podemos usar ferramentas para entender como o app é usado, sem identificar o usuário pessoalmente.",
      ),
      LegalSection(
        title = "7. SEGURANÇA",
        body =
          "Usamos login do Google, senha criptografada e regras de acesso por usuário. Mesmo assim, nenhum sistema é 100% seguro.",
      ),
      LegalSection(
        title = "8. DIREITOS DO USUÁRIO",
        body =
          "O usuário pode a qualquer momento ver seus dados, baixar seus vídeos, sair da conta e pedir a exclusão total da conta e dos dados em Perfil > Excluir minha conta.",
      ),
      LegalSection(
        title = "9. MENORES DE IDADE",
        body =
          "O app é destinado para maiores de 13 anos. Menores devem usar com autorização de responsável.",
      ),
      LegalSection(
        title = "10. RETENÇÃO",
        body =
          "Mantemos os dados enquanto a conta estiver ativa. Ao excluir a conta, os dados são apagados em até 30 dias.",
      ),
      LegalSection(
        title = "11. ALTERAÇÕES",
        body =
          "Se mudarmos esta política, avisaremos dentro do app antes de continuar o uso.",
      ),
    )

  fun formatAcceptedDateTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return ""
    return SimpleDateFormat("dd/MM/yyyy 'às' HH:mm", Locale("pt", "BR")).format(Date(timestampMs))
  }

  fun needsTermsUpdate(profile: UserProfileDoc?, localAcceptedVersion: String?): Boolean {
    if (profile != null) {
      return profile.termsVersion != CURRENT_TERMS_VERSION
    }
    return localAcceptedVersion != CURRENT_TERMS_VERSION
  }
}

class TermsAcceptanceStore(context: Context) {
  private val prefs =
    context.applicationContext.getSharedPreferences("editor_terms_acceptance", Context.MODE_PRIVATE)

  fun markPendingPreAuthAcceptance(accepted: Boolean) {
    if (accepted) {
      prefs
        .edit()
        .putString("pending_version", LegalDocuments.CURRENT_TERMS_VERSION)
        .putLong("pending_at_ms", System.currentTimeMillis())
        .apply()
    } else {
      prefs.edit().remove("pending_version").remove("pending_at_ms").apply()
    }
  }

  fun consumePendingPreAuthAcceptance(): Boolean {
    val v = prefs.getString("pending_version", null)
    prefs.edit().remove("pending_version").remove("pending_at_ms").apply()
    return v == LegalDocuments.CURRENT_TERMS_VERSION
  }

  fun saveAcceptedForUser(uid: String, version: String = LegalDocuments.CURRENT_TERMS_VERSION, atMs: Long = System.currentTimeMillis()) {
    prefs
      .edit()
      .putString("version_$uid", version)
      .putLong("accepted_at_ms_$uid", atMs)
      .apply()
  }

  fun getAcceptedVersionForUser(uid: String): String? = prefs.getString("version_$uid", null)

  fun getAcceptedAtMsForUser(uid: String): Long = prefs.getLong("accepted_at_ms_$uid", 0L)

  fun clearUser(uid: String) {
    prefs.edit().remove("version_$uid").remove("accepted_at_ms_$uid").apply()
  }
}
