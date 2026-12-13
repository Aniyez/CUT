package compressedge.joshattic.us

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CutImportIdentityTest{
    @Test fun skipsExistingAndBatchDuplicatesButKeepsNewOrder(){
        val entries=listOf("A" to 1,"B" to 2,"B" to 3,"C" to 4)
        assertEquals(listOf("B" to 2,"C" to 4),cutUniqueImports(setOf("A"),entries,2))
        assertEquals(listOf("B" to 2),cutUniqueImports(setOf("A"),entries,1))
    }
    @Test fun recognizesLocalVideoAcrossSystemPickerAndFiles(){
        val key=cutLocalMediaKey("media",listOf("external_primary","video","media","42"))
        assertEquals("local-media:external:42",key)
        assertEquals(key,cutLocalMediaKey("com.android.providers.media.documents",listOf("document","video:42")))
        val picker=listOf("picker","0","com.android.providers.media.photopicker","media","42")
        assertEquals(key,cutLocalMediaKey("media",picker,matchPrimaryPicker=true))
        assertNull(cutLocalMediaKey("media",picker))
        assertNotEquals(key,cutLocalMediaKey("media",listOf("internal","video","media","42")))
    }
    @Test fun doesNotMatchCloudOrUnrelatedProvidersByIdOrName(){
        assertNull(cutLocalMediaKey("media",listOf("picker","0","other.cloud.provider","media","42"),true))
        assertNull(cutLocalMediaKey("other.provider",listOf("external","video","media","42")))
        assertEquals(2,cutUniqueImports(emptySet(),listOf("uri:folder1" to "A.mp4","uri:folder2" to "A.mp4"),2).size)
    }
}
