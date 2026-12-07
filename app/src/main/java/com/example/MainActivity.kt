package com.example

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentValues
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.EmailAuthHelper
import com.example.auth.attemptAutoSignIn
import com.example.auth.authStateFlow
import com.example.auth.onGoogleSignInClicked
import com.example.auth.signOutWithCleanup
import com.example.data.CloudSyncUiState
import com.example.data.CloudSyncViewModel
import com.example.data.FirestoreRepository
import com.example.data.LocalMediaLibraryStore
import com.example.data.LocalProjectStore
import com.example.data.ProfileLoadState
import com.example.data.StorageAndDriveRepository
import com.example.legal.LegalDocType
import com.example.legal.LegalDocuments
import com.example.legal.TermsAcceptanceStore
import com.example.share.VideoShareHelper
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.LegalDocumentScreen
import com.example.ui.screens.LibraryLoadingScreen
import com.example.ui.screens.MyAccountScreen
import com.example.ui.screens.TermsUpdatedGateScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.ObsidianBg
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(AndroidColor.parseColor("#06040B")),
      navigationBarStyle = SystemBarStyle.dark(AndroidColor.parseColor("#06040B")),
    )
    setContent {
      MyApplicationTheme {
        EditorProHostScreen(onExitApp = { finish() })
      }
    }
  }
}

