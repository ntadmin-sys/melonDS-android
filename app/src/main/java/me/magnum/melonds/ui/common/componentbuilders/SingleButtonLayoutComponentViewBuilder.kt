package me.magnum.melonds.ui.common.componentbuilders

import android.content.Context
import android.view.View
import android.widget.ImageView
import me.magnum.melonds.R
import me.magnum.melonds.domain.model.layout.LayoutComponent
import me.magnum.melonds.ui.common.LayoutComponentViewBuilder
import me.magnum.melonds.ui.common.skin.ButtonSkinManager

class SingleButtonLayoutComponentViewBuilder(private val layoutComponent: LayoutComponent) : LayoutComponentViewBuilder() {
    override fun build(context: Context): View {
        return ImageView(context).apply {
            ButtonSkinManager.apply(context, this, getInputDrawable(), getSkinName())
        }
    }

    override fun getAspectRatio() = 1f

    private fun getSkinName(): String {
        return when (layoutComponent) {
            LayoutComponent.BUTTON_L -> "button_l"
            LayoutComponent.BUTTON_R -> "button_r"
            LayoutComponent.BUTTON_START -> "button_start"
            LayoutComponent.BUTTON_SELECT -> "button_select"
            LayoutComponent.BUTTON_HINGE -> "button_hinge"
            LayoutComponent.BUTTON_PAUSE -> "button_pause"
            LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE -> "button_fast_forward"
            LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT -> "button_touch"
            LayoutComponent.BUTTON_RESET -> "button_reset"
            LayoutComponent.BUTTON_SWAP_SCREENS -> "button_swap_screens"
            LayoutComponent.BUTTON_QUICK_SAVE -> "button_quick_save"
            LayoutComponent.BUTTON_QUICK_LOAD -> "button_quick_load"
            LayoutComponent.BUTTON_REWIND -> "button_rewind"
            LayoutComponent.BUTTON_MICROPHONE_TOGGLE -> "button_microphone"
            else -> "button"
        }
    }

    private fun getInputDrawable(): Int {
        return when (layoutComponent) {
            LayoutComponent.BUTTON_L -> R.drawable.button_l
            LayoutComponent.BUTTON_R -> R.drawable.button_r
            LayoutComponent.BUTTON_START -> R.drawable.button_start
            LayoutComponent.BUTTON_SELECT -> R.drawable.button_select
            LayoutComponent.BUTTON_HINGE -> R.drawable.button_toggle_lid
            LayoutComponent.BUTTON_PAUSE -> R.drawable.button_pause
            LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE -> R.drawable.button_fast_forward
            LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT -> R.drawable.ic_touch_enabled
            LayoutComponent.BUTTON_RESET -> R.drawable.button_reset
            LayoutComponent.BUTTON_SWAP_SCREENS -> R.drawable.button_swap_screens
            LayoutComponent.BUTTON_QUICK_SAVE -> R.drawable.button_quick_save
            LayoutComponent.BUTTON_QUICK_LOAD -> R.drawable.button_quick_load
            LayoutComponent.BUTTON_REWIND -> R.drawable.button_rewind
            LayoutComponent.BUTTON_MICROPHONE_TOGGLE -> R.drawable.button_microphone
            else -> -1
        }
    }
}
