package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.Screen
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.PerspectiveCamera
import com.badlogic.gdx.graphics.VertexAttributes.Usage
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.g3d.Environment
import com.badlogic.gdx.graphics.g3d.Material
import com.badlogic.gdx.graphics.g3d.Model
import com.badlogic.gdx.graphics.g3d.ModelBatch
import com.badlogic.gdx.graphics.g3d.ModelInstance
import com.badlogic.gdx.graphics.g3d.attributes.BlendingAttribute
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute
import com.badlogic.gdx.graphics.g3d.environment.DirectionalLight
import com.badlogic.gdx.graphics.g3d.utils.ModelBuilder
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector3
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
    val number: Int, val name: String,
    val rating: Int = 75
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
}

object Match3D {
    lateinit var modelBatch: ModelBatch
    lateinit var environment: Environment
    lateinit var pitchModel: Model
    lateinit var stadiumModel: Model
    lateinit var playerModel: Model
    lateinit var ballModel: Model
    lateinit var shadowModel: Model
    lateinit var pointerModel: Model
    lateinit var netModel: Model
    lateinit var trailModel: Model
    lateinit var ringModel: Model
    val crowdInstances = mutableListOf<ModelInstance>()
    var initialized = false

    private val ATTRS: Long = Usage.Position.toLong() or Usage.Normal.toLong()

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
        environment.set(ColorAttribute.createAmbient(Color(0.62f, 0.62f, 0.62f, 1f)))

        val sun = DirectionalLight()
        sun.color.set(1f, 1f, 1f, 1f)
        sun.direction.set(-0.45f, -1f, -0.55f).nor()
        environment.add(sun)

        pitchModel = buildPitchModel()
        stadiumModel = buildStadiumModel()
        playerModel = buildPlayerModel()
        ballModel = buildBallModel()
        shadowModel = buildShadowModel()
        pointerModel = buildPointerModel()
        netModel = buildNetModel()
        trailModel = buildTrailModel()
        ringModel = buildRingModel()

