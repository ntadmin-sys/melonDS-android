package me.magnum.melonds.domain.model

/**
 * Built-in skins for the on-screen buttons.
 *
 * [CUSTOM] uses images provided by the user through a skin directory. Individual
 * images are optional and any missing image falls back to the built-in drawable.
 */
enum class ButtonSkin {
    DEFAULT,
    CLASSIC,
    DARK,
    NEON,
    CUSTOM;

    companion object {
        fun fromPreference(value: String?): ButtonSkin {
            return entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: DEFAULT
        }
    }
}
