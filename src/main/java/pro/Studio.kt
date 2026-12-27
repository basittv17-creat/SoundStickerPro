package pro

import android.app.*
import android.content.*
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.*
import android.media.*
import android.net.Uri
import android.os.*
import android.text.InputType
import android.view.*
import android.widget.*
import com.google.android.play.core.appupdate.*
import com.google.android.play.core.install.model.*
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.soundsticker.studio.R.string as S
import java.io.File
import java.util.Locale
import java.util.concurrent.*

class Studio : Activity() {
    private val prefs by lazy { getSharedPreferences("studio",0) }
    val repo by lazy { ProjectRepository(File(filesDir,"projects")) }
    lateinit var body: LinearLayout
    lateinit var rootView: LinearLayout
    lateinit var appBar: LinearLayout
    lateinit var scrollContainer: ScrollView
    var projectId: String? = null
    var selected: String? = null
    var packId: String? = null
    var screen = "home"
    var videoQueue: List<String> = emptyList()
    var recorder: MediaRecorder? = null
    var recordingTarget: String? = null
    var recording: File? = null
    var recordDialog: AlertDialog? = null
    var player: MediaPlayer? = null
    var stickerAnimation: android.graphics.drawable.AnimatedImageDrawable? = null
    var resumeVideoStickerPreview: (() -> Unit)? = null
    private var tutorial: Int? = null
    private var persisting = false
    private var job: Future<*>? = null
    private var pendingResult: Pair<Int,Intent>? = null
    private var checking = false
    private var manualCheck = false
    private var foreground = false
    private var playManager: AppUpdateManager? = null
    private val installListener = InstallStateUpdatedListener { state ->
        if (foreground && state.installStatus() == InstallStatus.DOWNLOADED &&
            prefs.getBoolean("onboarding_complete",false) && tutorial == null) updates(false)
    }
    private val dialogs = mutableSetOf<Dialog>()
    private val backCallback = if (Build.VERSION.SDK_INT >= 33) android.window.OnBackInvokedCallback { back() } else null
    companion object {
        val worker: ExecutorService = Executors.newSingleThreadExecutor()
    }

    override fun attachBaseContext(base: Context) {
        val lang = base.getSharedPreferences("studio",0).getString("lang","").orEmpty()
        val config = Configuration(base.resources.configuration)
        if (lang.isNotEmpty()) config.setLocale(Locale.forLanguageTag(lang))
        super.attachBaseContext(base.createConfigurationContext(config))
    }

    fun s(id: Int) = getString(id)
    fun dp(n: Int) = (resources.displayMetrics.density*n).toInt()
    fun msg(id: Int) = Toast.makeText(this,id,Toast.LENGTH_LONG).show()
    fun report(error: Throwable) {
        when (error) {
            is CancellationException, is InterruptedException -> return
            is StorageFull -> msg(S.space)
            is PackLimitReached -> msg(S.auto_pack_limit)
            is OutOfMemoryError, is TooLarge -> msg(S.large)
            is InvalidSound -> msg(S.bad_audio)
            is UnsupportedMedia, is MediaCodec.CodecException, is ImageDecoder.DecodeException -> msg(S.unsupported)
            is IllegalArgumentException -> msg(S.invalid)
            else -> msg(S.error)
        }
    }

    fun safe(action: () -> Unit) { runCatching(action).onFailure(::report) }

    fun dialog(builder: AlertDialog.Builder): AlertDialog = builder.create().also { d ->
        dialogs.add(d)
        d.setOnDismissListener { dialogs.remove(d) }
        d.show()
    }

    fun choose(title: String, options: List<String>, action: (Int) -> Unit) {
        dialog(AlertDialog.Builder(this).setTitle(title).setItems(options.toTypedArray()) { _,i -> safe { action(i) } })
    }

    fun confirm(message: Int = S.delete_confirm, ok: Int = S.delete, action: () -> Unit) {
        dialog(AlertDialog.Builder(this).setMessage(message).setNegativeButton(S.cancel,null)
            .setPositiveButton(ok) { _,_ -> safe(action) })
    }

