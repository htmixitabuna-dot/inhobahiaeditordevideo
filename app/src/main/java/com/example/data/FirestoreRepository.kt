package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FirestoreRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {
  constructor(context: Context) : this(
    FirebaseFirestore.getInstance(
      context.applicationContext.getString(R.string.firestore_database_id)
    )
  )

  private fun requireUserId(): String {
    return auth.currentUser?.uid
      ?: throw IllegalStateException("Usuário precisa estar autenticado para acessar a nuvem.")
  }

  private fun sanitizeDocId(rawId: String): String {
    val cleaned = rawId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
    require(cleaned.isNotBlank()) { "Document ID must not be blank" }
    return cleaned
  }

  fun observeUserProfile(userId: String): Flow<UserProfileDoc?> = flow {
    require(userId.isNotBlank()) { "User ID must not be blank" }
    val path = "users/$userId"
    emitAll(
      db.collection("users")
        .document(userId)
        .snapshots()
        .map { snap ->
          if (snap.exists()) {
            snap.toObject(
              UserProfileDoc::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
          } else {
            null
          }
        }
        .catch { error ->
          val firestoreError =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val exceptionToLog = firestoreError ?: (error as? Exception)
          if (exceptionToLog != null && auth.currentUser?.uid == userId) {
            handleFirestoreError(exceptionToLog, OperationType.GET, path)
          }
          throw error
        }
    )
  }

  suspend fun ensureUserProfile(
    name: String,
    email: String,
    photoUrl: String?,
    accountType: String,
    driveConnected: Boolean? = null,
    acceptedTermsVersion: String? = null,
  ): Result<UserProfileDoc> {
    var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
    return try {
      val uid = requireUserId()
      val docRef = db.collection("users").document(uid)
      docPath = docRef.path
      val existingSnap = docRef.get().await()
      if (existingSnap.exists()) {
        val existingProfile =
          existingSnap.toObject(
            UserProfileDoc::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        val mergedName =
          name.ifBlank { existingProfile?.name.orEmpty() }
            .ifBlank { email.substringBefore("@").ifBlank { "Criador" } }
        val mergedPhoto = photoUrl?.takeIf { it.isNotBlank() } ?: existingProfile?.photoUrl
        val mergedDrive = driveConnected ?: (existingProfile?.driveConnected ?: false)
        val shouldRecordTerms =
          !acceptedTermsVersion.isNullOrBlank() &&
            acceptedTermsVersion != existingProfile?.termsVersion
        val nextTermsVersion =
          if (shouldRecordTerms) acceptedTermsVersion else existingProfile?.termsVersion
        val updatedDoc =
          UserProfileDoc(
            id = uid,
            userId = uid,
            name = mergedName,
            email = email.ifBlank { existingProfile?.email.orEmpty() },
            photoUrl = mergedPhoto,
            accountType = accountType,
            driveConnected = mergedDrive,
            libraryFolderCreated = true,
            termsVersion = nextTermsVersion,
            termsAcceptedAt = existingProfile?.termsAcceptedAt,
          )
        docRef.update(updatedDoc.toUpdateMap(recordTermsNow = shouldRecordTerms)).await()
        Result.success(updatedDoc)
      } else {
        val hasTerms = !acceptedTermsVersion.isNullOrBlank()
        val createdDoc =
          UserProfileDoc(
            id = uid,
            userId = uid,
            name = name.ifBlank { email.substringBefore("@").ifBlank { "Criador" } },
            email = email,
            photoUrl = photoUrl?.takeIf { it.isNotBlank() },
            accountType = accountType,
            driveConnected = driveConnected ?: false,
            libraryFolderCreated = true,
            termsVersion = acceptedTermsVersion,
          )
        docRef.set(createdDoc.toCreateMap(uid, recordTermsNow = hasTerms)).await()
        Result.success(createdDoc)
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, docPath)
      Result.failure(e)
    }
  }

  suspend fun recordTermsAcceptance(version: String): Result<Unit> {
    var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
    return try {
      val uid = requireUserId()
      val docRef = db.collection("users").document(uid)
      docPath = docRef.path
      val snap = docRef.get().await()
      if (snap.exists()) {
        docRef
          .update(
            mapOf(
              "termsVersion" to version.take(32),
              "termsAcceptedAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun updateDriveConnected(connected: Boolean): Result<Unit> {
    var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
    return try {
      val uid = requireUserId()
      val docRef = db.collection("users").document(uid)
      docPath = docRef.path
      val snap = docRef.get().await()
      if (snap.exists()) {
        docRef
          .update(
            mapOf(
              "driveConnected" to connected,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  fun observeMediaItems(userId: String): Flow<List<MediaItemDoc>> = flow {
    require(userId.isNotBlank()) { "User ID must not be blank" }
    val path = "users/$userId/media_items"
    emitAll(
      db.collection("users")
        .document(userId)
        .collection("media_items")
        .snapshots()
        .map { snapshot ->
          snapshot.toObjects(
            MediaItemDoc::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        }
        .catch { error ->
          val firestoreError =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val exceptionToLog = firestoreError ?: (error as? Exception)
          if (exceptionToLog != null && auth.currentUser?.uid == userId) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
          }
          throw error
        }
    )
  }

  fun observeProjects(userId: String): Flow<List<EditorProjectDoc>> = flow {
    require(userId.isNotBlank()) { "User ID must not be blank" }
    val path = "users/$userId/projects"
    emitAll(
      db.collection("users")
        .document(userId)
        .collection("projects")
        .snapshots()
        .map { snapshot ->
          snapshot.toObjects(
            EditorProjectDoc::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        }
        .catch { error ->
          val firestoreError =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val exceptionToLog = firestoreError ?: (error as? Exception)
          if (exceptionToLog != null && auth.currentUser?.uid == userId) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
          }
          throw error
        }
    )
  }

  suspend fun upsertMediaItem(mediaId: String, doc: MediaItemDoc): Result<Unit> {
    var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/media_items/$mediaId"
    return try {
      val uid = requireUserId()
      val safeId = sanitizeDocId(mediaId)
      val docRef = db.collection("users").document(uid).collection("media_items").document(safeId)
      docPath = docRef.path
      val existingSnap = docRef.get().await()
      if (existingSnap.exists()) {
        docRef.update(doc.toUpdateMap()).await()
      } else {
        docRef.set(doc.toCreateMap(uid)).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, docPath)
      Result.failure(e)
    }
  }

  suspend fun updateMediaCloudRefs(
    mediaId: String,
    storagePath: String?,
    storageDownloadUrl: String?,
    driveFileId: String?,
  ): Result<Unit> {
    var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/media_items/$mediaId"
    return try {
      val uid = requireUserId()
      val safeId = sanitizeDocId(mediaId)
      val docRef = db.collection("users").document(uid).collection("media_items").document(safeId)
      docPath = docRef.path
      val snap = docRef.get().await()
      if (!snap.exists()) return Result.success(Unit)
      val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
      if (!storagePath.isNullOrBlank()) updates["storagePath"] = storagePath.take(512)
      if (!storageDownloadUrl.isNullOrBlank()) {
        updates["storageDownloadUrl"] = storageDownloadUrl.take(2048)
      }
      if (!driveFileId.isNullOrBlank()) updates["driveFileId"] = driveFileId.take(256)
      if (updates.size > 1) {
        docRef.update(updates).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun updateMediaFlags(
    mediaId: String,
    favorite: Boolean? = null,
    trashed: Boolean? = null,
  ): Result<Unit> {
    var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/media_items/$mediaId"
    return try {
      val uid = requireUserId()
      val safeId = sanitizeDocId(mediaId)
      val docRef = db.collection("users").document(uid).collection("media_items").document(safeId)
      docPath = docRef.path
      val snap = docRef.get().await()
      if (!snap.exists()) return Result.success(Unit)
      val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
      if (favorite != null) updates["favorite"] = favorite
      if (trashed != null) updates["trashed"] = trashed
      docRef.update(updates).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun deleteMediaItem(mediaId: String): Result<Unit> {
    var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/media_items/$mediaId"
    return try {
      val uid = requireUserId()
      val safeId = sanitizeDocId(mediaId)
      val docRef = db.collection("users").document(uid).collection("media_items").document(safeId)
      docPath = docRef.path
      docRef.delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, docPath)
      Result.failure(e)
    }
  }

  suspend fun upsertProject(projectId: String, doc: EditorProjectDoc): Result<Unit> {
    var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId"
    return try {
      val uid = requireUserId()
      val safeId = sanitizeDocId(projectId)
      val docRef = db.collection("users").document(uid).collection("projects").document(safeId)
      docPath = docRef.path
      val existingSnap = docRef.get().await()
      if (existingSnap.exists()) {
        docRef.update(doc.toUpdateMap()).await()
      } else {
        docRef.set(doc.toCreateMap(uid)).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, docPath)
      Result.failure(e)
    }
  }

  suspend fun deleteProject(projectId: String): Result<Unit> {
    var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId"
    return try {
      val uid = requireUserId()
      val safeId = sanitizeDocId(projectId)
      val docRef = db.collection("users").document(uid).collection("projects").document(safeId)
      docPath = docRef.path
      docRef.delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, docPath)
      Result.failure(e)
    }
  }

  suspend fun deleteAllUserData(userId: String): Result<Unit> {
    var docPath = "users/$userId"
    return try {
      val uid = requireUserId()
      require(uid == userId) { "Usuário autenticado diferente do alvo da exclusão." }
      val userDocRef = db.collection("users").document(uid)

      val mediaSnaps = userDocRef.collection("media_items").get().await()
      mediaSnaps.documents.chunked(400).forEach { chunk ->
        val batch = db.batch()
        chunk.forEach { batch.delete(it.reference) }
        batch.commit().await()
      }

      val projSnaps = userDocRef.collection("projects").get().await()
      projSnaps.documents.chunked(400).forEach { chunk ->
        val batch = db.batch()
        chunk.forEach { batch.delete(it.reference) }
        batch.commit().await()
      }

      docPath = userDocRef.path
      userDocRef.delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, docPath)
      Result.failure(e)
    }
  }
}
