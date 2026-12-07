package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.WebResourceResponse
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import org.json.JSONArray
import org.json.JSONObject

data class LocalMediaRecord(
  val id: String,
  val name: String,
  val mediaType: String, // "video" | "image" | "audio" | "music"
  val mimeType: String,
  val fileName: String,
  val durationSec: Double,
  val sizeBytes: Long,
  val width: Int,
  val height: Int,
  val fps: Int,
  val favorite: Boolean,
  val trashed: Boolean,
  val projectIds: List<String>,
  val primaryProjectId: String?,
  val primaryProjectName: String?,
  val thumbnailDataUrl: String,
  val inlineDataUrl: String?,
  val storagePath: String? = null,
  val storageDownloadUrl: String? = null,
  val driveFileId: String? = null,
  val createdAtMs: Long,
  val updatedAtMs: Long,
  val lastUsedAtMs: Long,
  val cloudSynced: Boolean,
) {
  fun mediaUrl(): String =
    if (fileName.isNotBlank()) "https://editorproinhobahia.local/media/$id" else ""

  fun thumbUrl(): String =
    if (thumbnailDataUrl.isNotBlank()) thumbnailDataUrl
    else "https://editorproinhobahia.local/thumb/$id"

  fun toJson(includeInline: Boolean = false): JSONObject {
    val arr = JSONArray()
    projectIds.forEach { arr.put(it) }
    return JSONObject().apply {
      put("id", id)
      put("name", name)
      put("mediaType", mediaType)
      put("mimeType", mimeType)
      put("fileName", fileName)
      put("mediaUrl", mediaUrl())
      put("durationSec", durationSec)
      put("sizeBytes", sizeBytes)
      put("width", width)
      put("height", height)
      put("fps", fps)
      put("favorite", favorite)
      put("trashed", trashed)
      put("projectIds", arr)
      put("primaryProjectId", primaryProjectId ?: "")
      put("primaryProjectName", primaryProjectName ?: "")
      put("thumbnailDataUrl", thumbnailDataUrl)
      if (includeInline && !inlineDataUrl.isNullOrBlank()) {
        put("inlineDataUrl", inlineDataUrl)
      }
      put("storagePath", storagePath ?: "")
      put("storageDownloadUrl", storageDownloadUrl ?: "")
      put("driveFileId", driveFileId ?: "")
      put("createdAtMs", createdAtMs)
      put("updatedAtMs", updatedAtMs)
      put("lastUsedAtMs", lastUsedAtMs)
      put("cloudSynced", cloudSynced)
      put("hasLocalFile", fileName.isNotBlank())
    }
  }

  fun toFirestoreDoc(uid: String): MediaItemDoc =
    MediaItemDoc(
      id = id,
      userId = uid,
      name = name,
      mediaType = mediaType,
      mimeType = mimeType,
      durationSec = durationSec,
      sizeBytes = sizeBytes,
      width = width.toLong(),
      height = height.toLong(),
      fps = fps.toLong(),
      favorite = favorite,
      trashed = trashed,
      projectIds = projectIds,
      primaryProjectId = primaryProjectId,
      primaryProjectName = primaryProjectName,
      thumbnailDataUrl = thumbnailDataUrl.takeIf { it.isNotBlank() && it.length <= 160000 },
      inlineDataUrl = inlineDataUrl?.takeIf { it.isNotBlank() && it.length <= 600000 },
      storagePath = storagePath?.takeIf { it.isNotBlank() },
      storageDownloadUrl = storageDownloadUrl?.takeIf { it.isNotBlank() },
      driveFileId = driveFileId?.takeIf { it.isNotBlank() },
    )

  companion object {
    fun fromJson(obj: JSONObject): LocalMediaRecord {
      val pids = mutableListOf<String>()
      val arr = obj.optJSONArray("projectIds")
      if (arr != null) {
        for (i in 0 until arr.length()) {
          val p = arr.optString(i)
          if (p.isNotBlank()) pids.add(p)
        }
      }
      return LocalMediaRecord(
        id = obj.optString("id"),
        name = obj.optString("name", "Midia"),
        mediaType = obj.optString("mediaType", "video"),
        mimeType = obj.optString("mimeType", "video/mp4"),
        fileName = obj.optString("fileName", ""),
        durationSec = obj.optDouble("durationSec", 0.0),
        sizeBytes = obj.optLong("sizeBytes", 0L),
        width = obj.optInt("width", 0),
        height = obj.optInt("height", 0),
        fps = obj.optInt("fps", 30),
        favorite = obj.optBoolean("favorite", false),
        trashed = obj.optBoolean("trashed", false),
        projectIds = pids,
        primaryProjectId = obj.optString("primaryProjectId").takeIf { it.isNotBlank() },
        primaryProjectName = obj.optString("primaryProjectName").takeIf { it.isNotBlank() },
        thumbnailDataUrl = obj.optString("thumbnailDataUrl", ""),
        inlineDataUrl = obj.optString("inlineDataUrl").takeIf { it.isNotBlank() },
        storagePath = obj.optString("storagePath").takeIf { it.isNotBlank() },
        storageDownloadUrl = obj.optString("storageDownloadUrl").takeIf { it.isNotBlank() },
        driveFileId = obj.optString("driveFileId").takeIf { it.isNotBlank() },
        createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
        updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()),
        lastUsedAtMs = obj.optLong("lastUsedAtMs", System.currentTimeMillis()),
        cloudSynced = obj.optBoolean("cloudSynced", false),
      )
    }
  }
}

