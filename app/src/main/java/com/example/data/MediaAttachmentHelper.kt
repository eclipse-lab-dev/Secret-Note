package com.example.data

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

enum class ImageQualityPreset(
    val id: String,
    val maxDimension: Int,
    val mimeType: String,
    val quality: Int,
    val extension: String,
    val label: String
) {
    COMPACT_1080(
        id = "compact",
        maxDimension = 1080,
        mimeType = "image/jpeg",
        quality = 78,
        extension = "jpg",
        label = "Compact 1080px JPEG"
    ),
    HIGH_1440(
        id = "high",
        maxDimension = 1440,
        mimeType = "image/jpeg",
        quality = 86,
        extension = "jpg",
        label = "High 1440px JPEG"
    )
}

/**
 * Stores already EXIF-stripped JPEG bytes (max 1440px) + a lightweight thumbnail ImageBitmap
 * so full-size bitmaps are recycled immediately (preventing OOM on API 26-36+ and never risking
 * recycled-bitmap crashes in Compose previews).
 */
data class AttachedMediaDraft(
    val id: String = UUID.randomUUID().toString(),
    val displayName: String,
    val cleanHighJpegBytes: ByteArray,
    val previewBitmap: ImageBitmap
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AttachedMediaDraft) return false
        return id == other.id &&
            displayName == other.displayName &&
            cleanHighJpegBytes.contentEquals(other.cleanHighJpegBytes)
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + displayName.hashCode()
        result = 31 * result + cleanHighJpegBytes.contentHashCode()
        return result
    }
}

data class DecodedMediaItem(
    val name: String,
    val mime: String,
    val rawBytes: ByteArray,
    val imageBitmap: ImageBitmap,
    val blurredBitmap: ImageBitmap
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DecodedMediaItem) return false
        return name == other.name &&
            mime == other.mime &&
            rawBytes.contentEquals(other.rawBytes)
    }

    override fun hashCode(): Int {
        var result = name.hashCode()
        result = 31 * result + mime.hashCode()
        result = 31 * result + rawBytes.contentHashCode()
        return result
    }
}

object MediaAttachmentHelper {

    private const val TAG = "GhostDropMedia"
    const val MAX_ATTACHMENTS = 4
    private const val MAX_INPUT_BYTES = 25 * 1024 * 1024
    private const val THUMBNAIL_MAX_DIM = 280
    private const val HIGH_MAX_DIM = 1440
    private const val HIGH_JPEG_QUALITY = 86

    /**
     * Safely decodes a picked image (JPG/PNG/WEBP/HEIC) on Dispatchers.IO, scales to max 1440px,
     * strips all EXIF/GPS metadata by re-encoding to clean JPEG, creates a lightweight thumbnail
     * for Compose preview, and immediately recycles full-resolution bitmaps.
     */
    suspend fun processPickedImage(context: Context, uri: Uri): AttachedMediaDraft? =
        withContext(Dispatchers.IO) {
            var fullBitmap: Bitmap? = null
            try {
                fullBitmap = decodeAndStripMetadata(context, uri, maxDim = HIGH_MAX_DIM)
                    ?: return@withContext null

                val highJpegBytes = compressToJpeg(fullBitmap, quality = HIGH_JPEG_QUALITY)
                    ?: return@withContext null

                val thumbBitmap = scaleBitmapIfNeeded(fullBitmap, THUMBNAIL_MAX_DIM)
                val safePreviewBitmap = if (thumbBitmap === fullBitmap) {
                    // Copy so fullBitmap can always be recycled cleanly
                    thumbBitmap.copy(Bitmap.Config.ARGB_8888, false) ?: thumbBitmap
                } else {
                    thumbBitmap
                }

                val name = "img_${System.currentTimeMillis() % 10000}.jpg"
                AttachedMediaDraft(
                    displayName = name,
                    cleanHighJpegBytes = highJpegBytes,
                    previewBitmap = safePreviewBitmap.asImageBitmap()
                )
            } catch (oom: OutOfMemoryError) {
                Log.e(TAG, "OOM while processing picked image", oom)
                null
            } catch (e: Exception) {
                Log.e(TAG, "Failed to process picked image", e)
                null
            } finally {
                if (fullBitmap != null && !fullBitmap.isRecycled) {
                    fullBitmap.recycle()
                }
            }
        }

