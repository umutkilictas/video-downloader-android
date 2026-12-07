package com.umutk.videoindirici

import com.umutk.videoindirici.util.MediaStoreSaver
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MediaFileUtilsTest {

    @Test
    fun fileUriExistenceDetectsPresentEmptyAndDeletedFiles() {
        val tempFile = File.createTempFile("vi_test_", ".mp4")
        try {
            assertFalse(MediaStoreSaver.isFileUriExisting(tempFile.toURI().toString()))

            tempFile.writeBytes(byteArrayOf(1, 2, 3, 4))
            assertTrue(MediaStoreSaver.isFileUriExisting(tempFile.toURI().toString()))

            assertTrue(tempFile.delete())
            assertFalse(MediaStoreSaver.isFileUriExisting(tempFile.toURI().toString()))
        } finally {
            tempFile.delete()
        }

        assertFalse(MediaStoreSaver.isFileUriExisting(""))
        assertFalse(MediaStoreSaver.isFileUriExisting("   "))
    }
}
