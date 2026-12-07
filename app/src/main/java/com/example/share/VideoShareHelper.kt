package com.example.share

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

object VideoShareHelper {

  fun getShareUri(context: Context, file: File): Uri {
    return FileProvider.getUriForFile(
      context,
      "${context.packageName}.fileprovider",
      file,
    )
  }

  fun copyCaptionToClipboard(context: Context, caption: String): Boolean {
    return try {
      val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ?: return false
      cm.setPrimaryClip(ClipData.newPlainText("Legenda Editor Pro", caption))
      true
    } catch (_: Exception) {
      false
    }
  }

  private fun isPackageInstalled(context: Context, packageName: String): Boolean {
    return try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.packageManager.getPackageInfo(
          packageName,
          PackageManager.PackageInfoFlags.of(0),
        )
      } else {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(packageName, 0)
      }
      true
    } catch (_: Exception) {
      false
    }
  }

  private fun firstInstalledPackage(context: Context, candidates: List<String>): String? {
    return candidates.firstOrNull { isPackageInstalled(context, it) }
  }

  fun shareVideo(
    context: Context,
    file: File,
    mimeType: String,
    target: String,
    caption: String,
    title: String = "Meu Vídeo",
  ): Boolean {
    if (!file.exists() || file.length() <= 0L) {
      Toast.makeText(context, "Exporte o vídeo primeiro antes de compartilhar.", Toast.LENGTH_SHORT)
        .show()
      return false
    }

    val safeMime = mimeType.ifBlank { "video/mp4" }
    val uri = getShareUri(context, file)
    if (caption.isNotBlank()) {
      copyCaptionToClipboard(context, caption)
    }

    return when (target) {
      "instagram_stories" -> launchInstagramStories(context, uri, safeMime, caption)
      "instagram_reels" -> launchInstagramReels(context, uri, safeMime, caption)
      "instagram_feed" ->
        launchTargetedSend(
          context = context,
          uri = uri,
          mimeType = safeMime,
          packageName = "com.instagram.android",
          appDisplayName = "Instagram",
          caption = caption,
          title = title,
        )
      "tiktok" -> {
        val pkg =
          firstInstalledPackage(
            context,
            listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
          )
        if (pkg != null) {
          launchTargetedSend(context, uri, safeMime, pkg, "TikTok", caption, title)
        } else {
          launchSystemChooser(
            context,
            uri,
            safeMime,
            caption,
            title,
            "TikTok não encontrado — abrindo opções de compartilhamento",
          )
        }
      }
      "youtube_shorts" ->
        launchTargetedSend(
          context = context,
          uri = uri,
          mimeType = safeMime,
          packageName = "com.google.android.youtube",
          appDisplayName = "YouTube",
          caption = caption,
          title = title,
        )
      "whatsapp" -> {
        val pkg = firstInstalledPackage(context, listOf("com.whatsapp", "com.whatsapp.w4b"))
        if (pkg != null) {
          launchTargetedSend(context, uri, safeMime, pkg, "WhatsApp", caption, title)
        } else {
          launchSystemChooser(
            context,
            uri,
            safeMime,
            caption,
            title,
            "WhatsApp não encontrado — abrindo opções de compartilhamento",
          )
        }
      }
      "facebook" ->
        launchTargetedSend(
          context = context,
          uri = uri,
          mimeType = safeMime,
          packageName = "com.facebook.katana",
          appDisplayName = "Facebook",
          caption = caption,
          title = title,
        )
      else -> launchSystemChooser(context, uri, safeMime, caption, title, null)
    }
  }

  private fun launchInstagramStories(
    context: Context,
    uri: Uri,
    mimeType: String,
    caption: String,
  ): Boolean {
    val igPkg = "com.instagram.android"
    if (isPackageInstalled(context, igPkg)) {
      try {
        context.grantUriPermission(igPkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val storyIntent =
          Intent("com.instagram.share.ADD_TO_STORY").apply {
            setDataAndType(uri, mimeType)
            setPackage(igPkg)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra("source_application", context.packageName)
            putExtra("interactive_asset_uri", uri)
          }
        if (storyIntent.resolveActivity(context.packageManager) != null) {
          context.startActivity(storyIntent)
          return true
        }
      } catch (_: Exception) {}
      return launchTargetedSend(context, uri, mimeType, igPkg, "Instagram", caption, "Stories")
    }
    return launchSystemChooser(
      context,
      uri,
      mimeType,
      caption,
      "Instagram Stories",
      "Instagram não instalado — abrindo compartilhamento nativo",
    )
  }

  private fun launchInstagramReels(
    context: Context,
    uri: Uri,
    mimeType: String,
    caption: String,
  ): Boolean {
    val igPkg = "com.instagram.android"
    if (isPackageInstalled(context, igPkg)) {
      try {
        context.grantUriPermission(igPkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val reelIntent =
          Intent("com.instagram.share.ADD_TO_REEL").apply {
            setDataAndType(uri, mimeType)
            setPackage(igPkg)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra("source_application", context.packageName)
          }
        if (reelIntent.resolveActivity(context.packageManager) != null) {
          context.startActivity(reelIntent)
          return true
        }
      } catch (_: Exception) {}
      return launchTargetedSend(context, uri, mimeType, igPkg, "Instagram Reels", caption, "Reels")
    }
    return launchSystemChooser(
      context,
      uri,
      mimeType,
      caption,
      "Instagram Reels",
      "Instagram não instalado — abrindo compartilhamento nativo",
    )
  }

  private fun launchTargetedSend(
    context: Context,
    uri: Uri,
    mimeType: String,
    packageName: String,
    appDisplayName: String,
    caption: String,
    title: String,
  ): Boolean {
    if (isPackageInstalled(context, packageName)) {
      try {
        context.grantUriPermission(packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val sendIntent =
          Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            if (caption.isNotBlank()) putExtra(Intent.EXTRA_TEXT, caption)
            if (title.isNotBlank()) putExtra(Intent.EXTRA_TITLE, title)
            clipData = ClipData.newRawUri(title.ifBlank { "Video" }, uri)
            setPackage(packageName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
          }
        if (sendIntent.resolveActivity(context.packageManager) != null) {
          context.startActivity(sendIntent)
          return true
        }
      } catch (_: Exception) {}
    }
    return launchSystemChooser(
      context,
      uri,
      mimeType,
      caption,
      title,
      "$appDisplayName não encontrado — abrindo opções de compartilhamento",
    )
  }

  private fun launchSystemChooser(
    context: Context,
    uri: Uri,
    mimeType: String,
    caption: String,
    title: String,
    fallbackToast: String?,
  ): Boolean {
    return try {
      if (!fallbackToast.isNullOrBlank()) {
        Toast.makeText(context, fallbackToast, Toast.LENGTH_SHORT).show()
      }
      val sendIntent =
        Intent(Intent.ACTION_SEND).apply {
          type = mimeType
          putExtra(Intent.EXTRA_STREAM, uri)
          if (caption.isNotBlank()) putExtra(Intent.EXTRA_TEXT, caption)
          if (title.isNotBlank()) putExtra(Intent.EXTRA_TITLE, title)
          clipData = ClipData.newRawUri(title.ifBlank { "Video" }, uri)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      val chooser =
        Intent.createChooser(sendIntent, "Compartilhar vídeo").apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      context.startActivity(chooser)
      true
    } catch (e: Exception) {
      Toast.makeText(
          context,
          "Não foi possível abrir compartilhamento: ${e.localizedMessage ?: "erro"}",
          Toast.LENGTH_SHORT,
        )
        .show()
      false
    }
  }
}
