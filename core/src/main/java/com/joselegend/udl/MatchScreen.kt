package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.Screen
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.PerspectiveCamera
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.VertexAttributes.Usage
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.g3d.Environment
import com.badlogic.gdx.graphics.g3d.Material
import com.badlogic.gdx.graphics.g3d.Model
import com.badlogic.gdx.graphics.g3d.ModelBatch
import com.badlogic.gdx.graphics.g3d.ModelInstance
import com.badlogic.gdx.graphics.g3d.attributes.BlendingAttribute
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute
import com.badlogic.gdx.graphics.g3d.attributes.TextureAttribute
import com.badlogic.gdx.graphics.g3d.environment.DirectionalLight
import com.badlogic.gdx.graphics.g3d.loader.G3dModelLoader
import com.badlogic.gdx.graphics.g3d.utils.AnimationController
import com.badlogic.gdx.graphics.g3d.utils.ModelBuilder
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.UBJsonReader
import com.badlogic.gdx.utils.viewport.ExtendViewport
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

class Entity(
    val team: Int,
    var x: Float, var y: Float,
    var faceX: Float, var faceY: Float,
    val role: String,
    val baseX: Float, val baseY: Float,
    var number: Int, var name: String,
    var rating: Int = 75
) {
    val isGK: Boolean = role == "GK"
    val radius: Float = if (isGK) 26f else 22f
    var animPhase: Float = (number * 1.7f)
    var moveBlend: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var noControlTimer: Float = 0f
    var kickCooldown: Float = 0f
    var modelInstance: ModelInstance? = null
    var shadowInstance: ModelInstance? = null
    var animController: AnimationController? = null
    var currentClip: String = ""
    var isSkinned: Boolean = false
}

object Match3D {
    lateinit var modelBatch: ModelBatch
    lateinit var environment: Environment
    lateinit var pitchModel: Model
    lateinit var stadiumModel: Model
    lateinit var playerModel: Model
    var skinnedPlayerModel: Model? = null
    var pitchTexture: Texture? = null
    private var ownsPitchTexture = false
    lateinit var ballModel: Model
    lateinit var shadowModel: Model
    lateinit var pointerModel: Model
    lateinit var netModel: Model
    lateinit var trailModel: Model
    lateinit var ringModel: Model
    val crowdInstances = mutableListOf<ModelInstance>()
    private val crowdModels = mutableListOf<Model>()
    var initialized = false

    private val ATTRS: Long =
        Usage.Position.toLong() or Usage.Normal.toLong() or Usage.TextureCoordinates.toLong()

    private val CROWD_COLS = listOf(
        Color(0.92f, 0.22f, 0.22f, 1f), Color(0.96f, 0.90f, 0.80f, 1f),
        Color(0.22f, 0.48f, 0.95f, 1f), Color(0.96f, 0.85f, 0.20f, 1f),
        Color(0.22f, 0.78f, 0.34f, 1f), Color(0.90f, 0.45f, 0.15f, 1f),
        Color(0.85f, 0.30f, 0.75f, 1f), Color(0.95f, 0.95f, 1f, 1f)
    )

    fun ensureInit() {
        if (initialized) return
        initialized = true

        modelBatch = ModelBatch()
        environment = Environment()
        environment.set(ColorAttribute.createAmbient(Color(0.64f, 0.64f, 0.66f, 1f)))

        val sun = DirectionalLight()
        sun.color.set(1f, 0.98f, 0.94f, 1f)
        sun.direction.set(-0.42f, -1f, -0.50f).nor()
        environment.add(sun)

        pitchTexture = loadOrGeneratePitchTexture()
        pitchModel = buildPitchModel()
        stadiumModel = buildStadiumModel()
        playerModel = buildPlayerModel()
        skinnedPlayerModel = tryLoadSkinnedPlayerModel()
        ballModel = buildBallModel()
        shadowModel = buildShadowModel()
        pointerModel = buildPointerModel()
        netModel = buildNetModel()
        trailModel = buildTrailModel()
        ringModel = buildRingModel()

        crowdModels.clear()
        crowdInstances.clear()
        val sections = 8
        val totalW = 128f
        val sw = totalW / sections
        for (i in 0 until sections) {
            val m = buildCrowdSectionModel(-64f + i * sw, -64f + (i + 1) * sw, 12345 + i * 777)
            crowdModels.add(m)
            crowdInstances.add(ModelInstance(m))
        }
    }

    private fun tryLoadSkinnedPlayerModel(): Model? {
        val fh = Gdx.files.internal("models/player_skinned.g3db")
        if (!fh.exists()) return null
        return try {
            G3dModelLoader(UBJsonReader()).loadModel(fh)
        } catch (t: Throwable) {
            Gdx.app.log("Match3D", "Skinned player fallback: ${t.message}")
            null
        }
    }

    private fun loadOrGeneratePitchTexture(): Texture {
        val fh = Gdx.files.internal("textures/pitch_stripes.png")
        if (fh.exists()) {
            ownsPitchTexture = true
            return Texture(fh, true).apply {
                setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear)
                setWrap(Texture.TextureWrap.Repeat, Texture.TextureWrap.ClampToEdge)
            }
        }
        val pm = Pixmap(128, 64, Pixmap.Format.RGBA8888)
        val stripes = 14
        val sw = pm.width / stripes
        for (i in 0 until stripes) {
            if (i % 2 == 0) pm.setColor(0.09f, 0.38f, 0.12f, 1f)
            else pm.setColor(0.18f, 0.55f, 0.20f, 1f)
            pm.fillRectangle(i * sw, 0, sw, pm.height)
        }
        ownsPitchTexture = true
        val tex = Texture(pm, true).apply {
            setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear)
            setWrap(Texture.TextureWrap.ClampToEdge, Texture.TextureWrap.ClampToEdge)
        }
        pm.dispose()
        return tex
    }

    fun dispose() {
        if (!initialized) return
        modelBatch.dispose()
        pitchModel.dispose()
        stadiumModel.dispose()
        playerModel.dispose()
        skinnedPlayerModel?.dispose()
        ballModel.dispose()
        shadowModel.dispose()
        pointerModel.dispose()
        netModel.dispose()
        trailModel.dispose()
        ringModel.dispose()
        crowdModels.forEach { it.dispose() }
        crowdModels.clear()
        crowdInstances.clear()
        if (ownsPitchTexture) pitchTexture?.dispose()
        pitchTexture = null
        skinnedPlayerModel = null
        initialized = false
    }

    private fun buildPitchModel(): Model {
        val grassAttr = pitchTexture?.let { TextureAttribute.createDiffuse(it) }
            ?: ColorAttribute.createDiffuse(Color(0.12f, 0.44f, 0.15f, 1f))
        val matGrassDark = Material("grass_dark", grassAttr)
        val matGrassLight = Material("grass_light", ColorAttribute.createDiffuse(Color(0.18f, 0.55f, 0.20f, 1f)))
        val matApron = Material("apron", ColorAttribute.createDiffuse(Color(0.10f, 0.13f, 0.18f, 1f)))
        val matLine = Material("line", ColorAttribute.createDiffuse(Color(1f, 1f, 1f, 1f)))
        val matGoal = Material("goal", ColorAttribute.createDiffuse(Color.WHITE))

        val mb = ModelBuilder()
        mb.begin()

        val apronPb = mb.part("apron", GL20.GL_TRIANGLES, ATTRS, matApron)
        apronPb.setVertexTransform(Matrix4().translate(0f, -0.20f, 0f))
        apronPb.box(122f, 0.20f, 82f)

        val basePb = mb.part("base_grass", GL20.GL_TRIANGLES, ATTRS, matGrassDark)
        basePb.setVertexTransform(Matrix4().translate(0f, -0.10f, 0f))
        basePb.box(105f, 0.20f, 68f)

        val stripes = 14
        val sw = 105f / stripes
        val stripeLightPb = mb.part("stripe_light", GL20.GL_TRIANGLES, ATTRS, matGrassLight)
        for (i in 0 until stripes step 2) {
            val cx = -52.5f + sw * i + sw / 2f
            stripeLightPb.setVertexTransform(Matrix4().translate(cx, 0.025f, 0f))
            stripeLightPb.box(sw, 0.03f, 68f)
        }

        val linePb = mb.part("lines", GL20.GL_TRIANGLES, ATTRS, matLine)
        fun lineBox(w: Float, h: Float, d: Float, x: Float, y: Float, z: Float) {
            linePb.setVertexTransform(Matrix4().translate(x, y, z))
            linePb.box(w, h, d)
        }

        lineBox(105f, 0.03f, 0.26f, 0f, 0.06f, -34f)
        lineBox(105f, 0.03f, 0.26f, 0f, 0.06f, 34f)
        lineBox(0.26f, 0.03f, 68f, -52.5f, 0.06f, 0f)
        lineBox(0.26f, 0.03f, 68f, 52.5f, 0.06f, 0f)
        lineBox(0.26f, 0.03f, 68f, 0f, 0.06f, 0f)

        val circleR = 9.15f
        val segs = 72
        for (i in 0 until segs) {
            val a = i * (MathUtils.PI2 / segs)
            val px = cos(a) * circleR
            val pz = sin(a) * circleR
            val deg = a * MathUtils.radiansToDegrees + 90f
            linePb.setVertexTransform(Matrix4().translate(px, 0.06f, pz).rotate(Vector3.Y, deg))
            linePb.box(1.05f, 0.03f, 0.26f)
        }
        lineBox(0.65f, 0.03f, 0.65f, 0f, 0.06f, 0f)

        val penW = 16.5f
        val penH = 40.3f
        for (side in listOf(-1f, 1f)) {
            val goalLineX = side * 52.5f
            val frontX = side * (52.5f - penW)
            lineBox(0.26f, 0.03f, penH, frontX, 0.06f, 0f)
            val midX = (goalLineX + frontX) / 2f
            lineBox(penW, 0.03f, 0.26f, midX, 0.06f, -penH / 2f)
            lineBox(penW, 0.03f, 0.26f, midX, 0.06f, penH / 2f)
            lineBox(0.55f, 0.03f, 0.55f, side * (52.5f - 11f), 0.06f, 0f)
        }

        for (side in listOf(-1f, 1f)) {
            val spotX = side * (52.5f - 11f)
            val r2 = 9.15f
            val start = if (side > 0f) 2.2143f else -0.9256f
            val end = if (side > 0f) 4.0689f else 0.9256f
            val steps = 14
            for (i in 0 until steps) {
                val a = start + (i + 0.5f) * (end - start) / steps
                val px = spotX + cos(a) * r2
                val pz = sin(a) * r2
                val deg = a * MathUtils.radiansToDegrees + 90f
                linePb.setVertexTransform(Matrix4().translate(px, 0.06f, pz).rotate(Vector3.Y, deg))
                linePb.box(1.30f, 0.03f, 0.26f)
            }
        }

        val cornerR = 1.0f
        val cornerSteps = 7
        for (sx in listOf(-1f, 1f)) {
            for (sz in listOf(-1f, 1f)) {
                for (i in 0 until cornerSteps) {
                    val a = (i + 0.5f) * (PI / 2f) / cornerSteps
                    val px = sx * 52.5f - sx * cornerR * cos(a).toFloat()
                    val pz = sz * 34f - sz * cornerR * sin(a).toFloat()
                    linePb.setVertexTransform(Matrix4().translate(px, 0.06f, pz))
                    linePb.box(0.20f, 0.03f, 0.20f)
                }
            }
        }

        val gaW = 5.5f
        val gaH = 18.32f
        for (side in listOf(-1f, 1f)) {
            val goalLineX = side * 52.5f
            val frontX = side * (52.5f - gaW)
            lineBox(0.26f, 0.03f, gaH, frontX, 0.06f, 0f)
            val midX = (goalLineX + frontX) / 2f
            lineBox(gaW, 0.03f, 0.26f, midX, 0.06f, -gaH / 2f)
            lineBox(gaW, 0.03f, 0.26f, midX, 0.06f, gaH / 2f)
        }

        val goalPb = mb.part("goal_frames", GL20.GL_TRIANGLES, ATTRS, matGoal)
        val postH = 2.44f
        val goalHalfW = 3.66f
        for (side in listOf(-1f, 1f)) {
            val gx = side * 52.5f
            val backX = gx + side * 1.8f
            goalPb.setVertexTransform(Matrix4().translate(gx, postH / 2f, -goalHalfW)); goalPb.box(0.18f, postH, 0.18f)
            goalPb.setVertexTransform(Matrix4().translate(gx, postH / 2f, goalHalfW)); goalPb.box(0.18f, postH, 0.18f)
            goalPb.setVertexTransform(Matrix4().translate(gx, postH, 0f)); goalPb.box(0.18f, 0.18f, goalHalfW * 2f)
            goalPb.setVertexTransform(Matrix4().translate(backX, postH / 2f, -goalHalfW)); goalPb.box(0.12f, postH, 0.12f)
            goalPb.setVertexTransform(Matrix4().translate(backX, postH / 2f, goalHalfW)); goalPb.box(0.12f, postH, 0.12f)
            goalPb.setVertexTransform(Matrix4().translate(backX, 0.08f, 0f)); goalPb.box(0.12f, 0.12f, goalHalfW * 2f)
        }

        return mb.end()
    }

    private fun buildNetModel(): Model {
        val matNet = Material("net", ColorAttribute.createDiffuse(Color.WHITE), BlendingAttribute(0.35f))
        val mb = ModelBuilder()
        mb.begin()

        val backPb = mb.part("net_back", GL20.GL_TRIANGLES, ATTRS, matNet)
        backPb.setVertexTransform(Matrix4().translate(1.8f, 1.22f, 0f))
        backPb.box(0.05f, 2.44f, 7.32f)

        val topPb = mb.part("net_top", GL20.GL_TRIANGLES, ATTRS, matNet)
        topPb.setVertexTransform(Matrix4().translate(0.9f, 2.44f, 0f))
        topPb.box(1.8f, 0.05f, 7.32f)

        val sidePb = mb.part("net_sides", GL20.GL_TRIANGLES, ATTRS, matNet)
        sidePb.setVertexTransform(Matrix4().translate(0.9f, 1.22f, -3.66f))
        sidePb.box(1.8f, 2.44f, 0.05f)
        sidePb.setVertexTransform(Matrix4().translate(0.9f, 1.22f, 3.66f))
        sidePb.box(1.8f, 2.44f, 0.05f)

        return mb.end()
    }

    private fun buildTrailModel(): Model {
        val mat = Material("trail", ColorAttribute.createDiffuse(Color.WHITE), BlendingAttribute(0.40f))
        val mb = ModelBuilder()
        mb.begin()
        val pb = mb.part("trail", GL20.GL_TRIANGLES, ATTRS, mat)
        pb.sphere(0.55f, 0.55f, 0.55f, 10, 8)
        return mb.end()
    }

    private fun buildRingModel(): Model {
        val mat = Material("ring", ColorAttribute.createDiffuse(Color.WHITE), BlendingAttribute(0.78f))
        val mb = ModelBuilder()
        mb.begin()
        val pb = mb.part("ring", GL20.GL_TRIANGLES, ATTRS, mat)
        val segs = 32
        val r = 1.55f
        for (i in 0 until segs) {
            val a = i * (MathUtils.PI2 / segs)
            val x = cos(a) * r
            val z = sin(a) * r
            pb.setVertexTransform(Matrix4().translate(x, 0.09f, z))
            pb.box(0.28f, 0.04f, 0.14f)
        }
        return mb.end()
    }

    private fun buildStadiumModel(): Model {
        val matStand = Material("stand", ColorAttribute.createDiffuse(Color(0.13f, 0.15f, 0.21f, 1f)))
        val matRoof = Material("roof", ColorAttribute.createDiffuse(Color(0.06f, 0.08f, 0.12f, 1f)))
        val matTunnel = Material("tunnel", ColorAttribute.createDiffuse(Color(0.03f, 0.03f, 0.05f, 1f)))
        val matPole = Material("pole", ColorAttribute.createDiffuse(Color(0.18f, 0.20f, 0.26f, 1f)))
        val matLamp = Material(
            "lamp",
            ColorAttribute.createDiffuse(Color(1f, 0.97f, 0.86f, 1f)),
            ColorAttribute.createEmissive(Color(1f, 0.96f, 0.80f, 1f))
        )

        val mb = ModelBuilder()
        mb.begin()

        val standPb = mb.part("stands", GL20.GL_TRIANGLES, ATTRS, matStand)
        val tierZ = listOf(-38f, -43.5f, -49f, -54.5f)
        val tierY = listOf(2.2f, 5.0f, 7.8f, 10.6f)
        for (i in tierZ.indices) {
            standPb.setVertexTransform(Matrix4().translate(0f, tierY[i] / 2f, tierZ[i]))
            standPb.box(135f, tierY[i], 5.5f)
        }
        standPb.setVertexTransform(Matrix4().translate(0f, 8f, -60f)); standPb.box(145f, 16f, 4f)
        standPb.setVertexTransform(Matrix4().translate(-64f, 6.5f, -10f)); standPb.box(4f, 13f, 64f)
        standPb.setVertexTransform(Matrix4().translate(64f, 6.5f, -10f)); standPb.box(4f, 13f, 64f)

        val tunnelPb = mb.part("tunnel", GL20.GL_TRIANGLES, ATTRS, matTunnel)
        tunnelPb.setVertexTransform(Matrix4().translate(0f, 3f, -36.8f))
        tunnelPb.box(7f, 6f, 3.5f)

        val roofPb = mb.part("roof", GL20.GL_TRIANGLES, ATTRS, matRoof)
        roofPb.setVertexTransform(Matrix4().translate(0f, 16.5f, -48f))
        roofPb.box(145f, 1.0f, 30f)
        roofPb.setVertexTransform(Matrix4().translate(0f, 16.0f, -32.8f))
        roofPb.box(145f, 1.4f, 0.8f)

        val lampPb = mb.part("lamps", GL20.GL_TRIANGLES, ATTRS, matLamp)
        lampPb.setVertexTransform(Matrix4().translate(0f, 16.05f, -33.2f))
        lampPb.box(146f, 0.32f, 0.32f)
        for (i in 0 until 12) {
            val lx = -60f + i * (120f / 11f)
            lampPb.setVertexTransform(Matrix4().translate(lx, 15.65f, -35.0f))
            lampPb.box(8f, 0.30f, 1.6f)
        }

        val polePb = mb.part("poles", GL20.GL_TRIANGLES, ATTRS, matPole)
        fun tower(tx: Float, tz: Float) {
            polePb.setVertexTransform(Matrix4().translate(tx, 13f, tz))
            polePb.box(1.6f, 26f, 1.6f)
            val yaw = MathUtils.atan2(-tx, -tz) * MathUtils.radiansToDegrees
            lampPb.setVertexTransform(Matrix4().translate(tx, 26.6f, tz).rotate(Vector3.Y, yaw))
            lampPb.box(11f, 4.6f, 0.9f)
        }
        tower(-76f, -58f)
        tower(76f, -58f)
        tower(-76f, 6f)
        tower(76f, 6f)

        val matAd1 = Material("ad1", ColorAttribute.createDiffuse(Color(0.95f, 0.97f, 1f, 1f)))
        val matAd2 = Material("ad2", ColorAttribute.createDiffuse(Color(0.10f, 0.62f, 0.28f, 1f)))
        val matAd3 = Material("ad3", ColorAttribute.createDiffuse(Color(0.12f, 0.40f, 0.85f, 1f)))
        val ad1Pb = mb.part("ad1", GL20.GL_TRIANGLES, ATTRS, matAd1)
        ad1Pb.setVertexTransform(Matrix4().translate(0f, 0.75f, -35.6f))
        ad1Pb.box(105f, 1.2f, 0.25f)
        val ad2Pb = mb.part("ad2", GL20.GL_TRIANGLES, ATTRS, matAd2)
        ad2Pb.setVertexTransform(Matrix4().translate(-26f, 0.80f, -35.45f)); ad2Pb.box(30f, 1.0f, 0.12f)
        ad2Pb.setVertexTransform(Matrix4().translate(28f, 0.80f, -35.45f)); ad2Pb.box(28f, 1.0f, 0.12f)
        val ad3Pb = mb.part("ad3", GL20.GL_TRIANGLES, ATTRS, matAd3)
        ad3Pb.setVertexTransform(Matrix4().translate(0f, 0.80f, -35.45f)); ad3Pb.box(20f, 1.0f, 0.12f)

        return mb.end()
    }

    private fun buildCrowdSectionModel(xStart: Float, xEnd: Float, seed: Int): Model {
        val crowdMats = CROWD_COLS.mapIndexed { i, c -> Material("crowd_$i", ColorAttribute.createDiffuse(c)) }
        val mb = ModelBuilder()
        mb.begin()

        val builders = crowdMats.map { mat ->
            mb.part("crowd_${mat.id}", GL20.GL_TRIANGLES, ATTRS, mat)
        }

        val tierZ = listOf(-38f, -43.5f, -49f, -54.5f)
        val tierY = listOf(2.2f, 5.0f, 7.8f, 10.6f)

        var rnd = seed
        fun nextRand(): Int {
            rnd = (rnd * 1103515245 + 12345) and 0x7fffffff
            return rnd
        }

        for (t in tierZ.indices) {
            val baseZ = tierZ[t]
            val baseY = tierY[t] + 0.50f
            for (row in 0 until 3) {
                var x = xStart + 0.55f
                while (x <= xEnd - 0.55f) {
                    val zJitter = ((nextRand() % 100) / 100f - 0.5f) * 0.9f
                    val zPos = baseZ - 1.55f + row * 1.65f + zJitter
                    val pb = builders[nextRand() % builders.size]
                    val h = 0.86f + (nextRand() % 100) / 100f * 0.22f
                    pb.setVertexTransform(Matrix4().translate(x, baseY + (h - 0.95f) * 0.5f, zPos))
                    pb.box(0.95f, h, 0.95f)
                    x += 1.15f
                }
            }
        }

        return mb.end()
    }

    private fun buildPlayerModel(): Model {
        val matJersey = Material("jersey", ColorAttribute.createDiffuse(Color.WHITE))
        val matTrim = Material("trim", ColorAttribute.createDiffuse(Color(0.95f, 0.96f, 0.98f, 1f)))
        val matShorts = Material("shorts", ColorAttribute.createDiffuse(Color.WHITE))
        val matSkin = Material("skin", ColorAttribute.createDiffuse(Color(0.80f, 0.60f, 0.45f, 1f)))
        val matHair = Material("hair", ColorAttribute.createDiffuse(Color(0.08f, 0.05f, 0.03f, 1f)))
        val matSocks = Material("socks", ColorAttribute.createDiffuse(Color.WHITE))
        val matBoots = Material("boots", ColorAttribute.createDiffuse(Color(0.06f, 0.06f, 0.08f, 1f)))
        val matGlove = Material("glove", ColorAttribute.createDiffuse(Color(0.98f, 0.88f, 0.18f, 1f)))

        val mb = ModelBuilder()
        mb.begin()

        val torsoPb = mb.part("torso", GL20.GL_TRIANGLES, ATTRS, matJersey)
        torsoPb.setVertexTransform(Matrix4().translate(0f, 1.31f, 0f))
        torsoPb.cylinder(0.49f, 0.60f, 0.31f, 16)

        val trimPb = mb.part("trim", GL20.GL_TRIANGLES, ATTRS, matTrim)
        trimPb.setVertexTransform(Matrix4().translate(0f, 1.60f, 0f))
        trimPb.cylinder(0.34f, 0.07f, 0.34f, 14)
        trimPb.setVertexTransform(Matrix4().translate(-0.25f, 1.31f, 0f))
        trimPb.box(0.04f, 0.56f, 0.12f)
        trimPb.setVertexTransform(Matrix4().translate(0.25f, 1.31f, 0f))
        trimPb.box(0.04f, 0.56f, 0.12f)

        val shoulderPb = mb.part("shoulders", GL20.GL_TRIANGLES, ATTRS, matJersey)
        shoulderPb.setVertexTransform(Matrix4().translate(0f, 1.54f, 0f))
        shoulderPb.sphere(0.66f, 0.27f, 0.36f, 14, 10)

        val shortsPb = mb.part("shorts", GL20.GL_TRIANGLES, ATTRS, matShorts)
        shortsPb.setVertexTransform(Matrix4().translate(0f, 0.94f, 0f))
        shortsPb.cylinder(0.53f, 0.31f, 0.36f, 16)

        val headPb = mb.part("head", GL20.GL_TRIANGLES, ATTRS, matSkin)
        headPb.setVertexTransform(Matrix4().translate(0f, 1.94f, 0f))
        headPb.sphere(0.29f, 0.33f, 0.29f, 16, 12)

        val neckPb = mb.part("neck", GL20.GL_TRIANGLES, ATTRS, matSkin)
        neckPb.setVertexTransform(Matrix4().translate(0f, 1.71f, 0f))
        neckPb.cylinder(0.14f, 0.14f, 0.14f, 10)

        val hairPb = mb.part("hair", GL20.GL_TRIANGLES, ATTRS, matHair)
        hairPb.setVertexTransform(Matrix4().translate(0f, 2.065f, -0.02f))
        hairPb.sphere(0.305f, 0.18f, 0.32f, 14, 10)

        val lLegPb = mb.part("leftLeg", GL20.GL_TRIANGLES, ATTRS, matSocks)
        lLegPb.setVertexTransform(Matrix4().translate(0f, -0.36f, 0f))
        lLegPb.cylinder(0.18f, 0.72f, 0.18f, 12)

        val rLegPb = mb.part("rightLeg", GL20.GL_TRIANGLES, ATTRS, matSocks)
        rLegPb.setVertexTransform(Matrix4().translate(0f, -0.36f, 0f))
        rLegPb.cylinder(0.18f, 0.72f, 0.18f, 12)

        val lBootPb = mb.part("leftBoot", GL20.GL_TRIANGLES, ATTRS, matBoots)
        lBootPb.sphere(0.21f, 0.14f, 0.38f, 12, 8)

        val rBootPb = mb.part("rightBoot", GL20.GL_TRIANGLES, ATTRS, matBoots)
        rBootPb.sphere(0.21f, 0.14f, 0.38f, 12, 8)

        val lArmPb = mb.part("leftArm", GL20.GL_TRIANGLES, ATTRS, matJersey)
        lArmPb.setVertexTransform(Matrix4().translate(0f, -0.18f, 0f))
        lArmPb.cylinder(0.135f, 0.36f, 0.135f, 10)

        val rArmPb = mb.part("rightArm", GL20.GL_TRIANGLES, ATTRS, matJersey)
        rArmPb.setVertexTransform(Matrix4().translate(0f, -0.18f, 0f))
        rArmPb.cylinder(0.135f, 0.36f, 0.135f, 10)

        val lGlovePb = mb.part("leftGlove", GL20.GL_TRIANGLES, ATTRS, matGlove)
        lGlovePb.sphere(0.13f, 0.14f, 0.13f, 10, 8)

        val rGlovePb = mb.part("rightGlove", GL20.GL_TRIANGLES, ATTRS, matGlove)
        rGlovePb.sphere(0.13f, 0.14f, 0.13f, 10, 8)

        return mb.end()
    }

    private fun buildBallModel(): Model {
        val matWhite = Material("ball_white", ColorAttribute.createDiffuse(Color.WHITE))
        val matBlack = Material("ball_black", ColorAttribute.createDiffuse(Color(0.07f, 0.07f, 0.09f, 1f)))
        val mb = ModelBuilder()
        mb.begin()

        val whitePb = mb.part("ball_white", GL20.GL_TRIANGLES, ATTRS, matWhite)
        whitePb.sphere(0.72f, 0.72f, 0.72f, 18, 18)

        val blackPb = mb.part("ball_black", GL20.GL_TRIANGLES, ATTRS, matBlack)
        val dirs = listOf(
            Vector3(1f, 0f, 0f), Vector3(-1f, 0f, 0f),
            Vector3(0f, 1f, 0f), Vector3(0f, -1f, 0f),
            Vector3(0f, 0f, 1f), Vector3(0f, 0f, -1f)
        )
        for (d in dirs) {
            blackPb.setVertexTransform(Matrix4().translate(d.x * 0.30f, d.y * 0.30f, d.z * 0.30f))
            blackPb.box(0.18f, 0.18f, 0.18f)
        }
        return mb.end()
    }

    private fun buildShadowModel(): Model {
        val mat = Material("shadow", ColorAttribute.createDiffuse(Color(0.02f, 0.12f, 0.04f, 1f)))
        val mb = ModelBuilder()
        mb.begin()
        val pb = mb.part("shadow", GL20.GL_TRIANGLES, ATTRS, mat)
        pb.sphere(1.4f, 0.03f, 1.4f, 16, 8)
        return mb.end()
    }

    private fun buildPointerModel(): Model {
        val mat = Material("pointer", ColorAttribute.createDiffuse(Color(0.12f, 0.95f, 0.38f, 1f)))
        val mb = ModelBuilder()
        mb.begin()
        val pb = mb.part("pointer", GL20.GL_TRIANGLES, ATTRS, mat)
        pb.sphere(0.45f, 0.65f, 0.45f, 12, 12)
        return mb.end()
    }
}

