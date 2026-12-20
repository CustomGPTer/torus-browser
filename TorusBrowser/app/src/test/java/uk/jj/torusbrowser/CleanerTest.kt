// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.torusbrowser

import org.junit.Assert.assertEquals
import org.junit.Test
import uk.jj.torusbrowser.engine.Cleaner

class CleanerTest {
    @Test fun stripsUtm() = assertEquals("https://www.bbc.co.uk/news/uk-1", Cleaner.clean("https://www.bbc.co.uk/news/uk-1?utm_source=twitter&utm_medium=social"))
    @Test fun keepsRealParams() = assertEquals("https://example.com/a?id=5", Cleaner.clean("https://example.com/a?id=5&fbclid=IwAR0&gclid=abc"))
    @Test fun unbouncesGoogle() = assertEquals("https://www.theguardian.com/uk", Cleaner.clean("https://www.google.com/url?q=https://www.theguardian.com/uk%3Futm_source%3Dx&sa=D"))
    @Test fun unbouncesFacebook() = assertEquals("https://news.sky.com/story", Cleaner.clean("https://l.facebook.com/l.php?u=https%3A%2F%2Fnews.sky.com%2Fstory%3Ffbclid%3D1&h=AT0"))
    @Test fun amazonPath() = assertEquals("https://www.amazon.co.uk/dp/B0ABC?keywords=kettle", Cleaner.clean("https://www.amazon.co.uk/dp/B0ABC/ref=sr_1_1?crid=2&keywords=kettle&qid=1&sr=8-1"))
    @Test fun youtubeShare() = assertEquals("https://youtu.be/abc", Cleaner.clean("https://youtu.be/abc?si=XYZ"))
    @Test fun untouched() = assertEquals("https://www.youtube.com/watch?v=abc&t=10", Cleaner.clean("https://www.youtube.com/watch?v=abc&t=10"))
    @Test fun keepsFragment() = assertEquals("https://example.com/p#top", Cleaner.clean("https://example.com/p?utm_campaign=x#top"))
}
