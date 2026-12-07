package com.example.data

import android.util.Log
import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
  CREATE("create"),
  UPDATE("update"),
  DELETE("delete"),
  LIST("list"),
  GET("get"),
  WRITE("write"),
}

fun handleFirestoreError(
  exception: Throwable,
  operationType: OperationType,
  path: String?,
): String {
  val causes = generateSequence(exception) { it.cause }
  val rootError =
    causes.firstOrNull { it is FirebaseFirestoreException }
      ?: causes.firstOrNull { it !is CancellationException }
      ?: exception

  val auth = FirebaseAuth.getInstance()
  val currentUser = auth.currentUser

  val providerInfoList =
    currentUser?.providerData?.map { provider ->
      JSONObject().apply {
        put("providerId", provider.providerId)
        put("email", provider.email)
      }
    } ?: emptyList()

  val authInfoJson =
    JSONObject().apply {
      put("userId", currentUser?.uid)
      put("email", currentUser?.email)
      put("emailVerified", currentUser?.isEmailVerified)
      put("tenantId", currentUser?.tenantId)
      put("providerInfo", JSONArray(providerInfoList))
    }

  val errorInfoJson =
    JSONObject().apply {
      put("error", rootError.message ?: rootError.toString())
      put("operationType", operationType.value)
      put("path", path)
      put("authInfo", authInfoJson)
    }

  val jsonString = errorInfoJson.toString()
  Log.e("FirestoreError", "Firestore Error: $jsonString")
  return jsonString
}

@Keep
@IgnoreExtraProperties
data class UserProfileDoc(
  @DocumentId val id: String = "",
  val userId: String = "",
  val name: String = "",
  val email: String = "",
  val photoUrl: String? = null,
  val accountType: String = "google",
  val driveConnected: Boolean = false,
  val libraryFolderCreated: Boolean = true,
  val termsVersion: String? = null,
  val termsAcceptedAt: Timestamp? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun toCreateMap(uid: String, recordTermsNow: Boolean = false): Map<String, Any> {
    val safeName = name.ifBlank { email.substringBefore("@").ifBlank { "Criador" } }.take(120)
    val safeEmail = email.take(254)
    val safeType = if (accountType == "email") "email" else "google"
    val raw =
      mutableMapOf<String, Any?>(
        "userId" to uid,
        "name" to safeName,
        "email" to safeEmail,
        "photoUrl" to photoUrl?.take(1024)?.takeIf { it.isNotBlank() },
        "accountType" to safeType,
        "driveConnected" to driveConnected,
        "libraryFolderCreated" to libraryFolderCreated,
        "termsVersion" to termsVersion?.take(32)?.takeIf { it.isNotBlank() },
        "termsAcceptedAt" to if (recordTermsNow && !termsVersion.isNullOrBlank()) FieldValue.serverTimestamp() else null,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
      )
    @Suppress("UNCHECKED_CAST")
    return raw.filterValues { it != null } as Map<String, Any>
  }

  fun toUpdateMap(recordTermsNow: Boolean = false): Map<String, Any> {
    val safeName = name.ifBlank { email.substringBefore("@").ifBlank { "Criador" } }.take(120)
    val safeEmail = email.take(254)
    val safeType = if (accountType == "email") "email" else "google"
    val raw =
      mutableMapOf<String, Any?>(
        "name" to safeName,
        "email" to safeEmail,
        "photoUrl" to photoUrl?.take(1024)?.takeIf { it.isNotBlank() },
        "accountType" to safeType,
        "driveConnected" to driveConnected,
        "libraryFolderCreated" to libraryFolderCreated,
        "termsVersion" to termsVersion?.take(32)?.takeIf { it.isNotBlank() },
        "termsAcceptedAt" to if (recordTermsNow && !termsVersion.isNullOrBlank()) FieldValue.serverTimestamp() else null,
        "updatedAt" to FieldValue.serverTimestamp(),
      )
    @Suppress("UNCHECKED_CAST")
    return raw.filterValues { it != null } as Map<String, Any>
  }
}

