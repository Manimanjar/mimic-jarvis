package com.mimic.jarvis

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner as WidgetSpinner
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.navigation.NavigationView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var drawer: DrawerLayout
    private lateinit var toolbar: MaterialToolbar
    private var updateReceiver: android.content.BroadcastReceiver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        setupDrawer()
        bindEngineUi()
        bindTwinUi()
        bindButtons()
        applyIntentExtras(intent)
        if (intent?.getStringExtra("open_page") == "twin") showPage(R.id.pageTwin, "Twin Memory")
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
        }
        refreshAll()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIntentExtras(intent)
        if (intent.getStringExtra("open_page") == "twin") showPage(R.id.pageTwin, "Twin Memory")
        refreshAll()
    }

    override fun onResume() {
        super.onResume()
        Pipeline.onUpdate = { runOnUiThread { refreshAll() } }
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                refreshAll()
            }
        }
        updateReceiver = receiver
        try {
            ContextCompat.registerReceiver(
                this, receiver, IntentFilter(Pipeline.ACTION_UPDATE),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        } catch (_: Exception) {
        }
        refreshAll()
    }

    override fun onPause() {
        try {
            updateReceiver?.let { unregisterReceiver(it) }
        } catch (_: Exception) {
        }
        updateReceiver = null
        super.onPause()
    }


    private fun setupDrawer() {
        toolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)
        drawer = findViewById(R.id.drawerLayout)
        val toggle = ActionBarDrawerToggle(
            this, drawer, toolbar, R.string.drawer_open, R.string.drawer_close
        )
        drawer.addDrawerListener(toggle)
        toggle.syncState()
        val nav = findViewById<NavigationView>(R.id.navView)
        nav.setNavigationItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_dashboard -> showPage(R.id.pageDashboard, "Dashboard")
                R.id.nav_approvals -> showPage(R.id.pageApprovals, "Approvals")
                R.id.nav_chats -> showPage(R.id.pageChats, "Chats & Apps")
                R.id.nav_twin -> showPage(R.id.pageTwin, "Twin Memory")
                R.id.nav_engine -> showPage(R.id.pageEngine, "Reply Engine")
                R.id.nav_settings -> showPage(R.id.pageSettings, "Settings")
            }
            item.isChecked = true
            drawer.closeDrawer(GravityCompat.START)
            true
        }
        showPage(R.id.pageDashboard, "Dashboard")
    }

    private fun showPage(viewId: Int, title: String) {
        val pages = intArrayOf(
            R.id.pageDashboard, R.id.pageApprovals, R.id.pageChats,
            R.id.pageTwin, R.id.pageEngine, R.id.pageSettings
        )
        for (id in pages) {
            findViewById<View>(id).visibility = if (id == viewId) View.VISIBLE else View.GONE
        }
        toolbar.title = title
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (::drawer.isInitialized && drawer.isDrawerOpen(GravityCompat.START)) {
            drawer.closeDrawer(GravityCompat.START)
        } else {
            super.onBackPressed()
        }
    }

    private fun applyIntentExtras(intent: Intent?) {
        val draft = intent?.getStringExtra("edit_draft")
        val contact = intent?.getStringExtra("edit_contact")
        if (!draft.isNullOrBlank()) {
            findViewById<EditText>(R.id.draftEdit).setText(draft)
        }
        if (!contact.isNullOrBlank()) {
            findViewById<EditText>(R.id.contactNameEdit).setText(contact)
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun bindButtons() {
        findViewById<Button>(R.id.btnAppInfo).setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            )
        }
        findViewById<Button>(R.id.btnScreenReader).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        findViewById<Button>(R.id.btnNotif).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        findViewById<Button>(R.id.btnOverlay).setOnClickListener {
            val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            startActivity(i)
        }
        findViewById<Button>(R.id.btnBattery).setOnClickListener {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        findViewById<Button>(R.id.btnPostNotif).setOnClickListener {
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
            } else {
                toast("Notification alerts are allowed")
            }
        }
        findViewById<Button>(R.id.btnStart).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                toast("Allow the floating bubble permission first")
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } else {
                BubbleService.start(this)
                toast("Mimic bubble starting…")
                Handler(Looper.getMainLooper()).postDelayed({ refreshAll() }, 700)
            }
        }
        findViewById<Button>(R.id.btnStop).setOnClickListener {
            BubbleService.stop(this)
            toast("Bubble stopped")
            refreshAll()
        }
        findViewById<Button>(R.id.btnSimWa).setOnClickListener {
            Pipeline.handleIncoming(
                this, AppInfo.WHATSAPP, "Test Contact",
                "hello, aaj milte hai kya?", null, null, null
            )
            toast("WhatsApp simulation queued — watch approvals")
        }
        findViewById<Button>(R.id.btnSimSnap).setOnClickListener {
            Pipeline.handleIncoming(
                this, AppInfo.SNAPCHAT, "Test Contact",
                "[Snapchat chat] open Snapchat to read it", null, null, null
            )
            toast("Snapchat simulation queued — assist draft expected")
        }
        findViewById<Button>(R.id.btnSendDraft).setOnClickListener {
            val contact = findViewById<EditText>(R.id.contactNameEdit).text.toString().trim()
            val draft = findViewById<EditText>(R.id.draftEdit).text.toString().trim()
            if (contact.isBlank() || draft.isBlank()) {
                toast("Add a friend name and a draft first")
            } else {
                Pipeline.sendManual(this, contact, draft)
                findViewById<EditText>(R.id.draftEdit).setText("")
            }
        }
        findViewById<Button>(R.id.btnDiagnostics).setOnClickListener { runDiagnostics() }
        findViewById<Button>(R.id.btnTeach).setOnClickListener {
            val view = findViewById<EditText>(R.id.teachEdit)
            val text = view.text.toString().trim()
            if (text.isBlank()) {
                toast("Type a line like you text, or an instruction")
            } else {
                MemoryStore.learnFromTeach(this, text)
                view.setText("")
                bindTwinUi()
                toast("Mimic learned that")
                refreshAll()
            }
        }
        findViewById<EditText>(R.id.contactNameEdit).setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) loadContactFields()
        }
        findViewById<Button>(R.id.btnAnalyze).setOnClickListener {
            val key = selectedContactKey()
            if (key.isBlank()) {
                toast("No active contact yet — chat first, or type a friend name")
                return@setOnClickListener
            }
            val rawView = findViewById<EditText>(R.id.chatPasteEdit)
            val raw = rawView.text.toString().trim().ifBlank {
                MemoryStore.recentFor(this, key, 50).joinToString("\n") { m ->
                    (if (m.outgoing) "You: " else "Her: ") + m.text
                }
            }
            val derived = TopicAnalyzer.analyzeRawChat(raw)
            val mem = MemoryStore.loadTwin(this)
            val goalPos = findViewById<WidgetSpinner>(R.id.goalSpinner).selectedItemPosition
            mem.people[key] = PersonProfileMemory(
                goal = goalValues.getOrElse(goalPos) { "chat" },
                topics = derived.topics.toMutableList(),
                likes = derived.likes.toMutableList(),
                dislikes = derived.dislikes.toMutableList(),
                summary = derived.summary
            )
            MemoryStore.saveTwin(this, mem)
            loadContactFields()
            toast("Person profile saved for $key")
        }
        findViewById<Button>(R.id.btnSaveEngine).setOnClickListener { saveEngineFromUi() }
        findViewById<Button>(R.id.btnTestEngine).setOnClickListener { testEngineFromUi() }
        findViewById<Button>(R.id.btnFetchModels).setOnClickListener { fetchModelsFromUi() }
        findViewById<Button>(R.id.btnSaveTwin).setOnClickListener { saveTwinFromUi() }
        findViewById<Button>(R.id.btnExport).setOnClickListener {
            val json = MemoryStore.exportJson(this)
            findViewById<EditText>(R.id.exportEdit).setText(json)
            try {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Mimic Twin Memory", json))
                toast("Twin memory copied + shown below")
            } catch (_: Exception) {
                toast("Twin memory shown below")
            }
        }
        findViewById<Button>(R.id.btnImport).setOnClickListener {
            val text = findViewById<EditText>(R.id.exportEdit).text.toString()
            if (MemoryStore.importJson(this, text)) {
                bindTwinUi()
                toast("Twin memory imported")
            } else {
                toast("Import failed — paste a valid exported JSON")
            }
            refreshAll()
        }
    }

    private fun bindEngineUi() {
        val s = MemoryStore.loadEngine(this)
        val providerSpinner = findViewById<Spinner>(R.id.providerSpinner)
        providerSpinner.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            ModelFetcher.PROVIDERS.map { it.label }
        )
        val wanted = when {
            s.provider.isNotBlank() -> s.provider
            s.engine == "mock" -> "mock"
            s.engine == "local" -> "local"
            else -> "openrouter"
        }
        val pIdx = ModelFetcher.PROVIDERS.indexOfFirst { it.key == wanted }
        providerSpinner.setSelection(if (pIdx >= 0) pIdx else 1)
        findViewById<EditText>(R.id.baseUrlEdit).setText(s.baseUrl)
        findViewById<EditText>(R.id.modelEdit).setText(s.model)
        findViewById<EditText>(R.id.apiKeyEdit).setText(s.apiKey)
        val modelSpinner = findViewById<Spinner>(R.id.modelSpinner)
        val initial = if (s.model.isNotBlank()) listOf(s.model) else listOf("— fetch models first —")
        modelSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, initial)
        var providerArmed = false
        providerSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (!providerArmed) return
                findViewById<EditText>(R.id.modelEdit).setText("")
                modelSpinner.adapter = ArrayAdapter(
                    this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                    listOf("— fetch models first —")
                )
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        Handler(Looper.getMainLooper()).post { providerArmed = true }
        modelSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val item = parent?.getItemAtPosition(position) as? String
                if (!item.isNullOrBlank() && !item.startsWith("—")) {
                    findViewById<EditText>(R.id.modelEdit).setText(item)
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun fetchModelsFromUi() {
        val pos = findViewById<Spinner>(R.id.providerSpinner).selectedItemPosition
        val preset = ModelFetcher.PROVIDERS.getOrElse(pos) { ModelFetcher.PROVIDERS[1] }
        if (preset.key == "mock" || preset.key == "local") {
            toast("No fetching needed for ${preset.label}")
            return
        }
        val base = if (preset.key == "custom") {
            findViewById<EditText>(R.id.baseUrlEdit).text.toString().trim()
        } else {
            preset.baseUrl
        }
        if (base.isBlank()) {
            toast("Custom provider needs a base URL")
            return
        }
        val key = findViewById<EditText>(R.id.apiKeyEdit).text.toString().trim()
        if (key.isBlank()) {
            MemoryStore.appendLog(this, "model fetch blocked · API key is blank")
            toast("Paste your API key first — models are fetched live with it")
            refreshAll()
            return
        }
        toast("Fetching models from ${preset.label}…")
        Thread {
            val (models, error) = ModelFetcher.fetchModels(base, key)
            runOnUiThread {
                if (error == null && models.isNotEmpty()) {
                    val current = findViewById<EditText>(R.id.modelEdit).text.toString().trim()
                    val spinner = findViewById<Spinner>(R.id.modelSpinner)
                    spinner.adapter = ArrayAdapter(
                        this, android.R.layout.simple_spinner_dropdown_item, models
                    )
                    val idx = models.indexOf(current)
                    spinner.setSelection(if (idx >= 0) idx else 0)
                    if (idx < 0) findViewById<EditText>(R.id.modelEdit).setText(models[0])
                    MemoryStore.appendLog(this, "fetched ${models.size} models from ${preset.label}")
                    toast("Fetched ${models.size} models — pick one above")
                } else {
                    MemoryStore.appendLog(this, "model fetch FAILED · ${preset.label} · ${error ?: "unknown"}")
                    toast("Fetch failed — see Chats & Apps log")
                }
                refreshAll()
            }
        }.start()
    }

    private fun engineFromUi(): EngineSettings {
        val pos = findViewById<Spinner>(R.id.providerSpinner).selectedItemPosition
        val preset = ModelFetcher.PROVIDERS.getOrElse(pos) { ModelFetcher.PROVIDERS[1] }
        val customBase = findViewById<EditText>(R.id.baseUrlEdit).text.toString().trim()
        return EngineSettings(
            engine = when (preset.key) {
                "mock" -> "mock"
                "local" -> "local"
                else -> "openai"
            },
            provider = preset.key,
            baseUrl = if (preset.key == "custom") customBase else preset.baseUrl,
            model = findViewById<EditText>(R.id.modelEdit).text.toString().trim(),
            apiKey = findViewById<EditText>(R.id.apiKeyEdit).text.toString().trim()
        )
    }

    private fun saveEngineFromUi() {
        val s = engineFromUi()
        MemoryStore.saveEngine(this, s)
        MemoryStore.appendLog(this, "engine settings saved (${s.engine}/${s.model})")
        toast("Engine settings saved on this device")
        refreshAll()
    }

    private fun testEngineFromUi() {
        val s = engineFromUi()
        toast("Testing ${s.engine} · ${s.model}…")
        Thread {
            val engine = EngineFactory.fromSettings(s)
            val reply = engine.generate("You are a connectivity test. Reply with exactly: OK", "ping", emptyList())
            val err = (engine as? OpenAiCompatEngine)?.lastError
            runOnUiThread {
                if (reply != null) {
                    MemoryStore.appendLog(this, "engine test OK · ${s.engine}/${s.model} · ${reply.take(80)}")
                    toast("Engine OK: ${reply.take(60)}")
                } else {
                    MemoryStore.appendLog(this, "engine test FAILED · ${s.engine}/${s.model} · ${err ?: "unknown error"}")
                    toast("Engine failed — open Chats & Apps log for the reason")
                }
                refreshAll()
            }
        }.start()
    }

    private fun bindTwinUi() {
        val mem = MemoryStore.loadTwin(this)
        findViewById<EditText>(R.id.identityEdit).setText(mem.identity)
        findViewById<EditText>(R.id.interestsEdit).setText(mem.interests)
        findViewById<EditText>(R.id.examplesEdit).setText(mem.examples.joinToString("\n"))
        val key = selectedContactKey()
        bindSliders(mem.dials)
        findViewById<EditText>(R.id.contactNoteEdit).setText(mem.contactNotes[key] ?: "")
        val modeSpinner = findViewById<WidgetSpinner>(R.id.modeSpinner)
        modeSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, modeLabels)
        val goalSpinner = findViewById<WidgetSpinner>(R.id.goalSpinner)
        goalSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, goalLabels)
        loadContactFields()
    }

    private fun saveTwinFromUi() {
        val mem = MemoryStore.loadTwin(this)
        mem.identity = findViewById<EditText>(R.id.identityEdit).text.toString().trim()
        mem.interests = findViewById<EditText>(R.id.interestsEdit).text.toString().trim()
        mem.examples = findViewById<EditText>(R.id.examplesEdit).text.toString()
            .lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toMutableList()
        mem.dials = dialsFromUi()
        val contact = findViewById<EditText>(R.id.contactNameEdit).text.toString().trim()
        val note = findViewById<EditText>(R.id.contactNoteEdit).text.toString().trim()
        if (contact.isNotBlank()) mem.contactNotes[contact.lowercase()] = note
        val modePos = findViewById<WidgetSpinner>(R.id.modeSpinner).selectedItemPosition
        val goalPos = findViewById<WidgetSpinner>(R.id.goalSpinner).selectedItemPosition
        if (contact.isNotBlank()) {
            mem.contactModes[contact.lowercase()] = modeValues.getOrElse(modePos) { "auto" }
            val existing = mem.people[contact.lowercase()] ?: PersonProfileMemory()
            existing.goal = goalValues.getOrElse(goalPos) { "chat" }
            mem.people[contact.lowercase()] = existing
        }
        MemoryStore.saveTwin(this, mem)
        toast("Twin memory saved — survives model switches")
        refreshAll()
    }


    private val modeLabels = listOf("Auto (with safety approvals)", "Draft — approve every reply", "Shadow — learn only, never send", "Off for this friend")
    private val modeValues = listOf("auto", "draft", "shadow", "off")
    private val goalLabels = listOf("Just good conversation", "Reconnect / check in", "Plan a comfortable hangout (only if mutual)", "Practical / work")
    private val goalValues = listOf("chat", "reconnect", "hangout", "practical")

    private fun selectedContactKey(): String {
        val typed = findViewById<EditText>(R.id.contactNameEdit).text.toString().trim().lowercase()
        if (typed.isNotBlank()) return typed
        return MemoryStore.latestTarget(this)?.second?.lowercase() ?: ""
    }


    private fun bindSliders(dials: StyleDials) {
        val rows = listOf(
            Triple(R.id.slHumor, R.id.valHumor, dials.humor),
            Triple(R.id.slWarmth, R.id.valWarmth, dials.warmth),
            Triple(R.id.slChaos, R.id.valChaos, dials.chaos),
            Triple(R.id.slEmoji, R.id.valEmoji, dials.emoji),
            Triple(R.id.slSlang, R.id.valSlang, dials.slang),
            Triple(R.id.slBrevity, R.id.valBrevity, dials.brevity),
            Triple(R.id.slPunjabi, R.id.valPunjabi, dials.punjabi),
            Triple(R.id.slHindi, R.id.valHindi, dials.hindi)
        )
        rows.forEach { (barId, valId, value) ->
            val bar = findViewById<SeekBar>(barId)
            val label = findViewById<TextView>(valId)
            bar.progress = value
            label.text = value.toString()
            bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    label.text = progress.toString()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
    }

    private fun dialsFromUi(): StyleDials = StyleDials(
        humor = findViewById<SeekBar>(R.id.slHumor).progress,
        warmth = findViewById<SeekBar>(R.id.slWarmth).progress,
        chaos = findViewById<SeekBar>(R.id.slChaos).progress,
        emoji = findViewById<SeekBar>(R.id.slEmoji).progress,
        slang = findViewById<SeekBar>(R.id.slSlang).progress,
        brevity = findViewById<SeekBar>(R.id.slBrevity).progress,
        punjabi = findViewById<SeekBar>(R.id.slPunjabi).progress,
        hindi = findViewById<SeekBar>(R.id.slHindi).progress
    )

    private fun loadContactFields() {
        val mem = MemoryStore.loadTwin(this)
        val key = selectedContactKey()
        val noteView = findViewById<EditText>(R.id.contactNoteEdit)
        if (currentFocus !== noteView) noteView.setText(mem.contactNotes[key] ?: "")
        val mode = mem.contactModes[key] ?: if (mem.contactNotes.containsKey(key)) "auto" else "draft"
        findViewById<WidgetSpinner>(R.id.modeSpinner).setSelection(modeValues.indexOf(mode).coerceAtLeast(0))
        val prof = mem.people[key]
        findViewById<WidgetSpinner>(R.id.goalSpinner).setSelection(goalValues.indexOf(prof?.goal ?: "chat").coerceAtLeast(0))
        val profileText = if (prof != null && prof.summary.isNotBlank()) {
            prof.summary + "\nTopics: " + prof.topics.joinToString(", ") +
                "\nLikes: " + prof.likes.joinToString(" · ") +
                "\nDislikes: " + prof.dislikes.joinToString(" · ")
        } else {
            val recentIncoming = MemoryStore.recentFor(this, key, 50).filter { !it.outgoing }.map { it.text }
            TopicAnalyzer.analyze(recentIncoming).summary
        }
        findViewById<TextView>(R.id.personProfileText).text = profileText
    }

    private fun runDiagnostics() {
        val engine = MemoryStore.loadEngine(this)
        val mem = MemoryStore.loadTwin(this)
        fun installed(pkg: String): Boolean = try {
            packageManager.getPackageInfo(pkg, 0)
            true
        } catch (_: Exception) {
            false
        }
        val lines = mutableListOf<String>()
        lines += "diag · listener=${notificationAccessOn()} overlay=${Settings.canDrawOverlays(this)} batteryOk=${batteryOk()} alerts=${alertsOk()} bubble=${BubbleService.isRunning} screenReader=${accessibilityOn()}"
        lines += "diag · apps WA=${installed(AppInfo.WHATSAPP)} IG=${installed(AppInfo.INSTAGRAM)} Snap=${installed(AppInfo.SNAPCHAT)} TG=${installed(AppInfo.TELEGRAM)}"
        lines += "diag · engine=${engine.engine} provider=${engine.provider} baseSet=${engine.baseUrl.isNotBlank()} modelSet=${engine.model.isNotBlank()} keySet=${engine.apiKey.isNotBlank()}"
        lines += "diag · approvals=${MemoryStore.loadApprovals(this).size} learnedSamples=${mem.stats.samples} peopleProfiles=${mem.people.size}"
        lines.forEach { MemoryStore.appendLog(this, it) }
        toast("Diagnostics written to activity log")
        refreshAll()
    }

    private fun notificationAccessOn(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        return enabled?.contains(packageName) == true
    }

    private fun batteryOk(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun accessibilityOn(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, "enabled_accessibility_services") ?: ""
        return enabled.contains("$packageName/${ChatReaderService::class.java.name}")
    }

    private fun alertsOk(): Boolean = if (Build.VERSION.SDK_INT >= 33) {
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }

    private fun refreshAll() {
        val status = StringBuilder()
        status.append(if (notificationAccessOn()) "✓ Chat access (notification listener)" else "○ Chat access — tap “1 · Chat access”")
        status.append("\n")
        status.append(if (Settings.canDrawOverlays(this)) "✓ Floating bubble permission" else "○ Floating bubble — tap “2 · Bubble”")
        status.append("\n")
        status.append(if (batteryOk()) "✓ Battery unrestricted" else "○ Battery — allow unrestricted or the bubble may be killed")
        status.append("\n")
        status.append(if (alertsOk()) "✓ Approval alerts" else "○ Approval alerts — tap “4 · Alerts”")
        status.append("\n")
        val engSettings = MemoryStore.loadEngine(this)
        val engineReady = engSettings.engine == "openai" && engSettings.apiKey.isNotBlank() && engSettings.model.isNotBlank()
        status.append("\n")
        status.append(if (engineReady) "✓ Reply engine: ${engSettings.provider}/${engSettings.model}" else "○ Reply engine not configured — offline template fallback (add API key in Reply Engine)")
        status.append("\n")
        status.append(if (accessibilityOn()) "✓ Screen chat reader ON — opened chats are detected" else "○ Screen chat reader OFF (optional) — Settings")
        status.append("\n")
        status.append(if (MemoryStore.engineEnabled(this)) "✓ Replies ON" else "○ Replies PAUSED — tap Start on the bubble")
        status.append("\n")
        status.append(if (BubbleService.isRunning) "✓ Bubble service running" else "○ Bubble service stopped — tap Start bubble")
        findViewById<TextView>(R.id.statusText).text = status.toString()
        findViewById<TextView>(R.id.settingsStatus).text = status.toString()

        val approvals = MemoryStore.loadApprovals(this)
        val box = findViewById<LinearLayout>(R.id.approvalsBox)
        box.removeAllViews()
        if (approvals.isEmpty()) {
            val t = TextView(this)
            t.text = "Nothing waiting. Plans and romantic drafts will appear here (and as notifications)."
            t.setTextColor(0xFF9D9AB5.toInt())
            t.textSize = 13f
            box.addView(t)
        } else {
            approvals.forEach { a -> box.addView(approvalCard(a)) }
        }

        val logs = MemoryStore.loadLogs(this)
        findViewById<TextView>(R.id.logsText).text = if (logs.isBlank()) "No activity yet." else logs
    }

    private fun approvalCard(a: Approval): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.card_bg)
            setPadding(28, 22, 28, 22)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.setMargins(0, 0, 0, 18)
            layoutParams = lp
        }
        val title = TextView(this).apply {
            text = "${a.contact} · ${AppInfo.label(a.pkg)} · ${a.reason}"
            setTextColor(0xFFECEAF6.toInt()); textSize = 14f; setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val body = TextView(this).apply {
            text = "Her: ${a.incoming}\nDraft: ${a.draft.ifBlank { "(needs you personally)" }}"
            setTextColor(0xFFB8B5CF.toInt()); textSize = 13f
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun mkBtn(label: String, weight: Float): Button {
            val b = Button(this@MainActivity)
            b.text = label
            b.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight)
            row.addView(b)
            return b
        }
        mkBtn("✓ Send", 1f).setOnClickListener {
            Pipeline.approveApproval(this, a.id)
            refreshAll()
        }
        mkBtn("Edit", 1f).setOnClickListener {
            Pipeline.editIntent(this, a.id)?.let { startActivity(it) }
            refreshAll()
        }
        mkBtn("Dismiss", 1f).setOnClickListener {
            Pipeline.dismissApproval(this, a.id)
            refreshAll()
        }
        card.addView(title)
        card.addView(body)
        card.addView(row)
        return card
    }
}
