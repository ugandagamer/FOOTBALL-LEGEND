package com.joselegend.udl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.utils.JsonReader
import com.badlogic.gdx.utils.JsonValue
import com.badlogic.gdx.utils.JsonWriter
import java.io.File
import java.io.StringWriter

object BoardOpsPersistence {
    private fun fileFor(ml: MasterLeagueState): File {
        val basePath: String = runCatching { Gdx.files?.localStoragePath }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "."
        val dir = File(basePath)
        val slug = ml.playerTeam.name.lowercase().replace(Regex("[^a-z0-9]+"), "_")
        return File(dir, "board_ops_${slug}.json")
    }

    fun save(ml: MasterLeagueState) {
        val st = ManagerBoardOps.stateFor(ml)
        runCatching {
            val out = StringWriter()
            val w = JsonWriter(out)
            w.`object`()
                .set("managerWallet", st.managerWallet)
                .set("heatLevel", st.heatLevel)

            w.array("slips")
            st.slips.forEach { s ->
                w.`object`()
                    .set("id", s.id)
                    .set("matchKey", s.matchKey)
                    .set("pool", s.pool.name)
                    .set("pick", s.pick.name)
                    .set("stake", s.stake)
                    .set("odds", s.odds)
                    .set("settled", s.settled)
                    .set("won", s.won)
                    .set("payout", s.payout)
                    .pop()
            }
            w.pop()

            w.array("stakes")
            st.stakes.values.forEach { k ->
                w.`object`()
                    .set("clubName", k.clubName)
                    .set("ownershipPct", k.ownershipPct)
                    .set("investedTotal", k.investedTotal)
                    .set("dividendPool", k.dividendPool)
                    .pop()
            }
            w.pop()

            w.`object`("matchFixes")
            st.matchFixes.entries.forEach { (k, v) ->
                w.set(k, v.name)
            }
            w.pop()

            w.pop()
            fileFor(ml).writeText(out.toString())
        }
    }

    fun load(ml: MasterLeagueState) {
        val f = fileFor(ml)
        if (!f.exists()) return
        val st = ManagerBoardOps.stateFor(ml)
        runCatching {
            val root: JsonValue = JsonReader().parse(f.readText())
            st.managerWallet = root.getLong("managerWallet", st.managerWallet)
            st.heatLevel = root.getInt("heatLevel", st.heatLevel)

            st.slips.clear()
            var slipNode: JsonValue? = root.get("slips")?.child
            while (slipNode != null) {
                val poolName = slipNode.getString("pool", BetPool.MANAGER_WALLET.name)
                val pickName = slipNode.getString("pick", BetOutcome.DRAW.name)
                st.slips.add(
                    MatchBetSlip(
                        id = slipNode.getString("id", ""),
                        matchKey = slipNode.getString("matchKey", ""),
                        pool = runCatching { BetPool.valueOf(poolName) }.getOrDefault(BetPool.MANAGER_WALLET),
                        pick = runCatching { BetOutcome.valueOf(pickName) }.getOrDefault(BetOutcome.DRAW),
                        stake = slipNode.getLong("stake", 0L),
                        odds = slipNode.getDouble("odds", 1.0),
                        settled = slipNode.getBoolean("settled", false),
                        won = slipNode.getBoolean("won", false),
                        payout = slipNode.getLong("payout", 0L)
                    )
                )
                slipNode = slipNode.next
            }

            st.stakes.clear()
            var stakeNode: JsonValue? = root.get("stakes")?.child
            while (stakeNode != null) {
                val name = stakeNode.getString("clubName", "")
                if (name.isNotBlank()) {
                    st.stakes[name] = ClubStake(
                        clubName = name,
                        ownershipPct = stakeNode.getInt("ownershipPct", 0),
                        investedTotal = stakeNode.getLong("investedTotal", 0L),
                        dividendPool = stakeNode.getLong("dividendPool", 0L)
                    )
                }
                stakeNode = stakeNode.next
            }

            st.matchFixes.clear()
            var fixNode: JsonValue? = root.get("matchFixes")?.child
            while (fixNode != null) {
                val key = fixNode.name
                val rawDir = fixNode.asString() ?: FixDirective.NONE.name
                if (key != null) {
                    val dir = runCatching { FixDirective.valueOf(rawDir) }.getOrDefault(FixDirective.NONE)
                    if (dir != FixDirective.NONE) st.matchFixes[key] = dir
                }
                fixNode = fixNode.next
            }
        }
    }

    fun loadInto(ml: MasterLeagueState) {
        load(ml)
    }
}
