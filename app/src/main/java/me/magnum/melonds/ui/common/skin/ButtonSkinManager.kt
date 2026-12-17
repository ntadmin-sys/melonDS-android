package me.magnum.melonds.ui.common.skin

import android.content.Context
import android.content.SharedPreferences
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.Drawable
import android.widget.ImageView
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import androidx.preference.PreferenceManager
import me.magnum.melonds.domain.model.ButtonSkin

/**
 * Applies the user selected skin to the on-screen buttons.
 *
 * Built-in skins work by tinting the default button images. The custom skin loads
 * images from a directory chosen by the user, using a file name that matches the
 * button (for example, "button_l.png"). Missing images fall back to the default
 * drawable.
 */
object ButtonSkinManager {
    const val PREF_BUTTON_SKIN = "button_skin"
    const val PREF_BUTTON_SKIN_DIRECTORY = "button_skin_directory"
    const val PREF_BUTTON_SKIN_OPACITY = "button_skin_opacity"

    private const val DEFAULT_OPACITY = 100
    private val CUSTOM_IMAGE_EXTENSIONS = arrayOf("png", "webp", "jpg", "jpeg")

    fun apply(context: Context, imageView: ImageView, drawableRes: Int, skinName: String, variant: String? = null) {
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        val skin = ButtonSkin.fromPreference(preferences.getString(PREF_BUTTON_SKIN, ButtonSkin.DEFAULT.name.lowercase()))

        val customDrawable = if (skin == ButtonSkin.CUSTOM)
            loadCustomDrawable(context, preferences, skinName, variant)
        else
            null

        if (customDrawable != null)
            imageView.setImageDrawable(customDrawable)
        else if (drawableRes != -1)
            imageView.setImageResource(drawableRes)

        val tint = getSkinTint(skin)
        imageView.colorFilter = tint?.let { PorterDuffColorFilter(it, PorterDuff.Mode.MULTIPLY) }
        imageView.alpha = getOpacity(preferences) / 100f
    }

    private fun getOpacity(preferences: SharedPreferences): Int {
        return preferences.getInt(PREF_BUTTON_SKIN_OPACITY, DEFAULT_OPACITY).coerceIn(10, 100)
    }

    private fun getSkinTint(skin: ButtonSkin): Int? {
        return when (skin) {
            ButtonSkin.DEFAULT -> null
            ButtonSkin.CLASSIC -> 0xFFB0BEC5.toInt()
            ButtonSkin.DARK -> 0xFF263238.toInt()
            ButtonSkin.NEON -> 0xFF00E5FF.toInt()
            ButtonSkin.CUSTOM -> null
        }
    }

    private fun loadCustomDrawable(context: Context, preferences: SharedPreferences, skinName: String, variant: String?): Drawable? {
        val directoryUri = preferences.getStringSet(PREF_BUTTON_SKIN_DIRECTORY, null)?.firstOrNull() ?: return null
        val directory = runCatching {
            DocumentFile.fromTreeUri(context, directoryUri.toUri())
        }.getOrNull() ?: return null

        val baseName = if (variant != null) "${skinName}_$variant" else skinName
        val candidateNames = mutableListOf<String>()
        candidateNames.add(baseName)
        if (variant != null)
            candidateNames.add(skinName)

        for (name in candidateNames) {
            for (extension in CUSTOM_IMAGE_EXTENSIONS) {
                val file = runCatching {
                    directory.findFile("$name.$extension")
                }.getOrNull() ?: continue
                if (!file.isFile)
                    continue

                return runCatching {
                    context.contentResolver.openInputStream(file.uri)?.use { inputStream ->
                        Drawable.createFromStream(inputStream, file.name)
                    }
                }.getOrNull()
            }
        }

        return null
    }
}
