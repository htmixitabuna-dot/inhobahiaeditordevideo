package com.example.data

import android.content.Context
import java.io.File
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import org.json.JSONArray
import org.json.JSONObject

data class LocalProjectRecord(
  val id: String,
  val name: String,
  val aspectRatio: String,
  val durationSec: Double,
  val trashed: Boolean,
  val thumbnailDataUrl: String,
  val projectJson: String,
  val createdAtMs: Long,
  val updatedAtMs: Long,
  val cloudSynced: Boolean,
) {
  fun toJson(): JSONObject =
    JSONObject().apply {
      put("id", id)
      put("name", name)
      put("aspectRatio", aspectRatio)
      put("durationSec", durationSec)
      put("trashed", trashed)
      put("thumbnailDataUrl", thumbnailDataUrl)
      put("projectJson", projectJson)
      put("createdAtMs", createdAtMs)
      put("updatedAtMs", updatedAtMs)
      put("cloudSynced", cloudSynced)
    }

  fun toFirestoreDoc(uid: String): EditorProjectDoc =
    EditorProjectDoc(
      id = id,
      userId = uid,
      name = name,
      aspectRatio = aspectRatio,
      durationSec = durationSec,
      trashed = trashed,
      thumbnailDataUrl = thumbnailDataUrl.takeIf { it.isNotBlank() && it.length <= 160000 },
      projectJson = projectJson.ifBlank { "{}" }.take(300000),
    )

  companion object {
    fun fromJson(obj: JSONObject): LocalProjectRecord =
      LocalProjectRecord(
        id = obj.optString("id"),
        name = obj.optString("name", "Meu Projeto"),
        aspectRatio = obj.optString("aspectRatio", "9:16"),
        durationSec = obj.optDouble("durationSec", 0.0),
        trashed = obj.optBoolean("trashed", false),
        thumbnailDataUrl = obj.optString("thumbnailDataUrl", ""),
        projectJson = obj.optString("projectJson", "{}"),
        createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
        updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()),
        cloudSynced = obj.optBoolean("cloudSynced", false),
      )
  }
}

class LocalProjectStore(context: Context) {
  private val appContext = context.applicationContext
  private val lock = ReentrantLock()
  private val projects = linkedMapOf<String, LocalProjectRecord>()

  private var activeUserId: String? = null
  private var userRootDir: File? = null
  private var indexFile: File? = null

