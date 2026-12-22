package pro
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
class StickerAssetInspectorTest {
 private fun le(v:Long,n:Int)=ByteArray(n){i->(v ushr (8*i)).toByte()}
 private fun chunk(id:String,data:ByteArray)=ByteArrayOutputStream().apply{write(id.toByteArray());write(le(data.size.toLong(),4));write(data);if(data.size%2!=0)write(0)}.toByteArray()
 private fun riff(vararg chunks:ByteArray):ByteArray {val body=ByteArrayOutputStream().apply{write("WEBP".toByteArray());chunks.forEach{write(it)}}.toByteArray();return ByteArrayOutputStream().apply{write("RIFF".toByteArray());write(le(body.size.toLong(),4));write(body)}.toByteArray()}
 private fun ext(flag:Int)=ByteArray(10).apply{this[0]=flag.toByte();this[4]=0xff.toByte();this[5]=1;this[7]=0xff.toByte();this[8]=1}
 private fun staticWebp()=riff(chunk("VP8X",ext(0)),chunk("VP8L",byteArrayOf(0x2f,0xff.toByte(),0xc1.toByte(),0x7f,0)))
 private fun animatedWebp(ms:Int):ByteArray {val h=ByteArray(16).apply{this[6]=0xff.toByte();this[7]=1;this[9]=0xff.toByte();this[10]=1;this[12]=ms.toByte();this[15]=2};return riff(chunk("VP8X",ext(2)),chunk("ANIM",ByteArray(6)),chunk("ANMF",h+chunk("VP8L",byteArrayOf(0x2f,0xff.toByte(),0xc1.toByte(),0x7f,0))))}
 private fun page(seq:Int,flags:Int,g:Long,data:ByteArray)=ByteArrayOutputStream().apply{write("OggS".toByteArray());write(0);write(flags);write(le(g,8));write(le(1,4));write(le(seq.toLong(),4));write(le(0,4));write(1);write(data.size);write(data)}.toByteArray()
 private fun opus(ms:Long):ByteArray {val head=ByteArray(19).apply{"OpusHead".toByteArray().copyInto(this);this[8]=1;this[9]=1;this[10]=0x38;this[11]=1;this[12]=0x80.toByte();this[13]=0xbb.toByte()};return page(0,2,-1L,head)+page(1,4,312+ms*48,byteArrayOf(0))}
 @Test fun inspectsStaticAndAnimatedWebp(){val f=File.createTempFile("asset",".webp");try{f.writeBytes(staticWebp());assertTrue(StickerAssetInspector.isValidStickerFile(f,false));f.writeBytes(animatedWebp(100));val v=StickerAssetInspector.inspectWebp(f)!!;assertTrue(v.animated);assertEquals(1,v.frameCount);assertEquals(100L,v.durationMs);assertTrue(StickerAssetInspector.isValidStickerFile(f,true))}finally{f.delete()}}
 @Test fun rejectsMalformedWebpAndShortFrames(){val f=File.createTempFile("badasset",".webp");try{f.writeBytes(animatedWebp(7));assertNull(StickerAssetInspector.inspectWebp(f));f.writeBytes(staticWebp().copyOf(16));assertNull(StickerAssetInspector.inspectWebp(f))}finally{f.delete()}}
 @Test fun derivesOpusDurationFromGranule(){val f=File.createTempFile("sound",".opus");try{f.writeBytes(opus(1000));assertEquals(1000L,StickerAssetInspector.opusDurationMs(f));assertTrue(StickerRules.isValidSoundFile(f,1000));f.writeBytes(byteArrayOf(1,2));assertNull(StickerAssetInspector.opusDurationMs(f))}finally{f.delete()}}
}
