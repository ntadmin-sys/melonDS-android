package me.magnum.melonds.ui.emulator.input.view

import android.content.Context
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageView
import me.magnum.melonds.ui.common.skin.ButtonSkinManager

class ToggleableImageView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : AppCompatImageView(context, attrs) {

    var enabledDrawable: Int? = null
    var disabledDrawable: Int? = null
    var skinName: String? = null

    fun setToggleState(enabled: Boolean) {
        val drawable = if (enabled) enabledDrawable else disabledDrawable
        if (drawable != null) {
            if (skinName != null)
                ButtonSkinManager.apply(context, this, drawable, skinName!!, if (enabled) null else "disabled")
            else
                setImageResource(drawable)
        }
    }
}
