package dev.yidy.mikva.full.submit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import dev.yidy.mikva.BuildConfig
import dev.yidy.mikva.data.auth.AuthSessionManager
import dev.yidy.mikva.data.auth.UnauthorizedException
import dev.yidy.mikva.ui.FlavorInit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Pure path, URL, and scaling helpers for full-flavor photo uploads to Supabase Storage.
 * Compiled only into the `full` flavor.
 */
object PhotoUploadPaths {
    const val BUCKET = "mikvah-photos"
    const val MAX_PHOTOS = 5
    const val MAX_SIDE_PX = 1600
    const val JPEG_QUALITY = 85
    const val RANDOM_LEN = 6
    private const val ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789"

    fun randomSuffix(random: Random = Random.Default): String {
        val chars = CharArray(RANDOM_LEN) { ALPHABET[random.nextInt(ALPHABET.length)] }
        return String(chars)
    }

    fun objectPath(
        userId: String,
        epochMillis: Long,
        randomSuffix: String = randomSuffix(),
    ): String {
        require(userId.isNotBlank()) { "userId must not be blank" }
        require(randomSuffix.length == RANDOM_LEN && randomSuffix.all { it in ALPHABET }) {
            "randomSuffix must be 6 lowercase alphanumeric chars"
        }
        return "$userId/$epochMillis-$randomSuffix.jpg"
    }

    fun uploadUrl(supabaseUrl: String, objectPath: String): String =
        "${supabaseUrl.trimEnd('/')}/storage/v1/object/$BUCKET/$objectPath"

    fun publicUrl(supabaseUrl: String, objectPath: String): String =
        "${supabaseUrl.trimEnd('/')}/storage/v1/object/public/$BUCKET/$objectPath"

    fun scaledDimensions(width: Int, height: Int, maxSide: Int = MAX_SIDE_PX): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return maxSide to maxSide
        val longest = max(width, height)
        if (longest <= maxSide) return width to height
        val scale = maxSide.toDouble() / longest.toDouble()
        val newW = (width * scale).roundToInt().coerceAtLeast(1)
        val newH = (height * scale).roundToInt().coerceAtLeast(1)
        return newW to newH
    }
}

/**
 * Re-encodes picked photos to JPEG (max side 1600px, quality 85) and uploads to Supabase Storage.
 */
class PhotoStorageUploader(
    supabaseUrl: String = BuildConfig.SUPABASE_URL,
    private val anonKey: String = BuildConfig.SUPABASE_ANON_KEY,
    private val client: OkHttpClient = FlavorInit.fullHttpClient(supabaseUrl),
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val suffixGenerator: () -> String = { PhotoUploadPaths.randomSuffix() },
) {
    private val baseUrl = supabaseUrl.trimEnd('/')

    suspend fun uploadJpeg(
        jpegBytes: ByteArray,
        userId: String,
        accessToken: String,
    ): String = withContext(Dispatchers.IO) {
        val path = PhotoUploadPaths.objectPath(
            userId = userId,
            epochMillis = clockMs(),
            randomSuffix = suffixGenerator(),
        )
        val url = PhotoUploadPaths.uploadUrl(baseUrl, path).toHttpUrl()
        val request = Request.Builder()
            .url(url)
            .header("apikey", anonKey)
            .header("Authorization", "Bearer $accessToken")
            .post(jpegBytes.toRequestBody(JPEG_MEDIA_TYPE))
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 401) throw UnauthorizedException()
            if (!response.isSuccessful) {
                throw IOException("Photo upload failed: HTTP ${response.code}")
            }
        }
        PhotoUploadPaths.publicUrl(baseUrl, path)
    }

    suspend fun encodeAndUploadAll(
        context: Context,
        photoUris: List<String>,
        authManager: AuthSessionManager,
    ): List<String> = withContext(Dispatchers.IO) {
        val urls = mutableListOf<String>()
        for (rawUri in photoUris.take(PhotoUploadPaths.MAX_PHOTOS)) {
            val uri = Uri.parse(rawUri)
            val jpegBytes = encodeUriToJpeg(context, uri)
            val publicUrl = authManager.withValidSession { session ->
                uploadJpeg(
                    jpegBytes = jpegBytes,
                    userId = session.userId,
                    accessToken = session.accessToken,
                )
            }
            urls.add(publicUrl)
        }
        urls
    }

    private fun encodeUriToJpeg(context: Context, uri: Uri): ByteArray {
        val bitmap = decodeScaledBitmap(context, uri)
            ?: throw IOException("Could not decode selected photo")
        return try {
            val out = ByteArrayOutputStream()
            val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, PhotoUploadPaths.JPEG_QUALITY, out)
            if (!ok) throw IOException("Could not compress photo as JPEG")
            out.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val (targetW, targetH) = PhotoUploadPaths.scaledDimensions(
                    info.size.width,
                    info.size.height,
                    PhotoUploadPaths.MAX_SIDE_PX,
                )
                decoder.setTargetSize(targetW, targetH)
            }
        }

        // API 26-27 fallback: bounds decode + inSampleSize + exact scale
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val origW = boundsOpts.outWidth
        val origH = boundsOpts.outHeight
        if (origW <= 0 || origH <= 0) return null

        var sampleSize = 1
        while (max(origW / sampleSize, origH / sampleSize) > PhotoUploadPaths.MAX_SIDE_PX * 2) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val (targetW, targetH) = PhotoUploadPaths.scaledDimensions(
            decoded.width,
            decoded.height,
            PhotoUploadPaths.MAX_SIDE_PX,
        )
        if (decoded.width == targetW && decoded.height == targetH) {
            return decoded
        }
        val scaled = Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
        if (scaled != decoded) {
            decoded.recycle()
        }
        return scaled
    }

    companion object {
        private val JPEG_MEDIA_TYPE = "image/jpeg".toMediaType()
    }
}