private data class PendingLibraryPickRequest(
  val preferredType: String?,
  val projectId: String?,
  val projectName: String?,
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EditorProHostScreen(onExitApp: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val mainHandler = remember { Handler(Looper.getMainLooper()) }

  val credentialManager = remember(context) { CredentialManager.create(context) }
  val localMediaStore = remember(context) { LocalMediaLibraryStore(context) }
  val localProjectStore = remember(context) { LocalProjectStore(context) }
  val firestoreRepository = remember(context) { FirestoreRepository(context) }
  val storageAndDriveRepo = remember(context) { StorageAndDriveRepository(context) }
  val termsStore = remember(context) { TermsAcceptanceStore(context) }

  val currentUser by
    remember { Firebase.auth.authStateFlow() }
      .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

  var authErrorMessage by remember { mutableStateOf<String?>(null) }
  var isGoogleAuthBusy by remember { mutableStateOf(false) }
  var pendingDrivePromptForUid by remember { mutableStateOf<String?>(null) }

  LaunchedEffect(Unit) {
    attemptAutoSignIn(
      context = context,
      credentialManager = credentialManager,
      onAuthSuccess = {},
      onUnauthenticated = {},
      scope = scope,
    )
  }

  val user = currentUser
  if (user == null) {
    remember {
      localMediaStore.setActiveUser(null)
      localProjectStore.setActiveUser(null)
      true
    }
    AuthScreen(
      isGoogleBusy = isGoogleAuthBusy,
      externalError = authErrorMessage,
      onTermsAcceptedRecorded = { accepted ->
        termsStore.markPendingPreAuthAcceptance(accepted)
      },
      onGoogleClick = {
        authErrorMessage = null
        isGoogleAuthBusy = true
        onGoogleSignInClicked(
          context = context,
          credentialManager = credentialManager,
          onAuthSuccess = {
            isGoogleAuthBusy = false
            pendingDrivePromptForUid = Firebase.auth.currentUser?.uid
          },
          onAuthError = { err ->
            isGoogleAuthBusy = false
            authErrorMessage = err
          },
          scope = scope,
          onAuthCancelled = {
            isGoogleAuthBusy = false
          },
        )
      },
      onEmailAuthSuccess = { _, _, _, verificationSent ->
        authErrorMessage = null
        if (verificationSent) {
          Toast.makeText(
              context,
              "Conta criada! Enviamos um e-mail de confirmação para sua caixa de entrada.",
              Toast.LENGTH_LONG,
            )
            .show()
        }
      },
    )
    return
  }

  val uid = user.uid
  key(uid) {
    remember(uid) {
      localMediaStore.setActiveUser(uid)
      localProjectStore.setActiveUser(uid)
      true
    }

    AuthenticatedEditorHost(
      user = user,
      uid = uid,
      credentialManager = credentialManager,
      localMediaStore = localMediaStore,
      localProjectStore = localProjectStore,
      firestoreRepository = firestoreRepository,
      storageAndDriveRepo = storageAndDriveRepo,
      termsStore = termsStore,
      shouldPromptDriveOnEntry = (pendingDrivePromptForUid == uid),
      onDrivePromptConsumed = { pendingDrivePromptForUid = null },
      mainHandler = mainHandler,
      onExitApp = onExitApp,
    )
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun AuthenticatedEditorHost(
  user: FirebaseUser,
  uid: String,
  credentialManager: CredentialManager,
  localMediaStore: LocalMediaLibraryStore,
  localProjectStore: LocalProjectStore,
  firestoreRepository: FirestoreRepository,
  storageAndDriveRepo: StorageAndDriveRepository,
  termsStore: TermsAcceptanceStore,
  shouldPromptDriveOnEntry: Boolean,
  onDrivePromptConsumed: () -> Unit,
  mainHandler: Handler,
  onExitApp: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var filePathCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
  var customFullscreenView by remember { mutableStateOf<View?>(null) }
  var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var pendingLibraryPick by remember { mutableStateOf<PendingLibraryPickRequest?>(null) }
  var showMyAccountScreen by remember { mutableStateOf(false) }
  var accountActionBusy by remember { mutableStateOf(false) }
  var accountStatusMsg by remember { mutableStateOf<String?>(null) }
  var initialSyncCompleted by remember { mutableStateOf(false) }

  val acceptedPreAuth =
    remember(uid) {
      val ok = termsStore.consumePendingPreAuthAcceptance()
      if (ok) {
        termsStore.saveAcceptedForUser(uid, LegalDocuments.CURRENT_TERMS_VERSION)
      }
      ok
    }
  var justAcceptedTermsInSession by remember(uid) { mutableStateOf(acceptedPreAuth) }
  var localTermsVersion by remember(uid) { mutableStateOf(termsStore.getAcceptedVersionForUser(uid)) }
  var localTermsAcceptedAtMs by remember(uid) { mutableLongStateOf(termsStore.getAcceptedAtMsForUser(uid)) }
  var gateLegalDoc by remember { mutableStateOf<LegalDocType?>(null) }
  var termsSaveBusy by remember { mutableStateOf(false) }

  fun postJs(script: String) {
    mainHandler.post {
      webViewRef?.evaluateJavascript(script, null)
    }
  }

  val accountType = remember(user) { EmailAuthHelper.detectAccountType(user) }

  val cloudVm: CloudSyncViewModel =
    viewModel(
      key = uid,
      factory =
        viewModelFactory {
          initializer {
            CloudSyncViewModel(
              repository = firestoreRepository,
              storageAndDriveRepo = storageAndDriveRepo,
              mediaStore = localMediaStore,
              projectStore = localProjectStore,
              userId = uid,
              onCloudMerged = {
                postJs("window.onNativeCloudSynced && window.onNativeCloudSynced();")
              },
            )
          }
        },
    )

  val profileLoadState by cloudVm.profileLoadState.collectAsStateWithLifecycle()
  val userProfile by cloudVm.userProfileState.collectAsStateWithLifecycle()
  val mediaSyncState by cloudVm.mediaSyncState.collectAsStateWithLifecycle()
  val projectSyncState by cloudVm.projectSyncState.collectAsStateWithLifecycle()

  fun acceptCurrentTermsNow() {
    val now = System.currentTimeMillis()
    termsStore.saveAcceptedForUser(uid, LegalDocuments.CURRENT_TERMS_VERSION, now)
    localTermsVersion = LegalDocuments.CURRENT_TERMS_VERSION
    localTermsAcceptedAtMs = now
    justAcceptedTermsInSession = true
    termsSaveBusy = true
    scope.launch {
      cloudVm.acceptTermsVersion(LegalDocuments.CURRENT_TERMS_VERSION)
      termsSaveBusy = false
      accountStatusMsg = "Termos v${LegalDocuments.CURRENT_TERMS_VERSION} aceitos!"
    }
  }

  fun buildAuthStatusPayload(): JSONObject {
    val activeUser = Firebase.auth.currentUser
    val name =
      userProfile?.name?.takeIf { it.isNotBlank() }
        ?: activeUser?.displayName?.takeIf { it.isNotBlank() }
        ?: activeUser?.email?.substringBefore("@").orEmpty()
    val email = userProfile?.email?.takeIf { it.isNotBlank() } ?: activeUser?.email.orEmpty()
    val photoUrl =
      userProfile?.photoUrl?.takeIf { it.isNotBlank() } ?: activeUser?.photoUrl?.toString().orEmpty()
    val driveConnected = userProfile?.driveConnected ?: false
    return JSONObject().apply {
      put("signedIn", activeUser != null)
      put("uid", activeUser?.uid ?: "")
      put("email", email)
      put("displayName", name)
      put("photoUrl", photoUrl)
      put("accountType", userProfile?.accountType ?: accountType)
      put("driveConnected", driveConnected)
    }
  }

  fun notifyWebAuthChanged() {
    val payload = buildAuthStatusPayload()
    postJs("window.onNativeAuthChanged && window.onNativeAuthChanged($payload);")
  }

  val driveAuthLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
      val activity = context as? Activity
      val token =
        if (activity != null && res.resultCode == Activity.RESULT_OK) {
          storageAndDriveRepo.parseDriveAuthorizationResult(activity, res.data)
        } else {
          null
        }
      if (!token.isNullOrBlank()) {
        cloudVm.markDriveConnected(true)
        accountStatusMsg = "Google Drive conectado! Seus vídeos serão salvos na sua conta."
        Toast.makeText(context, "Google Drive conectado com sucesso!", Toast.LENGTH_SHORT).show()
      } else {
        accountStatusMsg =
          "Permissão do Google Drive não concedida. Você pode ativar depois em Minha Conta."
      }
    }

  fun launchGoogleDriveAuthorization() {
    val activity = context as? Activity ?: return
    storageAndDriveRepo.requestDrivePermission(
      activity = activity,
      onPendingIntent = { req -> driveAuthLauncher.launch(req) },
      onAuthorized = {
        cloudVm.markDriveConnected(true)
        accountStatusMsg = "Google Drive conectado ✓"
      },
      onError = { msg ->
        accountStatusMsg = msg
      },
    )
  }

  LaunchedEffect(uid) {
    val displayName =
      user.displayName?.takeIf { it.isNotBlank() }
        ?: user.email?.substringBefore("@").orEmpty()
    val email = user.email.orEmpty()
    val photoUrl = user.photoUrl?.toString()
    val silentDriveToken = storageAndDriveRepo.getSilentDriveAccessToken()
    cloudVm.ensureUserAccountInitialized(
      name = displayName,
      email = email,
      photoUrl = photoUrl,
      accountType = accountType,
      driveConnected = if (!silentDriveToken.isNullOrBlank()) true else null,
      acceptedTermsVersion =
        if (acceptedPreAuth) LegalDocuments.CURRENT_TERMS_VERSION else null,
    )
    if (shouldPromptDriveOnEntry) {
      onDrivePromptConsumed()
      if (accountType == "google" && silentDriveToken.isNullOrBlank()) {
        delay(450L)
        launchGoogleDriveAuthorization()
      }
    }
  }

  LaunchedEffect(profileLoadState) {
    val loaded = (profileLoadState as? ProfileLoadState.Loaded)?.profile
    if (loaded != null && loaded.termsVersion == LegalDocuments.CURRENT_TERMS_VERSION) {
      val serverMs = loaded.termsAcceptedAt?.toDate()?.time ?: System.currentTimeMillis()
      termsStore.saveAcceptedForUser(uid, LegalDocuments.CURRENT_TERMS_VERSION, serverMs)
      localTermsVersion = LegalDocuments.CURRENT_TERMS_VERSION
      localTermsAcceptedAtMs = serverMs
    }
  }

  LaunchedEffect(uid) {
    delay(4500L)
    initialSyncCompleted = true
  }

  LaunchedEffect(mediaSyncState, projectSyncState, userProfile) {
    if (mediaSyncState !is CloudSyncUiState.Syncing &&
        projectSyncState !is CloudSyncUiState.Syncing
    ) {
      initialSyncCompleted = true
      notifyWebAuthChanged()
      postJs("window.onNativeCloudSynced && window.onNativeCloudSynced();")
    }
  }

  val videoPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      val cb = filePathCallback
      filePathCallback = null
      if (uri != null) {
        cb?.onReceiveValue(arrayOf(uri))
      } else {
        cb?.onReceiveValue(null)
      }
    }

  val libraryMediaLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
      val req = pendingLibraryPick
      pendingLibraryPick = null
      if (uris.isEmpty()) {
        postJs("window.onNativeUploadProgress && window.onNativeUploadProgress(-1, '', false);")
        return@rememberLauncherForActivityResult
      }
      scope.launch(Dispatchers.IO) {
        try {
          val total = uris.size
          uris.forEachIndexed { idx, uri ->
            val baseOffset = (idx * 100) / total
            postJs(
              "window.onNativeUploadProgress && window.onNativeUploadProgress(${baseOffset.coerceAtLeast(3)}, ${JSONObject.quote("Salvando arquivo ${idx + 1} de $total na Biblioteca...")}, false);"
            )
            val record =
              localMediaStore.importFromUri(
                uri = uri,
                preferredMediaType = req?.preferredType,
                projectId = req?.projectId,
                projectName = req?.projectName,
                onProgress = { pct ->
                  val overall = ((idx * 100) + pct) / total
                  postJs(
                    "window.onNativeUploadProgress && window.onNativeUploadProgress($overall, ${JSONObject.quote("Salvando na Biblioteca ($overall%)...")}, false);"
                  )
                },
              )
            cloudVm.syncMediaRecord(record)
            val recJson = record.toJson(includeInline = false).toString()
            val reqProjJson = JSONObject.quote(req?.projectId ?: "")
            postJs(
              "window.onNativeMediaImported && window.onNativeMediaImported($recJson, $reqProjJson);"
            )
          }
          postJs(
            "window.onNativeUploadProgress && window.onNativeUploadProgress(100, ${JSONObject.quote("Salvo na Biblioteca ✓")}, true);"
          )
        } catch (e: Exception) {
          postJs("window.onNativeUploadProgress && window.onNativeUploadProgress(-1, '', false);")
          mainHandler.post {
            Toast.makeText(
                context,
                "Erro ao salvar na biblioteca: ${e.localizedMessage ?: "arquivo inválido"}",
                Toast.LENGTH_LONG,
              )
              .show()
          }
        }
      }
    }

  val androidBridge =
    remember(uid) {
      AndroidAppBridge(
        context = context,
        scope = scope,
        userId = uid,
        mediaStore = localMediaStore,
        projectStore = localProjectStore,
        cloudVm = cloudVm,
        buildAuthStatusJson = { buildAuthStatusPayload().toString() },
        onSavedMessage = { msg ->
          mainHandler.post { Toast.makeText(context, msg, Toast.LENGTH_LONG).show() }
        },
        onRequestLibraryPick = { preferredType, projectId, projectName ->
          mainHandler.post {
            pendingLibraryPick = PendingLibraryPickRequest(preferredType, projectId, projectName)
            val mimes =
              when (preferredType) {
                "video" -> arrayOf("video/*")
                "image" -> arrayOf("image/*")
                "audio", "music" -> arrayOf("audio/*")
                else -> arrayOf("video/*", "image/*", "audio/*")
              }
            libraryMediaLauncher.launch(mimes)
          }
        },
        onOpenMyAccount = {
          mainHandler.post {
            accountStatusMsg = null
            showMyAccountScreen = true
          }
        },
      )
    }

  val showTermsUpdatedGate =
    !justAcceptedTermsInSession &&
      profileLoadState is ProfileLoadState.Loaded &&
      LegalDocuments.needsTermsUpdate(
        (profileLoadState as ProfileLoadState.Loaded).profile,
        localTermsVersion,
      )

  BackHandler {
    val wv = webViewRef
    if (gateLegalDoc != null) {
      gateLegalDoc = null
      return@BackHandler
    }
    if (showTermsUpdatedGate) {
      return@BackHandler
    }
    if (showMyAccountScreen) {
      if (!accountActionBusy) showMyAccountScreen = false
      return@BackHandler
    }
    if (customFullscreenView != null) {
      customViewCallback?.onCustomViewHidden()
      customFullscreenView = null
      customViewCallback = null
      return@BackHandler
    }
    if (wv != null) {
      wv.evaluateJavascript("window.handleAndroidBack ? window.handleAndroidBack() : false") { result ->
        if (result != "true") {
          onExitApp()
        }
      }
    } else {
      onExitApp()
    }
  }

  DisposableEffect(uid) {
    onDispose {
      webViewRef?.destroy()
      webViewRef = null
    }
  }

  val acceptedVersionDisplay = userProfile?.termsVersion ?: localTermsVersion
  val acceptedAtMsDisplay =
    userProfile?.termsAcceptedAt?.toDate()?.time ?: localTermsAcceptedAtMs
  val acceptedAtFormattedDisplay =
    LegalDocuments.formatAcceptedDateTime(acceptedAtMsDisplay).takeIf { it.isNotBlank() }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(ObsidianBg)
        .windowInsetsPadding(WindowInsets.safeDrawing)
  ) {
    AndroidView(
      modifier = Modifier.fillMaxSize(),
      factory = { ctx ->
        WebView(ctx).apply {
          setBackgroundColor(AndroidColor.parseColor("#06040B"))
          layoutParams =
            ViewGroup.LayoutParams(
              ViewGroup.LayoutParams.MATCH_PARENT,
              ViewGroup.LayoutParams.MATCH_PARENT,
            )

          settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            useWideViewPort = true
            loadWithOverviewMode = true
          }

          addJavascriptInterface(androidBridge, "AndroidBridge")

          webViewClient =
            object : WebViewClient() {
              override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                notifyWebAuthChanged()
              }

              override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?,
              ): WebResourceResponse? {
                val path = request?.url?.path ?: ""
                if (path.startsWith("/media/")) {
                  val mediaId = path.removePrefix("/media/").substringBefore('/')
                  val range =
                    request?.requestHeaders?.get("Range")
                      ?: request?.requestHeaders?.get("range")
                  return localMediaStore.openMediaWebResponse(mediaId, range)
                }
                if (path.startsWith("/thumb/")) {
                  val mediaId = path.removePrefix("/thumb/").substringBefore('/')
                  return localMediaStore.openThumbWebResponse(mediaId)
                }
                if (path.endsWith("IMG-20261130-WA3236_8be4ee9e.jpg")) {
                  return try {
                    WebResourceResponse(
                      "image/jpeg",
                      null,
                      ctx.assets.open("editor_logo.jpg"),
                    )
                  } catch (_: Exception) {
                    null
                  }
                }
                return super.shouldInterceptRequest(view, request)
              }
            }

          webChromeClient =
            object : WebChromeClient() {
              override fun onShowFileChooser(
                webView: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?,
              ): Boolean {
                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback
                val acceptTypes =
                  fileChooserParams?.acceptTypes?.filter { it.isNotBlank() }?.toTypedArray()
                val mimeFilter =
                  if (acceptTypes != null && acceptTypes.isNotEmpty()) acceptTypes
                  else arrayOf("video/*")
                videoPickerLauncher.launch(mimeFilter)
                return true
              }

              override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (customFullscreenView != null) {
                  callback?.onCustomViewHidden()
                  return
                }
                customFullscreenView = view
                customViewCallback = callback
              }

              override fun onHideCustomView() {
                customFullscreenView = null
                customViewCallback = null
              }
            }

          val html = ctx.assets.open("index.html").bufferedReader().use { it.readText() }
          loadDataWithBaseURL(
            "https://editorproinhobahia.local/",
            html,
            "text/html",
            "UTF-8",
            null,
          )
          webViewRef = this
        }
      },
    )

    customFullscreenView?.let { fsView ->
      AndroidView(
        modifier = Modifier.fillMaxSize().background(ObsidianBg),
        factory = { ctx ->
          FrameLayout(ctx).apply {
            (fsView.parent as? ViewGroup)?.removeView(fsView)
            addView(
              fsView,
              FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
              ),
            )
          }
        },
      )
    }

    if (!initialSyncCompleted) {
      LibraryLoadingScreen(
        userName = userProfile?.name ?: user.displayName.orEmpty(),
        userEmail = userProfile?.email ?: user.email.orEmpty(),
      )
    }

    if (showTermsUpdatedGate && initialSyncCompleted) {
      if (gateLegalDoc != null) {
        LegalDocumentScreen(
          docType = gateLegalDoc!!,
          acceptedVersion = acceptedVersionDisplay,
          acceptedAtFormatted = acceptedAtFormattedDisplay,
          onBack = { gateLegalDoc = null },
          onAccept = {
            gateLegalDoc = null
            acceptCurrentTermsNow()
          },
        )
      } else {
        TermsUpdatedGateScreen(
          onOpenTerms = { gateLegalDoc = LegalDocType.TERMS },
          onOpenPrivacy = { gateLegalDoc = LegalDocType.PRIVACY },
          onAcceptAndContinue = { acceptCurrentTermsNow() },
          isBusy = termsSaveBusy,
        )
      }
    }

    if (showMyAccountScreen) {
      val displayName =
        userProfile?.name?.takeIf { it.isNotBlank() }
          ?: user.displayName?.takeIf { it.isNotBlank() }
          ?: user.email?.substringBefore("@").orEmpty()
      val displayEmail = userProfile?.email?.takeIf { it.isNotBlank() } ?: user.email.orEmpty()
      val displayPhoto =
        userProfile?.photoUrl?.takeIf { it.isNotBlank() } ?: user.photoUrl?.toString()
      val driveReady = userProfile?.driveConnected == true

      MyAccountScreen(
        name = displayName,
        email = displayEmail,
        photoUrl = displayPhoto,
        accountType = userProfile?.accountType ?: accountType,
        isEmailVerified = user.isEmailVerified,
        driveConnected = driveReady,
        mediaCount = localMediaStore.getAllRecords().count { !it.trashed },
        projectCount = localProjectStore.getAllProjects().count { !it.trashed },
        acceptedTermsVersion = acceptedVersionDisplay,
        acceptedTermsAtFormatted = acceptedAtFormattedDisplay,
        isBusy = accountActionBusy,
        statusMessage = accountStatusMsg,
        onBack = { showMyAccountScreen = false },
        onSyncNow = {
          cloudVm.syncAllNow()
          accountStatusMsg = "Sincronizando sua Biblioteca com a nuvem..."
        },
        onConnectDrive = {
          launchGoogleDriveAuthorization()
        },
        onResendVerification = {
          accountActionBusy = true
          scope.launch {
            val res = EmailAuthHelper.resendVerificationEmail()
            accountActionBusy = false
            accountStatusMsg =
              if (res.isSuccess) "E-mail de confirmação reenviado para $displayEmail."
              else res.exceptionOrNull()?.message ?: "Erro ao reenviar confirmação."
          }
        },
        onAcceptCurrentTerms = {
          acceptCurrentTermsNow()
        },
        onSignOut = {
          accountActionBusy = true
          signOutWithCleanup(
            credentialManager = credentialManager,
            scope = scope,
            onSignOutComplete = {
              mainHandler.post {
                accountActionBusy = false
                showMyAccountScreen = false
              }
            },
          )
        },
        onConfirmDeleteAccount = {
          accountActionBusy = true
          accountStatusMsg = "Excluindo conta, vídeos e projetos..."
          scope.launch {
            try {
              cloudVm.deleteAccountStorageAndFirestore()
              termsStore.clearUser(uid)
              val activeUser = Firebase.auth.currentUser
              activeUser?.delete()?.await()
              signOutWithCleanup(
                credentialManager = credentialManager,
                scope = scope,
                onSignOutComplete = {
                  mainHandler.post {
                    accountActionBusy = false
                    showMyAccountScreen = false
                    Toast.makeText(
                        context,
                        "Conta e vídeos da Biblioteca excluídos.",
                        Toast.LENGTH_LONG,
                      )
                      .show()
                  }
                },
              )
            } catch (e: FirebaseAuthRecentLoginRequiredException) {
              accountActionBusy = false
              accountStatusMsg =
                "Por segurança, saia e entre novamente para confirmar a exclusão definitiva da sua conta."
            } catch (e: Exception) {
              accountActionBusy = false
              accountStatusMsg =
                e.localizedMessage ?: "Não foi possível excluir a conta neste momento."
            }
          }
        },
      )
    }
  }
}

