/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 *
 * Based on Cherrygram (Copyright github.com/arsLan4k1390, 2022-2026),
 * itself based on Telegram for Android (github.com/DrKLO/Telegram).
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.helpers.network

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.util.component1
import androidx.core.util.component2
import android.graphics.Matrix
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.MessageObject
import java.io.File
import kotlin.math.roundToInt
import androidx.core.graphics.scale
import org.telegram.messenger.UserConfig
import com.th3nekit.finegram.chats.helpers.ChatsHelper

object StickersManager {
    private const val MAX_EDGE = 2560

    private fun decodeBounded(originalPath: String): Bitmap? {
        if (!File(originalPath).isFile) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(originalPath, bounds)
        val sample = FGStickerOutput.sampleSize(bounds.outWidth, bounds.outHeight, MAX_EDGE)
        if (sample == 0) return null
        return BitmapFactory.decodeFile(originalPath, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun writeWebp(bitmap: Bitmap): File? =
        FGStickerOutput.write(ApplicationLoader.applicationContext.cacheDir) { output ->
            bitmap.compress(Bitmap.CompressFormat.WEBP, 50, output)
        }

    fun getStickerFileFromImage(originalPath: String): File? {
        return try {
            var bmp = decodeBounded(originalPath) ?: return null
            val width = bmp.width
            val height = bmp.height
            if (width > MAX_EDGE || height > MAX_EDGE) {
                val scale = minOf(MAX_EDGE.toFloat() / width, MAX_EDGE.toFloat() / height)
                val newWidth = (width * scale).roundToInt().coerceAtLeast(1)
                val newHeight = (height * scale).roundToInt().coerceAtLeast(1)
                bmp = bmp.scale(newWidth, newHeight)
            }

            val (rotate, flip) = AndroidUtilities.getImageOrientation(originalPath)
            if (rotate != 0 || flip != 0) {
                val matrix = Matrix()
                if (flip == 1) {
                    matrix.postScale(-1f, 1f)
                    matrix.postTranslate(bmp.width.toFloat(), 0f)
                }
                if (rotate != 0) {
                    matrix.postRotate(rotate.toFloat())
                }
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
            }

            writeWebp(bmp)
        } catch (_: Exception) {
            null
        }
    }

    fun addMessageToClipboardAsSticker(selectedObject: MessageObject, callback: Runnable?) {
        val path = ChatsHelper.getInstance(UserConfig.selectedAccount).getPathToMessage(selectedObject)
        if (path.isNullOrEmpty()) return

        Thread {
            try {
                val image = decodeBounded(path) ?: return@Thread
                val file = writeWebp(image) ?: return@Thread
                AndroidUtilities.runOnUIThread {
                    ChatsHelper.addFileToClipboard(file, callback)
                }
            } catch (_: Exception) {
            }
        }.start()
    }
}
