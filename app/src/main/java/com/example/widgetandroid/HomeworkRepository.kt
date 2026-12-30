package com.example.widgetandroid

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

data class HomeworkFile(
    val name: String,
    val localPath: String = "",
    val remoteUrl: String = "",
    val mimeType: String = "*/*",
    val sizeBytes: Long = 0L
) {
    val isDownloaded: Boolean
        get() = localPath.isNotBlank() && File(localPath).exists()

    fun formattedSize(): String {
        if (sizeBytes <= 0L) return ""
        val kb = sizeBytes / 1024.0
        return if (kb >= 1024.0) {
            String.format(Locale.US, "%.1f МБ", kb / 1024.0)
        } else {
            String.format(Locale.US, "%.0f КБ", kb.coerceAtLeast(1.0))
        }
    }
}

data class HomeworkItem(
    val id: String,
    val subject: String,
    val task: String,
    val dueLabel: String,
    val photoPaths: List<String>,
    val isDone: Boolean,
    val createdAt: Long,
    val files: List<HomeworkFile> = emptyList(),
    val workUrl: String = ""
)

object HomeworkRepository {

    private const val PREFS_NAME = "homework_prefs"
    private const val KEY_LIST = "homework_list"
    private const val PHOTO_DIR = "homework_photos"
    private const val FILES_DIR = "homework_files"

