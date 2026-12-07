package com.example.dsatracker.data.remote

import com.example.BuildConfig
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

data class AppReleaseInfo(
    val versionTag: String,
    val normalizedVersion: String,
    val releaseName: String,
    val publishedAtIso: String?,
    val releaseNotes: String,
    val releasePageUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val apkSizeBytes: Long?,
) {
    val primaryOpenUrl: String
        get() = apkDownloadUrl ?: releasePageUrl
}

sealed interface AppUpdateCheckResult {
    data class UpdateAvailable(
        val installedVersion: String,
        val release: AppReleaseInfo,
    ) : AppUpdateCheckResult

    data class UpToDate(
        val installedVersion: String,
        val latestVersion: String,
    ) : AppUpdateCheckResult

    data class NoReleaseYet(
        val installedVersion: String,
    ) : AppUpdateCheckResult

    data class Error(
        val installedVersion: String,
        val message: String,
    ) : AppUpdateCheckResult
}

interface AppUpdateChecker {
    val installedVersion: String
    suspend fun checkForUpdates(): AppUpdateCheckResult
}

/**
 * Semantic version comparator and strict GitHub HTTPS host allowlist for APK update links.
 */
object ReleaseVersionComparator {
    private val ALLOWED_GITHUB_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com",
    )

    fun normalizeVersionTag(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "0.0.0"
        val withoutPrefix = trimmed.removePrefix("v").removePrefix("V")
        val core = withoutPrefix.substringBefore('-').substringBefore('+').trim()
        return core.ifEmpty { "0.0.0" }
    }

    fun compareVersions(leftRaw: String, rightRaw: String): Int {
        val leftParts = parseNumericParts(normalizeVersionTag(leftRaw))
        val rightParts = parseNumericParts(normalizeVersionTag(rightRaw))
        val maxLen = maxOf(leftParts.size, rightParts.size)
        for (i in 0 until maxLen) {
            val l = leftParts.getOrElse(i) { 0 }
            val r = rightParts.getOrElse(i) { 0 }
            if (l != r) return l.compareTo(r)
        }
        return 0
    }

    fun isNewerVersion(latestTag: String, installedVersion: String): Boolean {
        return compareVersions(latestTag, installedVersion) > 0
    }

    fun isTrustedGitHubHttpsUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return runCatching {
            val uri = URI(url.trim())
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase()
            scheme == "https" && host != null && host in ALLOWED_GITHUB_HOSTS
        }.getOrDefault(false)
    }

    private fun parseNumericParts(normalized: String): List<Int> {
        return normalized.split('.').map { segment ->
            segment.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
        }
    }
}

@Serializable
internal data class GitHubReleaseAssetDto(
    val name: String = "",
    @SerialName("browser_download_url")
    val browserDownloadUrl: String = "",
    val size: Long = 0L,
)

@Serializable
internal data class GitHubReleaseDto(
    @SerialName("tag_name")
    val tagName: String = "",
    val name: String? = null,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("published_at")
    val publishedAt: String? = null,
    @SerialName("html_url")
    val htmlUrl: String = "",
    val assets: List<GitHubReleaseAssetDto> = emptyList(),
)

