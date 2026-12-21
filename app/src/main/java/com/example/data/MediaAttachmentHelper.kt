package com.example.data

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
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
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

enum class ImageQualityPreset(
    val id: String,
    val maxDimension: Int,
    val mimeType: String,
    val quality: Int,
    val extension: String,
    val label: String,
    val shortLabel: String,
    val resolutionBadge: String
) {
    COMPACT_1080(
        id = "compact",
        maxDimension = 1080,
        mimeType = "image/jpeg",
        quality = 82,
        extension = "jpg",
        label = "Compact 1080px",
        shortLabel = "Compact",
        resolutionBadge = "1080px"
    ),
    HIGH_1440(
        id = "high",
        maxDimension = 1440,
        mimeType = "image/jpeg",
        quality = 92,
        extension = "jpg",
        label = "High 1440px",
        shortLabel = "High",
        resolutionBadge = "1440px"
    ),
    HD_2560(
        id = "hd",
        maxDimension = 2560,
        mimeType = "image/jpeg",
        quality = 95,
        extension = "jpg",
        label = "HD / 4K 2560px",
        shortLabel = "HD / 4K",
        resolutionBadge = "2560px"
    )
}

/**
 * Lightweight preview metadata shown on each thumbnail card before sending
 * (e.g., "1440×1440 • ~650 KB").
 */
data class EncodedDraftMeta(
    val width: Int,
    val height: Int,
    val mimeType: String,
    val extension: String,
    val rawByteSize: Int,
    val estimatedEncryptedBytes: Long
) {
    val summaryLabel: String
        get() {
            val sizeText = MediaAttachmentHelper.formatByteSize(estimatedEncryptedBytes)
            val formatTag = if (mimeType.equals("image/webp", ignoreCase = true)) " WebP" else ""
            return "${width}×${height}$formatTag • ~$sizeText"
        }
}

/**
 * Stores EXIF-stripped master bytes (up to 2560px; lossless WebP for PNG/WebP sources, JPEG q=95
 * otherwise) plus the source Uri for optional zero-compression offline .gdrop export and a
 * lightweight 280px thumbnail ImageBitmap for Compose previews.
 */
data class AttachedMediaDraft(
    val id: String = UUID.randomUUID().toString(),
    val sourceUri: Uri,
    val displayName: String,
    val sourceWidth: Int,
    val sourceHeight: Int,
    val sourceMime: String,
    val preferLosslessWebp: Boolean,
    val masterCleanBytes: ByteArray,
    val masterWidth: Int,
    val masterHeight: Int,
    val masterMime: String,
    val masterExtension: String,
    val previewBitmap: ImageBitmap
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AttachedMediaDraft) return false
        return id == other.id &&
            sourceUri == other.sourceUri &&
            displayName == other.displayName &&
            sourceWidth == other.sourceWidth &&
            sourceHeight == other.sourceHeight &&
            sourceMime == other.sourceMime &&
            preferLosslessWebp == other.preferLosslessWebp &&
            masterWidth == other.masterWidth &&
            masterHeight == other.masterHeight &&
            masterMime == other.masterMime &&
            masterExtension == other.masterExtension &&
            masterCleanBytes.contentEquals(other.masterCleanBytes)
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + sourceUri.hashCode()
        result = 31 * result + displayName.hashCode()
        result = 31 * result + sourceWidth
        result = 31 * result + sourceHeight
        result = 31 * result + sourceMime.hashCode()
        result = 31 * result + preferLosslessWebp.hashCode()
        result = 31 * result + masterWidth
        result = 31 * result + masterHeight
        result = 31 * result + masterMime.hashCode()
        result = 31 * result + masterExtension.hashCode()
        result = 31 * result + masterCleanBytes.contentHashCode()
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

private data class DecodedBitmapResult(
    val bitmap: Bitmap,
    val sourceWidth: Int,
    val sourceHeight: Int,
    val sourceMime: String
)

private data class EncodedDraftPayload(
    val bytes: ByteArray,
    val meta: EncodedDraftMeta
)

object MediaAttachmentHelper {

