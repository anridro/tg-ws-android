package org.tgws.android

import java.net.URL

/** Pure release metadata rules, independently exercised by JVM tests. */
internal object UpdateRules {
    private val versionPattern = Regex("^(\\d+)\\.(\\d+)\\.(\\d+)$")
    private val apkPattern = Regex("TG-WS-Ram-v[0-9]+\\.[0-9]+\\.[0-9]+-build[0-9]+(?:-attempt[0-9]+)?\\.apk")
    private val hashPattern = Regex("sha256:[a-f0-9]{64}")

    fun parts(value: String): List<Int>? {
        val match = versionPattern.matchEntire(value) ?: return null
        return match.groupValues.drop(1).map { it.toIntOrNull() ?: return null }
    }

    fun compare(a: String, b: String): Int {
        val aa = parts(a) ?: return -1
        val bb = parts(b) ?: return -1
        for (i in 0..2) if (aa[i] != bb[i]) return aa[i].compareTo(bb[i])
        return 0
    }

    fun validName(name: String) = apkPattern.matches(name)

    fun validDigest(value: String) = hashPattern.matches(value)

    fun trustedUrl(url: URL, api: Boolean) =
        url.protocol == "https" && url.userInfo == null &&
            url.port in listOf(-1, 443) && url.host in
            (if (api) setOf("api.github.com")
             else setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com"))
}