class LocalMediaLibraryStore(context: Context) {
  private val appContext = context.applicationContext
  private val lock = ReentrantLock()
  private val records = linkedMapOf<String, LocalMediaRecord>()

  private var activeUserId: String? = null
  private var userRootDir: File? = null
  private var mediaDir: File? = null
  private var thumbDir: File? = null
  private var indexFile: File? = null

  private fun sanitizeUid(uid: String): String =
    uid.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)

  fun setActiveUser(uid: String?) {
    lock.withLock {
      val cleanUid = uid?.takeIf { it.isNotBlank() }?.let { sanitizeUid(it) }
      if (cleanUid == activeUserId && (cleanUid == null || userRootDir != null)) {
        return
      }
      records.clear()
      activeUserId = cleanUid
      if (cleanUid == null) {
        userRootDir = null
        mediaDir = null
        thumbDir = null
        indexFile = null
        return
      }
      val root = File(appContext.filesDir, "users/$cleanUid").apply { mkdirs() }
      userRootDir = root
      mediaDir = File(root, "media_library").apply { mkdirs() }
      thumbDir = File(root, "media_thumbs").apply { mkdirs() }
      indexFile = File(root, "media_library_index.json")
      loadIndexLocked()
    }
  }

  fun clearAllDataForUser(uid: String) {
    val cleanUid = sanitizeUid(uid)
    lock.withLock {
      if (activeUserId == cleanUid) {
        records.clear()
        activeUserId = null
        userRootDir = null
        mediaDir = null
        thumbDir = null
        indexFile = null
      }
      File(appContext.filesDir, "users/$cleanUid").deleteRecursively()
    }
  }

  private fun newSafeId(): String {
    return "med_" + UUID.randomUUID().toString().replace("-", "").take(16)
  }

  private fun requireMediaDir(): File =
    mediaDir ?: throw IllegalStateException("Nenhuma conta autenticada ativa na Biblioteca.")

  private fun loadIndexLocked() {
    records.clear()
    val idxFile = indexFile ?: return
    if (!idxFile.exists()) return
    try {
      val raw = idxFile.readText()
      if (raw.isBlank()) return
      val arr = JSONArray(raw)
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val rec = LocalMediaRecord.fromJson(obj)
        if (rec.id.isNotBlank()) {
          records[rec.id] = rec
        }
      }
    } catch (_: Exception) {}
  }

  private fun persistIndexLocked() {
    val idxFile = indexFile ?: return
    val root = userRootDir ?: return
    root.mkdirs()
    val arr = JSONArray()
    records.values.forEach { arr.put(it.toJson(includeInline = true)) }
    val tmp = File(root, "media_library_index.json.tmp")
    tmp.writeText(arr.toString())
    if (!tmp.renameTo(idxFile)) {
      idxFile.writeText(arr.toString())
      tmp.delete()
    }
  }

  fun getAllRecords(): List<LocalMediaRecord> =
    lock.withLock {
      records.values.sortedWith(
        compareByDescending<LocalMediaRecord> { it.favorite }
          .thenByDescending { it.lastUsedAtMs }
          .thenByDescending { it.createdAtMs }
      )
    }

  fun getRecord(mediaId: String): LocalMediaRecord? = lock.withLock { records[mediaId] }

  fun getLocalMediaFile(mediaId: String): File? =
    lock.withLock {
      val rec = records[mediaId] ?: return null
      val dir = mediaDir ?: return null
      if (rec.fileName.isBlank()) return null
      val f = File(dir, rec.fileName)
      if (f.exists()) f else null
    }

  fun getAllAsJsonArray(): JSONArray {
    val arr = JSONArray()
    getAllRecords().forEach { arr.put(it.toJson(includeInline = false)) }
    return arr
  }

  fun importFromUri(
    uri: Uri,
    preferredMediaType: String?,
    projectId: String?,
    projectName: String?,
    onProgress: (Int) -> Unit = {},
  ): LocalMediaRecord {
    val activeDir = lock.withLock { requireMediaDir() }
    onProgress(5)
    val resolver = appContext.contentResolver
    val mimeFromResolver = resolver.getType(uri) ?: ""
    val displayName = resolveDisplayName(uri) ?: "Arquivo_Midia"
    val mediaType = inferMediaType(preferredMediaType, mimeFromResolver, displayName)
    val mimeType =
      mimeFromResolver.ifBlank {
        when (mediaType) {
          "image" -> "image/jpeg"
          "audio", "music" -> "audio/mpeg"
          else -> "video/mp4"
        }
      }
    val ext = inferExtension(displayName, mimeType, mediaType)
    val mediaId = newSafeId()
    val fileName = "$mediaId.$ext"
    val targetFile = File(activeDir, fileName)

    val expectedSize = resolveFileSize(uri)
    var copiedBytes = 0L
    resolver.openInputStream(uri)?.use { input ->
      FileOutputStream(targetFile).use { output ->
        val buf = ByteArray(64 * 1024)
        var lastPct = 5
        while (true) {
          val read = input.read(buf)
          if (read <= 0) break
          output.write(buf, 0, read)
          copiedBytes += read
          if (expectedSize > 0) {
            val pct = (10 + ((copiedBytes * 75) / expectedSize)).toInt().coerceIn(10, 85)
            if (pct != lastPct) {
              lastPct = pct
              onProgress(pct)
            }
          }
        }
        output.flush()
      }
    } ?: throw IllegalStateException("Não foi possível ler o arquivo selecionado.")

    onProgress(88)
    val finalSize = targetFile.length().coerceAtLeast(copiedBytes)
    val extracted = extractMetadata(targetFile, mediaId, mediaType)
    onProgress(95)

    val inlineDataUrl =
      if (finalSize in 1..(420 * 1024)) {
        try {
          val b64 = Base64.encodeToString(targetFile.readBytes(), Base64.NO_WRAP)
          "data:$mimeType;base64,$b64"
        } catch (_: Exception) {
          null
        }
      } else {
        null
      }

    val now = System.currentTimeMillis()
    val pIds = if (!projectId.isNullOrBlank()) listOf(projectId) else emptyList()
    val record =
      LocalMediaRecord(
        id = mediaId,
        name = displayName,
        mediaType = mediaType,
        mimeType = mimeType,
        fileName = fileName,
        durationSec = extracted.durationSec,
        sizeBytes = finalSize,
        width = extracted.width,
        height = extracted.height,
        fps = extracted.fps,
        favorite = false,
        trashed = false,
        projectIds = pIds,
        primaryProjectId = projectId?.takeIf { it.isNotBlank() },
        primaryProjectName = projectName?.takeIf { it.isNotBlank() },
        thumbnailDataUrl = extracted.thumbnailDataUrl,
        inlineDataUrl = inlineDataUrl,
        createdAtMs = now,
        updatedAtMs = now,
        lastUsedAtMs = now,
        cloudSynced = false,
      )

    lock.withLock {
      records[record.id] = record
      persistIndexLocked()
    }
    onProgress(100)
    return record
  }

  fun saveBase64Media(
    requestedId: String?,
    name: String,
    mediaType: String,
    mimeType: String,
    durationSec: Double,
    width: Int,
    height: Int,
    fps: Int,
    base64Data: String,
    thumbDataUrl: String?,
    projectId: String?,
    projectName: String?,
  ): LocalMediaRecord {
    val activeDir = lock.withLock { requireMediaDir() }
    val safeId =
      requestedId?.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")?.takeIf { it.isNotBlank() }
        ?: newSafeId()
    val bytes = Base64.decode(base64Data, Base64.DEFAULT)
    val ext = inferExtension(name, mimeType, mediaType)
    val fileName = "$safeId.$ext"
    val targetFile = File(activeDir, fileName)
    FileOutputStream(targetFile).use { it.write(bytes) }

    val extracted =
      if (thumbDataUrl.isNullOrBlank() || durationSec <= 0.0) {
        extractMetadata(targetFile, safeId, mediaType)
      } else {
        ExtractedMeta(durationSec, width, height, fps, thumbDataUrl)
      }

    val finalThumb = thumbDataUrl?.takeIf { it.isNotBlank() } ?: extracted.thumbnailDataUrl
    val inlineDataUrl =
      if (bytes.size in 1..(420 * 1024)) {
        "data:$mimeType;base64,${Base64.encodeToString(bytes, Base64.NO_WRAP)}"
      } else {
        null
      }

    val now = System.currentTimeMillis()
    val pIds = if (!projectId.isNullOrBlank()) listOf(projectId) else emptyList()
    val record =
      LocalMediaRecord(
        id = safeId,
        name = name.ifBlank { "Arquivo" },
        mediaType = mediaType,
        mimeType = mimeType.ifBlank { "video/mp4" },
        fileName = fileName,
        durationSec = if (durationSec > 0) durationSec else extracted.durationSec,
        sizeBytes = targetFile.length(),
        width = if (width > 0) width else extracted.width,
        height = if (height > 0) height else extracted.height,
        fps = if (fps > 0) fps else extracted.fps,
        favorite = false,
        trashed = false,
        projectIds = pIds,
        primaryProjectId = projectId?.takeIf { it.isNotBlank() },
        primaryProjectName = projectName?.takeIf { it.isNotBlank() },
        thumbnailDataUrl = finalThumb,
        inlineDataUrl = inlineDataUrl,
        createdAtMs = now,
        updatedAtMs = now,
        lastUsedAtMs = now,
        cloudSynced = false,
      )

    lock.withLock {
      records[record.id] = record
      persistIndexLocked()
    }
    return record
  }

  fun attachDownloadedMediaFile(mediaId: String, bytes: ByteArray): LocalMediaRecord? =
    lock.withLock {
      val cur = records[mediaId] ?: return null
      val dir = mediaDir ?: return null
      val ext = inferExtension(cur.name, cur.mimeType, cur.mediaType)
      val fileName = "$mediaId.$ext"
      File(dir, fileName).writeBytes(bytes)
      val updated = cur.copy(fileName = fileName)
      records[mediaId] = updated
      persistIndexLocked()
      updated
    }

  fun updateCloudStorageRefs(
    mediaId: String,
    storagePath: String?,
    storageDownloadUrl: String?,
    driveFileId: String?,
  ): LocalMediaRecord? =
    lock.withLock {
      val cur = records[mediaId] ?: return null
      val updated =
        cur.copy(
          storagePath = storagePath?.takeIf { it.isNotBlank() } ?: cur.storagePath,
          storageDownloadUrl =
            storageDownloadUrl?.takeIf { it.isNotBlank() } ?: cur.storageDownloadUrl,
          driveFileId = driveFileId?.takeIf { it.isNotBlank() } ?: cur.driveFileId,
        )
      records[mediaId] = updated
      persistIndexLocked()
      updated
    }

  fun toggleFavorite(mediaId: String): LocalMediaRecord? =
    lock.withLock {
      val cur = records[mediaId] ?: return null
      val updated = cur.copy(favorite = !cur.favorite, updatedAtMs = System.currentTimeMillis())
      records[mediaId] = updated
      persistIndexLocked()
      updated
    }

  fun touchUsed(mediaId: String): LocalMediaRecord? =
    lock.withLock {
      val cur = records[mediaId] ?: return null
      val updated = cur.copy(lastUsedAtMs = System.currentTimeMillis())
      records[mediaId] = updated
      persistIndexLocked()
      updated
    }

  fun associateProject(mediaId: String, projectId: String, projectName: String): LocalMediaRecord? =
    lock.withLock {
      val cur = records[mediaId] ?: return null
      if (projectId.isBlank()) return cur
      val nextIds = (cur.projectIds + projectId).distinct().take(50)
      val updated =
        cur.copy(
          projectIds = nextIds,
          primaryProjectId = cur.primaryProjectId ?: projectId,
          primaryProjectName = cur.primaryProjectName ?: projectName.takeIf { it.isNotBlank() },
          updatedAtMs = System.currentTimeMillis(),
          lastUsedAtMs = System.currentTimeMillis(),
        )
      records[mediaId] = updated
      persistIndexLocked()
      updated
    }

  fun duplicateItem(
    mediaId: String,
    targetProjectId: String?,
    targetProjectName: String?,
  ): LocalMediaRecord? =
    lock.withLock {
      val cur = records[mediaId] ?: return null
      val now = System.currentTimeMillis()
      val newId = newSafeId()
      val baseProjects =
        if (!targetProjectId.isNullOrBlank()) listOf(targetProjectId) else cur.projectIds
      val copy =
        cur.copy(
          id = newId,
          name = "${cur.name} (Cópia)",
          favorite = false,
          trashed = false,
          projectIds = baseProjects.distinct().take(50),
          primaryProjectId = targetProjectId?.takeIf { it.isNotBlank() } ?: cur.primaryProjectId,
          primaryProjectName =
            targetProjectName?.takeIf { it.isNotBlank() } ?: cur.primaryProjectName,
          createdAtMs = now,
          updatedAtMs = now,
          lastUsedAtMs = now,
          cloudSynced = false,
        )
      records[newId] = copy
      persistIndexLocked()
      copy
    }

  fun setTrashed(mediaId: String, trashed: Boolean): LocalMediaRecord? =
    lock.withLock {
      val cur = records[mediaId] ?: return null
      val updated = cur.copy(trashed = trashed, updatedAtMs = System.currentTimeMillis())
      records[mediaId] = updated
      persistIndexLocked()
      updated
    }

  fun deletePermanently(mediaId: String): Boolean =
    lock.withLock {
      val removed = records.remove(mediaId) ?: return false
      if (removed.fileName.isNotBlank()) {
        val stillReferenced = records.values.any { it.fileName == removed.fileName }
        if (!stillReferenced) {
          mediaDir?.let { File(it, removed.fileName).delete() }
        }
      }
      thumbDir?.let { File(it, "$mediaId.jpg").delete() }
      persistIndexLocked()
      true
    }

  fun markCloudSynced(mediaId: String) {
    lock.withLock {
      val cur = records[mediaId] ?: return
      if (!cur.cloudSynced) {
        records[mediaId] = cur.copy(cloudSynced = true)
        persistIndexLocked()
      }
    }
  }

  fun mergeFromCloud(cloudDocs: List<MediaItemDoc>): Boolean {
    var changed = false
    lock.withLock {
      for (doc in cloudDocs) {
        val docId = doc.id
        if (docId.isBlank()) continue
        val cloudUpdatedMs = doc.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
        val existing = records[docId]
        if (existing == null) {
          var restoredFileName = ""
          if (!doc.inlineDataUrl.isNullOrBlank()) {
            restoredFileName =
              materializeInlineDataUrl(docId, doc.name, doc.mimeType, doc.mediaType, doc.inlineDataUrl)
          }
          records[docId] =
            LocalMediaRecord(
              id = docId,
              name = doc.name,
              mediaType = doc.mediaType,
              mimeType = doc.mimeType,
              fileName = restoredFileName,
              durationSec = doc.durationSec,
              sizeBytes = doc.sizeBytes,
              width = doc.width.toInt(),
              height = doc.height.toInt(),
              fps = doc.fps.toInt(),
              favorite = doc.favorite,
              trashed = doc.trashed,
              projectIds = doc.projectIds,
              primaryProjectId = doc.primaryProjectId,
              primaryProjectName = doc.primaryProjectName,
              thumbnailDataUrl = doc.thumbnailDataUrl ?: "",
              inlineDataUrl = doc.inlineDataUrl,
              storagePath = doc.storagePath,
              storageDownloadUrl = doc.storageDownloadUrl,
              driveFileId = doc.driveFileId,
              createdAtMs = doc.createdAt?.toDate()?.time ?: cloudUpdatedMs,
              updatedAtMs = cloudUpdatedMs,
              lastUsedAtMs = cloudUpdatedMs,
              cloudSynced = true,
            )
          changed = true
        } else {
          if (cloudUpdatedMs > existing.updatedAtMs ||
              (existing.storageDownloadUrl.isNullOrBlank() && !doc.storageDownloadUrl.isNullOrBlank()) ||
              (existing.driveFileId.isNullOrBlank() && !doc.driveFileId.isNullOrBlank())
          ) {
            var nextFileName = existing.fileName
            if (nextFileName.isBlank() && !doc.inlineDataUrl.isNullOrBlank()) {
              nextFileName =
                materializeInlineDataUrl(docId, doc.name, doc.mimeType, doc.mediaType, doc.inlineDataUrl)
            }
            records[docId] =
              existing.copy(
                name = doc.name,
                favorite = doc.favorite,
                trashed = doc.trashed,
                projectIds = (existing.projectIds + doc.projectIds).distinct().take(50),
                primaryProjectId = doc.primaryProjectId ?: existing.primaryProjectId,
                primaryProjectName = doc.primaryProjectName ?: existing.primaryProjectName,
                thumbnailDataUrl =
                  doc.thumbnailDataUrl?.takeIf { it.isNotBlank() } ?: existing.thumbnailDataUrl,
                storagePath = doc.storagePath ?: existing.storagePath,
                storageDownloadUrl = doc.storageDownloadUrl ?: existing.storageDownloadUrl,
                driveFileId = doc.driveFileId ?: existing.driveFileId,
                fileName = nextFileName,
                updatedAtMs = maxOf(cloudUpdatedMs, existing.updatedAtMs),
                cloudSynced = true,
              )
            changed = true
          } else if (!existing.cloudSynced) {
            records[docId] = existing.copy(cloudSynced = true)
            changed = true
          }
        }
      }
      if (changed) persistIndexLocked()
    }
    return changed
  }

  private fun materializeInlineDataUrl(
    mediaId: String,
    name: String,
    mimeType: String,
    mediaType: String,
    dataUrl: String,
  ): String {
    val dir = mediaDir ?: return ""
    return try {
      val commaIdx = dataUrl.indexOf(',')
      if (commaIdx <= 0) return ""
      val b64 = dataUrl.substring(commaIdx + 1)
      val bytes = Base64.decode(b64, Base64.DEFAULT)
      val ext = inferExtension(name, mimeType, mediaType)
      val fileName = "$mediaId.$ext"
      File(dir, fileName).writeBytes(bytes)
      fileName
    } catch (_: Exception) {
      ""
    }
  }

  fun openMediaWebResponse(mediaId: String, rangeHeader: String?): WebResourceResponse? {
    val rec = getRecord(mediaId) ?: return null
    val dir = lock.withLock { mediaDir } ?: return null
    if (rec.fileName.isBlank()) return null
    val file = File(dir, rec.fileName)
    if (!file.exists()) return null

    val total = file.length()
    val mime = rec.mimeType.ifBlank { "video/mp4" }
    val headers =
      mutableMapOf(
        "Accept-Ranges" to "bytes",
        "Access-Control-Allow-Origin" to "*",
        "Cache-Control" to "no-store",
      )

    if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=")) {
      val rangeSpec = rangeHeader.removePrefix("bytes=").trim().split(",")[0]
      val parts = rangeSpec.split("-")
      val start = parts.getOrNull(0)?.toLongOrNull() ?: 0L
      val endRequested = parts.getOrNull(1)?.toLongOrNull()
      val end = (endRequested ?: (total - 1)).coerceAtMost(total - 1).coerceAtLeast(start)
      val contentLen = (end - start + 1).coerceAtLeast(0L)
      headers["Content-Range"] = "bytes $start-$end/$total"
      headers["Content-Length"] = contentLen.toString()
      val stream = BoundedRandomAccessInputStream(file, start, contentLen)
      return WebResourceResponse(mime, null, 206, "Partial Content", headers, stream)
    }

    headers["Content-Length"] = total.toString()
    return WebResourceResponse(mime, null, 200, "OK", headers, FileInputStream(file))
  }

  fun openThumbWebResponse(mediaId: String): WebResourceResponse? {
    val dir = lock.withLock { thumbDir } ?: return null
    val file = File(dir, "$mediaId.jpg")
    if (!file.exists()) return null
    val headers = mapOf("Access-Control-Allow-Origin" to "*")
    return WebResourceResponse("image/jpeg", null, 200, "OK", headers, FileInputStream(file))
  }

  private data class ExtractedMeta(
    val durationSec: Double,
    val width: Int,
    val height: Int,
    val fps: Int,
    val thumbnailDataUrl: String,
  )

  private fun extractMetadata(file: File, mediaId: String, mediaType: String): ExtractedMeta {
    if (mediaType == "image") {
      return try {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        val w = opts.outWidth.coerceAtLeast(0)
        val h = opts.outHeight.coerceAtLeast(0)
        val bmp = decodeScaledBitmap(file.absolutePath, 320)
        val thumbDataUrl = bmp?.let { saveThumbAndEncode(mediaId, it) } ?: ""
        bmp?.recycle()
        ExtractedMeta(0.0, w, h, 30, thumbDataUrl)
      } catch (_: Exception) {
        ExtractedMeta(0.0, 0, 0, 30, "")
      }
    }

    val retriever = MediaMetadataRetriever()
    return try {
      retriever.setDataSource(file.absolutePath)
      val durMs =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
          ?: 0L
      val durationSec = (durMs / 1000.0).coerceAtLeast(0.0)
      val w =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
          ?: 0
      val h =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
          ?: 0
      val fpsRaw =
        retriever
          .extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
          ?.toFloatOrNull()
          ?.toInt()
          ?.coerceIn(1, 240) ?: 30

      var thumbDataUrl = ""
      if (mediaType == "video") {
        val frameTimeUs = (durMs.coerceAtLeast(200L) * 150L).coerceAtMost(2_000_000L)
        val rawBmp =
          retriever.getFrameAtTime(frameTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: retriever.getFrameAtTime(0)
        if (rawBmp != null) {
          val scaled = scaleBitmapMax(rawBmp, 320)
          thumbDataUrl = saveThumbAndEncode(mediaId, scaled)
          if (scaled !== rawBmp) scaled.recycle()
          rawBmp.recycle()
        }
      }
      ExtractedMeta(durationSec, w, h, fpsRaw, thumbDataUrl)
    } catch (_: Exception) {
      ExtractedMeta(0.0, 0, 0, 30, "")
    } finally {
      try {
        retriever.release()
      } catch (_: Exception) {}
    }
  }

  private fun saveThumbAndEncode(mediaId: String, bmp: Bitmap): String {
    val tDir = lock.withLock { thumbDir }
    val baos = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.JPEG, 78, baos)
    val bytes = baos.toByteArray()
    if (tDir != null) {
      try {
        File(tDir, "$mediaId.jpg").writeBytes(bytes)
      } catch (_: Exception) {}
    }
    return "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
  }

  private fun decodeScaledBitmap(path: String, maxDim: Int): Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, opts)
    var sample = 1
    while (opts.outWidth / sample > maxDim * 2 || opts.outHeight / sample > maxDim * 2) {
      sample *= 2
    }
    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
    val bmp = BitmapFactory.decodeFile(path, decodeOpts) ?: return null
    val scaled = scaleBitmapMax(bmp, maxDim)
    if (scaled !== bmp) bmp.recycle()
    return scaled
  }

  private fun scaleBitmapMax(src: Bitmap, maxDim: Int): Bitmap {
    val maxSide = maxOf(src.width, src.height)
    if (maxSide <= maxDim || maxSide <= 0) return src
    val ratio = maxDim.toFloat() / maxSide.toFloat()
    val nw = (src.width * ratio).toInt().coerceAtLeast(1)
    val nh = (src.height * ratio).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(src, nw, nh, true)
  }

  private fun resolveDisplayName(uri: Uri): String? {
    return try {
      appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
      }
    } catch (_: Exception) {
      null
    } ?: uri.lastPathSegment?.substringAfterLast('/')
  }

  private fun resolveFileSize(uri: Uri): Long {
    return try {
      appContext.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
        if (it.moveToFirst()) it.getLong(0) else -1L
      } ?: -1L
    } catch (_: Exception) {
      -1L
    }
  }

  private fun inferMediaType(preferred: String?, mime: String, name: String): String {
    if (preferred in listOf("video", "image", "audio", "music")) return preferred!!
    val lowerMime = mime.lowercase()
    val lowerName = name.lowercase()
    return when {
      lowerMime.startsWith("image/") ||
        lowerName.endsWith(".jpg") ||
        lowerName.endsWith(".jpeg") ||
        lowerName.endsWith(".png") ||
        lowerName.endsWith(".webp") -> "image"
      lowerMime.startsWith("audio/") ||
        lowerName.endsWith(".mp3") ||
        lowerName.endsWith(".wav") ||
        lowerName.endsWith(".m4a") ||
        lowerName.endsWith(".aac") ||
        lowerName.endsWith(".ogg") -> "audio"
      else -> "video"
    }
  }

  private fun inferExtension(name: String, mime: String, mediaType: String): String {
    val dotExt = name.substringAfterLast('.', "").lowercase().replace(Regex("[^a-z0-9]"), "")
    if (dotExt.length in 2..5) return dotExt
    val lowerMime = mime.lowercase()
    return when {
      lowerMime.contains("webm") -> "webm"
      lowerMime.contains("png") -> "png"
      lowerMime.contains("webp") -> "webp"
      lowerMime.contains("jpeg") || lowerMime.contains("jpg") -> "jpg"
      lowerMime.contains("mpeg") || lowerMime.contains("mp3") -> "mp3"
      lowerMime.contains("wav") -> "wav"
      lowerMime.contains("m4a") || lowerMime.contains("mp4a") -> "m4a"
      mediaType == "image" -> "jpg"
      mediaType == "audio" || mediaType == "music" -> "mp3"
      else -> "mp4"
    }
  }

  private class BoundedRandomAccessInputStream(
    file: File,
    startOffset: Long,
    private var remaining: Long,
  ) : InputStream() {
    private val raf = RandomAccessFile(file, "r").apply { seek(startOffset) }

    override fun read(): Int {
      if (remaining <= 0) return -1
      val b = raf.read()
      if (b >= 0) remaining--
      return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
      if (remaining <= 0) return -1
      val toRead = minOf(len.toLong(), remaining).toInt()
      val read = raf.read(b, off, toRead)
      if (read > 0) remaining -= read
      return read
    }

    override fun close() {
      try {
        raf.close()
      } catch (_: Exception) {}
    }
  }
}