    fun getAll(context: Context): List<HomeworkItem> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LIST, "[]") ?: "[]"
        val arr = JSONArray(raw)
        val result = mutableListOf<HomeworkItem>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)

            val photosArr = o.optJSONArray("photos") ?: JSONArray()
            val photos = mutableListOf<String>()
            for (j in 0 until photosArr.length()) {
                val p = photosArr.optString(j, "")
                if (p.isNotBlank() && File(p).exists()) photos.add(p)
            }

            val filesArr = o.optJSONArray("files") ?: JSONArray()
            val files = mutableListOf<HomeworkFile>()
            for (j in 0 until filesArr.length()) {
                val fo = filesArr.optJSONObject(j) ?: continue
                val local = fo.optString("localPath", "")
                val remote = fo.optString("remoteUrl", "")
                val hasLocal = local.isNotBlank() && File(local).exists()
                if (!hasLocal && remote.isBlank()) continue
                files.add(
                    HomeworkFile(
                        name = fo.optString("name", "Файл"),
                        localPath = if (hasLocal) local else "",
                        remoteUrl = remote,
                        mimeType = fo.optString("mimeType", "*/*").ifBlank { "*/*" },
                        sizeBytes = fo.optLong("sizeBytes", 0L)
                    )
                )
            }

            result.add(
                HomeworkItem(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    subject = o.optString("subject", "Предмет"),
                    task = o.optString("task", ""),
                    dueLabel = o.optString("due", ""),
                    photoPaths = photos,
                    isDone = o.optBoolean("done", false),
                    createdAt = o.optLong("created", System.currentTimeMillis()),
                    files = files,
                    workUrl = o.optString("workUrl", "")
                )
            )
        }
        return result.sortedWith(compareBy<HomeworkItem> { it.isDone }.thenByDescending { it.createdAt })
    }

    fun getActiveBySubject(context: Context): Map<String, List<HomeworkItem>> {
        return getAll(context)
            .filter { !it.isDone }
            .groupBy { it.subject.trim().lowercase() }
    }

    fun getAllBySubject(context: Context): Map<String, List<HomeworkItem>> =
        getAll(context).groupBy { it.subject.trim().lowercase() }

    private fun saveAll(context: Context, list: List<HomeworkItem>) {
        val arr = JSONArray()
        list.forEach { item ->
            val photosArr = JSONArray()
            item.photoPaths.forEach { photosArr.put(it) }

            val filesArr = JSONArray()
            item.files.forEach { f ->
                filesArr.put(JSONObject().apply {
                    put("name", f.name)
                    put("localPath", f.localPath)
                    put("remoteUrl", f.remoteUrl)
                    put("mimeType", f.mimeType)
                    put("sizeBytes", f.sizeBytes)
                })
            }

            arr.put(JSONObject().apply {
                put("id", item.id)
                put("subject", item.subject)
                put("task", item.task)
                put("due", item.dueLabel)
                put("photos", photosArr)
                put("files", filesArr)
                put("workUrl", item.workUrl)
                put("done", item.isDone)
                put("created", item.createdAt)
            })
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LIST, arr.toString())
            .apply()
    }

    fun upsert(context: Context, item: HomeworkItem) {
        val current = getAll(context).toMutableList()
        val idx = current.indexOfFirst { it.id == item.id }
        if (idx >= 0) {
            val prev = current[idx]
            val removedPhotos = prev.photoPaths.filterNot { it in item.photoPaths }
            removedPhotos.forEach { runCatching { File(it).delete() } }

            val newFilePaths = item.files.map { it.localPath }.filter { it.isNotBlank() }.toSet()
            prev.files.forEach { oldFile ->
                if (oldFile.localPath.isNotBlank() && oldFile.localPath !in newFilePaths) {
                    runCatching { File(oldFile.localPath).delete() }
                }
            }
            current[idx] = item
        } else {
            current.add(item)
        }
        saveAll(context, current)
    }

    fun toggleDone(context: Context, id: String) {
        val current = getAll(context).map {
            if (it.id == id) it.copy(isDone = !it.isDone) else it
        }
        saveAll(context, current)
    }

    fun delete(context: Context, id: String) {
        val current = getAll(context).toMutableList()
        val target = current.firstOrNull { it.id == id }
        target?.photoPaths?.forEach { runCatching { File(it).delete() } }
        target?.files?.forEach { if (it.localPath.isNotBlank()) runCatching { File(it.localPath).delete() } }
        current.removeAll { it.id == id }
        saveAll(context, current)
    }

    fun clearCompleted(context: Context) {
        val current = getAll(context)
        current.filter { it.isDone }.forEach { hw ->
            hw.photoPaths.forEach { runCatching { File(it).delete() } }
            hw.files.forEach { if (it.localPath.isNotBlank()) runCatching { File(it.localPath).delete() } }
        }
        saveAll(context, current.filterNot { it.isDone })
    }

    fun deletePhotoFile(path: String) {
        runCatching { File(path).delete() }
    }

    fun deleteAttachedFile(path: String) {
        if (path.isNotBlank()) runCatching { File(path).delete() }
    }

    fun importFileFromUri(context: Context, uri: Uri): HomeworkFile? {
        return runCatching {
            val resolver = context.contentResolver
            var displayName = "file_${System.currentTimeMillis()}"
            var reportedSize = 0L

            resolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) {
                        val n = cursor.getString(nameIdx)
                        if (!n.isNullOrBlank()) displayName = n
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        reportedSize = cursor.getLong(sizeIdx)
                    }
                }
            }

            val safeName = sanitizeFileName(displayName)
            val dir = File(context.filesDir, FILES_DIR).apply { mkdirs() }
            val outFile = File(dir, "hwf_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}_$safeName")

            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return null

            val actualSize = outFile.length().takeIf { it > 0L } ?: reportedSize
            val mime = resolver.getType(uri)?.takeIf { it.isNotBlank() } ?: guessMimeType(displayName)

            HomeworkFile(
                name = displayName,
                localPath = outFile.absolutePath,
                remoteUrl = "",
                mimeType = mime,
                sizeBytes = actualSize
            )
        }.getOrNull()
    }

    fun saveDownloadedFile(
        context: Context,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        remoteUrl: String
    ): HomeworkFile? {
        return runCatching {
            val cleanName = fileName.ifBlank { "dnevnik_file_${System.currentTimeMillis()}" }
            val safeName = sanitizeFileName(cleanName)
            val dir = File(context.filesDir, FILES_DIR).apply { mkdirs() }
            val outFile = File(dir, "dn_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}_$safeName")
            FileOutputStream(outFile).use { it.write(bytes) }
            val resolvedMime = mimeType.ifBlank { guessMimeType(cleanName) }
            HomeworkFile(
                name = cleanName,
                localPath = outFile.absolutePath,
                remoteUrl = remoteUrl,
                mimeType = resolvedMime,
                sizeBytes = outFile.length()
            )
        }.getOrNull()
    }

    fun openFileExternal(context: Context, file: HomeworkFile) {
        val f = File(file.localPath)
        if (!f.exists()) {
            Toast.makeText(context, "Файл не найден", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
        val mime = file.mimeType.takeIf { it.isNotBlank() && it != "*/*" } ?: guessMimeType(file.name)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Открыть файл"))
        }.onFailure {
            Toast.makeText(context, "Нет приложения для открытия этого файла", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareFileExternal(context: Context, file: HomeworkFile) {
        val f = File(file.localPath)
        if (!f.exists()) {
            Toast.makeText(context, "Файл не найден", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
        val mime = file.mimeType.takeIf { it.isNotBlank() && it != "*/*" } ?: guessMimeType(file.name)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Отправить: ${file.name}"))
        }.onFailure {
            Toast.makeText(context, "Не удалось отправить файл", Toast.LENGTH_SHORT).show()
        }
    }

    fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext.isBlank()) return "*/*"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: when (ext) {
            "pdf" -> "application/pdf"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "txt" -> "text/plain"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "zip" -> "application/zip"
            else -> "*/*"
        }
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").trim('_')
        return cleaned.takeLast(60).ifBlank { "file" }
    }

    fun createTempCameraFile(context: Context): File {
        val dir = File(context.cacheDir, "camera_cache").apply { mkdirs() }
        return File(dir, "cam_${System.currentTimeMillis()}.jpg")
    }

    fun importPhotoFromUri(context: Context, uri: Uri): String? {
        return runCatching {
            val orientation = context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }

            val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, 2048)
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val rawBitmap = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return null

            val rotated = rotateBitmap(rawBitmap, orientation)
            saveBitmapToAppStorage(context, rotated)
        }.getOrNull()
    }

    fun importPhotoFromFile(context: Context, file: File): String? {
        return runCatching {
            if (!file.exists()) return null
            val orientation = ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)

            val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, 2048)
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val rawBitmap = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null

            val rotated = rotateBitmap(rawBitmap, orientation)
            val savedPath = saveBitmapToAppStorage(context, rotated)
            runCatching { file.delete() }
            savedPath
        }.getOrNull()
    }

    fun loadThumbnail(path: String, maxSizePx: Int = 320): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxSizePx)
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(path, opts)
        }.getOrNull()
    }

    fun loadFullBitmap(path: String): Bitmap? {
        return runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
    }

    private fun saveBitmapToAppStorage(context: Context, bitmap: Bitmap): String {
        val dir = File(context.filesDir, PHOTO_DIR).apply { mkdirs() }
        val outFile = File(dir, "hw_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}.jpg")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos)
        }
        return outFile.absolutePath
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        val maxSide = maxOf(width, height)
        while (maxSide / inSampleSize > maxDim) {
            inSampleSize *= 2
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun rotateBitmap(bitmap: Bitmap, orientation: Int): Bitmap {
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return bitmap
        }
        val matrix = Matrix().apply { postRotate(degrees) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }
}