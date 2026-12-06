package com.example.dsatracker.domain.model

import java.util.Locale

/**
 * Pure domain search filter for authentic Room master problems and the active user's progress.
 *
 * Supports searching by:
 * - Problem number: "#42", "42", serial number, or sub-serial number
 * - Problem name
 * - Topic, subtopic, phase
 * - Platform (e.g. LeetCode, GeeksforGeeks, CSES, HackerRank, Naukri)
 * - Difficulty (e.g. "difficulty 3", "diff 3")
 * - Active user's personal status, revisit state, and saved notes
 * - Multi-word combined queries (all tokens must match, e.g. "arrays leetcode" or "dp done")
 */
object RoadmapSearchMatcher {

    private val hashNumberRegex = Regex("^#\\s*(\\d+)$")
    private val pureNumberRegex = Regex("^(\\d+)$")
    private val difficultyQueryRegex = Regex("^(?:difficulty|diff|lvl|level)\\s*[:=]?\\s*(\\d+)$", RegexOption.IGNORE_CASE)

    fun filter(
        problems: List<MasterProblem>,
        rawQuery: String,
        progressByProblemId: Map<Long, UserProgress> = emptyMap(),
    ): List<MasterProblem> {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return emptyList()

        // 1. Explicit "#<number>" query -> exact serial number match first, then sub-serial match
        hashNumberRegex.matchEntire(trimmed)?.let { match ->
            val targetNumber = match.groupValues[1].toIntOrNull() ?: return emptyList()
            val exactSerial = problems.filter { it.serialNo == targetNumber }
            if (exactSerial.isNotEmpty()) return exactSerial
            return problems.filter { it.subSerialNo.equals(match.groupValues[1], ignoreCase = true) }
        }

        // 2. Explicit difficulty query such as "difficulty 3" or "diff 2"
        difficultyQueryRegex.matchEntire(trimmed)?.let { match ->
            val targetDifficulty = match.groupValues[1]
            return problems.filter { it.difficulty.equals(targetDifficulty, ignoreCase = true) }
        }

        // 3. Pure numeric query such as "42" -> prioritize exact serialNo match,
        //    then partial serial/sub-serial/name matches (preserving roadmap order within each tier)
        pureNumberRegex.matchEntire(trimmed)?.let { match ->
            val digits = match.groupValues[1]
            val targetNumber = digits.toIntOrNull()
            val exactMatches = mutableListOf<MasterProblem>()
            val secondaryMatches = mutableListOf<MasterProblem>()

            for (problem in problems) {
                val serialStr = problem.serialNo.toString()
                when {
                    targetNumber != null && problem.serialNo == targetNumber -> exactMatches += problem
                    serialStr.contains(digits) ||
                        problem.subSerialNo.contains(digits, ignoreCase = true) ||
                        problem.problemName.contains(digits, ignoreCase = true) -> secondaryMatches += problem
                }
            }
            return exactMatches + secondaryMatches
        }

        // 4. General single- or multi-token text search across all authentic fields
        //    and the active user's tracking state. For multi-word queries, prioritize
        //    exact phrase matches in core fields before broader cross-field token matches.
        val tokens = tokenize(trimmed)
        if (tokens.isEmpty()) return emptyList()

        val phraseNeedle = trimmed.lowercase(Locale.US)
        val exactPhraseMatches = mutableListOf<MasterProblem>()
        val tokenMatches = mutableListOf<MasterProblem>()

        for (problem in problems) {
            val progress = progressByProblemId[problem.problemId]
            val statusLabel = (progress?.status ?: ProblemStatus.NOT_ATTEMPTED).displayLabel
            val revisitLabel = (progress?.revisit ?: RevisitStatus.NOT_ATTEMPTED).displayLabel
            val notes = progress?.notes.orEmpty()

            val matchesAllTokens = tokens.all { token ->
                matchesToken(
                    problem = problem,
                    statusLabel = statusLabel,
                    revisitLabel = revisitLabel,
                    notes = notes,
                    token = token,
                )
            }
            if (!matchesAllTokens) continue

            if (tokens.size > 1 && matchesExactPhrase(problem, statusLabel, revisitLabel, notes, phraseNeedle)) {
                exactPhraseMatches += problem
            } else {
                tokenMatches += problem
            }
        }
        return exactPhraseMatches + tokenMatches
    }

    private fun matchesExactPhrase(
        problem: MasterProblem,
        statusLabel: String,
        revisitLabel: String,
        notes: String,
        phraseNeedle: String,
    ): Boolean {
        return problem.problemName.lowercase(Locale.US).contains(phraseNeedle) ||
            problem.topic.lowercase(Locale.US).contains(phraseNeedle) ||
            problem.subtopic.lowercase(Locale.US).contains(phraseNeedle) ||
            problem.phase.lowercase(Locale.US).contains(phraseNeedle) ||
            problem.platform.lowercase(Locale.US).contains(phraseNeedle) ||
            statusLabel.lowercase(Locale.US).contains(phraseNeedle) ||
            revisitLabel.lowercase(Locale.US).contains(phraseNeedle) ||
            notes.lowercase(Locale.US).contains(phraseNeedle)
    }

    private fun tokenize(query: String): List<String> {
        val rawTokens = query.split(Regex("\\s+")).filter { it.isNotBlank() }
        val normalized = mutableListOf<String>()
        var i = 0
        while (i < rawTokens.size) {
            val current = rawTokens[i]
            val lower = current.lowercase(Locale.US)
            // Combine "difficulty 3" / "diff 3" into one difficulty token even inside multi-word queries
            if ((lower == "difficulty" || lower == "diff") &&
                i + 1 < rawTokens.size &&
                rawTokens[i + 1].all { it.isDigit() }
            ) {
                normalized += "difficulty:${rawTokens[i + 1]}"
                i += 2
            } else {
                normalized += current
                i += 1
            }
        }
        return normalized
    }

    private fun matchesToken(
        problem: MasterProblem,
        statusLabel: String,
        revisitLabel: String,
        notes: String,
        token: String,
    ): Boolean {
        if (token.startsWith("difficulty:")) {
            val expectedDiff = token.removePrefix("difficulty:")
            return problem.difficulty.equals(expectedDiff, ignoreCase = true)
        }

        hashNumberRegex.matchEntire(token)?.let { match ->
            val num = match.groupValues[1].toIntOrNull()
            return (num != null && problem.serialNo == num) ||
                problem.subSerialNo.equals(match.groupValues[1], ignoreCase = true)
        }

        val needle = token.lowercase(Locale.US)
        return problem.serialNo.toString().contains(needle) ||
            problem.subSerialNo.lowercase(Locale.US).contains(needle) ||
            problem.problemName.lowercase(Locale.US).contains(needle) ||
            problem.topic.lowercase(Locale.US).contains(needle) ||
            problem.subtopic.lowercase(Locale.US).contains(needle) ||
            problem.phase.lowercase(Locale.US).contains(needle) ||
            problem.platform.lowercase(Locale.US).contains(needle) ||
            statusLabel.lowercase(Locale.US).contains(needle) ||
            revisitLabel.lowercase(Locale.US).contains(needle) ||
            notes.lowercase(Locale.US).contains(needle)
    }
}