class MatchScreen(private val game: UdlGame) : Screen {
    private data class SubRecord(val minute: Int, val playerOut: String, val playerIn: String)
    private data class SubBanner(
        val teamShort: String,
        val playerOut: String,
        val playerIn: String,
        var timer: Float = 3.8f
    )
    private data class LiveMatchInfo(
        val homeTeam: Team,
        val awayTeam: Team,
        val homeScore: Int,
        val awayScore: Int,
        val minute: Int,
        val homePoss: Int,
        val awayPoss: Int,
        val homeShots: Int,
        val awayShots: Int,
        val scorers: List<String>
    )

    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val p3 = Vector3()
    private val proj2d = Vector3()

    private val cam3d = PerspectiveCamera(22f, 1280f, 720f).apply {
        near = 0.5f
        far = 340f
        position.set(0f, 75f, 110f)
        lookAt(0f, 0.4f, 2f)
        update()
    }

    private var fieldLeft = 40f
    private var fieldRight = 1240f
    private var fieldBottom = 40f
    private var fieldTop = 680f
    private var centerX = 640f
    private var centerY = 360f
    private var goalTop = 460f
    private var goalBottom = 260f
    private var fieldW = 1200f
    private var fieldH = 640f

    private val entities = mutableListOf<Entity>()
    private var ballX = 640f
    private var ballY = 360f
    private var ballVX = 0f
    private var ballVY = 0f
    private var ballZ = 0f
    private var ballVZ = 0f
    private val ballR = 14f

    private var ballSpinDeg = 0f
    private val ballSpinAxis = Vector3(0f, 0f, 1f)

    private var possessor: Entity? = null

    private var joyPointer = -1
    private var joyCenterX = 195f
    private var joyCenterY = 170f
    private val joyOuterR = 104f
    private val joyKnobR = 42f
    private var joyVectorX = 0f
    private var joyVectorY = 0f
    private var joyActive = false

    private var btnAPointer = -1
    private var btnBPointer = -1
    private var btnCPointer = -1
    private var btnSPointer = -1
    private var btnTPointer = -1
    private var btnOPointer = -1
    private var shootCharging = false
    private var shootCharge = 0f

    private var btnAX = 1152f; private var btnAY = 122f; private val btnAR = 82f
    private var btnBX = 988f; private var btnBY = 116f; private val btnBR = 54f
    private var btnCX = 1120f; private var btnCY = 296f; private val btnCR = 54f
    private var btnSX = 848f; private var btnSY = 326f; private val btnSR = 44f
    private var btnTX = 852f; private var btnTY = 158f; private val btnTR = 46f
    private var btnOX = 954f; private var btnOY = 288f; private val btnOR = 48f

    private val pauseRect = Rectangle()
    private val boostRect = Rectangle()
    private val aiHelpRect = Rectangle()
    private var aiHelpEnabled = false
    private var speedBoost = false
    private var stamina = 100f

    private var paused = false
    private val pauseResumeRect = Rectangle()
    private val pauseExitRect = Rectangle()
    private val pauseStarterRects = mutableListOf<Rectangle>()
    private val pauseBenchRects = mutableListOf<Rectangle>()

    private var manualIndex = -1
    private var manualTimer = 0f

    private var slideTimer = 0f
    private var slideCooldown = 0f
    private var slideDirX = 1f
    private var slideDirY = 0f

    private var gkDiveTimer = 0f
    private val gkDiveDuration = 0.55f
    private var gkDiveTeam = -1
    private var gkDiveDir = 0f
    private var gkDiveTargetY = 0f

    private var saveBannerTimer = 0f
    private val saveBannerDuration = 1.15f
    private var saveBannerKeeper = ""
    private var saveBannerTeam = -1

    private var oneTwoTimer = 0f
    private var oneTwoDelay = 0f
    private var oneTwoRunner: Entity? = null
    private var oneTwoReceiver: Entity? = null

    private var playerScore = 0
    private var opponentScore = 0
    private var timeLeft = 90f
    private var totalSeconds = 90f
    private var resetTimer = 0f
    private var gameOver = false
    private var initialized = false

    private var homeFlipped = false
    private var halftimeDone = false
    private var halftimePaused = false
    private val continueHalfRect = Rectangle()
    private val liveMatchRects = mutableListOf<Rectangle>()
    private val liveMatches = mutableListOf<LiveMatchInfo>()
    private var selectedLiveMatch = -1
    private val gameOverContinueRect = Rectangle()

    private var aiSpeedMul = 1f
    private var aiReactMul = 1f

    private var camFollowX = 0f
    private var camFollowZ = 0f
    private var camZoom = 0f
    private var crowdTime = 0f

    private var netRippleTimer = 0f
    private var netRippleSideRight = true
    private var goalSideRight = true

    private val trail = mutableListOf<Vector3>()
    private val trailInstances = mutableListOf<ModelInstance>()

    private var perfAccumTime = 0f
    private var perfFrames = 0
    private var smoothedFps = 60f
    private var smoothedFrameMs = 16.6f
    private var lastRenderCalls = 0
    private val kitMaterialCache = HashMap<String, Material>()

    private val goals = mutableListOf<GoalEvent>()
    private var homeShots = 0
    private var awayShots = 0
    private var homePossessionTime = 0f
    private var awayPossessionTime = 0f
    private var lastKickerName = ""
    private var lastKickerTeam = 0

    private val benchPlayers = mutableListOf<Player>()
    private val subHistory = mutableListOf<SubRecord>()
    private val subBanners = ArrayDeque<SubBanner>()
    private var selectedOutEntityIndex = -1
    private val MAX_SUBS = 5
    private var autoSubDone = false
    private var aiSubCooldown = 26f
    private var aiSubCountHome = 0
    private var aiSubCountAway = 0

    private lateinit var pitchInstance: ModelInstance
    private lateinit var stadiumInstance: ModelInstance
    private lateinit var ballInstance: ModelInstance
    private lateinit var ballShadowInstance: ModelInstance
    private lateinit var pointerInstance: ModelInstance
    private lateinit var leftNetInstance: ModelInstance
    private lateinit var rightNetInstance: ModelInstance
    private lateinit var ctrlRingInstance: ModelInstance
    private lateinit var possRingInstance: ModelInstance

