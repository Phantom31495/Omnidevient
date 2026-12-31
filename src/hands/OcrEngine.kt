package com.zachery.omnidevient.hands

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The OCR tier of the pixel channel (lane-h1h2 divergence 3):
 * ML Kit Text Recognition v2 (bundled model) is tier-1. It is
 * reached by reflection so the organ compiles and runs honestly
 * whether or not the ML Kit artifacts are packaged: absence is a
 * classified state (ENGINE_ABSENT), never a crash and never a
 * faked empty result. OCR output becomes pseudo-elements —
 * text + bounds — that the act layer can target like nodes.
 */
object OcrEngine {

    private const val TAG = "Omnidevient/OCR"

    data class PseudoElement(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int)
    data class OcrResult(val state: String, val elements: List<PseudoElement>, val detail: String)

    @Volatile private var availability: String? = null

    fun availability(context: Context): String {
        availability?.let { return it }
        val state = try {
            val cls = Class.forName("com.google.mlkit.vision.text.TextRecognition")
            // MlKit context init is required before any client call.
            val mlkit = Class.forName("com.google.mlkit.common.MlKit")
            val init = mlkit.getMethod("initialize", Context::class.java)
            init.invoke(null, context.applicationContext)
            if (cls != null) "PRESENT" else "ABSENT"
        } catch (e: ClassNotFoundException) {
            "ABSENT"
        } catch (e: Exception) {
            // Already-initialized throws IllegalStateException — that still means present.
            if (e.cause is IllegalStateException || e is IllegalStateException) "PRESENT"
            else "ERROR: ${e.javaClass.simpleName}: ${e.message}"
        }
        availability = state
        return state
    }

    /** Run OCR over a bitmap. Bounded wait; failures classify. */
    fun recognize(context: Context, sourceBitmap: Bitmap): OcrResult {
        val avail = availability(context)
        if (avail != "PRESENT") return OcrResult("ENGINE_$avail", emptyList(), "mlkit availability=$avail")
        return try {
            // ML Kit cannot read HARDWARE bitmaps (the a11y
            // screenshot's shape) — always hand it a software copy.
            val bitmap = try {
                sourceBitmap.copy(Bitmap.Config.ARGB_8888, false) ?: sourceBitmap
            } catch (e: Exception) { sourceBitmap }
            val inputImageCls = Class.forName("com.google.mlkit.vision.common.InputImage")
            val fromBitmap = inputImageCls.getMethod("fromBitmap", Bitmap::class.java, Int::class.javaPrimitiveType)
            val image = fromBitmap.invoke(null, bitmap, 0)
            val optionsCls = Class.forName("com.google.mlkit.vision.text.latin.TextRecognizerOptions")
            val options = optionsCls.getDeclaredField("DEFAULT_OPTIONS").get(null)
            val trCls = Class.forName("com.google.mlkit.vision.text.TextRecognition")
            val getClient = trCls.methods.firstOrNull { it.name == "getClient" && it.parameterCount == 1 }
                ?: return OcrResult("OCR_FAILED", emptyList(), "TextRecognition.getClient not found")
            val client = getClient.invoke(null, options)
            val process = client.javaClass.getMethod(
                "process", inputImageCls
            )
            val task = process.invoke(client, image)
            val latch = CountDownLatch(1)
            var resultObj: Any? = null
            var failure: Exception? = null
            val tasksCls = Class.forName("com.google.android.gms.tasks.Tasks")
            // Use blocking Tasks.await on this worker thread.
            try {
                val await = tasksCls.getMethod("await", Class.forName("com.google.android.gms.tasks.Task"), Long::class.javaPrimitiveType, TimeUnit::class.java)
                resultObj = await.invoke(null, task, 12L, TimeUnit.SECONDS)
            } catch (e: Exception) {
                failure = e
            }
            latch.countDown()
            if (resultObj == null) {
                return OcrResult("OCR_FAILED", emptyList(), "await failed: ${failure?.cause?.message ?: failure?.message}")
            }
            val blocks = resultObj.javaClass.getMethod("getTextBlocks").invoke(resultObj) as List<*>
            val out = mutableListOf<PseudoElement>()
            for (block in blocks) {
                if (block == null) continue
                val lines = block.javaClass.getMethod("getLines").invoke(block) as List<*>
                for (line in lines) {
                    if (line == null) continue
                    val text = line.javaClass.getMethod("getText").invoke(line) as String
                    val box = line.javaClass.getMethod("getBoundingBox").invoke(line)
                    if (box != null) {
                        val left = box.javaClass.getField("left").getInt(box)
                        val top = box.javaClass.getField("top").getInt(box)
                        val right = box.javaClass.getField("right").getInt(box)
                        val bottom = box.javaClass.getField("bottom").getInt(box)
                        out += PseudoElement(text, left, top, right, bottom)
                    } else {
                        out += PseudoElement(text, -1, -1, -1, -1)
                    }
                }
            }
            try { client.javaClass.getMethod("close").invoke(client) } catch (e: Exception) { }
            OcrResult(if (out.isEmpty()) "OCR_NO_TEXT" else "OCR_TEXT", out, "${out.size} pseudo-elements")
        } catch (e: Exception) {
            Log.w(TAG, "ocr failed", e)
            val root = e.cause ?: e
            val frames = root.stackTrace.take(4).joinToString(" <- ") {
                "${it.className.substringAfterLast('.')}.${it.methodName}"
            }
            OcrResult("OCR_FAILED", emptyList(),
                "${root.javaClass.simpleName}: ${root.message} at $frames")
        }
    }
}