  private fun sanitizeUid(uid: String): String =
    uid.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)

  fun setActiveUser(uid: String?) {
    lock.withLock {
      val cleanUid = uid?.takeIf { it.isNotBlank() }?.let { sanitizeUid(it) }
      if (cleanUid == activeUserId && (cleanUid == null || userRootDir != null)) {
        return
      }
      projects.clear()
      activeUserId = cleanUid
      if (cleanUid == null) {
        userRootDir = null
        indexFile = null
        return
      }
      val root = File(appContext.filesDir, "users/$cleanUid").apply { mkdirs() }
      userRootDir = root
      indexFile = File(root, "projects_index.json")
      loadIndexLocked()
    }
  }

  fun clearAllDataForUser(uid: String) {
    val cleanUid = sanitizeUid(uid)
    lock.withLock {
      if (activeUserId == cleanUid) {
        projects.clear()
        activeUserId = null
        userRootDir = null
        indexFile = null
      }
      File(appContext.filesDir, "users/$cleanUid/projects_index.json").delete()
    }
  }

  private fun loadIndexLocked() {
    projects.clear()
    val idxFile = indexFile ?: return
    if (!idxFile.exists()) return
    try {
      val raw = idxFile.readText()
      if (raw.isBlank()) return
      val arr = JSONArray(raw)
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val rec = LocalProjectRecord.fromJson(obj)
        if (rec.id.isNotBlank()) projects[rec.id] = rec
      }
    } catch (_: Exception) {}
  }

  private fun persistLocked() {
    val idxFile = indexFile ?: return
    val root = userRootDir ?: return
    root.mkdirs()
    val arr = JSONArray()
    projects.values.forEach { arr.put(it.toJson()) }
    val tmp = File(root, "projects_index.json.tmp")
    tmp.writeText(arr.toString())
    if (!tmp.renameTo(idxFile)) {
      idxFile.writeText(arr.toString())
      tmp.delete()
    }
  }

  fun getAllProjects(): List<LocalProjectRecord> =
    lock.withLock { projects.values.sortedByDescending { it.updatedAtMs } }

  fun getAllAsJsonArray(): JSONArray {
    val arr = JSONArray()
    getAllProjects().forEach { arr.put(it.toJson()) }
    return arr
  }

  fun upsertFromSnapshot(snapshotJson: String, trashedOverride: Boolean? = null): LocalProjectRecord? {
    val obj = try { JSONObject(snapshotJson) } catch (_: Exception) { return null }
    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
    val now = System.currentTimeMillis()
    val name = obj.optString("name", "Meu Projeto").ifBlank { "Meu Projeto" }
    val ratio = obj.optString("aspectRatio", "9:16")
    val durationSec = obj.optDouble("durationSec", 0.0)
    val thumb = obj.optString("thumbnailDataUrl", obj.optString("thumb", ""))
    val updatedAtMs = obj.optLong("updatedAt", now).takeIf { it > 0L } ?: now

    return lock.withLock {
      if (activeUserId == null) return null
      val prev = projects[id]
      val rec =
        LocalProjectRecord(
          id = id,
          name = name,
          aspectRatio = ratio,
          durationSec = durationSec,
          trashed = trashedOverride ?: obj.optBoolean("trashed", prev?.trashed ?: false),
          thumbnailDataUrl = thumb.ifBlank { prev?.thumbnailDataUrl ?: "" },
          projectJson = snapshotJson,
          createdAtMs = prev?.createdAtMs ?: now,
          updatedAtMs = updatedAtMs,
          cloudSynced = false,
        )
      projects[id] = rec
      persistLocked()
      rec
    }
  }

  fun setTrashed(projectId: String, trashed: Boolean): LocalProjectRecord? =
    lock.withLock {
      val cur = projects[projectId] ?: return null
      val obj = try { JSONObject(cur.projectJson) } catch (_: Exception) { JSONObject() }
      obj.put("trashed", trashed)
      val updated =
        cur.copy(
          trashed = trashed,
          projectJson = obj.toString(),
          updatedAtMs = System.currentTimeMillis(),
          cloudSynced = false,
        )
      projects[projectId] = updated
      persistLocked()
      updated
    }

  fun deletePermanently(projectId: String): Boolean =
    lock.withLock {
      val removed = projects.remove(projectId) != null
      if (removed) persistLocked()
      removed
    }

  fun markCloudSynced(projectId: String) {
    lock.withLock {
      val cur = projects[projectId] ?: return
      if (!cur.cloudSynced) {
        projects[projectId] = cur.copy(cloudSynced = true)
        persistLocked()
      }
    }
  }

  fun mergeFromCloud(cloudDocs: List<EditorProjectDoc>): Boolean {
    var changed = false
    lock.withLock {
      for (doc in cloudDocs) {
        val docId = doc.id
        if (docId.isBlank()) continue
        val cloudUpdated = doc.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
        val existing = projects[docId]
        if (existing == null || cloudUpdated > existing.updatedAtMs) {
          projects[docId] =
            LocalProjectRecord(
              id = docId,
              name = doc.name.ifBlank { existing?.name ?: "Meu Projeto" },
              aspectRatio = doc.aspectRatio,
              durationSec = doc.durationSec,
              trashed = doc.trashed,
              thumbnailDataUrl = doc.thumbnailDataUrl ?: existing?.thumbnailDataUrl ?: "",
              projectJson = doc.projectJson.ifBlank { existing?.projectJson ?: "{}" },
              createdAtMs = doc.createdAt?.toDate()?.time ?: existing?.createdAtMs ?: cloudUpdated,
              updatedAtMs = cloudUpdated,
              cloudSynced = true,
            )
          changed = true
        } else if (!existing.cloudSynced) {
          projects[docId] = existing.copy(cloudSynced = true)
          changed = true
        }
      }
      if (changed) persistLocked()
    }
    return changed
  }
}
