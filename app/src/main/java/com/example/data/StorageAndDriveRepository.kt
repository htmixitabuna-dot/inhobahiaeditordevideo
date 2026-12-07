package com.example.data

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.activity.result.IntentSenderRequest
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.firebase.Firebase
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.storage
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

data class StorageUploadResult(
  val storagePath: String,
  val downloadUrl: String,
)

class StorageAndDriveRepository(private val context: Context) {

  companion object {
    const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
    private const val DRIVE_FOLDER_NAME = "Biblioteca Editor Pro Inho Bahia"
    private const val TAG = "StorageAndDriveRepo"
  }

  private val httpClient = OkHttpClient()

  // ---------------- FIREBASE STORAGE (/usuarios/{userId}/videos/) ----------------

  suspend fun uploadToFirebaseStorage(
    userId: String,
    file: File,
    mimeType: String,
  ): Result<StorageUploadResult> =
    withContext(Dispatchers.IO) {
      try {
        require(userId.isNotBlank()) { "UID inválido" }
        require(file.exists()) { "Arquivo local não encontrado" }
        val storagePath = "usuarios/$userId/videos/${file.name}"
        val ref = Firebase.storage.reference.child(storagePath)
        val metadata =
          StorageMetadata.Builder()
            .setContentType(mimeType.ifBlank { "application/octet-stream" })
            .build()
        ref.putFile(Uri.fromFile(file), metadata).await()
        val downloadUrl = ref.downloadUrl.await().toString()
        Result.success(StorageUploadResult(storagePath = storagePath, downloadUrl = downloadUrl))
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.w(TAG, "Firebase Storage upload skipped/failed: ${e.message}")
        Result.failure(e)
      }
    }

  suspend fun deleteFromFirebaseStorage(storagePath: String): Result<Unit> =
    withContext(Dispatchers.IO) {
      try {
        if (storagePath.isBlank()) return@withContext Result.success(Unit)
        Firebase.storage.reference.child(storagePath).delete().await()
        Result.success(Unit)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.w(TAG, "Firebase Storage delete warning: ${e.message}")
        Result.failure(e)
      }
    }

  suspend fun deleteAllUserStorageVideos(userId: String): Result<Unit> =
    withContext(Dispatchers.IO) {
      try {
        val listResult = Firebase.storage.reference.child("usuarios/$userId/videos").listAll().await()
        listResult.items.forEach { item ->
          try {
            item.delete().await()
          } catch (_: Exception) {}
        }
        Result.success(Unit)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.w(TAG, "Firebase Storage wipe skipped/warning: ${e.message}")
        Result.failure(e)
      }
    }

