package com.joselegend.udl

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.Viewport
import kotlin.math.abs
import kotlin.math.max

/** Modern football UI palette (dark stadium theme) */
object Palette {
    val BG_DARK      = Color(0.06f, 0.09f, 0.13f, 1f) // #0F172A
    val SURFACE      = Color(0.12f, 0.16f, 0.22f, 1f) // #1E293B
    val SURFACE_HI   = Color(0.18f, 0.23f, 0.31f, 1f)
    val PITCH_GREEN  = Color(0.04f, 0.43f, 0.31f, 1f)
    val ACCENT_GOLD  = Color(0.96f, 0.62f, 0.04f, 1f)
    val ACCENT_GREEN = Color(0.13f, 0.77f, 0.37f, 1f)
    val DANGER_RED   = Color(0.94f, 0.27f, 0.27f, 1f)
    val TEXT_PRIMARY = Color(0.95f, 0.97f, 1f, 1f)
    val TEXT_MUTED   = Color(0.65f, 0.72f, 0.82f, 1f)
    val BORDER       = Color(1f, 1f, 1f, 0.12f)
    val SHADOW       = Color(0f, 0f, 0f, 0.35f)
}

class ScrollState {
    var offset = 0f
    var maxOffset = 0f
    var moved = false // true if user actually dragged (prevents accidental button taps)
    private var dragging = false
    private var lastY = 0f
    private var downY = 0f
    private var velocity = 0f

    fun touchDown(worldY: Float) {
        dragging = true
        lastY = worldY
        downY = worldY
        moved = false
        velocity = 0f
    }

    fun touchDragged(worldY: Float) {
        if (!dragging) return
        val dy = worldY - lastY
        if (abs(worldY - downY) > 8f) moved = true
        offset = (offset + dy).coerceIn(0f, maxOffset)
        velocity = dy * 8f
        lastY = worldY
    }

    fun touchUp() { dragging = false }

    fun update(delta: Float) {
        if (!dragging) {
            offset = (offset + velocity * delta).coerceIn(0f, maxOffset)
            velocity *= 0.90f
            if (abs(velocity) < 3f) velocity = 0f
        }
    }

    fun reset() { offset = 0f; velocity = 0f; dragging = false; moved = false }

    /** Call after content height is computed */
    fun updateMax(contentHeight: Float, viewportHeight: Float) {
        maxOffset = max(0f, contentHeight - viewportHeight)
        offset = offset.coerceIn(0f, maxOffset)
    }
}

object Ui {
    const val RADIUS_DEFAULT = 14f
    const val RADIUS_SMALL = 8f

    fun toWorld(vp: Viewport, sx: Int, sy: Int, out: Vector3): Vector3 {
        out.set(sx.toFloat(), sy.toFloat(), 0f)
        vp.unproject(out)
        return out
    }

    // ---------- Shape helpers ----------

    /** Draws a filled rounded rectangle using circles at corners (no stencil needed) */
    fun roundedRectFilled(
        shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float,
        radius: Float, color: Color
    ) {
        val r = radius.coerceAtMost(minOf(w, h) / 2f)
        shapes.color = color
        shapes.rect(x + r, y, w - 2 * r, h)
        shapes.rect(x, y + r, r, h - 2 * r)
        shapes.rect(x + w - r, y + r, r, h - 2 * r)
        // corners
        shapes.circle(x + r, y + r, r, 20)
        shapes.circle(x + w - r, y + r, r, 20)
        shapes.circle(x + r, y + h - r, r, 20)
        shapes.circle(x + w - r, y + h - r, r, 20)
    }

    /** Rounded rect with border by drawing outer in borderColor then inner inset */
    fun roundedRectBordered(
        shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float,
        radius: Float, fill: Color, border: Color = Palette.BORDER, borderWidth: Float = 2f
    ) {
        if (borderWidth > 0f && border.a > 0f) {
            roundedRectFilled(shapes, x, y, w, h, radius, border)
            roundedRectFilled(
                shapes, x + borderWidth, y + borderWidth,
                w - borderWidth * 2, h - borderWidth * 2,
                (radius - borderWidth).coerceAtLeast(0f), fill
            )
        } else {
            roundedRectFilled(shapes, x, y, w, h, radius, fill)
        }
    }

    /** Soft drop shadow approximation */
    fun shadow(
        shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float,
        radius: Float, alpha: Float = 0.35f
    ) {
        val c = Palette.SHADOW.cpy().apply { a = alpha }
        roundedRectFilled(shapes, x + 4f, y - 6f, w, h, radius, c)
    }

    // ---------- Text helpers ----------

    fun textWidth(font: BitmapFont, text: String): Float {
        val layout = GlyphLayout()
        layout.setText(font, text)
        return layout.width
    }

