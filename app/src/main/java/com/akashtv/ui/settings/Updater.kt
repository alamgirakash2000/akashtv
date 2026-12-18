package com.akashtv.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.akashtv.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/**
 * In-app update. UPDATE_URL points straight at the newest AkashTV.apk. The file is downloaded,
 * its version code is compared with this build, and the system installer opens when it is newer.
 */
object Updater {
    sealed interface Result {
        data class Newer(val file: File, val versionName: String) : Result
        data object UpToDate : Result
        data class Failed(val reason: String) : Result
    }

    val enabled: Boolean get() = BuildConfig.UPDATE_URL.isNotBlank()

    suspend fun check(context: Context, http: OkHttpClient, onProgress: (Float) -> Unit): Result = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val file = File(dir, "AkashTV.apk")
        try {
            http.newCall(Request.Builder().url(BuildConfig.UPDATE_URL).build()).execute().use { r ->
                if (!r.isSuccessful) return@withContext Result.Failed("The update link answered with ${r.code}")
                val body = r.body
                val total = body.contentLength()
                file.outputStream().use { out ->
                    body.byteStream().use { input ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (total > 0) onProgress(done.toFloat() / total)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            return@withContext Result.Failed("Could not download the update")
        }
        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageArchiveInfo(file.path, 0)
            ?: return@withContext Result.Failed("The downloaded file is not an app")
        val newCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        if (info.packageName != context.packageName) return@withContext Result.Failed("The downloaded file is a different app")
        if (newCode <= BuildConfig.VERSION_CODE) {
            file.delete()
            Result.UpToDate
        } else {
            Result.Newer(file, info.versionName ?: newCode.toString())
        }
    }

    /** Opens the system installer. The first time, Android asks to allow installs from AkashTV. */
    fun install(context: Context, file: File) {
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
