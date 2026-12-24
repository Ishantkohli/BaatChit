package com.example.data.remote

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

data class GitHubReleaseInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val publishedAt: String,
    val isNewer: Boolean
)

@Serializable
private data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    @SerialName("published_at") val publishedAt: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubAssetDto> = emptyList()
)

@Serializable
private data class GitHubAssetDto(
    val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = ""
)

/**
 * Checks GitHub Releases API for newer published versions of BaatChit.
 * Never downloads/executes dynamic code silently — opens the official GitHub release or APK URL
 * in the user's browser upon explicit tap (Play Policy safe).
 */
@Singleton
class GitHubUpdateChecker @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    suspend fun checkLatestRelease(
        repoSlug: String,
        currentVersion: String = BuildConfig.VERSION_NAME
    ): Result<GitHubReleaseInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val cleaned = normalizeRepoSlug(repoSlug)
            require(REPO_SLUG_REGEX.matches(cleaned)) {
                "Enter repository as owner/repo (for example: $DEFAULT_GITHUB_REPO_SLUG)."
            }
            val url = "https://api.github.com/repos/$cleaned/releases/latest"
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "BaatChit-Android/${BuildConfig.VERSION_NAME}")
                .get()
                .build()

            okHttpClient.newCall(request).execute().use { resp ->
                if (resp.code == 404) {
                    error("No published GitHub release found for $cleaned.")
                }
                if (!resp.isSuccessful) {
                    error("GitHub returned HTTP ${resp.code}.")
                }
                val raw = resp.body?.string() ?: error("Empty response from GitHub.")
                val dto = json.decodeFromString<GitHubReleaseDto>(raw)
                val apkUrl = dto.assets
                    .firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
                    ?.browserDownloadUrl
                    ?.takeIf { it.startsWith("https://github.com/") }
                val versionClean = dto.tagName.trim().removePrefix("v").removePrefix("V")
                GitHubReleaseInfo(
                    tagName = dto.tagName,
                    versionName = versionClean.ifBlank { dto.tagName },
                    title = dto.name.ifBlank { dto.tagName },
                    releaseNotes = dto.body.ifBlank { "No release notes provided." }.take(2000),
                    htmlUrl = dto.htmlUrl.ifBlank { "https://github.com/$cleaned/releases/latest" },
                    apkDownloadUrl = apkUrl,
                    publishedAt = dto.publishedAt.take(10),
                    isNewer = isVersionNewer(dto.tagName, currentVersion)
                )
            }
        }
    }

    companion object {
        const val DEFAULT_GITHUB_REPO_SLUG = "Ishantkohli/BaatChit"
        private val REPO_SLUG_REGEX = Regex("^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$")

        fun normalizeRepoSlug(raw: String): String = raw.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removeSuffix(".git")
            .trim('/')

        fun isValidRepoSlug(slug: String): Boolean =
            REPO_SLUG_REGEX.matches(normalizeRepoSlug(slug))

        /** Compares semantic version tags like "v1.2.0" vs "1.0". */
        fun isVersionNewer(remoteTag: String, currentVersion: String): Boolean {
            val remoteParts = parseNumericParts(remoteTag)
            val currentParts = parseNumericParts(currentVersion)
            if (remoteParts.isEmpty()) return false
            val maxLen = maxOf(remoteParts.size, currentParts.size)
            for (i in 0 until maxLen) {
                val r = remoteParts.getOrElse(i) { 0 }
                val c = currentParts.getOrElse(i) { 0 }
                if (r > c) return true
                if (r < c) return false
            }
            return false
        }

        private fun parseNumericParts(version: String): List<Int> {
            val cleaned = version.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')
                .substringBefore('+')
            return cleaned.split('.').mapNotNull { it.toIntOrNull() }
        }
    }
}
