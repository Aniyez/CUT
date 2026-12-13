package compressedge.joshattic.us

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CutSetupScrimTest {
    @Test fun shieldRemainsPresentDuringTheWholeTransition(){
        assertTrue(cutSetupShieldVisible(CutScreen.SETUP,false,false))
        assertTrue(cutSetupShieldVisible(CutScreen.DECK,true,false))
        assertTrue(cutSetupShieldVisible(CutScreen.FILM,false,true))
        assertFalse(cutSetupShieldVisible(CutScreen.FILM,false,false))
        assertFalse(cutSetupShieldVisible(CutScreen.REVIEW,false,false))
    }

    @Test fun onlySingleTapDismissesAndOnlyWhileSetupIsOpen(){
        val tap=CutSetupScrimTap(10f)
        tap.move(3f,false)
        assertTrue(tap.release(true))
        assertFalse(tap.release(false))

        val dragged=CutSetupScrimTap(10f)
        dragged.move(12f,false)
        dragged.move(0f,false)
        assertFalse(dragged.release(true))

        val pinched=CutSetupScrimTap(10f)
        pinched.move(0f,true)
        pinched.move(0f,false)
        assertFalse(pinched.release(true))
    }
}
