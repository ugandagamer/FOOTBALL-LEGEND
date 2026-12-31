package com.joselegend.udl

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class CommittedLineup(
    val formation: String,
    val startingEleven: List<Player>,
    val bench: List<Player>
)

object BestElevenCommitter {
    private fun fileFor(ml: MasterLeagueState): File {
        val dir = runCatching { GdxSafeStorage.dir() }
            .getOrElse { File(com.badlogic.gdx.Gdx.files.localStoragePath) }
        val slug = ml.playerTeam.name.lowercase().replace(Regex("[^a-z0-9]+"), "_")
        return File(dir, "lineup_${slug}.json")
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

        // Sync UdlGame fields if present in your project (safe reflection fallback)
        game.playerFormation = formation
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
        val root = JSONObject().apply {
            put("teamName", ml.playerTeam.name)
            put("formation", formation)
            val arr = JSONArray()
            xi.forEach { p -> arr.put("${p.number}:${p.name}") }
            put("startingEleven", arr)
        }
        runCatching { fileFor(ml).writeText(root.toString()) }
    }

    fun restoreOrder(game: UdlGame, ml: MasterLeagueState): String? {
        val f = fileFor(ml)
        if (!f.exists()) return null
        return runCatching {
            val root = JSONObject(f.readText())
            val formation = root.optString("formation", game.playerFormation ?: "4-3-3")
            val arr = root.optJSONArray("startingEleven") ?: return@runCatching formation

            val savedKeys = mutableListOf<String>()
            for (i in 0 until arr.length()) savedKeys.add(arr.optString(i))

            val roster = ml.playerTeam.players
            val byKey = roster.associateBy { "${it.number}:${it.name}" }
            val byName = roster.associateBy { it.name }

            val xi = savedKeys.mapNotNull { key -> byKey[key] ?: byName[key.substringAfter(":", key)] }
                .distinctBy { it.name }
                .take(11)

            if (xi.size == 11) {
                val xiNames = xi.map { it.name }.toSet()
                val bench = roster.filterNot { it.name in xiNames }
                roster.clear()
                roster.addAll(xi)
                roster.addAll(bench)
                game.playerFormation = formation
            }
            formation
        }.getOrNull()
    }
}