  suspend fun downloadBytesFromUrl(url: String): ByteArray? =
    withContext(Dispatchers.IO) {
      try {
        val req = Request.Builder().url(url).get().build()
        httpClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) return@withContext null
          resp.body?.bytes()
        }
      } catch (e: Exception) {
        Log.w(TAG, "Download from storage URL failed: ${e.message}")
        null
      }
    }

  // ---------------- GOOGLE DRIVE (AuthorizationClient + Drive v3 API) ----------------

  fun requestDrivePermission(
    activity: Activity,
    onPendingIntent: (IntentSenderRequest) -> Unit,
    onAuthorized: (accessToken: String) -> Unit,
    onError: (String) -> Unit,
  ) {
    val authRequest =
      AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
        .build()

    Identity.getAuthorizationClient(activity)
      .authorize(authRequest)
      .addOnSuccessListener { result ->
        if (result.hasResolution()) {
          val pendingIntent = result.pendingIntent
          if (pendingIntent != null) {
            onPendingIntent(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
          } else {
            onError("Não foi possível abrir a permissão do Google Drive.")
          }
        } else {
          val token = result.accessToken
          if (!token.isNullOrBlank()) {
            onAuthorized(token)
          } else {
            onError("Token do Google Drive indisponível.")
          }
        }
      }
      .addOnFailureListener { e ->
        Log.w(TAG, "Google Drive authorize failed: ${e.message}")
        onError(e.localizedMessage ?: "Falha ao solicitar acesso ao Google Drive")
      }
  }

  fun parseDriveAuthorizationResult(activity: Activity, data: Intent?): String? {
    return try {
      val result = Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data)
      result.accessToken?.takeIf { it.isNotBlank() }
    } catch (e: Exception) {
      Log.w(TAG, "Google Drive consent result error: ${e.message}")
      null
    }
  }

  suspend fun getSilentDriveAccessToken(): String? =
    withContext(Dispatchers.IO) {
      try {
        val authRequest =
          AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
            .build()
        val result = Identity.getAuthorizationClient(context).authorize(authRequest).await()
        if (!result.hasResolution()) result.accessToken?.takeIf { it.isNotBlank() } else null
      } catch (_: Exception) {
        null
      }
    }

  suspend fun ensureDriveLibraryFolder(accessToken: String): String? =
    withContext(Dispatchers.IO) {
      try {
        val q =
          "mimeType='application/vnd.google-apps.folder' and name='$DRIVE_FOLDER_NAME' and trashed=false"
        val searchUrl =
          Uri.parse("https://www.googleapis.com/drive/v3/files")
            .buildUpon()
            .appendQueryParameter("q", q)
            .appendQueryParameter("fields", "files(id,name)")
            .build()
            .toString()

        val searchReq =
          Request.Builder()
            .url(searchUrl)
            .addHeader("Authorization", "Bearer $accessToken")
            .get()
            .build()
        httpClient.newCall(searchReq).execute().use { resp ->
          if (resp.isSuccessful) {
            val bodyStr = resp.body?.string().orEmpty()
            val files = JSONObject(bodyStr).optJSONArray("files")
            if (files != null && files.length() > 0) {
              val id = files.optJSONObject(0)?.optString("id").orEmpty()
              if (id.isNotBlank()) return@withContext id
            }
          }
        }

        val createMeta =
          JSONObject().apply {
            put("name", DRIVE_FOLDER_NAME)
            put("mimeType", "application/vnd.google-apps.folder")
          }
        val createReq =
          Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files")
            .addHeader("Authorization", "Bearer $accessToken")
            .post(createMeta.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        httpClient.newCall(createReq).execute().use { resp ->
          if (!resp.isSuccessful) return@withContext null
          val obj = JSONObject(resp.body?.string().orEmpty())
          obj.optString("id").takeIf { it.isNotBlank() }
        }
      } catch (e: Exception) {
        Log.w(TAG, "Failed to ensure Drive folder: ${e.message}")
        null
      }
    }

  suspend fun uploadFileToDrive(
    accessToken: String,
    folderId: String?,
    file: File,
    displayName: String,
    mimeType: String,
  ): Result<String> =
    withContext(Dispatchers.IO) {
      try {
        require(file.exists()) { "Arquivo local não existe" }
        val metaObj =
          JSONObject().apply {
            put("name", displayName.ifBlank { file.name })
            if (!folderId.isNullOrBlank()) {
              put("parents", org.json.JSONArray().put(folderId))
            }
          }
        // Start resumable upload session
        val initReq =
          Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable")
            .addHeader("Authorization", "Bearer $accessToken")
            .addHeader("X-Upload-Content-Type", mimeType.ifBlank { "video/mp4" })
            .addHeader("X-Upload-Content-Length", file.length().toString())
            .post(metaObj.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        val uploadSessionUrl =
          httpClient.newCall(initReq).execute().use { resp ->
            if (!resp.isSuccessful) {
              return@withContext Result.failure(
                IllegalStateException("Drive session HTTP ${resp.code}")
              )
            }
            resp.header("Location")
              ?: return@withContext Result.failure(IllegalStateException("Missing Drive upload URI"))
          }

        val uploadReq =
          Request.Builder()
            .url(uploadSessionUrl)
            .put(file.asRequestBody(mimeType.ifBlank { "video/mp4" }.toMediaType()))
            .build()
        httpClient.newCall(uploadReq).execute().use { resp ->
          if (!resp.isSuccessful) {
            return@withContext Result.failure(
              IllegalStateException("Drive upload HTTP ${resp.code}")
            )
          }
          val respObj = JSONObject(resp.body?.string().orEmpty())
          val fileId = respObj.optString("id")
          if (fileId.isBlank()) {
            Result.failure(IllegalStateException("Drive response missing file id"))
          } else {
            Result.success(fileId)
          }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.w(TAG, "Drive upload failed: ${e.message}")
        Result.failure(e)
      }
    }

  suspend fun deleteFileFromDrive(accessToken: String, driveFileId: String): Boolean =
    withContext(Dispatchers.IO) {
      try {
        if (driveFileId.isBlank()) return@withContext false
        val req =
          Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$driveFileId")
            .addHeader("Authorization", "Bearer $accessToken")
            .delete()
            .build()
        httpClient.newCall(req).execute().use { it.isSuccessful }
      } catch (_: Exception) {
        false
      }
    }

  suspend fun downloadFileFromDrive(accessToken: String, driveFileId: String): ByteArray? =
    withContext(Dispatchers.IO) {
      try {
        val req =
          Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$driveFileId?alt=media")
            .addHeader("Authorization", "Bearer $accessToken")
            .get()
            .build()
        httpClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) return@withContext null
          resp.body?.bytes()
        }
      } catch (_: Exception) {
        null
      }
    }
}
