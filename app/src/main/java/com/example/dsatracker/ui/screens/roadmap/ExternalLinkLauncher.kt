package com.example.dsatracker.ui.screens.roadmap

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.dsatracker.domain.model.PlatformIdentifier

/**
 * Safely launches an external browser for authentic problem URLs without modifying
 * or shortening the stored URL, and without removing DSA Tracker from the back stack.
 */
object ExternalLinkLauncher {

    fun openProblemUrl(context: Context, rawUrl: String?): Boolean {
        if (rawUrl == null || !PlatformIdentifier.isValidHttpUrl(rawUrl)) {
            return false
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
