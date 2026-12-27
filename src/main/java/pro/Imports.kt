package pro

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.media.*
import android.net.Uri
import com.soundsticker.studio.R.string as S
import java.io.File

fun Studio.pick(code: Int, vararg types: String) {
    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        type = types.singleOrNull() ?: "*/*"
        addCategory(Intent.CATEGORY_OPENABLE)
        putExtra(Intent.EXTRA_MIME_TYPES,types)
        putExtra(Intent.EXTRA_ALLOW_MULTIPLE,code == 3 || code == 5)
    },code)
}

class MixedBatch : IllegalArgumentException()

// Decode outside the provider lock. Publish only after every selection validates.
fun importBatch(root: File, cache: File, autoPackName: String, description: String, count: Int,
                copy: (Int,File) -> Unit): List<File> {
    require(StickerRules.isValidPackSize(count))
    val prepared = java.nio.file.Files.createTempDirectory(cache.toPath(),"batch-").toFile()
    try {
        val source = prepared.child("source")
        var animated = false
        repeat(count) { i ->
            checkpoint()
            copy(i,source)
            val motion = animation(source)
            if (i == 0) animated = motion != null
            if (animated != (motion != null)) throw MixedBatch()
            val layer = EditorLayer("batch",if (animated) LayerKind.STICKER else LayerKind.IMAGE,
                source.path,fit=Fit.FIT,length=motion?.duration ?: 0)
            val file = prepared.child((100+i).toString()+".webp")
            val bytes = exportImage(listOf(layer))
            if (!StorageGuard.hasSpace(prepared.usableSpace,bytes.size.toLong())) throw StorageFull()
            file.atomic { it.write(bytes) }
            StickerMetadataStore.write(file,StickerMetadata(accessibilityText=description))
            validateSticker(file,animated)
            check(source.delete())
        }
        val preparedStickers = checkNotNull(prepared.listFiles())
            .filter { it.isFile && it.extension.equals("webp",true) }
            .sortedBy { it.name }
        require(preparedStickers.size == count)
        return synchronized(PackStore) {
            val created = mutableListOf<File>()
            try {
                for (group in preparedStickers.chunked(StickerRules.MIN_STICKERS_PER_PACK)) {
                    if (PackStore.list(root).size >= StickerRules.MAX_PACKS) throw PackLimitReached()
                    val prefix = if (animated) "v" else "a"
                    val id = PackNaming.nextId(root,prefix)
                    val title = PackNaming.nextTitle(root,autoPackName)
                    val pack = PackStore.edit(root,id,title) { stage ->
                        group.forEach { file ->
                            checkpoint()
                            StorageGuard.copyFile(file,stage.child(file.name),StickerRules.MAX_ANIMATED_WEBP_BYTES)
                        }
                        stage.refreshTray()
                    }
                    created += pack
                }
                created.toList()
            } catch (failure: Throwable) {
                created.asReversed().forEach { runCatching { PackStore.delete(it) } }
                throw failure
            }
        }
    } finally { prepared.deleteRecursively() }
}

