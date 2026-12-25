package com.example.tinybox

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Threading rule for this class: anything that touches [SandboxBridge] or the package manager
 * runs on Dispatchers.IO (it becomes binder/IPC work once :Bcore is active); only view updates
 * and dialogs run on the main thread.
 */
class MainActivity : AppCompatActivity() {

    private companion object {
        const val EXTRA_LAUNCH_PKG = "launch_pkg"
        const val STATE_QUERY = "search_query"
    }

    private var allApps: List<VirtualAppInfo> = emptyList()
    private var knownPackages: Set<String> = emptySet()
    private var refreshJob: Job? = null
    private var importing = false
    private var microgBundle: List<BundledApk> = emptyList()
    private var microgState = MicroGPlan.State.NOT_BUNDLED
    private var googleMode = false

    /** The app list only changes through this screen, so after the first load onResume skips it. */
    private var loadedOnce = false

    private lateinit var adapter: VirtualAppAdapter
    private lateinit var statusText: TextView
    private lateinit var microgCardText: TextView
    private lateinit var microgBtn: Button
    private lateinit var emptyText: TextView
    private lateinit var searchBox: EditText

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private val manyPicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) importManyApks(uris)
    }

    private val googlePicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) beginGoogleImport(uris)
    }

    private val apkPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) importApkOrBundle(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // microG quick status card
        val microgCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(dp(10), dp(7), dp(10), dp(7))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(7) }
        }
        microgCardText = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        microgBtn = Button(this).apply {
            text = "…"
            textSize = 12f
            setOnClickListener { onMicroGButton() }
        }
        microgCard.setOnLongClickListener { showMicroGOptions(); true }
        microgCard.addView(microgCardText)
        microgCard.addView(microgBtn)

        statusText = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.GRAY)
            setPadding(0, 0, 0, dp(5))
        }

        // Action row: Import APK/Bundle + Clone Device App + Freeze All
        val actionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun actionButton(label: String, onClick: () -> Unit) = Button(this).apply {
            text = label
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onClick() }
        }
        actionRow.addView(actionButton("Import APK") { apkPicker.launch(arrayOf("*/*")) })
        actionRow.addView(actionButton("Clone App") { showCloneDialog() })
        actionRow.addView(actionButton("Freeze All") { freezeAllApps() })

        // Search filter
        searchBox = EditText(this).apply {
            hint = "Search sandboxed apps..."
            setSingleLine(true)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    applyFilter()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }

        emptyText = TextView(this).apply {
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(32), dp(12), dp(32))
        }

        adapter = VirtualAppAdapter(
            context = this,
            scope = lifecycleScope,
            iconLoader = { pkg -> SandboxBridge.loadIcon(this, pkg) }
        )
        val listView = ListView(this).apply {
            this.adapter = this@MainActivity.adapter
            this.emptyView = emptyText
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
            setOnItemClickListener { _, _, position, _ ->
                launchVirtualApp(this@MainActivity.adapter.getItem(position))
            }
            setOnItemLongClickListener { _, _, position, _ ->
                showAppOptionsDialog(this@MainActivity.adapter.getItem(position))
                true
            }
        }

        root.addView(microgCard)
        root.addView(statusText)
        root.addView(actionRow)
        root.addView(searchBox)
        root.addView(listView)
        root.addView(emptyText)
        setContentView(root)

        // Restore the typed filter across rotation (the EditText has no id, so the framework won't).
        savedInstanceState?.getString(STATE_QUERY)?.let { searchBox.setText(it) }
        updateEmptyText()

        // Only act on a shortcut when freshly launched: after rotation the same Intent is replayed
        // and would otherwise start the virtual app again.
        if (savedInstanceState == null) handleShortcutIntent(intent)

        // A process kill mid-import leaves temp folders behind; sweep old ones.
        lifecycleScope.launch(Dispatchers.IO) { SplitApkExtractor.cleanupStale(applicationContext) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_QUERY, searchBox.text?.toString().orEmpty())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShortcutIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (!loadedOnce) {
            // Single load path: auto-freeze (if enabled) and list refresh run together, off-thread.
            refreshInstalledApps(autoFreeze = true)
        } else {
            // Coming back from a dialog or a sandboxed app: the list can't have changed, so only
            // the (cheap, off-thread, no-op when disabled) auto-freeze needs to run.
            lifecycleScope.launch(Dispatchers.IO) {
                SandboxBridge.autoFreezeBackgroundApps(this@MainActivity, null)
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, 1, 0, "Auto-Freeze Settings")
        menu.add(0, 2, 1, "Virtual Location (Mock GPS)")
        menu.add(0, 3, 2, "Diagnostic Logs")
        menu.add(0, 4, 3, "Device Identity")
        menu.add(0, 5, 4, "Google Mode (own APKs)")
        menu.add(0, 6, 5, "Memory")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            1 -> { showAutoFreezeDialog(); true }
            2 -> { showMockGpsDialog(); true }
            3 -> { startActivity(Intent(this, LogViewerActivity::class.java)); true }
            4 -> { showDeviceIdentityDialog(); true }
            5 -> { showGoogleModeDialog(); true }
            6 -> { showMemoryDialog(); true }
            else -> super.onOptionsItemSelected(item)
        }
    }

    // ------------------------------------------------------------ Google mode (own APKs)

    private fun showInfoDialog(title: String, message: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton("OK", null).show()
    }

    private fun showGoogleModeDialog() {
        val state = when (SandboxPrefs.getStackMode(this)) {
            StackMode.GOOGLE -> "Google's apps are installed."
            StackMode.MICROG -> "microG is installed."
            StackMode.NONE -> "No Google-services provider is installed."
        }
        AlertDialog.Builder(this)
            .setTitle("Google mode")
            .setMessage(
                "$state\n\nTinyBox can install Google's own Play services, Services Framework and " +
                    "Play Store inside the sandbox, but it cannot supply them: they are Google's " +
                    "proprietary apps. Download the three APKs yourself (the build this phone can run, " +
                    "usually 32-bit) and select all three together.\n\n" +
                    "Installing replaces microG and deletes its data. Google may restrict sign-ins from " +
                    "an unfamiliar device. This mode is untested."
            )
            .setPositiveButton("Choose APKs") { _, _ -> googlePicker.launch(arrayOf("*/*")) }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun beginGoogleImport(uris: List<Uri>) {
        if (importing) {
            toast("Another install is already running.")
            return
        }
        importing = true
        microgBtn.isEnabled = false
        statusText.text = "Checking the Google APKs..."
        lifecycleScope.launch {
            val staged = withContext(Dispatchers.IO) { GoogleStackManager.stage(this@MainActivity, uris) }
            val problem = staged.problem
            if (problem != null) {
                withContext(Dispatchers.IO) { GoogleStackManager.discard(staged) }
                finishGoogleBusy()
                showInfoDialog("Cannot install these files", problem)
                return@launch
            }
            val replacing = SandboxPrefs.getStackMode(this@MainActivity) != StackMode.NONE ||
                MicroGPlan.PKG_GMS in installedVersions()
            val list = staged.groups.joinToString("\n") { "• ${GoogleStackPlan.label(it.pkg)}  (${it.name})" }
            val note = if (replacing) "\n\nThis replaces the current Google-services provider and deletes its data." else ""
            AlertDialog.Builder(this@MainActivity)
                .setTitle("Install Google apps?")
                .setMessage(list + note)
                .setPositiveButton("Install") { _, _ -> runGoogleInstall(staged) }
                .setNegativeButton("Cancel") { _, _ -> cancelGoogleImport(staged) }
                .setOnCancelListener { cancelGoogleImport(staged) }
                .show()
        }
    }

    private fun cancelGoogleImport(staged: GoogleStackManager.Staged) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { GoogleStackManager.discard(staged) }
            finishGoogleBusy()
        }
    }

    private fun runGoogleInstall(staged: GoogleStackManager.Staged) {
        statusText.text = "Installing Google apps..."
        lifecycleScope.launch {
            try {
                val report = withContext(Dispatchers.IO) {
                    try {
                        GoogleStackManager.install(this@MainActivity, staged)
                    } catch (e: Exception) {
                        MicroGManager.Report(false, "Install error: ${e.message ?: e.javaClass.simpleName}", emptyList())
                    } finally {
                        GoogleStackManager.discard(staged)
                    }
                }
                statusText.text = report.message
                toast(report.message, long = true)
                refreshInstalledApps()
            } finally {
                finishGoogleBusy()
            }
        }
    }

    private fun finishGoogleBusy() {
        importing = false
        renderMicroG()
    }

    private fun confirmRemoveGoogle(thenMicroG: Boolean) {
        AlertDialog.Builder(this)
            .setTitle("Remove Google apps?")
            .setMessage("Play services, the Services Framework and the Play Store are deleted from the sandbox, with their data.")
            .setPositiveButton("Remove") { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) { GoogleStackManager.removeAll(this@MainActivity) }
                    refreshInstalledApps()
                    if (thenMicroG) installMicroG(force = false)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ------------------------------------------------------------ memory

    private fun showMemoryDialog() {
        lifecycleScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { MemoryProbe.report(applicationContext) }
                    .getOrElse { "Could not read memory use: ${it.message ?: it.javaClass.simpleName}" }
            }
            AlertDialog.Builder(this@MainActivity)
                .setTitle("Memory")
                .setMessage(text)
                .setPositiveButton("Stop idle apps") { _, _ ->
                    lifecycleScope.launch {
                        val n = withContext(Dispatchers.IO) {
                            SandboxBridge.stopAll(
                                SandboxBridge.getInstalledPackageNames(),
                                SandboxPrefs.getFreezeWhitelist(this@MainActivity)
                            )
                        }
                        toast("Stopped $n app(s). Whitelisted apps keep running.")
                    }
                }
                .setNegativeButton("Close", null)
                .show()
        }
    }

    // ------------------------------------------------------------ device identity

    private fun showDeviceIdentityDialog() {
        val presets = DeviceProfiles.PRESETS
        val labels = (listOf("Off: your real phone (${android.os.Build.MODEL})") + presets.map { it.label }).toTypedArray()
        var checked = presets.indexOfFirst { it.id == SandboxPrefs.getIdentityProfileId(this) } + 1
        AlertDialog.Builder(this)
            .setTitle("Device identity")
            .setSingleChoiceItems(labels, checked) { _, which -> checked = which }
            .setPositiveButton("Next") { _, _ ->
                if (checked == 0) saveDeviceIdentity("", IdentityScope.GOOGLE)
                else chooseIdentityScope(presets[checked - 1])
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun chooseIdentityScope(profile: DeviceProfile) {
        val scopes = listOf(IdentityScope.GOOGLE, IdentityScope.ALL)
        val options = arrayOf("Google services only (recommended)", "Every sandboxed app")
        AlertDialog.Builder(this)
            .setTitle("Show ${profile.label} to")
            .setItems(options) { _, which -> saveDeviceIdentity(profile.id, scopes[which]) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun saveDeviceIdentity(profileId: String, scope: IdentityScope) {
        SandboxPrefs.setIdentity(this, profileId, scope)
        lifecycleScope.launch {
            val message = withContext(Dispatchers.IO) {
                runCatching { DeviceIdentityStore.sync(applicationContext) }
                    .getOrElse { "Could not save the device identity: ${it.message ?: it.javaClass.simpleName}" }
            }
            statusText.text = message
            toast(
                if (profileId.isEmpty()) message
                else "$message Affected apps were stopped. This does not make the phone certified; Play Integrity checks still fail.",
                long = true
            )
        }
    }

    private fun handleShortcutIntent(intent: Intent?) {
        val pkg = intent?.getStringExtra(EXTRA_LAUNCH_PKG) ?: return
        intent.removeExtra(EXTRA_LAUNCH_PKG) // consume: a pending extra must not relaunch later
        launchByPackage(pkg, "Would launch $pkg")
    }

    private fun launchByPackage(pkg: String, failureMessage: String) {
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) { SandboxBridge.launchApp(pkg) }
            if (!ok) toast(failureMessage)
        }
    }

    private fun toast(msg: String, long: Boolean = false) {
        Toast.makeText(this, msg, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
    }

    // ---------------------------------------------------------------- list loading / filtering

    /**
     * Loads the app list once (labels only; icons are lazy) and derives everything else from it.
     * Previously this called the bridge three times per refresh and loaded every icon each time.
     * A newer refresh cancels an older in-flight one so stale results can't overwrite fresh ones.
     */
    private fun refreshInstalledApps(autoFreeze: Boolean = false) {
        refreshJob?.cancel()
        refreshJob = lifecycleScope.launch {
            val (apps, bundle) = withContext(Dispatchers.IO) {
                if (autoFreeze) SandboxBridge.autoFreezeBackgroundApps(this@MainActivity, null)
                SandboxBridge.getInstalledApps(this@MainActivity) to MicroGManager.bundle(this@MainActivity)
            }
            allApps = apps
            microgBundle = bundle
            loadedOnce = true

            val names = apps.mapTo(HashSet()) { it.packageName }
            if (names != knownPackages) {
                knownPackages = names
                adapter.invalidateIcons() // installs/uninstalls can change icons
            }

            renderMicroG()
            val modeLabel = if (SandboxBridge.BCORE_ACTIVE) "Active" else "Starter (:Bcore commented)"
            val freeze = if (SandboxPrefs.isAutoFreezeEnabled(this@MainActivity)) "ON" else "OFF"
            statusText.text = "Sandbox: $modeLabel  •  Apps: ${apps.size}  •  Auto-Freeze: $freeze"
            applyFilter()
            maybePromptMicroG()
        }
    }

    // ---------------------------------------------------------------- microG

    private fun installedVersions(): Map<String, Long> =
        allApps.associate { it.packageName to it.versionCode }

    /** Updates the card text and its button from the current list + bundle. Cheap, main thread. */
    private fun renderMicroG() {
        val installed = installedVersions()
        if (SandboxPrefs.getStackMode(this) == StackMode.GOOGLE) {
            googleMode = true
            fun tick(pkg: String) = if (pkg in installed) "✓" else "✗"
            microgCardText.text = "Google: Play services ${tick(MicroGPlan.PKG_GMS)}  •  " +
                "Framework ${tick(GoogleStackPlan.PKG_GSF)}  •  Store ${tick(MicroGPlan.PKG_VENDING)}"
            microgBtn.text = "Open Store"
            microgBtn.isEnabled = !importing
            return
        }
        googleMode = false
        val state = MicroGPlan.state(microgBundle, installed)
        microgState = state
        val gms = if (MicroGPlan.PKG_GMS in installed) "✓" else "✗"
        val vending = if (MicroGPlan.PKG_VENDING in installed) "✓" else "✗"
        val version = microgBundle.firstOrNull { it.role == MicroGPlan.ROLE_GMS }?.versionName.orEmpty()

        val (text, button) = when (state) {
            MicroGPlan.State.NOT_BUNDLED ->
                "microG: not installed  •  not bundled in this build" to "Import"
            MicroGPlan.State.NOT_INSTALLED ->
                "microG: not set up  •  bundled $version ready" to "Set up"
            MicroGPlan.State.PARTIAL ->
                "microG: GmsCore $gms  •  Companion $vending  •  setup unfinished" to "Finish"
            MicroGPlan.State.UPDATE_AVAILABLE ->
                "microG: update available ($version)" to "Update"
            MicroGPlan.State.READY ->
                "microG: GmsCore $gms  •  Companion $vending" to "Open"
        }
        val warn = if (state == MicroGPlan.State.READY && SandboxBridge.BCORE_ACTIVE &&
            !SandboxBridge.SIGNATURE_SPOOFING
        ) "\n⚠ Needs signature spoofing in :Bcore to work for other apps" else ""
        microgCardText.text = text + warn
        microgBtn.text = button
        microgBtn.isEnabled = !importing
    }

    private fun onMicroGButton() {
        if (googleMode) {
            launchByPackage(MicroGPlan.PKG_VENDING, "The Play Store is not installed.")
            return
        }
        when (microgState) {
            MicroGPlan.State.READY ->
                launchByPackage(SandboxBridge.PKG_MICROG_GMS, "Could not open microG Settings.")
            MicroGPlan.State.NOT_BUNDLED -> manyPicker.launch(arrayOf("*/*"))
            else -> installMicroG(force = false)
        }
    }

    private fun showMicroGOptions() {
        if (googleMode) {
            AlertDialog.Builder(this)
                .setTitle("Google apps")
                .setItems(arrayOf("Switch back to microG", "Remove Google apps")) { _, which ->
                    if (which == 0) confirmRemoveGoogle(thenMicroG = true) else confirmRemoveGoogle(thenMicroG = false)
                }
                .show()
            return
        }
        val options = arrayOf("Reinstall bundled microG (repair)", "Open microG Settings", "Clear microG data")
        AlertDialog.Builder(this)
            .setTitle("microG")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> installMicroG(force = true)
                    1 -> launchByPackage(SandboxBridge.PKG_MICROG_GMS, "microG is not installed yet.")
                    2 -> confirmClearData(VirtualAppInfo("microG GmsCore", SandboxBridge.PKG_MICROG_GMS))
                }
            }
            .show()
    }

    private fun installMicroG(force: Boolean) {
        if (importing) {
            toast("Another install is already running.")
            return
        }
        importing = true
        microgBtn.isEnabled = false
        statusText.text = "Installing microG..."
        lifecycleScope.launch {
            try {
                val report = withContext(Dispatchers.IO) {
                    try {
                        MicroGManager.installOrRepair(this@MainActivity, force)
                    } catch (e: Exception) {
                        MicroGManager.Report(false, "microG install error: ${e.message ?: e.javaClass.simpleName}", emptyList())
                    }
                }
                if (report.ok) SandboxPrefs.setStackMode(this@MainActivity, StackMode.MICROG)
                statusText.text = report.message
                toast(report.message, long = true)
                // Whatever was installed before a failure is still worth showing.
                refreshInstalledApps()
            } finally {
                importing = false
                microgBtn.isEnabled = true
            }
        }
    }

    /** Offers setup once per bundled microG version; the card stays available afterwards. */
    private fun maybePromptMicroG() {
        if (isFinishing || isDestroyed || !SandboxBridge.BCORE_ACTIVE || googleMode) return
        val needsAction = microgState == MicroGPlan.State.NOT_INSTALLED ||
            microgState == MicroGPlan.State.PARTIAL ||
            microgState == MicroGPlan.State.UPDATE_AVAILABLE
        if (!needsAction || microgBundle.isEmpty()) return
        val key = MicroGPlan.promptKey(microgBundle)
        if (SandboxPrefs.getMicroGPromptedVersion(this) == key) return
        SandboxPrefs.setMicroGPromptedVersion(this, key)

        val mb = (MicroGPlan.totalBytes(microgBundle) + 512 * 1024) / (1024 * 1024)
        val update = microgState == MicroGPlan.State.UPDATE_AVAILABLE
        AlertDialog.Builder(this)
            .setTitle(if (update) "Update microG?" else "Set up microG?")
            .setMessage(
                "TinyBox includes microG (~$mb MB), an open-source replacement for Google Play " +
                    "services, so sandboxed apps that expect Google services can run. " +
                    "It installs into the sandbox only."
            )
            .setPositiveButton(if (update) "Update" else "Install") { _, _ -> installMicroG(force = false) }
            .setNegativeButton("Later", null)
            .show()
    }

    private fun applyFilter() {
        val q = Validation.normalizeQuery(searchBox.text?.toString().orEmpty())
        val filtered = if (q.isEmpty()) allApps else allApps.filter { Validation.matches(it.searchKey, q) }
        // Personal compatibility notes ("works" / "doesn't work") are shown as a suffix.
        adapter.submitList(filtered.map {
            when (SandboxPrefs.getCompatMark(this, it.packageName)) {
                "ok" -> it.copy(label = it.label + "  ✓")
                "bad" -> it.copy(label = it.label + "  ✗")
                else -> it
            }
        })
        updateEmptyText()
    }

    private fun updateEmptyText() {
        val q = searchBox.text?.toString()?.trim().orEmpty()
        emptyText.text = if (q.isNotEmpty() && allApps.isNotEmpty()) {
            "No sandboxed apps match \"$q\"."
        } else {
            "No sandboxed apps installed yet.\nTap 'Import APK' for .apk / .apks / .xapk / .apkm bundles\nor 'Clone App' to copy an existing device app."
        }
    }

    // ---------------------------------------------------------------- import / clone / freeze

    private fun importApkOrBundle(uri: Uri) {
        if (importing) {
            toast("An import is already running.")
            return
        }
        importing = true
        statusText.text = "Processing APK / split bundle..."
        lifecycleScope.launch {
            try {
                val message = withContext(Dispatchers.IO) { installUriBlocking(uri) }
                statusText.text = message
                toast(message, long = true)
                refreshInstalledApps()
            } finally {
                importing = false
                renderMicroG() // re-enable the card button
            }
        }
    }

    /** Extracts one picked file (APK or bundle) and installs it. Blocking: Dispatchers.IO only. */
    private fun installUriBlocking(uri: Uri): String {
        var result: ExtractResult? = null
        return try {
            result = SplitApkExtractor.extractToTemp(this, uri)
            when (result.apks.size) {
                0 -> "No APK files found in the selected file."
                1 -> SandboxBridge.installApkFile(this, result.apks.first())
                else -> SandboxBridge.installSplitApks(this, result.apks)
            }
        } catch (e: Exception) {
            "Import error: ${e.message ?: e.javaClass.simpleName}"
        } finally {
            result?.tempDir?.deleteRecursively()
        }
    }

    /** Several files at once (e.g. microG's two APKs). Core services go first, whatever the pick order. */
    private fun importManyApks(uris: List<Uri>) {
        if (uris.size == 1) {
            importApkOrBundle(uris[0])
            return
        }
        if (importing) {
            toast("An import is already running.")
            return
        }
        importing = true
        statusText.text = "Importing ${uris.size} files..."
        lifecycleScope.launch {
            try {
                val lines = withContext(Dispatchers.IO) {
                    uris.map { it to SplitApkExtractor.getDisplayName(this@MainActivity, it) }
                        .sortedBy { if ("gms" in it.second.lowercase()) 0 else 1 }
                        .map { (uri, name) -> "$name: ${installUriBlocking(uri)}" }
                }
                val message = lines.joinToString("\n")
                statusText.text = lines.last()
                toast(message, long = true)
                refreshInstalledApps()
            } finally {
                importing = false
                renderMicroG()
            }
        }
    }

    private fun showCloneDialog() {
        lifecycleScope.launch {
            // Resolve each label once, off the main thread (it was previously resolved twice per
            // app, including inside the sort comparator, on the UI thread).
            val entries = withContext(Dispatchers.IO) {
                val pm = packageManager
                pm.getInstalledApplications(0)
                    .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 && it.packageName != packageName }
                    .map { it.packageName to it.loadLabel(pm).toString() }
                    .sortedBy { it.second.lowercase() }
            }

            if (entries.isEmpty()) {
                toast("No user-installed apps found to clone.")
                return@launch
            }

            val labels = entries.map { "${it.second}\n${it.first}" }.toTypedArray()
            AlertDialog.Builder(this@MainActivity)
                .setTitle("Clone Existing Device App")
                .setItems(labels) { _, which ->
                    val pkg = entries[which].first
                    lifecycleScope.launch {
                        val msg = withContext(Dispatchers.IO) { SandboxBridge.cloneInstalledApp(pkg) }
                        toast(msg)
                        refreshInstalledApps()
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun freezeAllApps() {
        val packages = allApps.map { it.packageName }
        lifecycleScope.launch {
            val count = withContext(Dispatchers.IO) {
                SandboxBridge.stopAll(packages, SandboxPrefs.getFreezeWhitelist(this@MainActivity))
            }
            toast("Froze $count app(s) (whitelist preserved).")
        }
    }

    private fun launchVirtualApp(item: VirtualAppInfo) {
        launchByPackage(item.packageName, "Would launch ${item.packageName}")
    }

    // ---------------------------------------------------------------- per-app options

    private fun showAppOptionsDialog(item: VirtualAppInfo) {
        val whitelisted = SandboxPrefs.getFreezeWhitelist(this).contains(item.packageName)
        val options = arrayOf(
            "Freeze / Force Stop",
            "Clear Cache",
            "Clear Data",
            "Pin Home Screen Shortcut",
            "Device Spoofing",
            if (whitelisted) "Remove from Auto-Freeze Whitelist" else "Add to Auto-Freeze Whitelist",
            "Compatibility Note",
            "Uninstall"
        )
        AlertDialog.Builder(this)
            .setTitle(item.label)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> lifecycleScope.launch {
                        withContext(Dispatchers.IO) { SandboxBridge.stopApp(item.packageName) }
                        toast("Froze ${item.label}")
                    }
                    1 -> lifecycleScope.launch {
                        toast(withContext(Dispatchers.IO) {
                            SandboxBridge.clearCache(this@MainActivity, item.packageName)
                        })
                    }
                    2 -> confirmClearData(item)
                    3 -> pinShortcut(item)
                    4 -> showSpoofDialog(item)
                    5 -> {
                        val added = SandboxPrefs.toggleFreezeWhitelist(this, item.packageName)
                        toast(if (added) "Whitelisted ${item.label}" else "Removed ${item.label} from whitelist")
                    }
                    6 -> showCompatDialog(item)
                    7 -> confirmUninstall(item)
                }
            }
            .show()
    }

    private fun showCompatDialog(item: VirtualAppInfo) {
        val marks = listOf("ok", "bad", "")
        AlertDialog.Builder(this)
            .setTitle("How does ${item.label.removeSuffix("  ✓").removeSuffix("  ✗")} run?")
            .setItems(arrayOf("Works for me  ✓", "Doesn't work  ✗", "Clear note")) { _, which ->
                SandboxPrefs.setCompatMark(this, item.packageName, marks[which])
                applyFilter()
            }
            .show()
    }

    private fun confirmClearData(item: VirtualAppInfo) {
        AlertDialog.Builder(this)
            .setTitle("Clear data for ${item.label}?")
            .setMessage("This permanently deletes the app's data inside TinyBox (accounts, settings, files).")
            .setPositiveButton("Clear Data") { _, _ ->
                lifecycleScope.launch {
                    toast(withContext(Dispatchers.IO) { SandboxBridge.clearData(item.packageName) })
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pinShortcut(item: VirtualAppInfo) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(this)) {
            toast("Launcher does not support pinned shortcuts.")
            return
        }
        lifecycleScope.launch {
            // Use the app's real icon when available (falls back to the generic one).
            val bitmap = withContext(Dispatchers.IO) {
                runCatching { SandboxBridge.loadIcon(this@MainActivity, item.packageName)?.toBitmap(dp(48), dp(48)) }
                    .getOrNull()
            }
            val icon = if (bitmap != null) {
                IconCompat.createWithBitmap(bitmap)
            } else {
                IconCompat.createWithResource(this@MainActivity, android.R.drawable.sym_def_app_icon)
            }
            val launchIntent = Intent(this@MainActivity, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                putExtra(EXTRA_LAUNCH_PKG, item.packageName)
            }
            val shortcut = ShortcutInfoCompat.Builder(this@MainActivity, "tinybox_${item.packageName}")
                .setShortLabel(item.label)
                .setLongLabel(item.label)
                .setIcon(icon)
                .setIntent(launchIntent)
                .build()
            ShortcutManagerCompat.requestPinShortcut(this@MainActivity, shortcut, null)
        }
    }

    // ---------------------------------------------------------------- forms

    /**
     * Shows [view] in a Save/Cancel dialog. [onSave] returns true to close, or false to keep the
     * dialog open (after flagging the bad field) instead of silently discarding what was typed.
     */
    private fun showFormDialog(title: String, view: View, onSave: () -> Boolean) {
        val dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(view)
            .setPositiveButton("Save", null) // real handler below so we can veto the dismiss
            .setNegativeButton("Cancel", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (onSave()) dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun formLayout() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(12), dp(20), dp(4))
    }

    private fun showSpoofDialog(item: VirtualAppInfo) {
        val current = SandboxPrefs.getSpoofProfile(this, item.packageName)
        val layout = formLayout()
        val enableBox = CheckBox(this).apply {
            text = "Enable per-app spoofing"
            isChecked = current.enabled
        }
        val mfgInput = EditText(this).apply {
            hint = "Manufacturer (e.g., Google)"
            setSingleLine(true)
            setText(current.manufacturer)
        }
        val modelInput = EditText(this).apply {
            hint = "Model (e.g., Pixel 6)"
            setSingleLine(true)
            setText(current.model)
        }
        val aidInput = EditText(this).apply {
            hint = "Android ID (saved, not applied yet)"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setText(current.androidId)
        }
        layout.addView(enableBox)
        layout.addView(mfgInput)
        layout.addView(modelInput)
        layout.addView(aidInput)

        showFormDialog("Device Spoof: ${item.label}", layout) {
            val androidId = Validation.normalizeAndroidId(aidInput.text.toString())
            if (androidId == null) {
                aidInput.error = "Must be exactly 16 hex characters (0-9, a-f)"
                false
            } else {
                SandboxPrefs.saveSpoofProfile(
                    this,
                    item.packageName,
                    DeviceSpoofProfile(
                        enabled = enableBox.isChecked,
                        manufacturer = mfgInput.text.toString().trim(),
                        model = modelInput.text.toString().trim(),
                        androidId = androidId
                    )
                )
                toast("Spoof profile saved for ${item.label}. The app was stopped; it applies on its next start.")
                lifecycleScope.launch {
                    val message = withContext(Dispatchers.IO) {
                        runCatching { DeviceIdentityStore.sync(applicationContext) }
                            .getOrElse { "Could not apply the profile: ${it.message ?: it.javaClass.simpleName}" }
                    }
                    statusText.text = message
                }
                true
            }
        }
    }

    private fun showAutoFreezeDialog() {
        val box = CheckBox(this).apply {
            text = "Auto-freeze background sandbox apps on exit"
            isChecked = SandboxPrefs.isAutoFreezeEnabled(this@MainActivity)
            setPadding(dp(20), dp(16), dp(20), dp(8))
        }
        AlertDialog.Builder(this)
            .setTitle("Auto-Freeze Settings")
            .setView(box)
            .setMessage("Whitelisted apps (default: microG GmsCore & Companion) stay alive. Long-press any app to toggle its whitelist status.")
            .setPositiveButton("Save") { _, _ ->
                SandboxPrefs.setAutoFreezeEnabled(this, box.isChecked)
                refreshInstalledApps()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showMockGpsDialog() {
        val current = SandboxPrefs.getMockLocation(this)
        val layout = formLayout()
        val enableBox = CheckBox(this).apply {
            text = "Enable Virtual Location (Mock GPS)"
            isChecked = current.enabled
        }
        val decimal = InputType.TYPE_CLASS_NUMBER or
            InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        val latInput = EditText(this).apply {
            hint = "Latitude (-90 to 90)"
            inputType = decimal
            setText(current.latitude.toString())
        }
        val lngInput = EditText(this).apply {
            hint = "Longitude (-180 to 180)"
            inputType = decimal
            setText(current.longitude.toString())
        }
        layout.addView(enableBox)
        layout.addView(latInput)
        layout.addView(lngInput)

        showFormDialog("Virtual Location", layout) {
            // Previously an invalid value silently fell back to the old coordinate, and an
            // out-of-range one (e.g. latitude 200) was saved as-is.
            val lat = Validation.parseLatitude(latInput.text.toString())
            val lng = Validation.parseLongitude(lngInput.text.toString())
            if (lat == null) latInput.error = "Enter a number from -90 to 90"
            if (lng == null) lngInput.error = "Enter a number from -180 to 180"
            if (lat == null || lng == null) {
                false
            } else {
                SandboxPrefs.saveMockLocation(this, MockLocationConfig(enableBox.isChecked, lat, lng))
                toast("Mock GPS saved ($lat, $lng)")
                true
            }
        }
    }

    private fun confirmUninstall(item: VirtualAppInfo) {
        AlertDialog.Builder(this)
            .setTitle("Uninstall ${item.label}?")
            .setMessage("Remove ${item.packageName} from TinyBox?")
            .setPositiveButton("Uninstall") { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) { SandboxBridge.uninstallApp(this@MainActivity, item.packageName) }
                    refreshInstalledApps()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
