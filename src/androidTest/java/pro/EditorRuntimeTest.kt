package pro

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaExtractor
import android.media.MediaFormat
import android.widget.Button
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.soundsticker.studio.R.string as S
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class EditorRuntimeTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun transparentPixelsSelectTheLayerUnderneath() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val bottom = EditorLayer("bottom",LayerKind.IMAGE,"a",fit=Fit.FIT)
            val top = bottom.copy(id="top",rotation=90f)
            val base = Bitmap.createBitmap(2,2,Bitmap.Config.ARGB_8888)
            val overlay = Bitmap.createBitmap(2,2,Bitmap.Config.ARGB_8888)
            try {
                base.eraseColor(Color.RED)
                overlay.setPixel(0,0,Color.BLUE)
                val view = ProjectCanvasView(context,listOf(bottom,top),
                    mapOf("bottom" to base,"top" to overlay),null,{},{})
                view.layout(0,0,512,512)
                fun tap(x: Float): String? {
                    for (action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)) {
                        val e = android.view.MotionEvent.obtain(0L,0L,action,x,128f,0)
                        try { assertTrue(view.onTouchEvent(e)) } finally { e.recycle() }
                    }
                    return view.selectedId
                }
                assertEquals("bottom",tap(128f))
                assertEquals("top",tap(384f))
            } finally { base.recycle(); overlay.recycle() }
        }
    }

    @Test fun providerAdvertisesOfficialCursorAndAssetTypes() {
        val authority = context.packageName + ".packs"
        fun type(path: String) = context.contentResolver.getType(android.net.Uri.parse("content://$authority/$path"))
        assertEquals("vnd.android.cursor.dir/vnd.$authority.metadata",type("metadata"))
        assertEquals("vnd.android.cursor.item/vnd.$authority.metadata",type("metadata/a1"))
        assertEquals("vnd.android.cursor.dir/vnd.$authority.stickers",type("stickers/a1"))
        for ((name,mime) in mapOf("1.webp" to "image/webp","tray.png" to "image/png",
            "1.opus" to "audio/ogg","1.m4a" to "audio/mp4")) {
            assertEquals(mime,type("stickers_asset/a1/$name"))
        }
    }

    @Test fun nativeHomeHasMediaAndProjectActions() {
        fun titles(v: View): List<String> = when (v) {
            is Button -> listOf(v.text.toString())
            is ViewGroup -> (0 until v.childCount).flatMap { titles(v.getChildAt(it)) }
            else -> emptyList()
        }
        ActivityScenario.launch(Studio::class.java).use { scenario ->
            scenario.onActivity { studio ->
                val buttons = titles(studio.window.decorView)
                for (id in listOf(S.photo,S.video,S.projects,S.legacy)) assertTrue(studio.getString(id) in buttons)
            }
        }
    }

    @Test fun editingAnimatedWebpMovesEveryFrameAndKeepsAlpha() {
        val input = File.createTempFile("animation",".webp",context.cacheDir)
        try {
            input.writeBytes(animateFrameSequence(listOf(150,250)) { i ->
                Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888).apply {
                    android.graphics.Canvas(this).drawCircle(256f,256f,45f,android.graphics.Paint().apply {
                        color = if (i == 0) Color.RED else Color.BLUE
                    })
                }
            })
            val layer = EditorLayer("base",LayerKind.STICKER,input.path,x=.75f,fit=Fit.FIT,length=400)
            val bytes = exportImage(listOf(layer))
            assertFalse(input.readBytes().contentEquals(bytes))
            val info = Webp.validate(bytes,true)
            assertEquals(listOf(150,250),info.frames.map { it.ms })
            Animation(info).use { decoder ->
                for (time in listOf(0,150)) {
                    decoder.frame(time).consumed { b ->
                        assertEquals(0,Color.alpha(b.getPixel(256,256)))
                        val c = b.getPixel(384,256)
                        assertTrue(if (time == 0) Color.red(c)>200 else Color.blue(c)>200)
                    }
                }
            }
        } finally { input.delete() }
    }

    @Test fun animatedBatchRetainsTimingAndMixedBatchRollsBack() {
        val root = java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(),"import-test").toFile()
        try {
            fun frame(color: Int) = Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
            val animated = animateFrameSequence(listOf(120,180)) { frame(if (it == 0) Color.BLUE else Color.RED) }
            val still = frame(Color.BLUE).consumed { it.staticSticker() }
            val packs = importBatch(root,root,"Animated","Sticker",3) { _,file -> file.writeBytes(animated) }
            assertEquals(1,packs.size)
            val pack = packs.single()
            assertTrue(pack.name.startsWith("v"))
            validatePack(pack)
            for (item in pack.items()) assertEquals(listOf(120,180),Webp.parse(item.readBytes()).frames.map { it.ms })
            try {
                importBatch(root,root,"Mixed","Sticker",3) { i,file -> file.writeBytes(if (i == 1) animated else still) }
                fail("Mixed pack was published")
            } catch (_: MixedBatch) {
                assertEquals(listOf(pack),PackStore.list(root))
            }
        } finally { root.deleteRecursively() }
    }

    @Test fun wavTrimToOpusReadableByDeviceExtractor() {
        val wav = File.createTempFile("voice",".wav",context.cacheDir)
        val opus = File.createTempFile("voice",".opus",context.cacheDir)
        val reader = MediaExtractor()
        try {
            val buf = ByteBuffer.allocate(44+96000).order(ByteOrder.LITTLE_ENDIAN)
            buf.put("RIFF".toByteArray()).putInt(96036).put("WAVEfmt ".toByteArray()).putInt(16)
                .putShort(1).putShort(1).putInt(48000).putInt(96000).putShort(2).putShort(16)
                .put("data".toByteArray()).putInt(96000)
            repeat(48000) { buf.putShort((9000*sin(it*.05)).toInt().toShort()) }
            wav.writeBytes(buf.array())
            val sound = EditorLayer("voice",LayerKind.AUDIO,wav.path,start=250,length=500,delay=100,fade=50)
            val bytes = checkNotNull(renderAudio(listOf(sound)))
            assertEquals(28800,Ogg.validate(bytes))
            opus.writeBytes(bytes)
            validateSound(opus)
            reader.setDataSource(opus.path)
            assertEquals(MediaFormat.MIMETYPE_AUDIO_OPUS,reader.getTrackFormat(0).getString(MediaFormat.KEY_MIME))
            reader.selectTrack(0)
            assertTrue(reader.sampleSize > 0)
        } finally {
            reader.release()
            wav.delete()
            opus.delete()
        }
    }
}
