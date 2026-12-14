package com.dntasks.locked.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.view.Display
import androidx.annotation.RequiresApi
import com.dntasks.agent.model.GroundingCandidate
import com.dntasks.agent.model.UiTree
import com.dntasks.agent.perception.HybridLocalScreenGrounder
import com.dntasks.agent.perception.LocalScreenGrounder
import com.dntasks.agent.perception.OnDeviceVlmDelegate
import kotlinx.coroutines.suspendCancellableCoroutine
import java.nio.ByteBuffer
import kotlin.coroutines.resume

/**
 * Privacy-first local screen grounding bridge on Android.
 * Captures screenshots strictly in memory (API 30+) and delegates to [HybridLocalScreenGrounder]
 * without persisting images or sending screen pixels off-device.
 */
class AndroidScreenGroundingBridge(
    private val serviceProvider: () -> LockedAccessibilityService?,
    private val appContext: Context,
    vlmDelegate: OnDeviceVlmDelegate? = null
) : LocalScreenGrounder {

    private val grounder = HybridLocalScreenGrounder(vlmDelegate)

    override suspend fun groundElement(
        query: String,
        uiTree: UiTree,
        screenWidth: Int,
        screenHeight: Int,
        screenshotRgba: ByteArray?
    ): List<GroundingCandidate> {
        val metrics = appContext.resources.displayMetrics
        val actualWidth = metrics.widthPixels.takeIf { it > 0 } ?: screenWidth
        val actualHeight = metrics.heightPixels.takeIf { it > 0 } ?: screenHeight

        val localPixels = screenshotRgba ?: captureLocalPixelsIfSupported()
        return grounder.groundElement(
            query = query,
            uiTree = uiTree,
            screenWidth = actualWidth,
            screenHeight = actualHeight,
            screenshotRgba = localPixels
        )
    }

    private suspend fun captureLocalPixelsIfSupported(): ByteArray? {
        val service = serviceProvider() ?: return null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return captureScreenshotApi30(service)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun captureScreenshotApi30(service: LockedAccessibilityService): ByteArray? =
        suspendCancellableCoroutine { cont ->
            service.takeScreenshot(
                Display.DEFAULT_DISPLAY,
                appContext.mainExecutor,
                object : AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                        val bitmap = Bitmap.wrapHardwareBuffer(
                            screenshot.hardwareBuffer,
                            screenshot.colorSpace
                        )
                        val bytes = bitmap?.let { hwBitmap ->
                            val sw = hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                            val buffer = ByteBuffer.allocate(sw.byteCount)
                            sw.copyPixelsToBuffer(buffer)
                            sw.recycle()
                            hwBitmap.recycle()
                            buffer.array()
                        }
                        screenshot.hardwareBuffer.close()
                        if (cont.isActive) cont.resume(bytes)
                    }

                    override fun onFailure(errorCode: Int) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            )
        }
}
