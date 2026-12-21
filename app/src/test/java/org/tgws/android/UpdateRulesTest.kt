package org.tgws.android

import org.junit.Assert.*
import org.junit.Test
import java.net.URL

class UpdateRulesTest {
    @Test fun numericVersions() {
        assertTrue(UpdateRules.compare("0.10.0", "0.3.0") > 0)
        assertTrue(UpdateRules.compare("0.2.0", "0.3.0") < 0)
        assertEquals(0, UpdateRules.compare("1.2.3", "1.2.3"))
        assertNull(UpdateRules.parts("0.3.0-beta.1"))
        assertNull(UpdateRules.parts("999999999999.0.0"))
    }

    @Test fun onlyNamedApksAndDigests() {
        assertTrue(UpdateRules.validName("TG-WS-Ram-v0.3.0-build42.apk"))
        assertTrue(UpdateRules.validName("TG-WS-Ram-v0.3.0-build42-attempt2.apk"))
        assertFalse(UpdateRules.validName("app-debug.apk"))
        assertFalse(UpdateRules.validName("../TG-WS-Ram-v0.3.0-build42.apk"))
        assertFalse(UpdateRules.validName("TG-WS-Ram-v0.3.0-build42.apk.part.apk"))
        assertTrue(UpdateRules.validDigest("sha256:" + "a".repeat(64)))
        assertFalse(UpdateRules.validDigest("sha256:" + "a".repeat(63)))
        assertFalse(UpdateRules.validDigest("sha256:" + "z".repeat(64)))
    }

    @Test fun httpsAndExactHostsOnly() {
        assertTrue(UpdateRules.trustedUrl(URL("https://api.github.com/repos/anridro/tg-ws-android/releases/latest"), true))
        assertTrue(UpdateRules.trustedUrl(URL("https://github.com/anridro/tg-ws-android/releases"), false))
        assertTrue(UpdateRules.trustedUrl(URL("https://release-assets.githubusercontent.com/file"), false))
        assertFalse(UpdateRules.trustedUrl(URL("http://github.com/file"), false))
        assertFalse(UpdateRules.trustedUrl(URL("https://github.com.evil.example/file"), false))
        assertFalse(UpdateRules.trustedUrl(URL("https://github.com:444/file"), false))
        assertFalse(UpdateRules.trustedUrl(URL("https://user@github.com/file"), false))
        assertFalse(UpdateRules.trustedUrl(URL("https://github.com/file"), true))
    }

    @Test fun checkWarningsAreNotFalseGreen() {
        val ok = DeviceChecks.Snapshot(true, false, true,
            listOf(DeviceChecks.Telegram("Telegram", "org.telegram.messenger", true)), "Wi-Fi")
        assertEquals(0, ok.warnings)
        assertEquals(1, ok.copy(channelBlocked = true).warnings)
        assertEquals(1, ok.copy(notifications = null).warnings)
        assertEquals(1, ok.copy(batteryExempt = null).warnings)
        assertEquals(1, ok.copy(telegram = emptyList()).warnings)
        assertEquals(1, ok.copy(telegram = listOf(DeviceChecks.Telegram("Telegram", "org.telegram.messenger", false))).warnings)
        assertEquals(3, ok.copy(notifications = false, batteryExempt = false, telegram = emptyList()).warnings)
    }
}