    fun fit(font: BitmapFont, text: String, maxWidth: Float): String {
        if (textWidth(font, text) <= maxWidth) return text
        var s = text
        while (s.length > 3) {
            if (textWidth(font, "$s..") <= maxWidth) break
            s = s.dropLast(1)
        }
        return "$s.."
    }

    fun drawCentered(
        batch: SpriteBatch, font: BitmapFont, layout: GlyphLayout,
        text: String, cx: Float, cy: Float, color: Color
    ) {
        font.color = color
        layout.setText(font, text)
        font.draw(batch, layout, cx - layout.width / 2f, cy + layout.height / 2f)
    }

    fun drawLeft(
        batch: SpriteBatch, font: BitmapFont, layout: GlyphLayout,
        text: String, x: Float, cy: Float, color: Color
    ) {
        font.color = color
        layout.setText(font, text)
        font.draw(batch, layout, x, cy + layout.height / 2f)
    }

    fun drawRight(
        batch: SpriteBatch, font: BitmapFont, layout: GlyphLayout,
        text: String, rightX: Float, cy: Float, color: Color
    ) {
        font.color = color
        layout.setText(font, text)
        font.draw(batch, layout, rightX - layout.width, cy + layout.height / 2f)
    }

    // ---------- High-level components ----------

    /**
     * Backward-compatible button.
     * IMPORTANT: call while `batch` is already begun (same as your old code).
     * `shapes` must NOT be begun by caller.
     */
    fun button(
        batch: SpriteBatch, shapes: ShapeRenderer, font: BitmapFont, layout: GlyphLayout,
        label: String, x: Float, y: Float, w: Float, h: Float,
        bg: Color, fg: Color = Palette.TEXT_PRIMARY,
        radius: Float = RADIUS_DEFAULT,
        border: Color = Palette.BORDER,
        pressed: Boolean = false,
        enabled: Boolean = true
    ) {
        val bgCol = when {
            !enabled -> Palette.SURFACE.cpy().lerp(Palette.BG_DARK, 0.4f)
            pressed -> bg.cpy().lerp(Color.BLACK, 0.22f)
            else -> bg
        }
        val yOff = if (pressed && enabled) -2f else 0f

        shapes.begin(ShapeRenderer.ShapeType.Filled)
        if (enabled) shadow(shapes, x, y, w, h, radius, 0.30f)
        roundedRectBordered(shapes, x, y + yOff, w, h, radius, bgCol, border, 2f)
        shapes.end()

        val fgCol = if (enabled) fg else Palette.TEXT_MUTED
        drawCentered(batch, font, layout, label, x + w / 2f, y + yOff + h / 2f, fgCol)
    }

    /** Modern card/panel with optional title */
    fun card(
        batch: SpriteBatch, shapes: ShapeRenderer, font: BitmapFont, layout: GlyphLayout,
        x: Float, y: Float, w: Float, h: Float,
        title: String? = null,
        fill: Color = Palette.SURFACE,
        radius: Float = 18f,
        border: Color = Palette.BORDER
    ) {
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        shadow(shapes, x, y, w, h, radius, 0.35f)
        roundedRectBordered(shapes, x, y, w, h, radius, fill, border, 2f)
        shapes.end()

        if (!title.isNullOrEmpty()) {
            drawLeft(batch, font, layout, title, x + 20f, y + h - 26f, Palette.TEXT_MUTED)
        }
    }

    /** Small colored pill (e.g., GK/DF/MF/FW or form badge) */
    fun pill(
        batch: SpriteBatch, shapes: ShapeRenderer, font: BitmapFont, layout: GlyphLayout,
        text: String, x: Float, y: Float, w: Float, h: Float,
        bg: Color, fg: Color = Color.WHITE
    ) {
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        roundedRectFilled(shapes, x, y, w, h, h / 2f, bg)
        shapes.end()
        drawCentered(batch, font, layout, text, x + w / 2f, y + h / 2f, fg)
    }

    /** Horizontal stat/progress bar */
    fun statBar(
        shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float,
        progress: Float, bg: Color = Palette.SURFACE_HI,
        fg: Color = Palette.ACCENT_GREEN
    ) {
        val p = progress.coerceIn(0f, 1f)
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        roundedRectFilled(shapes, x, y, w, h, h / 2f, bg)
        if (p > 0.01f) roundedRectFilled(shapes, x, y, w * p, h, h / 2f, fg)
        shapes.end()
    }

    /** Subtle pitch-style background */
    fun background(shapes: ShapeRenderer, w: Float, h: Float) {
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        shapes.color = Palette.BG_DARK
        shapes.rect(0f, 0f, w, h)
        shapes.end()
    }
}
