package me.magnum.melonds.domain.model

import android.net.Uri

/**
 * Configuration of the SD card that is exposed to DSi software.
 *
 * The SD card is backed by a FAT image. When no image is provided, an image is
 * automatically created inside the app's internal storage.
 */
data class DsiSdCardConfiguration(
    val enabled: Boolean,
    /**
     * An optional FAT image to be used as the SD card. When null, the image is
     * created in the app's internal storage.
     */
    val imageUri: Uri?,
    /**
     * Index of the desired image size. The actual sizes are defined by
     * [SIZE_OPTIONS_MB].
     */
    val sizeIndex: Int,
    val readOnly: Boolean,
    /**
     * An optional directory to keep in sync with the SD card contents.
     */
    val folderUri: Uri?,
) {
    companion object {
        val SIZE_OPTIONS_MB = intArrayOf(0, 256, 512, 1024, 2048, 4096)

        fun default(): DsiSdCardConfiguration {
            return DsiSdCardConfiguration(
                enabled = false,
                imageUri = null,
                sizeIndex = 2,
                readOnly = false,
                folderUri = null,
            )
        }
    }
}
