package com.github.damontecres.wholphin.services

import com.github.damontecres.wholphin.util.Version
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TestReleaseChanges {
    private fun release(body: String?) = Release(Version.fromString("v1.0.0"), null, null, body, listOf())

    @Test
    fun `only changes newer than the build are listed`() {
        val body =
            "### Changes\r\n\r\n" +
                "- Newer change <!-- change:200 -->\r\n" +
                "- Installed change <!-- change:100 -->\r\n"
        assertEquals(listOf("Newer change"), release(body).changesSince(100))
    }

    @Test
    fun `a body without change lines gives null`() {
        assertNull(release("## Notes\n- A plain list item").changesSince(0))
        assertNull(release(null).changesSince(0))
    }
}
