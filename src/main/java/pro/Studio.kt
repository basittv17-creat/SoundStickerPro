package pro
import android.app.*
import android.content.*
import android.graphics.*
import android.graphics.drawable.*
import android.media.*
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.*
import android.widget.*
import java.io.File
import kotlin.concurrent.thread
import com.google.android.play.core.appupdate.*
import com.google.android.play.core.install.model.*

class Studio:Activity(){
 val prefs by lazy{getSharedPreferences("studio",0)}
 lateinit var body:LinearLayout
 var player:MediaPlayer?=null
 var recorder:MediaRecorder?=null
 var src:File?=null
 var snd:File?=null
 var busy=false
 @Volatile private var workerThread:Thread?=null
 private var processingDialog:AlertDialog?=null
 var preview:ImageView?=null
 var activeProjectId:String?=null
 var pendingPackId:String?=null
 private val projectRepo by lazy{ProjectRepository(File(filesDir,"projects"))}
 fun dp(n:Int)=(resources.displayMetrics.density*n).toInt()
 fun t(en:String,ur:String,hi:String)=when(resources.configuration.locales[0].language){"ur"->ur;"hi"->hi;else->en}
 override fun attachBaseContext(base:Context){
  val lang=base.getSharedPreferences("studio",0).getString("lang","").orEmpty()
  val c=android.content.res.Configuration(base.resources.configuration)
  if(lang.isNotEmpty())c.setLocale(java.util.Locale.forLanguageTag(lang))
  super.attachBaseContext(base.createConfigurationContext(c))
 }
 fun ui(s:String)=UiText.translate(s,resources.configuration.locales[0].language)
 fun msg(s:String)=Toast.makeText(this,ui(s),Toast.LENGTH_LONG).show()
 fun dialog(title:String,options:List<String>,action:(Int)->Unit){
  AlertDialog.Builder(this).setTitle(ui(title)).setItems(options.map(::ui).toTypedArray()){_,i->action(i)}.show()
 }
 fun label(s:String,size:Float=16f)=TextView(this).apply{
  text=ui(s);textSize=size;setTextColor(0xff241943.toInt());setPadding(0,dp(12),0,dp(8));body.addView(this)
 }
 fun button(s:String,run:()->Unit)=Button(this).apply{
  text=ui(s);isAllCaps=false;textSize=16f;setTextColor(Color.WHITE)
  background=GradientDrawable().apply{setColor(0xff5626d9.toInt());cornerRadius=dp(16).toFloat()}
  body.addView(this,LinearLayout.LayoutParams(-1,dp(54)).apply{topMargin=dp(10)})
  setOnClickListener{if(!busy)runCatching{run()}.onFailure{msg(it.message?:"Unavailable")}}
 }
 fun clear(){
  stopRecording()
  stopAudio()
  (preview?.drawable as? Animatable)?.stop()
  preview?.setImageDrawable(null)
  body.removeAllViews()
  preview=null
 }
 override fun onCreate(b:Bundle?){
  super.onCreate(b)
  val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(0xfff6f4ff.toInt())}
  root.setOnApplyWindowInsetsListener{v,i->v.setPadding(dp(20),i.systemWindowInsetTop,dp(20),i.systemWindowInsetBottom);i}
  val bar=LinearLayout(this);root.addView(bar)
  bar.addView(TextView(this).apply{text="SoundSticker Pro";textSize=23f;setTextColor(0xff42219c.toInt());setTypeface(null,Typeface.BOLD)},LinearLayout.LayoutParams(0,-2,1f))
  bar.addView(Button(this).apply{text="⋮";textSize=24f;contentDescription=t("Menu","مینو","मेन्यू");setOnClickListener{if(!busy)menu()}})
  body=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(0,0,0,dp(30))}
  root.addView(ScrollView(this).apply{addView(body)})
  setContentView(root)
  cacheDir.listFiles().orEmpty().filter{it.isFile && System.currentTimeMillis()-it.lastModified()>24L*60*60*1000}.forEach{it.delete()}
  home();if(!prefs.getBoolean("onboarding_complete",false))showOnboardingChoice();updates(false)
 }
 fun menu(){
  dialog("SoundSticker Pro",listOf("Language · زبان · भाषा",t("Privacy policy","رازداری","गोपनीयता"),t("Check for updates","اپ ڈیٹ چیک کریں","अपडेट देखें"),"How to use","Home")){
   when(it){
    0->dialog("Language",listOf("System","English","اردو","हिन्दी")){i->prefs.edit().putString("lang",listOf("","en","ur","hi")[i]).apply();recreate()}
    1->AlertDialog.Builder(this).setTitle(ui("Privacy")).setMessage(ui("Media and recordings are processed locally. Nothing is uploaded to a SoundSticker Pro server. Only packs you choose are handed to WhatsApp. Google Play handles update checks. Delete packs here or clear app data to remove local projects. Copies shared elsewhere remain there.")).setPositiveButton(ui("Read full policy")){_,_->startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/basittv17-creat/SoundStickerPro/blob/main/PRIVACY_POLICY.md")))}.setNegativeButton(ui("Close"),null).show()
    2->updates(true)
    3->showTutorial(false)
    else->home()
   }
  }
 }
 fun showOnboardingChoice(){
  AlertDialog.Builder(this).setTitle(ui("Welcome to SoundSticker Pro"))
   .setMessage(ui("Would you like a quick guided tour of sticker editing, sound, projects and WhatsApp packs?"))
   .setPositiveButton(ui("Learn now")){_,_->showTutorial(true)}
   .setNegativeButton(ui("Skip")){_,_->prefs.edit().putBoolean("onboarding_complete",true).apply()}
   .show()
 }
 fun showTutorial(firstRun:Boolean,step:Int=0){
  val pages=listOf(
   t("Step 1 of 6 · Choose media\nChoose a photo for a still sticker or a video for an animated sticker. You can also import an existing WebP sticker.","مرحلہ 1 از 6 · تصویر یا ویڈیو منتخب کریں۔","चरण 1/6 · फोटो या वीडियो चुनें।"),
   t("Step 2 of 6 · Adjust the picture\nUse zoom, horizontal/vertical position and rotation to frame your sticker.","مرحلہ 2 از 6 · تصویر کا سائز، جگہ اور زاویہ تبدیل کریں۔","चरण 2/6 · तस्वीर का आकार, जगह और कोण बदलें।"),
   t("Step 3 of 6 · Add words\nType a caption or emoji. Preview before saving.","مرحلہ 3 از 6 · عبارت یا ایموجی شامل کریں۔","चरण 3/6 · टेक्स्ट या इमोजी जोड़ें۔"),
   t("Step 4 of 6 · Add sound\nImport audio, use the video soundtrack, or record your voice. Trim it, change volume and try effects.","مرحلہ 4 از 6 · آڈیو شامل کریں یا اپنی آواز ریکارڈ کریں۔","चरण 4/6 · ऑडियो जोड़ें या अपनी आवाज़ रिकॉर्ड करें।"),
   t("Step 5 of 6 · Preview and save\nPreview the result, then save it to a matching static or animated pack. A pack needs 3–30 stickers.","مرحلہ 5 از 6 · پیش منظر دیکھیں اور پیک میں محفوظ کریں۔","चरण 5/6 · प्रीव्यू देखें और पैक में सेव करें।"),
   t("Step 6 of 6 · Add to WhatsApp\nOpen My Packs, choose your pack and tap Add to WhatsApp. You can also export an individual sticker to your gallery or share its image.","مرحلہ 6 از 6 · اپنا پیک WhatsApp میں شامل کریں۔","चरण 6/6 · अपना पैक WhatsApp में जोड़ें۔")
  )
  val index=step.coerceIn(0,pages.lastIndex)
  val builder=AlertDialog.Builder(this).setTitle(ui("How to use SoundSticker Pro"))
   .setMessage(ui(pages[index]))
   .setPositiveButton(ui(if(index==pages.lastIndex)"Finish" else "Next")){_,_->
    if(index==pages.lastIndex)prefs.edit().putBoolean("onboarding_complete",true).apply()
    else showTutorial(firstRun,index+1)
   }
  if(index>0)builder.setNeutralButton(ui("Back")){_,_->showTutorial(firstRun,index-1)}
  builder.setNegativeButton(ui(if(firstRun)"Skip" else "Close")){_,_->
   if(firstRun)prefs.edit().putBoolean("onboarding_complete",true).apply()
  }
  builder.show()
 }
 fun updates(manual:Boolean){
  fun due()=UpdateReminderPolicy.isDue(System.currentTimeMillis(),prefs.getLong("shown",0))
  if(!manual&&!due())return
  val manager=AppUpdateManagerFactory.create(this)
  manager.appUpdateInfo.addOnFailureListener{if(manual)msg("Google Play unavailable")}.addOnSuccessListener{info->
   if(isFinishing||isDestroyed||busy)return@addOnSuccessListener
   if(info.installStatus()==InstallStatus.DOWNLOADED){
    if(manual||due()){
     prefs.edit().putLong("shown",System.currentTimeMillis()).apply()
     AlertDialog.Builder(this).setMessage(ui("Restart to finish update?")).setPositiveButton(ui("Restart")){_,_->manager.completeUpdate()}.setNegativeButton(ui("Skip"),null).show()
    }
   }else if(info.updateAvailability()==UpdateAvailability.UPDATE_AVAILABLE && (manual||due())){
    prefs.edit().putLong("shown",System.currentTimeMillis()).apply()
    AlertDialog.Builder(this).setTitle(t("Update available","اپ ڈیٹ دستیاب ہے","अपडेट उपलब्ध है")).setNegativeButton(t("Skip","چھوڑ دیں","छोड़ें"),null).setPositiveButton(t("Update","اپ ڈیٹ","अपडेट")){_,_->
     runCatching{if(!info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)|| !manager.startUpdateFlowForResult(info,AppUpdateType.FLEXIBLE,this,88))startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://play.google.com/store/apps/details?id="+packageName)))}.onFailure{msg("Google Play unavailable")}
    }.show()
   }else if(manual)msg("No update available")
  }
 }
 fun home(){
  clear();src=null;snd=null;pendingPackId=null
  body.addView(ImageView(this).apply{setImageDrawable(applicationInfo.loadIcon(packageManager))},-1,dp(106))
  label(t("Create a sound sticker","آواز والا اسٹیکر بنائیں","आवाज़ वाला स्टिकर बनाएँ"),21f)
  button(t("Video to sticker","ویڈیو سے اسٹیکر","वीडियो से स्टिकर")){pick(1,"video/*")}
  button(t("Photo + voice","تصویر اور آواز","फ़ोटो और आवाज़")){pick(1,"image/*")}
  button(t("Import old sticker","پرانا اسٹیکر منتخب کریں","पुराना स्टिकर चुनें")){pick(1,"image/webp")}
  button("Import multiple old stickers"){pickBatch()}
  button(t("My projects","میرے پروجیکٹس","मेरे प्रोजेक्ट")){projectGallery()}
  label(t("My packs","میرے پیک","मेरे पैक"),21f)
  dirs().forEach{d->button(File(d,"title").readText()+"  ·  "+d.items().size+"/30"){pack(d)}}
 }
 fun dirs()=filesDir.listFiles().orEmpty().filter{it.isDirectory&&File(it,"title").exists()}
 fun projectThumbnail(layer:EditorLayer):Bitmap?{
  val file=File(layer.source)
  if(!file.isFile)return null
  return runCatching{
   if(layer.kind==LayerKind.VIDEO_FRAME){
    val retriever=MediaMetadataRetriever()
    try{retriever.setDataSource(file.path);retriever.getScaledFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,256,256)}finally{retriever.release()}
   }else{
    val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
    BitmapFactory.decodeFile(file.path,bounds)
    require(bounds.outWidth>0&&bounds.outHeight>0)
    var sample=1
    while(maxOf(bounds.outWidth/sample,bounds.outHeight/sample)>256)sample*=2
    val decoded=BitmapFactory.decodeFile(file.path,BitmapFactory.Options().apply{inSampleSize=sample}) ?: error("Could not decode project thumbnail")
    ImageOrientation.apply(file,decoded)
   }
  }.getOrNull()
 }
 fun projectGallery(){
  clear();activeProjectId=null
  label("My Projects",22f)
  button(t("New blank project","نیا خالی پروجیکٹ","नया खाली प्रोजेक्ट")){name{title->runCatching{val project=projectRepo.create(title);openProject(project.id)}.onFailure{msg(it.message?:"Could not create project")}}}
  val projects=projectRepo.list()
  if(projects.isEmpty())label("No saved projects yet. Import media, edit it, then save as a project.")
  projects.forEach{p->
   val thumbLayer=p.layers.firstOrNull{it.visible&&(it.kind==LayerKind.IMAGE||it.kind==LayerKind.STICKER||it.kind==LayerKind.VIDEO_FRAME)}
   val thumbnail=thumbLayer?.let{projectThumbnail(it)}
   if(thumbnail!=null){
    body.addView(ImageView(this).apply{setImageBitmap(thumbnail);scaleType=ImageView.ScaleType.FIT_CENTER},LinearLayout.LayoutParams(-1,dp(112)))
   }else label("No image preview",12f)
   val updated=java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",java.util.Locale.getDefault()).format(java.util.Date(p.updatedAt))
   label("Last edited · "+updated,12f)
   button(p.name+" · "+p.layers.size+" layers"){openProject(p.id)}
   button("Rename · "+p.name){name{projectRepo.rename(p.id,it);projectGallery()}}
   button("Delete · "+p.name){confirm{projectRepo.delete(p.id);projectGallery()}}
  }
  button(t("Home","ہوم","होम")){home()}
 }
 fun createProjectFromCurrent(){
  val source=src?:run{msg("Choose media first");return}
  val soundSource=snd?.takeIf{it.isFile}
  name{title->
   work({
    val project=projectRepo.create(title)
    try{
     val media=File(File(File(filesDir,"projects"),project.id),"media").apply{mkdirs()}
     val suffix=if(source.name=="clip")".mp4" else if(source.name=="photo")".webp" else "."+source.extension
     require(media.usableSpace>source.length()+2L*1024*1024){"Not enough free storage for this project"}
     val copy=File(media,"source"+suffix)
     StorageGuard.copyFile(source,copy,source.length())
     val layers=mutableListOf(EditorLayer("media",if(source.name=="clip")LayerKind.VIDEO_FRAME else LayerKind.IMAGE,copy.absolutePath))
     soundSource?.let{sound->
      require(media.usableSpace>sound.length()+2L*1024*1024){"Not enough free storage for project audio"}
      val audioFile=File(media,"voice."+if(sound.extension.isBlank())"m4a" else sound.extension)
      StorageGuard.copyFile(sound,audioFile,sound.length())
      layers+=EditorLayer("audio",LayerKind.AUDIO,audioFile.absolutePath)
     }
     projectRepo.updateLayers(project.id,layers)
     project.id
    }catch(error:Throwable){
     projectRepo.delete(project.id)
     throw error
    }
   }){projectId->openProject(projectId)}
  }
 }
 fun openProject(id:String){
  val p=projectRepo.load(id)?:run{msg("Project not found");projectGallery();return}
  clear();activeProjectId=id
  label(p.name,22f)
  label(t("Changes are saved automatically","تمام تبدیلیاں خودکار طور پر محفوظ ہو جاتی ہیں","सभी बदलाव अपने आप सेव होते हैं"),12f)
  val visible=p.layers.filter{it.visible}
  val canvasView=ProjectCanvasView(this,p.layers,p.canvasColor){updated->runCatching{projectRepo.updateLayers(id,updated)}.onFailure{msg(it.message?:"Could not save layer position")}}
  body.addView(canvasView,LinearLayout.LayoutParams(-1,dp(340)))
  button(t("Canvas background","کینوس کا پس منظر","कैनवास बैकग्राउंड")){
   val labels=listOf(t("Transparent","شفاف","पारदर्शी"),t("White","سفید","सफेद"),t("Black","سیاہ","काला"),t("Light blue","ہلکا نیلا","हल्का नीला"),t("Golden","سنہری","सुनहरा"))
   val colors=listOf(Color.TRANSPARENT,Color.WHITE,Color.BLACK,0xffdceeff.toInt(),0xffffd36b.toInt())
   dialog(t("Canvas background","کینوس کا پس منظر","कैनवास बैकग्राउंड"),labels){choice->
    runCatching{projectRepo.setCanvasColor(id,colors[choice]);canvasView.setCanvasColor(colors[choice])}.onFailure{msg(it.message?:"Could not save canvas background")}
   }
  }
  visible.filter{it.kind==LayerKind.AUDIO}.forEach{layer->button(t("Play project audio","پروجیکٹ کی آواز چلائیں","प्रोजेक्ट ऑडियो चलाएँ")){play(File(layer.source))}}
  button(t("Add text layer","متن کی لیئر شامل کریں","टेक्स्ट लेयर जोड़ें")){addProjectText(id)}
  button(t("Import image or video layer","تصویر یا ویڈیو لیئر شامل کریں","इमेज या वीडियो लेयर आयात करें")){activeProjectId=id;pickProjectMedia()}
  button(t("Add or replace voice audio","آواز شامل یا تبدیل کریں","आवाज़ जोड़ें या बदलें")){activeProjectId=id;pick(2,"*/*")}
  button(t("Layers manager","لیئر مینیجر","लेयर मैनेजर")){layerManager(id)}
  button(t("Undo","واپس کریں","पूर्ववत करें")){projectRepo.undo(id);openProject(id)}
  button(t("Redo","دوبارہ کریں","फिर से करें")){projectRepo.redo(id);openProject(id)}
  button(t("Export project as sticker","پروجیکٹ بطور اسٹیکر محفوظ کریں","प्रोजेक्ट को स्टिकर में निर्यात करें")){exportProject(id,canvasView)}
  button(t("Rename project","پروجیکٹ کا نام بدلیں","प्रोजेक्ट का नाम बदलें")){name{projectRepo.rename(id,it);openProject(id)}}
  button(t("Home","ہوم","होम")){activeProjectId=null;home()}
 }
 fun pickProjectMedia(){
  val intent=Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE)
   .putExtra(Intent.EXTRA_MIME_TYPES,arrayOf("image/*","video/*"))
  startActivityForResult(intent,1)
 }
 fun addImportedAudioToProject(id:String,file:File){
  val media=File(File(File(filesDir,"projects"),id),"media").apply{mkdirs()}
  val token=java.util.UUID.randomUUID().toString()
  val dest=File(media,"voice_"+token+"."+file.extension.ifBlank{"m4a"})
  work({
   try{
    require(media.usableSpace>file.length()+2L*1024*1024){"Not enough free storage for project audio"}
    StorageGuard.copyFile(file,dest,file.length())
    val current=projectRepo.load(id)?:error("Project not found")
    val layers=current.layers.filterNot{it.kind==LayerKind.AUDIO}+
     EditorLayer("audio_"+token,LayerKind.AUDIO,dest.absolutePath)
    projectRepo.updateLayers(id,layers)
    id
   }catch(error:Throwable){
    dest.delete()
    throw error
   }
  }){projectId->openProject(projectId)}
 }
 fun exportProject(id:String,canvasView:ProjectCanvasView){
  val p=projectRepo.load(id)?:return
  val audioLayer=p.layers.lastOrNull{it.kind==LayerKind.AUDIO&&it.visible}
  val imageLayers=p.layers.filter{it.visible&&it.kind!=LayerKind.AUDIO}
  if(imageLayers.isEmpty()){msg("Add an image, video frame or text layer first");return}
  val bitmap=runCatching{canvasView.renderToBitmap(512)}.getOrElse{msg(it.message?:"Could not render project");return}
  work({
   val output=File(cacheDir,"project_"+id+".webp")
   try{
    var quality=90
    do{
     output.outputStream().use{bitmap.compress(Bitmap.CompressFormat.WEBP,quality,it)}
     quality-=10
    }while(output.length()>StickerRules.MAX_STATIC_WEBP_BYTES&&quality>=10)
    require(StickerRules.isValidStickerFile(output,false)){"Project export must be a valid 512 × 512 static WebP under 100 KB"}
   }finally{bitmap.recycle()}
   output.sound().delete()
   if(audioLayer!=null){
    val source=File(audioLayer.source)
    require(source.isFile){"Project audio file is missing"}
    val metadata=MediaMetadataRetriever()
    val duration=try{
     metadata.setDataSource(source.path)
     metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?:0L
    }finally{metadata.release()}
    require(duration>=100L){"Project audio is too short"}
    val clipDuration=duration.coerceAtMost(StickerRules.MAX_SOUND_DURATION_MS)
    audio(source,output.sound(),0,clipDuration.toInt(),0,1f)
    require(StickerRules.isValidSoundFile(output.sound(),clipDuration)){"Generated voice sticker does not meet WhatsApp sound limits"}
   }else output.sound().delete()
   output
  }){file->saveTo(file,"a")}
 }
 fun createProjectFromRendered(rendered:File){
  name{title->
   work({
    val project=projectRepo.create(title)
    try{
     val media=File(File(File(filesDir,"projects"),project.id),"media").apply{mkdirs()}
     require(media.usableSpace>rendered.length()+2L*1024*1024){"Not enough free storage for this project"}
     val image=File(media,"sticker.webp")
     StorageGuard.copyFile(rendered,image,rendered.length())
     val layers=mutableListOf(EditorLayer("rendered",LayerKind.IMAGE,image.absolutePath))
     val sound=rendered.sound()
     if(sound.isFile){
      require(media.usableSpace>sound.length()+2L*1024*1024){"Not enough free storage for project audio"}
      val audioFile=File(media,"voice.opus")
      StorageGuard.copyFile(sound,audioFile,sound.length())
      layers+=EditorLayer("audio",LayerKind.AUDIO,audioFile.absolutePath)
     }
     projectRepo.updateLayers(project.id,layers)
     project.id
    }catch(error:Throwable){
     projectRepo.delete(project.id)
     throw error
    }
   }){projectId->openProject(projectId)}
  }
 }
 fun addImportedLayerToProject(id:String,file:File,video:Boolean){
  val media=File(File(File(filesDir,"projects"),id),"media").apply{mkdirs()}
  val token=java.util.UUID.randomUUID().toString()
  val dest=File(media,"layer_"+token+if(video)".mp4" else ".webp")
  work({
   try{
    require(media.usableSpace>file.length()+2L*1024*1024){"Not enough free storage for this layer"}
    StorageGuard.copyFile(file,dest,file.length())
    val current=projectRepo.load(id)?:error("Project not found")
    val layer=EditorLayer("layer_"+token,if(video)LayerKind.VIDEO_FRAME else LayerKind.IMAGE,dest.absolutePath)
    projectRepo.updateLayers(id,current.layers+layer)
    id
   }catch(error:Throwable){
    dest.delete()
    throw error
   }
  }){projectId->openProject(projectId)}
 }
 fun addProjectText(id:String){
  val input=EditText(this).apply{hint=ui("Enter text or emoji")}
  AlertDialog.Builder(this).setTitle(t("New text layer","نئی ٹیکسٹ لیئر","नई टेक्स्ट लेयर")).setView(input).setNegativeButton(t("Cancel","منسوخ","रद्द करें"),null).setPositiveButton(t("Add","شامل کریں","जोड़ें")){_,_->
   val p=projectRepo.load(id)?:return@setPositiveButton
   if(p.layers.size>=100){msg("A project can contain at most 100 layers");return@setPositiveButton}
   val layer=EditorLayer("text_"+System.currentTimeMillis(),LayerKind.TEXT,"",text=input.text.toString().take(300))
   projectRepo.updateLayers(id,p.layers+layer);openProject(id)
  }.show()
 }
  fun editProjectText(id:String,layer:EditorLayer){
  val fields=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(20),dp(8),dp(20),0)}
  val textInput=EditText(this).apply{setText(layer.text);hint=t("Text or emoji","متن یا ایموجی","टेक्स्ट या इमोजी");minLines=2;maxLines=5}
  val size=EditText(this).apply{hint=t("Text size (%)","متن کا سائز (%)","टेक्स्ट आकार (%)");inputType=8194 or 4096;setText((layer.textSize*100f).toString())}
  val outline=EditText(this).apply{hint=t("Outline width (0–12)","آؤٹ لائن کی موٹائی (0–12)","आउटलाइन मोटाई (0–12)");inputType=8194 or 4096;setText(layer.strokeWidth.toString())}
  val colors=listOf(t("White","سفید","सफेद"),t("Black","سیاہ","काला"),t("Yellow","پیلا","पीला"),t("Red","سرخ","लाल"),t("Blue","نیلا","नीला"),t("Green","سبز","हरा"))
  val colorValues=listOf(Color.WHITE,Color.BLACK,0xffffff00.toInt(),Color.RED,Color.BLUE,Color.GREEN)
  fun selectedColor(value:Int)=colorValues.indexOf(value).coerceAtLeast(0)
  val color=Spinner(this).apply{adapter=ArrayAdapter(this@Studio,android.R.layout.simple_spinner_dropdown_item,colors);setSelection(selectedColor(layer.textColor))}
  val alignments=listOf(t("Left","بائیں","बायाँ"),t("Center","درمیان","बीच"),t("Right","دائیں","दायाँ"))
  val alignment=Spinner(this).apply{adapter=ArrayAdapter(this@Studio,android.R.layout.simple_spinner_dropdown_item,alignments);setSelection(listOf("LEFT","CENTER","RIGHT").indexOf(layer.textAlignment).coerceAtLeast(0))}
  val fonts=listOf("Sans-serif","Serif","Monospace")
  val fontValues=listOf("sans-serif","serif","monospace")
  val font=Spinner(this).apply{adapter=ArrayAdapter(this@Studio,android.R.layout.simple_spinner_dropdown_item,fonts);setSelection(fontValues.indexOf(layer.fontFamily).coerceAtLeast(0))}
  val bold=CheckBox(this).apply{text=t("Bold","موٹا","बोल्ड");isChecked=layer.bold}
  val italic=CheckBox(this).apply{text=t("Italic","ترچھا","इटैलिक");isChecked=layer.italic}
  val shadow=CheckBox(this).apply{text=t("Shadow","سایہ","छाया");isChecked=layer.shadow}
  listOf(textInput,size,outline,color,alignment,font,bold,italic,shadow).forEach{fields.addView(it)}
  AlertDialog.Builder(this).setTitle(t("Text style","متن کا انداز","टेक्स्ट शैली")).setView(fields)
   .setNegativeButton(t("Cancel","منسوخ","रद्द करें"),null)
   .setPositiveButton(t("Save","محفوظ کریں","सेव करें")){_,_->
    val textSize=size.text.toString().toFloatOrNull()
    val stroke=outline.text.toString().toFloatOrNull()
    if(textSize==null||textSize !in 2f..30f||stroke==null||stroke !in 0f..12f){
     msg(t("Text size must be 2–30% and outline 0–12","متن کا سائز 2–30% اور آؤٹ لائن 0–12 رکھیں","टेक्स्ट आकार 2–30% और आउटलाइन 0–12 रखें"))
    }else runCatching{
     val now=projectRepo.load(id)?:error("Project not found")
     projectRepo.updateLayers(id,now.layers.map{current->
      if(current.id==layer.id)current.copy(
       text=textInput.text.toString().take(500),
       textSize=textSize/100f,
       textColor=colorValues[color.selectedItemPosition],
       strokeWidth=stroke,
       strokeColor=Color.BLACK,
       shadow=shadow.isChecked,
       bold=bold.isChecked,
       italic=italic.isChecked,
       fontFamily=fontValues[font.selectedItemPosition],
       textAlignment=listOf("LEFT","CENTER","RIGHT")[alignment.selectedItemPosition]
      )else current
     })
     layerManager(id)
    }.onFailure{msg(it.message?:"Could not save text style")}
   }.show()
 }

 fun layerManager(id:String){
  val p=projectRepo.load(id)?:return
  clear();label("Layers · "+p.name,22f)
  p.layers.forEachIndexed{index,layer->
   label("${index+1}. ${layer.kind} · ${layer.text.ifBlank{File(layer.source).name}}",15f)
   button(if(layer.visible)t("Hide layer","لیئر چھپائیں","लेयर छिपाएँ") else t("Show layer","لیئر دکھائیں","लेयर दिखाएँ")){
    val now=projectRepo.load(id)!!;projectRepo.updateLayers(id,now.layers.map{if(it.id==layer.id)it.copy(visible=!it.visible)else it});layerManager(id)
   }
   button(t("Move up","اوپر منتقل کریں","ऊपर ले जाएँ")){if(index>0){val now=projectRepo.load(id)!!;val list=now.layers.toMutableList();java.util.Collections.swap(list,index,index-1);projectRepo.updateLayers(id,list);layerManager(id)}}
   button(t("Move down","نیچے منتقل کریں","नीचे ले जाएँ")){if(index<p.layers.lastIndex){val now=projectRepo.load(id)!!;val list=now.layers.toMutableList();java.util.Collections.swap(list,index,index+1);projectRepo.updateLayers(id,list);layerManager(id)}}
   button(t("Set position","پوزیشن مقرر کریں","स्थिति सेट करें")){
    if(layer.locked){msg(t("Unlock the layer first","پہلے لیئر ان لاک کریں","पहले लेयर अनलॉक करें"));return@button}
    val fields=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(20),dp(8),dp(20),0)}
    val x=EditText(this).apply{hint=t("X (%)","افقی جگہ (%)","क्षैतिज स्थान (%)");inputType=8194 or 4096;setText((layer.x*100).toString())}
    val y=EditText(this).apply{hint=t("Y (%)","عمودی جگہ (%)","ऊर्ध्वाधर स्थान (%)");inputType=8194 or 4096;setText((layer.y*100).toString())}
    fields.addView(x);fields.addView(y)
    AlertDialog.Builder(this).setTitle(t("Layer position (%)","لیئر کی پوزیشن (%)","लेयर की स्थिति (%)")).setView(fields)
     .setNegativeButton(t("Cancel","منسوخ","रद्द करें"),null)
     .setPositiveButton(t("Save","محفوظ کریں","सेव करें")){_,_->
      val nx=x.text.toString().toFloatOrNull()
      val ny=y.text.toString().toFloatOrNull()
      if(nx==null||ny==null||nx !in -50f..150f||ny !in -50f..150f){msg(t("Enter values from -50 to 150","-50 سے 150 تک عدد درج کریں","-50 से 150 तक मान दर्ज करें"))}
      else runCatching{
       val now=projectRepo.load(id)?:error("Project not found")
       projectRepo.updateLayers(id,now.layers.map{if(it.id==layer.id&&!it.locked)it.copy(x=nx/100f,y=ny/100f)else it})
       layerManager(id)
      }.onFailure{msg(it.message?:"Could not save position")}
     }.show()
   }
   button(t("Set scale and rotation","سائز اور زاویہ مقرر کریں","स्केल और घुमाव सेट करें")){
    if(layer.locked){msg(t("Unlock the layer first","پہلے لیئر ان لاک کریں","पहले लेयर अनलॉक करें"));return@button}
    val fields=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(20),dp(8),dp(20),0)}
    val scale=EditText(this).apply{hint=t("Scale (%)","سائز (%)","स्केल (%)");inputType=8194;setText((layer.scale*100).toString())}
    val angle=EditText(this).apply{hint=t("Rotation (degrees)","زاویہ (ڈگری)","घुमाव (डिग्री)");inputType=8194 or 4096;setText(layer.rotation.toString())}
    fields.addView(scale);fields.addView(angle)
    AlertDialog.Builder(this).setTitle(t("Scale and rotation","سائز اور زاویہ","स्केल और घुमाव")).setView(fields)
     .setNegativeButton(t("Cancel","منسوخ","रद्द करें"),null)
     .setPositiveButton(t("Save","محفوظ کریں","सेव करें")){_,_->
      val ns=scale.text.toString().toFloatOrNull()
      val nr=angle.text.toString().toFloatOrNull()
      if(ns==null||nr==null||ns !in 5f..1000f||nr !in -360f..360f){msg(t("Scale: 5–1000%; rotation: -360–360°","سائز: 5–1000%؛ زاویہ: -360–360°","स्केल: 5–1000%; घुमाव: -360–360°"))}
      else runCatching{
       val now=projectRepo.load(id)?:error("Project not found")
       projectRepo.updateLayers(id,now.layers.map{if(it.id==layer.id&&!it.locked)it.copy(scale=ns/100f,rotation=nr%360f)else it})
       layerManager(id)
      }.onFailure{msg(it.message?:"Could not save transform")}
     }.show()
   }
   button(t("Scale up","سائز بڑھائیں","आकार बढ़ाएँ")){if(layer.locked){msg(t("Unlock the layer first","پہلے لیئر ان لاک کریں","पहले लेयर अनलॉक करें"));return@button};val now=projectRepo.load(id)!!;projectRepo.updateLayers(id,now.layers.map{if(it.id==layer.id)it.copy(scale=(it.scale*1.15f).coerceAtMost(10f))else it});layerManager(id)}
   button(t("Scale down","سائز کم کریں","आकार घटाएँ")){if(layer.locked){msg(t("Unlock the layer first","پہلے لیئر ان لاک کریں","पहले लेयर अनलॉक करें"));return@button};val now=projectRepo.load(id)!!;projectRepo.updateLayers(id,now.layers.map{if(it.id==layer.id)it.copy(scale=(it.scale/1.15f).coerceAtLeast(.05f))else it});layerManager(id)}
   button(t("Rotate 15°","15° گھمائیں","15° घुमाएँ")){if(layer.locked){msg(t("Unlock the layer first","پہلے لیئر ان لاک کریں","पहले लेयर अनलॉक करें"));return@button};val now=projectRepo.load(id)!!;projectRepo.updateLayers(id,now.layers.map{if(it.id==layer.id)it.copy(rotation=(it.rotation+15f)%360f)else it});layerManager(id)}
   button(t("Reset transform","اصل پوزیشن بحال کریں","ट्रांसफ़ॉर्म रीसेट करें")){if(layer.locked){msg(t("Unlock the layer first","پہلے لیئر ان لاک کریں","पहले लेयर अनलॉक करें"));return@button};val now=projectRepo.load(id)!!;projectRepo.updateLayers(id,now.layers.map{if(it.id==layer.id)it.copy(x=.5f,y=.5f,scale=1f,rotation=0f)else it});layerManager(id)}
   button(if(layer.locked)t("Unlock layer","لیئر ان لاک کریں","लेयर अनलॉक करें") else t("Lock layer","لیئر لاک کریں","लेयर लॉक करें")){val now=projectRepo.load(id)!!;projectRepo.updateLayers(id,now.layers.map{if(it.id==layer.id)it.copy(locked=!it.locked)else it});layerManager(id)}
   if(layer.kind==LayerKind.TEXT)button(t("Edit text and style","متن اور انداز تبدیل کریں","टेक्स्ट और शैली बदलें")){editProjectText(id,layer)}
   button(t("Duplicate layer","لیئر کی نقل بنائیں","लेयर की प्रतिलिपि बनाएँ")){
    val now=projectRepo.load(id)?:return@button
    if(now.layers.size>=100){msg(t("Layer limit reached","لیئر کی حد پوری ہو گئی","लेयर सीमा पूरी हो गई"));return@button}
    val indexNow=now.layers.indexOfFirst{it.id==layer.id}
    if(indexNow<0)return@button
    val list=now.layers.toMutableList()
    list.add(indexNow+1,list[indexNow].copy(id="layer_"+java.util.UUID.randomUUID().toString(),locked=false))
    projectRepo.updateLayers(id,list);layerManager(id)
   }
   button(t("Delete layer","لیئر حذف کریں","लेयर हटाएँ")){confirm{val now=projectRepo.load(id)!!;projectRepo.updateLayers(id,now.layers.filterNot{it.id==layer.id});layerManager(id)}}
  }
  button(t("Add text layer","متن کی لیئر شامل کریں","टेक्स्ट लेयर जोड़ें")){addProjectText(id)}
  button(t("Undo","واپس کریں","पूर्ववत करें")){projectRepo.undo(id);layerManager(id)}
  button(t("Redo","دوبارہ کریں","फिर से करें")){projectRepo.redo(id);layerManager(id)}
  button(t("Back to project","پروجیکٹ پر واپس جائیں","प्रोजेक्ट पर वापस जाएँ")){openProject(id)}
 }

 fun pack(d:File){
  clear();label(File(d,"title").readText(),22f)
  if(d.items().size<3)label(t("Save at least 3 stickers to export","ایکسپورٹ کے لیے کم از کم 3 اسٹیکرز محفوظ کریں","निर्यात के लिए कम से कम 3 स्टिकर सेव करें")) else for(pkg in listOf("com.whatsapp","com.whatsapp.w4b")){
   button(if(pkg.endsWith("w4b"))t("Add to WhatsApp Business","واٹس ایپ بزنس میں شامل کریں","WhatsApp Business में जोड़ें") else t("Add to WhatsApp","واٹس ایپ میں شامل کریں","WhatsApp में जोड़ें")){
    try {
    startActivity(Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK").setPackage(pkg).putExtra("sticker_pack_id",d.name).putExtra("sticker_pack_name",File(d,"title").readText()).putExtra("sticker_pack_authority",packageName+".packs"))
    } catch (e:ActivityNotFoundException) {
     msg(t("Compatible WhatsApp app is not installed","مطابقت رکھنے والی واٹس ایپ انسٹال نہیں ہے","संगत WhatsApp ऐप इंस्टॉल नहीं है"))
    } catch (e:SecurityException) {
     msg(t("WhatsApp could not open this sticker pack","واٹس ایپ یہ اسٹیکر پیک نہیں کھول سکی","WhatsApp इस स्टिकर पैक को नहीं खोल सका"))
    }
   }
  }
  button(t("Add another sticker","مزید اسٹیکر شامل کریں","एक और स्टिकर जोड़ें")){pendingPackId=d.name;pick(1,if(d.name.startsWith("v"))"video/*" else "image/*")}
  button(t("Stop audio playback","آواز بند کریں","ऑडियो बंद करें")){stopAudio()}
  button(t("Rename","نام تبدیل کریں","नाम बदलें")){name{File(d,"title").writeText(it);pack(d)}}
  d.items().forEach{f->
   val iv=ImageView(this);body.addView(iv,-1,dp(156));show(iv,f)
   button(t("Sticker details · Emoji and description","اسٹیکر کی تفصیلات · ایموجی اور وضاحت","स्टिकर विवरण · इमोजी और वर्णन")){editStickerMetadata(d,f)}
   button(t("Save to gallery","گیلری میں محفوظ کریں","गैलरी में सेव करें")){exportStickerToGallery(f,false)}
   button(t("Share sticker image","اسٹیکر شیئر کریں","स्टिकर साझा करें")){exportStickerToGallery(f,true)}
   button(t("Play sound","آواز چلائیں","आवाज़ चलाएँ")){play(f.sound())}
   button(t("Edit a copy","نقل میں ترمیم کریں","प्रतिलिपि संपादित करें")){src=f;snd=f.sound().takeIf{it.exists()};edit()}
   button(t("Delete","حذف کریں","हटाएँ")){confirm{f.delete();f.sound().delete();StickerMetadataStore.delete(f);File(d,"title").setLastModified(System.currentTimeMillis());pack(d)}}
  }
  button(t("Delete pack","پیک حذف کریں","पैक हटाएँ")){confirm{d.deleteRecursively();home()}}
  button(t("Home","ہوم","होम")){home()}
 }
 fun editStickerMetadata(dir:File,sticker:File){
  val current=StickerMetadataStore.read(sticker)
  val fields=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(20),dp(8),dp(20),0)}
  val emoji=EditText(this).apply{hint=t("Emoji (for example 😊🔥)","ایموجی (مثلاً 😊🔥)","इमोजी (उदाहरण 😊🔥)");setText(current.emoji);maxLines=1}
  val description=EditText(this).apply{hint=t("Accessibility description","رسائی کی وضاحت","सुलभता विवरण");setText(current.accessibilityText);maxLines=2}
  fields.addView(emoji);fields.addView(description)
  AlertDialog.Builder(this).setTitle(ui("Sticker details")).setView(fields)
   .setNegativeButton(ui("Cancel"),null)
   .setPositiveButton(ui("Save")){_,_->runCatching{
    StickerMetadataStore.write(sticker,StickerMetadata(emoji.text.toString(),description.text.toString()))
    File(dir,"title").setLastModified(System.currentTimeMillis())
    pack(dir)
   }.onFailure{msg(it.message?:"Could not save sticker details")}}
   .show()
 }
 fun exportStickerToGallery(sticker:File,share:Boolean){
  if(!sticker.isFile){msg("Sticker file is missing");return}
  work({
   val values=android.content.ContentValues().apply{
    put(MediaStore.MediaColumns.DISPLAY_NAME,sticker.name)
    put(MediaStore.MediaColumns.MIME_TYPE,"image/webp")
    put(MediaStore.MediaColumns.RELATIVE_PATH,android.os.Environment.DIRECTORY_PICTURES+"/SoundSticker Pro")
    put(MediaStore.MediaColumns.IS_PENDING,1)
   }
   val uri=contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values)
    ?:error("Could not create a gallery item")
   try{
    val output=contentResolver.openOutputStream(uri,"w")?:error("Could not write gallery item")
    sticker.inputStream().use{input->output.use{input.copyTo(it)}}
    val ready=android.content.ContentValues().apply{put(MediaStore.MediaColumns.IS_PENDING,0)}
    contentResolver.update(uri,ready,null,null)
    uri
   }catch(error:Throwable){contentResolver.delete(uri,null,null);throw error}
  }){uri->
   if(share){
    val intent=Intent(Intent.ACTION_SEND).apply{
     type="image/webp"
     putExtra(Intent.EXTRA_STREAM,uri)
     clipData=ClipData.newUri(contentResolver,"SoundSticker Pro sticker",uri)
     addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    startActivity(Intent.createChooser(intent,"Share sticker"))
   }else msg("Saved to Pictures/SoundSticker Pro")
  }
 }
 fun confirm(f:()->Unit){AlertDialog.Builder(this).setMessage(ui("Delete permanently?")).setNegativeButton(ui("Cancel"),null).setPositiveButton(ui("Delete")){_,_->f()}.show()}
 fun name(f:(String)->Unit){
  val input=EditText(this)
  AlertDialog.Builder(this).setTitle(ui("Pack name")).setView(input).setPositiveButton(ui("Save")){_,_->input.text.toString().trim().take(100).ifBlank{t("My stickers","میرے اسٹیکرز","मेरे स्टिकर")}.let(f)}.show()
 }
 fun show(iv:ImageView,f:File){
  val drawable=ImageDecoder.decodeDrawable(ImageDecoder.createSource(f))
  iv.setImageDrawable(drawable);(drawable as? Animatable)?.start()
 }
 fun play(f:File){
  if(!f.isFile){msg("No audio");return}
  stopAudio()
  val next=MediaPlayer()
  player=next
  next.setOnPreparedListener{prepared->
   if(player===prepared&&!isFinishing){
    runCatching{prepared.start()}.onFailure{
     if(player===prepared)player=null
     runCatching{prepared.reset()}
     runCatching{prepared.release()}
     msg(it.message?:"Could not play audio")
    }
   }else runCatching{prepared.release()}
  }
  next.setOnCompletionListener{completed->
   if(player===completed)player=null
   runCatching{completed.release()}
  }
  next.setOnErrorListener{failed,_,_->
   if(player===failed)player=null
   runCatching{failed.reset()}
   runCatching{failed.release()}
   msg("Could not play audio")
   true
  }
  runCatching{
   next.setDataSource(f.path)
   next.prepareAsync()
  }.onFailure{
   if(player===next)player=null
   runCatching{next.reset()}
   runCatching{next.release()}
   msg(it.message?.takeIf{message->message.isNotBlank()}?:"Could not play audio")
  }
 }
 fun pick(code:Int,type:String)=startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType(type).addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_MIME_TYPES,if(code==2)arrayOf("audio/*","video/*") else arrayOf(type)),code)
 override fun onActivityResult(code:Int,result:Int,data:Intent?){
  super.onActivityResult(code,result,data)
  if(result!=RESULT_OK){if(code==1)pendingPackId=null;return}
  if(code==3){importStickerBatch(data);return}
  if(code !in 1..2)return
  val uri=data?.data?:return
  if(uri.scheme!="content" && uri.scheme!="file"){msg("Unsupported media source");return}
  val mime=contentResolver.getType(uri).orEmpty()
  val video=mime.startsWith("video/") || uri.lastPathSegment.orEmpty().substringAfterLast(".", "").lowercase() in setOf("mp4","mov","mkv","webm","3gp")
  val limit=when {
   code==2 -> 32L*1024*1024
   video -> 512L*1024*1024
   else -> 64L*1024*1024
  }
  work({
   val f=File(cacheDir,if(code==2)"audio" else if(video)"clip" else "photo")
   val input=contentResolver.openInputStream(uri)?:error("Cannot open selected media")
   input.use { stream -> StorageGuard.copy(stream,f,limit) }
   f
  }){f->if(code==1){src=f;snd=if(video)f else null;if(activeProjectId!=null)addImportedLayerToProject(activeProjectId!!,f,video) else edit()}else{if(activeProjectId!=null)addImportedAudioToProject(activeProjectId!!,f) else {snd=f;msg("Sound attached")}}}
 }
 fun pickBatch(){
  val intent=Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true)
  startActivityForResult(intent,3)
 }
 fun importStickerBatch(data:Intent?){
  val uris=mutableListOf<Uri>()
  data?.clipData?.let{clip->for(i in 0 until clip.itemCount)clip.getItemAt(i).uri?.let(uris::add)}
  data?.data?.let{if(uris.isEmpty())uris.add(it)}
  if(uris.size !in 3..30){msg("Select between 3 and 30 images");return}
  name{title->
   work({
    val dir=File(filesDir,"a"+System.currentTimeMillis())
    check(dir.mkdirs()){"Could not create sticker pack"}
    try{
     var tray:Bitmap?=null
     uris.forEachIndexed{index,uri->
      ProcessingCancellation.ensureActive()
      val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
      contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,bounds)}
      require(bounds.outWidth in 1..1024&&bounds.outHeight in 1..1024){"Image dimensions must not exceed 1024 × 1024"}
      val bitmap=contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it)}?:error("Could not decode image "+(index+1))
      try{
       require(bitmap.width>0&&bitmap.height>0){"Invalid sticker image"}
       val scaled=Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888)
       val canvas=Canvas(scaled);canvas.drawColor(Color.TRANSPARENT)
       val factor=500f/maxOf(bitmap.width,bitmap.height)
       val matrix=Matrix().apply{postScale(factor,factor);postTranslate((512-bitmap.width*factor)/2f,(512-bitmap.height*factor)/2f)}
       canvas.drawBitmap(bitmap,matrix,Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
       val output=File(dir,String.format(java.util.Locale.US,"%02d.webp",index+1))
       var quality=90
       do{output.outputStream().use{scaled.compress(Bitmap.CompressFormat.WEBP,quality,it)};quality-=10}while(output.length()>100000&&quality>=10)
       require(StickerRules.isValidStickerFile(output,false)){"Image "+(index+1)+" must be a valid 512 × 512 static WebP under 100 KB"}
       if(index==0)tray=Bitmap.createScaledBitmap(scaled,96,96,true)
       scaled.recycle()
      }finally{bitmap.recycle()}
     }
     File(dir,"title").writeText(title)
     File(dir,"tray.png").outputStream().use{tray!!.compress(Bitmap.CompressFormat.PNG,100,it)}
     dir
    }catch(e:Throwable){dir.deleteRecursively();throw e}
   }){dir->pack(dir)}
  }
 }
 fun <T> work(task:()->T,finish:(T)->Unit){
  if(busy)return
  busy=true
  val status=TextView(this).apply{
   text=t("Working on your media. You can cancel safely.","میڈیا پر کام جاری ہے۔ آپ اسے محفوظ طریقے سے منسوخ کر سکتے ہیں۔","मीडिया पर काम जारी है। आप इसे सुरक्षित रूप से रद्द कर सकते हैं।")
   textSize=15f
   setPadding(dp(20),dp(12),dp(20),dp(8))
   contentDescription=text
  }
  val progress=ProgressBar(this).apply{
   isIndeterminate=true
   contentDescription=t("Processing progress","پروسیسنگ جاری ہے","प्रोसेसिंग जारी है")
  }
  val content=LinearLayout(this).apply{
   orientation=LinearLayout.VERTICAL
   setPadding(dp(12),dp(8),dp(12),dp(8))
   addView(progress,LinearLayout.LayoutParams(-1,dp(44)))
   addView(status,LinearLayout.LayoutParams(-1,-2))
  }
  val dialog=AlertDialog.Builder(this)
   .setTitle(t("Processing","پروسیسنگ","प्रोसेसिंग"))
   .setView(content)
   .setNegativeButton(t("Cancel","منسوخ کریں","रद्द करें"),null)
   .create()
  dialog.setCancelable(false)
  dialog.setCanceledOnTouchOutside(false)
  dialog.setOnShowListener{
   dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener{button->
    val worker=workerThread
    if(worker!=null&&worker.isAlive){
     status.text=t("Cancelling safely…","محفوظ طریقے سے منسوخ کیا جا رہا ہے…","सुरक्षित रूप से रद्द किया जा रहा है…")
     button.isEnabled=false
     worker.interrupt()
    }
   }
  }
  processingDialog=dialog
  lateinit var worker:Thread
  worker=Thread({
   val outcome=runCatching{
    ProcessingCancellation.ensureActive()
    task()
   }
   val completedWorker=Thread.currentThread()
   runOnUiThread{
    if(workerThread===completedWorker)workerThread=null
    busy=false
    if(processingDialog===dialog)processingDialog=null
    if(dialog.isShowing)dialog.dismiss()
    if(isDestroyed||isFinishing)return@runOnUiThread
    val error=outcome.exceptionOrNull()
    if(error is InterruptedException || completedWorker.isInterrupted){
     msg(t("Processing cancelled.","پروسیسنگ منسوخ کر دی گئی۔","प्रोसेसिंग रद्द कर दी गई।"))
    }else{
     outcome.onSuccess{result->
      runCatching{finish(result)}.onFailure{failure->msg(failure.message?:failure.toString())}
     }.onFailure{failure->msg(failure.message?:failure.toString())}
    }
   }
  },"SoundStickerProWorker")
  workerThread=worker
  dialog.show()
  worker.start()
 }
 fun slider(title:String,maxVal:Int,initial:Int):SeekBar{
  val l=label("$title  $initial")
  return SeekBar(this).apply{max=maxVal;progress=initial;body.addView(this);setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
   override fun onProgressChanged(b:SeekBar,v:Int,user:Boolean){l.text="$title  $v"}
   override fun onStartTrackingTouch(b:SeekBar){}
   override fun onStopTrackingTouch(b:SeekBar){}
  })}
 }
 fun edit(){
  clear()
  val f=src!!
  val video=f.name=="clip"
  val iv=ImageView(this);preview=iv;body.addView(iv,-1,dp(220))
  var duration=10000
  var animated=false
  var animationDuration=0
  if(video){
   val m=MediaMetadataRetriever()
   try{m.setDataSource(f.path);duration=m.extractMetadata(9)!!.toInt();iv.setImageBitmap(m.getScaledFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,512,512))}finally{m.release()}
  }else{
   val webpInfo=StickerAssetInspector.inspectWebp(f)
   val drawable=ImageDecoder.decodeDrawable(ImageDecoder.createSource(f)){decoder,info,_->if(info.size.width>1024||info.size.height>1024)decoder.setTargetSampleSize(maxOf(info.size.width,info.size.height)/512)}
   animated=webpInfo?.animated==true
   if(drawable is AnimatedImageDrawable && !animated){
    drawable.stop()
    error("Animated images must be imported as a valid animated WebP sticker")
   }
   if(animated){
    val info=webpInfo?:error("This animated WebP is malformed or exceeds the supported limits")
    require(info.width==512&&info.height==512){"Animated sticker must be valid 512 × 512 WebP"}
    require(drawable is AnimatedImageDrawable){"This device cannot preview this animated WebP safely. The original file has not been changed."}
    animationDuration=info.durationMs.toInt()
   }
   iv.setImageDrawable(drawable)
   (drawable as? Animatable)?.start()
  }
  // Imported animations expose only controls that are applied to every decoded frame.
  val start=if(video)slider("Video start (ms)",duration,0) else null
  val length=if(video)slider("Length (ms)",duration,minOf(duration,3000)) else null
  val zoom=slider("Zoom %",300,100)
  val x=slider("Horizontal",200,100)
  val y=slider("Vertical",200,100)
  val rotation=slider("Rotation",360,0)
  val caption=EditText(this).apply{hint=t("Caption or emoji","کیپشن یا ایموجی","कैप्शन या इमोजी");body.addView(this)}
  if(animated)label(t("Visual edits are applied to every animation frame.","تصویری تبدیلیاں اینیمیشن کے ہر فریم پر لاگو ہوں گی۔","विज़ुअल बदलाव एनिमेशन के हर फ़्रेम पर लागू होंगे।"))
  val offset=slider("Audio start (ms)",120000,0)
  val gain=slider("Volume %",200,100)
  val effects=Spinner(this).apply{adapter=ArrayAdapter(this@Studio,android.R.layout.simple_spinner_dropdown_item,listOf("Original","Echo","Deep","Chipmunk","Robot"));body.addView(this)}
  button("Import audio or video sound"){pick(2,"*/*")}
  button("Mute"){snd=null;msg("Muted")}
  val record=button("Record voice"){}
  record.setOnClickListener{
   if(busy)return@setOnClickListener
   if(recorder!=null){stopRecording();record.text=ui("Record voice")}
   else if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED)requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO),4)
   else{
    val file=File(cacheDir,"voice.m4a")
    val next=MediaRecorder()
    try{
     next.setAudioSource(MediaRecorder.AudioSource.MIC)
     next.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
     next.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
     next.setOutputFile(file.path)
     next.setMaxDuration(10000)
     next.setOnInfoListener{_,_,_->stopRecording();record.text=ui("Record voice")}
     recorder=next
     next.prepare()
     next.start()
     record.text=ui("Stop recording")
    }catch(error:Throwable){
     if(recorder===next)recorder=null
     runCatching{next.reset()}
     runCatching{next.release()}
     file.delete()
     msg(error.message?.takeIf{it.isNotBlank()}?:"Could not start recording")
    }
   }
  }
  fun render(save:Boolean,asProject:Boolean=false){
   stopRecording()
   val sound=snd
   val from=start?.progress?:0
   val ms=if(animated)animationDuration.coerceIn(1,10000) else minOf(length?.progress?:3000,if(video)duration-from else 10000)
   require(ms>=100){"Select a longer segment"}
   val z=(zoom?.progress?:100).coerceAtLeast(1)/100f
   val dx=x?.progress?:100;val dy=y?.progress?:100;val angle=(rotation?.progress?:0).toFloat()
   val text=caption?.text?.toString().orEmpty();val off=offset.progress+if(video&&sound==f)from else 0
   val volume=gain.progress/100f;val fx=effects.selectedItemPosition
   work({
    val out=File(cacheDir,"preview.webp");out.sound().delete()
    fun draw(b:Bitmap):Bitmap{
     val result=Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888)
     val c=Canvas(result);val scale=500f/maxOf(b.width,b.height)*z
     c.save();c.translate(256f+(dx-100)*2.56f,256f+(dy-100)*2.56f);c.rotate(angle);c.scale(scale,scale)
     c.drawBitmap(b,-b.width/2f,-b.height/2f,Paint(3));c.restore();b.recycle()
     val paint=Paint(1).apply{textAlign=Paint.Align.CENTER;textSize=48f;color=Color.BLACK;strokeWidth=6f;style=Paint.Style.STROKE}
     c.drawText(text,256f,456f,paint);paint.style=Paint.Style.FILL;paint.color=Color.WHITE;c.drawText(text,256f,456f,paint)
     return result
    }
    if(video){
     val m=MediaMetadataRetriever()
     try{m.setDataSource(f.path);out.writeBytes(animate(ms){i->draw(m.getScaledFrameAtTime((from+i)*1000L,MediaMetadataRetriever.OPTION_CLOSEST,512,512)!!)})}finally{m.release()}
    }else if(animated){
     AnimatedWebpFrameSequence(f).use{sequence->
      val durations=sequence.document.frames.map{it.durationMs}
      val frameStarts=durations.runningFold(0){time,duration->time+duration}.dropLast(1)
      out.writeBytes(animateFrameSequence(durations){index->
       draw(sequence.frameAt(frameStarts[index]))
      })
     }
     require(StickerRules.isValidStickerFile(out,true)){"Edited animation does not meet WhatsApp WebP limits"}
    }else{
     val bmp=draw(ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)){d,info,_->d.allocator=ImageDecoder.ALLOCATOR_SOFTWARE;d.setTargetSampleSize((maxOf(info.size.width,info.size.height)/768).coerceAtLeast(1))})
     for(q in 90 downTo 10 step 10){out.writeBytes(bmp.webp(q));if(out.length()<=100000)break}
     require(out.length()<=100000)
    }
    if(sound!=null)audio(sound,out.sound(),off,ms,fx,volume)
    out
   }){out->show(iv,out);if(out.sound().exists())play(out.sound());if(asProject)createProjectFromRendered(out) else if(save)saveTo(out,if(video||animated)"v" else "a")}
  }
  if(animated)label(t("This animation can be visually edited without flattening it.","اس اینیمیشن میں ترمیم کرتے وقت اسے ایک تصویر میں تبدیل نہیں کیا جائے گا۔","इस एनिमेशन को एक ही तस्वीर में बदले बिना एडिट किया जा सकता है।"))
  button(t("Preview","پیش منظر","पूर्वावलोकन")){render(false)}
  button(t("Save to pack","پیک میں محفوظ کریں","पैक में सहेजें")){render(true)}
  button("Save edited result as project"){render(false,true)}
  button("Home"){stopRecording();home()}
 }
 fun saveTo(out:File,kind:String){
  fun save(d:File,title:String){
   val animated=kind=="v"
   require(StickerRules.isValidPackIdentifier(d.name)){"Invalid sticker pack identifier"}
   require(d.items().size<StickerRules.MAX_STICKERS_PER_PACK){"This sticker pack already contains 30 stickers"}
   require(StickerRules.isValidStickerFile(out,animated)){"Sticker output has an invalid type, canvas size or file size"}
   require(d.items().all{StickerRules.isValidStickerFile(it,animated)}){"A pack cannot mix static and animated stickers"}
   d.mkdirs()
   val dest=File(d,System.currentTimeMillis().toString()+".webp")
   try{
    StorageGuard.copyFile(out,dest,if(animated)StickerRules.MAX_ANIMATED_WEBP_BYTES else StickerRules.MAX_STATIC_WEBP_BYTES)
    if(out.sound().isFile){
     StorageGuard.copyFile(out.sound(),dest.sound(),StickerRules.MAX_SOUND_BYTES)
     val soundDuration=StickerAssetInspector.opusDurationMs(dest.sound())?:error("Sticker sound is not a valid Ogg Opus file")
     require(StickerRules.isValidSoundFile(dest.sound(),soundDuration)){"Sticker sound exceeds WhatsApp limits"}
    }
    val original=ImageDecoder.decodeBitmap(ImageDecoder.createSource(dest)){decoder,_,_->decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE}
    val tray=Bitmap.createScaledBitmap(original,StickerRules.TRAY_ICON_SIZE,StickerRules.TRAY_ICON_SIZE,true)
    if(tray!==original)original.recycle()
    File(d,"tray.png").outputStream().use{tray.compress(Bitmap.CompressFormat.PNG,100,it)}
    tray.recycle()
    require(File(d,"tray.png").length()<=StickerRules.MAX_TRAY_ICON_BYTES){"Tray icon must be at most 50 KB"}
    File(d,"title").writeText(title.take(128))
    File(d,"title").setLastModified(System.currentTimeMillis())
    pack(d)
   }catch(error:Throwable){
    dest.delete();dest.sound().delete();throw error
   }
  }
  val list=dirs().filter{it.name.startsWith(kind)&&it.items().size<30}
  val requested=pendingPackId
  if(requested!=null){
   pendingPackId=null
   val target=list.firstOrNull{it.name==requested}
   if(target!=null){
    save(target,File(target,"title").readText())
    return
   }
   msg("The selected pack is full or does not match this sticker type. Choose another pack.")
  }
  dialog("Save to",list.map{File(it,"title").readText()}+"New pack"){i->
   if(i==list.size){if(dirs().size>=StickerRules.MAX_PACKS)msg("10 pack limit")else name{save(File(filesDir,kind+System.currentTimeMillis()),it)}}
   else save(list[i],File(list[i],"title").readText())
  }
 }
 fun stopRecording(){
  val active=recorder?:return
  recorder=null
  val output=File(cacheDir,"voice.m4a")
  val stopped=runCatching{active.stop();true}.getOrDefault(false)
  runCatching{active.reset()}
  runCatching{active.release()}
  if(stopped&&output.isFile&&output.length()>=512L){
   snd=output
  }else{
   output.delete()
   if(!isFinishing)msg("Recording too short")
  }
 }
 override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray){
  super.onRequestPermissionsResult(requestCode,permissions,grantResults)
  if(requestCode==4){
   if(grantResults.firstOrNull()==android.content.pm.PackageManager.PERMISSION_GRANTED)msg("Microphone ready. Tap Record voice again.")
   else msg("Microphone permission is needed only to record your voice.")
  }
 }
 override fun onStop(){
  stopRecording()
  stopAudio()
  (preview?.drawable as? Animatable)?.stop()
  super.onStop()
 }
 override fun onDestroy(){
  stopRecording()
  stopAudio()
  (preview?.drawable as? Animatable)?.stop()
  workerThread?.interrupt()
  processingDialog?.let{if(it.isShowing)it.dismiss()}
  processingDialog=null
  super.onDestroy()
 }
 override fun onBackPressed(){if(!busy){stopRecording();if(src!=null||body.getChildAt(0) !is ImageView)home()else finish()}}
}
