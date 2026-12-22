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
 private fun pageCrc(bytes:ByteArray):Long {
  var crc=0
  bytes.indices.forEach { index ->
   val value=if(index in 22..25)0 else bytes[index].toInt() and 255
   crc=crc xor (value shl 24)
   repeat(8){crc=if((crc and Int.MIN_VALUE)!=0)(crc shl 1) xor 0x04c11db7 else crc shl 1}
  }
  return crc.toLong() and 0xffffffffL
 }
 private fun page(seq:Int,flags:Int,g:Long,data:ByteArray):ByteArray {
  val bytes=ByteArrayOutputStream().apply{write("OggS".toByteArray());write(0);write(flags);write(le(g,8));write(le(1,4));write(le(seq.toLong(),4));write(le(0,4));write(1);write(data.size);write(data)}.toByteArray()
  val crc=pageCrc(bytes)
  repeat(4){bytes[22+it]=(crc ushr (8*it)).toByte()}
  return bytes
 }
 private fun opus(ms:Long):ByteArray {val head=ByteArray(19).apply{"OpusHead".toByteArray().copyInto(this);this[8]=1;this[9]=1;this[10]=0x38;this[11]=1;this[12]=0x80.toByte();this[13]=0xbb.toByte()};return page(0,2,-1L,head)+page(1,4,312+ms*48,byteArrayOf(0))}
 @Test fun inspectsStaticAndAnimatedWebp(){val f=File.createTempFile("asset",".webp");try{f.writeBytes(staticWebp());assertTrue(StickerAssetInspector.isValidStickerFile(f,false));f.writeBytes(animatedWebp(100));val v=StickerAssetInspector.inspectWebp(f)!!;assertTrue(v.animated);assertEquals(1,v.frameCount);assertEquals(100L,v.durationMs);assertTrue(StickerAssetInspector.isValidStickerFile(f,true))}finally{f.delete()}}
 @Test fun validatesStaticAndAnimatedWebpBytesWithoutFilesystemCopies(){
  val staticBytes=staticWebp()
  val animatedBytes=animatedWebp(100)
  assertTrue(StickerAssetInspector.isValidStickerBytes(staticBytes,false))
  assertFalse(StickerAssetInspector.isValidStickerBytes(staticBytes,true))
  assertTrue(StickerAssetInspector.isValidStickerBytes(animatedBytes,true))
  assertFalse(StickerAssetInspector.isValidStickerBytes(animatedBytes,false))
  assertFalse(StickerAssetInspector.isValidStickerBytes(byteArrayOf(1,2,3),true))
 }
 @Test fun rejectsMalformedWebpAndShortFrames(){val f=File.createTempFile("badasset",".webp");try{f.writeBytes(animatedWebp(7));assertNull(StickerAssetInspector.inspectWebp(f));f.writeBytes(staticWebp().copyOf(16));assertNull(StickerAssetInspector.inspectWebp(f))}finally{f.delete()}}
 @Test fun derivesOpusDurationFromGranuleAndRejectsBrokenCrc(){
  val f=File.createTempFile("sound",".opus")
  try {
   val valid=opus(1000)
   f.writeBytes(valid)
   assertEquals(1000L,StickerAssetInspector.opusDurationMs(f))
   assertTrue(StickerRules.isValidSoundFile(f,1000))
   val damaged=valid.copyOf()
   damaged[damaged.lastIndex]=(damaged.last().toInt() xor 1).toByte()
   f.writeBytes(damaged)
   assertNull(StickerAssetInspector.opusDurationMs(f))
   f.writeBytes(byteArrayOf(1,2))
   assertNull(StickerAssetInspector.opusDurationMs(f))
  } finally {f.delete()}
 }
}
