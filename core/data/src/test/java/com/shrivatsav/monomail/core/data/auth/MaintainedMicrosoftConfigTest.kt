package com.shrivatsav.monomail.core.data.auth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MaintainedMicrosoftConfigTest {
    private val id = "11111111-2222-4333-8444-555555555555"
    private val redirect = "msauth://de.qwqc.monomail/Eo4E95sGFuu%2FG0AhnJL%2FA4B%2FDEs%3D"

    @Test
    fun acceptsMatchingRegistration() {
        assertTrue(isMaintainedMicrosoftConfig(id, redirect, "de.qwqc.monomail"))
    }

    @Test
    fun rejectsMissingOrWrongRegistration() {
        assertFalse(isMaintainedMicrosoftConfig("", redirect, "de.qwqc.monomail"))
        assertFalse(isMaintainedMicrosoftConfig("00000000-0000-0000-0000-000000000000", redirect, "de.qwqc.monomail"))
        assertFalse(isMaintainedMicrosoftConfig(id, "msauth://com.shrivatsav.monomail/other", "de.qwqc.monomail"))
        assertFalse(isMaintainedMicrosoftConfig(id, redirect, "com.shrivatsav.monomail"))
    }
}