fun Studio.receive(code: Int, data: Intent) {
    if (code == 5) {
        val clip = data.clipData
        val uris = if (clip != null) List(clip.itemCount) { clip.getItemAt(it).uri } else listOfNotNull(data.data)
        if (uris.isEmpty() || uris.size > 3 || uris.any { it.scheme != "content" }) { msg(S.batch_limit); return }
        work({
            val created = mutableListOf<String>()
            try {
                uris.forEachIndexed { index, uri ->
                    checkpoint()
                    val p = importProject(null,s(S.video_to_stickers)+" "+(index+1),video=true) {
                        copyUri(uri,it,StickerRules.MAX_VIDEO_BYTES)
                    }
                    created += p.id
                }
                created
            } catch (failure: Throwable) {
                created.forEach { runCatching { repo.delete(it) } }
                throw failure
            }
        },{ if (it is IllegalArgumentException || it is IllegalStateException) msg(S.unsupported) else report(it) }) { ids ->
            videoQueue = ids
            videoEditor(ids.first())
        }
        return
    }
    if (code == 3) {
        val clip = data.clipData
        if (clip == null || !StickerRules.isValidPackSize(clip.itemCount)) { msg(S.select_batch); return }
        val uris = List(clip.itemCount) { clip.getItemAt(it).uri }.filterNotNull()
        if (uris.size != clip.itemCount || uris.any { it.scheme != "content" }) { msg(S.select_batch); return }
        work({
            importBatch(filesDir,cacheDir,s(S.auto_pack_name),s(S.sticker),uris.size) { index,temp ->
                copyUri(uris[index],temp,StickerRules.MAX_IMAGE_BYTES)
            }
        },{ if (it is MixedBatch) msg(S.select_batch) else report(it) }) { myStickers() }
        return
    }
    val uri = data.data ?: data.clipData?.takeIf { it.itemCount == 1 }?.getItemAt(0)?.uri
    if (uri == null) { msg(S.unsupported); return }
    val id = projectId
    val destination = packId
    val replace = if (code == 4) selected else null
    if (code == 4 && (replace == null || id == null)) { msg(S.unsupported); return }
    work({
        val video = contentResolver.getType(uri)?.startsWith("video/") == true ||
            uri.lastPathSegment.orEmpty().substringAfterLast('.').lowercase() in setOf("mp4","mov","mkv","webm","3gp")
        val sound = code == 2 || code == 4
        val limit = when {
            video -> StickerRules.MAX_VIDEO_BYTES
            sound -> StickerRules.MAX_AUDIO_BYTES
            else -> StickerRules.MAX_IMAGE_BYTES
        }
        importProject(id,s(S.untitled),destination.orEmpty(),video=video,audio=sound,replace=replace) {
            copyUri(uri,it,limit)
        }
    },{ if (it is IllegalArgumentException || it is IllegalStateException) msg(S.unsupported) else report(it) }) {
        openProject(it.id)
    }
}

private fun Studio.copyUri(uri: Uri, dest: File, limit: Long) {
    require(uri.scheme == "content")
    val stream = contentResolver.openInputStream(uri) ?: throw UnsupportedMedia()
    stream.use { it.copyLimited(dest,limit) }
}

fun Studio.importProject(id: String?, title: String, pack: String = "", original: String = "",
                         meta: StickerMetadata = StickerMetadata(accessibilityText=s(S.sticker)),
                         video: Boolean = false, audio: Boolean = false, replace: String? = null,
                         voice: File? = null, write: (File) -> Unit): EditorProject {
    val p = if (id == null) repo.create(title,pack=pack,original=original,metadata=meta) else checkNotNull(repo.load(id))
    val added = mutableListOf<File>()
    try {
        fun asset() = repo.media(p.id).child("asset-"+newId()).also(added::add)
        val file = asset()
        write(file)
        val key = newId()
        fun audioLayer(source: File,linked: String = ""): EditorLayer {
            val length = minOf(StickerRules.MAX_CLIP_MS,audioLength(source))
            if (length < 100) throw InvalidSound()
            return EditorLayer(newId(),LayerKind.AUDIO,source.path,length=length,linked=linked)
        }
        val layers = p.layers.toMutableList()
        when {
            audio -> {
                val next = audioLayer(file)
                if (replace != null) {
                    val i = layers.indexOfFirst { it.id == replace && it.kind == LayerKind.AUDIO && !it.locked }
                    require(i >= 0)
                    layers[i] = next.copy(id=replace,name=layers[i].name)
                } else layers += next
            }
            video -> Video(file).use { clip ->
                clip.frame(0).recycle()
                val still = pack.startsWith("a")
                layers += EditorLayer(key,LayerKind.VIDEO_FRAME,file.path,fit=Fit.FIT,
                    length=if (still) 0 else minOf(clip.duration,3000))
                if (!still && clip.hasAudio)
                    layers += EditorLayer(newId(),LayerKind.AUDIO,file.path,linked=key)
            }
            else -> {
                val anim = animation(file)
                if (anim == null) image(file).recycle() else Animation(anim).use { it.frame(anim.duration-1).recycle() }
                val webp = anim != null || StickerAssetInspector.inspectWebp(file) != null
                layers += EditorLayer(key,if (webp) LayerKind.STICKER else LayerKind.IMAGE,
                    file.path,fit=Fit.FIT,length=anim?.duration ?: 0)
                if (voice != null) {
                    val copy = asset()
                    StorageGuard.copyFile(voice,copy,StickerRules.MAX_SOUND_BYTES)
                    layers += audioLayer(copy)
                }
            }
        }
        if (layers.size > 100 || layers.count { it.kind == LayerKind.AUDIO } > 8 ||
            layers.count { it.motion } > 4) throw TooLarge()
        return repo.updateLayers(p.id,layers)
    } catch (failure: Throwable) {
        if (id == null) repo.delete(p.id) else added.forEach { it.delete() }
        throw failure
    }
}

