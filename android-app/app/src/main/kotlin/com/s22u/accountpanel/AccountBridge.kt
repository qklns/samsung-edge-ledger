package com.s22u.accountpanel

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.util.Base64
import android.webkit.JavascriptInterface
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

class AccountBridge(
    private val context: Context,
    private val onCloseRequested: (() -> Unit)? = null,
    private val onOverlayToggleRequested: (() -> Unit)? = null
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun saveTransactions(json: String) {
        AccountStore.saveTransactionsJson(context, json)
        SamsungEdgeProvider.refreshAll(context)
    }

    @JavascriptInterface
    fun loadTransactions(): String {
        return AccountStore.loadTransactionsJson(context)
    }

    @JavascriptInterface
    fun saveSettings(json: String) {
        AccountStore.saveSettingsJson(context, json)
        SamsungEdgeProvider.refreshAll(context)
    }

    @JavascriptInterface
    fun loadSettings(): String {
        return AccountStore.loadSettingsJson(context)
    }

    @JavascriptInterface
    fun updateSummary(income: String, expense: String, net: String) {
        AccountStore.saveSummary(context, income, expense, net)
        SamsungEdgeProvider.refreshAll(context)
    }

    @JavascriptInterface
    fun copyText(text: String) {
        mainHandler.post {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Account Panel", text))
        }
    }

    @JavascriptInterface
    fun exportFile(base64Data: String, fileName: String, mimeType: String) {
        try {
            val bytes = Base64.decode(base64Data, Base64.DEFAULT)
            val savedUri = saveToDownloads(bytes, fileName, mimeType)

            mainHandler.post {
                Toast.makeText(
                    context,
                    "Saved to Downloads/AccountPanel/$fileName",
                    Toast.LENGTH_LONG
                ).show()

                if (savedUri != null) {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = mimeType
                        putExtra(Intent.EXTRA_STREAM, savedUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = Intent.createChooser(shareIntent, "Open or Share $fileName").apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(chooser)
                }
            }
        } catch (e: Exception) {
            mainHandler.post {
                Toast.makeText(context, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun saveToDownloads(bytes: ByteArray, fileName: String, mimeType: String): Uri? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/AccountPanel")
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
            return uri
        }
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, fileName)
        file.writeBytes(bytes)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    @JavascriptInterface
    fun hasOverlayPermission(): Boolean {
        return Settings.canDrawOverlays(context)
    }

    @JavascriptInterface
    fun isEdgeHandleRunning(): Boolean {
        return EdgeOverlayService.isRunning
    }

    @JavascriptInterface
    fun toggleEdgeHandle() {
        mainHandler.post {
            if (onOverlayToggleRequested != null) {
                onOverlayToggleRequested.invoke()
                return@post
            }
            if (!Settings.canDrawOverlays(context)) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                context.startActivity(intent)
                Toast.makeText(context, "Enable 'Appear on top' for Account Panel", Toast.LENGTH_LONG).show()
                return@post
            }
            if (EdgeOverlayService.isRunning) {
                context.stopService(Intent(context, EdgeOverlayService::class.java))
            } else {
                context.startForegroundService(Intent(context, EdgeOverlayService::class.java))
            }
        }
    }

    @JavascriptInterface
    fun isOverlayMode(): Boolean = onCloseRequested != null

    @JavascriptInterface
    fun closePanel() {
        mainHandler.post { onCloseRequested?.invoke() }
    }

    @JavascriptInterface
    fun uploadToSheet(webhookUrl: String, entryJson: String, showFeedback: Boolean) {
        Thread {
            val res = SheetUploader.postJson(webhookUrl, entryJson)
            if (showFeedback || !res.ok) {
                mainHandler.post {
                    Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }
}