        crowdInstances.clear()
        val sections = 8
        val totalW = 128f
        val sw = totalW / sections
        for (i in 0 until sections) {
            val m = buildCrowdSectionModel(-64f + i * sw, -64f + (i + 1) * sw, 12345 + i * 777)
            crowdInstances.add(ModelInstance(m))
        }
    }

    private fun buildPitchModel(): Model {
        val matGrassDark = Material("grass_dark", ColorAttribute.createDiffuse(Color(0.08f, 0.36f, 0.11f, 1f)))
        val matGrassLight = Material("grass_light", ColorAttribute.createDiffuse(Color(0.16f, 0.52f, 0.19f, 1f)))
        val matLine = Material("line", ColorAttribute.createDiffuse(Color(1f, 1f, 1f, 1f)))
        val matGoal = Material("goal", ColorAttribute.createDiffuse(Color.WHITE))

        val mb = ModelBuilder()
        mb.begin()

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
        val mat = Material("ring", ColorAttribute.createDiffuse(Color(1f, 0.88f, 0.15f, 1f)))
        val mb = ModelBuilder()
        mb.begin()
        val pb = mb.part("ring", GL20.GL_TRIANGLES, ATTRS, mat)
        val radius = 1.35f
        val segs = 32
        val segLen = 2 * PI.toFloat() * radius / segs * 1.15f
        for (i in 0 until segs) {
            val a = i * (MathUtils.PI2 / segs)
            val px = cos(a) * radius
            val pz = sin(a) * radius
            val deg = a * MathUtils.radiansToDegrees + 90f
            pb.setVertexTransform(Matrix4().translate(px, 0f, pz).rotate(Vector3.Y, deg))
            pb.box(segLen, 0.06f, 0.14f)
        }
        return mb.end()
    }

    private fun buildStadiumModel(): Model {
        val matStand = Material("stand", ColorAttribute.createDiffuse(Color(0.14f, 0.16f, 0.22f, 1f)))
        val matRoof = Material("roof", ColorAttribute.createDiffuse(Color(0.06f, 0.08f, 0.12f, 1f)))
        val matTunnel = Material("tunnel", ColorAttribute.createDiffuse(Color(0.03f, 0.03f, 0.05f, 1f)))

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
            val baseY = tierY[t] + 0.75f
            for (row in 0 until 2) {
                var x = xStart + 0.6f
                while (x <= xEnd - 0.6f) {
                    val zJitter = ((nextRand() % 100) / 100f - 0.5f) * 1.2f
                    val zPos = baseZ - 1.2f + row * 2.4f + zJitter
                    val pb = builders[nextRand() % builders.size]
                    pb.setVertexTransform(Matrix4().translate(x, baseY, zPos))
                    pb.box(1.3f, 1.3f, 1.3f)
                    x += 2.1f
                }
            }
        }

        return mb.end()
    }

    private fun buildPlayerModel(): Model {
        val matJersey = Material("jersey", ColorAttribute.createDiffuse(Color.WHITE))
        val matShorts = Material("shorts", ColorAttribute.createDiffuse(Color.WHITE))
        val matSkin = Material("skin", ColorAttribute.createDiffuse(Color(0.80f, 0.60f, 0.45f, 1f)))
        val matHair = Material("hair", ColorAttribute.createDiffuse(Color(0.08f, 0.05f, 0.03f, 1f)))
        val matSocks = Material("socks", ColorAttribute.createDiffuse(Color.WHITE))
        val matBoots = Material("boots", ColorAttribute.createDiffuse(Color(0.06f, 0.06f, 0.08f, 1f)))

        val mb = ModelBuilder()
        mb.begin()

        val torsoPb = mb.part("torso", GL20.GL_TRIANGLES, ATTRS, matJersey)
        torsoPb.setVertexTransform(Matrix4().translate(0f, 1.30f, 0f))
        torsoPb.box(0.54f, 0.66f, 0.30f)

        val shortsPb = mb.part("shorts", GL20.GL_TRIANGLES, ATTRS, matShorts)
        shortsPb.setVertexTransform(Matrix4().translate(0f, 0.86f, 0f))
        shortsPb.box(0.50f, 0.34f, 0.28f)

        val headPb = mb.part("head", GL20.GL_TRIANGLES, ATTRS, matSkin)
        headPb.setVertexTransform(Matrix4().translate(0f, 1.92f, 0f))
        headPb.sphere(0.28f, 0.32f, 0.28f, 14, 14)

        val neckPb = mb.part("neck", GL20.GL_TRIANGLES, ATTRS, matSkin)
        neckPb.setVertexTransform(Matrix4().translate(0f, 1.695f, 0f))
        neckPb.box(0.14f, 0.16f, 0.14f)

        val hairPb = mb.part("hair", GL20.GL_TRIANGLES, ATTRS, matHair)
        hairPb.setVertexTransform(Matrix4().translate(0f, 2.06f, -0.03f))
        hairPb.sphere(0.29f, 0.16f, 0.29f, 12, 10)

        val lLegPb = mb.part("leftLeg", GL20.GL_TRIANGLES, ATTRS, matSocks)
        lLegPb.setVertexTransform(Matrix4().translate(0f, -0.36f, 0f))
        lLegPb.box(0.16f, 0.72f, 0.18f)

        val rLegPb = mb.part("rightLeg", GL20.GL_TRIANGLES, ATTRS, matSocks)
        rLegPb.setVertexTransform(Matrix4().translate(0f, -0.36f, 0f))
        rLegPb.box(0.16f, 0.72f, 0.18f)

        val lBootPb = mb.part("leftBoot", GL20.GL_TRIANGLES, ATTRS, matBoots)
        lBootPb.box(0.19f, 0.12f, 0.30f)

        val rBootPb = mb.part("rightBoot", GL20.GL_TRIANGLES, ATTRS, matBoots)
        rBootPb.box(0.19f, 0.12f, 0.30f)

        val lArmPb = mb.part("leftArm", GL20.GL_TRIANGLES, ATTRS, matJersey)
        lArmPb.setVertexTransform(Matrix4().translate(0f, -0.18f, 0f))
        lArmPb.box(0.14f, 0.38f, 0.15f)

        val rArmPb = mb.part("rightArm", GL20.GL_TRIANGLES, ATTRS, matJersey)
        rArmPb.setVertexTransform(Matrix4().translate(0f, -0.18f, 0f))
        rArmPb.box(0.14f, 0.38f, 0.15f)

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
    private val viewport = ExtendViewport(1280f, 720f, game.camera)
    private val layout = GlyphLayout()
    private val tmp = Vector3()
    private val p3 = Vector3()
    private val proj2d = Vector3()

    private val cam3d = PerspectiveCamera(
        44f,
        1280f,
        720f
    ).apply {
        near = 0.5f
        far = 260f
        position.set(0f, 11.8f, 21.5f)
        lookAt(0f, 1.4f, 1.5f)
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
    private var joyCenterX = 210f
    private var joyCenterY = 175f
    private val joyOuterR = 110f
    private val joyKnobR = 44f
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

    private var btnAX = 1150f; private var btnAY = 145f; private val btnAR = 82f
    private var btnBX = 1150f; private var btnBY = 305f; private val btnBR = 56f
    private var btnCX = 985f; private var btnCY = 235f; private val btnCR = 56f
    private var btnSX = 985f; private var btnSY = 395f; private val btnSR = 50f
    private var btnTX = 830f; private var btnTY = 185f; private val btnTR = 54f
    private var btnOX = 830f; private var btnOY = 345f; private val btnOR = 46f

    private val pauseRect = Rectangle()
    private val boostRect = Rectangle()
    private var speedBoost = false
    private var stamina = 100f
    private var paused = false
    private val pauseResumeRect = Rectangle()
    private val pauseExitRect = Rectangle()

    private var manualIndex = -1
    private var manualTimer = 0f

    private var slideTimer = 0f
    private var slideCooldown = 0f
    private var slideDirX = 1f
    private var slideDirY = 0f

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
    private var halftimeTimer = 0f

    private var aiSpeedMul = 1f
    private var aiReactMul = 1f

    private var camFollowX = 0f
    private var camFollowZ = 0f
    private var camZoom = 0f
    private var crowdTime = 0f

    private var netRippleTimer = 0f
    private var netRippleSideRight = true
    private var goalSideRight = true

    private var goalToastTimer = 0f
    private var goalToastText = ""
    private var goalToastTeam = 0
    private var goalFlashTimer = 0f

    private val trail = mutableListOf<Vector3>()
    private val trailInstances = mutableListOf<ModelInstance>()

    private val goals = mutableListOf<GoalEvent>()
    private var homeShots = 0
    private var awayShots = 0
    private var homePossessionTime = 0f
    private var awayPossessionTime = 0f
    private var lastKickerName = ""
    private var lastKickerTeam = 0

    private lateinit var pitchInstance: ModelInstance
    private lateinit var stadiumInstance: ModelInstance
    private lateinit var ballInstance: ModelInstance
    private lateinit var ballShadowInstance: ModelInstance
    private lateinit var pointerInstance: ModelInstance
    private lateinit var leftNetInstance: ModelInstance
    private lateinit var rightNetInstance: ModelInstance
    private lateinit var selectionRingInstance: ModelInstance

    private val scoreBarW = 460f
    private val scoreBarH = 60f

    private val homeTeam: Team get() = game.playerTeam ?: Db.allTeams().first()
    private val awayTeam: Team get() = game.opponentTeam ?: Db.allTeams().last()
    private val homeColor: Color get() = homeTeam.primary
    private val awayColor: Color get() = awayTeam.primary
    private val homeShorts: Color get() = homeTeam.secondary
    private val awayShorts: Color get() = awayTeam.secondary
    private val homeSkin = Color(0.80f, 0.60f, 0.45f, 1f)
    private val awaySkin = Color(0.58f, 0.42f, 0.30f, 1f)

    private val directTeam: Int get() = if (!homeFlipped) 0 else 1

    private fun attackDir(team: Int): Float = if (team == directTeam) 1f else -1f

    private fun init3DInstances() {
        pitchInstance = ModelInstance(Match3D.pitchModel)
        stadiumInstance = ModelInstance(Match3D.stadiumModel)
        ballInstance = ModelInstance(Match3D.ballModel)
        ballShadowInstance = ModelInstance(Match3D.shadowModel)
        pointerInstance = ModelInstance(Match3D.pointerModel)
        leftNetInstance = ModelInstance(Match3D.netModel)
        rightNetInstance = ModelInstance(Match3D.netModel)
        selectionRingInstance = ModelInstance(Match3D.ringModel)

        ballInstance.materials.clear()
        ballInstance.materials.add(Material("ball_white", ColorAttribute.createDiffuse(game.settings.ballColor.cpy())))
        ballInstance.materials.add(Material("ball_black", ColorAttribute.createDiffuse(Color(0.07f, 0.07f, 0.09f, 1f))))

        trailInstances.clear()
        repeat(9) { trailInstances.add(ModelInstance(Match3D.trailModel)) }
        val trailMat = Material("trail", ColorAttribute.createDiffuse(game.settings.ballColor.cpy()), BlendingAttribute(0.38f))
        trailInstances.forEach { ti ->
            ti.materials.clear()
            ti.materials.add(trailMat)
        }
    }

    private fun recomputeField() {
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val margin = 40f
        fieldLeft = margin; fieldRight = w - margin
        fieldBottom = margin; fieldTop = h - margin
        fieldW = fieldRight - fieldLeft; fieldH = fieldTop - fieldBottom
        centerX = w / 2f; centerY = h / 2f

        val goalHalf2D = (3.66f / 68f) * fieldH
        goalTop = centerY + goalHalf2D
        goalBottom = centerY - goalHalf2D

        cam3d.viewportWidth = w
        cam3d.viewportHeight = h
        cam3d.update()

        joyCenterX = 210f
        joyCenterY = 175f

        btnAX = w - 130f; btnAY = 145f
        btnBX = w - 130f; btnBY = 305f
        btnCX = w - 295f; btnCY = 235f
        btnSX = w - 295f; btnSY = 395f
        btnTX = w - 450f; btnTY = 185f
        btnOX = w - 450f; btnOY = 345f

        pauseRect.set(20f, h - 68f, 48f, 44f)
        boostRect.set(w - 110f, h - 72f, 96f, 44f)

        pauseResumeRect.set(w / 2f - 160f, h / 2f - 30f, 320f, 68f)
        pauseExitRect.set(w / 2f - 160f, h / 2f - 120f, 320f, 68f)
    }

    private fun worldTo3D(wx2d: Float, wy2d: Float, out: Vector3) {
        val nx = (wx2d - fieldLeft) / fieldW
        val ny = (wy2d - fieldBottom) / fieldH
        out.set(-52.5f + nx * 105f, 0f, 34f - ny * 68f)
    }

    private fun slotCompatible(slotRole: String, playerPos: String): Boolean {
        if (slotRole == playerPos) return true
        val groups = listOf(
            setOf("GK"),
            setOf("CB", "RB", "LB", "LWB", "RWB"),
            setOf("CDM", "CM", "CAM", "LM", "RM"),
            setOf("LW", "RW", "ST", "CF")
        )
        return groups.any { slotRole in it && playerPos in it }
    }

    private fun arrangeForFormation(formation: Formation, starters: List<Player>): List<Player> {
        val available = starters.toMutableList()
        val ordered = mutableListOf<Player>()
        for (slot in formation.positions) {
            val idx = available.indexOfFirst { slotCompatible(slot.role, it.position) }
            val pick = if (idx >= 0) available.removeAt(idx) else available.removeAt(0)
            ordered.add(pick)
        }
        return ordered
    }

    private fun setupEntities() {
        Match3D.ensureInit()
        entities.clear()

        val homeFormation = game.playerFormation ?: Db.formations.first()
        val homeStarters = SquadExtras.starters(homeTeam, game.playerSquad)
        val awayStarters = SquadExtras.starters(awayTeam, null)

        val homeAvg = if (homeStarters.isNotEmpty()) homeStarters.map { it.rating }.average().toFloat() else 75f
        val awayAvg = if (awayStarters.isNotEmpty()) awayStarters.map { it.rating }.average().toFloat() else 75f

        aiSpeedMul = (0.90f + (awayAvg - homeAvg) * 0.006f).coerceIn(0.86f, 1.12f)
        aiReactMul = (1.06f - (awayAvg - 75f) * 0.004f).coerceIn(0.72f, 1.25f)

        val formations = Db.formations
        val awayFormation = if (formations.isNotEmpty()) {
            val idx = ((awayTeam.short.hashCode() and 0x7fffffff) + awayAvg.toInt()) % formations.size
            formations[idx]
        } else formations.first()

        val homeOrdered = arrangeForFormation(homeFormation, homeStarters)
        val awayOrdered = arrangeForFormation(awayFormation, awayStarters)

        fun createEntity(team: Int, role: String, baseX: Float, baseY: Float, p: Player): Entity {
            val e = Entity(team, 0f, 0f, if (team == 0) 1f else -1f, 0f, role, baseX, baseY, p.number, p.name, p.rating)
            val mi = ModelInstance(Match3D.playerModel)

            val jerseyCol = if (role == "GK") {
                if (team == 0) Color(0.95f, 0.82f, 0.15f, 1f).cpy() else Color(0.12f, 0.82f, 0.32f, 1f).cpy()
            } else {
                if (team == 0) homeColor.cpy() else awayColor.cpy()
            }
            val shortsCol = if (role == "GK") {
                Color(0.12f, 0.12f, 0.15f, 1f).cpy()
            } else {
                if (team == 0) homeShorts.cpy() else awayShorts.cpy()
            }
            val socksCol = jerseyCol.cpy()
            val skinCol = if (team == 0) homeSkin.cpy() else awaySkin.cpy()
            val hairCol = if ((p.number % 3) == 0) Color(0.25f, 0.16f, 0.08f, 1f).cpy() else Color(0.06f, 0.04f, 0.03f, 1f).cpy()
            val bootsCol = if ((p.number % 2) == 0) Color(0.95f, 0.95f, 0.98f, 1f).cpy() else Color(0.08f, 0.08f, 0.1f, 1f).cpy()

            mi.materials.clear()
            mi.materials.add(Material("jersey", ColorAttribute.createDiffuse(jerseyCol)))
            mi.materials.add(Material("shorts", ColorAttribute.createDiffuse(shortsCol)))
            mi.materials.add(Material("skin", ColorAttribute.createDiffuse(skinCol)))
            mi.materials.add(Material("hair", ColorAttribute.createDiffuse(hairCol)))
            mi.materials.add(Material("socks", ColorAttribute.createDiffuse(socksCol)))
            mi.materials.add(Material("boots", ColorAttribute.createDiffuse(bootsCol)))

            mi.getNode("leftLeg")?.translation?.set(-0.15f, 0.82f, 0f)
            mi.getNode("rightLeg")?.translation?.set(0.15f, 0.82f, 0f)
            mi.getNode("leftArm")?.translation?.set(-0.37f, 1.56f, 0f)
            mi.getNode("rightArm")?.translation?.set(0.37f, 1.56f, 0f)
            mi.getNode("leftBoot")?.translation?.set(-0.15f, 0.06f, 0.06f)
            mi.getNode("rightBoot")?.translation?.set(0.15f, 0.06f, 0.06f)
            mi.calculateTransforms()

            e.modelInstance = mi
            e.shadowInstance = ModelInstance(Match3D.shadowModel)
            return e
        }

        homeFormation.positions.forEachIndexed { i, pos ->
            val p = homeOrdered.getOrNull(i) ?: Player("Player", pos.role, 70, i + 1)
            entities.add(createEntity(0, pos.role, pos.x, pos.y, p))
        }
        awayFormation.positions.forEachIndexed { i, pos ->
            val p = awayOrdered.getOrNull(i) ?: Player("Player", pos.role, 70, i + 1)
            entities.add(createEntity(1, pos.role, pos.x, pos.y, p))
        }
    }

    private fun baseWorldX(e: Entity): Float =
        if (e.team == directTeam) fieldLeft + e.baseX * fieldW else fieldRight - e.baseX * fieldW

    private fun baseWorldY(e: Entity): Float =
        if (e.team == directTeam) fieldBottom + e.baseY * fieldH else fieldBottom + (1f - e.baseY) * fieldH

    private fun maxSpeedFor(e: Entity): Float {
        val roleBase = when (e.role) {
            "GK" -> 56f
            "CB", "RB", "LB", "LWB", "RWB" -> 72f
            "CDM", "CM", "CAM", "LM", "RM" -> 79f
            else -> 86f
        }
        val ratingScale = 0.92f + ((e.rating.coerceIn(55, 95) - 55) / 40f) * 0.14f
        val base = roleBase * ratingScale
        return if (e.team == 1) base * aiSpeedMul else base
    }

    private fun accelFor(e: Entity): Float = if (e.isGK) 170f else 220f

    private fun resetPositions() {
        entities.forEach { e ->
            e.x = baseWorldX(e)
            e.y = baseWorldY(e)
            e.faceX = if (e.team == directTeam) 1f else -1f
            e.faceY = 0f
            e.vx = 0f
            e.vy = 0f
            e.noControlTimer = 0f
            e.kickCooldown = 0f
            e.animPhase = e.number * 1.7f
            e.moveBlend = 0f
        }
        ballX = centerX; ballY = centerY
        ballVX = 0f; ballVY = 0f
        ballZ = 0f; ballVZ = 0f
        ballSpinDeg = 0f
        possessor = null
        joyActive = false; joyVectorX = 0f; joyVectorY = 0f; joyPointer = -1
        manualIndex = -1; manualTimer = 0f
        slideTimer = 0f
        oneTwoTimer = 0f; oneTwoDelay = 0f; oneTwoRunner = null; oneTwoReceiver = null
        trail.clear()
    }

    override fun show() {
        totalSeconds = game.settings.matchSeconds.toFloat()
        timeLeft = totalSeconds
        playerScore = 0; opponentScore = 0
        gameOver = false; paused = false; resetTimer = 0f
        shootCharging = false; shootCharge = 0f
        btnAPointer = -1; btnBPointer = -1; btnCPointer = -1
        btnSPointer = -1; btnTPointer = -1; btnOPointer = -1
        manualIndex = -1; manualTimer = 0f
        joyActive = false; joyVectorX = 0f; joyVectorY = 0f; joyPointer = -1
        goals.clear()
        homeShots = 0; awayShots = 0
        homePossessionTime = 0f; awayPossessionTime = 0f
        lastKickerName = ""; lastKickerTeam = 0
        initialized = false
        speedBoost = false
        stamina = 100f
        camFollowX = 0f; camFollowZ = 0f; camZoom = 0f
        possessor = null
        homeFlipped = false
        halftimeDone = false
        halftimeTimer = 0f
        aiSpeedMul = 1f; aiReactMul = 1f
        slideTimer = 0f; slideCooldown = 0f; slideDirX = 1f; slideDirY = 0f
        oneTwoTimer = 0f; oneTwoDelay = 0f; oneTwoRunner = null; oneTwoReceiver = null
        netRippleTimer = 0f; netRippleSideRight = true; goalSideRight = true
        ballSpinDeg = 0f
        trail.clear()
        crowdTime = 0f
        goalToastTimer = 0f; goalToastText = ""; goalToastTeam = 0; goalFlashTimer = 0f

        Gdx.input.inputProcessor = object : InputAdapter() {
            override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                viewport.unproject(tmp)
                val wx = tmp.x; val wy = tmp.y

                if (paused) {
                    if (pauseResumeRect.contains(wx, wy)) { paused = false; return true }
                    if (pauseExitRect.contains(wx, wy)) { game.setScreen(MenuScreen(game)); return true }
                    return true
                }
                if (halftimeTimer > 0f) return true
                if (gameOver) { endMatch(); return true }

                if (pauseRect.contains(wx, wy)) { paused = true; return true }
                if (boostRect.contains(wx, wy)) {
                    if (!speedBoost) {
                        if (stamina > 6f) speedBoost = true
                    } else {
                        speedBoost = false
                    }
                    return true
                }
                if (wy > viewport.worldHeight - 80f) return true

                if (inCircle(wx, wy, btnAX, btnAY, btnAR)) {
                    shootCharging = true; shootCharge = 0f; btnAPointer = pointer
                    return true
                }
                if (inCircle(wx, wy, btnBX, btnBY, btnBR)) {
                    btnBPointer = pointer; doLowPass(); return true
                }
                if (inCircle(wx, wy, btnCX, btnCY, btnCR)) {
                    btnCPointer = pointer; doLoftedKick(); return true
                }
                if (inCircle(wx, wy, btnSX, btnSY, btnSR)) {
                    btnSPointer = pointer; switchControlled(); return true
                }
                if (inCircle(wx, wy, btnTX, btnTY, btnTR)) {
                    btnTPointer = pointer; doSlide(); return true
                }
                if (inCircle(wx, wy, btnOX, btnOY, btnOR)) {
                    btnOPointer = pointer; doOneTwo(); return true
                }

                if (wx < viewport.worldWidth * 0.48f) {
                    joyPointer = pointer
                    joyActive = true
                    joyCenterX = wx.coerceIn(100f, 360f)
                    joyCenterY = wy.coerceIn(120f, 320f)
                    joyVectorX = 0f; joyVectorY = 0f
                    return true
                }
                return true
            }

            override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
                tmp.set(screenX.toFloat(), screenY.toFloat(), 0f)
                viewport.unproject(tmp)
                if (pointer == joyPointer && joyActive) {
                    val dx = tmp.x - joyCenterX
                    val dy = tmp.y - joyCenterY
                    val d = sqrt(dx * dx + dy * dy)
                    if (d > 1f) {
                        val clamped = min(d, joyOuterR)
                        joyVectorX = (dx / d) * (clamped / joyOuterR)
                        joyVectorY = (dy / d) * (clamped / joyOuterR)
                    }
                }
                return true
            }

            override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
                if (pointer == btnAPointer && shootCharging) {
                    doHardKick(shootCharge)
                    shootCharging = false; btnAPointer = -1; shootCharge = 0f
                }
                if (pointer == joyPointer) {
                    joyActive = false; joyPointer = -1
                    joyVectorX = 0f; joyVectorY = 0f
                }
                if (pointer == btnBPointer) btnBPointer = -1
                if (pointer == btnCPointer) btnCPointer = -1
                if (pointer == btnSPointer) btnSPointer = -1
                if (pointer == btnTPointer) btnTPointer = -1
                if (pointer == btnOPointer) btnOPointer = -1
                return true
            }
        }
    }

    private fun inCircle(x: Float, y: Float, cx: Float, cy: Float, r: Float): Boolean {
        val dx = x - cx; val dy = y - cy
        return dx * dx + dy * dy <= r * r
    }

    private fun endMatch() {
        val homePoss = if (homePossessionTime + awayPossessionTime > 0f)
            homePossessionTime / (homePossessionTime + awayPossessionTime)
        else 0.5f
        val result = MatchResult(
            homeTeam = homeTeam,
            awayTeam = awayTeam,
            homeScore = playerScore,
            awayScore = opponentScore,
            goals = goals.toList(),
            homeShots = homeShots,
            awayShots = awayShots,
            homePossession = homePoss
        )
        game.lastResult = result
        game.career.recordMatch(playerScore, opponentScore)
        for (g in goals) {
            if (g.team == 0) {
                homeTeam.players.firstOrNull { it.name == g.scorer }?.let {
                    it.form = (it.form + 1).coerceAtMost(3)
                }
            }
        }
        game.setScreen(ResultsScreen(game))
    }

    private fun dist2(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x1 - x2; val dy = y1 - y2; return dx * dx + dy * dy
    }

    private fun dist(x1: Float, y1: Float, x2: Float, y2: Float): Float = sqrt(dist2(x1, y1, x2, y2))

    private fun nearestToBall(team: Int): Entity? {
        var best: Entity? = null; var bestD = Float.MAX_VALUE
        for (e in entities) {
            if (e.team != team) continue
            val d = dist2(e.x, e.y, ballX, ballY)
            if (d < bestD) { bestD = d; best = e }
        }
        return best
    }

    private fun controlledEntity(): Entity? {
        if (manualTimer > 0f && manualIndex in entities.indices) return entities[manualIndex]
        return nearestToBall(0)
    }

    private fun switchControlled() {
        val cur = controlledEntity()
        val next = entities
            .filter { it.team == 0 && !it.isGK && it !== cur }
            .minByOrNull { dist2(it.x, it.y, ballX, ballY) } ?: return
        val idx = entities.indexOf(next)
        if (idx >= 0) {
            manualIndex = idx
            manualTimer = 4f
        }
    }

    private fun isAttacking(): Boolean {
        val c = controlledEntity() ?: return true
        return if (attackDir(0) > 0f) c.x > centerX - 70f else c.x < centerX + 70f
    }

    // ================= MOVEMENT =================

    private fun steerVelocity(e: Entity, targetVx: Float, targetVy: Float, accel: Float, delta: Float) {
        val dvx = targetVx - e.vx
        val dvy = targetVy - e.vy
        val dv = sqrt(dvx * dvx + dvy * dvy)
        val maxDv = accel * delta
        if (dv <= maxDv || dv < 0.0001f) {
            e.vx = targetVx
            e.vy = targetVy
        } else {
            e.vx += dvx / dv * maxDv
            e.vy += dvy / dv * maxDv
        }
    }

    private fun faceToward(e: Entity, dx: Float, dy: Float, delta: Float) {
        if (abs(dx) + abs(dy) < 0.001f) return
        val targetAngle = atan2(dy, dx)
        val curLen = sqrt(e.faceX * e.faceX + e.faceY * e.faceY)
        val curX = if (curLen > 0.001f) e.faceX / curLen else 1f
        val curY = if (curLen > 0.001f) e.faceY / curLen else 0f
        val curAngle = atan2(curY, curX)
        var diff = targetAngle - curAngle
        while (diff > PI) diff -= (2 * PI).toFloat()
        while (diff < -PI) diff += (2 * PI).toFloat()
        val maxTurn = 11f * delta
        val step = diff.coerceIn(-maxTurn, maxTurn)
        val newAngle = curAngle + step
        e.faceX = cos(newAngle).toFloat()
        e.faceY = sin(newAngle).toFloat()
    }

    private fun steerToTarget(e: Entity, tx: Float, ty: Float, maxSp: Float, accel: Float, delta: Float) {
        val dx = tx - e.x
        val dy = ty - e.y
        val d = sqrt(dx * dx + dy * dy)
        if (d > 6f) {
            val speedFactor = min(1f, d / 45f)
            val desired = maxSp * speedFactor
            steerVelocity(e, dx / d * desired, dy / d * desired, accel, delta)
            faceToward(e, dx, dy, delta)
        } else {
            steerVelocity(e, 0f, 0f, accel * 1.4f, delta)
        }
    }

    private fun integrateEntity(e: Entity, delta: Float) {
        e.x += e.vx * delta
        e.y += e.vy * delta
        val left = fieldLeft + e.radius
        val right = fieldRight - e.radius
        val bottom = fieldBottom + e.radius
        val top = fieldTop - e.radius
        if (e.x < left) { e.x = left; if (e.vx < 0f) e.vx = 0f }
        if (e.x > right) { e.x = right; if (e.vx > 0f) e.vx = 0f }
        if (e.y < bottom) { e.y = bottom; if (e.vy < 0f) e.vy = 0f }
        if (e.y > top) { e.y = top; if (e.vy > 0f) e.vy = 0f }

        val sp = sqrt(e.vx * e.vx + e.vy * e.vy)
        val maxSp = maxSpeedFor(e).coerceAtLeast(1f)
        val ratio = (sp / maxSp).coerceIn(0f, 1.25f)
        e.animPhase += delta * (4f + ratio * 9f)
        e.moveBlend += (ratio.coerceAtMost(1f) - e.moveBlend) * min(1f, delta * 9f)
    }

    private fun separatePlayers() {
        val n = entities.size
        val minDist = 34f
        for (i in 0 until n) {
            val a = entities[i]
            for (j in i + 1 until n) {
                val b = entities[j]
                if (a.isGK && b.isGK) continue
                val dx = b.x - a.x
                val dy = b.y - a.y
                val d2 = dx * dx + dy * dy
                if (d2 > 0.0001f && d2 < minDist * minDist) {
                    val d = sqrt(d2)
                    val push = (minDist - d) * 0.5f
                    val nx = dx / d
                    val ny = dy / d
                    a.x -= nx * push
                    a.y -= ny * push
                    b.x += nx * push
                    b.y += ny * push
                }
            }
        }
        for (e in entities) {
            e.x = e.x.coerceIn(fieldLeft + e.radius, fieldRight - e.radius)
            e.y = e.y.coerceIn(fieldBottom + e.radius, fieldTop - e.radius)
        }
    }

    // ================= BALL / POSSESSION =================

    private fun computePossessor(controlled: Entity?): Entity? {
        val speed = sqrt(ballVX * ballVX + ballVY * ballVY)
        if (ballZ > 32f || speed > 250f) return null

        if (controlled != null && controlled.noControlTimer <= 0f) {
            val d = dist(controlled.x, controlled.y, ballX, ballY)
            if (d < controlled.radius + ballR + 16f) return controlled
        }

        var best: Entity? = null
        var bestD = Float.MAX_VALUE
        for (e in entities) {
            if (e.noControlTimer > 0f) continue
            val d = dist(e.x, e.y, ballX, ballY)
            if (d < e.radius + ballR + 14f && d < bestD) {
                bestD = d
                best = e
            }
        }
        return best
    }

    private fun kickBall(e: Entity, vx: Float, vy: Float, vz: Float, isShot: Boolean) {
        e.noControlTimer = 0.35f
        e.kickCooldown = max(e.kickCooldown, 0.45f)
        ballVX = vx
        ballVY = vy
        ballVZ = vz
        if (vz > 0f) ballZ = max(ballZ, 2f)
        lastKickerName = e.name
        lastKickerTeam = e.team
        if (isShot) {
            if (e.team == 0) homeShots++ else awayShots++
        }
        possessor = null
    }

    private fun switchTo(receiver: Entity) {
        val idx = entities.indexOf(receiver)
        if (idx >= 0) {
            manualIndex = idx
            manualTimer = 2.4f
        }
    }

    private fun aimVector(e: Entity): Pair<Float, Float> {
        if (joyActive) {
            val len = sqrt(joyVectorX * joyVectorX + joyVectorY * joyVectorY)
            if (len > 0.2f) return (joyVectorX / len) to (joyVectorY / len)
        }
        val len = sqrt(e.faceX * e.faceX + e.faceY * e.faceY)
        if (len > 0.001f) return (e.faceX / len) to (e.faceY / len)
        return 1f to 0f
    }

    private fun bestPassTarget(from: Entity, ax: Float, ay: Float): Entity? {
        var best: Entity? = null
        var bestScore = -Float.MAX_VALUE
        val dir = attackDir(from.team)
        for (e in entities) {
            if (e === from || e.team != from.team || e.isGK) continue
            val dx = e.x - from.x
            val dy = e.y - from.y
            val d = sqrt(dx * dx + dy * dy)
            if (d < 45f || d > 620f) continue
            val dot = (dx * ax + dy * ay) / d.coerceAtLeast(0.001f)
            if (dot < 0.15f) continue
            var oppDist = 240f
            for (o in entities) {
                if (o.team != from.team && !o.isGK) {
                    val od = dist(o.x, o.y, e.x, e.y)
                    if (od < oppDist) oppDist = od
                }
            }
            val forward = dx * dir
            val score = dot * 430f + forward * 0.55f - d * 0.35f + oppDist * 0.7f
            if (score > bestScore) { bestScore = score; best = e }
        }
        return best
    }

    private fun bestLoftedTarget(from: Entity, ax: Float, ay: Float): Entity? {
        var best: Entity? = null
        var bestScore = -Float.MAX_VALUE
        val dir = attackDir(from.team)
        for (e in entities) {
            if (e === from || e.team != from.team || e.isGK) continue
            val dx = e.x - from.x
            val dy = e.y - from.y
            val d = sqrt(dx * dx + dy * dy)
            if (d < 75f || d > 680f) continue
            val forward = dx * dir
            if (forward < 35f) continue
            val dot = (dx * ax + dy * ay) / d.coerceAtLeast(0.001f)
            if (dot < 0.05f) continue
            val score = forward * 0.9f + dot * 180f - d * 0.25f
            if (score > bestScore) { bestScore = score; best = e }
        }
        return best
    }

    private fun bestAIPassTarget(from: Entity): Entity? {
        val dir = attackDir(from.team)
        var best: Entity? = null
        var bestScore = -Float.MAX_VALUE
        for (e in entities) {
            if (e === from || e.team != from.team || e.isGK) continue
            val dx = e.x - from.x
            val dy = e.y - from.y
            val d = sqrt(dx * dx + dy * dy)
            if (d < 55f || d > 590f) continue
            var oppDist = 280f
            for (o in entities) {
                if (o.team != from.team && !o.isGK) {
                    val od = dist(o.x, o.y, e.x, e.y)
                    if (od < oppDist) oppDist = od
                }
            }
            val forward = dx * dir
            val score = forward * 0.8f - d * 0.35f + oppDist.coerceAtMost(180f) * 1.1f - abs(dy) * 0.15f
            if (score > bestScore) { bestScore = score; best = e }
        }
        return best
    }

    private fun bestGKPassTarget(gk: Entity): Entity? {
        val dir = attackDir(gk.team)
        var best: Entity? = null
        var bestScore = -Float.MAX_VALUE
        for (e in entities) {
            if (e === gk || e.team != gk.team || e.isGK) continue
            val dx = e.x - gk.x
            val dy = e.y - gk.y
            val d = sqrt(dx * dx + dy * dy)
            if (d < 110f || d > 520f) continue
            var oppDist = 300f
            for (o in entities) {
                if (o.team != gk.team && !o.isGK) {
                    val od = dist(o.x, o.y, e.x, e.y)
                    if (od < oppDist) oppDist = od
                }
            }
            val forward = dx * dir
            val score = forward * 0.6f - d * 0.4f + oppDist.coerceAtMost(160f) * 1.0f - abs(dy) * 0.2f
            if (score > bestScore) { bestScore = score; best = e }
        }
        return best
    }

    // ================= USER ACTIONS =================

    private fun doHardKick(charge: Float) {
        val c = controlledEntity() ?: return
        if (possessor !== c) return
        val dir = attackDir(c.team)
        val goalX = if (dir > 0f) fieldRight else fieldLeft
        val aimY = if (joyActive) (centerY + joyVectorY * 70f) else centerY
        val targetY = aimY.coerceIn(goalBottom + 6f, goalTop - 6f)
        val dx = goalX - c.x
        val dy = targetY - c.y
        val d = max(1f, sqrt(dx * dx + dy * dy))
        val eff = if (charge < 0.15f) 0.45f else charge
        val power = 290f * (0.72f + eff * 0.48f)
        kickBall(c, dx / d * power, dy / d * power, 30f + eff * 55f, true)
        manualTimer = 0f
    }

    private fun doThroughBall(from: Entity, dx: Float, dy: Float): Boolean {
        val dir = attackDir(from.team)
        var best: Entity? = null
        var bestScore = -Float.MAX_VALUE
        for (e in entities) {
            if (e === from || e.team != from.team || e.isGK) continue
            val vx = e.x - from.x
            val vy = e.y - from.y
            val d = sqrt(vx * vx + vy * vy)
            if (d < 60f || d > 620f) continue
            val dot = (vx * dx + vy * dy) / d.coerceAtLeast(0.001f)
            if (dot < 0.35f) continue
            val forward = vx * dir
            if (forward < -20f) continue
            val score = dot * 300f + forward * 0.5f - d * 0.3f
            if (score > bestScore) { bestScore = score; best = e }
        }
        val rec = best ?: return false
        val lead = 95f
        val tx = (rec.x + dir * lead + dx * 30f).coerceIn(fieldLeft + 50f, fieldRight - 50f)
        val ty = (rec.y + dy * 40f).coerceIn(fieldBottom + 45f, fieldTop - 45f)
        val vx = tx - from.x
        val vy = ty - from.y
        val d = max(1f, sqrt(vx * vx + vy * vy))
        val speed = (d * 1.05f).coerceIn(190f, 265f)
        kickBall(from, vx / d * speed, vy / d * speed, 0f, false)
        switchTo(rec)
        return true
    }

    private fun doLowPass() {
        val c = controlledEntity() ?: return
        if (possessor !== c) return
        val (ax, ay) = aimVector(c)
        val joyLen = sqrt(joyVectorX * joyVectorX + joyVectorY * joyVectorY)
        val dir = attackDir(c.team)
        if (c.team == 0 && joyActive && joyLen > 0.55f && (joyVectorX / joyLen) * dir > 0.45f) {
            if (doThroughBall(c, joyVectorX / joyLen, joyVectorY / joyLen)) return
        }
        val rec = bestPassTarget(c, ax, ay)
        if (rec != null) {
            val dx = rec.x - c.x
            val dy = rec.y - c.y
            val d = max(1f, sqrt(dx * dx + dy * dy))
            val speed = (d * 0.95f).coerceIn(165f, 245f)
            kickBall(c, dx / d * speed, dy / d * speed, 0f, false)
            switchTo(rec)
        } else {
            kickBall(c, ax * 210f, ay * 210f, 0f, false)
        }
    }

    private fun doLoftedKick() {
        val c = controlledEntity() ?: return
        if (possessor !== c) return
        val (ax, ay) = aimVector(c)
        val rec = bestLoftedTarget(c, ax, ay)
        if (rec != null) {
            val dx = rec.x - c.x
            val dy = rec.y - c.y
            val d = max(1f, sqrt(dx * dx + dy * dy))
            val speed = (d * 0.85f).coerceIn(175f, 235f)
            kickBall(c, dx / d * speed, dy / d * speed, 210f, false)
            switchTo(rec)
        } else {
            val tx = (c.x + ax * 300f).coerceIn(fieldLeft + 60f, fieldRight - 60f)
            val ty = (c.y + ay * 300f).coerceIn(fieldBottom + 60f, fieldTop - 60f)
            val dx = tx - c.x
            val dy = ty - c.y
            val d = max(1f, sqrt(dx * dx + dy * dy))
            kickBall(c, dx / d * 210f, dy / d * 210f, 210f, false)
        }
    }

    private fun doSlide() {
        if (slideCooldown > 0f) return
        val c = controlledEntity() ?: return
        if (c.isGK) return
        var dx = c.faceX
        var dy = c.faceY
        if (joyActive) {
            val len = sqrt(joyVectorX * joyVectorX + joyVectorY * joyVectorY)
            if (len > 0.2f) {
                dx = joyVectorX / len
                dy = joyVectorY / len
            }
        }
        val len2 = sqrt(dx * dx + dy * dy)
        if (len2 < 0.001f) {
            dx = attackDir(c.team); dy = 0f
        } else {
            dx /= len2; dy /= len2
        }
        slideDirX = dx
        slideDirY = dy
        slideTimer = 0.42f
        slideCooldown = 1.25f
        val idx = entities.indexOf(c)
        if (idx >= 0) {
            manualIndex = idx
            manualTimer = max(manualTimer, 0.75f)
        }
        if (possessor === c) {
            kickBall(c, dx * 150f, dy * 150f, 0f, false)
        }
    }

    private fun doOneTwo() {
        if (oneTwoTimer > 0f) return
        val c = controlledEntity() ?: return
        if (possessor !== c) return
        val (ax, ay) = aimVector(c)
        val rec = bestPassTarget(c, ax, ay) ?: return
        val vx = rec.x - c.x
        val vy = rec.y - c.y
        val d = max(1f, sqrt(vx * vx + vy * vy))
        val speed = (d * 0.95f).coerceIn(165f, 240f)
        kickBall(c, vx / d * speed, vy / d * speed, 0f, false)
        switchTo(rec)
        oneTwoRunner = c
        oneTwoReceiver = rec
        oneTwoTimer = 2.2f
        oneTwoDelay = 0.25f
    }

    // ================= AI =================

    private fun updateAIBallCarrier(e: Entity, delta: Float) {
        if (e.isGK) {
            if (e.kickCooldown <= 0f) {
                val rec = bestGKPassTarget(e)
                if (rec != null) {
                    val dx = rec.x - e.x
                    val dy = rec.y - e.y
                    val d = max(1f, sqrt(dx * dx + dy * dy))
                    val speed = (d * 0.9f).coerceIn(165f, 235f)
                    kickBall(e, dx / d * speed, dy / d * speed, 0f, false)
                } else {
                    val dir = attackDir(e.team)
                    val dy = (centerY - e.y).coerceIn(-60f, 60f) * 1.4f
                    kickBall(e, dir * 230f, dy, 170f, false)
                }
                e.kickCooldown = 1.1f * aiReactMul
            }
            return
        }

        if (e.kickCooldown > 0f) return

        val dir = attackDir(e.team)
        val oppGoalX = if (dir > 0f) fieldRight else fieldLeft
        val distGoalX = abs(oppGoalX - e.x)
        val distGoal = dist(e.x, e.y, oppGoalX, centerY)

        if (distGoalX < 300f && distGoal < 350f) {
            val aimY = centerY + ((((e.number * 53) % 101) - 50) / 50f) * 55f
            val targetY = aimY.coerceIn(goalBottom + 6f, goalTop - 6f)
            val dx = oppGoalX - e.x
            val dy = targetY - e.y
            val d = max(1f, sqrt(dx * dx + dy * dy))
            val power = (255f + e.rating * 0.7f) * (0.92f + 0.08f * aiSpeedMul)
            kickBall(e, dx / d * power, dy / d * power, 35f, true)
            e.kickCooldown = 1.4f * aiReactMul
            return
        }

        var nearOppDist = Float.MAX_VALUE
        for (o in entities) {
            if (o.team == e.team) continue
            val d = dist(o.x, o.y, e.x, e.y)
            if (d < nearOppDist) nearOppDist = d
        }

        if (nearOppDist < 48f) {
            val rec = bestAIPassTarget(e)
            if (rec != null) {
                val dx = rec.x - e.x
                val dy = rec.y - e.y
                val d = max(1f, sqrt(dx * dx + dy * dy))
                val speed = (d * 0.95f).coerceIn(165f, 235f)
                kickBall(e, dx / d * speed, dy / d * speed, 0f, false)
                e.kickCooldown = 0.9f * aiReactMul
            }
        }
    }

    private fun aiCarrierMove(e: Entity, delta: Float) {
        val dir = attackDir(e.team)
        val oppGoalX = if (dir > 0f) fieldRight else fieldLeft
        var targetY = centerY
        var nearestOpp: Entity? = null
        var nd = Float.MAX_VALUE
        for (o in entities) {
            if (o.team == e.team) continue
            val d2 = dist2(o.x, o.y, e.x, e.y)
            if (d2 < nd) { nd = d2; nearestOpp = o }
        }
        if (nearestOpp != null && nd < 85f * 85f) {
            val ahead = (nearestOpp.x - e.x) * dir
            if (ahead > -20f) {
                targetY = if (e.y >= nearestOpp.y) centerY + 120f else centerY - 120f
            }
        }
        targetY = targetY.coerceIn(fieldBottom + 55f, fieldTop - 55f)
        steerToTarget(e, oppGoalX, targetY, maxSpeedFor(e) * 0.95f, accelFor(e), delta)
    }

    private fun updateGK(e: Entity, delta: Float) {
        val dir = attackDir(e.team)
        val ownGoalX = if (dir > 0f) fieldLeft else fieldRight
        val inward = dir
        var targetX = ownGoalX + inward * 28f
        var targetY = ballY.coerceIn(goalBottom + 6f, goalTop - 6f)

        val distToGoal = abs(ballX - ownGoalX)
        if (distToGoal < 170f && ballZ < 40f) {
            val rush = 28f + (170f - distToGoal) * 0.32f
            targetX = ownGoalX + inward * rush.coerceAtMost(95f)
            targetY = ballY.coerceIn(goalBottom - 12f, goalTop + 12f)
        }

        val towardGoal = if (dir > 0f) ballVX < -50f else ballVX > 50f
        if (towardGoal && abs(ballVX) > 1f) {
            val t = (ownGoalX - ballX) / ballVX
            if (t in 0f..2.0f) {
                val interceptY = ballY + ballVY * t
                targetY = interceptY.coerceIn(goalBottom - 6f, goalTop + 6f)
                targetX = ownGoalX + inward * 18f
            }
        }

        val speed = maxSpeedFor(e) * 1.10f
        steerToTarget(e, targetX, targetY, speed, accelFor(e), delta)
    }

    private fun chaseBall(e: Entity, speedMul: Float, delta: Float) {
        val lead = 0.18f
        val tx = ballX + ballVX * lead
        val ty = ballY + ballVY * lead
        steerToTarget(e, tx, ty, maxSpeedFor(e) * speedMul, accelFor(e), delta)
    }

    private fun updateOffBallAI(e: Entity, delta: Float, possTeam: Int) {
        val dir = attackDir(e.team)
        val ownGoalX = if (dir > 0f) fieldLeft else fieldRight
        val attacking = possTeam == e.team
        val group = when (e.role) {
            "ST", "CF", "LW", "RW" -> 3
            "CM", "CDM", "CAM", "LM", "RM" -> 2
            else -> 1
        }
        var targetX: Float
        var targetY: Float
        if (attacking) {
            val push = when (group) { 3 -> 0.24f; 2 -> 0.15f; else -> 0.08f }
            targetX = baseWorldX(e) + dir * fieldW * push
            val ballProgress = ((ballX - centerX) / fieldW) * dir
            targetX += dir * fieldW * ballProgress * 0.16f
            targetX = if (dir > 0f) targetX.coerceIn(fieldLeft + fieldW * 0.22f, fieldRight - 85f)
                      else targetX.coerceIn(fieldLeft + 85f, fieldRight - fieldW * 0.22f)
            targetY = baseWorldY(e) + (ballY - centerY) * 0.20f
            if (group == 3) targetY += (centerY - targetY) * 0.18f
        } else {
            targetX = baseWorldX(e) - dir * fieldW * 0.10f
            val ballShift = (ballX - centerX) / fieldW
            targetX -= dir * fieldW * ballShift * 0.22f
            targetY = baseWorldY(e) + (ballY - centerY) * 0.28f

            if (group <= 2) {
                var mark: Entity? = null
                var markD = Float.MAX_VALUE
                for (o in entities) {
                    if (o.team == e.team || o.isGK) continue
                    val d = dist2(o.x, o.y, e.x, e.y)
                    if (d < markD) { markD = d; mark = o }
                }
                if (mark != null && markD < 260f * 260f) {
                    val goalSideX = mark.x + (if (ownGoalX > mark.x) 1f else -1f) * 34f
                    targetX = goalSideX
                    targetY = mark.y
                }
            }
            targetX = targetX.coerceIn(fieldLeft + 70f, fieldRight - 70f)
        }

        targetY = targetY.coerceIn(fieldBottom + 40f, fieldTop - 40f)
        val speed = maxSpeedFor(e) * (if (attacking) 0.95f else 1.02f)
        steerToTarget(e, targetX, targetY, speed, accelFor(e), delta)
    }

    // ================= UPDATE =================

    private fun updateCelebrationBall(delta: Float) {
        val decay = exp(-0.85 * delta.toDouble()).toFloat()
        ballVX *= decay
        ballVY *= decay
        if (ballVX * ballVX + ballVY * ballVY < 20f) { ballVX = 0f; ballVY = 0f }

        ballX += ballVX * delta
        ballY += ballVY * delta

        if (ballZ > 0f || ballVZ > 0f) {
            ballZ += ballVZ * delta
            ballVZ -= 820f * delta
            if (ballZ <= 0f) { ballZ = 0f; ballVZ = 0f }
        }

        val netDepth = 18f
        if (ballX + ballR > fieldRight + netDepth) {
            ballX = fieldRight + netDepth - ballR
            ballVX = -abs(ballVX) * 0.15f
        }
        if (ballX - ballR < fieldLeft - netDepth) {
            ballX = fieldLeft - netDepth + ballR
            ballVX = abs(ballVX) * 0.15f
        }
        if (ballY - ballR < fieldBottom) { ballY = fieldBottom + ballR; ballVY = -ballVY * 0.4f }
        if (ballY + ballR > fieldTop) { ballY = fieldTop - ballR; ballVY = -ballVY * 0.4f }
    }

    private fun update(delta: Float) {
        if (paused) return
        if (netRippleTimer > 0f) netRippleTimer = max(0f, netRippleTimer - delta)
        if (shootCharging) shootCharge = (shootCharge + delta * 1.25f).coerceAtMost(1f)
        if (manualTimer > 0f) manualTimer -= delta
        if (slideCooldown > 0f) slideCooldown = max(0f, slideCooldown - delta)
        if (goalToastTimer > 0f) goalToastTimer = max(0f, goalToastTimer - delta)
        if (goalFlashTimer > 0f) goalFlashTimer = max(0f, goalFlashTimer - delta)

        if (gameOver) return

        if (halftimeTimer > 0f) {
            halftimeTimer -= delta
            if (halftimeTimer <= 0f) {
                homeFlipped = !homeFlipped
                resetPositions()
                stamina = 100f
                speedBoost = false
                slideTimer = 0f
                oneTwoTimer = 0f; oneTwoRunner = null; oneTwoReceiver = null; oneTwoDelay = 0f
                halftimeTimer = 0f
            }
            return
        }

        if (resetTimer > 0f) {
            resetTimer -= delta
            updateCelebrationBall(delta)
            if (resetTimer <= 0f) resetPositions()
            return
        }

        timeLeft -= delta
        if (timeLeft <= 0f) { timeLeft = 0f; gameOver = true; return }

        if (!halftimeDone && totalSeconds >= 30f && timeLeft <= totalSeconds * 0.5f) {
            halftimeDone = true
            halftimeTimer = 2.2f
            return
        }

        if (slideTimer > 0f) slideTimer = max(0f, slideTimer - delta)

        if (oneTwoTimer > 0f) {
            oneTwoTimer -= delta
            if (oneTwoDelay > 0f) oneTwoDelay -= delta
            if (oneTwoTimer <= 0f) { oneTwoRunner = null; oneTwoReceiver = null }
        }

        val ctrlSt = controlledEntity()
        val movingSt = joyActive && (joyVectorX * joyVectorX + joyVectorY * joyVectorY) > 0.02f
        if (speedBoost && movingSt && ctrlSt != null && !ctrlSt.isGK) {
            stamina -= 22f * delta
        } else {
            stamina += 13f * delta
        }
        stamina = stamina.coerceIn(0f, 100f)
        if (stamina <= 0f) speedBoost = false

        for (e in entities) {
            if (e.noControlTimer > 0f) e.noControlTimer = max(0f, e.noControlTimer - delta)
            if (e.kickCooldown > 0f) e.kickCooldown = max(0f, e.kickCooldown - delta)
        }

        val controlled = controlledEntity()
        possessor = computePossessor(controlled)

        val pNow = possessor
        if (oneTwoTimer > 0f && oneTwoDelay <= 0f && pNow != null && pNow === oneTwoReceiver) {
            val runner = oneTwoRunner
            if (runner != null) {
                val dir = attackDir(runner.team)
                val tx = (runner.x + dir * 70f).coerceIn(fieldLeft + 60f, fieldRight - 60f)
                val ty = (runner.y + (runner.y - centerY) * 0.15f).coerceIn(fieldBottom + 45f, fieldTop - 45f)
                val vx = tx - pNow.x
                val vy = ty - pNow.y
                val d = max(1f, sqrt(vx * vx + vy * vy))
                val speed = (d * 0.95f).coerceIn(170f, 245f)
                kickBall(pNow, vx / d * speed, vy / d * speed, 0f, false)
                switchTo(runner)
            }
            oneTwoTimer = 0f; oneTwoRunner = null; oneTwoReceiver = null; oneTwoDelay = 0f
        }

        val pSlide = possessor
        if (slideTimer > 0f && controlled != null && pSlide != null && pSlide.team != controlled.team) {
            val d = dist(controlled.x, controlled.y, pSlide.x, pSlide.y)
            if (d < controlled.radius + pSlide.radius + 26f) {
                pSlide.noControlTimer = 0.55f
                val adir = attackDir(controlled.team)
                ballVX = adir * 150f + slideDirX * 90f
                ballVY = slideDirY * 90f
                ballZ = 0f; ballVZ = 0f
                possessor = null
                lastKickerName = controlled.name
                lastKickerTeam = controlled.team
                controlled.noControlTimer = 0f
            }
        }

        val poss = possessor
        if (poss != null) {
            lastKickerName = poss.name
            lastKickerTeam = poss.team
            val userDriving = poss === controlled && joyActive
            if (!userDriving && (poss.team == 1 || poss !== controlled || poss.isGK)) {
                updateAIBallCarrier(poss, delta)
            }
        }

        val homeNear = nearestToBall(0)
        val awayNear = nearestToBall(1)
        val activePoss = possessor
        if (activePoss != null) {
            if (activePoss.team == 0) homePossessionTime += delta else awayPossessionTime += delta
        } else if (homeNear != null && awayNear != null) {
            val hd = dist2(homeNear.x, homeNear.y, ballX, ballY)
            val ad = dist2(awayNear.x, awayNear.y, ballX, ballY)
            if (hd < ad) homePossessionTime += delta else awayPossessionTime += delta
        }

        val boostActive = speedBoost && stamina > 0f
        val boostMul = if (boostActive) 1.18f else 1f
        val possTeam = activePoss?.team ?: -1

        for (e in entities) {
            val teamNearest = if (e.team == 0) homeNear else awayNear
            when {
                e === controlled && slideTimer > 0f -> {
                    val slideAmt = (slideTimer / 0.42f).coerceIn(0.35f, 1f)
                    val maxSp = 190f * slideAmt
                    steerVelocity(e, slideDirX * maxSp, slideDirY * maxSp, 420f, delta)
                    faceToward(e, slideDirX, slideDirY, delta)
                }
                e === controlled && joyActive -> {
                    val jLen = sqrt(joyVectorX * joyVectorX + joyVectorY * joyVectorY)
                    val mag = jLen.coerceAtMost(1f)
                    val maxSp = maxSpeedFor(e) * boostMul * mag
                    val dvx: Float
                    val dvy: Float
                    if (jLen > 0.001f) {
                        dvx = joyVectorX / jLen * maxSp
                        dvy = joyVectorY / jLen * maxSp
                    } else {
                        dvx = 0f; dvy = 0f
                    }
                    steerVelocity(e, dvx, dvy, accelFor(e) * (if (boostActive) 1.12f else 1f), delta)
                    if (jLen > 0.12f) faceToward(e, joyVectorX, joyVectorY, delta)
                }
                e === activePoss && e === controlled -> {
                    steerVelocity(e, 0f, 0f, accelFor(e) * 1.3f, delta)
                }
                e === activePoss -> {
                    if (e.isGK) {
                        steerVelocity(e, 0f, 0f, accelFor(e), delta)
                    } else {
                        aiCarrierMove(e, delta)
                    }
                }
                e.isGK -> updateGK(e, delta)
                e === oneTwoRunner && oneTwoTimer > 0f && e !== controlled -> {
                    val dir = attackDir(e.team)
                    val tx = (e.x + dir * 200f).coerceIn(fieldLeft + 50f, fieldRight - 50f)
                    val ty = (e.y + (centerY - e.y) * 0.25f).coerceIn(fieldBottom + 40f, fieldTop - 40f)
                    steerToTarget(e, tx, ty, maxSpeedFor(e) * 1.02f, accelFor(e), delta)
                }
                e === controlled -> chaseBall(e, 0.88f, delta)
                e === teamNearest && possTeam != e.team -> chaseBall(e, 0.98f, delta)
                else -> updateOffBallAI(e, delta, possTeam)
            }
            integrateEntity(e, delta)
        }
        separatePlayers()

        val possAfter = possessor
        if (possAfter != null) {
            val ahead = possAfter.radius + ballR + 6f
            val tbx = possAfter.x + possAfter.faceX * ahead
            val tby = possAfter.y + possAfter.faceY * ahead
            val lerp = min(1f, 20f * delta)
            ballX += (tbx - ballX) * lerp
            ballY += (tby - ballY) * lerp
            ballVX = possAfter.vx
            ballVY = possAfter.vy
            ballZ = 0f
            ballVZ = 0f

            val dirPoss = attackDir(possAfter.team)
            if (dirPoss > 0f) ballX = max(ballX, fieldLeft + ballR)
            else ballX = min(ballX, fieldRight - ballR)
            if (ballY !in goalBottom..goalTop) {
                ballX = ballX.coerceIn(fieldLeft + ballR, fieldRight - ballR)
            }
            ballY = ballY.coerceIn(fieldBottom + ballR, fieldTop - ballR)
        } else {
            updateFreeBall(delta)
        }

        val inGoalMouth = ballY in goalBottom..goalTop
        val elapsed = totalSeconds - timeLeft
        val minute = (elapsed * 90f / totalSeconds).toInt().coerceIn(1, 90)

        if (ballX + ballR >= fieldRight && inGoalMouth && ballZ < 40f) {
            val scoringTeam = directTeam
            if (scoringTeam == 0) playerScore++ else opponentScore++
            val scorer = lastKickerName.ifEmpty { if (scoringTeam == 0) "Player" else "Opponent" }
            goals.add(GoalEvent(scorer, scoringTeam, minute))
            goalSideRight = true
            netRippleSideRight = true
            netRippleTimer = 1.2f
            resetTimer = 1.9f
            possessor = null
            if (ballVX < 40f) ballVX = 130f
            goalToastTimer = 3.5f
            goalToastText = "GOAL!  $minute' — $scorer"
            goalToastTeam = scoringTeam
            goalFlashTimer = 1.0f
            return
        }
        if (ballX - ballR <= fieldLeft && inGoalMouth && ballZ < 40f) {
            val scoringTeam = 1 - directTeam
            if (scoringTeam == 0) playerScore++ else opponentScore++
            val scorer = lastKickerName.ifEmpty { if (scoringTeam == 0) "Player" else "Opponent" }
            goals.add(GoalEvent(scorer, scoringTeam, minute))
            goalSideRight = false
            netRippleSideRight = false
            netRippleTimer = 1.2f
            resetTimer = 1.9f
            possessor = null
            if (ballVX > -40f) ballVX = -130f
            goalToastTimer = 3.5f
            goalToastText = "GOAL!  $minute' — $scorer"
            goalToastTeam = scoringTeam
            goalFlashTimer = 1.0f
            return
        }
    }

    private fun updateFreeBall(delta: Float) {
        val speed = sqrt(ballVX * ballVX + ballVY * ballVY)
        if (speed > 0.01f) {
            val decay = exp(-1.15 * delta.toDouble()).toFloat()
            ballVX *= decay
            ballVY *= decay
        }
        if (ballVX * ballVX + ballVY * ballVY < 25f) { ballVX = 0f; ballVY = 0f }

        ballX += ballVX * delta
        ballY += ballVY * delta

        if (ballZ > 0f || ballVZ > 0f) {
            ballZ += ballVZ * delta
            ballVZ -= 820f * delta
            if (ballZ <= 0f) { ballZ = 0f; ballVZ = 0f }
        }

        val inMouth = ballY in goalBottom..goalTop
        if (ballY - ballR < fieldBottom) { ballY = fieldBottom + ballR; ballVY = -ballVY * 0.7f }
        if (ballY + ballR > fieldTop) { ballY = fieldTop - ballR; ballVY = -ballVY * 0.7f }
        val netDepth = 18f
        if (!inMouth) {
            if (ballX - ballR < fieldLeft) { ballX = fieldLeft + ballR; ballVX = -ballVX * 0.7f }
            if (ballX + ballR > fieldRight) { ballX = fieldRight - ballR; ballVX = -ballVX * 0.7f }
        } else {
            if (ballX - ballR < fieldLeft - netDepth) {
                ballX = fieldLeft - netDepth + ballR
                ballVX = -ballVX * 0.5f
            }
            if (ballX + ballR > fieldRight + netDepth) {
                ballX = fieldRight + netDepth - ballR
                ballVX = -ballVX * 0.5f
            }
        }

        val ballSpeed = sqrt(ballVX * ballVX + ballVY * ballVY)
        if (ballSpeed > 140f && ballZ < 42f) {
            for (e in entities) {
                if (!e.isGK) continue
                val towardOwnGoal = if (attackDir(e.team) > 0f) ballVX < -90f else ballVX > 90f
                if (!towardOwnGoal) continue
                val d = dist(e.x, e.y, ballX, ballY)
                if (d < 62f) {
                    val speedOut = abs(ballVX) * 0.35f + 80f
                    if (attackDir(e.team) > 0f) {
                        ballVX = speedOut
                        ballX = max(ballX, e.x + e.radius + ballR + 4f)
                    } else {
                        ballVX = -speedOut
                        ballX = min(ballX, e.x - e.radius - ballR - 4f)
                    }
                    ballVY = (ballY - centerY) * 1.1f + (if ((e.number % 2) == 0) 60f else -60f)
                    ballVZ = 45f
                    e.noControlTimer = 0.5f
                    lastKickerName = e.name
                    lastKickerTeam = e.team
                    return
                }
            }
        }

        for (e in entities) {
            if (e.noControlTimer > 0f) continue
            val d = dist(e.x, e.y, ballX, ballY)
            if (d < e.radius + ballR && d > 0.01f && ballZ < 34f) {
                val overlap = e.radius + ballR - d
                val nx = (ballX - e.x) / d
                val ny = (ballY - e.y) / d
                ballX += nx * overlap
                ballY += ny * overlap
                val vn = ballVX * nx + ballVY * ny
                if (vn < 0f) {
                    ballVX -= 1.4f * vn * nx
                    ballVY -= 1.4f * vn * ny
                }
                ballVX += e.vx * 0.4f
                ballVY += e.vy * 0.4f
                lastKickerName = e.name
                lastKickerTeam = e.team
            }
        }
    }

    // ================= HELPERS =================

    private fun arcRing(
        shapes: ShapeRenderer, cx: Float, cy: Float, radius: Float,
        startDeg: Float, sweepDeg: Float, thickness: Float, color: Color, segments: Int = 48
    ) {
        shapes.setColor(color)
        val step = sweepDeg / segments
        for (i in 0 until segments) {
            val a1 = (startDeg + step * i) * PI.toFloat() / 180f
            val a2 = (startDeg + step * (i + 1)) * PI.toFloat() / 180f
            val x1 = cx + cos(a1) * radius
            val y1 = cy + sin(a1) * radius
            val x2 = cx + cos(a2) * radius
            val y2 = cy + sin(a2) * radius
            shapes.rectLine(x1, y1, x2, y2, thickness)
        }
    }

    private fun btnLabelColor(enabled: Boolean): Color =
        if (enabled) Color(0.98f, 0.98f, 1f, 0.95f)
        else Color(0.55f, 0.60f, 0.70f, 0.55f)

    // ================= HUD =================

    private fun drawHudShapes(shapes: ShapeRenderer, proj: Matrix4, w: Float, h: Float) {
        shapes.projectionMatrix = proj
        shapes.begin(ShapeRenderer.ShapeType.Filled)

        val barW = scoreBarW
        val barH = scoreBarH
        val barX = w / 2f - barW / 2f
        val barY = h - barH - 20f

        // ---- Vignette (top/bottom edges) ----
        for (i in 0 until 3) {
            val alpha = 0.28f * (1f - i / 3f)
            shapes.setColor(0f, 0f, 0f, alpha)
            shapes.rect(0f, h - 24f * (i + 1), w, 24f)
            shapes.rect(0f, 24f * i, w, 24f)
        }

        // ---- Pause button ----
        val pauseBg = if (paused) Color(0.16f, 0.26f, 0.44f, 0.96f)
                      else Color(0.06f, 0.10f, 0.18f, 0.88f)
        roundedRect(shapes, pauseRect.x - 1.5f, pauseRect.y - 1.5f,
            pauseRect.width + 3f, pauseRect.height + 3f, 9.5f, Color(1f, 1f, 1f, 0.18f))
        roundedRect(shapes, pauseRect.x, pauseRect.y,
            pauseRect.width, pauseRect.height, 8f, pauseBg)
        shapes.setColor(1f, 1f, 1f, 0.95f)
        shapes.rect(pauseRect.x + 14f, pauseRect.y + 11f, 6f, 22f)
        shapes.rect(pauseRect.x + 26f, pauseRect.y + 11f, 6f, 22f)

        // ---- Sprint pill with stamina fill ----
        val sprintActive = speedBoost && stamina > 0f
        val staminaFrac = (stamina / 100f).coerceIn(0f, 1f)
        val sprintCol = when {
            staminaFrac > 0.5f -> Color(0.25f, 0.85f, 0.35f, 1f)
            staminaFrac > 0.25f -> Color(0.95f, 0.80f, 0.20f, 1f)
            else -> Color(0.95f, 0.25f, 0.20f, 1f)
        }
        val sprintBorder = if (sprintActive) Color(0.45f, 0.95f, 0.55f, 0.7f)
                           else Color(1f, 1f, 1f, 0.18f)
        roundedRect(shapes, boostRect.x - 1.5f, boostRect.y - 1.5f,
            boostRect.width + 3f, boostRect.height + 3f, 9.5f, sprintBorder)
        roundedRect(shapes, boostRect.x, boostRect.y,
            boostRect.width, boostRect.height, 8f, Color(0.06f, 0.10f, 0.18f, 0.92f))
        if (staminaFrac > 0.01f) {
            val fillH = boostRect.height * staminaFrac
            roundedRect(shapes, boostRect.x, boostRect.y, boostRect.width, fillH, 8f,
                Color(sprintCol.r, sprintCol.g, sprintCol.b, 0.55f))
        }

        // ---- Scoreboard ----
        roundedRect(shapes, barX - 4f, barY - 4f, barW + 8f, barH + 8f, 14f, Color(0f, 0f, 0f, 0.48f))
        roundedRect(shapes, barX - 1f, barY - 1f, barW + 2f, barH + 2f, 12f, Color(1f, 1f, 1f, 0.16f))
        roundedRect(shapes, barX, barY, barW, barH, 11f, Color(0.05f, 0.08f, 0.14f, 0.95f))

        // Home jersey gradient (left half)
        val gradW = barW * 0.42f
        val strips = 10
        for (i in 0 until strips) {
            val t = i / (strips - 1f)
            val alpha = (1f - t) * 0.72f
            val sx = barX + 5f + gradW * i / strips
            val sw = gradW / strips + 1f
            shapes.setColor(homeColor.r, homeColor.g, homeColor.b, alpha)
            shapes.rect(sx, barY + 5f, sw, barH - 10f)
        }
        // Away jersey gradient (right half)
        for (i in 0 until strips) {
            val t = i / (strips - 1f)
            val alpha = (1f - t) * 0.72f
            val sx = barX + barW - 5f - gradW + gradW * i / strips
            val sw = gradW / strips + 1f
            shapes.setColor(awayColor.r, awayColor.g, awayColor.b, alpha)
            shapes.rect(sx, barY + 5f, sw, barH - 10f)
        }

        // Score plate
        roundedRect(shapes, barX + barW / 2f - 70f, barY + 8f, 140f, barH - 16f, 10f,
            Color(0.94f, 0.96f, 1f, 1f))
        roundedRect(shapes, barX + barW / 2f - 70f, barY + barH - 10f, 140f, 3f, 1.5f,
            Color(1f, 1f, 1f, 0.98f))

        // Timer pill (right of scoreboard)
        val timerX = barX + barW + 12f
        val timerY = barY
        val timerW = 116f
        val timerH = barH
        roundedRect(shapes, timerX - 3f, timerY - 3f, timerW + 6f, timerH + 6f, 12f, Color(0f, 0f, 0f, 0.48f))
        roundedRect(shapes, timerX - 1f, timerY - 1f, timerW + 2f, timerH + 2f, 10f, Color(1f, 1f, 1f, 0.16f))
        roundedRect(shapes, timerX, timerY, timerW, timerH, 9f, Color(0.05f, 0.08f, 0.14f, 0.95f))

        // Possession bar
        val possBarX = barX + 6f
        val possBarY = barY - 12f
        val possBarW = barW - 12f
        val possBarH = 6f
        val totalPoss = homePossessionTime + awayPossessionTime
        val homeFrac = if (totalPoss > 0.1f) (homePossessionTime / totalPoss).coerceIn(0.05f, 0.95f) else 0.5f
        roundedRect(shapes, possBarX - 1f, possBarY - 1f, possBarW + 2f, possBarH + 2f, 4f, Color(0f, 0f, 0f, 0.55f))
        roundedRect(shapes, possBarX, possBarY, possBarW, possBarH, 3f, Color(0.05f, 0.07f, 0.12f, 0.85f))
        val homeW = possBarW * homeFrac
        val awayW = possBarW - homeW
        if (homeW > 1f) roundedRect(shapes, possBarX, possBarY, homeW, possBarH, 3f, homeColor.cpy())
        if (awayW > 1f) roundedRect(shapes, possBarX + homeW, possBarY, awayW, possBarH, 3f, awayColor.cpy())

        // ---- Joystick ----
        shapes.setColor(1f, 1f, 1f, 0.20f); shapes.circle(joyCenterX, joyCenterY, joyOuterR, 48)
        shapes.setColor(1f, 1f, 1f, 0.05f); shapes.circle(joyCenterX, joyCenterY, joyOuterR - 6f, 48)
        shapes.setColor(1f, 1f, 1f, 0.80f); shapes.circle(joyCenterX, joyCenterY, joyOuterR, 48)
        shapes.setColor(0.10f, 0.14f, 0.22f, 0.55f); shapes.circle(joyCenterX, joyCenterY, joyOuterR - 4f, 48)

        shapes.setColor(1f, 1f, 1f, 0.85f)
        shapes.triangle(joyCenterX - 8f, joyCenterY + joyOuterR * 0.62f, joyCenterX + 8f, joyCenterY + joyOuterR * 0.62f, joyCenterX, joyCenterY + joyOuterR * 0.78f)
        shapes.triangle(joyCenterX - 8f, joyCenterY - joyOuterR * 0.62f, joyCenterX + 8f, joyCenterY - joyOuterR * 0.62f, joyCenterX, joyCenterY - joyOuterR * 0.78f)
        shapes.triangle(joyCenterX - joyOuterR * 0.62f, joyCenterY + 8f, joyCenterX - joyOuterR * 0.62f, joyCenterY - 8f, joyCenterX - joyOuterR * 0.78f, joyCenterY)
        shapes.triangle(joyCenterX + joyOuterR * 0.62f, joyCenterY + 8f, joyCenterX + joyOuterR * 0.62f, joyCenterY - 8f, joyCenterX + joyOuterR * 0.78f, joyCenterY)

        val kx = joyCenterX + joyVectorX * (joyOuterR - joyKnobR * 0.55f)
        val ky = joyCenterY + joyVectorY * (joyOuterR - joyKnobR * 0.55f)
        shapes.setColor(0.28f, 0.33f, 0.43f, 0.90f); shapes.circle(kx, ky, joyKnobR + 2f, 36)
        shapes.setColor(if (joyActive) Color(0.42f, 0.52f, 0.68f, 0.98f) else Color(0.85f, 0.90f, 0.95f, 0.88f))
        shapes.circle(kx, ky, joyKnobR, 36)
        shapes.setColor(0.60f, 0.68f, 0.78f, 0.90f); shapes.circle(kx, ky, joyKnobR - 6f, 36)

        // ---- Action buttons (contextual dimming) ----
        val ctrlShape = controlledEntity()
        val haveBallShape = possessor != null && possessor === ctrlShape
        val enabledA = haveBallShape
        val enabledB = haveBallShape
        val enabledC = haveBallShape
        val enabledO = haveBallShape
        val enabledT = !haveBallShape
        val enabledS = true

        fun drawActionBtn(cx: Float, cy: Float, r: Float, pressed: Boolean, accent: Color, enabled: Boolean) {
            val a = if (enabled) 1f else 0.4f
            val s = if (pressed) 0.94f else 1f
            shapes.setColor(accent.r, accent.g, accent.b, (if (pressed) 0.55f else 0.35f) * a)
            shapes.circle(cx, cy, r * s, 40)
            shapes.setColor(
                0.35f + accent.r * 0.18f, 0.40f + accent.g * 0.18f, 0.50f + accent.b * 0.18f,
                (if (pressed) 0.72f else 0.45f) * a
            )
            shapes.circle(cx, cy, (r - 4f) * s, 40)
            shapes.setColor(1f, 1f, 1f, 0.40f * a)
            shapes.circle(cx, cy, (r - 8f) * s, 40)
            shapes.setColor(
                0.35f + accent.r * 0.18f, 0.40f + accent.g * 0.18f, 0.50f + accent.b * 0.18f, 0.50f * a
            )
            shapes.circle(cx, cy, (r - 12f) * s, 40)
        }
        drawActionBtn(btnAX, btnAY, btnAR, shootCharging || btnAPointer != -1, Color(1f, 0.55f, 0.15f, 1f), enabledA)
        drawActionBtn(btnBX, btnBY, btnBR, btnBPointer != -1, Color(0.25f, 0.75f, 1f, 1f), enabledB)
        drawActionBtn(btnCX, btnCY, btnCR, btnCPointer != -1, Color(0.25f, 0.75f, 1f, 1f), enabledC)
        drawActionBtn(btnSX, btnSY, btnSR, btnSPointer != -1, Color(0.75f, 0.80f, 0.90f, 1f), enabledS)
        drawActionBtn(btnTX, btnTY, btnTR, btnTPointer != -1, Color(1f, 0.35f, 0.35f, 1f), enabledT)
        drawActionBtn(btnOX, btnOY, btnOR, btnOPointer != -1, Color(0.85f, 0.65f, 1f, 1f), enabledO)

        // Shoot charge ring around HARD KICK
        if (shootCharging) {
            val ringR = btnAR - 4f
            arcRing(shapes, btnAX, btnAY, ringR, 0f, 360f, 3f, Color(1f, 1f, 1f, 0.25f), 40)
            val charge = shootCharge
            val col = Color(1f - charge * 0.65f, 0.9f - charge * 0.45f, 0.2f, 0.95f)
            arcRing(shapes, btnAX, btnAY, ringR, 90f, -360f * charge, 9f, col, 40)
        }

        // ---- Radar (upgraded) ----
        val radarW = 220f
        val radarH = 110f
        val radarX = w / 2f - radarW / 2f
        val radarY = 44f
        val pad = 10f
        val pLeft = radarX + pad
        val pRight = radarX + radarW - pad
        val pTop = radarY + radarH - pad
        val pBottom = radarY + pad

        roundedRect(shapes, radarX - 3f, radarY - 3f, radarW + 6f, radarH + 6f, 12f, Color(0f, 0f, 0f, 0.55f))
        roundedRect(shapes, radarX - 1.5f, radarY - 1.5f, radarW + 3f, radarH + 3f, 10f, Color(1f, 1f, 1f, 0.20f))
        roundedRect(shapes, radarX, radarY, radarW, radarH, 8f, Color(0.06f, 0.18f, 0.10f, 0.92f))

        shapes.setColor(1f, 1f, 1f, 0.55f)
        shapes.rectLine(pLeft, pTop, pRight, pTop, 1.5f)
        shapes.rectLine(pRight, pTop, pRight, pBottom, 1.5f)
        shapes.rectLine(pRight, pBottom, pLeft, pBottom, 1.5f)
        shapes.rectLine(pLeft, pBottom, pLeft, pTop, 1.5f)

        val midX = radarX + radarW / 2f
        val cyR = radarY + radarH / 2f
        shapes.rectLine(midX, pTop, midX, pBottom, 1.2f)
        arcRing(shapes, midX, cyR, 14f, 0f, 360f, 1.2f, Color(1f, 1f, 1f, 0.55f), 32)

        val penW = 20f
        val penH = 46f
        shapes.setColor(1f, 1f, 1f, 0.55f)
        shapes.rectLine(pLeft, cyR - penH / 2, pLeft + penW, cyR - penH / 2, 1.2f)
        shapes.rectLine(pLeft + penW, cyR - penH / 2, pLeft + penW, cyR + penH / 2, 1.2f)
        shapes.rectLine(pLeft + penW, cyR + penH / 2, pLeft, cyR + penH / 2, 1.2f)
        shapes.rectLine(pRight, cyR - penH / 2, pRight - penW, cyR - penH / 2, 1.2f)
        shapes.rectLine(pRight - penW, cyR - penH / 2, pRight - penW, cyR + penH / 2, 1.2f)
        shapes.rectLine(pRight - penW, cyR + penH / 2, pRight, cyR + penH / 2, 1.2f)

        // Attack direction arrow (at attack goal)
        val atkDir = attackDir(0)
        val arrowDir = if (atkDir > 0f) 1f else -1f
        val arrowBaseX = if (atkDir > 0f) pRight + 3f else pLeft - 3f
        shapes.setColor(0.25f, 0.95f, 0.45f, 0.9f)
        shapes.triangle(
            arrowBaseX + arrowDir * 10f, cyR,
            arrowBaseX, cyR + 7f,
            arrowBaseX, cyR - 7f
        )

        // Dots
        for (e in entities) {
            val nx = ((e.x - fieldLeft) / fieldW).coerceIn(0f, 1f)
            val ny = ((e.y - fieldBottom) / fieldH).coerceIn(0f, 1f)
            val dx = pLeft + nx * (pRight - pLeft)
            val dy = pBottom + ny * (pTop - pBottom)
            val col = if (e.team == 0) homeColor else awayColor
            shapes.setColor(0f, 0f, 0f, 0.55f)
            shapes.circle(dx, dy, 3.6f, 10)
            shapes.setColor(col.r, col.g, col.b, 1f)
            shapes.circle(dx, dy, 2.6f, 10)
        }
        val bnx = ((ballX - fieldLeft) / fieldW).coerceIn(0f, 1f)
        val bny = ((ballY - fieldBottom) / fieldH).coerceIn(0f, 1f)
        val bdx = pLeft + bnx * (pRight - pLeft)
        val bdy = pBottom + bny * (pTop - pBottom)
        shapes.setColor(1f, 0.92f, 0.15f, 1f)
        shapes.circle(bdx, bdy, 3.6f, 12)

        // ---- Goal flash ----
        if (goalFlashTimer > 0f) {
            for (i in 0 until 2) {
                val a = (goalFlashTimer / 1.0f) * 0.35f * (1f - i * 0.5f)
                val band = 30f
                shapes.setColor(1f, 1f, 1f, a)
                shapes.rect(0f, h - band * (i + 1), w, band)
                shapes.rect(0f, band * i, w, band)
                shapes.rect(band * i, 0f, band, h)
                shapes.rect(w - band * (i + 1), 0f, band, h)
            }
        }

        // ---- GOAL! broadcast strip ----
        if (resetTimer > 0f) {
            val goal = goals.lastOrNull()
            val goalTeam = goal?.team ?: 0
            val teamCol = if (goalTeam == 0) homeColor else awayColor
            val stripH = 96f
            val stripY = h / 2f - stripH / 2f + 20f
            val stripX = w / 2f - 400f
            val stripW = 800f

            roundedRect(shapes, stripX - 3f, stripY - 3f, stripW + 6f, stripH + 6f, 18f, Color(0f, 0f, 0f, 0.55f))
            roundedRect(shapes, stripX, stripY, stripW, stripH, 16f, Color(0.04f, 0.06f, 0.12f, 0.92f))
            for (i in 0 until 8) {
                val t = i / 7f
                val alpha = (1f - t) * 0.65f
                val sx = stripX + stripW * 0.5f * i / 8f
                val sw = stripW * 0.5f / 8f + 1f
                shapes.setColor(teamCol.r, teamCol.g, teamCol.b, alpha)
                shapes.rect(sx + 6f, stripY + 6f, sw, stripH - 12f)
            }
            roundedRect(shapes, stripX + 8f, stripY + 6f, stripW - 16f, 3f, 1.5f, Palette.ACCENT_GOLD)
        }

        // ---- Goal toast (top-right) ----
        if (goalToastTimer > 0f) {
            val alpha = (goalToastTimer / 0.5f).coerceIn(0f, 1f)
            val toastW = 280f
            val toastH = 44f
            val toastX = w - toastW - 24f
            val toastY = h - 130f
            val teamCol = if (goalToastTeam == 0) homeColor else awayColor

            roundedRect(shapes, toastX - 2f, toastY - 2f, toastW + 4f, toastH + 4f, 12f, Color(0f, 0f, 0f, 0.55f * alpha))
            roundedRect(shapes, toastX, toastY, toastW, toastH, 10f, Color(0.06f, 0.10f, 0.18f, 0.92f * alpha))
            roundedRect(shapes, toastX, toastY, 6f, toastH, 4f, Color(teamCol.r, teamCol.g, teamCol.b, alpha))
            roundedRect(shapes, toastX + 6f, toastY + toastH - 2f, toastW - 6f, 2f, 1f,
                Color(Palette.ACCENT_GOLD.r, Palette.ACCENT_GOLD.g, Palette.ACCENT_GOLD.b, alpha))
        }

        // ---- Controlled player name plate (behind number text drawn in batch pass) ----
        val ctrlPlate = controlledEntity()
        if (ctrlPlate != null && !gameOver) {
            worldTo3D(ctrlPlate.x, ctrlPlate.y, p3)
            p3.y = 2.85f
            proj2d.set(p3)
            cam3d.project(proj2d)
            val surname = ctrlPlate.name.trim().split(" ").lastOrNull()?.uppercase() ?: ctrlPlate.name
            val plateText = "${ctrlPlate.number}  $surname"
            game.font.data.setScale(0.72f)
            layout.setText(game.font, plateText)
            val pw = layout.width + 26f
            val ph = 28f
            val px = proj2d.x - pw / 2f
            val py = proj2d.y + 32f
            roundedRect(shapes, px - 2f, py - 2f, pw + 4f, ph + 4f, 12f, Color(0f, 0f, 0f, 0.5f))
            roundedRect(shapes, px, py, pw, ph, 10f, Color(0.06f, 0.10f, 0.18f, 0.88f))
            roundedRect(shapes, px + 4f, py + ph - 2f, pw - 8f, 2f, 1f, Palette.ACCENT_GOLD)
        }

        shapes.end()
    }

    private fun drawHudText(w: Float, h: Float) {
        val barW = scoreBarW
        val barH = scoreBarH
        val barX = w / 2f - barW / 2f
        val barY = h - barH - 20f

        // Sprint label
        drawCentered("SPRINT", boostRect.x + boostRect.width / 2f, boostRect.y + boostRect.height / 2f, 0.55f, Color.WHITE)

        // Scoreboard
        drawCentered(homeTeam.short, barX + 52f, barY + barH / 2f, 0.82f, Color.WHITE)
        drawCentered(awayTeam.short, barX + barW - 52f, barY + barH / 2f, 0.82f, Color.WHITE)
        drawCentered("$playerScore - $opponentScore", barX + barW / 2f, barY + barH / 2f, 1.55f, Color(0.06f, 0.09f, 0.14f, 1f))

        // Timer pill
        val mins = (timeLeft / 60).toInt()
        val secs = (timeLeft % 60).toInt()
        val timeText = String.format(Locale.US, "%02d:%02d", mins, secs)
        val timeCol = when {
            timeLeft <= 10f -> Color(1f, 0.45f, 0.35f, 1f)
            timeLeft <= 30f -> Color(1f, 0.85f, 0.35f, 1f)
            else -> Color.WHITE
        }
        val timerX = barX + barW + 12f
        val timerW = 116f
        val timerCX = timerX + timerW / 2f
        drawCentered(timeText, timerCX, barY + barH / 2f + 10f, 1.05f, timeCol)

        val elapsed = totalSeconds - timeLeft
        val matchMinute = (elapsed * 90f / totalSeconds).toInt().coerceIn(0, 90)
        drawCentered("$matchMinute'", timerCX, barY + barH / 2f - 15f, 0.55f, Color(1f, 1f, 1f, 0.75f))

        // Action button labels
        val ctrlText = controlledEntity()
        val haveBallText = possessor != null && possessor === ctrlText
        val colA = btnLabelColor(haveBallText)
        val colB = btnLabelColor(haveBallText)
        val colC = btnLabelColor(haveBallText)
        val colO = btnLabelColor(haveBallText)
        val colT = btnLabelColor(!haveBallText)
        val colS = btnLabelColor(true)

        drawCentered("HARD KICK", btnAX, btnAY + 24f, 0.52f, colA)
        drawCentered("A", btnAX, btnAY - 12f, 1.75f, if (haveBallText) Color.WHITE else Color(0.75f, 0.78f, 0.85f, 0.55f))

        drawCentered("LOW", btnBX, btnBY + 18f, 0.50f, colB)
        drawCentered("B", btnBX, btnBY - 9f, 1.45f, if (haveBallText) Color.WHITE else Color(0.75f, 0.78f, 0.85f, 0.55f))

        drawCentered("LOFTED", btnCX, btnCY + 18f, 0.44f, colC)
        drawCentered("C", btnCX, btnCY - 9f, 1.45f, if (haveBallText) Color.WHITE else Color(0.75f, 0.78f, 0.85f, 0.55f))

        drawCentered("SWITCH", btnSX, btnSY + 14f, 0.36f, colS)
        drawCentered("S", btnSX, btnSY - 9f, 1.10f, Color.WHITE)

        drawCentered("TACKLE", btnTX, btnTY + 16f, 0.42f, colT)
        drawCentered("T", btnTX, btnTY - 10f, 1.30f, if (!haveBallText) Color.WHITE else Color(0.75f, 0.78f, 0.85f, 0.55f))

        drawCentered("1-2", btnOX, btnOY + 14f, 0.36f, colO)
        drawCentered("O", btnOX, btnOY - 8f, 1.10f, if (haveBallText) Color.WHITE else Color(0.75f, 0.78f, 0.85f, 0.55f))

        // Goal toast text
        if (goalToastTimer > 0f) {
            val alpha = (goalToastTimer / 0.5f).coerceIn(0f, 1f)
            val toastW = 280f
            val toastH = 44f
            val toastX = w - toastW - 24f
            val toastY = h - 130f
            drawCentered(goalToastText, toastX + toastW / 2f, toastY + toastH / 2f, 0.65f, Color(1f, 1f, 1f, alpha))
        }
    }

    private fun drawPlayerLabels(w: Float, h: Float) {
        val ctrl = controlledEntity()
        if (ctrl != null && !gameOver) {
            worldTo3D(ctrl.x, ctrl.y, p3)
            p3.y = 2.85f
            proj2d.set(p3)
            cam3d.project(proj2d)
            val sx = proj2d.x
            val sy = proj2d.y

            drawCentered("▼", sx, sy + 26f, 0.95f, Color(0.15f, 0.95f, 0.38f, 1f))

            val surname = ctrl.name.trim().split(" ").lastOrNull()?.uppercase() ?: ctrl.name
            val plateText = "${ctrl.number}  $surname"
            drawCentered(plateText, sx, sy + 46f, 0.72f, Color(1f, 0.98f, 0.88f, 1f))
        }
    }

    private fun renderNet(mb: ModelBatch, env: Environment, inst: ModelInstance, goalLineX: Float, rightSide: Boolean) {
        val rippleActive = netRippleTimer > 0f && netRippleSideRight == rightSide
        val ripple = if (rippleActive) (netRippleTimer / 1.2f).coerceIn(0f, 1f) else 0f
        val elapsedRipple = 1.2f - netRippleTimer
        val osc = if (ripple > 0f) sin(elapsedRipple * 26f) * ripple else 0f
        val bulge = ripple * 0.16f + osc * 0.09f
        val sx = 1f + bulge
        val sy = 1f + osc * 0.03f
        val sz = 1f + osc * 0.04f

        inst.transform.idt()
        inst.transform.translate(goalLineX, 0f, 0f)
        if (!rightSide) inst.transform.rotate(Vector3.Y, 180f)
        inst.transform.scale(sx, sy, sz)
        inst.calculateTransforms()
        mb.render(inst, env)
    }

    override fun render(delta: Float) {
        recomputeField()
        if (!initialized) {
            Match3D.ensureInit()
            init3DInstances()
            setupEntities()
            resetPositions()
            initialized = true
        }
        update(delta)

        val w = viewport.worldWidth
        val h = viewport.worldHeight

        worldTo3D(ballX, ballY, p3)
        var followX = (p3.x * 0.78f).coerceIn(-34f, 34f)
        var followZ = (p3.z * 0.22f).coerceIn(-6f, 6f)
        var zoomTarget = 0f
        if (resetTimer > 0f && !gameOver) {
            zoomTarget = 1f
            val goalWX = if (goalSideRight) fieldRight else fieldLeft
            worldTo3D(goalWX, centerY, p3)
            followX = (p3.x * 0.82f).coerceIn(-38f, 38f)
            followZ = (p3.z * 0.30f).coerceIn(-5f, 5f)
        } else if (!gameOver) {
            val sp = sqrt(ballVX * ballVX + ballVY * ballVY)
            if (sp > 210f && min(abs(ballX - fieldLeft), abs(ballX - fieldRight)) < 380f) {
                zoomTarget = 0.32f
            }
        }
        camZoom += (zoomTarget - camZoom) * min(1f, delta * 3.5f)
        val smooth = min(1f, delta * 4.5f)
        camFollowX += (followX - camFollowX) * smooth
        camFollowZ += (followZ - camFollowZ) * smooth

        val camY = 11.8f - 2.3f * camZoom
        val camZ = 21.5f + camFollowZ - 6.5f * camZoom
        val lookY = 1.4f + 0.55f * camZoom
        cam3d.position.set(camFollowX, camY, camZ)
        cam3d.lookAt(camFollowX * 0.92f, lookY, 1.5f + camFollowZ * 0.45f)
        cam3d.update()

        Gdx.gl.glClearColor(0.04f, 0.07f, 0.14f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT or GL20.GL_DEPTH_BUFFER_BIT)
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST)
        Gdx.gl.glDepthFunc(GL20.GL_LEQUAL)

        val mb = Match3D.modelBatch
        val env = Match3D.environment
        mb.begin(cam3d)

        mb.render(pitchInstance, env)
        mb.render(stadiumInstance, env)

        crowdTime += delta
        val celebratingCrowd = if (resetTimer > 0f && !gameOver) 1f else 0f
        val bobBase = 0.09f + 0.28f * celebratingCrowd
        for (i in Match3D.crowdInstances.indices) {
            val inst = Match3D.crowdInstances[i]
            val bob = sin(crowdTime * (2.2f + 1.4f * celebratingCrowd) + i * 0.85f) * bobBase +
                      sin(crowdTime * 1.1f - i * 0.55f) * 0.05f
            inst.transform.setToTranslation(0f, bob, 0f)
            inst.calculateTransforms()
            mb.render(inst, env)
        }

        renderNet(mb, env, rightNetInstance, 52.5f, true)
        renderNet(mb, env, leftNetInstance, -52.5f, false)

        for (e in entities) {
            val sh = e.shadowInstance ?: continue
            worldTo3D(e.x, e.y, p3)
            sh.transform.setToTranslation(p3.x, 0.04f, p3.z)
            sh.calculateTransforms()
            mb.render(sh, env)
        }
        worldTo3D(ballX, ballY, p3)
        ballShadowInstance.transform.setToTranslation(p3.x, 0.035f, p3.z).scale(0.55f, 1f, 0.55f)
        ballShadowInstance.calculateTransforms()
        mb.render(ballShadowInstance, env)

        val ctrlRender = controlledEntity()

        if (ctrlRender != null && !gameOver) {
            worldTo3D(ctrlRender.x, ctrlRender.y, p3)
            selectionRingInstance.transform.setToTranslation(p3.x, 0.06f, p3.z)
            selectionRingInstance.calculateTransforms()
            mb.render(selectionRingInstance, env)
        }

        for (e in entities) {
            val mi = e.modelInstance ?: continue
            worldTo3D(e.x, e.y, p3)
            val angleDeg = MathUtils.atan2(e.faceX, -e.faceY) * MathUtils.radiansToDegrees
            val slideAmt = if (e === ctrlRender && slideTimer > 0f) (slideTimer / 0.42f).coerceIn(0f, 1f) else 0f

            mi.transform.setToTranslation(p3.x, 0.02f - 0.24f * slideAmt, p3.z)
            mi.transform.rotate(Vector3.Y, angleDeg)
            if (slideAmt > 0f) mi.transform.rotate(Vector3.X, -58f * slideAmt)

            val swing = sin(e.animPhase) * 38f * e.moveBlend
            val lLegRot = if (slideAmt > 0f) -65f * slideAmt else swing
            val rLegRot = if (slideAmt > 0f) -65f * slideAmt else -swing
            val lArmRot = if (slideAmt > 0f) 35f * slideAmt else -swing * 0.85f
            val rArmRot = if (slideAmt > 0f) 35f * slideAmt else swing * 0.85f

            mi.getNode("leftLeg")?.rotation?.setFromAxis(Vector3.X, lLegRot)
            mi.getNode("rightLeg")?.rotation?.setFromAxis(Vector3.X, rLegRot)
            mi.getNode("leftArm")?.rotation?.setFromAxis(Vector3.X, lArmRot)
            mi.getNode("rightArm")?.rotation?.setFromAxis(Vector3.X, rArmRot)

            val offY = -0.76
            val offZ = 0.06
            val angLD = lLegRot * PI / 180.0
            val angRD = rLegRot * PI / 180.0
            mi.getNode("leftBoot")?.let { b ->
                val ry = (offY * cos(angLD) - offZ * sin(angLD)).toFloat()
                val rz = (offY * sin(angLD) + offZ * cos(angLD)).toFloat()
                b.translation.set(-0.15f, 0.82f + ry, rz)
                b.rotation.setFromAxis(Vector3.X, lLegRot)
            }
            mi.getNode("rightBoot")?.let { b ->
                val ry = (offY * cos(angRD) - offZ * sin(angRD)).toFloat()
                val rz = (offY * sin(angRD) + offZ * cos(angRD)).toFloat()
                b.translation.set(0.15f, 0.82f + ry, rz)
                b.rotation.setFromAxis(Vector3.X, rLegRot)
            }

            mi.calculateTransforms()
            mb.render(mi, env)
        }

        worldTo3D(ballX, ballY, p3)
        val ballHeight3D = 0.62f + ballZ * 0.045f
        val bSpeed2 = sqrt(ballVX * ballVX + ballVY * ballVY)
        if (bSpeed2 > 1f) {
            ballSpinAxis.set(-ballVY, 0f, -ballVX).nor()
            val mps = bSpeed2 * 0.09f
            val degPerSec = mps / 0.414f * MathUtils.radiansToDegrees
            ballSpinDeg = (ballSpinDeg + degPerSec * 0.65f * delta) % 360f
        }
        ballInstance.transform.setToTranslation(p3.x, ballHeight3D, p3.z)
        ballInstance.transform.rotate(ballSpinAxis, ballSpinDeg)
        ballInstance.transform.scale(1.15f, 1.15f, 1.15f)
        ballInstance.calculateTransforms()
        mb.render(ballInstance, env)

        if (bSpeed2 > 70f || ballVZ > 20f) {
            trail.add(Vector3(p3.x, ballHeight3D, p3.z))
            while (trail.size > trailInstances.size) trail.removeAt(0)
        } else if (trail.isNotEmpty()) {
            trail.removeAt(0)
        }
        for (i in trail.indices) {
            val ti = trailInstances[i]
            val f = (i + 1f) / trail.size.toFloat()
            val sc = 0.55f + 0.45f * f
            ti.transform.setToTranslation(trail[i]).scale(sc, sc, sc)
            ti.calculateTransforms()
            mb.render(ti, env)
        }

        val ctrl = ctrlRender
        if (ctrl != null && !gameOver) {
            worldTo3D(ctrl.x, ctrl.y, p3)
            pointerInstance.transform.setToTranslation(p3.x, 2.95f, p3.z).scale(0.8f, 1f, 0.8f)
            pointerInstance.calculateTransforms()
            mb.render(pointerInstance, env)
        }

        mb.end()
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST)

        // ---------- 2D HUD PASS ----------
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)

        game.camera.update()
        val proj = game.camera.combined

        drawHudShapes(game.shapes, proj, w, h)

        game.batch.projectionMatrix = proj
        game.batch.begin()
        drawPlayerLabels(w, h)
        drawHudText(w, h)

        if (resetTimer > 0f) {
            val goal = goals.lastOrNull()
            val scorer = goal?.scorer ?: ""
            val minute = goal?.minute ?: 0
            drawCentered("GOAL!", w / 2f, h / 2f + 42f, 2.6f, Color(1f, 0.95f, 0.3f, 1f))
            drawCentered("$minute' — ${scorer.uppercase()}", w / 2f, h / 2f - 12f, 1.0f, Color(1f, 1f, 1f, 0.95f))
        }

        game.batch.end()

        if (paused) {
            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0f, 0f, 0f, 0.75f)
            game.shapes.rect(0f, 0f, w, h)
            val pW = 500f
            val pH = 420f
            val pX = w / 2f - pW / 2f
            val pY = h / 2f - pH / 2f
            Ui.shadow(game.shapes, pX - 4f, pY - 4f, pW + 8f, pH + 8f, 24f, 0.5f)
            Ui.roundedRectBordered(game.shapes, pX, pY, pW, pH, 22f, Palette.SURFACE, Palette.BORDER, 2f)
            val stripH = 6f
            val stripY = pY + pH - stripH
            game.shapes.setColor(homeColor)
            game.shapes.rect(pX + 12f, stripY, pW / 2f - 12f, stripH)
            game.shapes.setColor(awayColor)
            game.shapes.rect(pX + pW / 2f, stripY, pW / 2f - 12f, stripH)
            Ui.roundedRectBordered(game.shapes, pauseResumeRect.x, pauseResumeRect.y,
                pauseResumeRect.width, pauseResumeRect.height, 14f,
                Color(0.18f, 0.68f, 0.30f, 1f), Color(0.4f, 0.95f, 0.55f, 0.4f), 2f)
            Ui.roundedRectBordered(game.shapes, pauseExitRect.x, pauseExitRect.y,
                pauseExitRect.width, pauseExitRect.height, 14f,
                Color(0.58f, 0.20f, 0.20f, 1f), Color(0.95f, 0.4f, 0.4f, 0.4f), 2f)
            game.shapes.end()

            game.batch.begin()
            drawCentered("PAUSED", w / 2f, h / 2f + 150f, 2.4f, Color.WHITE)
            drawCentered("${homeTeam.short}  $playerScore - $opponentScore  ${awayTeam.short}",
                w / 2f, h / 2f + 100f, 1.2f, Color(1f, 0.9f, 0.3f, 1f))
            val totalP = homePossessionTime + awayPossessionTime
            val homePct = if (totalP > 0f) (homePossessionTime / totalP * 100f).toInt() else 50
            drawCentered("POSSESSION  $homePct% - ${100 - homePct}%",
                w / 2f, h / 2f + 62f, 0.85f, Palette.TEXT_MUTED)
            drawCentered("RESUME", pauseResumeRect.x + pauseResumeRect.width / 2f,
                pauseResumeRect.y + pauseResumeRect.height / 2f, 1.3f, Color.WHITE)
            drawCentered("EXIT TO MENU", pauseExitRect.x + pauseExitRect.width / 2f,
                pauseExitRect.y + pauseExitRect.height / 2f, 1.2f, Color.WHITE)
            game.batch.end()
        }

        if (halftimeTimer > 0f) {
            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0f, 0f, 0f, 0.65f)
            game.shapes.rect(0f, 0f, w, h)
            val pW = 560f
            val pH = 260f
            val pX = w / 2f - pW / 2f
            val pY = h / 2f - pH / 2f
            Ui.shadow(game.shapes, pX - 4f, pY - 4f, pW + 8f, pH + 8f, 24f, 0.5f)
            Ui.roundedRectBordered(game.shapes, pX, pY, pW, pH, 22f, Palette.SURFACE, Palette.BORDER, 2f)
            val stripH = 6f
            val stripY = pY + pH - stripH
            game.shapes.setColor(homeColor)
            game.shapes.rect(pX + 12f, stripY, pW / 2f - 12f, stripH)
            game.shapes.setColor(awayColor)
            game.shapes.rect(pX + pW / 2f, stripY, pW / 2f - 12f, stripH)
            game.shapes.end()

            game.batch.begin()
            drawCentered("HALF TIME", w / 2f, h / 2f + 70f, 2.4f, Color.WHITE)
            drawCentered("SWITCHING SIDES", w / 2f, h / 2f + 30f, 1.05f, Palette.TEXT_MUTED)
            drawCentered("$playerScore - $opponentScore", w / 2f, h / 2f - 25f, 1.6f, Color(1f, 0.9f, 0.3f, 1f))
            val totalP = homePossessionTime + awayPossessionTime
            val homePct = if (totalP > 0f) (homePossessionTime / totalP * 100f).toInt() else 50
            drawCentered("POSSESSION $homePct% - ${100 - homePct}%   SHOTS $homeShots - $awayShots",
                w / 2f, h / 2f - 80f, 0.82f, Palette.TEXT_MUTED)
            game.batch.end()
        }

        if (gameOver) {
            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0f, 0f, 0f, 0.82f)
            game.shapes.rect(0f, 0f, w, h)
            val pW = 680f
            val pH = 460f
            val pX = w / 2f - pW / 2f
            val pY = h / 2f - pH / 2f
            Ui.shadow(game.shapes, pX - 4f, pY - 4f, pW + 8f, pH + 8f, 26f, 0.5f)
            Ui.roundedRectBordered(game.shapes, pX, pY, pW, pH, 24f, Palette.SURFACE, Palette.BORDER, 2f)

            val resultCol = when {
                playerScore > opponentScore -> Color(0.25f, 0.85f, 0.35f, 1f)
                playerScore < opponentScore -> Color(0.95f, 0.35f, 0.35f, 1f)
                else -> Palette.ACCENT_GOLD
            }
            game.shapes.setColor(resultCol)
            game.shapes.rect(pX + 12f, pY + pH - 6f, pW - 24f, 6f)
            Ui.roundedRectFilled(game.shapes, w / 2f - 140f, h / 2f - 40f, 280f, 100f, 16f,
                Color(0.08f, 0.12f, 0.20f, 1f))
            game.shapes.end()

            game.batch.begin()
            val result = when {
                playerScore > opponentScore -> "YOU WIN!"
                playerScore < opponentScore -> "YOU LOSE"
                else -> "DRAW"
            }
            drawCentered(result, w / 2f, h / 2f + 150f, 3.0f, resultCol)
            drawCentered("$playerScore - $opponentScore", w / 2f, h / 2f + 10f, 2.4f, Color.WHITE)

            if (goals.isNotEmpty()) {
                drawCentered("SCORERS", w / 2f, h / 2f - 60f, 0.78f, Palette.ACCENT_GOLD)
                val displayed = goals.takeLast(4)
                displayed.forEachIndexed { i, g ->
                    val teamTag = if (g.team == 0) homeTeam.short else awayTeam.short
                    drawCentered("${g.minute}'  ${g.scorer}  ($teamTag)",
                        w / 2f, h / 2f - 90f - i * 22f, 0.72f, Color(1f, 1f, 1f, 0.88f))
                }
            }

            drawCentered("TAP TO CONTINUE", w / 2f, h / 2f - 200f, 1.3f, Palette.TEXT_MUTED)
            game.batch.end()
        }

        game.font.data.setScale(1f)
        game.font.color = Color.WHITE

        Gdx.gl.glDisable(GL20.GL_BLEND)
    }

    private fun roundedRect(shapes: ShapeRenderer, x: Float, y: Float, w: Float, h: Float, r: Float, color: Color) {
        val rr = r.coerceAtMost(min(w, h) / 2f)
        shapes.setColor(color)
        shapes.rect(x + rr, y, w - rr * 2f, h)
        shapes.rect(x, y + rr, rr, h - rr * 2f)
        shapes.rect(x + w - rr, y + rr, rr, h - rr * 2f)
        shapes.circle(x + rr, y + rr, rr, 16)
        shapes.circle(x + w - rr, y + rr, rr, 16)
        shapes.circle(x + rr, y + h - rr, rr, 16)
        shapes.circle(x + w - rr, y + h - rr, rr, 16)
    }

    private fun drawCentered(str: String, cx: Float, centerY: Float, scale: Float, color: Color) {
        game.font.data.setScale(scale)
        game.font.color = color
        layout.setText(game.font, str)
        game.font.draw(game.batch, layout, cx - layout.width / 2f, centerY + layout.height / 2f)
    }

    override fun resize(width: Int, height: Int) {
        viewport.update(width, height, true)
        cam3d.viewportWidth = viewport.worldWidth
        cam3d.viewportHeight = viewport.worldHeight
        cam3d.update()
        recomputeField()
    }

    override fun pause() {}
    override fun resume() {}
    override fun hide() {}
    override fun dispose() {}
}
