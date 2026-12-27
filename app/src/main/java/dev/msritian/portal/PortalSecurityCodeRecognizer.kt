package dev.msritian.portal

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtLoggingLevel
import ai.onnxruntime.OrtSession
import android.content.Context
import android.content.res.AssetManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Local ONNX CAPTCHA recognizer using the specialized portal CRNN
 * (`portal_crnn_int8.onnx`) on the tight center crop.
 *
 * Accepts a valid 5-character CRNN reading at confidence `>= 0.98`; when the crop is
 * inconclusive it may retry at most once on the contrast-normalized crop, then abstains
 * (`null`) for manual entry if still below threshold.
 */
internal interface SecurityCodeRecognizer {
    suspend fun warmUp() {}
    suspend fun recognize(encodedImage: String, mime: String): String?
}

/** Decision policy shared by the recognizer and JVM tests. */
internal fun decidePortalSecurityCode(crnn: ModelPrediction?): String? {
    val crnnCode = crnn?.code?.takeIf { PortalBridgePolicy.isValidSecurityCode(it) } ?: return null
    val confidence = crnn.confidence
    return if (confidence.isFinite() && confidence >= PortalSecurityCodeRecognizer.MIN_CRNN_CONFIDENCE) {
        crnnCode
    } else {
        null
    }
}

internal class PortalSecurityCodeRecognizer(
    context: Context,
) : SecurityCodeRecognizer {
    private val assets: AssetManager = context.applicationContext.assets
    private val initAndRunMutex = Mutex()

    @Volatile
    private var sessions: LoadedSessions? = null

    private class LoadedSessions(
        val env: OrtEnvironment,
        val crnnSession: OrtSession,
        val crnnInputName: String,
    )

    override suspend fun warmUp() {
        withContext(Dispatchers.Default) {
            initAndRunMutex.withLock {
                ensureSessions()
            }
        }
    }

    override suspend fun recognize(encodedImage: String, mime: String): String? =
        withContext(Dispatchers.Default) {
            val rawBytes = SecurityCodeImageProcessor.decodeBase64Image(encodedImage, mime)
                ?: return@withContext null
            val fullBuffer = SecurityCodeImageProcessor.decodeToWhiteRgb(rawBytes, mime)
                ?: return@withContext null
            val cropBuffer = SecurityCodeImageProcessor.cropCenter(fullBuffer)
                ?: return@withContext null

            initAndRunMutex.withLock {
                val loaded = ensureSessions() ?: return@withLock null
                val primaryCrnn = runCrnn(loaded, cropBuffer)
                val needsContrast = primaryCrnn?.code == null ||
                    primaryCrnn.confidence < MIN_CRNN_CONFIDENCE
                val crnn = if (!needsContrast) {
                    primaryCrnn
                } else {
                    val fallback = contrastCrop(cropBuffer)?.let { runCrnn(loaded, it) }
                    if (fallback?.code != null &&
                        (primaryCrnn?.code == null || fallback.confidence > primaryCrnn.confidence)
                    ) {
                        fallback
                    } else {
                        primaryCrnn
                    }
                }
                decidePortalSecurityCode(crnn)
            }
        }

    private fun contrastCrop(cropBuffer: RgbPixelBuffer): RgbPixelBuffer? =
        SecurityCodeImageProcessor.normalizeContrast(cropBuffer)

    private fun ensureSessions(): LoadedSessions? {
        sessions?.let { return it }
        return runCatching {
            // Load libonnxruntime explicitly because TelemetryInitializer is removed from the manifest.
            System.loadLibrary("onnxruntime")
            val env = OrtEnvironment.getEnvironment(OrtLoggingLevel.ORT_LOGGING_LEVEL_ERROR, "msritian-ocr").apply {
                setTelemetry(false)
            }
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
                setInterOpNumThreads(1)
            }
            val crnnBytes = assets.open(ASSET_CRNN_MODEL).use { it.readBytes() }
            val crnnSession = env.createSession(crnnBytes, opts)
            LoadedSessions(
                env = env,
                crnnSession = crnnSession,
                crnnInputName = crnnSession.inputNames.first(),
            ).also {
                sessions = it
            }
        }.getOrNull()
    }

    private fun runCrnn(loaded: LoadedSessions, buffer: RgbPixelBuffer): ModelPrediction? = runCatching {
        val (tensorData, shape) = SecurityCodeImageProcessor.toCrnnInputTensor(buffer)
        OnnxTensor.createTensor(loaded.env, tensorData, shape).use { inputTensor ->
            loaded.crnnSession.run(mapOf(loaded.crnnInputName to inputTensor)).use { result ->
                val outTensor = result.get(0) as? OnnxTensor ?: return@runCatching null
                val outShape = outTensor.info.shape
                val outBuffer = outTensor.floatBuffer ?: return@runCatching null
                SecurityCodeImageProcessor.decodeCrnnLogits(outBuffer, outShape)
            }
        }
    }.getOrNull()

    companion object {
        const val MIN_CRNN_CONFIDENCE = 0.98
        const val ASSET_CRNN_MODEL = "ocr/portal_crnn_int8.onnx"

        @Volatile
        private var sharedInstance: PortalSecurityCodeRecognizer? = null

        fun shared(context: Context): PortalSecurityCodeRecognizer =
            sharedInstance ?: synchronized(this) {
                sharedInstance ?: PortalSecurityCodeRecognizer(context.applicationContext).also {
                    sharedInstance = it
                }
            }
    }
}
