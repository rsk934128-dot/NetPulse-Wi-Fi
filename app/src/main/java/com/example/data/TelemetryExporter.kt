package com.example.data

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.domain.analyzer.ExportFormat
import com.example.domain.analyzer.TelemetryExportFormatter
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class TelemetryExporter(context: Context) {

  private val appContext = context.applicationContext

  suspend fun writeShareFile(
    format: ExportFormat,
    content: String,
    timestampMs: Long,
  ): Uri =
    withContext(Dispatchers.IO) {
      val exportsDir = File(appContext.cacheDir, "exports").apply { mkdirs() }
      pruneOldExports(exportsDir)
      val fileName = TelemetryExportFormatter.buildFileName(format, timestampMs)
      val targetFile = File(exportsDir, fileName)
      targetFile.writeText(content, Charsets.UTF_8)
      FileProvider.getUriForFile(
        appContext,
        "${appContext.packageName}.fileprovider",
        targetFile,
      )
    }

  suspend fun writeToUri(uri: Uri, content: String) =
    withContext(Dispatchers.IO) {
      val stream =
        appContext.contentResolver.openOutputStream(uri)
          ?: throw IOException("Unable to open destination file stream.")
      stream.use { out ->
        out.write(content.toByteArray(Charsets.UTF_8))
        out.flush()
      }
    }

  private fun pruneOldExports(dir: File) {
    val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
    if (files.size > 8) {
      files.drop(8).forEach { it.delete() }
    }
  }
}
