package dev.zeppmotonav

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.io.IOException
import java.io.Writer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** File log trong Download. Ghi xong từng dòng ngay để app có bị tắt giữa chừng vẫn còn log. */
class LogFile private constructor(val name: String, val uri: Uri, private val writer: Writer) {

    @Synchronized
    fun line(text: String) {
        writer.write(text + "\n")
        writer.flush()
    }

    @Synchronized
    fun close() = writer.close()

    companion object {
        fun create(context: Context, prefix: String, extension: String, mime: String): LogFile {
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
            val name = "$prefix-$stamp.$extension"
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("MediaStore insert failed")
            val stream = resolver.openOutputStream(uri) ?: throw IOException("cannot open $uri")
            return LogFile(name, uri, stream.writer())
        }
    }
}
