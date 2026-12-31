package com.joselegend.udl

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object BoardOpsPersistence {
    private fun fileFor(ml: MasterLeagueState): File {
        val dir = GdxSafeStorage.dir()
        return File(dir, "board_ops_${ml.playerTeam.name.lowercase().replace(Regex("[^a-z0-9]+"), "_")}.json")
    }

    fun save(ml: MasterLeagueState) {
        val st = ManagerBoardOps.stateFor(ml)
        val root = JSONObject().apply {
            put("managerWallet", st.managerWallet)
            put("heatLevel", st.heatLevel)

            val slipsArr = JSONArray()
            st.slips.forEach { s ->
                slipsArr.put(JSONObject().apply {
                    put("id", s.id)
                    put("matchKey", s.matchKey)
                    put("pool", s.pool.name)
                    put("pick", s.pick.name)
                    put("stake", s.stake)
                    put("odds", s.odds)
                    put("settled", s.settled)
                    put("won", s.won)
                    put("payout", s.payout)
                })
            }
            put("slips", slipsArr)

            val stakesArr = JSONArray()
            st.stakes.values.forEach { k ->
                stakesArr.put(JSONObject().apply {
                    put("clubName", k.clubName)
                    put("ownershipPct", k.ownershipPct)
                    put("investedTotal", k.investedTotal)
                    put("dividendPool", k.dividendPool)
                })
            }
            put("stakes", stakesArr)

            val fixesObj = JSONObject()
            st.matchFixes.forEach { (k, v) -> fixesObj.put(k, v.name) }
            put("matchFixes", fixesObj)
        }
        runCatching { fileFor(ml).writeText(root.toString()) }
    }

    fun load(ml: MasterLeagueState) {
        val f = fileFor(ml)
        if (!f.exists()) return
        val st = ManagerBoardOps.stateFor(ml)
        runCatching {
            val root = JSONObject(f.readText())
            st.managerWallet = root.optLong("managerWallet", st.managerWallet)
            st.heatLevel = root.optInt("heatLevel", st.heatLevel)

            st.slips.clear()
            val slipsArr = root.optJSONArray("slips") ?: JSONArray()
            for (i in 0 until slipsArr.length()) {
                val o = slipsArr.getJSONObject(i)
                st.slips.add(
                    MatchBetSlip(
                        id = o.optString("id"),
                        matchKey = o.optString("matchKey"),
                        pool = runCatching { BetPool.valueOf(o.optString("pool")) }.getOrDefault(BetPool.MANAGER_WALLET),
                        pick = runCatching { BetOutcome.valueOf(o.optString("pick")) }.getOrDefault(BetOutcome.DRAW),
                        stake = o.optLong("stake"),
                        odds = o.optDouble("odds", 1.0),
                        settled = o.optBoolean("settled"),
                        won = o.optBoolean("won"),
                        payout = o.optLong("payout")
                    )
                )
            }

            st.stakes.clear()
            val stakesArr = root.optJSONArray("stakes") ?: JSONArray()
            for (i in 0 until stakesArr.length()) {
                val o = stakesArr.getJSONObject(i)
                val name = o.optString("clubName")
                if (name.isNotBlank()) {
                    st.stakes[name] = ClubStake(
                        clubName = name,
                        ownershipPct = o.optInt("ownershipPct"),
                        investedTotal = o.optLong("investedTotal"),
                        dividendPool = o.optLong("dividendPool")
                    )
                }
            }

            st.matchFixes.clear()
            val fixesObj = root.optJSONObject("matchFixes")
            if (fixesObj != null) {
                fixesObj.keys().forEach { key ->
                    val dir = runCatching { FixDirective.valueOf(fixesObj.optString(key)) }.getOrDefault(FixDirective.NONE)
                    if (dir != FixDirective.NONE) st.matchFixes[key] = dir
                }
            }
        }
    }
}