    inner class Form {
        val column = LinearLayout(this@Studio).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20),dp(8),dp(20),dp(8))
        }
        fun note(text: String) = label(text,15f,column)
        fun field(id: Int, value: Any = "", numeric: Boolean = false): EditText {
            val heading = note(s(id))
            return EditText(this@Studio).apply {
                this.id = View.generateViewId()
                heading.labelFor = this.id
                hint = heading.text
                minHeight = dp(48)
                if (numeric) inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED or
                    InputType.TYPE_NUMBER_FLAG_DECIMAL
                setText(value.toString())
                column.addView(this)
            }
        }
        fun spinner(id: Int, index: Int, vararg options: Int): Spinner {
            val heading = note(s(id))
            return Spinner(this@Studio).apply {
                this.id = View.generateViewId()
                heading.labelFor = this.id
                adapter = ArrayAdapter(this@Studio,android.R.layout.simple_spinner_dropdown_item,options.map(::s))
                setSelection(index)
                column.addView(this,-1,dp(52))
            }
        }
        fun action(label: Int, block: () -> Unit) {
            column.addView(Button(this@Studio).apply {
                setText(label)
                isAllCaps = false
                minHeight = dp(48)
                setOnClickListener { safe(block) }
            })
        }
        fun show(title: Int, save: () -> Unit) {
            val d = dialog(AlertDialog.Builder(this@Studio).setTitle(title)
                .setView(ScrollView(this@Studio).apply { addView(column) })
                .setNegativeButton(S.cancel,null).setPositiveButton(S.save,null))
            d.setOnCancelListener { stopAudio() }
            d.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener { stopAudio(); d.dismiss() }
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                safe { save(); d.dismiss() }
            }
        }
    }

    fun name(initial: String = "", title: Int = S.name, action: (String) -> Unit) = Form().run {
        val input = field(title,initial)
        show(title) {
            val value = input.text.toString().trim()
            require(value.length in 1..80 && value.none(Char::isISOControl))
            action(value)
        }
    }

    fun label(value: String, size: Float = 16f, group: LinearLayout = body) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(0xff241943.toInt())
        if (size >= 20f) {
            setTypeface(null,Typeface.BOLD)
            isAccessibilityHeading = true
        }
        setPadding(0,dp(12),0,dp(6))
        group.addView(this)
    }

    fun button(id: Int, action: () -> Unit) = button(s(id),action)
    fun button(value: String, action: () -> Unit) = Button(this).apply {
        text = value
        isAllCaps = false
        textSize = 16f
        setTextColor(Color.WHITE)
        background = RippleDrawable(android.content.res.ColorStateList.valueOf(0x55ffffff),
            GradientDrawable().apply { setColor(0xff5626d9.toInt()); cornerRadius = dp(15).toFloat() },null)
        minHeight = dp(52)
        setPadding(dp(10),dp(12),dp(10),dp(12))
        body.addView(this,LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(9) })
        setOnClickListener { if (job == null) safe(action) }
    }

    fun clear(next: String) {
        stopAudio()
        screen = next
        if (next !in listOf("editor","video-editor")) { projectId = null; selected = null }
        if (next != "pack") packId = null
        stickerAnimation?.stop()
        stickerAnimation = null
        resumeVideoStickerPreview = null
        val videoMode = next == "video-editor" || next == "video-preview"
        if (::rootView.isInitialized) {
            rootView.setBackgroundColor(if (videoMode) 0xff170827.toInt() else 0xfff6f4ff.toInt())
            appBar.visibility = if (videoMode) View.GONE else View.VISIBLE
            window.statusBarColor = if (videoMode) 0xff170827.toInt() else 0xfff6f4ff.toInt()
            window.navigationBarColor = if (videoMode) 0xff170827.toInt() else 0xfff6f4ff.toInt()
            val lightBars = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            window.decorView.systemUiVisibility = if (videoMode)
                window.decorView.systemUiVisibility and lightBars.inv()
            else window.decorView.systemUiVisibility or lightBars
        }
        body.setPadding(0, 0, 0, dp(if (videoMode) 14 else 30))
        body.removeAllViews()
        if (::scrollContainer.isInitialized) scrollContainer.scrollTo(0,0)
    }

    fun <T> work(task: () -> T, failed: (Throwable) -> Unit = ::report, persist: Boolean = false, finish: (T) -> Unit) {
        if (job != null || isDestroyed || isFinishing) return
        stopAudio()
        val d = dialog(AlertDialog.Builder(this).setTitle(S.processing).setView(ProgressBar(this))
            .setCancelable(false).setNegativeButton(S.cancel,null))
        val cancelled = java.util.concurrent.atomic.AtomicBoolean()
        d.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
            cancelled.set(true)
            d.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = false
            thread?.interrupt()
        }
        persisting = persist
        job = worker.submit {
            thread = Thread.currentThread()
            val result = runCatching {
                if (cancelled.get()) throw CancellationException()
                task()
            }
            thread = null
            runOnUiThread {
                job = null
                if (!isDestroyed && !isFinishing) {
                    d.dismiss()
                    safe { result.fold(finish,failed) }
                    if (job == null) pendingResult?.let { (code,intent) ->
                        pendingResult = null
                        safe { receive(code,intent) }
                    }
                } else (result.getOrNull() as? AutoCloseable)?.close()
            }
        }
    }
    @Volatile private var thread: Thread? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        rootView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xfff6f4ff.toInt())
            layoutDirection = resources.configuration.layoutDirection
        }
        rootView.setOnApplyWindowInsetsListener { v,i ->
            v.setPadding(dp(18)+i.systemWindowInsetLeft,i.systemWindowInsetTop,
                dp(18)+i.systemWindowInsetRight,i.systemWindowInsetBottom)
            i
        }
        appBar = LinearLayout(this).also(rootView::addView)
        label(s(S.app_name),22f,appBar).layoutParams = LinearLayout.LayoutParams(0,-2,1f)
        appBar.addView(Button(this).apply {
            text = "⋮"; textSize = 24f; contentDescription = s(S.menu)
            setOnClickListener { if (job == null) menu() }
        },dp(56),dp(56))
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0,0,0,dp(30)) }
        scrollContainer = ScrollView(this).apply { isFillViewport = true; addView(body) }
        rootView.addView(scrollContainer)
        setContentView(rootView)
        if (Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(0,backCallback!!)
        worker.execute {
            cacheDir.listFiles().orEmpty().filter {
                (it.isFile || it.name.startsWith("batch-") && it.canonicalFile == File(cacheDir.canonicalFile,it.name)) &&
                    System.currentTimeMillis()-it.lastModified()>86400000
            }
                .forEach { it.deleteRecursively() }
        }
        projectId = state?.getString("project")
        recordingTarget = state?.getString("recordTarget")
        selected = state?.getString("selected")
        packId = state?.getString("pack")
        videoQueue = state?.getStringArrayList("videoQueue")?.toList().orEmpty()
        screen = state?.getString("screen") ?: "home"
        safe {
            when (screen) {
                "editor" -> openProject(checkNotNull(projectId))
                "video-editor" -> videoEditor(checkNotNull(projectId))
                "video-preview" -> videoStickerPreview(checkNotNull(projectId))
                "gallery" -> projectGallery()
                "my-stickers" -> myStickers()
                "generate" -> generateScreen()
                "pack" -> pack(filesDir.child(checkNotNull(packId)))
                else -> home()
            }
        }
        val step = state?.getInt("step",-1)?.takeIf { it in tourPages.indices }
        if (step != null) tour(step)
        else if (Reminders.offerTour(prefs.getBoolean("onboarding_complete",false),step)) {
            dialog(AlertDialog.Builder(this).setTitle(S.welcome).setMessage(S.tour).setCancelable(false)
                .setPositiveButton(S.learn) { _,_ -> completeTour(); tour(0) }
                .setNegativeButton(S.skip) { _,_ -> completeTour() })
        }
    }

    override fun onSaveInstanceState(state: Bundle) {
        state.putString("project",projectId)
        state.putString("recordTarget",recordingTarget)
        state.putString("selected",selected)
        state.putString("pack",packId)
        state.putString("screen",screen)
        state.putStringArrayList("videoQueue",ArrayList(videoQueue))
        state.putInt("step",tutorial ?: -1)
        super.onSaveInstanceState(state)
    }

    private fun menu() {
        choose(s(S.app_name),listOf(s(S.language),s(S.privacy),s(S.updates),s(S.how),s(S.home))) {
            when (it) {
                0 -> choose(s(S.language),listOf(s(S.system),"English","اردو","हिन्दी")) { i ->
                    prefs.edit().putString("lang",listOf("","en","ur","hi")[i]).apply()
                    recreate()
                }
                1 -> dialog(AlertDialog.Builder(this).setTitle(S.privacy).setMessage(S.privacy_summary)
                    .setPositiveButton(S.full_policy) { _,_ -> safe { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(POLICY))) } }
                    .setNegativeButton(S.close,null))
                2 -> updates(true)
                3 -> tour(0)
                else -> home()
            }
        }
    }

    private fun completeTour() {
        prefs.edit().putBoolean("onboarding_complete",true).apply()
        tutorial = null
    }

    private val tourPages = listOf(S.step1,S.step2,S.step3,S.step4,S.step5,S.step6)
    private fun tour(i: Int) {
        tutorial = i
        val pages = tourPages
        val builder = AlertDialog.Builder(this).setTitle(S.how).setMessage(pages[i]).setCancelable(false)
            .setPositiveButton(if (i == pages.lastIndex) S.finish else S.next) { _,_ ->
                if (i == pages.lastIndex) completeTour() else tour(i+1)
            }.setNegativeButton(S.skip) { _,_ -> completeTour() }
        if (i > 0) builder.setNeutralButton(S.back) { _,_ -> tour(i-1) }
        dialog(builder)
    }

    override fun onStart() {
        super.onStart()
        foreground = true
        playManager = runCatching {
            AppUpdateManagerFactory.create(this).also { it.registerListener(installListener) }
        }.getOrNull()
    }

    override fun onResume() {
        super.onResume()
        resumeVideoStickerPreview?.invoke()
        if (prefs.getBoolean("onboarding_complete",false) && tutorial == null) updates(false)
    }

    private fun updates(requested: Boolean) {
        manualCheck = requested || manualCheck
        if (checking) return
        checking = true
        fun unavailable() {
            checking = false
            if (manualCheck && foreground) msg(S.unavailable)
            manualCheck = false
        }
        runCatching {
            val manager = playManager ?: AppUpdateManagerFactory.create(this)
            manager.appUpdateInfo.addOnCompleteListener { result ->
                if (!result.isSuccessful) { unavailable(); return@addOnCompleteListener }
                checking = false
                val manual = manualCheck
                manualCheck = false
                if (!foreground || isDestroyed || isFinishing) return@addOnCompleteListener
                if (job != null || dialogs.any { it.isShowing }) {
                    if (manual) msg(S.busy)
                    return@addOnCompleteListener
                }
                val info = result.result
                val downloaded = info.installStatus() == InstallStatus.DOWNLOADED
                val key = if (downloaded) "restart_shown" else "shown"
                val due = Reminders.due(prefs.getLong(key,0),System.currentTimeMillis())
                if (!downloaded && info.updateAvailability() != UpdateAvailability.UPDATE_AVAILABLE) {
                    if (manual) msg(if (info.updateAvailability() == UpdateAvailability.UNKNOWN) S.unavailable else S.current)
                } else if (!due && !downloaded) {
                    if (manual) msg(S.later)
                } else if (Reminders.prompt(due,downloaded,manual)) {
                    prefs.edit().putLong(key,System.currentTimeMillis()).apply()
                    dialog(AlertDialog.Builder(this).setTitle(if (downloaded) S.restart else S.available)
                        .setNegativeButton(S.skip,null).setPositiveButton(if (downloaded) S.restart else S.update) { _,_ ->
                            runCatching {
                                if (downloaded) manager.completeUpdate().addOnFailureListener { msg(S.unavailable) }
                                else if (!info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) ||
                                    !manager.startUpdateFlowForResult(info,AppUpdateType.FLEXIBLE,this,88))
                                    startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://play.google.com/store/apps/details?id=$packageName")))
                            }.onFailure { msg(S.unavailable) }
                        })
                }
            }
        }.onFailure { unavailable() }
    }

    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        super.onActivityResult(code,result,data)
        if (code in 41..42) {
            // A client result does not prove the sound was imported or supported.
            if (result == RESULT_OK) msg(S.wa_return)
            else msg(S.wa_error)
            return
        }
        if (code in 1..5 && result == RESULT_OK && data != null) {
            if (job != null) pendingResult = code to data else safe { receive(code,data) }
        }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code,permissions,results)
        if (code == 7 && results.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED)
            safe { record(recordingTarget) } else msg(S.permission)
    }

    override fun onStop() {
        endRecording(false)
        stickerAnimation?.stop()
        stopAudio()
        foreground = false
        runCatching { playManager?.unregisterListener(installListener) }
        playManager = null
        super.onStop()
    }
    override fun onDestroy() {
        if (!persisting) job?.cancel(true)
        dialogs.toList().forEach { it.dismiss() }
        if (Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback!!)
        super.onDestroy()
    }
    private fun back() {
        if (job == null) safe {
            when (screen) {
                "home" -> finish()
                "video-preview" -> videoEditor(checkNotNull(projectId))
                else -> home()
            }
        }
    }
    // Android 13+ uses the registered native OnBackInvokedCallback. This override
    // is retained for Android 10–12 devices, which have no native dispatcher.
    @android.annotation.SuppressLint("GestureBackNavigation")
    override fun onBackPressed() {
        if (Build.VERSION.SDK_INT < 33) back()
    }
}
