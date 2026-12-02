package com.secura.unitcalc.security

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors

/**
 * Silent in-memory front-camera intruder capture via CameraX.
 * Automatically normalizes image rotation and downsamples cleanly without touching public MediaStore.
 */
object IntruderCamera {

    fun captureSilentFrontPhoto(
        context: Context,
        lifecycleOwner: LifecycleOwner,
        onCaptured: (jpegBytes: ByteArray?, diagnostic: String?) -> Unit
    ) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) {
            onCaptured(null, "Camera permission not granted")
            return
        }

        val future = ProcessCameraProvider.getInstance(context)
        val executor = Executors.newSingleThreadExecutor()
        future.addListener({
            try {
                val provider = future.get()
                if (!provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                    executor.shutdown()
                    onCaptured(null, "Front camera unavailable on device")
                    return@addListener
                }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setFlashMode(ImageCapture.FLASH_MODE_OFF)
                    .build()
                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    capture
                )
                capture.takePicture(
                    executor,
                    object : ImageCapture.OnImageCapturedCallback() {
                        override fun onCaptureSuccess(image: ImageProxy) {
                            var outBytes: ByteArray? = null
                            var err: String? = null
                            try {
                                val buf = image.planes[0].buffer
                                val raw = ByteArray(buf.remaining()).also { buf.get(it) }
                                val rot = image.imageInfo.rotationDegrees
                                outBytes = normalizeCapturedJpeg(raw, rot)
                            } catch (e: Exception) {
                                err = e.message ?: "Image decode failed"
                            } finally {
                                image.close()
                                ContextCompat.getMainExecutor(context).execute {
                                    runCatching { provider.unbindAll() }
                                }
                                executor.shutdown()
                            }
                            onCaptured(outBytes, err)
                        }

                        override fun onError(exception: ImageCaptureException) {
                            ContextCompat.getMainExecutor(context).execute {
                                runCatching { provider.unbindAll() }
                            }
                            executor.shutdown()
                            onCaptured(null, exception.message ?: "Capture error ${exception.imageCaptureError}")
                        }
                    }
                )
            } catch (e: Exception) {
                executor.shutdown()
                onCaptured(null, e.message ?: "Camera initialization error")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun normalizeCapturedJpeg(raw: ByteArray, rotationDegrees: Int): ByteArray {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, opts)
        var sample = 1
        while (opts.outWidth / sample > 960 || opts.outHeight / sample > 960) {
            sample *= 2
        }
        val bmp = BitmapFactory.decodeByteArray(
            raw,
            0,
            raw.size,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return raw

        val oriented = if (rotationDegrees != 0) {
            val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
            Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true).also {
                if (it != bmp) bmp.recycle()
            }
        } else {
            bmp
        }

        val baos = ByteArrayOutputStream()
        oriented.compress(Bitmap.CompressFormat.JPEG, 82, baos)
        oriented.recycle()
        return baos.toByteArray()
    }
}