    /**
     * Encodes drafts into EXIF-free JPEG [VaultMediaItem]s strictly on Dispatchers.IO.
     * Reuses the pre-stripped 1440px JPEG bytes directly for HIGH_1440, or downscales cleanly
     * to 1080px q=78 for COMPACT_1080 while recycling every temporary bitmap.
     */
    suspend fun encodeDraftsToMediaItems(
        drafts: List<AttachedMediaDraft>,
        preset: ImageQualityPreset
    ): List<VaultMediaItem> = withContext(Dispatchers.IO) {
        drafts.mapIndexedNotNull { index, draft ->
            try {
                val finalBytes = when (preset) {
                    ImageQualityPreset.HIGH_1440 -> draft.cleanHighJpegBytes
                    ImageQualityPreset.COMPACT_1080 -> downscaleJpegBytes(
                        sourceJpeg = draft.cleanHighJpegBytes,
                        maxDimension = preset.maxDimension,
                        quality = preset.quality
                    ) ?: draft.cleanHighJpegBytes
                }
                VaultMediaItem(
                    mime = preset.mimeType,
                    name = "img_${index + 1}.${preset.extension}",
                    dataBase64 = SecretNoteCodec.standardBase64Encode(finalBytes)
                )
            } catch (oom: OutOfMemoryError) {
                Log.e(TAG, "OOM while encoding media item $index", oom)
                null
            } catch (e: Exception) {
                Log.e(TAG, "Failed to encode media item $index", e)
                null
            }
        }
    }

    suspend fun decodeMediaItemsInMemory(items: List<VaultMediaItem>): List<DecodedMediaItem> =
        withContext(Dispatchers.IO) {
            items.mapNotNull { item ->
                try {
                    val raw = item.decodeBytes() ?: return@mapNotNull null
                    val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(raw, 0, raw.size, boundsOpts)
                    val sampleSize = computeInSampleSize(
                        width = boundsOpts.outWidth,
                        height = boundsOpts.outHeight,
                        maxDim = HIGH_MAX_DIM
                    )
                    val decodeOpts = BitmapFactory.Options().apply {
                        inSampleSize = sampleSize
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size, decodeOpts)
                        ?: return@mapNotNull null
                    val blurred = createPrivacyBlurBitmap(bmp)
                    val safeMime = item.mime.ifBlank { "image/jpeg" }
                    DecodedMediaItem(
                        name = item.name,
                        mime = safeMime,
                        rawBytes = raw,
                        imageBitmap = bmp.asImageBitmap(),
                        blurredBitmap = blurred.asImageBitmap()
                    )
                } catch (oom: OutOfMemoryError) {
                    Log.e(TAG, "OOM decoding received media ${item.name}", oom)
                    null
                } catch (e: Exception) {
                    Log.e(TAG, "Failed decoding received media ${item.name}", e)
                    null
                }
            }
        }

    /**
     * Generates a heavily blurred preview bitmap in memory so Privacy Shield works identically
     * on API 26-30 (where Compose Modifier.blur is a no-op) as well as API 31+.
     */
    private fun createPrivacyBlurBitmap(source: Bitmap): Bitmap {
        val tinyW = 14
        val tinyH = (source.height.toFloat() / source.width.coerceAtLeast(1) * tinyW)
            .toInt()
            .coerceIn(8, 22)
        val downscaled = Bitmap.createScaledBitmap(source, tinyW, tinyH, true)
        val upscaledW = (source.width / 4).coerceIn(64, 240)
        val upscaledH = (source.height / 4).coerceIn(64, 240)
        val blurred = Bitmap.createScaledBitmap(downscaled, upscaledW, upscaledH, true)
        if (downscaled !== source && !downscaled.isRecycled) {
            downscaled.recycle()
        }
        return blurred
    }

