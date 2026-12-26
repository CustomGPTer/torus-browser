// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.jj.torusbrowser.engine.FileName
import uk.jj.torusbrowser.engine.SharedLink

class SharedLinkTest {
    private fun same(want: String?, text: String) = assertEquals(want, SharedLink.find(text))

    @Test fun stopsAndBracketsAfterALinkAreLeftOut() {
        same("https://example.com/page", "Have a look at https://example.com/page.")
        same("https://example.com/page", "(see https://example.com/page)")
        same("https://example.com/page", "\"https://example.com/page\", he said")
        same("https://example.com/a?b=c&d=e", "Is it https://example.com/a?b=c&d=e?!")
        same("https://example.com/page", "見て https://example.com/page。")
        same("https://example.com", "<https://example.com>")
    }
    @Test fun linksThatReallyEndThatWayAreKept() {
        same("https://en.wikipedia.org/wiki/Mercury_(planet)", "Read https://en.wikipedia.org/wiki/Mercury_(planet) tonight")
        same("https://en.wikipedia.org/wiki/Mercury_(planet)", "(Read https://en.wikipedia.org/wiki/Mercury_(planet))")
        same("https://en.wikipedia.org/wiki/Washington,_D.C.", "https://en.wikipedia.org/wiki/Washington,_D.C.")
        same("https://en.wikipedia.org/wiki/Washington,_D.C.", "Washington\nhttps://en.wikipedia.org/wiki/Washington,_D.C.\nWikipedia")
        same("https://example.com/", "Go to https://example.com/ now")
        same(null, "no link here")
    }
    @Test fun longNamesKeepTheirEnding() {
        val n = FileName.fit("日本語".repeat(40) + ".pdf", 120)
        assertTrue(n.endsWith(".pdf")); assertTrue(n.toByteArray().size <= 200)
        assertEquals("report.pdf", FileName.fit("report.pdf", 120))
        assertTrue(FileName.fit("a".repeat(300) + ".tar.gz", 120).let { it.length == 120 && it.endsWith(".tar.gz") })
        assertTrue(FileName.fit("😀".repeat(100) + ".jpg", 120).none { it == '\uFFFD' })
        assertEquals(0, FileName.fit("😀".repeat(100) + ".jpg", 120).removeSuffix(".jpg").length % 2)
    }
}
