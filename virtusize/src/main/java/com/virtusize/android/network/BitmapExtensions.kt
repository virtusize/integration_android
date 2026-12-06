package com.virtusize.android.network

import android.graphics.Bitmap
import android.graphics.BitmapFactory

/**
 * Decodes a fully buffered image.
 *
 * [BitmapFactory.decodeStream] on a network stream returns null once the image is larger
 * than its internal rewind buffer, which left the in-page widget on the product-type placeholder.
 */
internal fun ByteArray.toBitmap(): Bitmap? {
    if (isEmpty()) return null
    val bounds =
        BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
    BitmapFactory.decodeByteArray(this, 0, size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val options =
        BitmapFactory.Options().apply {
            inSampleSize = imageSampleSize(bounds.outWidth, bounds.outHeight)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
    return BitmapFactory.decodeByteArray(this, 0, size, options)
}

private fun imageSampleSize(
    width: Int,
    height: Int,
): Int {
    var sample = 1
    while (width / sample > IMAGE_DECODE_TARGET_PX * 2 && height / sample > IMAGE_DECODE_TARGET_PX * 2) {
        sample *= 2
    }
    return sample
}

private const val IMAGE_DECODE_TARGET_PX = 256