fun Studio.record(target: String? = null) {
    if (recorder != null || projectId == null) return
    recordingTarget = target
    if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
        requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO),7)
        return
    }
    if (target == null && (repo.load(checkNotNull(projectId))?.layers.orEmpty()).count { it.kind == LayerKind.AUDIO } >= 8) {
        report(TooLarge())
        return
    }
    stopAudio()
    if (!StorageGuard.hasSpace(cacheDir.usableSpace, 128L * 1024L)) {
        report(StorageFull())
        return
    }
    val file = File.createTempFile("voice",".m4a",cacheDir)
    recording = file
    try {
        val r = if (android.os.Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
        recorder = r
        r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setAudioChannels(1)
        r.setAudioEncodingBitRate(64000)
        r.setAudioSamplingRate(44100)
        r.setOutputFile(file.path)
        r.setMaxDuration(StickerRules.MAX_CLIP_MS)
        r.setMaxFileSize(StickerRules.MAX_AUDIO_BYTES)
        r.setOnInfoListener { source,what,_ ->
            if (recorder === source && (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED ||
                what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED))
                endRecording(true)
        }
        r.setOnErrorListener { source,_,_ ->
            if (recorder === source) { endRecording(false); msg(S.bad_audio) }
        }
        r.prepare()
        r.start()
        recordDialog = dialog(AlertDialog.Builder(this).setTitle(S.recording).setCancelable(false)
            .setPositiveButton(S.stop) { _,_ -> endRecording(true) }
            .setNegativeButton(S.cancel) { _,_ -> endRecording(false) })
    } catch (failure: Throwable) {
        endRecording(false)
        file.delete()
        throw UnsupportedMedia()
    }
}

fun Studio.endRecording(save: Boolean) {
    val r = recorder ?: return
    recorder = null
    recordDialog?.dismiss()
    recordDialog = null
    val target = recordingTarget
    recordingTarget = null
    val file = recording
    recording = null
    val ok = runCatching { r.stop() }.isSuccess
    runCatching { r.release() }
    if (file == null) return
    val id = projectId
    if (!save || !ok || id == null || file.length() !in 512L..StickerRules.MAX_AUDIO_BYTES) {
        file.delete()
        if (save) msg(S.bad_audio)
        return
    }
    work({
        try {
            importProject(id,"",audio=true,replace=target) { StorageGuard.copyFile(file,it,StickerRules.MAX_AUDIO_BYTES) }
        } finally { file.delete() }
    }) { openProject(id) }
}

fun Studio.stopAudio() {
    val previous = player
    player = null
    runCatching { previous?.release() }
}

fun Studio.play(bytes: ByteArray, looping: Boolean = false, started: () -> Unit = {}) {
    stopAudio()
    val next = MediaPlayer()
    player = next
    next.isLooping = looping
    try {
        next.setDataSource(object : MediaDataSource() {
            override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                if (position !in 0 until bytes.size.toLong()) return -1
                val n = minOf(size,bytes.size-position.toInt())
                bytes.copyInto(buffer,offset,position.toInt(),position.toInt()+n)
                return n
            }
            override fun getSize() = bytes.size.toLong()
            override fun close() = Unit
        })
        next.setOnCompletionListener { if (player === it) stopAudio() }
        next.setOnErrorListener { p,_,_ ->
            if (player === p) { stopAudio(); msg(S.bad_audio) }
            true
        }
        next.setOnPreparedListener { p ->
            if (player === p) runCatching { p.start(); started() }.onFailure { stopAudio(); msg(S.bad_audio) }
        }
        next.prepareAsync()
    } catch (failure: Throwable) {
        stopAudio()
        throw InvalidSound()
    }
}
