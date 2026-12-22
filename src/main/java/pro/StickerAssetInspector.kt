package pro
import java.io.File
import java.nio.charset.StandardCharsets
data class WebpInspection(val width:Int,val height:Int,val animated:Boolean,val frameCount:Int,val durationMs:Long)
/** Bounded format inspection; extensions are never treated as proof of valid media. */
object StickerAssetInspector {
 private const val MAX_WEBP_BYTES=500_000L
 private val opusHead="OpusHead".toByteArray(StandardCharsets.US_ASCII)
 private fun u8(b:ByteArray,p:Int)=b[p].toInt() and 255
 private fun u16(b:ByteArray,p:Int)=u8(b,p) or (u8(b,p+1) shl 8)
 private fun u24(b:ByteArray,p:Int)=u8(b,p) or (u8(b,p+1) shl 8) or (u8(b,p+2) shl 16)
 private fun u32(b:ByteArray,p:Int)=u8(b,p).toLong() or (u8(b,p+1).toLong() shl 8) or (u8(b,p+2).toLong() shl 16) or (u8(b,p+3).toLong() shl 24)
 private fun ascii(b:ByteArray,p:Int,n:Int)=String(b,p,n,StandardCharsets.ISO_8859_1)
 private fun oggPageCrc(bytes:ByteArray,offset:Int,length:Int):Long {
  var crc=0
  for(index in 0 until length){
   val value=if(index in 22..25)0 else u8(bytes,offset+index)
   crc=crc xor (value shl 24)
   repeat(8){crc=if((crc and Int.MIN_VALUE)!=0)(crc shl 1) xor 0x04c11db7 else crc shl 1}
  }
  return crc.toLong() and 0xffffffffL
 }
 private fun contains(b:ByteArray,s:String):Boolean { val n=s.toByteArray(StandardCharsets.US_ASCII);if(n.size>b.size)return false;for(i in 0..(b.size-n.size))if(b.copyOfRange(i,i+n.size).contentEquals(n))return true;return false }
 fun inspectWebp(file:File):WebpInspection? {
  if(!file.isFile||file.length() !in 12L..MAX_WEBP_BYTES)return null
  return inspectWebp(file.readBytes())
 }
 fun inspectWebp(bytes:ByteArray):WebpInspection?=runCatching {
  require(bytes.size.toLong() in 12L..MAX_WEBP_BYTES)
  val b=bytes;require(ascii(b,0,4)=="RIFF"&&ascii(b,8,4)=="WEBP"&&u32(b,4)==b.size.toLong()-8)
  var p=12;var w=0;var h=0;var flags=0;var extended=false;var image=false;var anim=false;var frames=0;var duration=0L
  while(p<b.size){
   require(p+8<=b.size);val id=ascii(b,p,4);val len=u32(b,p+4);val start=p+8;val endLong=start.toLong()+len
   require(len<=Int.MAX_VALUE&&endLong<=b.size.toLong());val end=endLong.toInt();val size=len.toInt()
   when(id){
    "VP8X"->{require(size==10);extended=true;flags=u8(b,start);w=1+u24(b,start+4);h=1+u24(b,start+7)}
    "VP8 "->{require(size>=10);if(w==0||h==0){require(ascii(b,start+3,3)=="\u009d\u0001*");w=u16(b,start+6) and 0x3fff;h=u16(b,start+8) and 0x3fff};image=true}
    "VP8L"->{require(size>=5&&u8(b,start)==0x2f);if(w==0||h==0){val a=u8(b,start+1);val c=u8(b,start+2);val d=u8(b,start+3);val e=u8(b,start+4);w=1+a+((c and 63) shl 8);h=1+((c ushr 6) and 3)+(d shl 2)+((e and 15) shl 10)};image=true}
    "ANIM"->{require(size==6);anim=true}
    "ANMF"->{require(size>=24);anim=true;val x=u24(b,start)*2;val y=u24(b,start+3)*2;val fw=1+u24(b,start+6);val fh=1+u24(b,start+9);val ms=u24(b,start+12);require(w>0&&h>0&&x+fw<=w&&y+fh<=h&&ms>=StickerRules.MIN_ANIMATION_FRAME_DURATION_MS);var q=start+16;var hasFrame=false;while(q<end){require(q+8<=end);val child=ascii(b,q,4);val childLen=u32(b,q+4);val childEnd=q.toLong()+8+childLen;require(childLen<=Int.MAX_VALUE&&childEnd<=end.toLong());if(child=="VP8 "||child=="VP8L")hasFrame=true;q=childEnd.toInt()+(childLen.toInt() and 1)};require(q==end&&hasFrame);frames++;duration+=ms}
   }
   p=end+(size and 1);require(p<=b.size)
  }
  require(p==b.size&&w in 1..4096&&h in 1..4096);val animated=anim||(flags and 2)!=0
  if(animated){require(extended&&(flags and 2)!=0&&anim&&frames>0);require(frames<=1250&&duration in 1L..StickerRules.MAX_ANIMATION_DURATION_MS)}else require(image&&frames==0)
  WebpInspection(w,h,animated,frames,duration)
 }.getOrNull()
 fun isValidStickerBytes(bytes:ByteArray,animated:Boolean):Boolean {
  val cap=if(animated)StickerRules.MAX_ANIMATED_WEBP_BYTES else StickerRules.MAX_STATIC_WEBP_BYTES
  if(bytes.size.toLong() !in 1L..cap)return false
  val i=inspectWebp(bytes)?:return false
  return i.width==StickerRules.STICKER_CANVAS_SIZE&&i.height==StickerRules.STICKER_CANVAS_SIZE&&i.animated==animated
 }
 fun isValidStickerFile(file:File,animated:Boolean):Boolean {
  val cap=if(animated)StickerRules.MAX_ANIMATED_WEBP_BYTES else StickerRules.MAX_STATIC_WEBP_BYTES
  if(!file.isFile||file.length() !in 1L..cap)return false
  return isValidStickerBytes(file.readBytes(),animated)
 }
 fun opusDurationMs(file:File):Long?=runCatching {
  require(file.isFile&&file.length() in 47L..StickerRules.MAX_SOUND_BYTES)
  val b=file.readBytes()
  var p=0
  var pre=-1
  var granule=-1L
  var seq=0L
  var serial:Long?=null
  var firstPage=true
  var eosSeen=false
  while(p<b.size){
   require(!eosSeen&&p+27<=b.size&&ascii(b,p,4)=="OggS"&&u8(b,p+4)==0)
   val flags=u8(b,p+5)
   if(firstPage)require((flags and 2)!=0) else require((flags and 2)==0)
   val sid=u32(b,p+14)
   require(serial==null||serial==sid)
   serial=sid
   require(u32(b,p+18)==seq++)
   val g=(0..7).fold(0L){v,i->v or (u8(b,p+6+i).toLong() shl (8*i))}
   val n=u8(b,p+26)
   val table=p+27
   require(table+n<=b.size)
   var body=0
   repeat(n){body+=u8(b,table+it)}
   val start=table+n
   require(start+body<=b.size)
   val pageLength=start+body-p
   require(u32(b,p+22)==oggPageCrc(b,p,pageLength)){"Ogg page CRC mismatch"}
   if(pre<0){
    require(firstPage&&n>0&&u8(b,table)==19&&body>=19&&b.copyOfRange(start,start+8).contentEquals(opusHead))
    require(u8(b,start+8) in 1..15&&u8(b,start+9) in 1..2)
    pre=u16(b,start+10)
   }
   if(g>=0){require(granule<0L||g>=granule){"Ogg granule position moved backwards"};granule=g}
   eosSeen=(flags and 4)!=0
   firstPage=false
   p=start+body
  }
  require(p==b.size&&eosSeen&&pre>=0&&granule>pre)
  (granule-pre)/48L
 }.getOrNull()
 /** Checks MP4 atom boundaries, AAC sample entry, and absence of WhatsApp-incompatible edit lists. */
 fun isM4aContainer(file:File):Boolean=runCatching {
  require(file.isFile&&file.length() in 16L..StickerRules.MAX_SOUND_BYTES);val b=file.readBytes()
  fun be(p:Int)=(u8(b,p).toLong() shl 24) or (u8(b,p+1).toLong() shl 16) or (u8(b,p+2).toLong() shl 8) or u8(b,p+3).toLong()
  var p=0;var ftyp=false;var moov:ByteArray?=null
  while(p+8<=b.size){var size=be(p);val type=ascii(b,p+4,4);var header=8;if(size==1L){require(p+16<=b.size);size=(0..7).fold(0L){v,i->(v shl 8) or u8(b,p+8+i).toLong()};header=16}else if(size==0L)size=(b.size-p).toLong();require(size>=header&&size<=b.size-p.toLong());val end=p+size.toInt();if(type=="ftyp")ftyp=true;if(type=="moov")moov=b.copyOfRange(p+header,end);p=end}
  require(p==b.size&&ftyp);val movie=moov?:error("MP4 movie metadata missing");contains(movie,"mp4a")&&!contains(movie,"elst")
 }.getOrDefault(false)
}
