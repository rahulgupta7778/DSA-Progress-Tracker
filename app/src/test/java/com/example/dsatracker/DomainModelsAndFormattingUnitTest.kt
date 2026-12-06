package com.example.dsatracker

import com.example.dsatracker.domain.model.DashboardSummary
import com.example.dsatracker.domain.model.DateFormatting
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.ThemePreference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainModelsAndFormattingUnitTest {

    @Test
    fun `utcMillisToIsoDate formats UTC epoch cleanly`() {
        // 2002-05-14 00:00:00 UTC
        val iso = DateFormatting.utcMillisToIsoDate(1_021_334_400_000L)
        assertEquals("2002-05-14", iso)
    }

    @Test
    fun `formatIsoDateForDisplay returns readable date`() {
        val formatted = DateFormatting.formatIsoDateForDisplay("2002-05-14")
        assertTrue(formatted.contains("2002"))
        assertTrue(formatted.contains("14"))
    }

    @Test
    fun `dashboard summary handles empty roadmap without division by zero`() {
        val summary = DashboardSummary(
            totalProblems = 0,
            solvedProblems = 0,
            remainingProblems = 0,
            isRoadmapInitialized = false,
        )
        assertFalse(summary.isRoadmapInitialized)
        assertEquals(0f, summary.completionFraction, 0.0001f)
    }

    @Test
    fun `theme preference maps storage keys safely with fallback`() {
        assertEquals(ThemePreference.LIGHT, ThemePreference.fromStorageKey("light"))
        assertEquals(ThemePreference.DARK, ThemePreference.fromStorageKey("dark"))
        assertEquals(ThemePreference.SYSTEM, ThemePreference.fromStorageKey("system"))
        assertEquals(ThemePreference.SYSTEM, ThemePreference.fromStorageKey(null))
        assertEquals(ThemePreference.SYSTEM, ThemePreference.fromStorageKey("unknown"))
    }

    @Test
    fun `problem status exposes exact five workbook values and safe fallback`() {
        assertEquals(
            listOf(
                "Not Attempted",
                "Tried (couldn't think of logic)",
                "Logic Done (couldn't code)",
                "Code Done (but has error)",
                "Done",
            ),
            ProblemStatus.entries.map { it.displayLabel },
        )
        ProblemStatus.entries.forEach { status ->
            assertEquals(status, ProblemStatus.fromStorageValue(status.storageValue))
        }
        // Legacy Phase 1 compatibility & safe unknown fallback
        assertEquals(ProblemStatus.DONE, ProblemStatus.fromStorageValue("SOLVED"))
        assertEquals(ProblemStatus.TRIED, ProblemStatus.fromStorageValue("IN_PROGRESS"))
        assertEquals(ProblemStatus.NOT_ATTEMPTED, ProblemStatus.fromStorageValue("NOT_STARTED"))
        assertEquals(ProblemStatus.NOT_ATTEMPTED, ProblemStatus.fromStorageValue("INVALID"))
        assertEquals(ProblemStatus.NOT_ATTEMPTED, ProblemStatus.fromStorageValue(null))
    }

    @Test
    fun `revisit status exposes exact four workbook values and safe fallback`() {
        assertEquals(
            listOf(
                "Not Attempted",
                "Revisit",
                "Can Revisit",
                "No Revisit Required",
            ),
            RevisitStatus.entries.map { it.displayLabel },
        )
        RevisitStatus.entries.forEach { revisit ->
            assertEquals(revisit, RevisitStatus.fromStorageValue(revisit.storageValue))
        }
        assertEquals(RevisitStatus.NOT_ATTEMPTED, RevisitStatus.fromStorageValue("UNKNOWN"))
        assertEquals(RevisitStatus.NOT_ATTEMPTED, RevisitStatus.fromStorageValue(null))
    }
}
