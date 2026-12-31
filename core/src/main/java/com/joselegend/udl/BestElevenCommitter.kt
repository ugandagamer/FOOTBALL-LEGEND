package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.utils.JsonReader
import com.badlogic.gdx.utils.JsonValue
import com.badlogic.gdx.utils.JsonWriter
import java.io.File
import java.io.StringWriter

data class CommittedLineup(
    val formation: String,
    val startingEleven: List<Player>,
    val bench: List<Player>
)

object BestElevenCommitter {
    private fun fileFor(ml: MasterLeagueState): File {
        val basePath: String = runCatching { Gdx.files?.localStoragePath }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "."
        val dir = File(basePath)
        val slug = ml.playerTeam.name.lowercase().replace(Regex("[^a-z0-9]+"), "_")
        return File(dir, "lineup_${slug}.json")
    }

    private fun currentFormationLabel(game: UdlGame, fallback: String = "4-3-3"): String {
        val propVal: Any? = runCatching { game.playerFormation }.getOrNull()
        return when (propVal) {
            is String -> propVal
            null -> fallback
            else -> runCatching {
                propVal.javaClass.getField("name").get(propVal) as? String
            }.getOrNull() ?: propVal.toString()
        }
    }

    private fun applyFormationToGame(game: UdlGame, formationLabel: String) {
        val matched = runCatching {
            Db.formationByName(formationLabel)
                ?: Db.formations.firstOrNull { it.name.equals(formationLabel, ignoreCase = true) }
        }.getOrNull()

        if (matched != null) {
            runCatching { game.playerFormation = matched }
        } else {
            runCatching {
                val field = game.javaClass.getDeclaredField("playerFormation")
                field.isAccessible = true
                if (field.type == String::class.java) {
                    field.set(game, formationLabel)
                }
            }
        }
    }

    fun commit(
        game: UdlGame,
        ml: MasterLeagueState,
        formation: String,
        saveToDisk: Boolean = true
    ): CommittedLineup {
        val roster = ml.playerTeam.players
        val xi = ManagerBoardOps.autoPickBestEleven(roster, formation)
        val xiNames = xi.map { it.name }.toSet()
        val bench = roster.filterNot { it.name in xiNames }

        // Put Best 11 at indices 0..10 so any index-based lineup reader sees them first
        roster.clear()
        roster.addAll(xi)
        roster.addAll(bench)

        applyFormationToGame(game, formation)

        runCatching {
            val field = game.javaClass.getDeclaredField("playerSquad")
            field.isAccessible = true
            @Suppress("UNCHECKED_CAST")
            val target = field.get(game) as? MutableList<Player>
            if (target != null) {
                target.clear()
                target.addAll(xi)
            }
        }

        if (saveToDisk) {
            save(ml, formation, xi)
            MasterLeagueLoopHooks.onSaveAll(ml)
        }
        return CommittedLineup(formation = formation, startingEleven = xi, bench = bench)
    }

    fun save(ml: MasterLeagueState, formation: String, xi: List<Player>) {
        runCatching {
            val out = StringWriter()
            val writer = JsonWriter(out)
            writer.`object`()
                .set("teamName", ml.playerTeam.name)
                .set("formation", formation)
                .array("startingEleven")
            xi.forEach { p -> writer.value("${p.number}:${p.name}") }
            writer.pop().pop()
            fileFor(ml).writeText(out.toString())
        }
    }

    fun restoreOrder(game: UdlGame, ml: MasterLeagueState): String? {
        val f = fileFor(ml)
        if (!f.exists()) return null
        return runCatching {
            val root: JsonValue = JsonReader().parse(f.readText())
            val fallback = currentFormationLabel(game, "4-3-3")
            val formation = root.getString("formation", fallback)
            val arr = root.get("startingEleven") ?: return@runCatching formation

            val savedKeys = mutableListOf<String>()
            var child: JsonValue? = arr.child
            while (child != null) {
                val v = child.asString()
                if (v != null) savedKeys.add(v)
                child = child.next
            }

            val roster = ml.playerTeam.players
            val byKey = roster.associateBy { "${it.number}:${it.name}" }
            val byName = roster.associateBy { it.name }

            val xi = savedKeys
                .mapNotNull { key -> byKey[key] ?: byName[key.substringAfter(":", key)] }
                .distinctBy { it.name }
                .take(11)

            if (xi.size == 11) {
                val xiNames = xi.map { it.name }.toSet()
                val bench = roster.filterNot { it.name in xiNames }
                roster.clear()
                roster.addAll(xi)
                roster.addAll(bench)
                applyFormationToGame(game, formation)
            }
            formation
        }.getOrNull()
    }
}
