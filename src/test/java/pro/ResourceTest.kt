package pro

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test

class ResourceTest {
    private fun strings(suffix: String): Map<String,String> {
        val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/values$suffix/strings.xml"))
        val strings = xml.getElementsByTagName("string")
        val map = (0 until strings.length).associate {
            val node = strings.item(it)
            node.attributes.getNamedItem("name").nodeValue to node.textContent
        }
        assertEquals(strings.length,map.size)
        return map
    }
    @Test fun controlsHaveCompleteTranslationsAndRtlSupport() {
        val english = strings("")
        for (locale in listOf("-hi","-ur")) {
            val translated = strings(locale)
            assertEquals(english.keys,translated.keys)
            for ((key,value) in translated) {
                assertTrue(key,value.isNotBlank())
                if (key != "app_name") assertNotEquals(key,english[key],value)
            }
        }
        val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        val manifest = parser.parse(File("src/main/AndroidManifest.xml"))
        val app = manifest.getElementsByTagName("application").item(0)
        assertEquals("true",app.attributes.getNamedItem("android:supportsRtl").nodeValue)
        for ((folder,tag) in listOf("mipmap-anydpi" to "vector","mipmap-anydpi-v26" to "adaptive-icon")) {
            assertEquals(tag,parser.parse(File("src/main/res/$folder/logo.xml")).documentElement.tagName)
        }
    }
}