    private val homeTeam: Team get() = game.playerTeam ?: Db.allTeams().first()
    private val awayTeam: Team get() = game.opponentTeam ?: Db.allTeams().last()
    private val homeColor: Color get() = homeTeam.primary
    private val awayColor: Color get() = resolveAwayKit(homeTeam, awayTeam)
    private val homeShorts: Color get() = homeTeam.secondary
    private val awayShorts: Color get() = resolveAwayShorts(homeTeam, awayTeam, awayColor)
    private val homeSkin = Color(0.80f, 0.60f, 0.45f, 1f)
    private val awaySkin = Color(0.58f, 0.42f, 0.30f, 1f)

    private val directTeam: Int get() = if (!homeFlipped) 0 else 1

    private fun attackDir(team: Int): Float = if (team == directTeam) 1f else -1f

    private fun colorDistance(a: Color, b: Color): Float {
        val dr = a.r - b.r
        val dg = a.g - b.g
        val db = a.b - b.b
        return dr * dr + dg * dg + db * db
    }

    private fun resolveAwayKit(home: Team, away: Team): Color {
        if (colorDistance(home.primary, away.primary) >= 0.08f) return away.primary.cpy()
        if (colorDistance(home.primary, away.secondary) >= 0.08f) return away.secondary.cpy()
        val fallbacks = listOf(
            Color(0.95f, 0.96f, 0.99f, 1f),
            Color(0.14f, 0.16f, 0.22f, 1f),
            Color(0.98f, 0.78f, 0.08f, 1f),
            Color(0.14f, 0.80f, 0.42f, 1f)
        )
        return fallbacks.maxByOrNull { colorDistance(it, home.primary) } ?: Color.WHITE.cpy()
    }

    private fun resolveAwayShorts(home: Team, away: Team, awayJersey: Color): Color {
        val cand = away.secondary.cpy()
        return if (colorDistance(cand, awayJersey) < 0.03f) {
            if (colorDistance(Color.WHITE, awayJersey) >= 0.08f) Color.WHITE.cpy()
            else Color(0.12f, 0.14f, 0.19f, 1f)
        } else {
            cand
        }
    }

    private fun resolveGkKit(outfieldKit: Color, otherOutfieldKit: Color, preferred: Color): Color {
        val candidates = listOf(
            preferred.cpy(),
            Color(0.96f, 0.82f, 0.12f, 1f),
            Color(0.10f, 0.86f, 0.36f, 1f),
            Color(0.98f, 0.38f, 0.18f, 1f),
            Color(0.14f, 0.16f, 0.22f, 1f)
        )
        return candidates.maxByOrNull { c ->
            min(colorDistance(c, outfieldKit), colorDistance(c, otherOutfieldKit))
        } ?: Color(0.96f, 0.82f, 0.12f, 1f)
    }

    private fun cachedDiffuseMaterial(key: String, col: Color): Material =
        kitMaterialCache.getOrPut(key) { Material(key, ColorAttribute.createDiffuse(col.cpy())) }

    private fun setNodeMat(inst: ModelInstance, nodeId: String, mat: Material) {
        val node = inst.getNode(nodeId) ?: return
        val parts = node.parts ?: return
        for (p in parts) p.material = mat
    }

    private fun readCameraDistanceSetting(): Int {
        val raw = runCatching {
            game.settings.javaClass.getField("cameraDistance").getInt(game.settings)
        }.getOrElse {
            Gdx.app.getPreferences("udl_settings").getInteger("cameraDistance", 50)
        }
        return ((Math.round(raw / 5f) * 5)).coerceIn(10, 100)
    }

    private fun readAutoSubsSetting(): Boolean =
        runCatching {
            game.settings.javaClass.getField("autoSubs").getBoolean(game.settings)
        }.getOrElse {
            Gdx.app.getPreferences("udl_settings").getBoolean("autoSubs", false)
        }

    private fun readAiSubsSetting(): Boolean =
        runCatching {
            game.settings.javaClass.getField("aiSubsEnabled").getBoolean(game.settings)
        }.getOrElse {
            Gdx.app.getPreferences("udl_settings").getBoolean("aiSubsEnabled", true)
        }

    private fun pushSubBanner(teamShort: String, outName: String, inName: String) {
        subBanners.addLast(SubBanner(teamShort, outName, inName, 3.8f))
        while (subBanners.size > 3) subBanners.removeFirst()
    }

    private fun applyEntityKitColors(e: Entity) {
        val mi = e.modelInstance ?: return
        val jerseyCol = if (e.isGK) {
            if (e.team == 0) resolveGkKit(homeColor, awayColor, Color(0.96f, 0.82f, 0.12f, 1f))
            else resolveGkKit(awayColor, homeColor, Color(0.10f, 0.86f, 0.36f, 1f))
        } else {
            if (e.team == 0) homeColor else awayColor
        }
        val shortsCol = if (e.isGK) Color(0.12f, 0.12f, 0.15f, 1f) else if (e.team == 0) homeShorts else awayShorts
        val skinCol = if (e.team == 0) homeSkin else awaySkin
        val hairCol = if ((e.number % 3) == 0) Color(0.25f, 0.16f, 0.08f, 1f) else Color(0.06f, 0.04f, 0.03f, 1f)
        val bootsCol = if ((e.number % 2) == 0) Color(0.95f, 0.95f, 0.98f, 1f) else Color(0.08f, 0.08f, 0.1f, 1f)
        val trimCol = if (e.isGK) Color.WHITE else shortsCol.cpy().lerp(Color.WHITE, 0.35f)
        val gloveCol = if (e.isGK) {
            if (e.team == 0) Color(1f, 0.35f, 0.15f, 1f) else Color(0.15f, 0.90f, 0.98f, 1f)
        } else skinCol

        if (e.isSkinned) {
            val kitMat = cachedDiffuseMaterial("skinned_${e.team}_${if (e.isGK) "GK" else "OF"}_${jerseyCol.toIntBits()}", jerseyCol)
            for (i in 0 until mi.materials.size) {
                val mat = mi.materials.get(i)
                val id = mat.id.lowercase(Locale.US)
                mi.materials.set(
                    i,
                    when {
                        id.contains("skin") || id.contains("head") -> cachedDiffuseMaterial("skin_${e.team}", skinCol)
                        id.contains("boot") || id.contains("shoe") -> cachedDiffuseMaterial("boot_${e.number % 2}", bootsCol)
                        else -> kitMat
                    }
                )
            }
            mi.calculateTransforms()
            return
        }

        val tTag = "${e.team}_${if (e.isGK) "GK" else "OF"}"
        setNodeMat(mi, "torso", cachedDiffuseMaterial("jersey_$tTag", jerseyCol))
        setNodeMat(mi, "trim", cachedDiffuseMaterial("trim_$tTag", trimCol))
        setNodeMat(mi, "shoulders", cachedDiffuseMaterial("shoulders_$tTag", jerseyCol))
        setNodeMat(mi, "leftArm", cachedDiffuseMaterial("larm_$tTag", jerseyCol))
        setNodeMat(mi, "rightArm", cachedDiffuseMaterial("rarm_$tTag", jerseyCol))
        setNodeMat(mi, "shorts", cachedDiffuseMaterial("shorts_$tTag", shortsCol))
        setNodeMat(mi, "head", cachedDiffuseMaterial("head_${e.team}", skinCol))
        setNodeMat(mi, "neck", cachedDiffuseMaterial("neck_${e.team}", skinCol))
        setNodeMat(mi, "hair", cachedDiffuseMaterial("hair_${e.number % 3}", hairCol))
        setNodeMat(mi, "leftLeg", cachedDiffuseMaterial("lleg_$tTag", jerseyCol))
        setNodeMat(mi, "rightLeg", cachedDiffuseMaterial("rleg_$tTag", jerseyCol))
        setNodeMat(mi, "leftBoot", cachedDiffuseMaterial("lboot_${e.number % 2}", bootsCol))
        setNodeMat(mi, "rightBoot", cachedDiffuseMaterial("rboot_${e.number % 2}", bootsCol))
        setNodeMat(mi, "leftGlove", cachedDiffuseMaterial("lglove_$tTag", gloveCol))
        setNodeMat(mi, "rightGlove", cachedDiffuseMaterial("rglove_$tTag", gloveCol))
        mi.calculateTransforms()
    }

    private fun init3DInstances() {
        pitchInstance = ModelInstance(Match3D.pitchModel)
        stadiumInstance = ModelInstance(Match3D.stadiumModel)
        ballInstance = ModelInstance(Match3D.ballModel)
        ballShadowInstance = ModelInstance(Match3D.shadowModel)
        pointerInstance = ModelInstance(Match3D.pointerModel)
        leftNetInstance = ModelInstance(Match3D.netModel)
        rightNetInstance = ModelInstance(Match3D.netModel)

        setNodeMat(ballInstance, "ball_white", Material("ball_white", ColorAttribute.createDiffuse(game.settings.ballColor.cpy())))
        setNodeMat(ballInstance, "ball_black", Material("ball_black", ColorAttribute.createDiffuse(Color(0.07f, 0.07f, 0.09f, 1f))))

        ctrlRingInstance = ModelInstance(Match3D.ringModel)
        setNodeMat(ctrlRingInstance, "ring", Material("ring", ColorAttribute.createDiffuse(Palette.ACCENT_GOLD.cpy()), BlendingAttribute(0.80f)))

        possRingInstance = ModelInstance(Match3D.ringModel)
        setNodeMat(possRingInstance, "ring", Material("ring", ColorAttribute.createDiffuse(Color(1f, 0.28f, 0.25f, 1f)), BlendingAttribute(0.75f)))

        trailInstances.clear()
        val trailMat = Material("trail", ColorAttribute.createDiffuse(game.settings.ballColor.cpy()), BlendingAttribute(0.38f))
        repeat(9) {
            val ti = ModelInstance(Match3D.trailModel)
            setNodeMat(ti, "trail", trailMat)
            trailInstances.add(ti)
        }
    }

    private fun recomputeField() {
        val w = viewport.worldWidth; val h = viewport.worldHeight; val margin = 40f
        fieldLeft = margin; fieldRight = w - margin; fieldBottom = margin; fieldTop = h - margin
        fieldW = fieldRight - fieldLeft; fieldH = fieldTop - fieldBottom
        centerX = w / 2f; centerY = h / 2f
        val goalHalf2D = (3.66f / 68f) * fieldH
        goalTop = centerY + goalHalf2D; goalBottom = centerY - goalHalf2D
        cam3d.viewportWidth = w; cam3d.viewportHeight = h; cam3d.update()
        joyCenterX = 195f; joyCenterY = 170f
        btnAX = w - 128f; btnAY = 122f; btnBX = w - 292f; btnBY = 116f; btnCX = w - 160f; btnCY = 296f
        btnOX = w - 326f; btnOY = 288f; btnSX = w - 432f; btnSY = 326f; btnTX = w - 428f; btnTY = 158f
        pauseRect.set(24f, h - 72f, 52f, 48f)
        boostRect.set(w - 126f, h - 72f, 96f, 48f)
        aiHelpRect.set(boostRect.x - 108f, h - 72f, 98f, 48f)
    }

    private fun worldTo3D(wx2d: Float, wy2d: Float, out: Vector3) {
        out.set(-52.5f + ((wx2d - fieldLeft) / fieldW) * 105f, 0f, 34f - ((wy2d - fieldBottom) / fieldH) * 68f)
    }

    private fun slotCompatible(slotRole: String, playerPos: String): Boolean {
        if (slotRole == playerPos) return true
        val groups = listOf(
            setOf("GK"), setOf("CB", "RB", "LB", "LWB", "RWB"),
            setOf("CDM", "CM", "CAM", "LM", "RM"), setOf("LW", "RW", "ST", "CF")
        )
        return groups.any { slotRole in it && playerPos in it }
    }

    private fun arrangeForFormation(formation: Formation, starters: List<Player>): List<Player> {
        val available = starters.toMutableList(); val ordered = mutableListOf<Player>()
        for (slot in formation.positions) {
            val idx = available.indexOfFirst { slotCompatible(slot.role, it.position) }
            ordered.add(if (idx >= 0) available.removeAt(idx) else available.removeAt(0))
        }
        return ordered
    }

    private fun setupEntities() {
        Match3D.ensureInit()
        entities.clear(); benchPlayers.clear(); subHistory.clear(); subBanners.clear()
        selectedOutEntityIndex = -1; autoSubDone = false; aiSubCooldown = 26f; aiSubCountHome = 0; aiSubCountAway = 0

        val homeFormation = game.playerFormation ?: Db.formations.first()
        val homeStarters = SquadExtras.starters(homeTeam, game.playerSquad)
        val awayStarters = SquadExtras.starters(awayTeam, null)
        val rawBench = SquadExtras.bench(homeTeam, game.playerSquad)
        if (rawBench.isNotEmpty()) benchPlayers.addAll(rawBench)
        else {
            val fallbackPos = listOf("GK", "CB", "CM", "RW", "ST")
            for (i in 0 until 5) benchPlayers.add(Player("Sub ${i + 1}", fallbackPos[i % fallbackPos.size], 72, 12 + i))
        }

        val homeAvg = if (homeStarters.isNotEmpty()) homeStarters.map { it.rating }.average().toFloat() else 75f
        val awayAvg = if (awayStarters.isNotEmpty()) awayStarters.map { it.rating }.average().toFloat() else 75f
        aiSpeedMul = (0.90f + (awayAvg - homeAvg) * 0.006f).coerceIn(0.86f, 1.12f)
        aiReactMul = (1.06f - (awayAvg - 75f) * 0.004f).coerceIn(0.72f, 1.25f)

        val formations = Db.formations
        val awayFormation = if (formations.isNotEmpty()) formations[((awayTeam.short.hashCode() and 0x7fffffff) + awayAvg.toInt()) % formations.size] else formations.first()
        val homeOrdered = arrangeForFormation(homeFormation, homeStarters)
        val awayOrdered = arrangeForFormation(awayFormation, awayStarters)

        fun createEntity(team: Int, role: String, baseX: Float, baseY: Float, p: Player): Entity {
            val e = Entity(team, 0f, 0f, if (team == 0) 1f else -1f, 0f, role, baseX, baseY, p.number, p.name, p.rating)
            val skinned = Match3D.skinnedPlayerModel
            if (skinned != null && skinned.animations.size > 0) {
                val mi = ModelInstance(skinned)
                val ctrl = AnimationController(mi)
                var idleClip = skinned.animations.get(0).id
                for (i in 0 until skinned.animations.size) {
                    val id = skinned.animations.get(i).id
                    if (id.contains("idle", true)) { idleClip = id; break }
                }
                ctrl.setAnimation(idleClip, -1)
                e.modelInstance = mi; e.animController = ctrl; e.currentClip = idleClip; e.isSkinned = true
            } else {
                val mi = ModelInstance(Match3D.playerModel)
                mi.getNode("leftLeg")?.translation?.set(-0.15f, 0.82f, 0f); mi.getNode("rightLeg")?.translation?.set(0.15f, 0.82f, 0f)
                mi.getNode("leftArm")?.translation?.set(-0.37f, 1.56f, 0f); mi.getNode("rightArm")?.translation?.set(0.37f, 1.56f, 0f)
                mi.getNode("leftBoot")?.translation?.set(-0.15f, 0.06f, 0.06f); mi.getNode("rightBoot")?.translation?.set(0.15f, 0.06f, 0.06f)
                mi.getNode("leftGlove")?.translation?.set(-0.37f, 1.16f, 0.02f); mi.getNode("rightGlove")?.translation?.set(0.37f, 1.16f, 0.02f)
                e.modelInstance = mi; e.isSkinned = false
            }
            e.shadowInstance = ModelInstance(Match3D.shadowModel)
            applyEntityKitColors(e)
            return e
        }

        homeFormation.positions.forEachIndexed { i, pos -> entities.add(createEntity(0, pos.role, pos.x, pos.y, homeOrdered.getOrNull(i) ?: Player("Player", pos.role, 70, i + 1))) }
        awayFormation.positions.forEachIndexed { i, pos -> entities.add(createEntity(1, pos.role, pos.x, pos.y, awayOrdered.getOrNull(i) ?: Player("Player", pos.role, 70, i + 1))) }
    }

    private fun baseWorldX(e: Entity): Float = if (e.team == directTeam) fieldLeft + e.baseX * fieldW else fieldRight - e.baseX * fieldW
    private fun baseWorldY(e: Entity): Float = if (e.team == directTeam) fieldBottom + e.baseY * fieldH else fieldBottom + (1f - e.baseY) * fieldH

    private fun maxSpeedFor(e: Entity): Float {
        val roleBase = when (e.role) {
            "GK" -> 56f; "CB", "RB", "LB", "LWB", "RWB" -> 72f; "CDM", "CM", "CAM", "LM", "RM" -> 79f; else -> 86f
        }
        val base = roleBase * (0.92f + ((e.rating.coerceIn(55, 95) - 55) / 40f) * 0.14f)
        return if (e.team == 1) base * aiSpeedMul else base
    }

    private fun accelFor(e: Entity): Float = if (e.isGK) 170f else 220f

    private fun resetPositions() {
        entities.forEach { e ->
            e.x = baseWorldX(e); e.y = baseWorldY(e)
            e.faceX = if (e.team == directTeam) 1f else -1f; e.faceY = 0f
            e.vx = 0f; e.vy = 0f; e.noControlTimer = 0f; e.kickCooldown = 0f
            e.animPhase = e.number * 1.7f; e.moveBlend = 0f
        }
        ballX = centerX; ballY = centerY; ballVX = 0f; ballVY = 0f; ballZ = 0f; ballVZ = 0f; ballSpinDeg = 0f
        possessor = null; joyActive = false; joyVectorX = 0f; joyVectorY = 0f; joyPointer = -1
        manualIndex = -1; manualTimer = 0f; slideTimer = 0f
        gkDiveTimer = 0f; gkDiveTeam = -1; gkDiveDir = 0f; gkDiveTargetY = centerY
        saveBannerTimer = 0f; saveBannerKeeper = ""; saveBannerTeam = -1
        oneTwoTimer = 0f; oneTwoDelay = 0f; oneTwoRunner = null; oneTwoReceiver = null
        trail.clear()
    }

