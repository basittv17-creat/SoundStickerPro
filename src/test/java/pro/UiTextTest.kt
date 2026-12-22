package pro

import org.junit.Assert.assertEquals
import org.junit.Test

class UiTextTest {
    @Test fun translatesCoreControlsToPakistaniUrduAndHindi() {
        assertEquals("رازداری کی پالیسی", UiText.translate("Privacy policy", "ur"))
        assertEquals("गोपनीयता नीति", UiText.translate("Privacy policy", "hi"))
        assertEquals("اگلا", UiText.translate("Next", "ur"))
        assertEquals("अगला", UiText.translate("Next", "hi"))
        assertEquals("مینو", UiText.translate("Menu", "ur"))
        assertEquals("मेन्यू", UiText.translate("Menu", "hi"))
        assertEquals("مکمل", UiText.translate("Finish", "ur"))
        assertEquals("समाप्त", UiText.translate("Finish", "hi"))
        assertEquals("میرے اسٹیکرز", UiText.translate("My stickers", "ur"))
        assertEquals("मेरे स्टिकर", UiText.translate("My stickers", "hi"))
        assertEquals("تبدیلیاں خودکار طور پر محفوظ ہو جاتی ہیں", UiText.translate("Changes are saved automatically", "ur"))
        assertEquals("सभी बदलाव अपने आप सेव होते हैं", UiText.translate("Changes are saved automatically", "hi"))
    }

    @Test fun translatesEditorMessagesAndDynamicLayerLabels() {
        assertEquals("پہلے تصویر یا ویڈیو منتخب کریں", UiText.translate("Choose media first", "ur"))
        assertEquals("पहले मीडिया चुनें", UiText.translate("Choose media first", "hi"))
        assertEquals("لیئرز · My project", UiText.translate("Layers · My project", "ur"))
        assertEquals("2. تصویر · Cat", UiText.translate("2. IMAGE · Cat", "ur"))
        assertEquals("2. वीडियो फ़्रेम · Cat", UiText.translate("2. VIDEO_FRAME · Cat", "hi"))
        assertEquals("Project · 3 لیئرز", UiText.translate("Project · 3 layers", "ur"))
    }

    @Test fun preservesUserSuppliedDynamicTextAndEnglish() {
        assertEquals("My custom pack", UiText.translate("My custom pack", "ur"))
        assertEquals("Privacy policy", UiText.translate("Privacy policy", "en"))
    }

    @Test fun translatesDynamicProjectLabelsWithoutChangingProjectNames() {
        assertEquals("نام تبدیل کریں · My project", UiText.translate("Rename · My project", "ur"))
        assertEquals("हटाएँ · My project", UiText.translate("Delete · My project", "hi"))
    }
}
