package com.quaytaphoa.app.platform.camera

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage

/**
 * ScanGate: locks repeat scans of the same code while it stays in frame
 * (domain-v1 section 4). Pure logic, unit-testable.
 * A code can be scanned again after it leaves the frame for [resetAfterMs]
 * or when the user explicitly taps "quét lại".
 */
class ScanGate(private val resetAfterMs: Long = 1_200) {
    private var lastCode: String? = null
    private var lastSeenAt: Long = 0

    /** Returns true if this detection should be accepted as a new scan. */
    fun accept(code: String, nowMs: Long): Boolean {
        val isRepeatInFrame = code == lastCode && (nowMs - lastSeenAt) < resetAfterMs
        lastCode = code
        lastSeenAt = nowMs
        return !isRepeatInFrame
    }

    fun noteFrameWithoutCode(nowMs: Long) {
        if (lastCode != null && nowMs - lastSeenAt >= resetAfterMs) {
            lastCode = null
        }
    }

    fun reset() {
        lastCode = null
        lastSeenAt = 0
    }
}

/** CameraX analyzer backed by the bundled ML Kit barcode model (offline). */
class BarcodeAnalyzer(
    private val gate: ScanGate,
    private val onBarcode: (String) -> Unit,
) : ImageAnalysis.Analyzer {

    private val scanner = BarcodeScanning.getClient()

    @androidx.camera.core.ExperimentalGetImage
    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }
        val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        scanner.process(image)
            .addOnSuccessListener { barcodes ->
                val now = System.currentTimeMillis()
                val code = barcodes.firstNotNullOfOrNull { barcode: Barcode -> barcode.rawValue }
                if (code != null) {
                    if (gate.accept(code, now)) onBarcode(code)
                } else {
                    gate.noteFrameWithoutCode(now)
                }
            }
            .addOnCompleteListener { imageProxy.close() }
    }

    fun close() {
        scanner.close()
    }
}