    private fun buildLiveMatches() {
        liveMatches.clear()
        if (game.matchContext == MatchContext.QUICK) return
        val all = Db.allTeams(); if (all.size < 4) return
        val excl = setOf(homeTeam.name, awayTeam.name)
        val sameLeague = all.filter { it.name !in excl && it.league == homeTeam.league }
        val pool = if (sameLeague.size >= 4) sameLeague else all.filter { it.name !in excl }
        var i = 0
        while (i + 1 < pool.size && liveMatches.size < 5) {
            val t1 = pool[i]; val t2 = pool[i + 1]; val seed = (t1.name + t2.name).hashCode() and 0x7fffffff
            val hScore = seed % 3; val aScore = (seed / 11) % 3; val hPoss = 42 + (seed % 17)
            val scorers = mutableListOf<String>()
            if (hScore > 0) scorers.add("${t1.players.getOrNull(seed % max(1, t1.players.size))?.name ?: "ST"} ${10 + seed % 30}'")
            if (aScore > 0) scorers.add("${t2.players.getOrNull((seed / 3) % max(1, t2.players.size))?.name ?: "ST"} ${22 + (seed / 7) % 22}'")
            liveMatches.add(LiveMatchInfo(t1, t2, hScore, aScore, 45, hPoss, 100 - hPoss, 3 + seed % 7, 2 + (seed / 5) % 6, scorers))
            i += 2
        }
        selectedLiveMatch = if (liveMatches.isNotEmpty()) 0 else -1
    }

    private fun updateOverlayRects(w: Float, h: Float) {
        val px = w / 2f - 520f; val py = h / 2f - 285f
        pauseResumeRect.set(px + 266f, py + 20f, 220f, 52f); pauseExitRect.set(px + 514f, py + 20f, 220f, 52f)
        pauseStarterRects.clear(); val homeEntities = entities.filter { it.team == 0 }; val rx = px + 466f; val ry = py + 92f
        for (i in homeEntities.indices) pauseStarterRects.add(Rectangle(rx + 12f + (i / 6) * 266f, ry + 202f - (i % 6) * 29f, 256f, 25f))
        pauseBenchRects.clear()
        for (i in benchPlayers.indices.take(8)) pauseBenchRects.add(Rectangle(rx + 12f + (i / 4) * 266f, ry + 20f - (i % 4) * 31f, 256f, 27f))
        val hpx = w / 2f - 540f; val hpy = h / 2f - 295f
        continueHalfRect.set(w / 2f - 165f, hpy + 22f, 330f, 54f)
        liveMatchRects.clear()
        for (i in liveMatches.indices) liveMatchRects.add(Rectangle(hpx + 498f, hpy + 312f - i * 48f, 544f, 42f))
        val gpy = h / 2f - 270f
        gameOverContinueRect.set(w / 2f - 150f, gpy + 26f, 300f, 54f)
    }

