package com.torapp.ui.components

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.dp

/** A television or TV box, which is driven with a remote. */
fun isTelevision(context: Context): Boolean {
    val mode = context.getSystemService(UiModeManager::class.java)?.currentModeType
    return mode == Configuration.UI_MODE_TYPE_TELEVISION ||
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
}

// Stands out on both the light and the dark theme.
private val FocusColor = Color(0xFF9F7AEA)

/**
 * A bright border while this element, or something inside it, has focus, so a
 * remote or keyboard user can see where they are. Place it before `clickable`.
 */
fun Modifier.focusOutline(shape: Shape): Modifier = this then FocusOutlineElement(shape)

private data class FocusOutlineElement(val shape: Shape) : ModifierNodeElement<FocusOutlineNode>() {
    override fun create() = FocusOutlineNode(shape)

    override fun update(node: FocusOutlineNode) {
        node.shape = shape
        node.invalidateDraw()
    }
}

private class FocusOutlineNode(var shape: Shape) :
    Modifier.Node(),
    FocusEventModifierNode,
    DrawModifierNode {
    private var focused = false

    override fun onFocusEvent(focusState: FocusState) {
        if (focused != focusState.hasFocus) {
            focused = focusState.hasFocus
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (focused) {
            drawOutline(
                outline = shape.createOutline(size, layoutDirection, this),
                color = FocusColor,
                style = Stroke(width = 4.dp.toPx()),
            )
        }
    }
}
