package com.s22u.accountpanel

import android.util.Log
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object SheetUploader {
    private const val TAG = "AccountPanelSheet"

    data class UploadResult(val ok: Boolean, val message: String)

    fun isAppsScriptUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.startsWith("https://script.google.com/") ||
            trimmed.startsWith("https://script.googleusercontent.com/")
    }

    fun isPlainGoogleSheetUrl(url: String): Boolean {
        return url.contains("docs.google.com/spreadsheets", ignoreCase = true)
    }

    fun postJson(webhookUrl: String, jsonBody: String): UploadResult {
        val cleanUrl = webhookUrl.trim()
        if (cleanUrl.isEmpty()) {
            return UploadResult(false, "No Google Apps Script URL configured")
        }
        if (isPlainGoogleSheetUrl(cleanUrl)) {
            return UploadResult(false, "Paste the Apps Script Web App URL (script.google.com/.../exec), not the spreadsheet page link")
        }

        var conn: HttpURLConnection? = null
        return try {
            val url = URL(cleanUrl)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10000
                readTimeout = 12000
                doOutput = true
                instanceFollowRedirects = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(jsonBody)
                writer.flush()
            }

            val code = conn.responseCode
            Log.d(TAG, "POST $cleanUrl -> HTTP $code")
            if (code in 200..399) {
                UploadResult(true, "Synced to Sheet")
            } else {
                UploadResult(false, "HTTP $code from Sheet script")
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Sheet upload failed", t)
            UploadResult(false, t.message ?: "Network error")
        } finally {
            conn?.disconnect()
        }
    }
}