    suspend fun readBytesFromUri(context: Context, uri: Uri): ByteArray? =
        withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_INPUT_BYTES) {
                            throw IllegalStateException("File exceeds 25 MB limit")
                        }
                        out.write(buffer, 0, read)
                    }
                    out.toByteArray()
                }
            }.getOrNull()
        }

    suspend fun createGdropShareIntent(
        context: Context,
        encryptedBytes: ByteArray
    ): Result<Intent> = withContext(Dispatchers.IO) {
        runCatching {
            val exportDir = File(context.cacheDir, "gdrop").apply { mkdirs() }
            exportDir.listFiles()?.forEach { it.delete() }
            val file = File(exportDir, "GhostDrop_${System.currentTimeMillis()}.gdrop")
            file.writeBytes(encryptedBytes)

            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_STREAM, contentUri)
                putExtra(Intent.EXTRA_SUBJECT, "GhostDrop Encrypted Bundle")
                clipData = ClipData.newRawUri("GhostDrop Encrypted Bundle", contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Intent.createChooser(sendIntent, "Share Encrypted .gdrop File")
        }
    }

    /**
     * Explicit user-triggered Save to Gallery (Pictures/GhostDrop) via MediaStore on API 29+ (zero permissions).
     * Returns false on API 26-28 so caller can trigger SAF CreateDocument fallback without WRITE_EXTERNAL_STORAGE.
     */
    suspend fun saveToGalleryMediaStore(
        context: Context,
        media: DecodedMediaItem
    ): Boolean = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext false
        runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, media.name)
                put(MediaStore.Images.Media.MIME_TYPE, media.mime.ifBlank { "image/jpeg" })
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/GhostDrop"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val itemUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@runCatching false
            resolver.openOutputStream(itemUri)?.use { out ->
                out.write(media.rawBytes)
                out.flush()
            } ?: return@runCatching false

            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(itemUri, values, null, null)
            true
        }.getOrDefault(false)
    }

    private fun decodeAndStripMetadata(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return runCatching {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    if (w > maxDim || h > maxDim) {
                        val ratio = minOf(maxDim.toFloat() / w.coerceAtLeast(1), maxDim.toFloat() / h.coerceAtLeast(1))
                        decoder.setTargetSize(
                            (w * ratio).toInt().coerceAtLeast(1),
                            (h * ratio).toInt().coerceAtLeast(1)
                        )
                    }
                }
            }.getOrElse {
                Log.w(TAG, "ImageDecoder failed, falling back to 2-pass BitmapFactory", it)
                decodeViaTwoPassBitmapFactory(context, uri, maxDim)
            }
        }
        return decodeViaTwoPassBitmapFactory(context, uri, maxDim)
    }

    private fun decodeViaTwoPassBitmapFactory(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        // Pass 1: Read bounds only
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
            return null
        }

        // Pass 2: Re-open InputStream and decode with power-of-2 inSampleSize
        val sampleSize = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDim)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val rawBmp = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        var rotated: Bitmap? = null
        return try {
            rotated = rotateBitmap(rawBmp, orientation)
            if (rotated !== rawBmp && !rawBmp.isRecycled) {
                rawBmp.recycle()
            }
            val scaled = scaleBitmapIfNeeded(rotated, maxDim)
            if (scaled !== rotated && !rotated.isRecycled) {
                rotated.recycle()
            }
            scaled
        } catch (e: Exception) {
            if (rotated != null && rotated !== rawBmp && !rotated.isRecycled) rotated.recycle()
            if (!rawBmp.isRecycled) rawBmp.recycle()
            throw e
        }
    }

    private fun downscaleJpegBytes(sourceJpeg: ByteArray, maxDimension: Int, quality: Int): ByteArray? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(sourceJpeg, 0, sourceJpeg.size, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDimension)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        var decoded: Bitmap? = null
        var scaled: Bitmap? = null
        return try {
            decoded = BitmapFactory.decodeByteArray(sourceJpeg, 0, sourceJpeg.size, decodeOpts)
                ?: return null
            scaled = scaleBitmapIfNeeded(decoded, maxDimension)
            compressToJpeg(scaled, quality)
        } finally {
            if (scaled != null && scaled !== decoded && !scaled.isRecycled) {
                scaled.recycle()
            }
            if (decoded != null && !decoded.isRecycled) {
                decoded.recycle()
            }
        }
    }

    private fun compressToJpeg(bitmap: Bitmap, quality: Int): ByteArray? {
        val baos = ByteArrayOutputStream()
        val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        return if (ok) baos.toByteArray() else null
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sampleSize = 1
        if (width <= 0 || height <= 0) return sampleSize
        while (width / (sampleSize * 2) >= maxDim || height / (sampleSize * 2) >= maxDim) {
            sampleSize *= 2
        }
        return sampleSize
    }

    private fun scaleBitmapIfNeeded(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDimension && h <= maxDimension) return bitmap
        val ratio = minOf(maxDimension.toFloat() / w.coerceAtLeast(1), maxDimension.toFloat() / h.coerceAtLeast(1))
        val newW = (w * ratio).toInt().coerceAtLeast(1)
        val newH = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }

    private fun rotateBitmap(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
