package com.example.derfuchsgevaltmarsch.export

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File

data class SavedExportFile(
    val uri: Uri,
    val fileName: String,
    val displayPath: String,
)

/**
 * Saves exported CSV, GPX, KML, and JSON backup files directly into the user-visible
 * `Downloads/DerFuchsGevaltmarsch/` folder using Android's MediaStore Downloads API
 * (no storage permissions required on Android 10+).
 */
object DownloadsFileSaver {

    const val SUBFOLDER_NAME = "DerFuchsGevaltmarsch"

    fun saveTextToDownloads(
        context: Context,
        fileName: String,
        mimeType: String,
        content: String,
    ): SavedExportFile {
        val appCtx = context.applicationContext
        val bytes = content.toByteArray(Charsets.UTF_8)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = appCtx.contentResolver
            val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/$SUBFOLDER_NAME"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create file in Downloads/$SUBFOLDER_NAME.")
            try {
                resolver.openOutputStream(uri)?.use { stream ->
                    stream.write(bytes)
                    stream.flush()
                } ?: error("Could not open Downloads output stream.")

                val readyValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(uri, readyValues, null, null)
                return SavedExportFile(
                    uri = uri,
                    fileName = fileName,
                    displayPath = "Downloads/$SUBFOLDER_NAME/$fileName",
                )
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
        } else {
            val baseDir = appCtx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: appCtx.filesDir
            val exportDir = File(baseDir, SUBFOLDER_NAME).apply { mkdirs() }
            val outFile = File(exportDir, fileName)
            outFile.writeBytes(bytes)
            val uri = FileProvider.getUriForFile(appCtx, "${appCtx.packageName}.fileprovider", outFile)
            return SavedExportFile(
                uri = uri,
                fileName = fileName,
                displayPath = outFile.absolutePath,
            )
        }
    }

    fun shareSavedFile(
        context: Context,
        saved: SavedExportFile,
        mimeType: String,
        chooserTitle: String = "Share ${saved.fileName}",
        subject: String = saved.fileName,
    ) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, saved.uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, chooserTitle))
    }
}
