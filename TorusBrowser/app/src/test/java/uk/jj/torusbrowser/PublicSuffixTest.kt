// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import uk.jj.torusbrowser.engine.PublicSuffix
import java.io.File

class PublicSuffixTest {
    companion object {
        @BeforeClass @JvmStatic fun load() {
            val f = listOf("src/main/assets/shields/lists/psl.json", "app/src/main/assets/shields/lists/psl.json").map { File(it) }.first { it.exists() }
            PublicSuffix.load(f.readText())
        }
    }

    @Test fun ordinarySites() {
        assertEquals("bbc.co.uk", PublicSuffix.domain("www.news.bbc.co.uk"))
        assertEquals("example.com", PublicSuffix.domain("a.b.example.com"))
    }

    @Test fun hostingTenantsStaySeparate() {
        assertEquals("one.pages.dev", PublicSuffix.domain("one.pages.dev"))
        assertEquals("two.pages.dev", PublicSuffix.domain("two.pages.dev"))
        assertEquals("me.blogspot.com", PublicSuffix.domain("me.blogspot.com"))
        assertEquals("shop.com.sg", PublicSuffix.domain("www.shop.com.sg"))
    }

    @Test fun suffixes() {
        assertTrue(PublicSuffix.isSuffix("pages.dev"))
        assertTrue(PublicSuffix.isSuffix("com.sg"))
        assertFalse(PublicSuffix.isSuffix("bbc.co.uk"))
    }

    @Test fun addresses() {
        assertEquals("192.168.1.1", PublicSuffix.domain("192.168.1.1"))
        assertEquals("localhost", PublicSuffix.domain("localhost"))
    }
}
