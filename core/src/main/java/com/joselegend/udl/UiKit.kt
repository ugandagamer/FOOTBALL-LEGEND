package com.joselegend.udl

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.viewport.Viewport
import kotlin.math.abs

class ScrollState {
    var offset = 0f
    var maxOffset = 0f
    private var dragging = false
    private var lastY = 0f
    private var velocity = 0f

    fun touchDown(worldY: Float) {
        dragging = true
        lastY = worldY
        velocity = 0f
    }

    fun touchDragged(worldY: Float) {
        if (!dragging) return
        val dy = worldY - lastY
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

    fun reset() { offset = 0f; velocity = 0f; dragging = false }
}

object Ui {
    fun toWorld(vp: Viewport, sx: Int, sy: Int, out: Vector3): Vector3 {
        out.set(sx.toFloat(), sy.toFloat(), 0f)
        vp.unproject(out)
        return out
    }

    fun button(
        batch: SpriteBatch, shapes: ShapeRenderer, font: BitmapFont, layout: GlyphLayout,
        label: String, x: Float, y: Float, w: Float, h: Float,
        bg: Color, fg: Color = Color.WHITE
    ) {
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        shapes.setColor(bg)
        shapes.rect(x, y, w, h)
        shapes.end()

        shapes.begin(ShapeRenderer.ShapeType.Line)
        shapes.setColor(1f, 1f, 1f, 0.6f)
        shapes.rect(x, y, w, h)
        shapes.end()

        font.color = fg
        layout.setText(font, label)
        font.draw(batch, layout, x + w / 2f - layout.width / 2f, y + h / 2f + layout.height / 2f)
    }

    fun textWidth(font: BitmapFont, text: String): Float {
        var w = 0f
        for (c in text) w += font.data.getGlyph(c).xadvance
        return w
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
}
