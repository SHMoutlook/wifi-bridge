package com.wifibridge.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.wifibridge.app.data.FileEntry
import com.wifibridge.app.local.FileKind
import com.wifibridge.app.local.FileKinds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 缩略图缓存。
 * 列表滚动时会反复请求同一批图片，必须缓存，否则每次重组都解码会明显掉帧。
 */
object Thumbs {

    private const val ICON_SIZE = 96

    private val cache = object : LruCache<String, ImageBitmap>(64) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = 1
    }

    fun peek(key: String): ImageBitmap? = cache.get(key)

    fun imageKey(path: String): String = "img:$path:$ICON_SIZE"

    fun appIconKey(pkg: String): String = "app:$pkg:$ICON_SIZE"

    fun apkKey(path: String): String = "apk:$path:$ICON_SIZE"

    /** 直接从 APK 文件里读应用图标（无需安装） */
    suspend fun loadApkIcon(context: Context, path: String): ImageBitmap? = withContext(Dispatchers.IO) {
        val key = apkKey(path)
        cache.get(key)?.let { return@withContext it }
        try {
            val pm = context.packageManager
            val info = pm.getPackageArchiveInfo(path, 0) ?: return@withContext null
            val app = info.applicationInfo ?: return@withContext null
            app.sourceDir = path
            app.publicSourceDir = path
            val bmp = app.loadIcon(pm).toBitmap(ICON_SIZE, ICON_SIZE, Bitmap.Config.ARGB_8888)
            val image = bmp.asImageBitmap()
            cache.put(key, image)
            image
        } catch (e: Exception) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }
    }

    suspend fun loadImage(path: String): ImageBitmap? = withContext(Dispatchers.IO) {
        val key = imageKey(path)
        cache.get(key)?.let { return@withContext it }
        val file = File(path)
        if (!file.exists()) return@withContext null
        val bmp = decodeSampled(file, ICON_SIZE) ?: return@withContext null
        val image = bmp.asImageBitmap()
        cache.put(key, image)
        image
    }

    suspend fun loadAppIcon(context: Context, pkg: String): ImageBitmap? = withContext(Dispatchers.IO) {
        val key = appIconKey(pkg)
        cache.get(key)?.let { return@withContext it }
        try {
            val drawable = context.packageManager.getApplicationIcon(pkg)
            val bmp = drawable.toBitmap(ICON_SIZE, ICON_SIZE, Bitmap.Config.ARGB_8888)
            val image = bmp.asImageBitmap()
            cache.put(key, image)
            image
        } catch (e: Exception) {
            null
        }
    }

    private fun decodeSampled(file: File, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxSide || bounds.outHeight / sample > maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return try {
            BitmapFactory.decodeFile(file.absolutePath, opts)
        } catch (e: OutOfMemoryError) {
            null
        }
    }
}

/** 列表左侧图标：本地图片显示缩略图，其余显示类型图标 */
@Composable
fun EntryIcon(entry: FileEntry, isLocal: Boolean, size: Dp = 16.dp) {
    val context = LocalContext.current
    val kind = FileKinds.of(entry.name)
    val wantThumb = isLocal && !entry.isDir && (kind == FileKind.IMAGE || kind == FileKind.APK)
    val key = if (kind == FileKind.APK) Thumbs.apkKey(entry.path) else Thumbs.imageKey(entry.path)

    var bitmap by remember(key, wantThumb) {
        mutableStateOf(if (wantThumb) Thumbs.peek(key) else null)
    }
    LaunchedEffect(key, wantThumb) {
        if (wantThumb && bitmap == null) {
            bitmap = if (kind == FileKind.APK) {
                Thumbs.loadApkIcon(context, entry.path)
            } else {
                Thumbs.loadImage(entry.path)
            }
        }
    }

    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(2.dp)),
        )
    } else {
        Icon(
            imageVector = if (entry.isDir) Icons.Filled.Folder else Icons.Filled.InsertDriveFile,
            contentDescription = null,
            modifier = Modifier.size(size),
            tint = if (entry.isDir) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 应用图标 */
@Composable
fun AppIcon(pkg: String, size: Dp = 30.dp) {
    val context = LocalContext.current
    val key = Thumbs.appIconKey(pkg)
    var bitmap by remember(key) { mutableStateOf(Thumbs.peek(key)) }
    LaunchedEffect(key) {
        if (bitmap == null) bitmap = Thumbs.loadAppIcon(context, pkg)
    }

    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(4.dp)),
        )
    } else {
        Icon(
            imageVector = Icons.Filled.InsertDriveFile,
            contentDescription = null,
            modifier = Modifier.size(size),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}