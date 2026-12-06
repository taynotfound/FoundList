package de.taymaerz.foundlist

import de.taymaerz.foundlist.util.Updates
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Version comparison for the in-app update check. */
class UpdatesTest {
    @Test
    fun aHigherPatchIsNewer() {
        assertTrue(Updates.isNewer("3.1.36", "3.1.35"))
        assertFalse(Updates.isNewer("3.1.35", "3.1.35"))
        assertFalse(Updates.isNewer("3.1.34", "3.1.35"))
    }

    @Test
    fun missingPartsCountAsZero() {
        assertTrue(Updates.isNewer("3.2", "3.1.9"))
        assertFalse(Updates.isNewer("3.1", "3.1.0"))
    }

    @Test
    fun junkDoesNotLookLikeAnUpdate() {
        assertFalse(Updates.isNewer("", "3.1.35"))
        assertFalse(Updates.isNewer("latest", "3.1.35"))
    }
}
