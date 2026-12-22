package pro
import android.graphics.*
import android.media.*
import java.io.*
import java.nio.*
import java.nio.charset.StandardCharsets
import kotlin.math.*

fun Bitmap.webp(q:Int)=ByteArrayOutputStream().also{compress(Bitmap.CompressFormat.WEBP,q,it)}.toByteArray()
private fun ByteArrayOutputStream.num(n:Int,k:Int){repeat(k){write(n ushr (8*it))}}
private fun ByteArrayOutputStream.chunk(id:String,bytes:ByteArray){
 write(id.toByteArray());num(bytes.size,4);write(bytes);if(bytes.size%2!=0)write(0)
}
fun animate(ms:Int,frame:(Int)->Bitmap):ByteArray{
 ProcessingCancellation.ensureActive()
 require(ms in 16..StickerRules.MAX_ANIMATION_DURATION_MS.toInt()){"Animation must be 16 ms to 10 seconds"}
 for(rate in listOf(12,8,5,3,2)){
  val count=max(2,ms*rate/1000)
  val out=ByteArrayOutputStream()
  out.write("WEBP".toByteArray())
  out.chunk("VP8X",byteArrayOf(2,0,0,0,-1,1,0,-1,1,0))
  out.chunk("ANIM",ByteArray(6))
  for(i in 0 until count){
   ProcessingCancellation.ensureActive()
   val b=frame(i*ms/count)
   val data=try{b.webp(30+rate*4)}finally{b.recycle()}
   val payload=ByteArrayOutputStream()
   payload.num(0,6);payload.num(511,3);payload.num(511,3)
   payload.num((i+1)*ms/count-i*ms/count,3);payload.write(2)
   var pos=12
   while(pos+8<=data.size){
    val size=ByteBuffer.wrap(data,pos+4,4).order(ByteOrder.LITTLE_ENDIAN).int
    val n=8+size+size%2
    if(String(data,pos,4) in listOf("VP8 ","VP8L","ALPH"))payload.write(data,pos,n)
    pos+=n
   }
   out.chunk("ANMF",payload.toByteArray())
   if(out.size()>500000)break
  }
  if(out.size()<=499992){
   val result=ByteArrayOutputStream().apply{chunk("RIFF",out.toByteArray())}.toByteArray()
   val checkFile=File.createTempFile("soundsticker-animation",".webp")
   try{
    checkFile.writeBytes(result)
    require(StickerAssetInspector.isValidStickerFile(checkFile,true)){"Generated animation is not a valid 512 × 512 WebP"}
   }finally{checkFile.delete()}
   return result
  }
 }
 error("Shorten this clip")
}
fun audio(src:File,dest:File,start:Int,ms:Int,effect:Int,gain:Float){
 require(start>=0 && ms in 1..StickerRules.MAX_SOUND_DURATION_MS.toInt()){"Audio selection must be no longer than 10 seconds"}
 require(effect in 0..4 && gain in 0f..2f){"Unsupported audio effect or volume"}
 val x=MediaExtractor()
 val info=MediaCodec.BufferInfo()
 val pcm=ArrayList<Short>()
 var hz=48000
 try{
  x.setDataSource(src.path)
  val track=(0 until x.trackCount).firstOrNull{x.getTrackFormat(it).getString("mime")!!.startsWith("audio/")}?:return
  x.selectTrack(track);x.seekTo(start*1000L,MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
  val fmt=x.getTrackFormat(track)
  val dec=MediaCodec.createDecoderByType(fmt.getString("mime")!!)
  try{
   dec.configure(fmt,null,null,0);dec.start()
   var end=false
   while(true){
    ProcessingCancellation.ensureActive()
    if(!end){
     val i=dec.dequeueInputBuffer(1000)
     if(i>=0){
      val n=x.readSampleData(dec.getInputBuffer(i)!!,0)
      end=n<0 || x.sampleTime>=(start+ms)*1000L
      dec.queueInputBuffer(i,0,if(end)0 else n,max(0L,x.sampleTime),if(end)4 else 0)
      if(!end)x.advance()
     }
    }
    val j=dec.dequeueOutputBuffer(info,1000)
    if(j>=0){
     val f=dec.outputFormat;hz=f.getInteger("sample-rate")
     val ch=f.getInteger("channel-count")
     val buf=dec.getOutputBuffer(j)!!.order(ByteOrder.nativeOrder()).asShortBuffer()
     var k=0
     while(buf.remaining()>=ch){
      if(k%1024==0)ProcessingCancellation.ensureActive()
      var sum=0;repeat(ch){sum+=buf.get().toInt()}
      val t=info.presentationTimeUs+k++*1000000L/hz
      if(t in start*1000L until (start+ms)*1000L)pcm.add((sum/ch).toShort())
     }
     dec.releaseOutputBuffer(j,false)
     if(info.flags and 4!=0)break
    }
   }
  }finally{dec.release()}
 }finally{x.release()}
 require(pcm.isNotEmpty()){"Empty sound selection"}
 val enc=MediaCodec.createEncoderByType("audio/opus")
 dest.parentFile?.mkdirs()
 if(dest.exists())check(dest.delete()){"Could not replace previous sound output"}
 val mux=MediaMuxer(dest.path,MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG)
 var muxStarted=false
 var muxStopped=false
 try{
  enc.configure(MediaFormat.createAudioFormat("audio/opus",48000,1).apply{setInteger("bitrate",32000)},null,null,MediaCodec.CONFIGURE_FLAG_ENCODE)
  enc.start()
  var track=-1;var at=0;var done=false
  val step=hz/48000.0*when(effect){2->0.8;3->1.3;else->1.0}
  val total=min(475200,(pcm.size/step).toInt())
  while(true){
   ProcessingCancellation.ensureActive()
   if(!done){
    val i=enc.dequeueInputBuffer(1000)
    if(i>=0){
     val buf=enc.getInputBuffer(i)!!.order(ByteOrder.nativeOrder())
     val n=minOf(960,total-at,buf.remaining()/2)
     repeat(n){
      val k=((at+it)*step).toInt()
      var v=pcm[k].toDouble()
      if(effect==1 && k>=hz/5)v+=pcm[k-hz/5]*0.45
      if(effect==4)v*=cos((at+it)*0.011)
      buf.putShort((v*gain).toInt().coerceIn(-32768,32767).toShort())
     }
     done=n==0;enc.queueInputBuffer(i,0,n*2,at*1000000L/48000,if(done)4 else 0);at+=n
    }
   }
   val j=enc.dequeueOutputBuffer(info,1000)
   if(j==-2){track=mux.addTrack(enc.outputFormat);mux.start();muxStarted=true}
   if(j>=0){
    if(info.size>0 && info.flags and 2==0)mux.writeSampleData(track,enc.getOutputBuffer(j)!!,info)
    enc.releaseOutputBuffer(j,false)
    if(info.flags and 4!=0)break
   }
  }
  require(muxStarted&&track>=0){"Audio encoder did not produce an Ogg Opus track"}
  mux.stop()
  muxStopped=true
 }finally{
  if(!muxStopped)dest.delete()
  enc.release()
  mux.release()
 }
 require(dest.length() in 1L..StickerRules.MAX_SOUND_BYTES)
 require(StickerAssetInspector.opusDurationMs(dest)?.let{it in 1L..StickerRules.MAX_SOUND_DURATION_MS}==true){"Encoder did not produce a valid Ogg Opus sound"}
}

/** Encodes every supplied animation frame with its original display duration. */
fun animateFrameSequence(durationsMs: List<Int>, frame: (Int) -> Bitmap): ByteArray {
    require(durationsMs.size in 2..1250) { "Animation must contain between 2 and 1250 frames" }
    require(durationsMs.all { it >= StickerRules.MIN_ANIMATION_FRAME_DURATION_MS }) {
        "Animation contains a frame that is too short"
    }
    val totalDuration = durationsMs.sumOf { it.toLong() }
    require(totalDuration in 1L..StickerRules.MAX_ANIMATION_DURATION_MS) {
        "Animation must be no longer than 10 seconds"
    }

    for (quality in listOf(82, 68, 54, 40, 26, 12)) {
        ProcessingCancellation.ensureActive()
        val frameChunks = ByteArrayOutputStream()
        var hasAlpha = false
        var exceededLimit = false

        for (index in durationsMs.indices) {
            ProcessingCancellation.ensureActive()
            val bitmap = frame(index)
            require(bitmap.width == 512 && bitmap.height == 512) {
                "Every exported animation frame must be 512 × 512"
            }
            val data = try { bitmap.webp(quality) } finally { bitmap.recycle() }
            require(data.size >= 12 && String(data, 0, 4, StandardCharsets.US_ASCII) == "RIFF" &&
                String(data, 8, 4, StandardCharsets.US_ASCII) == "WEBP") {
                "The image encoder did not return a WebP frame"
            }

            val payload = ByteArrayOutputStream()
            payload.num(0, 6)
            payload.num(511, 3)
            payload.num(511, 3)
            payload.num(durationsMs[index], 3)
            payload.write(2)

            var position = 12
            while (position + 8 <= data.size) {
                val size = ByteBuffer.wrap(data, position + 4, 4)
                    .order(ByteOrder.LITTLE_ENDIAN).int
                require(size >= 0 && position.toLong() + 8L + size <= data.size.toLong()) {
                    "Encoded WebP frame contains an invalid chunk"
                }
                val chunkId = String(data, position, 4, StandardCharsets.US_ASCII)
                val chunkSize = 8 + size + (size and 1)
                if (chunkId == "ALPH") hasAlpha = true
                if (chunkId == "VP8L" && size >= 5) {
                    val bits = (data[position + 9].toLong() and 0xffL) or
                        ((data[position + 10].toLong() and 0xffL) shl 8) or
                        ((data[position + 11].toLong() and 0xffL) shl 16) or
                        ((data[position + 12].toLong() and 0xffL) shl 24)
                    if ((bits and (1L shl 28)) != 0L) hasAlpha = true
                }
                if (chunkId in listOf("VP8 ", "VP8L", "ALPH")) {
                    payload.write(data, position, chunkSize)
                }
                position += chunkSize
            }
            require(position == data.size) { "Encoded WebP frame is incomplete" }
            frameChunks.chunk("ANMF", payload.toByteArray())
            if (frameChunks.size() > StickerRules.MAX_ANIMATED_WEBP_BYTES - 44) {
                exceededLimit = true
                break
            }
        }

        if (!exceededLimit) {
            val body = ByteArrayOutputStream().apply {
                write("WEBP".toByteArray(StandardCharsets.US_ASCII))
                chunk("VP8X", byteArrayOf((2 or (if (hasAlpha) 0x10 else 0)).toByte(), 0, 0, 0, -1, 1, 0, -1, 1, 0))
                chunk("ANIM", ByteArray(6))
                write(frameChunks.toByteArray())
            }
            val result = ByteArrayOutputStream().apply {
                chunk("RIFF", body.toByteArray())
            }.toByteArray()
            if (result.size <= StickerRules.MAX_ANIMATED_WEBP_BYTES) {
                val checkFile = File.createTempFile("soundsticker-frame-sequence", ".webp")
                try {
                    checkFile.writeBytes(result)
                    if (StickerAssetInspector.isValidStickerFile(checkFile, true)) return result
                } finally {
                    checkFile.delete()
                }
            }
        }
    }
    error("This animation is too large to fit WhatsApp's WebP sticker limits. Try fewer frames or a shorter clip.")
}