    private const val TAG = "GhostDropMedia"
    const val MAX_ATTACHMENTS = 4
    const val RELAY_WARNING_THRESHOLD_BYTES = 4_500_000L
    private const val MAX_INPUT_BYTES = 50 * 1024 * 1024
    private const val THUMBNAIL_MAX_DIM = 280
    private const val MASTER_MAX_DIM = 2560
    private const val MASTER_JPEG_QUALITY = 95

    /**
     * Exact aspect-ratio target dimensions that never upscale images smaller than [maxDim].
     */
    internal fun computeTargetSize(srcW: Int, srcH: Int, maxDim: Int): Pair<Int, Int> {
        if (srcW <= 0 || srcH <= 0 || maxDim <= 0) return 0 to 0
        val maxEdge = maxOf(srcW, srcH)
        if (maxEdge <= maxDim) return srcW to srcH
        val scale = maxDim.toDouble() / maxEdge.toDouble()
        val targetW = (srcW * scale).roundToInt().coerceAtLeast(1)
        val targetH = (srcH * scale).roundToInt().coerceAtLeast(1)
        return targetW to targetH
    }

    /**
     * Power-of-2 subsampling factor for API 24-27 BitmapFactory that guarantees the decoded
     * dimensions remain >= [targetMax] before the final exact createScaledBitmap pass.
     */
    internal fun computeInSampleSize(width: Int, height: Int, targetMax: Int): Int {
        var inSampleSize = 1
        if (width <= 0 || height <= 0 || targetMax <= 0) return inSampleSize
        val halfW = width / 2
        val halfH = height / 2
        while ((halfW / inSampleSize) >= targetMax && (halfH / inSampleSize) >= targetMax) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    internal fun estimateEncryptedImageBytes(rawByteSize: Int): Long {
        if (rawByteSize <= 0) return 0L
        // Base64 expands 3 bytes -> 4 chars inside the JSON bundle before AES-256-GCM encryption
        return ((rawByteSize.toLong() * 4L + 2L) / 3L) + 64L
    }

    fun estimateEncryptedBundleBytes(
        metas: Collection<EncodedDraftMeta>,
        textLength: Int
    ): Long {
        val mediaTotal = metas.sumOf { it.estimatedEncryptedBytes }
        return mediaTotal + (textLength.toLong() * 2L) + 256L
    }

    fun formatByteSize(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> "${(safe / 1024.0).roundToInt()} KB"
            else -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
        }
    }

