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

/** Shared 3D resources built once, reused across matches. */
object Match3D {
    lateinit var modelBatch: ModelBatch
    lateinit var environment: Environment
    lateinit var pitchModel: Model
    lateinit var stadiumModel: Model
    lateinit var playerModel: Model
    lateinit var ballModel: Model
    lateinit var shadowModel: Model
    lateinit var pointerModel: Model
    var initialized = false

    private val ATTRS: Long = Usage.Position.toLong() or Usage.Normal.toLong()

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
    }

    private fun buildPitchModel(): Model {
        val matGrassDark = Material("grass_dark", ColorAttribute.createDiffuse(Color(0.08f, 0.36f, 0.11f, 1f)))
        val matGrassLight = Material("grass_light", ColorAttribute.createDiffuse(Color(0.16f, 0.52f, 0.19f, 1f)))
        val matLine = Material("line", ColorAttribute.createDiffuse(Color(1f, 1f, 1f, 1f)))
        val matGoal = Material("goal", ColorAttribute.createDiffuse(Color.WHITE))
        val matNet = Material("net", ColorAttribute.createDiffuse(Color.WHITE), BlendingAttribute(0.35f))

        val mb = ModelBuilder()
        mb.begin()

        val basePb = mb.part("base_grass", GL20.GL_TRIANGLES, ATTRS, matGrassDark)
        basePb.setVertexTransform(Matrix4().translate(0f, -0.10f, 0f))
        basePb.box(105f, 0.20f, 68f)

        // Bold mowing stripes
        val stripes = 14
        val sw = 105f / stripes
        val stripeLightPb = mb.part("stripe_light", GL20.GL_TRIANGLES, ATTRS, matGrassLight)
        for (i in 0 until stripes step 2) {
            val cx = -52.5f + sw * i + sw / 2f
            stripeLightPb.setVertexTransform(Matrix4().translate(cx, 0.025f, 0f))
            stripeLightPb.box(sw, 0.03f, 68f)
        }

        // Crisp thick white lines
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

        // Solid center circle (72 overlapping segments)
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

        // Penalty boxes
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

        // Goal areas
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

        // Goals frame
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

        // Nets
        val netPb = mb.part("goal_nets", GL20.GL_TRIANGLES, ATTRS, matNet)
        for (side in listOf(-1f, 1f)) {
            val gx = side * 52.5f
            val backX = gx + side * 1.8f
            val midX = (gx + backX) / 2f
            netPb.setVertexTransform(Matrix4().translate(backX, postH / 2f, 0f)); netPb.box(0.05f, postH, goalHalfW * 2f)
            netPb.setVertexTransform(Matrix4().translate(midX, postH, 0f)); netPb.box(1.8f, 0.05f, goalHalfW * 2f)
            netPb.setVertexTransform(Matrix4().translate(midX, postH / 2f, -goalHalfW)); netPb.box(1.8f, postH, 0.05f)
            netPb.setVertexTransform(Matrix4().translate(midX, postH / 2f, goalHalfW)); netPb.box(1.8f, postH, 0.05f)
        }

        return mb.end()
    }

    private fun buildStadiumModel(): Model {
        val matStand = Material("stand", ColorAttribute.createDiffuse(Color(0.14f, 0.16f, 0.22f, 1f)))
        val matRoof = Material("roof", ColorAttribute.createDiffuse(Color(0.06f, 0.08f, 0.12f, 1f)))
        val matTunnel = Material("tunnel", ColorAttribute.createDiffuse(Color(0.03f, 0.03f, 0.05f, 1f)))
        val crowdCols = listOf(
            Color(0.92f, 0.22f, 0.22f, 1f), Color(0.96f, 0.90f, 0.80f, 1f),
            Color(0.22f, 0.48f, 0.95f, 1f), Color(0.96f, 0.85f, 0.20f, 1f),
            Color(0.22f, 0.78f, 0.34f, 1f), Color(0.90f, 0.45f, 0.15f, 1f),
            Color(0.85f, 0.30f, 0.75f, 1f), Color(0.95f, 0.95f, 1f, 1f)
        )
        val crowdMats = crowdCols.mapIndexed { i, c -> Material("crowd_$i", ColorAttribute.createDiffuse(c)) }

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

        // Ad boards along top touchline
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

        // Colorful dense crowd
        val crowdBuilders = crowdMats.map { mat ->
            mb.part("crowd_${mat.id}", GL20.GL_TRIANGLES, ATTRS, mat)
        }

        var rnd = 12345
        fun nextRand(): Int {
            rnd = (rnd * 1103515245 + 12345) and 0x7fffffff
            return rnd
        }

        for (t in tierZ.indices) {
            val baseZ = tierZ[t]
            val baseY = tierY[t] + 0.75f
            for (row in 0 until 2) {
                var x = -64f
                while (x <= 64f) {
                    val zJitter = ((nextRand() % 100) / 100f - 0.5f) * 1.2f
                    val zPos = baseZ - 1.2f + row * 2.4f + zJitter
                    val pb = crowdBuilders[nextRand() % crowdBuilders.size]
                    pb.setVertexTransform(Matrix4().translate(x, baseY, zPos))
                    pb.box(1.3f, 1.3f, 1.3f)
                    x += 2.1f
                }
            }
        }

        return mb.end()
    }

    private fun buildPlayerModel(): Model {
        // Distinct material IDs so ModelInstance can override per-player colors cleanly
        val matJersey = Material("jersey", ColorAttribute.createDiffuse(Color.WHITE))
        val matShorts = Material("shorts", ColorAttribute.createDiffuse(Color.WHITE))
        val matSkin = Material("skin", ColorAttribute.createDiffuse(Color(0.80f, 0.60f, 0.45f, 1f)))
        val matHair = Material("hair", ColorAttribute.createDiffuse(Color(0.08f, 0.05f, 0.03f, 1f)))
        val matSocks = Material("socks", ColorAttribute.createDiffuse(Color.WHITE))
        val matBoots = Material("boots", ColorAttribute.createDiffuse(Color(0.06f, 0.06f, 0.08f, 1f)))

        val mb = ModelBuilder()
        mb.begin()

        // Torso (jersey)
        val torsoPb = mb.part("torso", GL20.GL_TRIANGLES, ATTRS, matJersey)
        torsoPb.setVertexTransform(Matrix4().translate(0f, 1.30f, 0f))
        torsoPb.box(0.54f, 0.66f, 0.30f)

        // Shorts
        val shortsPb = mb.part("shorts", GL20.GL_TRIANGLES, ATTRS, matShorts)
        shortsPb.setVertexTransform(Matrix4().translate(0f, 0.86f, 0f))
        shortsPb.box(0.50f, 0.34f, 0.28f)

        // Head & Hair
        val headPb = mb.part("head", GL20.GL_TRIANGLES, ATTRS, matSkin)
        headPb.setVertexTransform(Matrix4().translate(0f, 1.92f, 0f))
        headPb.sphere(0.28f, 0.32f, 0.28f, 14, 14)

        val hairPb = mb.part("hair", GL20.GL_TRIANGLES, ATTRS, matHair)
        hairPb.setVertexTransform(Matrix4().translate(0f, 2.06f, -0.03f))
        hairPb.sphere(0.29f, 0.16f, 0.29f, 12, 10)

        // Legs (socks + skin) - extend downward from node origin (hip)
        val lLegPb = mb.part("leftLeg", GL20.GL_TRIANGLES, ATTRS, matSocks)
        lLegPb.setVertexTransform(Matrix4().translate(0f, -0.36f, 0f))
        lLegPb.box(0.16f, 0.72f, 0.18f)

        val rLegPb = mb.part("rightLeg", GL20.GL_TRIANGLES, ATTRS, matSocks)
        rLegPb.setVertexTransform(Matrix4().translate(0f, -0.36f, 0f))
        rLegPb.box(0.16f, 0.72f, 0.18f)

        // Boots (separate parts? keep attached via legs? Make legs boots same node impossible, so make legs slightly longer socks)
        // Arms (jersey sleeves) - extend downward from shoulder node origin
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

    // DLS-style closer angled camera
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

    // 2D physics world (1200 x 640 maps to 105m x 68m pitch -> 1m ≈ 11.43 units)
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
    private var shootCharging = false
    private var shootCharge = 0f

    private var btnAX = 1140f; private var btnAY = 130f; private val btnAR = 78f
    private var btnBX = 960f; private var btnBY = 150f; private val btnBR = 62f
    private var btnCX = 1090f; private var btnCY = 300f; private val btnCR = 62f

    private val pauseRect = Rectangle()
    private val boostRect = Rectangle()
    private var speedBoost = false
    private var paused = false
    private val pauseResumeRect = Rectangle()
    private val pauseExitRect = Rectangle()

    private var manualIndex = -1
    private var manualTimer = 0f

    private var playerScore = 0
    private var opponentScore = 0
    private var timeLeft = 90f
    private var totalSeconds = 90f
    private var resetTimer = 0f
    private var gameOver = false
    private var initialized = false

    private var camFollowX = 0f
    private var camFollowZ = 0f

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

    private val homeTeam: Team get() = game.playerTeam ?: Db.allTeams().first()
    private val awayTeam: Team get() = game.opponentTeam ?: Db.allTeams().last()
    private val homeColor: Color get() = homeTeam.primary
    private val awayColor: Color get() = awayTeam.primary
    private val homeShorts: Color get() = homeTeam.secondary
    private val awayShorts: Color get() = awayTeam.secondary
    private val homeSkin = Color(0.80f, 0.60f, 0.45f, 1f)
    private val awaySkin = Color(0.58f, 0.42f, 0.30f, 1f)

    private fun init3DInstances() {
        pitchInstance = ModelInstance(Match3D.pitchModel)
        stadiumInstance = ModelInstance(Match3D.stadiumModel)
        ballInstance = ModelInstance(Match3D.ballModel)
        ballShadowInstance = ModelInstance(Match3D.shadowModel)
        pointerInstance = ModelInstance(Match3D.pointerModel)

        val bMat = Material("ball_white", ColorAttribute.createDiffuse(game.settings.ballColor.cpy()))
        ballInstance.materials.add(bMat)
    }

    private fun recomputeField() {
        val w = viewport.worldWidth
        val h = viewport.worldHeight
        val margin = 40f
        fieldLeft = margin; fieldRight = w - margin
        fieldBottom = margin; fieldTop = h - margin
        fieldW = fieldRight - fieldLeft; fieldH = fieldTop - fieldBottom
        centerX = w / 2f; centerY = h / 2f
        goalTop = centerY + 100f; goalBottom = centerY - 100f

        cam3d.viewportWidth = w
        cam3d.viewportHeight = h
        cam3d.update()

        joyCenterX = 210f
        joyCenterY = 175f

        btnAX = w - 125f; btnAY = 130f
        btnBX = w - 295f; btnBY = 148f
        btnCX = w - 165f; btnCY = 295f

        pauseRect.set(20f, h - 64f, 48f, 44f)
        boostRect.set(w - 74f, h - 64f, 54f, 44f)
    }

    private fun worldTo3D(wx2d: Float, wy2d: Float, out: Vector3) {
        val nx = ((wx2d - fieldLeft) / fieldW).coerceIn(0f, 1f)
        val ny = ((wy2d - fieldBottom) / fieldH).coerceIn(0f, 1f)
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
        val awayFormation = Db.formations.first()

        val homeStarters = SquadExtras.starters(homeTeam, game.playerSquad)
        val awayStarters = SquadExtras.starters(awayTeam, null)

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
        if (e.team == 0) fieldLeft + e.baseX * fieldW else fieldRight - e.baseX * fieldW

    private fun baseWorldY(e: Entity): Float =
        if (e.team == 0) fieldBottom + e.baseY * fieldH else fieldBottom + (1f - e.baseY) * fieldH

    // Realistic speeds in 2D units/sec (1m ≈ 11.43 units -> ~6-8 m/s)
    private fun maxSpeedFor(e: Entity): Float {
        val roleBase = when (e.role) {
            "GK" -> 56f
            "CB", "RB", "LB", "LWB", "RWB" -> 72f
            "CDM", "CM", "CAM", "LM", "RM" -> 79f
            else -> 86f
        }
        val ratingScale = 0.92f + ((e.rating.coerceIn(55, 95) - 55) / 40f) * 0.14f
        return roleBase * ratingScale
    }

    private fun accelFor(e: Entity): Float = if (e.isGK) 170f else 220f

    private fun resetPositions() {
        entities.forEach { e ->
            e.x = baseWorldX(e)
            e.y = baseWorldY(e)
            e.faceX = if (e.team == 0) 1f else -1f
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
        possessor = null
        joyActive = false; joyVectorX = 0f; joyVectorY = 0f; joyPointer = -1
        manualIndex = -1; manualTimer = 0f
    }

    override fun show() {
        totalSeconds = game.settings.matchSeconds.toFloat()
        timeLeft = totalSeconds
        playerScore = 0; opponentScore = 0
        gameOver = false; paused = false; resetTimer = 0f
        shootCharging = false; shootCharge = 0f
        btnAPointer = -1; btnBPointer = -1; btnCPointer = -1
        manualIndex = -1; manualTimer = 0f
        joyActive = false; joyVectorX = 0f; joyVectorY = 0f; joyPointer = -1
        goals.clear()
        homeShots = 0; awayShots = 0
        homePossessionTime = 0f; awayPossessionTime = 0f
        lastKickerName = ""; lastKickerTeam = 0
        initialized = false
        speedBoost = false
        camFollowX = 0f; camFollowZ = 0f
        possessor = null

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
                if (gameOver) { endMatch(); return true }

                if (pauseRect.contains(wx, wy)) { paused = true; return true }
                if (boostRect.contains(wx, wy)) { speedBoost = !speedBoost; return true }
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
        val dir = if (from.team == 0) 1f else -1f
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
        val dir = if (from.team == 0) 1f else -1f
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
        val dir = if (from.team == 0) 1f else -1f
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
        val dir = if (gk.team == 0) 1f else -1f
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
        val goalX = fieldRight
        val aimY = if (joyActive) (centerY + joyVectorY * 85f) else centerY
        val targetY = aimY.coerceIn(goalBottom + 18f, goalTop - 18f)
        val dx = goalX - c.x
        val dy = targetY - c.y
        val d = max(1f, sqrt(dx * dx + dy * dy))
        val eff = if (charge < 0.15f) 0.45f else charge
        val power = 290f * (0.72f + eff * 0.48f)
        kickBall(c, dx / d * power, dy / d * power, 30f + eff * 55f, true)
        manualTimer = 0f
    }

    private fun doLowPass() {
        val c = controlledEntity() ?: return
        if (possessor !== c) return
        val (ax, ay) = aimVector(c)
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
                    val dir = if (e.team == 0) 1f else -1f
                    val dy = (centerY - e.y).coerceIn(-60f, 60f) * 1.4f
                    kickBall(e, dir * 230f, dy, 170f, false)
                }
                e.kickCooldown = 1.1f
            }
            return
        }

        if (e.kickCooldown > 0f) return

        val oppGoalX = if (e.team == 0) fieldRight else fieldLeft
        val distGoalX = abs(oppGoalX - e.x)
        val distGoal = dist(e.x, e.y, oppGoalX, centerY)

        if (distGoalX < 300f && distGoal < 350f) {
            val aimY = centerY + ((((e.number * 53) % 101) - 50) / 50f) * 65f
            val targetY = aimY.coerceIn(goalBottom + 18f, goalTop - 18f)
            val dx = oppGoalX - e.x
            val dy = targetY - e.y
            val d = max(1f, sqrt(dx * dx + dy * dy))
            val power = 265f + e.rating * 0.7f
            kickBall(e, dx / d * power, dy / d * power, 35f, true)
            e.kickCooldown = 1.4f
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
                e.kickCooldown = 0.9f
            }
        }
    }

    private fun aiCarrierMove(e: Entity, delta: Float) {
        val oppGoalX = if (e.team == 0) fieldRight else fieldLeft
        val dir = if (e.team == 0) 1f else -1f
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
        val ownGoalX = if (e.team == 0) fieldLeft else fieldRight
        val inward = if (e.team == 0) 1f else -1f
        var targetX = ownGoalX + inward * 28f
        var targetY = ballY.coerceIn(goalBottom + 6f, goalTop - 6f)

        val distToGoal = abs(ballX - ownGoalX)
        if (distToGoal < 170f && ballZ < 40f) {
            val rush = 28f + (170f - distToGoal) * 0.32f
            targetX = ownGoalX + inward * rush.coerceAtMost(95f)
            targetY = ballY.coerceIn(goalBottom - 12f, goalTop + 12f)
        }

        val towardGoal = if (e.team == 0) ballVX < -50f else ballVX > 50f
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
        val dir = if (e.team == 0) 1f else -1f
        val ownGoalX = if (e.team == 0) fieldLeft else fieldRight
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
            targetX = if (dir > 0) targetX.coerceIn(fieldLeft + fieldW * 0.22f, fieldRight - 85f)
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

    private fun update(delta: Float) {
        if (paused) return
        if (shootCharging) shootCharge = (shootCharge + delta * 1.25f).coerceAtMost(1f)
        if (manualTimer > 0f) manualTimer -= delta

        if (gameOver) return
        if (resetTimer > 0f) {
            resetTimer -= delta
            if (resetTimer <= 0f) resetPositions()
            return
        }
        timeLeft -= delta
        if (timeLeft <= 0f) { timeLeft = 0f; gameOver = true; return }

        for (e in entities) {
            if (e.noControlTimer > 0f) e.noControlTimer = max(0f, e.noControlTimer - delta)
            if (e.kickCooldown > 0f) e.kickCooldown = max(0f, e.kickCooldown - delta)
        }

        val controlled = controlledEntity()
        possessor = computePossessor(controlled)

        val poss = possessor
        if (poss != null) {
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

        val boostMul = if (speedBoost) 1.18f else 1f
        val possTeam = activePoss?.team ?: -1

        for (e in entities) {
            val teamNearest = if (e.team == 0) homeNear else awayNear
            when {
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
                    steerVelocity(e, dvx, dvy, accelFor(e) * (if (speedBoost) 1.12f else 1f), delta)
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

            if (possAfter.team == 0) ballX = max(ballX, fieldLeft + ballR)
            if (possAfter.team == 1) ballX = min(ballX, fieldRight - ballR)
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

        if (ballX + ballR >= fieldRight && inGoalMouth) {
            playerScore++
            goals.add(GoalEvent(lastKickerName.ifEmpty { "Player" }, 0, minute))
            ballX = fieldRight - ballR
            ballVX = 0f; ballVY = 0f; ballZ = 0f; ballVZ = 0f
            resetTimer = 1f
            possessor = null
            return
        }
        if (ballX - ballR <= fieldLeft && inGoalMouth) {
            opponentScore++
            goals.add(GoalEvent(lastKickerName.ifEmpty { "Opponent" }, 1, minute))
            ballX = fieldLeft + ballR
            ballVX = 0f; ballVY = 0f; ballZ = 0f; ballVZ = 0f
            resetTimer = 1f
            possessor = null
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
        if (!inMouth) {
            if (ballX - ballR < fieldLeft) { ballX = fieldLeft + ballR; ballVX = -ballVX * 0.7f }
            if (ballX + ballR > fieldRight) { ballX = fieldRight - ballR; ballVX = -ballVX * 0.7f }
        } else {
            if (ballX - ballR < fieldLeft - 30f) { ballX = fieldLeft - 30f; ballVX = -ballVX * 0.5f }
            if (ballX + ballR > fieldRight + 30f) { ballX = fieldRight + 30f; ballVX = -ballVX * 0.5f }
        }

        val ballSpeed = sqrt(ballVX * ballVX + ballVY * ballVY)
        if (ballSpeed > 140f && ballZ < 42f) {
            for (e in entities) {
                if (!e.isGK) continue
                val towardOwnGoal = if (e.team == 0) ballVX < -90f else ballVX > 90f
                if (!towardOwnGoal) continue
                val d = dist(e.x, e.y, ballX, ballY)
                if (d < 62f) {
                    val speedOut = abs(ballVX) * 0.35f + 80f
                    if (e.team == 0) {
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

    // ================= HUD =================

    private fun drawHudShapes(shapes: ShapeRenderer, proj: Matrix4, w: Float, h: Float) {
        shapes.projectionMatrix = proj
        shapes.begin(ShapeRenderer.ShapeType.Filled)

        val barH = 42f
        val barY = h - barH - 14f
        val barW = 400f
        val barX = w / 2f - barW / 2f

        // Pause
        roundedRect(shapes, pauseRect.x, pauseRect.y, pauseRect.width, pauseRect.height, 8f, Color(0.08f, 0.14f, 0.24f, 0.90f))
        shapes.setColor(1f, 1f, 1f, 0.95f)
        shapes.rect(pauseRect.x + 14f, pauseRect.y + 11f, 6f, 22f)
        shapes.rect(pauseRect.x + 26f, pauseRect.y + 11f, 6f, 22f)

        // Boost
        val boostCol = if (speedBoost) Color(0.2f, 0.75f, 0.35f, 0.95f) else Color(0.08f, 0.14f, 0.24f, 0.90f)
        roundedRect(shapes, boostRect.x, boostRect.y, boostRect.width, boostRect.height, 8f, boostCol)

        // Top scoreboard bar
        roundedRect(shapes, barX, barY, barW, barH, 8f, Color(0.07f, 0.11f, 0.19f, 0.94f))
        roundedRect(shapes, barX + 6f, barY + 5f, 34f, 32f, 6f, homeColor.cpy())
        roundedRect(shapes, barX + barW - 40f, barY + 5f, 34f, 32f, 6f, awayColor.cpy())
        roundedRect(shapes, barX + 140f, barY + 5f, 120f, 32f, 6f, Color(0.96f, 0.98f, 1f, 1f))
        roundedRect(shapes, barX + barW + 8f, barY, 92f, barH, 8f, Color(0.07f, 0.11f, 0.19f, 0.94f))

        // Joystick (translucent DLS style)
        shapes.setColor(1f, 1f, 1f, 0.16f)
        shapes.circle(joyCenterX, joyCenterY, joyOuterR, 48)
        shapes.setColor(1f, 1f, 1f, 0.06f)
        shapes.circle(joyCenterX, joyCenterY, joyOuterR - 6f, 48)
        shapes.setColor(1f, 1f, 1f, 0.75f)
        shapes.circle(joyCenterX, joyCenterY, joyOuterR, 48)
        shapes.setColor(0.18f, 0.24f, 0.34f, 0.45f)
        shapes.circle(joyCenterX, joyCenterY, joyOuterR - 4f, 48)

        // Direction triangles on joystick
        shapes.setColor(1f, 1f, 1f, 0.85f)
        shapes.triangle(joyCenterX - 8f, joyCenterY + joyOuterR * 0.62f, joyCenterX + 8f, joyCenterY + joyOuterR * 0.62f, joyCenterX, joyCenterY + joyOuterR * 0.78f)
        shapes.triangle(joyCenterX - 8f, joyCenterY - joyOuterR * 0.62f, joyCenterX + 8f, joyCenterY - joyOuterR * 0.62f, joyCenterX, joyCenterY - joyOuterR * 0.78f)
        shapes.triangle(joyCenterX - joyOuterR * 0.62f, joyCenterY + 8f, joyCenterX - joyOuterR * 0.62f, joyCenterY - 8f, joyCenterX - joyOuterR * 0.78f, joyCenterY)
        shapes.triangle(joyCenterX + joyOuterR * 0.62f, joyCenterY + 8f, joyCenterX + joyOuterR * 0.62f, joyCenterY - 8f, joyCenterX + joyOuterR * 0.78f, joyCenterY)

        val kx = joyCenterX + joyVectorX * (joyOuterR - joyKnobR * 0.55f)
        val ky = joyCenterY + joyVectorY * (joyOuterR - joyKnobR * 0.55f)
        shapes.setColor(0.85f, 0.90f, 0.95f, 0.75f)
        shapes.circle(kx, ky, joyKnobR, 36)
        shapes.setColor(0.65f, 0.72f, 0.80f, 0.85f)
        shapes.circle(kx, ky, joyKnobR - 6f, 36)

        // Action buttons (DLS translucent glass circles)
        shapes.setColor(0.92f, 0.95f, 1f, 0.25f); shapes.circle(btnAX, btnAY, btnAR, 40)
        shapes.setColor(0.55f, 0.62f, 0.72f, 0.42f); shapes.circle(btnAX, btnAY, btnAR - 4f, 40)
        shapes.setColor(1f, 1f, 1f, 0.35f); shapes.circle(btnAX, btnAY, btnAR - 8f, 40)

        shapes.setColor(0.92f, 0.95f, 1f, 0.25f); shapes.circle(btnBX, btnBY, btnBR, 36)
        shapes.setColor(0.55f, 0.62f, 0.72f, 0.42f); shapes.circle(btnBX, btnBY, btnBR - 4f, 36)

        shapes.setColor(0.92f, 0.95f, 1f, 0.25f); shapes.circle(btnCX, btnCY, btnCR, 36)
        shapes.setColor(0.55f, 0.62f, 0.72f, 0.42f); shapes.circle(btnCX, btnCY, btnCR - 4f, 36)

        if (shootCharging) {
            val barW2 = 130f
            val barH2 = 12f
            val bx = btnAX - barW2 / 2f
            val by = btnAY + btnAR + 10f
            roundedRect(shapes, bx, by, barW2, barH2, 6f, Color(0.1f, 0.12f, 0.16f, 0.9f))
            val r = 0.25f + 0.75f * shootCharge
            val g = 0.9f - 0.7f * shootCharge
            roundedRect(shapes, bx, by, barW2 * shootCharge, barH2, 6f, Color(r, g, 0.2f, 1f))
        }

        // Mini radar (dark translucent green like DLS)
        val radarW = 170f
        val radarH = 86f
        val radarX = w / 2f - radarW / 2f
        val radarY = 54f
        roundedRect(shapes, radarX, radarY, radarW, radarH, 5f, Color(0.08f, 0.16f, 0.10f, 0.78f))
        shapes.setColor(1f, 1f, 1f, 0.45f)
        shapes.rect(radarX + 6f, radarY + 6f, radarW - 12f, radarH - 12f)
        shapes.rect(radarX + radarW / 2f - 0.7f, radarY + 6f, 1.4f, radarH - 12f)

        for (e in entities) {
            val nx = ((e.x - fieldLeft) / fieldW).coerceIn(0f, 1f)
            val ny = ((e.y - fieldBottom) / fieldH).coerceIn(0f, 1f)
            val dx = radarX + 10f + nx * (radarW - 20f)
            val dy = radarY + 10f + ny * (radarH - 20f)
            shapes.setColor(if (e.team == 0) Color(0.30f, 0.85f, 1f, 1f) else Color(0.95f, 0.95f, 0.98f, 0.95f))
            shapes.circle(dx, dy, 2.3f, 8)
        }
        val bnx = ((ballX - fieldLeft) / fieldW).coerceIn(0f, 1f)
        val bny = ((ballY - fieldBottom) / fieldH).coerceIn(0f, 1f)
        shapes.setColor(1f, 0.95f, 0.2f, 1f)
        shapes.circle(radarX + 10f + bnx * (radarW - 20f), radarY + 10f + bny * (radarH - 20f), 3.0f, 10)

        // Attacking / Defending banner
        val attacking = controlledEntity()?.let { it.x > centerX - 70f } ?: true
        val bannerW = 160f
        val bannerH = 24f
        val bannerX = w / 2f - bannerW / 2f
        val bannerY = radarY - 28f
        roundedRect(shapes, bannerX, bannerY, bannerW, bannerH, 5f,
            if (attacking) Color(0.10f, 0.16f, 0.28f, 0.92f) else Color(0.26f, 0.10f, 0.12f, 0.92f))
        shapes.setColor(0.95f, 0.18f, 0.20f, 1f)
        shapes.triangle(bannerX + 10f, bannerY + 6f, bannerX + 20f, bannerY + 12f, bannerX + 20f, bannerY + 2f)
        shapes.triangle(bannerX + 18f, bannerY + 18f, bannerX + 28f, bannerY + 12f, bannerX + 28f, bannerY + 2f)
        shapes.triangle(bannerX + bannerW - 10f, bannerY + 6f, bannerX + bannerW - 20f, bannerY + 12f, bannerX + bannerW - 20f, bannerY + 2f)
        shapes.triangle(bannerX + bannerW - 18f, bannerY + 18f, bannerX + bannerW - 28f, bannerY + 12f, bannerX + bannerW - 28f, bannerY + 2f)

        shapes.end()
    }

    private fun drawHudText(w: Float, h: Float) {
        val barH = 42f
        val barY = h - barH - 14f
        val barW = 400f
        val barX = w / 2f - barW / 2f

        drawCentered("R+", boostRect.x + boostRect.width / 2f, boostRect.y + boostRect.height / 2f, 0.90f, Color.WHITE)

        drawCentered(homeTeam.short, barX + 23f, barY + barH / 2f, 0.68f, Color.WHITE)
        drawCentered(awayTeam.short, barX + barW - 23f, barY + barH / 2f, 0.68f, Color.WHITE)
        drawCentered("$playerScore - $opponentScore", barX + 200f, barY + barH / 2f, 1.35f, Color(0.06f, 0.09f, 0.14f, 1f))

        val mins = (timeLeft / 60).toInt()
        val secs = (timeLeft % 60).toInt()
        val timeText = String.format(Locale.US, "%02d:%02d", mins, secs)
        drawCentered(timeText, barX + barW + 54f, barY + barH / 2f, 1.05f, Color.WHITE)

        drawCentered("HARD KICK", btnAX, btnAY + 22f, 0.56f, Color(0.92f, 0.96f, 1f, 0.95f))
        drawCentered("A", btnAX, btnAY - 10f, 1.65f, Color(0.92f, 0.96f, 1f, 0.95f))

        drawCentered("LOW KICK", btnBX, btnBY + 18f, 0.52f, Color(0.92f, 0.96f, 1f, 0.95f))
        drawCentered("B", btnBX, btnBY - 9f, 1.40f, Color(0.92f, 0.96f, 1f, 0.95f))

        drawCentered("LOFTED KICK", btnCX, btnCY + 18f, 0.48f, Color(0.92f, 0.96f, 1f, 0.95f))
        drawCentered("C", btnCX, btnCY - 9f, 1.40f, Color(0.92f, 0.96f, 1f, 0.95f))

        val attacking = controlledEntity()?.let { it.x > centerX - 70f } ?: true
        val bannerY = 54f - 28f
        drawCentered(if (attacking) "ATTACKING" else "DEFENDING", w / 2f, bannerY + 12f, 0.78f, Color.WHITE)
    }

    private fun drawPlayerLabels(w: Float, h: Float) {
        val ctrl = controlledEntity()
        for (e in entities) {
            worldTo3D(e.x, e.y, p3)
            p3.y = 2.75f
            proj2d.set(p3)
            cam3d.project(proj2d)
            val sx = proj2d.x
            val sy = proj2d.y

            // Shirt number above player
            drawCentered("${e.number}", sx, sy + 4f, 0.55f, Color(1f, 1f, 1f, 0.92f))

            if (e === ctrl && !gameOver) {
                // Green DLS triangle pointer
                drawCentered("▼", sx, sy + 26f, 0.95f, Color(0.15f, 0.95f, 0.38f, 1f))
                val surname = e.name.trim().split(" ").lastOrNull()?.uppercase() ?: e.name
                // Name plate
                game.font.data.setScale(0.60f)
                layout.setText(game.font, surname)
                val pw = layout.width + 14f
                val ph = 16f
                // Draw dark pill behind name using shapes? We're in batch pass; draw text directly with shadow
                game.font.color = Color(0f, 0f, 0f, 0.85f)
                game.font.draw(game.batch, layout, sx - layout.width / 2f + 1f, sy + 42f)
                game.font.color = Color(1f, 0.96f, 0.75f, 1f)
                game.font.draw(game.batch, layout, sx - layout.width / 2f, sy + 41f)
            }
        }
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

        // DLS closer camera follow
        worldTo3D(ballX, ballY, p3)
        val targetX = (p3.x * 0.78f).coerceIn(-34f, 34f)
        val targetZ = (p3.z * 0.22f).coerceIn(-6f, 6f)
        val smooth = min(1f, delta * 4.5f)
        camFollowX += (targetX - camFollowX) * smooth
        camFollowZ += (targetZ - camFollowZ) * smooth

        cam3d.position.set(camFollowX, 11.8f, 21.5f + camFollowZ)
        cam3d.lookAt(camFollowX * 0.92f, 1.4f, 1.5f + camFollowZ * 0.45f)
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

        for (e in entities) {
            val mi = e.modelInstance ?: continue
            worldTo3D(e.x, e.y, p3)
            val angleDeg = MathUtils.atan2(e.faceX, -e.faceY) * MathUtils.radiansToDegrees
            mi.transform.setToTranslation(p3.x, 0.02f, p3.z)
            mi.transform.rotate(Vector3.Y, angleDeg)
            val swing = sin(e.animPhase) * 38f * e.moveBlend
            mi.getNode("leftLeg")?.rotation?.setFromAxis(Vector3.X, swing)
            mi.getNode("rightLeg")?.rotation?.setFromAxis(Vector3.X, -swing)
            mi.getNode("leftArm")?.rotation?.setFromAxis(Vector3.X, -swing * 0.85f)
            mi.getNode("rightArm")?.rotation?.setFromAxis(Vector3.X, swing * 0.85f)
            mi.calculateTransforms()
            mb.render(mi, env)
        }

        // Ball
        worldTo3D(ballX, ballY, p3)
        val ballHeight3D = 0.62f + ballZ * 0.045f
        ballInstance.transform.setToTranslation(p3.x, ballHeight3D, p3.z).scale(1.15f, 1.15f, 1.15f)
        ballInstance.calculateTransforms()
        mb.render(ballInstance, env)

        // 3D green marker above controlled player
        val ctrl = controlledEntity()
        if (ctrl != null && !gameOver) {
            worldTo3D(ctrl.x, ctrl.y, p3)
            pointerInstance.transform.setToTranslation(p3.x, 2.95f, p3.z).scale(0.8f, 1f, 0.8f)
            pointerInstance.calculateTransforms()
            mb.render(pointerInstance, env)
        }

        mb.end()
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST)

        game.camera.update()
        val proj = game.camera.combined

        drawHudShapes(game.shapes, proj, w, h)

        game.batch.projectionMatrix = proj
        game.batch.begin()
        drawPlayerLabels(w, h)
        drawHudText(w, h)

        if (resetTimer > 0f) {
            drawCentered("GOAL!", w / 2f, h / 2f + 40f, 3.2f, Color(1f, 0.9f, 0.2f, 1f))
        }

        if (paused) {
            pauseResumeRect.set(w / 2f - 160f, h / 2f + 10f, 320f, 56f)
            pauseExitRect.set(w / 2f - 160f, h / 2f - 70f, 320f, 56f)
        }

        game.batch.end()

        if (paused) {
            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0f, 0f, 0f, 0.72f)
            game.shapes.rect(0f, 0f, w, h)
            roundedRect(game.shapes, pauseResumeRect.x, pauseResumeRect.y, pauseResumeRect.width, pauseResumeRect.height, 12f, Color(0.2f, 0.7f, 0.3f, 1f))
            roundedRect(game.shapes, pauseExitRect.x, pauseExitRect.y, pauseExitRect.width, pauseExitRect.height, 12f, Color(0.55f, 0.2f, 0.2f, 1f))
            game.shapes.end()

            game.batch.begin()
            drawCentered("PAUSED", w / 2f, h / 2f + 130f, 2.6f, Color.WHITE)
            drawCentered("RESUME", pauseResumeRect.x + pauseResumeRect.width / 2f, pauseResumeRect.y + pauseResumeRect.height / 2f, 1.3f, Color.WHITE)
            drawCentered("EXIT TO MENU", pauseExitRect.x + pauseExitRect.width / 2f, pauseExitRect.y + pauseExitRect.height / 2f, 1.2f, Color.WHITE)
            game.batch.end()
        }

        if (gameOver) {
            game.shapes.projectionMatrix = proj
            game.shapes.begin(ShapeRenderer.ShapeType.Filled)
            game.shapes.setColor(0f, 0f, 0f, 0.78f)
            game.shapes.rect(0f, 0f, w, h)
            game.shapes.end()

            game.batch.begin()
            game.font.color = Color.WHITE
            game.font.data.setScale(3.2f)
            val result = when {
                playerScore > opponentScore -> "YOU WIN!"
                playerScore < opponentScore -> "YOU LOSE"
                else -> "DRAW"
            }
            layout.setText(game.font, result)
            game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h / 2f + 110f)
            game.font.data.setScale(2.2f)
            layout.setText(game.font, "$playerScore - $opponentScore")
            game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h / 2f + 30f)
            game.font.data.setScale(1.6f)
            layout.setText(game.font, "TAP TO CONTINUE")
            game.font.draw(game.batch, layout, w / 2f - layout.width / 2f, h / 2f - 90f)
            game.batch.end()
        }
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
