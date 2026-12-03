package com.kayokosdev.skinvault

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import org.slf4j.LoggerFactory
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors

class MineSkinException(message: String) : Exception(message)

data class UploadedSkin(val name: String, val textureUrl: String)

/**
 * Uploads skin PNG to MineSkin and returns the resulting
 * textures.minecraft.net URL, which can then be applied with `/skin url <url>`.
 *
 * Flow (MineSkin API V2): POST /v2/queue (multipart) -> poll GET /v2/queue/{jobId} until done.
 * Every NEW skin generation costs one MineSkin credit; duplicates are returned directly.
 */
object MineSkinUploader {

    private val logger = LoggerFactory.getLogger("SkinVault/MineSkin")

    private const val BASE_URL         = "https://api.mineskin.org"
    private const val USER_AGENT       = "SkinVault/0.1.0"
    private const val MAX_FILE_BYTES   = 256 * 1024
    private const val MAX_NAME_LENGTH  = 20
    private const val POLL_INTERVAL_MS = 2_000L
    private const val TIMEOUT_MS       = 90_000L

    private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val SAFE_ID = Regex("[A-Za-z0-9-]+")
    private val SAFE_KEY = Regex("[A-Za-z0-9_-]+")

    // One background thread: uploads are rare, and this keeps us well inside MineSkin's rate limits.
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "SkinVault-MineSkin").apply { isDaemon = true }
    }

    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .build()

    /** Never call the returned future's callbacks assuming the render thread; hop back yourself. */
    fun upload(file: Path, name: String, settings: MineSkinSettings): CompletableFuture<UploadedSkin> =
        CompletableFuture.supplyAsync({ uploadBlocking(file, name, settings) }, executor)

    // ── Core flow ─────────────────────────────────────────────────────────

    private fun uploadBlocking(file: Path, name: String, settings: MineSkinSettings): UploadedSkin {
        if (settings.apiKey.isEmpty()) {
            throw MineSkinException("No MineSkin API key set. Add it to config/skinvault/config.json.")
        }
        if (!SAFE_KEY.matches(settings.apiKey)) {
            throw MineSkinException("The MineSkin API key in config.json contains invalid characters.")
        }

        val bytes = readAndValidatePng(file)

        val fields = linkedMapOf(
            "name" to name.take(MAX_NAME_LENGTH),
            "visibility" to settings.visibility
        )
        if (settings.variant != "auto") fields["variant"] = settings.variant

        val boundary = "----SkinVault" + UUID.randomUUID().toString().replace("-", "")
        val body = buildMultipart(boundary, fields, "file", "skin.png", bytes)

        val submitRequest = requestBuilder("/v2/queue", settings.apiKey)
            .header("Content-Type", "multipart/form-data; boundary=$boundary")
            .POST(HttpRequest.BodyPublishers.ofByteArray(body))
            .build()
        val submitted = send(submitRequest)

        // MineSkin may answer immediately if this exact skin already exists.
        extractTextureUrl(submitted)?.let { return UploadedSkin(name, it) }

        val jobId = submitted.obj("job")?.str("id")
            ?.takeIf { SAFE_ID.matches(it) }
            ?: throw MineSkinException("MineSkin did not return a job id.")
        logger.info("MineSkin job {} queued", jobId)

        val deadline = System.currentTimeMillis() + TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            sleep(POLL_INTERVAL_MS)

            val status = send(requestBuilder("/v2/queue/$jobId", settings.apiKey).GET().build())
            val job = status.obj("job")

            when (job?.str("status")) {
                "completed" -> {
                    extractTextureUrl(status)?.let { return UploadedSkin(name, it) }

                    // The job only gave us the skin's id: fetch the skin itself.
                    val skinId = job.str("result")?.takeIf { SAFE_ID.matches(it) }
                        ?: throw MineSkinException("MineSkin finished but returned no skin.")
                    val skin = send(requestBuilder("/v2/skins/$skinId", settings.apiKey).GET().build())
                    val url = extractTextureUrl(skin)
                        ?: throw MineSkinException("MineSkin returned a skin without a texture URL.")
                    return UploadedSkin(name, url)
                }
                "failed" -> throw MineSkinException("MineSkin could not generate this skin (job failed).")
                else -> { /* waiting / processing: keep polling */ }
            }
        }
        throw MineSkinException("Timed out waiting for MineSkin. Try again in a minute.")
    }

    // ── Local validation (so we don't spend a credit on a bad file) ───────

    private fun readAndValidatePng(file: Path): ByteArray {
        if (!Files.isRegularFile(file)) throw MineSkinException("That file doesn't exist.")
        val size = try { Files.size(file) } catch (e: IOException) { throw MineSkinException("Couldn't read that file.") }
        if (size > MAX_FILE_BYTES) throw MineSkinException("That file is too large for a skin (max ${MAX_FILE_BYTES / 1024} KB).")

        val bytes = try { Files.readAllBytes(file) } catch (e: IOException) { throw MineSkinException("Couldn't read that file.") }

        // PNG signature (8 bytes) + IHDR chunk: length(4) "IHDR"(4) width(4) height(4)
        val isPng = bytes.size >= 24 &&
            bytes.copyOfRange(0, 8).contentEquals(PNG_SIGNATURE) &&
            String(bytes, 12, 4, Charsets.US_ASCII) == "IHDR"
        if (!isPng) throw MineSkinException("That isn't a PNG image.")

        val width  = readIntBE(bytes, 16)
        val height = readIntBE(bytes, 20)
        val validSize = (width == 64 && height == 64) || (width == 64 && height == 32)
        if (!validSize) throw MineSkinException("Skins must be 64x64 (or legacy 64x32), but this is ${width}x$height.")

        return bytes
    }

    private fun readIntBE(b: ByteArray, offset: Int): Int =
        ((b[offset].toInt() and 0xFF) shl 24) or
        ((b[offset + 1].toInt() and 0xFF) shl 16) or
        ((b[offset + 2].toInt() and 0xFF) shl 8) or
        (b[offset + 3].toInt() and 0xFF)

    // ── HTTP helpers ──────────────────────────────────────────────────────

    private fun requestBuilder(path: String, apiKey: String): HttpRequest.Builder =
        HttpRequest.newBuilder()
            .uri(URI.create(BASE_URL + path))
            .timeout(Duration.ofSeconds(30))
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)

    private fun send(request: HttpRequest): JsonObject {
        val response = try {
            http.send(request, HttpResponse.BodyHandlers.ofString())
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw MineSkinException("Upload was interrupted.")
        } catch (e: IOException) {
            // Message only: it never contains request headers, so the key can't leak here.
            throw MineSkinException("Couldn't reach MineSkin: ${e.message ?: e.javaClass.simpleName}")
        }

        val parsed = try { Json.parseToJsonElement(response.body()) as? JsonObject } catch (e: Exception) { null }
        val reportedFailure = (parsed?.get("success") as? JsonPrimitive)?.booleanOrNull == false

        if (response.statusCode() !in 200..299 || reportedFailure) {
            throw MineSkinException(describeError(response.statusCode(), parsed, response))
        }
        return parsed ?: throw MineSkinException("Unexpected response from MineSkin.")
    }

    private fun describeError(status: Int, body: JsonObject?, response: HttpResponse<String>): String {
        val apiMessage = ((body?.get("errors") as? JsonArray)?.firstOrNull() as? JsonObject)?.str("message")
        return when (status) {
            401, 403 -> "MineSkin rejected the API key (HTTP $status). Check config/skinvault/config.json."
            429 -> {
                val wait = response.headers().firstValue("Retry-After").orElse(null)
                "MineSkin rate limit reached. Try again" + if (wait != null) " in ${wait}s." else " in a moment."
            }
            else -> apiMessage ?: "MineSkin returned HTTP $status."
        }
    }

    private fun buildMultipart(
        boundary: String,
        fields: Map<String, String>,
        fileField: String,
        fileName: String,
        fileBytes: ByteArray
    ): ByteArray {
        val out = ByteArrayOutputStream()
        fun write(s: String) = out.write(s.toByteArray(Charsets.UTF_8))

        for ((key, value) in fields) {
            write("--$boundary\r\n")
            write("Content-Disposition: form-data; name=\"$key\"\r\n\r\n")
            write(value)
            write("\r\n")
        }
        write("--$boundary\r\n")
        write("Content-Disposition: form-data; name=\"$fileField\"; filename=\"$fileName\"\r\n")
        write("Content-Type: image/png\r\n\r\n")
        out.write(fileBytes)
        write("\r\n--$boundary--\r\n")
        return out.toByteArray()
    }

    // ── JSON helpers ──────────────────────────────────────────────────────

    /** skin.texture.url.skin, accepting either a wrapped ({"skin": {...}}) or bare skin object. */
    private fun extractTextureUrl(root: JsonObject): String? {
        val skin = root.obj("skin") ?: root
        val url = skin.obj("texture")?.obj("url")?.str("skin") ?: return null
        return url.takeIf { SkinStorage.isValidSkinUrl(it) }
    }

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun sleep(millis: Long) {
        try {
            Thread.sleep(millis)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw MineSkinException("Upload was interrupted.")
        }
    }
}