class GitHubAppUpdateChecker(
    override val installedVersion: String = BuildConfig.VERSION_NAME,
    private val repoOwner: String = DEFAULT_REPO_OWNER,
    private val repoName: String = DEFAULT_REPO_NAME,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AppUpdateChecker {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    override suspend fun checkForUpdates(): AppUpdateCheckResult = withContext(ioDispatcher) {
        try {
            val latestUrl = "https://api.github.com/repos/$repoOwner/$repoName/releases/latest"
            val latestResp = httpGet(latestUrl)

            val releaseDto: GitHubReleaseDto? = when (latestResp.code) {
                200 -> parseSingleRelease(latestResp.body)
                404 -> {
                    val listUrl = "https://api.github.com/repos/$repoOwner/$repoName/releases?per_page=5"
                    val listResp = httpGet(listUrl)
                    when (listResp.code) {
                        200 -> parseFirstNonDraftRelease(listResp.body)
                        404 -> null
                        403, 429 -> return@withContext AppUpdateCheckResult.Error(
                            installedVersion = installedVersion,
                            message = "GitHub API rate limit reached. Please try again shortly.",
                        )
                        else -> return@withContext AppUpdateCheckResult.Error(
                            installedVersion = installedVersion,
                            message = "Unable to check releases right now (HTTP ${listResp.code}).",
                        )
                    }
                }
                403, 429 -> return@withContext AppUpdateCheckResult.Error(
                    installedVersion = installedVersion,
                    message = "GitHub API rate limit reached. Please try again shortly.",
                )
                else -> return@withContext AppUpdateCheckResult.Error(
                    installedVersion = installedVersion,
                    message = "Unable to check releases right now (HTTP ${latestResp.code}).",
                )
            }

            evaluateReleaseDto(releaseDto)
        } catch (_: Throwable) {
            AppUpdateCheckResult.Error(
                installedVersion = installedVersion,
                message = "Could not reach GitHub Releases. Check your internet connection and try again.",
            )
        }
    }

    internal fun parseSingleRelease(payload: String): GitHubReleaseDto? {
        return runCatching {
            json.decodeFromString<GitHubReleaseDto>(payload)
        }.getOrNull()?.takeIf { !it.draft && it.tagName.isNotBlank() }
    }

    internal fun parseFirstNonDraftRelease(payload: String): GitHubReleaseDto? {
        return runCatching {
            json.decodeFromString<List<GitHubReleaseDto>>(payload)
        }.getOrDefault(emptyList()).firstOrNull { !it.draft && it.tagName.isNotBlank() }
    }

    internal fun evaluateReleaseDto(dto: GitHubReleaseDto?): AppUpdateCheckResult {
        if (dto == null || dto.tagName.isBlank()) {
            return AppUpdateCheckResult.NoReleaseYet(installedVersion = installedVersion)
        }

        val releasePageUrl = dto.htmlUrl.trim()
        if (!ReleaseVersionComparator.isTrustedGitHubHttpsUrl(releasePageUrl)) {
            return AppUpdateCheckResult.Error(
                installedVersion = installedVersion,
                message = "Release link did not match a verified GitHub HTTPS address.",
            )
        }

        val apkAsset = dto.assets.firstOrNull { asset ->
            asset.name.lowercase().endsWith(".apk") &&
                ReleaseVersionComparator.isTrustedGitHubHttpsUrl(asset.browserDownloadUrl)
        }

        val normalizedLatest = ReleaseVersionComparator.normalizeVersionTag(dto.tagName)
        val releaseInfo = AppReleaseInfo(
            versionTag = dto.tagName.trim(),
            normalizedVersion = normalizedLatest,
            releaseName = dto.name?.trim()?.takeIf { it.isNotEmpty() } ?: dto.tagName.trim(),
            publishedAtIso = dto.publishedAt?.trim()?.takeIf { it.isNotEmpty() },
            releaseNotes = dto.body?.trim().orEmpty(),
            releasePageUrl = releasePageUrl,
            apkDownloadUrl = apkAsset?.browserDownloadUrl?.trim(),
            apkFileName = apkAsset?.name?.trim(),
            apkSizeBytes = apkAsset?.size?.takeIf { it > 0L },
        )

        return if (ReleaseVersionComparator.isNewerVersion(releaseInfo.versionTag, installedVersion)) {
            AppUpdateCheckResult.UpdateAvailable(
                installedVersion = installedVersion,
                release = releaseInfo,
            )
        } else {
            AppUpdateCheckResult.UpToDate(
                installedVersion = installedVersion,
                latestVersion = releaseInfo.versionTag,
            )
        }
    }

    private data class HttpResponse(val code: Int, val body: String)

    private fun httpGet(urlString: String): HttpResponse {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "DSA-Tracker-Android/$installedVersion")
        }
        return try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }
            HttpResponse(code = code, body = body)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val DEFAULT_REPO_OWNER = "rahulgupta7778"
        const val DEFAULT_REPO_NAME = "DSA-Progress-Tracker"
    }
}
