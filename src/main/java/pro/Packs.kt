package pro
import android.content.*
import android.content.res.AssetFileDescriptor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File

fun File.items()=listFiles()?.filter{it.extension=="webp"}?.sortedBy{it.name}.orEmpty()
fun File.sound()=File(parentFile,nameWithoutExtension+".opus")
class Packs:ContentProvider(){
 override fun onCreate()=true
 private fun packs()=context!!.filesDir.listFiles().orEmpty().filter{it.isDirectory && it.name.matches(Regex("[av][0-9]+")) && it.items().size in 3..30}
 override fun query(u:Uri,p:Array<out String>?,s:String?,a:Array<out String>?,o:String?):MatrixCursor{
  val parts=u.pathSegments
  require(parts.isNotEmpty() && parts[0] in setOf("metadata","stickers")) { "Unknown provider path" }
  require(parts.size in 1..2) { "Invalid provider path" }
  val dirs=packs().filter{parts.size==1 || it.name==parts[1]}
  if(parts.first()=="metadata") return MatrixCursor("sticker_pack_identifier sticker_pack_name sticker_pack_publisher sticker_pack_icon android_play_store_link ios_app_store_link sticker_pack_publisher_email sticker_pack_publisher_website sticker_pack_privacy_policy_website sticker_pack_license_agreement_website image_data_version avoid_cache animated_sticker_pack".split(" ").toTypedArray()).apply{
   dirs.forEach{d->addRow(arrayOf<Any>(d.name,File(d,"title").readText(),"SoundSticker Pro","tray.png","","","","","","",File(d,"title").lastModified().toString(),0,if(d.name.startsWith("v"))1 else 0))}
  }
  return MatrixCursor(arrayOf("sticker_file_name","sticker_emoji","sticker_accessibility_text","sticker_sound_file_name")).apply{
   if(parts.first()=="stickers")dirs.forEach{d->d.items().forEach{f->addRow(arrayOf(f.name,"😊","",if(f.sound().exists()) f.sound().name else ""))}}
  }
 }
 override fun openAssetFile(u:Uri,mode:String):AssetFileDescriptor{
  val p=u.pathSegments
  require(mode=="r" && p.size==3 && p[0]=="stickers_asset" && p[2].matches(Regex("tray[.]png|[0-9]+[.](webp|opus)")))
  val pack=packs().singleOrNull{it.name==p[1]} ?: throw java.io.FileNotFoundException("Unknown sticker pack")
  val f=File(pack,p[2])
  if(!f.isFile)throw java.io.FileNotFoundException("Sticker asset not found")
  return AssetFileDescriptor(ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY),0,f.length())
 }
 override fun getType(u:Uri)=when(u.lastPathSegment?.substringAfterLast('.')){"opus"->"audio/ogg";"webp"->"image/webp";"png"->"image/png";else->"vnd.android.cursor.dir/vnd."+u.authority+"."+u.pathSegments.first()}
 override fun insert(u:Uri,v:ContentValues?):Uri?=null
 override fun update(u:Uri,v:ContentValues?,s:String?,a:Array<out String>?)=0
 override fun delete(u:Uri,s:String?,a:Array<out String>?)=0
}
