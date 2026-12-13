package com.zirakusa.familia

import com.zirakusa.familia.ui.FamiliaLoad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure rules of «Estados y errores»: which state a load is in, and when the phone counts as online. */
class StatesTest {
    @Test fun anEmptyListIsEmptyAndAFullOneIsReady() {
        assertEquals(FamiliaLoad.Empty, FamiliaLoad.of(emptyList<String>()))
        assertEquals(FamiliaLoad.Ready(listOf("a")), FamiliaLoad.of(listOf("a")))
    }

    @Test fun aFailedLoadKeepsItsReasonForThePerson() {
        assertEquals(FamiliaLoad.Failed("Sin permiso"), FamiliaLoad.of(Result.failure<List<Int>>(SecurityException("x"))) { "Sin permiso" })
        assertEquals(FamiliaLoad.Failed(null), FamiliaLoad.of(Result.failure<List<Int>>(IllegalStateException())))
        assertEquals(FamiliaLoad.Empty, FamiliaLoad.of(Result.success(emptyList<Int>())))
        assertEquals(FamiliaLoad.Ready(listOf(1)), FamiliaLoad.of(Result.success(listOf(1))))
    }

    @Test fun onlineNeedsInternetAndNoBlock() {
        assertTrue(Connectivity.online(hasInternet = true))
        assertFalse(Connectivity.online(hasInternet = false))
        assertFalse(Connectivity.online(hasInternet = true, blocked = true))
    }
}
