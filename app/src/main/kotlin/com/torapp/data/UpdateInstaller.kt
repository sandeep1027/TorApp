package com.torapp.data

import com.torapp.R
import com.torapp.i18n.str
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request

sealed interface UpdateInstallState {
    data object Idle : UpdateInstallState
    data class Downloading(val progress: Int) : UpdateInstallState
    data class Ready(val file: File, val version: String) : UpdateInstallState
    data class Error(val message: String) : UpdateInstallState
}

/**
 * Downloads the signed release APK, verifies its SHA-256 and signing
 * certificate, then hands it to Android's package installer.
 */
class UpdateInstaller(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .dns(AppDns)
        .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(120, java.util.concurrent.TimeUnit.SECONDS)
        .build()
    private val _state = MutableStateFlow<UpdateInstallState>(UpdateInstallState.Idle)
    val state: StateFlow<UpdateInstallState> = _state.asStateFlow()
    private var job: Job? = null

    fun download(info: UpdateInfo) {
        val url = info.apkUrl
        if (url.isNullOrBlank()) {
            _state.value = UpdateInstallState.Error(str(R.string.no_apk_asset_is_attached_to))
            return
        }
        job?.cancel()
        _state.value = UpdateInstallState.Downloading(0)
        job = scope.launch {
            val updates = File(context.filesDir, "updates").apply { mkdirs() }
            val version = info.latestVersion.ifBlank { "latest" }
            val target = File(updates, "TorApp-$version.apk")
            val temp = File(updates, "${target.name}.part")
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "TorApp")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("HTTP ${response.code}")
                    }
                    val body = response.body
                        ?: throw IllegalStateException(str(R.string.empty_download_response))
                    val length = body.contentLength()
                    body.byteStream().use { input ->
                        temp.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var total = 0L
                            var lastProgress = -1
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                total += read
                                if (length > 0) {
                                    val progress = ((total * 100) / length).toInt()
                                        .coerceIn(0, 100)
                                    if (progress != lastProgress) {
                                        lastProgress = progress
                                        _state.value = UpdateInstallState.Downloading(progress)
                                    }
                                }
                            }
                        }
                    }
                }
                val expected = info.apkSha256
                if (!expected.isNullOrBlank() && !sha256(temp).equals(expected, true)) {
                    throw IllegalStateException(str(R.string.downloaded_apk_checksum_does_not_match))
                }
                if (!signatureMatches(temp)) {
                    throw IllegalStateException(str(R.string.apk_is_not_signed_with_torapp))
                }
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                _state.value = UpdateInstallState.Ready(target, version)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                temp.delete()
                _state.value = UpdateInstallState.Error(e.message ?: str(R.string.update_download_failed))
            }
        }
    }

    fun install(ready: UpdateInstallState.Ready) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            runCatching {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}"),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            _state.value = UpdateInstallState.Error(
                str(R.string.allow_installs_from_torapp_then_tap),
            )
            return
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            ready.file,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(intent) }
            .onFailure {
                _state.value = UpdateInstallState.Error(
                    it.message ?: str(R.string.could_not_open_the_package_installer),
                )
            }
    }

    fun reset() {
        job?.cancel()
        _state.value = UpdateInstallState.Idle
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun signatureMatches(apk: File): Boolean {
        val pm = context.packageManager
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val archive = pm.getPackageArchiveInfo(
                    apk.absolutePath,
                    PackageManager.GET_SIGNING_CERTIFICATES,
                ) ?: return false
                val installed = pm.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES,
                )
                val a = archive.signingInfo?.apkContentsSigners ?: return false
                val b = installed.signingInfo?.apkContentsSigners ?: return false
                a.contentEquals(b)
            } else {
                @Suppress("DEPRECATION")
                val archive = pm.getPackageArchiveInfo(
                    apk.absolutePath,
                    PackageManager.GET_SIGNATURES,
                ) ?: return false
                @Suppress("DEPRECATION")
                val installed = pm.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNATURES,
                )
                @Suppress("DEPRECATION")
                val a: Array<Signature> = archive.signatures ?: return false
                @Suppress("DEPRECATION")
                val b: Array<Signature> = installed.signatures ?: return false
                a.contentEquals(b)
            }
        } catch (_: Exception) {
            false
        }
    }
}
