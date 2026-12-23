package io.homeassistant.companion.android.settings

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

/**
 * 「查看完整的更改日志」必须指向本 fork 的仓库。
 *
 * 这一版之前它拼的是原版 `home-assistant/android/releases/tag/<版本>`：不符合同为 fork 的事实，而且
 * 我们自己的 tag 带 `v` 前缀，即便换了仓库不改拼接也会 404。
 */
class ChangelogUrlTest {

    @Test
    fun `Given a minimal version name then the link points at the fork tag with a v prefix`() {
        assertEquals(
            "https://github.com/sctale/Home-Assistant-Companion-for-Android/releases/tag/v0.1.10",
            changelogUrl("0.1.10-minimal"),
        )
    }

    @Test
    fun `Given a full version name then the link still points at the fork tag`() {
        assertEquals(
            "https://github.com/sctale/Home-Assistant-Companion-for-Android/releases/tag/v0.1.10",
            changelogUrl("0.1.10-full"),
        )
    }

    @Test
    fun `Given a version name without a flavor suffix then the link is unchanged`() {
        assertEquals(
            "https://github.com/sctale/Home-Assistant-Companion-for-Android/releases/tag/v0.1.10",
            changelogUrl("0.1.10"),
        )
    }

    @Test
    fun `Given a local build then the link is the fork releases page`() {
        assertEquals(
            FORK_RELEASES_URL,
            changelogUrl("LOCAL-debug"),
        )
    }

    @Test
    fun `Given any version name then the link never points at the upstream repository`() {
        assertFalse(changelogUrl("0.1.10-minimal").contains("home-assistant/android"))
    }
}
