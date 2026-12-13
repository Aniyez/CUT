package compressedge.joshattic.us

import org.junit.Assert.assertEquals
import org.junit.Test

class CutAppendImportSummaryTest{
    @Test fun countsPriorAndSameBatchDuplicatesSeparatelyFromFailures(){
        val items=listOf("A" to "a","B" to "b","B" to "b-again","C" to "c","D" to "d")
        val plan=cutPlanImports(setOf("A"),items,2)
        assertEquals(listOf("B" to "b","C" to "c"),plan.attempts)
        // One attempted read failed, one exceeded capacity, and one incoming URI was unsupported.
        assertEquals(CutImportSummary(7,1,3,2),plan.summary(7,1,1))
    }
    @Test fun duplicateOnlyBatchStillHasAResultWhenNoSlotsAreAvailable(){
        val plan=cutPlanImports(setOf("A"),listOf("A" to 1,"A" to 2),0)
        assertEquals(emptyList<Pair<String,Int>>(),plan.attempts)
        assertEquals(CutImportSummary(8,0,0,2),plan.summary(8,0,0))
    }
}