    /**
     * Safely decodes a picked image (JPG/PNG/WEBP/HEIC) on Dispatchers.IO at up to 2560px exact
     * aspect-ratio dimensions (never upscaling, never overshooting below target), strips all
     * EXIF/GPS metadata by re-encoding to lossless WebP (for PNG/WebP sources) or JPEG q=95,
     * builds a lightweight 280px preview bitmap, and immediately recycles full-resolution bitmaps.
     */
    suspend fun processPickedImage(context: Context, uri: Uri): AttachedMediaDraft? =
        withContext(Dispatchers.IO) {
            var fullBitmap: Bitmap? = null
            try {
                val detectedMime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
                val decodedResult = decodeAndStripMetadata(
                    context = context,
                    uri = uri,
                    maxDim = MASTER_MAX_DIM,
                    fallbackMime = detectedMime
                ) ?: return@withContext null

                fullBitmap = decodedResult.bitmap
                val effectiveMime = decodedResult.sourceMime.ifBlank { detectedMime }
                val preferLosslessWebp = isPngOrWebpMime(effectiveMime)

                val masterBytes: ByteArray
                val masterMime: String
                val masterExt: String
                if (preferLosslessWebp) {
                    val webpBytes = compressToWebpLossless(fullBitmap)
                    if (webpBytes != null && webpBytes.isNotEmpty()) {
                        masterBytes = webpBytes
                        masterMime = "image/webp"
                        masterExt = "webp"
                    } else {
                        masterBytes = compressToJpeg(fullBitmap, MASTER_JPEG_QUALITY)
                            ?: return@withContext null
                        masterMime = "image/jpeg"
                        masterExt = "jpg"
                    }
                } else {
                    masterBytes = compressToJpeg(fullBitmap, MASTER_JPEG_QUALITY)
                        ?: return@withContext null
                    masterMime = "image/jpeg"
                    masterExt = "jpg"
                }

                val masterW = fullBitmap.width
                val masterH = fullBitmap.height

                val thumbBitmap = scaleBitmapIfNeeded(fullBitmap, THUMBNAIL_MAX_DIM)
                val safePreviewBitmap = if (thumbBitmap === fullBitmap) {
                    thumbBitmap.copy(Bitmap.Config.ARGB_8888, false) ?: thumbBitmap
                } else {
                    thumbBitmap
                }

                val name = "img_${System.currentTimeMillis() % 10000}.$masterExt"
                AttachedMediaDraft(
                    sourceUri = uri,
                    displayName = name,
                    sourceWidth = decodedResult.sourceWidth,
                    sourceHeight = decodedResult.sourceHeight,
                    sourceMime = effectiveMime.ifBlank { masterMime },
                    preferLosslessWebp = preferLosslessWebp,
                    masterCleanBytes = masterBytes,
                    masterWidth = masterW,
                    masterHeight = masterH,
                    masterMime = masterMime,
                    masterExtension = masterExt,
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
     * Computes exact output dimensions and estimated encrypted byte sizes for all [drafts]
     * under the chosen [preset] so thumbnail cards can display e.g. "1440×1440 • ~650 KB".
     */
    suspend fun computeDraftMetas(
        drafts: List<AttachedMediaDraft>,
        preset: ImageQualityPreset
    ): Map<String, EncodedDraftMeta> = withContext(Dispatchers.IO) {
        val result = LinkedHashMap<String, EncodedDraftMeta>(drafts.size)
        for (draft in drafts) {
            val payload = encodeDraftPayload(draft, preset)
            if (payload != null) {
                result[draft.id] = payload.meta
            }
        }
        result
    }

    /**
     * Encodes drafts into EXIF-free [VaultMediaItem]s strictly on Dispatchers.IO.
     * - HD_2560: reuses master 2560px lossless WebP (PNG/WebP sources) or JPEG q=95 directly.
     * - HIGH_1440: exact scale to max 1440px, JPEG q=92.
     * - COMPACT_1080: exact scale to max 1080px, JPEG q=82.
     */
    suspend fun encodeDraftsToMediaItems(
        drafts: List<AttachedMediaDraft>,
        preset: ImageQualityPreset
    ): List<VaultMediaItem> = withContext(Dispatchers.IO) {
        drafts.mapIndexedNotNull { index, draft ->
            try {
                val payload = encodeDraftPayload(draft, preset) ?: return@mapIndexedNotNull null
                VaultMediaItem(
                    mime = payload.meta.mimeType,
                    name = "img_${index + 1}.${payload.meta.extension}",
                    dataBase64 = SecretNoteCodec.standardBase64Encode(payload.bytes)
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

    /**
     * Reads original, uncompressed picked image bytes for offline .gdrop export with zero relay
     * size limits (falls back to the EXIF-stripped master bytes if the picker URI is unavailable).
     */
    suspend fun encodeDraftsOriginalToMediaItems(
        context: Context,
        drafts: List<AttachedMediaDraft>
    ): List<VaultMediaItem> = withContext(Dispatchers.IO) {
        drafts.mapIndexedNotNull { index, draft ->
            try {
                val rawOriginal = readBytesFromUri(context, draft.sourceUri)
                if (rawOriginal != null && rawOriginal.isNotEmpty()) {
                    val mime = draft.sourceMime.ifBlank { draft.masterMime }
                    val ext = extensionForMime(mime, draft.masterExtension)
                    VaultMediaItem(
                        mime = mime,
                        name = "orig_${index + 1}.$ext",
                        dataBase64 = SecretNoteCodec.standardBase64Encode(rawOriginal)
                    )
                } else {
                    VaultMediaItem(
                        mime = draft.masterMime,
                        name = "img_${index + 1}.${draft.masterExtension}",
                        dataBase64 = SecretNoteCodec.standardBase64Encode(draft.masterCleanBytes)
                    )
                }
            } catch (oom: OutOfMemoryError) {
                Log.e(TAG, "OOM reading original media item $index", oom)
                null
            } catch (e: Exception) {
                Log.e(TAG, "Failed reading original media item $index", e)
                null
            }
        }
    }

    private fun encodeDraftPayload(
        draft: AttachedMediaDraft,
        preset: ImageQualityPreset
    ): EncodedDraftPayload? {
        return try {
            if (preset == ImageQualityPreset.HD_2560) {
                val meta = EncodedDraftMeta(
                    width = draft.masterWidth,
                    height = draft.masterHeight,
                    mimeType = draft.masterMime,
                    extension = draft.masterExtension,
                    rawByteSize = draft.masterCleanBytes.size,
                    estimatedEncryptedBytes = estimateEncryptedImageBytes(draft.masterCleanBytes.size)
                )
                return EncodedDraftPayload(draft.masterCleanBytes, meta)
            }

            val rescaled = reencodeToJpegExact(
                sourceBytes = draft.masterCleanBytes,
                maxDimension = preset.maxDimension,
                quality = preset.quality
            )
            if (rescaled != null) {
                val (bytes, w, h) = rescaled
                val meta = EncodedDraftMeta(
                    width = w,
                    height = h,
                    mimeType = preset.mimeType,
                    extension = preset.extension,
                    rawByteSize = bytes.size,
                    estimatedEncryptedBytes = estimateEncryptedImageBytes(bytes.size)
                )
                EncodedDraftPayload(bytes, meta)
            } else {
                val meta = EncodedDraftMeta(
                    width = draft.masterWidth,
                    height = draft.masterHeight,
                    mimeType = draft.masterMime,
                    extension = draft.masterExtension,
                    rawByteSize = draft.masterCleanBytes.size,
                    estimatedEncryptedBytes = estimateEncryptedImageBytes(draft.masterCleanBytes.size)
                )
                EncodedDraftPayload(draft.masterCleanBytes, meta)
            }
        } catch (oom: OutOfMemoryError) {
            Log.e(TAG, "OOM encoding draft ${draft.displayName} for ${preset.id}", oom)
            null
        } catch (e: Exception) {
            Log.e(TAG, "Failed encoding draft ${draft.displayName} for ${preset.id}", e)
            null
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
                        targetMax = MASTER_MAX_DIM
                    )
                    val decodeOpts = BitmapFactory.Options().apply {
                        inSampleSize = sampleSize
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    val decoded = BitmapFactory.decodeByteArray(raw, 0, raw.size, decodeOpts)
                        ?: return@mapNotNull null
                    val bmp = scaleBitmapIfNeeded(decoded, MASTER_MAX_DIM)
                    if (bmp !== decoded && !decoded.isRecycled) {
                        decoded.recycle()
                    }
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
                            throw IllegalStateException("File exceeds 50 MB limit")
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

    private fun decodeAndStripMetadata(
        context: Context,
        uri: Uri,
        maxDim: Int,
        fallbackMime: String
    ): DecodedBitmapResult? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return runCatching {
                var capturedSrcW = 0
                var capturedSrcH = 0
                var capturedMime = fallbackMime
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    capturedSrcW = info.size.width
                    capturedSrcH = info.size.height
                    if (!info.mimeType.isNullOrBlank()) {
                        capturedMime = info.mimeType
                    }
                    val (targetW, targetH) = computeTargetSize(capturedSrcW, capturedSrcH, maxDim)
                    if (targetW > 0 && targetH > 0 && (targetW < capturedSrcW || targetH < capturedSrcH)) {
                        // Exact target dimensions — never use setTargetSampleSize()
                        decoder.setTargetSize(targetW, targetH)
                    }
                }
                val exact = scaleBitmapIfNeeded(decoded, maxDim)
                if (exact !== decoded && !decoded.isRecycled) {
                    decoded.recycle()
                }
                DecodedBitmapResult(
                    bitmap = exact,
                    sourceWidth = if (capturedSrcW > 0) capturedSrcW else exact.width,
                    sourceHeight = if (capturedSrcH > 0) capturedSrcH else exact.height,
                    sourceMime = capturedMime
                )
            }.getOrElse {
                Log.w(TAG, "ImageDecoder failed, falling back to 2-pass BitmapFactory", it)
                decodeViaTwoPassBitmapFactory(context, uri, maxDim, fallbackMime)
            }
        }
        return decodeViaTwoPassBitmapFactory(context, uri, maxDim, fallbackMime)
    }

    private fun decodeViaTwoPassBitmapFactory(
        context: Context,
        uri: Uri,
        maxDim: Int,
        fallbackMime: String
    ): DecodedBitmapResult? {
        // Pass 1: Read bounds and MIME type only
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
            return null
        }

        // Pass 2: Re-open InputStream and decode with inSampleSize keeping dimensions >= maxDim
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

        val isSwapped = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270
        val srcW = if (isSwapped) boundsOpts.outHeight else boundsOpts.outWidth
        val srcH = if (isSwapped) boundsOpts.outWidth else boundsOpts.outHeight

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
            DecodedBitmapResult(
                bitmap = scaled,
                sourceWidth = srcW,
                sourceHeight = srcH,
                sourceMime = boundsOpts.outMimeType?.takeIf { it.isNotBlank() } ?: fallbackMime
            )
        } catch (e: Exception) {
            if (rotated != null && rotated !== rawBmp && !rotated.isRecycled) rotated.recycle()
            if (!rawBmp.isRecycled) rawBmp.recycle()
            throw e
        }
    }

    private fun reencodeToJpegExact(
        sourceBytes: ByteArray,
        maxDimension: Int,
        quality: Int
    ): Triple<ByteArray, Int, Int>? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(sourceBytes, 0, sourceBytes.size, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        val sampleSize = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDimension)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        var decoded: Bitmap? = null
        var scaled: Bitmap? = null
        return try {
            decoded = BitmapFactory.decodeByteArray(sourceBytes, 0, sourceBytes.size, decodeOpts)
                ?: return null
            scaled = scaleBitmapIfNeeded(decoded, maxDimension)
            val jpegBytes = compressToJpeg(scaled, quality) ?: return null
            Triple(jpegBytes, scaled.width, scaled.height)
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
        val targetBitmap = if (bitmap.hasAlpha()) {
            val flattened = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(flattened)
            canvas.drawColor(Color.WHITE)
            canvas.drawBitmap(bitmap, 0f, 0f, null)
            flattened
        } else {
            bitmap
        }
        return try {
            val baos = ByteArrayOutputStream()
            val ok = targetBitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            if (ok) baos.toByteArray() else null
        } finally {
            if (targetBitmap !== bitmap && !targetBitmap.isRecycled) {
                targetBitmap.recycle()
            }
        }
    }

    private fun compressToWebpLossless(bitmap: Bitmap): ByteArray? {
        val baos = ByteArrayOutputStream()
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSLESS
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
        val ok = bitmap.compress(format, 100, baos)
        return if (ok) baos.toByteArray() else null
    }

    private fun isPngOrWebpMime(mime: String): Boolean {
        return mime.equals("image/png", ignoreCase = true) ||
            mime.equals("image/webp", ignoreCase = true)
    }

    private fun extensionForMime(mime: String, fallback: String): String {
        return when (mime.lowercase(Locale.US)) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/heic" -> "heic"
            "image/heif" -> "heif"
            "image/gif" -> "gif"
            "image/jpeg", "image/jpg" -> "jpg"
            else -> fallback.ifBlank { "jpg" }
        }
    }

    private fun scaleBitmapIfNeeded(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val (newW, newH) = computeTargetSize(bitmap.width, bitmap.height, maxDimension)
        if (newW <= 0 || newH <= 0 || (newW == bitmap.width && newH == bitmap.height)) {
            return bitmap
        }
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
