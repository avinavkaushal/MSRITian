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
 * Dual-model, dual-view local ONNX CAPTCHA recognizer (MIT DdddOCR `common_old.onnx` +
 * quantized `common_int8.onnx`). Abstains (`null`) unless both models agree on a 5-character
 * ASCII alphanumeric code on both the raw image and center crop with >= 0.90 crop confidence.
 */
internal interface SecurityCodeRecognizer {
    suspend fun warmUp() {}
    suspend fun recognize(encodedImage: String, mime: String): String?
}

internal class DdddSecurityCodeRecognizer(
    context: Context,
) : SecurityCodeRecognizer {
    private val assets: AssetManager = context.applicationContext.assets
    private val initAndRunMutex = Mutex()

    @Volatile
    private var sessions: LoadedSessions? = null

    private class LoadedSessions(
        val env: OrtEnvironment,
        val oldSession: OrtSession,
        val betaSession: OrtSession,
        val oldInputName: String,
        val betaInputName: String,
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
                recognizeViews(loaded, fullBuffer, cropBuffer)?.let { return@withLock it }

                val contrastFull = SecurityCodeImageProcessor.normalizeContrast(fullBuffer)
                    ?: return@withLock null
                val contrastCrop = SecurityCodeImageProcessor.cropCenter(contrastFull)
                    ?: return@withLock null
                recognizeViews(loaded, contrastFull, contrastCrop)
            }
        }

    private fun recognizeViews(
        loaded: LoadedSessions,
        fullBuffer: RgbPixelBuffer,
        cropBuffer: RgbPixelBuffer,
    ): String? {
        val fullOld = runView(loaded.env, loaded.oldSession, loaded.oldInputName, fullBuffer, DdddOcrCharsets.OLD_TABLE)
            ?: return null
        val code = fullOld.code ?: return null
        val fullBeta = runView(loaded.env, loaded.betaSession, loaded.betaInputName, fullBuffer, DdddOcrCharsets.BETA_TABLE)
            ?: return null
        if (fullBeta.code != code) return null

        val cropOld = runView(loaded.env, loaded.oldSession, loaded.oldInputName, cropBuffer, DdddOcrCharsets.OLD_TABLE)
        if (!SecurityCodeImageProcessor.isHighConfidence(cropOld, code)) return null
        val cropBeta = runView(loaded.env, loaded.betaSession, loaded.betaInputName, cropBuffer, DdddOcrCharsets.BETA_TABLE)
        if (!SecurityCodeImageProcessor.isHighConfidence(cropBeta, code)) return null

        return code
    }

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
            val oldBytes = assets.open(ASSET_OLD_MODEL).use { it.readBytes() }
            val betaBytes = assets.open(ASSET_BETA_MODEL).use { it.readBytes() }
            val oldSession = env.createSession(oldBytes, opts)
            val betaSession = env.createSession(betaBytes, opts)
            val oldInput = oldSession.inputNames.first()
            val betaInput = betaSession.inputNames.first()
            LoadedSessions(env, oldSession, betaSession, oldInput, betaInput).also {
                sessions = it
            }
        }.getOrNull()
    }

    private fun runView(
        env: OrtEnvironment,
        session: OrtSession,
        inputName: String,
        buffer: RgbPixelBuffer,
        charset: CharArray,
    ): ModelPrediction? = runCatching {
        val (tensorData, shape) = SecurityCodeImageProcessor.toModelInputTensor(buffer)
        OnnxTensor.createTensor(env, tensorData, shape).use { inputTensor ->
            session.run(mapOf(inputName to inputTensor)).use { result ->
                val outTensor = result.get(0) as? OnnxTensor ?: return@runCatching null
                val outShape = outTensor.info.shape
                val outBuffer = outTensor.floatBuffer ?: return@runCatching null
                SecurityCodeImageProcessor.decodeLogits(outBuffer, outShape, charset)
            }
        }
    }.getOrNull()

    companion object {
        const val ASSET_OLD_MODEL = "ocr/common_old.onnx"
        const val ASSET_BETA_MODEL = "ocr/common_int8.onnx"

        @Volatile
        private var sharedInstance: DdddSecurityCodeRecognizer? = null

        fun shared(context: Context): DdddSecurityCodeRecognizer =
            sharedInstance ?: synchronized(this) {
                sharedInstance ?: DdddSecurityCodeRecognizer(context.applicationContext).also {
                    sharedInstance = it
                }
            }
    }
}