private class AndroidAppBridge(
  private val context: android.content.Context,
  private val scope: CoroutineScope,
  private val userId: String,
  private val mediaStore: LocalMediaLibraryStore,
  private val projectStore: LocalProjectStore,
  private val cloudVm: CloudSyncViewModel,
  private val buildAuthStatusJson: () -> String,
  private val onSavedMessage: (String) -> Unit,
  private val onRequestLibraryPick: (String?, String?, String?) -> Unit,
  private val onOpenMyAccount: () -> Unit,
) {
  private data class PendingExport(
    val fileName: String,
    val mimeType: String,
    val tempFile: File,
    val out: FileOutputStream,
    val saveToGallery: Boolean,
  )

  private val pending = ConcurrentHashMap<String, PendingExport>()
  @Volatile private var lastExportShareFile: File? = null
  @Volatile private var lastExportMimeType: String = "video/mp4"
  private val favPrefs by lazy {
    context.getSharedPreferences("editor_fav_filters_$userId", android.content.Context.MODE_PRIVATE)
  }

  @JavascriptInterface
  fun getLibraryItemsJson(): String {
    return mediaStore.getAllAsJsonArray().toString()
  }

  @JavascriptInterface
  fun pickLibraryMedia(preferredType: String?, projectId: String?, projectName: String?) {
    onRequestLibraryPick(
      preferredType?.takeIf { it.isNotBlank() },
      projectId?.takeIf { it.isNotBlank() },
      projectName?.takeIf { it.isNotBlank() },
    )
  }

  @JavascriptInterface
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
  ): String {
    val rec =
      mediaStore.saveBase64Media(
        requestedId = requestedId,
        name = name,
        mediaType = mediaType,
        mimeType = mimeType,
        durationSec = durationSec,
        width = width,
        height = height,
        fps = fps,
        base64Data = base64Data,
        thumbDataUrl = thumbDataUrl,
        projectId = projectId,
        projectName = projectName,
      )
    cloudVm.syncMediaRecord(rec)
    return rec.toJson(includeInline = false).toString()
  }

  @JavascriptInterface
  fun toggleMediaFavorite(mediaId: String): String {
    val rec = mediaStore.toggleFavorite(mediaId) ?: return ""
    cloudVm.syncMediaFlags(mediaId, favorite = rec.favorite, trashed = null)
    return rec.toJson(includeInline = false).toString()
  }

  @JavascriptInterface
  fun touchMediaUsed(mediaId: String) {
    mediaStore.touchUsed(mediaId)
  }

  @JavascriptInterface
  fun associateMediaProject(mediaId: String, projectId: String, projectName: String): String {
    val rec = mediaStore.associateProject(mediaId, projectId, projectName) ?: return ""
    cloudVm.syncMediaRecord(rec)
    return rec.toJson(includeInline = false).toString()
  }

  @JavascriptInterface
  fun duplicateMediaItem(
    mediaId: String,
    targetProjectId: String?,
    targetProjectName: String?,
  ): String {
    val rec = mediaStore.duplicateItem(mediaId, targetProjectId, targetProjectName) ?: return ""
    cloudVm.syncMediaRecord(rec)
    return rec.toJson(includeInline = false).toString()
  }

  @JavascriptInterface
  fun trashMediaItem(mediaId: String, trashed: Boolean): String {
    val rec = mediaStore.setTrashed(mediaId, trashed) ?: return ""
    cloudVm.syncMediaFlags(mediaId, favorite = null, trashed = trashed)
    return rec.toJson(includeInline = false).toString()
  }

  @JavascriptInterface
  fun deleteMediaPermanently(mediaId: String): Boolean {
    cloudVm.deleteMedia(mediaId)
    return mediaStore.deletePermanently(mediaId)
  }

  @JavascriptInterface
  fun getSavedProjectsJson(): String {
    return projectStore.getAllAsJsonArray().toString()
  }

  @JavascriptInterface
  fun saveProjectSnapshot(projectJson: String): String {
    val rec = projectStore.upsertFromSnapshot(projectJson) ?: return ""
    cloudVm.syncProjectRecord(rec)
    return rec.toJson().toString()
  }

  @JavascriptInterface
  fun trashProject(projectId: String, trashed: Boolean): String {
    val rec = projectStore.setTrashed(projectId, trashed) ?: return ""
    cloudVm.syncProjectRecord(rec)
    return rec.toJson().toString()
  }

  @JavascriptInterface
  fun deleteProjectPermanently(projectId: String): Boolean {
    val ok = projectStore.deletePermanently(projectId)
    if (ok) {
      cloudVm.deleteProject(projectId)
    }
    return ok
  }

  @JavascriptInterface
  fun getAuthStatusJson(): String {
    return buildAuthStatusJson()
  }

  @JavascriptInterface
  fun openMyAccount() {
    onOpenMyAccount()
  }

  @JavascriptInterface
  fun triggerGoogleSignIn() {
    onOpenMyAccount()
  }

  @JavascriptInterface
  fun syncAllToCloud() {
    cloudVm.syncAllNow()
  }

  @JavascriptInterface
  fun getFavoriteFiltersJson(): String {
    return favPrefs.getString("presets_json", "[]") ?: "[]"
  }

  @JavascriptInterface
  fun saveFavoriteFiltersJson(json: String) {
    favPrefs.edit().putString("presets_json", json.ifBlank { "[]" }).apply()
  }

  @JavascriptInterface
  fun copyToClipboard(text: String): Boolean {
    return VideoShareHelper.copyCaptionToClipboard(context, text)
  }

  @JavascriptInterface
  fun shareExportedVideo(target: String, caption: String, title: String): Boolean {
    val file = lastExportShareFile
    if (file == null || !file.exists()) {
      Handler(Looper.getMainLooper()).post {
        Toast.makeText(context, "Exporte o vídeo primeiro para compartilhar.", Toast.LENGTH_SHORT)
          .show()
      }
      return false
    }
    var ok = false
    val latch = java.util.concurrent.CountDownLatch(1)
    Handler(Looper.getMainLooper()).post {
      ok =
        VideoShareHelper.shareVideo(
          context = context,
          file = file,
          mimeType = lastExportMimeType,
          target = target,
          caption = caption,
          title = title,
        )
      latch.countDown()
    }
    try {
      latch.await(2, java.util.concurrent.TimeUnit.SECONDS)
    } catch (_: Exception) {}
    return ok
  }

  @JavascriptInterface
  fun startExport(fileName: String, mimeType: String): String {
    return startExportWithOptions(fileName, mimeType, true)
  }

  @JavascriptInterface
  fun startExportWithOptions(
    fileName: String,
    mimeType: String,
    saveToGallery: Boolean,
  ): String {
    val id = UUID.randomUUID().toString()
    val safeName =
      fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "EditorProInhoBahia.mp4" }
    val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
    exportsDir.listFiles()?.forEach { old ->
      if (old.isFile && System.currentTimeMillis() - old.lastModified() > 3600_000L) {
        old.delete()
      }
    }
    val tempFile = File(exportsDir, "share_${id}_$safeName")
    val out = FileOutputStream(tempFile)
    pending[id] =
      PendingExport(
        fileName = safeName,
        mimeType = mimeType.ifBlank { "video/mp4" },
        tempFile = tempFile,
        out = out,
        saveToGallery = saveToGallery,
      )
    return id
  }

  @JavascriptInterface
  fun appendExportChunk(exportId: String, base64Chunk: String) {
    val item = pending[exportId] ?: return
    if (base64Chunk.isEmpty()) return
    val bytes = Base64.decode(base64Chunk, Base64.DEFAULT)
    item.out.write(bytes)
  }

  @JavascriptInterface
  fun finishExport(exportId: String) {
    val item = pending.remove(exportId) ?: return
    scope.launch(Dispatchers.IO) {
      try {
        item.out.flush()
        item.out.close()

        // Keep ready for instant FileProvider social sharing
        lastExportShareFile = item.tempFile
        lastExportMimeType = item.mimeType

        if (!item.saveToGallery) {
          onSavedMessage("Vídeo pronto para compartilhar direto nas redes!")
          return@launch
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          val values =
            ContentValues().apply {
              put(MediaStore.Video.Media.DISPLAY_NAME, item.fileName)
              put(MediaStore.Video.Media.MIME_TYPE, item.mimeType)
              put(
                MediaStore.Video.Media.RELATIVE_PATH,
                "${Environment.DIRECTORY_MOVIES}/EditorProInhoBahia",
              )
              put(MediaStore.Video.Media.IS_PENDING, 1)
            }
          val resolver = context.contentResolver
          val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
          if (uri != null) {
            resolver.openOutputStream(uri)?.use { dst ->
              FileInputStream(item.tempFile).use { src -> src.copyTo(dst) }
            }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            onSavedMessage("Vídeo salvo na Galeria (Filmes/EditorProInhoBahia)!")
          } else {
            onSavedMessage("Pronto para compartilhar (erro ao salvar cópia na galeria)")
          }
        } else {
          val moviesDir =
            context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
          val outFile = File(moviesDir, item.fileName)
          FileInputStream(item.tempFile).use { src ->
            FileOutputStream(outFile).use { dst -> src.copyTo(dst) }
          }
          onSavedMessage("Vídeo salvo em: ${outFile.absolutePath}")
        }
      } catch (e: Exception) {
        onSavedMessage("Erro ao finalizar exportação: ${e.message}")
      }
    }
  }
}
