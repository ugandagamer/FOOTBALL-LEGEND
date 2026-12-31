package com.joselegend.udl

import kotlin.math.max
import kotlin.math.roundToLong

object MasterLeagueEconomy {

    // ---- 1. Starting Budgets by Club ----
    fun startingBudgetFor(teamName: String, overall: Int): Long {
        return when (teamName.lowercase().trim()) {
            "arsenal" -> 860_000_000L
            "chelsea" -> 700_000_000L
            "manchester city", "man city" -> 900_000_000L
            "real madrid" -> 920_000_000L
            "barcelona", "fc barcelona" -> 750_000_000L
            "liverpool" -> 720_000_000L
            "manchester united", "man utd" -> 680_000_000L
            else -> when {
                overall >= 84 -> 600_000_000L
                overall >= 80 -> 450_000_000L
                overall >= 75 -> 250_000_000L
                overall >= 70 -> 120_000_000L
                else -> 60_000_000L
            }
        }
    }

    // ---- 2. Player Valuation Tiers ----
    fun calculatePlayerValue(
        rating: Int,
        age: Int,
        formBonus: Float = 1.0f,        // 0.90 (poor) to 1.35 (world-class form)
        clubNeedMultiplier: Float = 1.0f, // 1.0 to 1.40 if key starter
        talentMultiplier: Float = 1.0f, // 1.0 to 1.30 for high-potential youth
        countryPrestige: Float = 1.0f   // 1.0 to 1.15 for top footballing nations
    ): Long {
        val baseTierFloor: Long = when {
            rating >= 80 -> {
                val extra = (rating - 80) * 35_000_000L
                450_000_000L + extra
            }
            rating >= 65 -> {
                val extra = (rating - 65) * 14_000_000L
                200_000_000L + extra
            }
            else -> {
                val extra = max(0, rating) * 2_500_000L
                10_000_000L + extra
            }
        }

        val ageMultiplier = when {
            age <= 21 -> 1.25f
            age <= 25 -> 1.15f
            age <= 28 -> 1.00f
            age <= 31 -> 0.85f
            else -> 0.65f
        }

        val raw = baseTierFloor.toDouble() *
            ageMultiplier *
            formBonus *
            clubNeedMultiplier *
            talentMultiplier *
            countryPrestige

        // Never drop below the tier floor
        return max(baseTierFloor, raw.roundToLong())
    }

    // ---- 3. End-of-Season Prize Money (1st = 80M ... 20th = 4M) ----
    fun seasonPrizeMoney(rank: Int, totalTeams: Int = 20): Long = when (rank) {
        1 -> 80_000_000L
        2 -> 64_000_000L
        3 -> 50_000_000L
        4 -> 45_000_000L
        5 -> 30_000_000L
        6 -> 28_000_000L
        else -> {
            // Smoothly step down by 2M per rank from 6th, floored at 4M
            val drop = (rank - 6) * 2_000_000L
            max(4_000_000L, 28_000_000L - drop)
        }
    }

    // ---- 4. Matchday Net Income (Win / Draw / Loss) ----
    fun matchdayIncome(goalsFor: Int, goalsAgainst: Int, isHome: Boolean): Long {
        val gateBonus = if (isHome) 3_500_000L else 500_000L
        return when {
            goalsFor > goalsAgainst -> gateBonus + 6_000_000L // Win
            goalsFor == goalsAgainst -> gateBonus + 2_000_000L // Draw
            else -> gateBonus - 4_500_000L // Loss (can be negative away from home)
        }
    }

    // ---- 5. Sponsor Evaluation (Max 5 active) ----
    fun evaluateSponsorOffer(
        clubOverall: Int,
        askedPrice: Long,
        frequency: SponsorFrequency
    ): Boolean {
        val fairValue = when (frequency) {
            SponsorFrequency.DAILY -> clubOverall * 15_000L
            SponsorFrequency.WEEKLY -> clubOverall * 120_000L
            SponsorFrequency.SEASONAL -> clubOverall * 1_800_000L
        }
        // Accept up to 125% of fair value
        return askedPrice <= (fairValue * 1.25).roundToLong()
    }
}