@Keep
@IgnoreExtraProperties
data class MediaItemDoc(
  @DocumentId val id: String = "",
  val userId: String = "",
  val name: String = "",
  val mediaType: String = "video",
  val mimeType: String = "video/mp4",
  val durationSec: Double = 0.0,
  val sizeBytes: Long = 0L,
  val width: Long = 0L,
  val height: Long = 0L,
  val fps: Long = 30L,
  val favorite: Boolean = false,
  val trashed: Boolean = false,
  val projectIds: List<String> = emptyList(),
  val primaryProjectId: String? = null,
  val primaryProjectName: String? = null,
  val thumbnailDataUrl: String? = null,
  val inlineDataUrl: String? = null,
  val storagePath: String? = null,
  val storageDownloadUrl: String? = null,
  val driveFileId: String? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun toCreateMap(uid: String): Map<String, Any> {
    val safeName = name.ifBlank { "Midia" }.take(200)
    val safeType = if (mediaType in listOf("video", "image", "audio", "music")) mediaType else "video"
    val safeMime = mimeType.ifBlank { "application/octet-stream" }.take(100)
    val safeProjects = projectIds.filter { it.isNotBlank() }.distinct().take(50)
    val raw =
      mutableMapOf<String, Any?>(
        "userId" to uid,
        "name" to safeName,
        "mediaType" to safeType,
        "mimeType" to safeMime,
        "durationSec" to durationSec.coerceIn(0.0, 86400.0),
        "sizeBytes" to sizeBytes.coerceAtLeast(0L),
        "width" to width.coerceIn(0L, 16384L),
        "height" to height.coerceIn(0L, 16384L),
        "fps" to fps.coerceIn(1L, 240L),
        "favorite" to favorite,
        "trashed" to trashed,
        "projectIds" to safeProjects,
        "primaryProjectId" to primaryProjectId?.take(128)?.takeIf { it.isNotBlank() },
        "primaryProjectName" to primaryProjectName?.take(120)?.takeIf { it.isNotBlank() },
        "thumbnailDataUrl" to thumbnailDataUrl?.takeIf { it.isNotBlank() && it.length <= 160000 },
        "inlineDataUrl" to inlineDataUrl?.takeIf { it.isNotBlank() && it.length <= 600000 },
        "storagePath" to storagePath?.take(512)?.takeIf { it.isNotBlank() },
        "storageDownloadUrl" to storageDownloadUrl?.take(2048)?.takeIf { it.isNotBlank() },
        "driveFileId" to driveFileId?.take(256)?.takeIf { it.isNotBlank() },
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
      )
    @Suppress("UNCHECKED_CAST")
    return raw.filterValues { it != null } as Map<String, Any>
  }

  fun toUpdateMap(): Map<String, Any> {
    val safeName = name.ifBlank { "Midia" }.take(200)
    val safeProjects = projectIds.filter { it.isNotBlank() }.distinct().take(50)
    val raw =
      mutableMapOf<String, Any?>(
        "name" to safeName,
        "durationSec" to durationSec.coerceIn(0.0, 86400.0),
        "sizeBytes" to sizeBytes.coerceAtLeast(0L),
        "width" to width.coerceIn(0L, 16384L),
        "height" to height.coerceIn(0L, 16384L),
        "fps" to fps.coerceIn(1L, 240L),
        "favorite" to favorite,
        "trashed" to trashed,
        "projectIds" to safeProjects,
        "primaryProjectId" to primaryProjectId?.take(128)?.takeIf { it.isNotBlank() },
        "primaryProjectName" to primaryProjectName?.take(120)?.takeIf { it.isNotBlank() },
        "thumbnailDataUrl" to thumbnailDataUrl?.takeIf { it.isNotBlank() && it.length <= 160000 },
        "inlineDataUrl" to inlineDataUrl?.takeIf { it.isNotBlank() && it.length <= 600000 },
        "storagePath" to storagePath?.take(512)?.takeIf { it.isNotBlank() },
        "storageDownloadUrl" to storageDownloadUrl?.take(2048)?.takeIf { it.isNotBlank() },
        "driveFileId" to driveFileId?.take(256)?.takeIf { it.isNotBlank() },
        "updatedAt" to FieldValue.serverTimestamp(),
      )
    @Suppress("UNCHECKED_CAST")
    return raw.filterValues { it != null } as Map<String, Any>
  }
}

@Keep
@IgnoreExtraProperties
data class EditorProjectDoc(
  @DocumentId val id: String = "",
  val userId: String = "",
  val name: String = "",
  val aspectRatio: String = "9:16",
  val durationSec: Double = 0.0,
  val trashed: Boolean = false,
  val thumbnailDataUrl: String? = null,
  val projectJson: String = "{}",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun toCreateMap(uid: String): Map<String, Any> {
    val safeName = name.ifBlank { "Meu Projeto" }.take(120)
    val safeRatio = if (aspectRatio in listOf("9:16", "16:9", "1:1")) aspectRatio else "9:16"
    val safeJson = projectJson.ifBlank { "{}" }.take(300000)
    val raw =
      mutableMapOf<String, Any?>(
        "userId" to uid,
        "name" to safeName,
        "aspectRatio" to safeRatio,
        "durationSec" to durationSec.coerceIn(0.0, 86400.0),
        "trashed" to trashed,
        "thumbnailDataUrl" to thumbnailDataUrl?.takeIf { it.isNotBlank() && it.length <= 160000 },
        "projectJson" to safeJson,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
      )
    @Suppress("UNCHECKED_CAST")
    return raw.filterValues { it != null } as Map<String, Any>
  }

  fun toUpdateMap(): Map<String, Any> {
    val safeName = name.ifBlank { "Meu Projeto" }.take(120)
    val safeRatio = if (aspectRatio in listOf("9:16", "16:9", "1:1")) aspectRatio else "9:16"
    val safeJson = projectJson.ifBlank { "{}" }.take(300000)
    val raw =
      mutableMapOf<String, Any?>(
        "name" to safeName,
        "aspectRatio" to safeRatio,
        "durationSec" to durationSec.coerceIn(0.0, 86400.0),
        "trashed" to trashed,
        "thumbnailDataUrl" to thumbnailDataUrl?.takeIf { it.isNotBlank() && it.length <= 160000 },
        "projectJson" to safeJson,
        "updatedAt" to FieldValue.serverTimestamp(),
      )
    @Suppress("UNCHECKED_CAST")
    return raw.filterValues { it != null } as Map<String, Any>
  }
}
