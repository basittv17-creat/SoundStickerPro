package pro

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioTrackDetectionTest {
    @Test fun recognizesAudioTracksByContainerMimeType() {
        assertTrue(isAudioMimeType("audio/mp4a-latm"))
        assertTrue(isAudioMimeType("audio/opus"))
        assertFalse(isAudioMimeType("video/avc"))
        assertFalse(isAudioMimeType(null))
    }
}
