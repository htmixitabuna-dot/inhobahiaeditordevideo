package com.example.data

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface CloudSyncUiState {
  data object Syncing : CloudSyncUiState
  data class Ready(val mediaCount: Int, val projectCount: Int) : CloudSyncUiState
  data class Error(val message: String) : CloudSyncUiState
}

sealed interface ProfileLoadState {
  data object Loading : ProfileLoadState
  data class Loaded(val profile: UserProfileDoc?) : ProfileLoadState
}

class CloudSyncViewModel(
  private val repository: FirestoreRepository,
  private val storageAndDriveRepo: StorageAndDriveRepository,
  private val mediaStore: LocalMediaLibraryStore,
  private val projectStore: LocalProjectStore,
  private val userId: String,
  private val onCloudMerged: () -> Unit,
) : ViewModel() {

  private val _syncMessage = MutableStateFlow<String?>(null)
  val syncMessage: StateFlow<String?> = _syncMessage

  private val _isDeletingAccount = MutableStateFlow(false)
  val isDeletingAccount: StateFlow<Boolean> = _isDeletingAccount

  val profileLoadState: StateFlow<ProfileLoadState> =
    repository
      .observeUserProfile(userId)
      .map<UserProfileDoc?, ProfileLoadState> { ProfileLoadState.Loaded(it) }
      .catch { error ->
        val fsError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) throw error
        emit(ProfileLoadState.Loaded(null))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ProfileLoadState.Loading,
      )

  val userProfileState: StateFlow<UserProfileDoc?> =
    profileLoadState
      .map { (it as? ProfileLoadState.Loaded)?.profile }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null,
      )

  val mediaSyncState: StateFlow<CloudSyncUiState> =
    repository
      .observeMediaItems(userId)
      .map<List<MediaItemDoc>, CloudSyncUiState> { cloudDocs ->
        val changed = mediaStore.mergeFromCloud(cloudDocs)
        val cloudIds = cloudDocs.map { it.id }.toSet()
        pushPendingLocalMedia(cloudIds)
        restoreMissingCloudBinaries(cloudDocs)
        if (changed) onCloudMerged()
        CloudSyncUiState.Ready(
          mediaCount = mediaStore.getAllRecords().size,
          projectCount = projectStore.getAllProjects().size,
        )
      }
      .catch { error ->
        val fsError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) throw error
        emit(
          CloudSyncUiState.Error(
            fsError?.localizedMessage ?: error.localizedMessage ?: "Erro na sincronização"
          )
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = CloudSyncUiState.Syncing,
      )

  val projectSyncState: StateFlow<CloudSyncUiState> =
    repository
      .observeProjects(userId)
      .map<List<EditorProjectDoc>, CloudSyncUiState> { cloudProjects ->
        val changed = projectStore.mergeFromCloud(cloudProjects)
        val cloudIds = cloudProjects.map { it.id }.toSet()
        pushPendingLocalProjects(cloudIds)
        if (changed) onCloudMerged()
        CloudSyncUiState.Ready(
          mediaCount = mediaStore.getAllRecords().size,
          projectCount = projectStore.getAllProjects().size,
        )
      }
      .catch { error ->
        val fsError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) throw error
        emit(
          CloudSyncUiState.Error(
            fsError?.localizedMessage ?: error.localizedMessage ?: "Erro ao sincronizar projetos"
          )
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = CloudSyncUiState.Syncing,
      )

  fun ensureUserAccountInitialized(
    name: String,
    email: String,
    photoUrl: String?,
    accountType: String,
    driveConnected: Boolean? = null,
    acceptedTermsVersion: String? = null,
  ) {
    viewModelScope.launch {
      repository.ensureUserProfile(
        name = name,
        email = email,
        photoUrl = photoUrl,
        accountType = accountType,
        driveConnected = driveConnected,
        acceptedTermsVersion = acceptedTermsVersion,
      )
    }
  }

  suspend fun acceptTermsVersion(version: String): Result<Unit> {
    return repository.recordTermsAcceptance(version)
  }

  fun markDriveConnected(connected: Boolean) {
    viewModelScope.launch {
      repository.updateDriveConnected(connected)
      if (connected) {
        val token = storageAndDriveRepo.getSilentDriveAccessToken()
        if (!token.isNullOrBlank()) {
          storageAndDriveRepo.ensureDriveLibraryFolder(token)
          syncAllNow()
        }
      }
    }
  }

  private fun restoreMissingCloudBinaries(cloudDocs: List<MediaItemDoc>) {
    viewModelScope.launch {
      var restoredAny = false
      var driveToken: String? = null
      for (doc in cloudDocs) {
        val localRec = mediaStore.getRecord(doc.id) ?: continue
        if (localRec.fileName.isNotBlank() && mediaStore.getLocalMediaFile(doc.id) != null) continue
        var bytes: ByteArray? = null
        val dlUrl = doc.storageDownloadUrl ?: localRec.storageDownloadUrl
        if (!dlUrl.isNullOrBlank()) {
          bytes = storageAndDriveRepo.downloadBytesFromUrl(dlUrl)
        }
        val driveId = doc.driveFileId ?: localRec.driveFileId
        if (bytes == null && !driveId.isNullOrBlank()) {
          if (driveToken == null) driveToken = storageAndDriveRepo.getSilentDriveAccessToken()
          if (!driveToken.isNullOrBlank()) {
            bytes = storageAndDriveRepo.downloadFileFromDrive(driveToken, driveId)
          }
        }
        if (bytes != null && bytes.isNotEmpty()) {
          mediaStore.attachDownloadedMediaFile(doc.id, bytes)
          restoredAny = true
        }
      }
      if (restoredAny) onCloudMerged()
    }
  }

  private fun pushPendingLocalMedia(existingCloudIds: Set<String>) {
    viewModelScope.launch {
      mediaStore.getAllRecords().forEach { rec ->
        if (!rec.cloudSynced || rec.id !in existingCloudIds) {
          val updatedRec = uploadBinaryBackupIfNeeded(rec)
          val res = repository.upsertMediaItem(updatedRec.id, updatedRec.toFirestoreDoc(userId))
          if (res.isSuccess) {
            mediaStore.markCloudSynced(updatedRec.id)
          }
        }
      }
    }
  }

  private suspend fun uploadBinaryBackupIfNeeded(record: LocalMediaRecord): LocalMediaRecord {
    val file = mediaStore.getLocalMediaFile(record.id) ?: return record
    var nextStoragePath = record.storagePath
    var nextStorageUrl = record.storageDownloadUrl
    var nextDriveId = record.driveFileId

    if (nextStorageUrl.isNullOrBlank()) {
      val stRes = storageAndDriveRepo.uploadToFirebaseStorage(userId, file, record.mimeType)
      stRes.getOrNull()?.let { uploaded ->
        nextStoragePath = uploaded.storagePath
        nextStorageUrl = uploaded.downloadUrl
      }
    }

    if (nextDriveId.isNullOrBlank()) {
      val token = storageAndDriveRepo.getSilentDriveAccessToken()
      if (!token.isNullOrBlank()) {
        val folderId = storageAndDriveRepo.ensureDriveLibraryFolder(token)
        val drvRes =
          storageAndDriveRepo.uploadFileToDrive(
            accessToken = token,
            folderId = folderId,
            file = file,
            displayName = record.name,
            mimeType = record.mimeType,
          )
        drvRes.getOrNull()?.let { fid -> nextDriveId = fid }
      }
    }

    if (nextStoragePath != record.storagePath ||
        nextStorageUrl != record.storageDownloadUrl ||
        nextDriveId != record.driveFileId
    ) {
      return mediaStore.updateCloudStorageRefs(
        mediaId = record.id,
        storagePath = nextStoragePath,
        storageDownloadUrl = nextStorageUrl,
        driveFileId = nextDriveId,
      ) ?: record
    }
    return record
  }

  private fun pushPendingLocalProjects(existingCloudIds: Set<String>) {
    viewModelScope.launch {
      projectStore.getAllProjects().forEach { proj ->
        if (!proj.cloudSynced || proj.id !in existingCloudIds) {
          val res = repository.upsertProject(proj.id, proj.toFirestoreDoc(userId))
          if (res.isSuccess) {
            projectStore.markCloudSynced(proj.id)
          }
        }
      }
    }
  }

  fun syncMediaRecord(record: LocalMediaRecord) {
    viewModelScope.launch {
      val initialRes = repository.upsertMediaItem(record.id, record.toFirestoreDoc(userId))
      val backedUp = uploadBinaryBackupIfNeeded(record)
      if (backedUp.storagePath != record.storagePath || backedUp.driveFileId != record.driveFileId) {
        repository.updateMediaCloudRefs(
          mediaId = backedUp.id,
          storagePath = backedUp.storagePath,
          storageDownloadUrl = backedUp.storageDownloadUrl,
          driveFileId = backedUp.driveFileId,
        )
      }
      if (initialRes.isSuccess) {
        mediaStore.markCloudSynced(record.id)
        onCloudMerged()
      } else {
        _syncMessage.value = initialRes.exceptionOrNull()?.localizedMessage
      }
    }
  }

  fun syncMediaFlags(mediaId: String, favorite: Boolean?, trashed: Boolean?) {
    viewModelScope.launch {
      val res = repository.updateMediaFlags(mediaId, favorite = favorite, trashed = trashed)
      if (res.isFailure) {
        mediaStore.getRecord(mediaId)?.let { syncMediaRecord(it) }
      }
    }
  }

  fun deleteMedia(mediaId: String) {
    viewModelScope.launch {
      val rec = mediaStore.getRecord(mediaId)
      if (rec?.storagePath != null) {
        storageAndDriveRepo.deleteFromFirebaseStorage(rec.storagePath)
      }
      if (!rec?.driveFileId.isNullOrBlank()) {
        val token = storageAndDriveRepo.getSilentDriveAccessToken()
        if (!token.isNullOrBlank()) {
          storageAndDriveRepo.deleteFileFromDrive(token, rec!!.driveFileId!!)
        }
      }
      repository.deleteMediaItem(mediaId)
    }
  }

  fun syncProjectRecord(project: LocalProjectRecord) {
    viewModelScope.launch {
      val res = repository.upsertProject(project.id, project.toFirestoreDoc(userId))
      if (res.isSuccess) {
        projectStore.markCloudSynced(project.id)
        onCloudMerged()
      } else {
        _syncMessage.value = res.exceptionOrNull()?.localizedMessage
      }
    }
  }

  fun deleteProject(projectId: String) {
    viewModelScope.launch {
      repository.deleteProject(projectId)
    }
  }

  fun syncAllNow() {
    viewModelScope.launch {
      mediaStore.getAllRecords().forEach { rec ->
        val updated = uploadBinaryBackupIfNeeded(rec)
        val res = repository.upsertMediaItem(updated.id, updated.toFirestoreDoc(userId))
        if (res.isSuccess) mediaStore.markCloudSynced(updated.id)
      }
      projectStore.getAllProjects().forEach { proj ->
        val res = repository.upsertProject(proj.id, proj.toFirestoreDoc(userId))
        if (res.isSuccess) projectStore.markCloudSynced(proj.id)
      }
      onCloudMerged()
    }
  }

  suspend fun deleteAccountStorageAndFirestore(): Result<Unit> {
    _isDeletingAccount.value = true
    return try {
      val recs = mediaStore.getAllRecords()
      val driveToken = storageAndDriveRepo.getSilentDriveAccessToken()
      if (!driveToken.isNullOrBlank()) {
        recs.forEach { rec ->
          rec.driveFileId?.let { storageAndDriveRepo.deleteFileFromDrive(driveToken, it) }
        }
      }
      storageAndDriveRepo.deleteAllUserStorageVideos(userId)
      val fsRes = repository.deleteAllUserData(userId)
      mediaStore.clearAllDataForUser(userId)
      projectStore.clearAllDataForUser(userId)
      fsRes
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.failure(e)
    } finally {
      _isDeletingAccount.value = false
    }
  }
}
