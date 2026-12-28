package top.yogiczy.mytv.core.util.utils

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File

/**
 * 极简文件 ContentProvider：仅暴露 cacheDir 下的文件读取。
 */
class SimpleFileProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val name = uri.lastPathSegment ?: throw IllegalArgumentException("invalid uri")
        val cacheDir = requireNotNull(context).cacheDir
        val file = File(cacheDir, name)
        if (file.parentFile?.canonicalPath != cacheDir.canonicalPath) {
            throw SecurityException("invalid file path")
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String = "application/vnd.android.package-archive"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    companion object {
        fun getUriForFile(context: Context, file: File): Uri =
            Uri.parse("content://${context.packageName}.FileProvider/${Uri.encode(file.name)}")
    }
}