    private fun currentMatchMinute(): Int = if (totalSeconds <= 0f) 0 else (((totalSeconds - timeLeft).coerceAtLeast(0f) / totalSeconds) * 90f).toInt().coerceIn(0, 90)
    private fun pesClockText(): String {
        val elapsed = (totalSeconds - timeLeft).coerceIn(0f, totalSeconds)
        if (totalSeconds <= 0f) return "00:00"
        val sec = ((elapsed / totalSeconds) * 90f * 60f).toInt().coerceIn(0, 90 * 60)
        return String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60)
    }
    private fun competitionTitle(): String = when (game.matchContext) {
        MatchContext.LEAGUE -> "LEAGUE"; MatchContext.TOURNAMENT -> "TOURNAMENT"; MatchContext.MASTER_LEAGUE -> "MASTER LEAGUE"; else -> "FRIENDLY"
    }

    private fun performSub(starterIdx: Int, benchIdx: Int) {
        if (subHistory.size >= MAX_SUBS) return
        val ent = entities.filter { it.team == 0 }.getOrNull(starterIdx) ?: return
        val benchP = benchPlayers.getOrNull(benchIdx) ?: return
        val oldName = ent.name; val oldNum = ent.number; val oldRating = ent.rating
        ent.name = benchP.name; ent.number = benchP.number; ent.rating = benchP.rating
        applyEntityKitColors(ent)
        benchPlayers[benchIdx] = Player(oldName, ent.role, oldRating, oldNum)
        subHistory.add(SubRecord(currentMatchMinute(), oldName, benchP.name))
        pushSubBanner(homeTeam.short, oldName, benchP.name); selectedOutEntityIndex = -1
    }

    private fun performAISubIfNeeded(delta: Float) {
        if (!readAiSubsSetting() || currentMatchMinute() !in 55..86) return
        aiSubCooldown -= delta; if (aiSubCooldown > 0f) return; aiSubCooldown = 26f
        if (aiSubCountAway < 3) {
            val outEnt = entities.filter { it.team == 1 && !it.isGK }.shuffled().firstOrNull()
            val subIn = awayTeam.players.firstOrNull { p -> entities.none { it.team == 1 && it.name == p.name } }
            if (outEnt != null && subIn != null) {
                val oldName = outEnt.name; outEnt.name = subIn.name; outEnt.number = subIn.number; outEnt.rating = subIn.rating
                applyEntityKitColors(outEnt); aiSubCountAway++; pushSubBanner(awayTeam.short, oldName, subIn.name); return
            }
        }
        if (aiHelpEnabled && aiSubCountHome < 3 && subHistory.size < MAX_SUBS && benchPlayers.isNotEmpty()) {
            val outEnt = entities.filter { it.team == 0 && !it.isGK }.shuffled().firstOrNull() ?: return
            val idx = entities.filter { it.team == 0 }.indexOf(outEnt)
            if (idx >= 0) { performSub(idx, 0); aiSubCountHome++ }
        }
    }

    private fun performAutoSubIfNeeded() {
        if (!readAutoSubsSetting() || autoSubDone || aiHelpEnabled || currentMatchMinute() < 62 || subHistory.size >= MAX_SUBS || benchPlayers.isEmpty()) return
        val allHome = entities.filter { it.team == 0 }; val target = allHome.lastOrNull { !it.isGK } ?: return
        val idx = allHome.indexOf(target); if (idx >= 0) { performSub(idx, 0); autoSubDone = true }
    }

    private fun clearManualInputs() {
        shootCharging = false; shootCharge = 0f; joyActive = false; joyVectorX = 0f; joyVectorY = 0f; joyPointer = -1
        btnAPointer = -1; btnBPointer = -1; btnCPointer = -1; btnSPointer = -1; btnTPointer = -1; btnOPointer = -1; speedBoost = false
    }

    override fun show() {
        totalSeconds = game.settings.matchSeconds.toFloat(); timeLeft = totalSeconds; playerScore = 0; opponentScore = 0
        gameOver = false; paused = false; resetTimer = 0f; clearManualInputs(); manualIndex = -1; manualTimer = 0f
        goals.clear(); homeShots = 0; awayShots = 0; homePossessionTime = 0f; awayPossessionTime = 0f; lastKickerName = ""; lastKickerTeam = 0
        initialized = false; aiHelpEnabled = false; stamina = 100f; camFollowX = 0f; camFollowZ = 0f; camZoom = 0f
        possessor = null; homeFlipped = false; halftimeDone = false; halftimePaused = false; selectedLiveMatch = -1
        aiSpeedMul = 1f; aiReactMul = 1f; slideTimer = 0f; slideCooldown = 0f; slideDirX = 1f; slideDirY = 0f
        gkDiveTimer = 0f; gkDiveTeam = -1; gkDiveDir = 0f; gkDiveTargetY = centerY; saveBannerTimer = 0f; saveBannerKeeper = ""; saveBannerTeam = -1
        oneTwoTimer = 0f; oneTwoDelay = 0f; oneTwoRunner = null; oneTwoReceiver = null; netRippleTimer = 0f; netRippleSideRight = true; goalSideRight = true
        ballSpinDeg = 0f; trail.clear(); crowdTime = 0f; subHistory.clear(); subBanners.clear(); selectedOutEntityIndex = -1
        autoSubDone = false; aiSubCooldown = 26f; aiSubCountHome = 0; aiSubCountAway = 0

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f); viewport.unproject(tmp)
                val wx = tmp.x; val wy = tmp.y; val w = viewport.worldWidth; val h = viewport.worldHeight
                updateOverlayRects(w, h)
                if (paused) {
                    if (pauseResumeRect.contains(wx, wy)) { paused = false; return true }
                    if (pauseExitRect.contains(wx, wy)) { game.setScreen(MenuScreen(game)); return true }
                    val homeEntities = entities.filter { it.team == 0 }
                    for (i in pauseStarterRects.indices) if (pauseStarterRects[i].contains(wx, wy) && i in homeEntities.indices) { selectedOutEntityIndex = if (selectedOutEntityIndex == i) -1 else i; return true }
                    for (i in pauseBenchRects.indices) if (pauseBenchRects[i].contains(wx, wy) && selectedOutEntityIndex >= 0) { performSub(selectedOutEntityIndex, i); return true }
                    return true
                }
                if (halftimePaused) {
                    if (continueHalfRect.contains(wx, wy)) { halftimePaused = false; halftimeDone = true; homeFlipped = !homeFlipped; resetPositions(); stamina = 100f; speedBoost = false; return true }
                    for (i in liveMatchRects.indices) if (liveMatchRects[i].contains(wx, wy)) { selectedLiveMatch = i; return true }
                    return true
                }
                if (gameOver) { if (gameOverContinueRect.contains(wx, wy)) endMatch(); return true }
                if (pauseRect.contains(wx, wy)) { paused = true; return true }
                if (aiHelpRect.contains(wx, wy)) { aiHelpEnabled = !aiHelpEnabled; if (aiHelpEnabled) clearManualInputs(); return true }
                if (aiHelpEnabled) return true
                if (boostRect.contains(wx, wy)) { speedBoost = if (!speedBoost) stamina > 6f else false; return true }
                if (wy > h - 132f && wx in (w / 2f - 320f)..(w / 2f + 320f)) return true
                if (inCircle(wx, wy, btnAX, btnAY, btnAR)) { shootCharging = true; shootCharge = 0f; btnAPointer = pointer; return true }
                if (inCircle(wx, wy, btnBX, btnBY, btnBR)) { btnBPointer = pointer; doLowPass(); return true }
                if (inCircle(wx, wy, btnCX, btnCY, btnCR)) { btnCPointer = pointer; doLoftedKick(); return true }
                if (inCircle(wx, wy, btnSX, btnSY, btnSR)) { btnSPointer = pointer; switchControlled(); return true }
                if (inCircle(wx, wy, btnTX, btnTY, btnTR)) { btnTPointer = pointer; doSlide(); return true }
                if (inCircle(wx, wy, btnOX, btnOY, btnOR)) { btnOPointer = pointer; doOneTwo(); return true }
                if (wx < w * 0.45f) { joyPointer = pointer; joyActive = true; joyCenterX = wx.coerceIn(95f, 350f); joyCenterY = wy.coerceIn(110f, 310f); joyVectorX = 0f; joyVectorY = 0f; return true }
                return true
            }
            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                if (aiHelpEnabled) return true
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f); viewport.unproject(tmp)
                if (pointer == joyPointer && joyActive) {
                    val dx = tmp.x - joyCenterX; val dy = tmp.y - joyCenterY; val d = sqrt(dx * dx + dy * dy)
                    if (d > 1f) { val c = min(d, joyOuterR); joyVectorX = (dx / d) * (c / joyOuterR); joyVectorY = (dy / d) * (c / joyOuterR) }
                }
                return true
            }
            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (aiHelpEnabled) return true
                if (pointer == btnAPointer && shootCharging) { doHardKick(shootCharge); shootCharging = false; btnAPointer = -1; shootCharge = 0f }
                if (pointer == joyPointer) { joyActive = false; joyPointer = -1; joyVectorX = 0f; joyVectorY = 0f }
                if (pointer == btnBPointer) btnBPointer = -1; if (pointer == btnCPointer) btnCPointer = -1; if (pointer == btnSPointer) btnSPointer = -1
                if (pointer == btnTPointer) btnTPointer = -1; if (pointer == btnOPointer) btnOPointer = -1
                return true
            }
        }
    }

    private fun inCircle(x: Float, y: Float, cx: Float, cy: Float, r: Float): Boolean = (x - cx) * (x - cx) + (y - cy) * (y - cy) <= r * r
    private fun endMatch() {
        val totalP = homePossessionTime + awayPossessionTime
        game.lastResult = MatchResult(homeTeam, awayTeam, playerScore, opponentScore, goals.toList(), homeShots, awayShots, if (totalP > 0f) homePossessionTime / totalP else 0.5f)
        game.career.recordMatch(playerScore, opponentScore)
        for (g in goals) if (g.team == 0) homeTeam.players.firstOrNull { it.name == g.scorer }?.let { it.form = (it.form + 1).coerceAtMost(3) }
        game.setScreen(ResultsScreen(game))
    }
    private fun dist2(x1: Float, y1: Float, x2: Float, y2: Float): Float = (x1 - x2) * (x1 - x2) + (y1 - y2) * (y1 - y2)
    private fun dist(x1: Float, y1: Float, x2: Float, y2: Float): Float = sqrt(dist2(x1, y1, x2, y2))
    private fun nearestToBall(team: Int): Entity? = entities.filter { it.team == team }.minByOrNull { dist2(it.x, it.y, ballX, ballY) }
    private fun controlledEntity(): Entity? = if (aiHelpEnabled) null else if (manualTimer > 0f && manualIndex in entities.indices) entities[manualIndex] else nearestToBall(0)
    private fun switchControlled() {
        val cur = controlledEntity()
        val next = entities.filter { it.team == 0 && !it.isGK && it !== cur }.minByOrNull { dist2(it.x, it.y, ballX, ballY) } ?: return
        val idx = entities.indexOf(next); if (idx >= 0) { manualIndex = idx; manualTimer = 4f }
    }
    private fun isAttacking(): Boolean { val c = controlledEntity() ?: nearestToBall(0) ?: return true; return if (attackDir(0) > 0f) c.x > centerX - 70f else c.x < centerX + 70f }
    private fun steerVelocity(e: Entity, targetVx: Float, targetVy: Float, accel: Float, delta: Float) {
        val dvx = targetVx - e.vx; val dvy = targetVy - e.vy; val dv = sqrt(dvx * dvx + dvy * dvy); val maxDv = accel * delta
        if (dv <= maxDv || dv < 0.0001f) { e.vx = targetVx; e.vy = targetVy } else { e.vx += dvx / dv * maxDv; e.vy += dvy / dv * maxDv }
    }
    private fun faceToward(e: Entity, dx: Float, dy: Float, delta: Float) {
        if (abs(dx) + abs(dy) < 0.001f) return
        val targetAngle = atan2(dy, dx); val curLen = sqrt(e.faceX * e.faceX + e.faceY * e.faceY)
        val curAngle = atan2(if (curLen > 0.001f) e.faceY / curLen else 0f, if (curLen > 0.001f) e.faceX / curLen else 1f)
        var diff = targetAngle - curAngle; while (diff > PI) diff -= (2 * PI).toFloat(); while (diff < -PI) diff += (2 * PI).toFloat()
        val newAngle = curAngle + diff.coerceIn(-11f * delta, 11f * delta)
        e.faceX = cos(newAngle).toFloat(); e.faceY = sin(newAngle).toFloat()
    }
    private fun steerToTarget(e: Entity, tx: Float, ty: Float, maxSp: Float, accel: Float, delta: Float) {
        val dx = tx - e.x; val dy = ty - e.y; val d = sqrt(dx * dx + dy * dy)
        if (d > 6f) { steerVelocity(e, dx / d * maxSp * min(1f, d / 45f), dy / d * maxSp * min(1f, d / 45f), accel, delta); faceToward(e, dx, dy, delta) }
        else steerVelocity(e, 0f, 0f, accel * 1.4f, delta)
    }
    private fun integrateEntity(e: Entity, delta: Float) {
        e.x = (e.x + e.vx * delta).coerceIn(fieldLeft + e.radius, fieldRight - e.radius)
        e.y = (e.y + e.vy * delta).coerceIn(fieldBottom + e.radius, fieldTop - e.radius)
        val ratio = (sqrt(e.vx * e.vx + e.vy * e.vy) / maxSpeedFor(e).coerceAtLeast(1f)).coerceIn(0f, 1.25f)
        e.animPhase += delta * (4f + ratio * 9f); e.moveBlend += (ratio.coerceAtMost(1f) - e.moveBlend) * min(1f, delta * 9f)
    }
    private fun separatePlayers() {
        val n = entities.size; val minDist = 34f
        for (i in 0 until n) for (j in i + 1 until n) {
            val a = entities[i]; val b = entities[j]; if (a.isGK && b.isGK) continue
            val dx = b.x - a.x; val dy = b.y - a.y; val d2 = dx * dx + dy * dy
            if (d2 > 0.0001f && d2 < minDist * minDist) {
                val d = sqrt(d2); val push = (minDist - d) * 0.5f; val nx = dx / d; val ny = dy / d
                a.x -= nx * push; a.y -= ny * push; b.x += nx * push; b.y += ny * push
            }
        }
        for (e in entities) { e.x = e.x.coerceIn(fieldLeft + e.radius, fieldRight - e.radius); e.y = e.y.coerceIn(fieldBottom + e.radius, fieldTop - e.radius) }
    }
    private fun computePossessor(controlled: Entity?): Entity? {
        if (ballZ > 32f || sqrt(ballVX * ballVX + ballVY * ballVY) > 250f) return null
        if (controlled != null && controlled.noControlTimer <= 0f && dist(controlled.x, controlled.y, ballX, ballY) < controlled.radius + ballR + 16f) return controlled
        return entities.filter { it.noControlTimer <= 0f && dist(it.x, it.y, ballX, ballY) < it.radius + ballR + 14f }.minByOrNull { dist(it.x, it.y, ballX, ballY) }
    }
    private fun kickBall(e: Entity, vx: Float, vy: Float, vz: Float, isShot: Boolean) {
        e.noControlTimer = 0.35f; e.kickCooldown = max(e.kickCooldown, 0.45f)
        ballVX = vx; ballVY = vy; ballVZ = vz; if (vz > 0f) ballZ = max(ballZ, 2f)
        lastKickerName = e.name; lastKickerTeam = e.team; if (isShot) { if (e.team == 0) homeShots++ else awayShots++ }; possessor = null
    }
    private fun switchTo(receiver: Entity) { if (aiHelpEnabled) return; val idx = entities.indexOf(receiver); if (idx >= 0) { manualIndex = idx; manualTimer = 2.4f } }
    private fun aimVector(e: Entity): Pair<Float, Float> {
        if (joyActive) { val len = sqrt(joyVectorX * joyVectorX + joyVectorY * joyVectorY); if (len > 0.2f) return (joyVectorX / len) to (joyVectorY / len) }
        val len = sqrt(e.faceX * e.faceX + e.faceY * e.faceY); return if (len > 0.001f) (e.faceX / len) to (e.faceY / len) else 1f to 0f
    }
    private fun bestPassTarget(from: Entity, ax: Float, ay: Float): Entity? = entities.filter { it !== from && it.team == from.team && !it.isGK }.maxByOrNull { e ->
        val dx = e.x - from.x; val dy = e.y - from.y; val d = sqrt(dx * dx + dy * dy)
        if (d !in 45f..620f) -Float.MAX_VALUE else {
            val dot = (dx * ax + dy * ay) / d.coerceAtLeast(0.001f)
            if (dot < 0.15f) -Float.MAX_VALUE else dot * 430f + dx * attackDir(from.team) * 0.55f - d * 0.35f + (entities.filter { it.team != from.team && !it.isGK }.minOfOrNull { dist(it.x, it.y, e.x, e.y) } ?: 240f) * 0.7f
        }
    }
    private fun bestLoftedTarget(from: Entity, ax: Float, ay: Float): Entity? = entities.filter { it !== from && it.team == from.team && !it.isGK }.maxByOrNull { e ->
        val dx = e.x - from.x; val dy = e.y - from.y; val d = sqrt(dx * dx + dy * dy); val fwd = dx * attackDir(from.team)
        if (d !in 75f..680f || fwd < 35f) -Float.MAX_VALUE else { val dot = (dx * ax + dy * ay) / d.coerceAtLeast(0.001f); if (dot < 0.05f) -Float.MAX_VALUE else fwd * 0.9f + dot * 180f - d * 0.25f }
    }
    private fun bestAIPassTarget(from: Entity): Entity? = entities.filter { it !== from && it.team == from.team && !it.isGK }.maxByOrNull { e ->
        val dx = e.x - from.x; val dy = e.y - from.y; val d = sqrt(dx * dx + dy * dy)
        if (d !in 55f..590f) -Float.MAX_VALUE else dx * attackDir(from.team) * 0.8f - d * 0.35f + (entities.filter { it.team != from.team && !it.isGK }.minOfOrNull { dist(it.x, it.y, e.x, e.y) } ?: 280f).coerceAtMost(180f) * 1.1f - abs(dy) * 0.15f
    }
    private fun bestGKPassTarget(gk: Entity): Entity? = entities.filter { it !== gk && it.team == gk.team && !it.isGK }.maxByOrNull { e ->
        val dx = e.x - gk.x; val dy = e.y - gk.y; val d = sqrt(dx * dx + dy * dy)
        if (d !in 110f..520f) -Float.MAX_VALUE else dx * attackDir(gk.team) * 0.6f - d * 0.4f + (entities.filter { it.team != gk.team && !it.isGK }.minOfOrNull { dist(it.x, it.y, e.x, e.y) } ?: 300f).coerceAtMost(160f) * 1.0f - abs(dy) * 0.2f
    }
    private fun doHardKick(charge: Float) {
        val c = controlledEntity() ?: return; if (possessor !== c) return
        val dir = attackDir(c.team); val goalX = if (dir > 0f) fieldRight else fieldLeft
        val targetY = (if (joyActive) centerY + joyVectorY * 70f else centerY).coerceIn(goalBottom + 6f, goalTop - 6f)
        val dx = goalX - c.x; val dy = targetY - c.y; val d = max(1f, sqrt(dx * dx + dy * dy))
        val power = 290f * (0.72f + (if (charge < 0.15f) 0.45f else charge) * 0.48f)
        kickBall(c, dx / d * power, dy / d * power, 30f + charge * 55f, true); manualTimer = 0f
    }
    private fun doThroughBall(from: Entity, dx: Float, dy: Float): Boolean {
        val dir = attackDir(from.team)
        val rec = entities.filter { it !== from && it.team == from.team && !it.isGK }.maxByOrNull { e ->
            val vx = e.x - from.x; val vy = e.y - from.y; val d = sqrt(vx * vx + vy * vy)
            if (d in 60f..620f && vx * dir >= -20f) (vx * dx + vy * dy) / d.coerceAtLeast(0.001f) * 300f + vx * dir * 0.5f - d * 0.3f else -Float.MAX_VALUE
        } ?: return false
        val tx = (rec.x + dir * 95f + dx * 30f).coerceIn(fieldLeft + 50f, fieldRight - 50f); val ty = (rec.y + dy * 40f).coerceIn(fieldBottom + 45f, fieldTop - 45f)
        val vx = tx - from.x; val vy = ty - from.y; val d = max(1f, sqrt(vx * vx + vy * vy))
        kickBall(from, vx / d * (d * 1.05f).coerceIn(190f, 265f), vy / d * (d * 1.05f).coerceIn(190f, 265f), 0f, false); switchTo(rec); return true
    }
    private fun doLowPass() {
        val c = controlledEntity() ?: return; if (possessor !== c) return; val (ax, ay) = aimVector(c)
        val joyLen = sqrt(joyVectorX * joyVectorX + joyVectorY * joyVectorY)
        if (c.team == 0 && joyActive && joyLen > 0.55f && (joyVectorX / joyLen) * attackDir(0) > 0.45f && doThroughBall(c, joyVectorX / joyLen, joyVectorY / joyLen)) return
        val rec = bestPassTarget(c, ax, ay)
        if (rec != null) { val dx = rec.x - c.x; val dy = rec.y - c.y; val d = max(1f, sqrt(dx * dx + dy * dy)); kickBall(c, dx / d * (d * 0.95f).coerceIn(165f, 245f), dy / d * (d * 0.95f).coerceIn(165f, 245f), 0f, false); switchTo(rec) }
        else kickBall(c, ax * 210f, ay * 210f, 0f, false)
    }
    private fun doLoftedKick() {
        val c = controlledEntity() ?: return; if (possessor !== c) return; val (ax, ay) = aimVector(c)
        val rec = bestLoftedTarget(c, ax, ay)
        if (rec != null) { val dx = rec.x - c.x; val dy = rec.y - c.y; val d = max(1f, sqrt(dx * dx + dy * dy)); val sp = (d * 0.85f).coerceIn(175f, 235f); kickBall(c, dx / d * sp, dy / d * sp, 210f, false); switchTo(rec) }
        else { val tx = (c.x + ax * 300f).coerceIn(fieldLeft + 60f, fieldRight - 60f); val ty = (c.y + ay * 300f).coerceIn(fieldBottom + 60f, fieldTop - 60f); val dx = tx - c.x; val dy = ty - c.y; val d = max(1f, sqrt(dx * dx + dy * dy)); kickBall(c, dx / d * 210f, dy / d * 210f, 210f, false) }
    }
    private fun doSlide() {
        if (slideCooldown > 0f) return; val c = controlledEntity() ?: return; if (c.isGK) return
        var dx = c.faceX; var dy = c.faceY
        if (joyActive) { val len = sqrt(joyVectorX * joyVectorX + joyVectorY * joyVectorY); if (len > 0.2f) { dx = joyVectorX / len; dy = joyVectorY / len } }
        val len2 = sqrt(dx * dx + dy * dy); if (len2 < 0.001f) { dx = attackDir(c.team); dy = 0f } else { dx /= len2; dy /= len2 }
        slideDirX = dx; slideDirY = dy; slideTimer = 0.42f; slideCooldown = 1.25f
        val idx = entities.indexOf(c); if (idx >= 0) { manualIndex = idx; manualTimer = max(manualTimer, 0.75f) }
        if (possessor === c) kickBall(c, dx * 150f, dy * 150f, 0f, false)
    }
    private fun doOneTwo() {
        if (oneTwoTimer > 0f) return; val c = controlledEntity() ?: return; if (possessor !== c) return
        val (ax, ay) = aimVector(c); val rec = bestPassTarget(c, ax, ay) ?: return
        val vx = rec.x - c.x; val vy = rec.y - c.y; val d = max(1f, sqrt(vx * vx + vy * vy))
        kickBall(c, vx / d * (d * 0.95f).coerceIn(165f, 240f), vy / d * (d * 0.95f).coerceIn(165f, 240f), 0f, false)
        switchTo(rec); oneTwoRunner = c; oneTwoReceiver = rec; oneTwoTimer = 2.2f; oneTwoDelay = 0.25f
    }
    private fun updateAIBallCarrier(e: Entity, delta: Float) {
        if (e.isGK) {
            if (e.kickCooldown <= 0f) {
                val rec = bestGKPassTarget(e)
                if (rec != null) { val dx = rec.x - e.x; val dy = rec.y - e.y; val d = max(1f, sqrt(dx * dx + dy * dy)); kickBall(e, dx / d * (d * 0.9f).coerceIn(165f, 235f), dy / d * (d * 0.9f).coerceIn(165f, 235f), 0f, false) }
                else kickBall(e, attackDir(e.team) * 230f, (centerY - e.y).coerceIn(-60f, 60f) * 1.4f, 170f, false)
                e.kickCooldown = 1.1f * aiReactMul
            }
            return
        }
        if (e.kickCooldown > 0f) return
        val dir = attackDir(e.team); val oppGoalX = if (dir > 0f) fieldRight else fieldLeft
        if (abs(oppGoalX - e.x) < 300f && dist(e.x, e.y, oppGoalX, centerY) < 350f) {
            val targetY = (centerY + ((((e.number * 53) % 101) - 50) / 50f) * 55f).coerceIn(goalBottom + 6f, goalTop - 6f)
            val dx = oppGoalX - e.x; val dy = targetY - e.y; val d = max(1f, sqrt(dx * dx + dy * dy))
            kickBall(e, dx / d * (255f + e.rating * 0.7f) * (0.92f + 0.08f * aiSpeedMul), dy / d * (255f + e.rating * 0.7f) * (0.92f + 0.08f * aiSpeedMul), 35f, true)
            e.kickCooldown = 1.4f * aiReactMul; return
        }
        if ((entities.filter { it.team != e.team }.minOfOrNull { dist(it.x, it.y, e.x, e.y) } ?: Float.MAX_VALUE) < 48f) {
            val rec = bestAIPassTarget(e) ?: return; val dx = rec.x - e.x; val dy = rec.y - e.y; val d = max(1f, sqrt(dx * dx + dy * dy))
            kickBall(e, dx / d * (d * 0.95f).coerceIn(165f, 235f), dy / d * (d * 0.95f).coerceIn(165f, 235f), 0f, false); e.kickCooldown = 0.9f * aiReactMul
        }
    }
    private fun aiCarrierMove(e: Entity, delta: Float) {
        val dir = attackDir(e.team); val oppGoalX = if (dir > 0f) fieldRight else fieldLeft
        val nearestOpp = entities.filter { it.team != e.team }.minByOrNull { dist2(it.x, it.y, e.x, e.y) }
        var targetY = centerY
        if (nearestOpp != null && dist2(nearestOpp.x, nearestOpp.y, e.x, e.y) < 85f * 85f && (nearestOpp.x - e.x) * dir > -20f) targetY = if (e.y >= nearestOpp.y) centerY + 120f else centerY - 120f
        steerToTarget(e, oppGoalX, targetY.coerceIn(fieldBottom + 55f, fieldTop - 55f), maxSpeedFor(e) * 0.95f, accelFor(e), delta)
    }
    private fun updateGK(e: Entity, delta: Float) {
        if (e.team == gkDiveTeam && gkDiveTimer > 0f) return
        val dir = attackDir(e.team); val ownGoalX = if (dir > 0f) fieldLeft else fieldRight
        var targetX = ownGoalX + dir * 28f; var targetY = ballY.coerceIn(goalBottom + 6f, goalTop - 6f)
        if (abs(ballX - ownGoalX) < 170f && ballZ < 40f) { targetX = ownGoalX + dir * (28f + (170f - abs(ballX - ownGoalX)) * 0.32f).coerceAtMost(95f); targetY = ballY.coerceIn(goalBottom - 12f, goalTop + 12f) }
        if ((if (dir > 0f) ballVX < -50f else ballVX > 50f) && abs(ballVX) > 1f) {
            val t = (ownGoalX - ballX) / ballVX; if (t in 0f..2.0f) { targetY = (ballY + ballVY * t).coerceIn(goalBottom - 6f, goalTop + 6f); targetX = ownGoalX + dir * 18f }
        }
        steerToTarget(e, targetX, targetY, maxSpeedFor(e) * 1.10f, accelFor(e), delta)
    }
    private fun chaseBall(e: Entity, speedMul: Float, delta: Float) = steerToTarget(e, ballX + ballVX * 0.18f, ballY + ballVY * 0.18f, maxSpeedFor(e) * speedMul, accelFor(e), delta)
    private fun updateOffBallAI(e: Entity, delta: Float, possTeam: Int) {
        val dir = attackDir(e.team); val ownGoalX = if (dir > 0f) fieldLeft else fieldRight; val attacking = possTeam == e.team
        val group = when (e.role) { "ST", "CF", "LW", "RW" -> 3; "CM", "CDM", "CAM", "LM", "RM" -> 2; else -> 1 }
        var targetX: Float; var targetY: Float
        if (attacking) {
            targetX = baseWorldX(e) + dir * fieldW * ((when (group) { 3 -> 0.24f; 2 -> 0.15f; else -> 0.08f }) + ((ballX - centerX) / fieldW) * 0.16f)
            targetX = if (dir > 0f) targetX.coerceIn(fieldLeft + fieldW * 0.22f, fieldRight - 85f) else targetX.coerceIn(fieldLeft + 85f, fieldRight - fieldW * 0.22f)
            targetY = baseWorldY(e) + (ballY - centerY) * 0.20f; if (group == 3) targetY += (centerY - targetY) * 0.18f
        } else {
            targetX = baseWorldX(e) - dir * fieldW * (0.10f + ((ballX - centerX) / fieldW) * 0.22f); targetY = baseWorldY(e) + (ballY - centerY) * 0.28f
            if (group <= 2) { val mark = entities.filter { it.team != e.team && !it.isGK }.minByOrNull { dist2(it.x, it.y, e.x, e.y) }; if (mark != null && dist2(mark.x, mark.y, e.x, e.y) < 260f * 260f) { targetX = mark.x + (if (ownGoalX > mark.x) 1f else -1f) * 34f; targetY = mark.y } }
            targetX = targetX.coerceIn(fieldLeft + 70f, fieldRight - 70f)
        }
        steerToTarget(e, targetX, targetY.coerceIn(fieldBottom + 40f, fieldTop - 40f), maxSpeedFor(e) * (if (attacking) 0.95f else 1.02f), accelFor(e), delta)
    }
    private fun updateCelebrationBall(delta: Float) {
        val decay = exp(-0.85 * delta.toDouble()).toFloat(); ballVX *= decay; ballVY *= decay
        if (ballVX * ballVX + ballVY * ballVY < 20f) { ballVX = 0f; ballVY = 0f }
        ballX += ballVX * delta; ballY += ballVY * delta
        if (ballZ > 0f || ballVZ > 0f) { ballZ += ballVZ * delta; ballVZ -= 820f * delta; if (ballZ <= 0f) { ballZ = 0f; ballVZ = 0f } }
        val netDepth = 18f
        if (ballX + ballR > fieldRight + netDepth) { ballX = fieldRight + netDepth - ballR; ballVX = -abs(ballVX) * 0.15f }
        if (ballX - ballR < fieldLeft - netDepth) { ballX = fieldLeft - netDepth + ballR; ballVX = abs(ballVX) * 0.15f }
        if (ballY - ballR < fieldBottom) { ballY = fieldBottom + ballR; ballVY = -ballVY * 0.4f }
        if (ballY + ballR > fieldTop) { ballY = fieldTop - ballR; ballVY = -ballVY * 0.4f }
    }
    private fun update(delta: Float) {
        if (paused) return
        if (netRippleTimer > 0f) netRippleTimer = max(0f, netRippleTimer - delta); if (saveBannerTimer > 0f) saveBannerTimer = max(0f, saveBannerTimer - delta)
        if (shootCharging) shootCharge = (shootCharge + delta * 1.25f).coerceAtMost(1f); if (manualTimer > 0f) manualTimer -= delta; if (slideCooldown > 0f) slideCooldown = max(0f, slideCooldown - delta)
        val it = subBanners.iterator(); while (it.hasNext()) { val b = it.next(); b.timer -= delta; if (b.timer <= 0f) it.remove() }
        if (gameOver || halftimePaused) return
        if (resetTimer > 0f) { resetTimer -= delta; updateCelebrationBall(delta); if (resetTimer <= 0f) resetPositions(); return }
        timeLeft -= delta; if (timeLeft <= 0f) { timeLeft = 0f; gameOver = true; return }
        performAutoSubIfNeeded(); performAISubIfNeeded(delta)
        if (!halftimeDone && totalSeconds >= 30f && timeLeft <= totalSeconds * 0.5f) { halftimePaused = true; buildLiveMatches(); resetPositions(); return }
        if (slideTimer > 0f) slideTimer = max(0f, slideTimer - delta)
        if (gkDiveTimer > 0f) { gkDiveTimer = max(0f, gkDiveTimer - delta); if (gkDiveTimer == 0f) gkDiveTeam = -1 }
        if (possessor == null && gkDiveTimer <= 0f && resetTimer <= 0f && sqrt(ballVX * ballVX + ballVY * ballVY) > 185f && ballZ < 55f) {
            if (ballVX < -140f) {
                val defendTeam = if (attackDir(0) > 0f) 0 else 1; val gk = entities.firstOrNull { it.team == defendTeam && it.isGK }
                if (gk != null && abs(ballX - fieldLeft) < 340f) { val predY = (ballY + ballVY * ((fieldLeft - ballX) / ballVX).coerceIn(0f, 1.4f)).coerceIn(goalBottom - 36f, goalTop + 36f); if (predY in (goalBottom - 40f)..(goalTop + 40f)) { gkDiveTeam = defendTeam; gkDiveTimer = gkDiveDuration; gkDiveTargetY = predY.coerceIn(fieldBottom + gk.radius, fieldTop - gk.radius); gkDiveDir = if (gkDiveTargetY >= gk.y) 1f else -1f } }
            }
            if (gkDiveTimer <= 0f && ballVX > 140f) {
                val defendTeam = if (attackDir(1) > 0f) 0 else 1; val gk = entities.firstOrNull { it.team == defendTeam && it.isGK }
                if (gk != null && abs(fieldRight - ballX) < 340f) { val predY = (ballY + ballVY * ((fieldRight - ballX) / ballVX).coerceIn(0f, 1.4f)).coerceIn(goalBottom - 36f, goalTop + 36f); if (predY in (goalBottom - 40f)..(goalTop + 40f)) { gkDiveTeam = defendTeam; gkDiveTimer = gkDiveDuration; gkDiveTargetY = predY.coerceIn(fieldBottom + gk.radius, fieldTop - gk.radius); gkDiveDir = if (gkDiveTargetY >= gk.y) 1f else -1f } }
            }
        }
        if (oneTwoTimer > 0f) { oneTwoTimer -= delta; if (oneTwoDelay > 0f) oneTwoDelay -= delta; if (oneTwoTimer <= 0f) { oneTwoRunner = null; oneTwoReceiver = null } }
        val ctrlSt = controlledEntity(); val movingSt = !aiHelpEnabled && joyActive && (joyVectorX * joyVectorX + joyVectorY * joyVectorY) > 0.02f
        stamina = (stamina + (if (speedBoost && movingSt && ctrlSt != null && !ctrlSt.isGK) -22f else 13f) * delta).coerceIn(0f, 100f); if (stamina <= 0f) speedBoost = false
        for (e in entities) { if (e.noControlTimer > 0f) e.noControlTimer = max(0f, e.noControlTimer - delta); if (e.kickCooldown > 0f) e.kickCooldown = max(0f, e.kickCooldown - delta) }
        val controlled = controlledEntity(); possessor = computePossessor(controlled)
        val pNow = possessor
        if (oneTwoTimer > 0f && oneTwoDelay <= 0f && pNow != null && pNow === oneTwoReceiver) {
            oneTwoRunner?.let { runner -> val tx = (runner.x + attackDir(runner.team) * 70f).coerceIn(fieldLeft + 60f, fieldRight - 60f); val ty = (runner.y + (runner.y - centerY) * 0.15f).coerceIn(fieldBottom + 45f, fieldTop - 45f); val vx = tx - pNow.x; val vy = ty - pNow.y; val d = max(1f, sqrt(vx * vx + vy * vy)); kickBall(pNow, vx / d * (d * 0.95f).coerceIn(170f, 245f), vy / d * (d * 0.95f).coerceIn(170f, 245f), 0f, false); switchTo(runner) }
            oneTwoTimer = 0f; oneTwoRunner = null; oneTwoReceiver = null; oneTwoDelay = 0f
        }
        val pSlide = possessor
        if (slideTimer > 0f && controlled != null && pSlide != null && pSlide.team != controlled.team && dist(controlled.x, controlled.y, pSlide.x, pSlide.y) < controlled.radius + pSlide.radius + 26f) {
            pSlide.noControlTimer = 0.55f; ballVX = attackDir(controlled.team) * 150f + slideDirX * 90f; ballVY = slideDirY * 90f; ballZ = 0f; ballVZ = 0f; possessor = null; lastKickerName = controlled.name; lastKickerTeam = controlled.team; controlled.noControlTimer = 0f
        }
        val poss = possessor
        if (poss != null) { lastKickerName = poss.name; lastKickerTeam = poss.team; if (!(!aiHelpEnabled && poss === controlled && joyActive) && (poss.team == 1 || poss !== controlled || poss.isGK)) updateAIBallCarrier(poss, delta) }
        val homeNear = nearestToBall(0); val awayNear = nearestToBall(1); val activePoss = possessor
        if (activePoss != null) { if (activePoss.team == 0) homePossessionTime += delta else awayPossessionTime += delta }
        else if (homeNear != null && awayNear != null) { if (dist2(homeNear.x, homeNear.y, ballX, ballY) < dist2(awayNear.x, awayNear.y, ballX, ballY)) homePossessionTime += delta else awayPossessionTime += delta }
        val boostActive = !aiHelpEnabled && speedBoost && stamina > 0f; val boostMul = if (boostActive) 1.18f else 1f; val possTeam = activePoss?.team ?: -1
        for (e in entities) {
            val teamNearest = if (e.team == 0) homeNear else awayNear
            when {
                e === controlled && slideTimer > 0f -> { steerVelocity(e, slideDirX * 190f * (slideTimer / 0.42f).coerceIn(0.35f, 1f), slideDirY * 190f * (slideTimer / 0.42f).coerceIn(0.35f, 1f), 420f, delta); faceToward(e, slideDirX, slideDirY, delta) }
                e === controlled && joyActive -> { val jLen = sqrt(joyVectorX * joyVectorX + joyVectorY * joyVectorY); val maxSp = maxSpeedFor(e) * boostMul * jLen.coerceAtMost(1f); steerVelocity(e, if (jLen > 0.001f) joyVectorX / jLen * maxSp else 0f, if (jLen > 0.001f) joyVectorY / jLen * maxSp else 0f, accelFor(e) * (if (boostActive) 1.12f else 1f), delta); if (jLen > 0.12f) faceToward(e, joyVectorX, joyVectorY, delta) }
                e === activePoss && e === controlled -> steerVelocity(e, 0f, 0f, accelFor(e) * 1.3f, delta)
                e === activePoss -> if (e.isGK) steerVelocity(e, 0f, 0f, accelFor(e), delta) else aiCarrierMove(e, delta)
                e.isGK && e.team == gkDiveTeam && gkDiveTimer > 0f -> { val rem = gkDiveTimer.coerceAtLeast(0.06f); val dy = gkDiveTargetY - e.y; steerVelocity(e, ((attackDir(e.team) * 20f + (if (attackDir(e.team) > 0f) fieldLeft else fieldRight) - e.x) / rem).coerceIn(-90f, 90f), (dy / rem).coerceIn(-290f, 290f), 680f, delta); if (abs(dy) > 4f) gkDiveDir = if (dy >= 0f) 1f else -1f }
                e.isGK -> updateGK(e, delta)
                e === oneTwoRunner && oneTwoTimer > 0f && e !== controlled -> steerToTarget(e, (e.x + attackDir(e.team) * 200f).coerceIn(fieldLeft + 50f, fieldRight - 50f), (e.y + (centerY - e.y) * 0.25f).coerceIn(fieldBottom + 40f, fieldTop - 40f), maxSpeedFor(e) * 1.02f, accelFor(e), delta)
                e === controlled -> chaseBall(e, 0.88f, delta); e === teamNearest && possTeam != e.team -> chaseBall(e, 0.98f, delta); else -> updateOffBallAI(e, delta, possTeam)
            }
            integrateEntity(e, delta)
        }
        separatePlayers()
        val possAfter = possessor
        if (possAfter != null) {
            val ahead = possAfter.radius + ballR + 6f; val lerp = min(1f, 20f * delta)
            ballX += (possAfter.x + possAfter.faceX * ahead - ballX) * lerp; ballY += (possAfter.y + possAfter.faceY * ahead - ballY) * lerp
            ballVX = possAfter.vx; ballVY = possAfter.vy; ballZ = 0f; ballVZ = 0f
            if (attackDir(possAfter.team) > 0f) ballX = max(ballX, fieldLeft + ballR) else ballX = min(ballX, fieldRight - ballR)
            if (ballY !in goalBottom..goalTop) ballX = ballX.coerceIn(fieldLeft + ballR, fieldRight - ballR); ballY = ballY.coerceIn(fieldBottom + ballR, fieldTop - ballR)
        } else updateFreeBall(delta)
        val inGoalMouth = ballY in goalBottom..goalTop; val minute = currentMatchMinute().coerceIn(1, 90)
        if (ballX + ballR >= fieldRight && inGoalMouth && ballZ < 40f) { val s = directTeam; if (s == 0) playerScore++ else opponentScore++; goals.add(GoalEvent(lastKickerName.ifEmpty { if (s == 0) "Player" else "Opponent" }, s, minute)); goalSideRight = true; netRippleSideRight = true; netRippleTimer = 1.2f; resetTimer = 1.9f; possessor = null; if (ballVX < 40f) ballVX = 130f; return }
        if (ballX - ballR <= fieldLeft && inGoalMouth && ballZ < 40f) { val s = 1 - directTeam; if (s == 0) playerScore++ else opponentScore++; goals.add(GoalEvent(lastKickerName.ifEmpty { if (s == 0) "Player" else "Opponent" }, s, minute)); goalSideRight = false; netRippleSideRight = false; netRippleTimer = 1.2f; resetTimer = 1.9f; possessor = null; if (ballVX > -40f) ballVX = -130f }
    }
    private fun parryBallFromGoal(gk: Entity, ballSpeed: Float, isDivingSave: Boolean) {
        val outwardX = attackDir(gk.team); val lateralY = if (abs(ballY - centerY) > 18f) (if (ballY >= centerY) 1f else -1f) else (if ((gk.number % 2) == 0) 1f else -1f)
        val parrySpeed = (ballSpeed * if (isDivingSave) 0.62f else 0.45f).coerceIn(135f, 260f)
        ballX = (gk.x + outwardX * (gk.radius + ballR + 8f)).coerceIn(fieldLeft + ballR, fieldRight - ballR); ballY = (ballY + lateralY * 10f).coerceIn(fieldBottom + ballR, fieldTop - ballR)
        ballVX = outwardX * parrySpeed * 0.88f; ballVY = lateralY * parrySpeed * 0.56f; ballZ = max(ballZ, if (isDivingSave) 14f else 8f); ballVZ = if (isDivingSave) 95f else 55f
        gk.noControlTimer = 0.42f; gk.kickCooldown = max(gk.kickCooldown, 0.55f); lastKickerName = gk.name; lastKickerTeam = gk.team; possessor = null
        if (ballSpeed >= 155f || isDivingSave) { saveBannerTimer = saveBannerDuration; saveBannerKeeper = gk.name; saveBannerTeam = gk.team }
    }
    private fun updateFreeBall(delta: Float) {
        val speed = sqrt(ballVX * ballVX + ballVY * ballVY)
        if (speed > 0.01f) { val d = exp(-1.15 * delta.toDouble()).toFloat(); ballVX *= d; ballVY *= d }
        if (ballVX * ballVX + ballVY * ballVY < 25f) { ballVX = 0f; ballVY = 0f }
        ballX += ballVX * delta; ballY += ballVY * delta
        if (ballZ > 0f || ballVZ > 0f) { ballZ += ballVZ * delta; ballVZ -= 820f * delta; if (ballZ <= 0f) { ballZ = 0f; ballVZ = 0f } }
        val inMouth = ballY in goalBottom..goalTop
        if (ballY - ballR < fieldBottom) { ballY = fieldBottom + ballR; ballVY = -ballVY * 0.7f }; if (ballY + ballR > fieldTop) { ballY = fieldTop - ballR; ballVY = -ballVY * 0.7f }
        val netDepth = 18f
        if (!inMouth) { if (ballX - ballR < fieldLeft) { ballX = fieldLeft + ballR; ballVX = -ballVX * 0.7f }; if (ballX + ballR > fieldRight) { ballX = fieldRight - ballR; ballVX = -ballVX * 0.7f } }
        else { if (ballX - ballR < fieldLeft - netDepth) { ballX = fieldLeft - netDepth + ballR; ballVX = -ballVX * 0.5f }; if (ballX + ballR > fieldRight + netDepth) { ballX = fieldRight + netDepth - ballR; ballVX = -ballVX * 0.5f } }
        val ballSpeed = sqrt(ballVX * ballVX + ballVY * ballVY)
        if (ballSpeed > 155f && ballZ < 58f && gkDiveTimer > 0f && gkDiveTeam != -1) {
            val divingGK = entities.firstOrNull { it.isGK && it.team == gkDiveTeam }
            if (divingGK != null && (if (attackDir(divingGK.team) > 0f) ballVX < -60f else ballVX > 60f) && dist(divingGK.x, divingGK.y, ballX, ballY) < divingGK.radius + ballR + 22f) { parryBallFromGoal(divingGK, ballSpeed, true); return }
        }
        if (ballSpeed > 140f && ballZ < 42f) for (e in entities) if (e.isGK && (if (attackDir(e.team) > 0f) ballVX < -90f else ballVX > 90f) && dist(e.x, e.y, ballX, ballY) < 62f) { parryBallFromGoal(e, ballSpeed, false); return }
        for (e in entities) {
            if (e.noControlTimer > 0f) continue; val d = dist(e.x, e.y, ballX, ballY)
            if (d < e.radius + ballR && d > 0.01f && ballZ < 34f) {
                val overlap = e.radius + ballR - d; val nx = (ballX - e.x) / d; val ny = (ballY - e.y) / d
                ballX += nx * overlap; ballY += ny * overlap; val vn = ballVX * nx + ballVY * ny
                if (vn < 0f) { ballVX -= 1.4f * vn * nx; ballVY -= 1.4f * vn * ny }
                ballVX += e.vx * 0.4f; ballVY += e.vy * 0.4f; lastKickerName = e.name; lastKickerTeam = e.team
            }
        }
    }

    private fun drawLeagueEmblem(shapes: ShapeRenderer, cx: Float, cy: Float, r: Float) {
        shapes.setColor(0f, 0f, 0f, 0.55f); shapes.circle(cx, cy, r + 4f, 36)
        shapes.setColor(Palette.ACCENT_GOLD.r, Palette.ACCENT_GOLD.g, Palette.ACCENT_GOLD.b, 0.95f); shapes.circle(cx, cy, r, 36)
        shapes.setColor(0.06f, 0.09f, 0.15f, 0.96f); shapes.circle(cx, cy, r - 3.5f, 36)
    }

    private fun drawRadar(shapes: ShapeRenderer, w: Float, h: Float) {
        val rw = 246f; val rh = 86f
        val rx = w / 2f - rw / 2f; val ry = 14f
        roundedRect(shapes, rx - 2f, ry - 2f, rw + 4f, rh + 4f, 10f, Color(1f, 1f, 1f, 0.18f))
        roundedRect(shapes, rx, ry, rw, rh, 9f, Color(0.07f, 0.27f, 0.11f, 0.88f))

        shapes.setColor(1f, 1f, 1f, 0.35f)
        shapes.rect(rx + rw * 0.5f - 1f, ry + 4f, 2f, rh - 8f)
        shapes.circle(rx + rw * 0.5f, ry + rh * 0.5f, 11f, 24)
        shapes.rect(rx + 4f, ry + rh * 0.24f, 24f, rh * 0.52f)
        shapes.rect(rx + rw - 28f, ry + rh * 0.24f, 24f, rh * 0.52f)

        val ctrl = controlledEntity()
        for (e in entities) {
            val nx = ((e.x - fieldLeft) / fieldW).coerceIn(0f, 1f)
            val ny = ((e.y - fieldBottom) / fieldH).coerceIn(0f, 1f)
            val px = rx + 6f + nx * (rw - 12f)
            val py = ry + 6f + ny * (rh - 12f)
            val col = if (e.team == 0) homeColor else awayColor
            shapes.setColor(col.r, col.g, col.b, 0.96f)
            shapes.circle(px, py, if (e === ctrl) 4.8f else 3.3f, 14)
            if (e === ctrl) {
                shapes.setColor(Palette.ACCENT_GOLD.r, Palette.ACCENT_GOLD.g, Palette.ACCENT_GOLD.b, 0.95f)
                shapes.circle(px, py, 6.2f, 16)
            }
        }
        val bnx = ((ballX - fieldLeft) / fieldW).coerceIn(0f, 1f)
        val bny = ((ballY - fieldBottom) / fieldH).coerceIn(0f, 1f)
        shapes.setColor(1f, 1f, 0.25f, 1f)
        shapes.circle(rx + 6f + bnx * (rw - 12f), ry + 6f + bny * (rh - 12f), 3.6f, 14)
    }

    private fun drawHudShapes(shapes: ShapeRenderer, proj: Matrix4, w: Float, h: Float) {
        shapes.projectionMatrix = proj
        shapes.begin(ShapeRenderer.ShapeType.Filled)

        val pauseBg = if (paused) Color(0.16f, 0.26f, 0.44f, 0.96f) else Color(0.05f, 0.08f, 0.14f, 0.90f)
        roundedRect(shapes, pauseRect.x - 1.5f, pauseRect.y - 1.5f, pauseRect.width + 3f, pauseRect.height + 3f, 11f, Color(1f, 1f, 1f, 0.22f))
        roundedRect(shapes, pauseRect.x, pauseRect.y, pauseRect.width, pauseRect.height, 10f, pauseBg)
        shapes.setColor(1f, 1f, 1f, 0.96f)
        shapes.rect(pauseRect.x + 15f, pauseRect.y + 12f, 6.5f, 24f)
        shapes.rect(pauseRect.x + 29f, pauseRect.y + 12f, 6.5f, 24f)

        val aiBg = if (aiHelpEnabled) Color(0.14f, 0.62f, 0.32f, 0.96f) else Color(0.05f, 0.08f, 0.14f, 0.90f)
        roundedRect(shapes, aiHelpRect.x - 1.5f, aiHelpRect.y - 1.5f, aiHelpRect.width + 3f, aiHelpRect.height + 3f, 11f, Color(1f, 1f, 1f, 0.18f))
        roundedRect(shapes, aiHelpRect.x, aiHelpRect.y, aiHelpRect.width, aiHelpRect.height, 10f, aiBg)

        val sbW = 560f; val sbX = w / 2f - sbW / 2f; val sbY = h - 78f; val sbH = 50f
        roundedRect(shapes, sbX - 2f, sbY - 2f, sbW + 4f, sbH + 4f, 14f, Color(1f, 1f, 1f, 0.16f))
        roundedRect(shapes, sbX, sbY, sbW, sbH, 13f, Color(0.04f, 0.07f, 0.12f, 0.95f))
        roundedRect(shapes, sbX + 8f, sbY + 5f, 120f, 40f, 9f, Color(homeColor.r * 0.45f, homeColor.g * 0.45f, homeColor.b * 0.45f, 1f))
        roundedRect(shapes, sbX + sbW - 128f, sbY + 5f, 120f, 40f, 9f, Color(awayColor.r * 0.45f, awayColor.g * 0.45f, awayColor.b * 0.45f, 1f))
        roundedRect(shapes, sbX + 132f, sbY + 5f, 64f, 40f, 8f, Color(0.94f, 0.97f, 1f, 1f))
        roundedRect(shapes, sbX + sbW - 196f, sbY + 5f, 64f, 40f, 8f, Color(0.94f, 0.97f, 1f, 1f))
        drawLeagueEmblem(shapes, w / 2f, sbY + sbH / 2f + 0.5f, 20f)

        val cw = 140f; val ch = 30f; val cxp = w / 2f - cw / 2f; val cyp = sbY - 34f
        roundedRect(shapes, cxp, cyp, cw, ch, 9f, Color(0.04f, 0.07f, 0.12f, 0.95f))

        val possW = 320f; val possX = w / 2f - possW / 2f; val possY = cyp - 14f
        val homeFrac = (homePossessionTime / max(0.001f, homePossessionTime + awayPossessionTime)).coerceIn(0.05f, 0.95f)
        roundedRect(shapes, possX, possY, possW * homeFrac, 6f, 3f, homeColor.cpy())
        roundedRect(shapes, possX + possW * homeFrac, possY, possW * (1f - homeFrac), 6f, 3f, awayColor.cpy())

        val controlsEnabled = !aiHelpEnabled; val ctrlAlpha = if (controlsEnabled) 1f else 0.32f
        roundedRect(shapes, boostRect.x, boostRect.y, boostRect.width, boostRect.height, 10f, if (controlsEnabled && speedBoost && stamina > 0f) Color(0.14f, 0.62f, 0.30f, 0.96f) else Color(0.05f, 0.08f, 0.14f, 0.90f * ctrlAlpha))
        val stFrac = (stamina / 100f).coerceIn(0f, 1f)
        roundedRect(shapes, boostRect.x + 6f, boostRect.y + 5f, (boostRect.width - 12f) * stFrac, 4f, 2f, if (stFrac > 0.25f) Color(0.28f, 0.92f, 0.48f, 0.95f * ctrlAlpha) else Color(1f, 0.42f, 0.20f, 0.95f * ctrlAlpha))

        shapes.setColor(1f, 1f, 1f, 0.14f * ctrlAlpha); shapes.circle(joyCenterX, joyCenterY, joyOuterR + 5f, 48)
        shapes.setColor(0.06f, 0.10f, 0.17f, 0.62f * ctrlAlpha); shapes.circle(joyCenterX, joyCenterY, joyOuterR - 4f, 48)
        val kx = joyCenterX + joyVectorX * (joyOuterR - joyKnobR * 0.55f); val ky = joyCenterY + joyVectorY * (joyOuterR - joyKnobR * 0.55f)
        shapes.setColor(0.88f, 0.93f, 0.98f, 0.90f * ctrlAlpha); shapes.circle(kx, ky, joyKnobR, 36)

        val hasBall = controlsEnabled && possessor?.team == 0
        fun drawFcBtn(cx: Float, cy: Float, r: Float, pressed: Boolean, accent: Color, enabled: Boolean) {
            val a = if (enabled) 1f else 0.25f
            shapes.setColor(accent.r, accent.g, accent.b, (if (pressed) 0.85f else 0.55f) * a); shapes.circle(cx, cy, r + 4f, 44)
            shapes.setColor(0.09f, 0.13f, 0.20f, 0.92f * a); shapes.circle(cx, cy, r * (if (pressed) 0.93f else 1f), 44)
        }
        drawFcBtn(btnTX, btnTY, btnTR, btnTPointer != -1, Color(1f, 0.28f, 0.30f, 1f), controlsEnabled && !hasBall)
        drawFcBtn(btnSX, btnSY, btnSR, btnSPointer != -1, Color(0.82f, 0.88f, 1f, 1f), controlsEnabled)
        drawFcBtn(btnOX, btnOY, btnOR, btnOPointer != -1, Color(0.78f, 0.52f, 1f, 1f), hasBall)
        drawFcBtn(btnBX, btnBY, btnBR, btnBPointer != -1, Color(0.20f, 0.72f, 1f, 1f), hasBall)
        drawFcBtn(btnCX, btnCY, btnCR, btnCPointer != -1, Color(0.24f, 0.86f, 0.48f, 1f), hasBall)
        drawFcBtn(btnAX, btnAY, btnAR, shootCharging || btnAPointer != -1, Color(1f, 0.52f, 0.16f, 1f), hasBall || shootCharging)

        if (shootCharging && shootCharge > 0.01f) {
            shapes.setColor(1f, 0.58f, 0.18f, 0.85f)
            shapes.circle(btnAX, btnAY, btnAR + 6f + shootCharge * 18f, 40)
        }

        var bannerY = h - 148f
        for (b in subBanners) {
            val alpha = (b.timer / 0.6f).coerceIn(0f, 1f)
            roundedRect(shapes, w - 332f, bannerY, 308f, 34f, 8f, Color(0.05f, 0.09f, 0.16f, 0.88f * alpha))
            bannerY -= 40f
        }

        if (saveBannerTimer > 0f) {
            val alpha = (saveBannerTimer / 0.35f).coerceIn(0f, 1f)
            roundedRect(shapes, w / 2f - 170f, h * 0.64f, 340f, 44f, 10f, Color(0.06f, 0.12f, 0.22f, 0.92f * alpha))
        }

        drawRadar(shapes, w, h)
        shapes.end()
    }

    private fun drawHudText(w: Float, h: Float) {
        val sbW = 560f; val sbX = w / 2f - sbW / 2f; val sbY = h - 78f
        val homeBadgeDrawn = ScreenArt.drawTeamBadge(game.batch, homeTeam.name, sbX + 34f, sbY + 25f, 14f, homeTeam.short)
        drawCentered(homeTeam.short, sbX + (if (homeBadgeDrawn) 82f else 68f), sbY + 26f, 0.84f, Color.WHITE)
        drawCentered("$playerScore", sbX + 164f, sbY + 26f, 1.35f, Color(0.05f, 0.08f, 0.14f, 1f))
        drawCentered("$opponentScore", sbX + sbW - 164f, sbY + 26f, 1.35f, Color(0.05f, 0.08f, 0.14f, 1f))
        val awayBadgeDrawn = ScreenArt.drawTeamBadge(game.batch, awayTeam.name, sbX + sbW - 34f, sbY + 25f, 14f, awayTeam.short)
        drawCentered(awayTeam.short, sbX + sbW - (if (awayBadgeDrawn) 82f else 68f), sbY + 26f, 0.84f, Color.WHITE)
        drawCentered(pesClockText(), w / 2f, sbY - 19f, 0.72f, Color(0.95f, 0.97f, 1f, 0.95f))

        drawCentered(if (aiHelpEnabled) "AI: ON" else "AI HELP", aiHelpRect.x + aiHelpRect.width / 2f, aiHelpRect.y + aiHelpRect.height / 2f, 0.62f, Color.WHITE)
        drawLeft("SPRINT", boostRect.x + 28f, boostRect.y + boostRect.height / 2f + 2f, 0.60f, Color.WHITE)

        drawCentered("T", btnTX, btnTY, 0.72f, Color.WHITE)
        drawCentered("S", btnSX, btnSY, 0.72f, Color.WHITE)
        drawCentered("1-2", btnOX, btnOY, 0.62f, Color.WHITE)
        drawCentered("B", btnBX, btnBY, 0.82f, Color.WHITE)
        drawCentered("C", btnCX, btnCY, 0.82f, Color.WHITE)
        drawCentered("A", btnAX, btnAY, 1.15f, Color.WHITE)

        var bannerY = h - 131f
        for (b in subBanners) {
            val alpha = (b.timer / 0.6f).coerceIn(0f, 1f)
            drawLeft("${b.teamShort} SUB: ${b.playerIn} ▲  ${b.playerOut} ▼", w - 320f, bannerY, 0.56f, Color(0.92f, 0.98f, 1f, alpha))
            bannerY -= 40f
        }
        if (saveBannerTimer > 0f) {
            val alpha = (saveBannerTimer / 0.35f).coerceIn(0f, 1f)
            val tShort = if (saveBannerTeam == 0) homeTeam.short else awayTeam.short
            drawCentered("GREAT SAVE! $saveBannerKeeper ($tShort)", w / 2f, h * 0.64f + 22f, 0.78f, Color(1f, 0.92f, 0.35f, alpha))
        }

        val perfText = String.format(Locale.US, "%.0f FPS  %.1fms  %d calls", smoothedFps, smoothedFrameMs, lastRenderCalls)
        drawLeft(perfText, 88f, h - 48f, 0.48f, Color(0.75f, 0.95f, 0.82f, 0.9f))
    }

    private fun drawPauseOverlay(shapes: ShapeRenderer, proj: Matrix4, w: Float, h: Float) {
        updateOverlayRects(w, h)
        val px = w / 2f - 520f; val py = h / 2f - 285f; val pw = 1040f; val ph = 570f

        shapes.projectionMatrix = proj
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        shapes.setColor(0f, 0f, 0f, 0.68f); shapes.rect(0f, 0f, w, h)
        roundedRect(shapes, px, py, pw, ph, 16f, Color(0.06f, 0.09f, 0.16f, 0.98f))
        roundedRect(shapes, px + 22f, py + 86f, 424f, 412f, 12f, Color(0.09f, 0.14f, 0.24f, 0.96f))
        roundedRect(shapes, px + 466f, py + 86f, 552f, 412f, 12f, Color(0.09f, 0.14f, 0.24f, 0.96f))

        val homeEntities = entities.filter { it.team == 0 }
        for (i in pauseStarterRects.indices) {
            val r = pauseStarterRects[i]
            val selected = selectedOutEntityIndex == i
            roundedRect(shapes, r.x, r.y, r.width, r.height, 6f, if (selected) Color(0.88f, 0.62f, 0.14f, 0.96f) else Color(0.14f, 0.21f, 0.34f, 0.95f))
        }
        for (i in pauseBenchRects.indices) {
            val r = pauseBenchRects[i]
            roundedRect(shapes, r.x, r.y, r.width, r.height, 6f, if (selectedOutEntityIndex >= 0) Color(0.14f, 0.45f, 0.28f, 0.95f) else Color(0.12f, 0.17f, 0.26f, 0.85f))
        }
        roundedRect(shapes, pauseResumeRect.x, pauseResumeRect.y, pauseResumeRect.width, pauseResumeRect.height, 10f, Color(0.14f, 0.62f, 0.32f, 0.98f))
        roundedRect(shapes, pauseExitRect.x, pauseExitRect.y, pauseExitRect.width, pauseExitRect.height, 10f, Color(0.72f, 0.20f, 0.22f, 0.98f))
        shapes.end()

        game.batch.projectionMatrix = proj
        game.batch.begin()
        drawLeft("MATCH CENTRE — ${competitionTitle()}", px + 26f, py + ph - 36f, 0.95f, Palette.ACCENT_GOLD)
        drawRight("${homeTeam.short} $playerScore - $opponentScore ${awayTeam.short}  •  ${currentMatchMinute()}'", px + pw - 26f, py + ph - 36f, 0.82f, Color.WHITE)

        val totalP = (homePossessionTime + awayPossessionTime).coerceAtLeast(0.001f)
        val hPct = ((homePossessionTime / totalP) * 100f).toInt()
        drawLeft("STATS & TIMELINE", px + 42f, py + 474f, 0.78f, Palette.ACCENT_GOLD)
        drawLeft("Possession: ${hPct}%  -  ${100 - hPct}%", px + 42f, py + 432f, 0.68f, Color.WHITE)
        drawLeft("Shots: $homeShots  -  $awayShots", px + 42f, py + 398f, 0.68f, Color.WHITE)
        drawLeft("Subs Used: ${subHistory.size} / $MAX_SUBS", px + 42f, py + 364f, 0.68f, Color.WHITE)
        var gy = py + 322f
        for (g in goals.takeLast(6)) {
            val tLabel = if (g.team == 0) homeTeam.short else awayTeam.short
            drawLeft("⚽ ${g.minute}' ${g.scorer} ($tLabel)", px + 42f, gy, 0.62f, Color(0.95f, 0.92f, 0.65f, 1f))
            gy -= 30f
        }

        drawLeft("SQUAD & SUBSTITUTIONS (Tap starter, then bench)", px + 482f, py + 474f, 0.74f, Palette.ACCENT_GOLD)
        for (i in pauseStarterRects.indices) {
            val r = pauseStarterRects[i]; val e = homeEntities[i]
            drawLeft("#${e.number} ${e.role}  ${e.name} (${e.rating})", r.x + 8f, r.y + r.height / 2f, 0.56f, Color.WHITE)
        }
        for (i in pauseBenchRects.indices) {
            val r = pauseBenchRects[i]; val p = benchPlayers[i]
            drawLeft("SUB #${p.number} ${p.position}  ${p.name} (${p.rating})", r.x + 8f, r.y + r.height / 2f, 0.56f, Color(0.92f, 1f, 0.95f, 1f))
        }

        drawCentered("RESUME", pauseResumeRect.x + pauseResumeRect.width / 2f, pauseResumeRect.y + pauseResumeRect.height / 2f, 0.80f, Color.WHITE)
        drawCentered("EXIT TO MENU", pauseExitRect.x + pauseExitRect.width / 2f, pauseExitRect.y + pauseExitRect.height / 2f, 0.74f, Color.WHITE)
        game.batch.end()
    }

    private fun drawHalftimeOverlay(shapes: ShapeRenderer, proj: Matrix4, w: Float, h: Float) {
        updateOverlayRects(w, h)
        val px = w / 2f - 540f; val py = h / 2f - 295f; val pw = 1080f; val ph = 590f

        shapes.projectionMatrix = proj
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        shapes.setColor(0f, 0f, 0f, 0.74f); shapes.rect(0f, 0f, w, h)
        roundedRect(shapes, px, py, pw, ph, 16f, Color(0.06f, 0.10f, 0.18f, 0.98f))
        roundedRect(shapes, px + 24f, py + 94f, 456f, 412f, 12f, Color(0.10f, 0.15f, 0.26f, 0.96f))
        roundedRect(shapes, px + 498f, py + 94f, 558f, 412f, 12f, Color(0.10f, 0.15f, 0.26f, 0.96f))
        for (i in liveMatchRects.indices) {
            val r = liveMatchRects[i]
            roundedRect(shapes, r.x, r.y, r.width, r.height, 8f, if (selectedLiveMatch == i) Color(0.18f, 0.34f, 0.56f, 0.98f) else Color(0.13f, 0.19f, 0.30f, 0.92f))
        }
        roundedRect(shapes, continueHalfRect.x, continueHalfRect.y, continueHalfRect.width, continueHalfRect.height, 11f, Color(0.14f, 0.62f, 0.32f, 0.98f))
        shapes.end()

        game.batch.projectionMatrix = proj
        game.batch.begin()
        ScreenArt.drawTeamBadge(game.batch, homeTeam.name, w / 2f - 210f, py + ph - 38f, 16f, homeTeam.short)
        drawCentered("HALF-TIME  •  ${homeTeam.short} $playerScore - $opponentScore ${awayTeam.short}", w / 2f, py + ph - 38f, 1.05f, Palette.ACCENT_GOLD)
        ScreenArt.drawTeamBadge(game.batch, awayTeam.name, w / 2f + 210f, py + ph - 38f, 16f, awayTeam.short)
        val totalP = (homePossessionTime + awayPossessionTime).coerceAtLeast(0.001f)
        val hPct = ((homePossessionTime / totalP) * 100f).toInt()
        drawLeft("FIRST HALF SUMMARY", px + 42f, py + 476f, 0.80f, Palette.ACCENT_GOLD)
        drawLeft("Possession: ${hPct}%  -  ${100 - hPct}%", px + 42f, py + 428f, 0.72f, Color.WHITE)
        drawLeft("Shots: $homeShots  -  $awayShots", px + 42f, py + 388f, 0.72f, Color.WHITE)
        drawLeft("Sides flip for the 2nd half.", px + 42f, py + 344f, 0.66f, Color(0.75f, 0.90f, 1f, 1f))

        drawLeft("AROUND THE LEAGUE (HT)", px + 514f, py + 476f, 0.80f, Palette.ACCENT_GOLD)
        if (liveMatches.isEmpty()) drawLeft("Friendly match — no other fixtures.", px + 514f, py + 380f, 0.68f, Color(0.8f, 0.86f, 0.95f, 1f))
        else {
            for (i in liveMatches.indices) {
                val m = liveMatches[i]; val r = liveMatchRects[i]
                drawLeft("${m.homeTeam.short} ${m.homeScore} - ${m.awayScore} ${m.awayTeam.short}  (${m.minute}')", r.x + 14f, r.y + r.height / 2f, 0.66f, Color.WHITE)
            }
        }
        drawCentered("START 2ND HALF", continueHalfRect.x + continueHalfRect.width / 2f, continueHalfRect.y + continueHalfRect.height / 2f, 0.82f, Color.WHITE)
        game.batch.end()
    }

    private fun drawGameOverOverlay(shapes: ShapeRenderer, proj: Matrix4, w: Float, h: Float) {
        updateOverlayRects(w, h)
        val px = w / 2f - 480f; val py = h / 2f - 270f; val pw = 960f; val ph = 540f

        shapes.projectionMatrix = proj
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        shapes.setColor(0f, 0f, 0f, 0.78f); shapes.rect(0f, 0f, w, h)
        roundedRect(shapes, px, py, pw, ph, 16f, Color(0.06f, 0.09f, 0.16f, 0.98f))
        roundedRect(shapes, gameOverContinueRect.x, gameOverContinueRect.y, gameOverContinueRect.width, gameOverContinueRect.height, 11f, Color(0.16f, 0.56f, 0.92f, 0.98f))
        shapes.end()

        game.batch.projectionMatrix = proj
        game.batch.begin()
        drawCentered("FULL TIME", w / 2f, py + ph - 46f, 1.25f, Palette.ACCENT_GOLD)
        drawCentered("${homeTeam.name}  $playerScore  -  $opponentScore  ${awayTeam.name}", w / 2f, py + ph - 116f, 1.05f, Color.WHITE)
        val totalP = (homePossessionTime + awayPossessionTime).coerceAtLeast(0.001f)
        val hPct = ((homePossessionTime / totalP) * 100f).toInt()
        drawCentered("Possession: ${hPct}% - ${100 - hPct}%   |   Shots: $homeShots - $awayShots", w / 2f, py + ph - 178f, 0.76f, Color(0.84f, 0.92f, 1f, 1f))
        var gy = py + ph - 238f
        for (g in goals) {
            val tLabel = if (g.team == 0) homeTeam.short else awayTeam.short
            drawCentered("⚽ ${g.minute}' ${g.scorer} ($tLabel)", w / 2f, gy, 0.68f, Color(1f, 0.94f, 0.62f, 1f))
            gy -= 32f
        }
        drawCentered("CONTINUE TO RESULTS", gameOverContinueRect.x + gameOverContinueRect.width / 2f, gameOverContinueRect.y + gameOverContinueRect.height / 2f, 0.78f, Color.WHITE)
        game.batch.end()
    }

    private fun drawPlayerLabels() {
        val ctrl = controlledEntity()
        for (e in entities) {
            worldTo3D(e.x, e.y, p3); p3.y = 2.95f; proj2d.set(p3); cam3d.project(proj2d)
            if (e === ctrl && !gameOver) {
                val surname = e.name.trim().split(" ").lastOrNull()?.uppercase() ?: e.name
                drawCentered("${e.number} $surname", proj2d.x, proj2d.y + 38f, 0.72f, Color(1f, 0.95f, 0.72f, 1f))
            } else drawCentered("${e.number}", proj2d.x, proj2d.y + 4f, 0.52f, Color(1f, 1f, 1f, 0.78f))
        }
    }

    private fun renderNet(mb: ModelBatch, env: Environment, inst: ModelInstance, goalLineX: Float, rightSide: Boolean) {
        val rippleActive = netRippleTimer > 0f && netRippleSideRight == rightSide
        val ripple = if (rippleActive) (netRippleTimer / 1.2f).coerceIn(0f, 1f) else 0f
        val bulge = ripple * 0.16f + (if (ripple > 0f) sin((1.2f - netRippleTimer) * 26f) * ripple else 0f) * 0.09f
        inst.transform.idt().translate(goalLineX, 0f, 0f)
        if (!rightSide) inst.transform.rotate(Vector3.Y, 180f)
        inst.transform.scale(1f + bulge, 1f, 1f)
        inst.calculateTransforms(); mb.render(inst, env); lastRenderCalls++
    }

    private fun updateCamera3D(clampedDelta: Float) {
        val camMode = runCatching {
            game.settings.javaClass.getField("cameraMode").get(game.settings)?.toString()?.uppercase(Locale.US)
        }.getOrElse { "BROADCAST" }

        worldTo3D(ballX, ballY, p3)
        val distNorm = (readCameraDistanceSetting() - 10) / 90f
        val distScale = 0.72f + distNorm * 0.62f

        if (resetTimer > 0f && !gameOver) {
            val gx = if (goalSideRight) 52.5f else -52.5f
            camFollowX += (gx * 0.65f - camFollowX) * min(1f, clampedDelta * 4f)
            camFollowZ += (0f - camFollowZ) * min(1f, clampedDelta * 4f)
            camZoom += (0.78f - camZoom) * min(1f, clampedDelta * 3f)
            val zScale = distScale * camZoom
            cam3d.position.set(camFollowX, 52f * zScale, 76f * zScale)
            cam3d.lookAt(gx * 0.85f, 1.2f, 0f)
            cam3d.update()
            return
        }

        camZoom += (1f - camZoom) * min(1f, clampedDelta * 4f)
        when (camMode) {
            "SIDE", "END_TO_END" -> {
                camFollowX += ((p3.x * 0.82f).coerceIn(-42f, 42f) - camFollowX) * min(1f, clampedDelta * 5.5f)
                camFollowZ += ((p3.z * 0.35f).coerceIn(-16f, 16f) - camFollowZ) * min(1f, clampedDelta * 5.5f)
                cam3d.position.set(camFollowX, 62f * distScale, 118f * distScale)
                cam3d.lookAt(camFollowX, 0.5f, camFollowZ * 0.4f)
            }
            "BALL", "ACTION" -> {
                camFollowX += ((p3.x * 0.75f).coerceIn(-36f, 36f) - camFollowX) * min(1f, clampedDelta * 6f)
                camFollowZ += ((p3.z * 0.25f).coerceIn(-12f, 12f) - camFollowZ) * min(1f, clampedDelta * 6f)
                val zScale = distScale * 0.84f
                cam3d.position.set(camFollowX, 60f * zScale, 92f * zScale)
                cam3d.lookAt(p3.x * 0.7f, 0.8f, p3.z * 0.35f)
            }
            else -> {
                camFollowX += (((p3.x * 0.55f).coerceIn(-28f, 28f)) - camFollowX) * min(1f, clampedDelta * 4.5f)
                camFollowZ += (((p3.z * 0.12f).coerceIn(-4f, 4f)) - camFollowZ) * min(1f, clampedDelta * 4.5f)
                cam3d.position.set(camFollowX, 75f * distScale, (110f + camFollowZ) * distScale)
                cam3d.lookAt(camFollowX * 0.98f, 0.4f, 2f + camFollowZ * 0.35f)
            }
        }
        cam3d.update()
    }

    override fun render(delta: Float) {
        val clampedDelta = min(delta, 0.05f)
        perfAccumTime += clampedDelta; perfFrames++
        smoothedFrameMs = smoothedFrameMs * 0.9f + (clampedDelta * 1000f) * 0.1f
        smoothedFps = if (smoothedFrameMs > 0.1f) 1000f / smoothedFrameMs else 60f
        if (perfAccumTime >= 0.5f) {
            Gdx.app.log("UDL_PERF", String.format(Locale.US, "fps=%.1f ms=%.2f calls=%d", smoothedFps, smoothedFrameMs, lastRenderCalls))
            perfAccumTime = 0f; perfFrames = 0
        }
        lastRenderCalls = 0

        recomputeField()
        if (!initialized) { Match3D.ensureInit(); init3DInstances(); setupEntities(); resetPositions(); initialized = true }
        update(clampedDelta)

        val w = viewport.worldWidth; val h = viewport.worldHeight
        updateOverlayRects(w, h)
        updateCamera3D(clampedDelta)

        Gdx.gl.glClearColor(0.04f, 0.07f, 0.14f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT or GL20.GL_DEPTH_BUFFER_BIT)
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST); Gdx.gl.glDepthFunc(GL20.GL_LEQUAL)

        val mb = Match3D.modelBatch; val env = Match3D.environment
        mb.begin(cam3d)
        mb.render(pitchInstance, env); lastRenderCalls++
        mb.render(stadiumInstance, env); lastRenderCalls++

        crowdTime += clampedDelta
        val bobBase = 0.09f + 0.28f * (if (resetTimer > 0f && !gameOver) 1f else 0f)
        for (i in Match3D.crowdInstances.indices) {
            val inst = Match3D.crowdInstances[i]
            inst.transform.setToTranslation(0f, sin(crowdTime * 2.2f + i * 0.85f) * bobBase, 0f)
            inst.calculateTransforms(); mb.render(inst, env); lastRenderCalls++
        }

        renderNet(mb, env, rightNetInstance, 52.5f, true)
        renderNet(mb, env, leftNetInstance, -52.5f, false)

        val ctrlRender = controlledEntity()
        if (ctrlRender != null && !gameOver) {
            worldTo3D(ctrlRender.x, ctrlRender.y, p3)
            ctrlRingInstance.transform.setToTranslation(p3.x, 0.02f, p3.z).scale(1.15f, 1f, 1.15f)
            ctrlRingInstance.calculateTransforms(); mb.render(ctrlRingInstance, env); lastRenderCalls++
        }
        val possRender = possessor
        if (possRender != null && possRender !== ctrlRender && !gameOver) {
            worldTo3D(possRender.x, possRender.y, p3)
            possRingInstance.transform.setToTranslation(p3.x, 0.02f, p3.z).scale(1.05f, 1f, 1.05f)
            possRingInstance.calculateTransforms(); mb.render(possRingInstance, env); lastRenderCalls++
        }

        for (e in entities) {
            val sh = e.shadowInstance ?: continue
            worldTo3D(e.x, e.y, p3)
            sh.transform.setToTranslation(p3.x, 0.04f, p3.z).scl(1.15f)
            sh.calculateTransforms(); mb.render(sh, env); lastRenderCalls++
        }

        for (e in entities) {
            val mi = e.modelInstance ?: continue
            worldTo3D(e.x, e.y, p3)
            val angleDeg = MathUtils.atan2(e.faceX, -e.faceY) * MathUtils.radiansToDegrees
            val slideAmt = if (e === ctrlRender && slideTimer > 0f) (slideTimer / 0.42f).coerceIn(0f, 1f) else 0f
            val isSprinting = e === ctrlRender && speedBoost && e.moveBlend > 0.45f
            val isDivingGK = e.isGK && e.team == gkDiveTeam && gkDiveTimer > 0f

            mi.transform.setToTranslation(p3.x, 0.02f - 0.24f * slideAmt, p3.z)
            mi.transform.rotate(Vector3.Y, angleDeg)
            mi.transform.scl(1.22f)

            val ctrlAnim = e.animController
            if (e.isSkinned && ctrlAnim != null) {
                val desired = when {
                    isDivingGK -> "gk_dive"
                    slideAmt > 0f -> "slide"
                    isSprinting -> "sprint"
                    e.moveBlend > 0.12f -> "run"
                    else -> "idle"
                }
                var matched = e.currentClip
                for (i in 0 until mi.animations.size) {
                    val anim = mi.animations.get(i)
                    if (anim.id.equals(desired, true)) {
                        matched = anim.id
                        break
                    }
                }
                if (matched.isNotEmpty() && matched != e.currentClip) {
                    ctrlAnim.animate(matched, -1, 1f, null, 0.18f)
                    e.currentClip = matched
                }
                val isNear = e === ctrlRender || dist2(e.x, e.y, ballX, ballY) < 420f * 420f
                if (isNear || (e.number + perfFrames) % 2 == 0) {
                    ctrlAnim.update(if (isNear) clampedDelta else clampedDelta * 2f)
                }
            } else {
                val swing = sin(e.animPhase) * (if (isSprinting) 48f else 38f) * e.moveBlend
                mi.getNode("leftLeg")?.rotation?.setFromAxis(Vector3.X, swing)
                mi.getNode("rightLeg")?.rotation?.setFromAxis(Vector3.X, -swing)
                mi.getNode("leftArm")?.rotation?.setFromAxis(Vector3.X, -swing * 0.85f)
                mi.getNode("rightArm")?.rotation?.setFromAxis(Vector3.X, swing * 0.85f)
                mi.getNode("leftBoot")?.translation?.set(-0.15f, 0.06f + max(0f, -swing * 0.002f), 0.06f + swing * 0.004f)
                mi.getNode("rightBoot")?.translation?.set(0.15f, 0.06f + max(0f, swing * 0.002f), 0.06f - swing * 0.004f)
                mi.getNode("leftGlove")?.translation?.set(-0.37f, 1.16f, 0.02f - swing * 0.002f)
                mi.getNode("rightGlove")?.translation?.set(0.37f, 1.16f, 0.02f + swing * 0.002f)
            }
            mi.calculateTransforms(); mb.render(mi, env); lastRenderCalls++
        }

        worldTo3D(ballX, ballY, p3)
        val bSpeed2 = sqrt(ballVX * ballVX + ballVY * ballVY)
        if (bSpeed2 > 1f) {
            ballSpinAxis.set(-ballVY, 0f, -ballVX).nor()
            ballSpinDeg = (ballSpinDeg + (bSpeed2 * 0.09f / 0.414f * MathUtils.radiansToDegrees) * 0.65f * clampedDelta) % 360f
        }
        ballShadowInstance.transform.setToTranslation(p3.x, 0.04f, p3.z).scl(max(0.55f, 1.15f - ballZ * 0.006f))
        ballShadowInstance.calculateTransforms(); mb.render(ballShadowInstance, env); lastRenderCalls++

        if (bSpeed2 > 170f || ballZ > 18f) {
            trail.add(Vector3(p3.x, 0.80f + ballZ * 0.045f, p3.z))
            while (trail.size > trailInstances.size) trail.removeAt(0)
        } else if (trail.isNotEmpty()) trail.removeAt(0)

        for (i in trail.indices) {
            val tp = trail[i]; val ti = trailInstances[i]
            val s = ((i + 1f) / trailInstances.size) * 0.72f
            ti.transform.setToTranslation(tp.x, tp.y, tp.z).scl(s)
            ti.calculateTransforms(); mb.render(ti, env); lastRenderCalls++
        }

        ballInstance.transform.setToTranslation(p3.x, 0.80f + ballZ * 0.045f, p3.z).rotate(ballSpinAxis, ballSpinDeg).scl(1.12f)
        ballInstance.calculateTransforms(); mb.render(ballInstance, env); lastRenderCalls++

        if (ctrlRender != null && !gameOver) {
            worldTo3D(ctrlRender.x, ctrlRender.y, p3)
            pointerInstance.transform.setToTranslation(p3.x, 3.35f + sin(crowdTime * 5f) * 0.14f, p3.z)
            pointerInstance.calculateTransforms(); mb.render(pointerInstance, env); lastRenderCalls++
        }

        mb.end()
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST); Gdx.gl.glEnable(GL20.GL_BLEND); Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        game.camera.update()
        val proj = game.camera.combined
        drawHudShapes(game.shapes, proj, w, h)

        game.batch.projectionMatrix = proj
        game.batch.begin()
        drawPlayerLabels()
        drawHudText(w, h)
        if (resetTimer > 0f) drawCentered("GOAL!", w / 2f, h / 2f + 64f, 3.2f, Color(1f, 0.9f, 0.2f, 1f))
        game.batch.end()

        if (paused) drawPauseOverlay(game.shapes, proj, w, h)
        else if (halftimePaused) drawHalftimeOverlay(game.shapes, proj, w, h)
        else if (gameOver) drawGameOverOverlay(game.shapes, proj, w, h)

        game.font.data.setScale(1f); game.font.color = Color.WHITE
        Gdx.gl.glDisable(GL20.GL_BLEND)
    }

    private fun roundedRect(shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float, r: Float, color: Color) {
        val rr = r.coerceAtMost(min(w, h) / 2f)
        shapes.setColor(color)
        shapes.rect(x + rr, y, w - rr * 2f, h); shapes.rect(x, y + rr, rr, h - rr * 2f); shapes.rect(x + w - rr, y + rr, rr, h - rr * 2f)
        shapes.circle(x + rr, y + rr, rr, 16); shapes.circle(x + w - rr, y + rr, rr, 16)
        shapes.circle(x + rr, y + h - rr, rr, 16); shapes.circle(x + w - rr, y + h - rr, rr, 16)
    }

    private fun drawCentered(str: String, cx: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale); game.font.color = color
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, cx - layout.width / 2f, centerY + layout.height / 2f)
    }

    private fun drawLeft(str: String, x: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale); game.font.color = color
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, x, centerY + layout.height / 2f)
    }

    private fun drawRight(str: String, rightX: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale); game.font.color = color
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, rightX - layout.width, centerY + layout.height / 2f)
    }

    override fun resize(width: Int, height: Int) {
        viewport.update(width, height, true)
        cam3d.viewportWidth = viewport.worldWidth; cam3d.viewportHeight = viewport.worldHeight; cam3d.update()
        recomputeField()
    }

    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {
        entities.clear()
        trail.clear()
        trailInstances.clear()
        kitMaterialCache.clear()
        if (game.screen !is MatchScreen) {
            Match3D.dispose()
        }
    }
}
