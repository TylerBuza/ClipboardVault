package com.tyler.clipboardvault

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import com.tyler.clipboardvault.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var adapter: ClipAdapter
    private var query: String = ""

    private val storeListener: () -> Unit = { refresh() }

    private val notifPermLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ClipStore.init(this)

        applyEdgeToEdgeInsets()
        setSupportActionBar(binding.toolbar)
        // The title is provided by an explicit TextView inside the toolbar, so
        // suppress the action bar's own (inset-clipped) title rendering.
        supportActionBar?.setDisplayShowTitleEnabled(false)

        adapter = ClipAdapter(
            onCopy = { copyToClipboard(it) },
            onTogglePin = { ClipStore.togglePin(it.id) },
            onDelete = { confirmDelete(it) }
        )
        binding.recycler.layoutManager = LinearLayoutManager(this)
        binding.recycler.adapter = adapter

        binding.searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim().orEmpty()
                refresh()
            }
        })

        binding.statusCard.setOnClickListener { openAccessibilitySettings() }
        binding.batteryCard.setOnClickListener { requestIgnoreBatteryOptimizations() }
        binding.overlayCard.setOnClickListener { requestOverlayPermission() }
        binding.bgInfoCard.setOnClickListener { showBackgroundHelpDialog() }

        requestNotifPermissionIfNeeded()
        ClipboardService.start(this)
    }

    /**
     * On Android 15+ (API 35) apps are edge-to-edge: the window draws behind the
     * status and navigation bars. Pad the content in by the system-bar insets so
     * the toolbar and the last list item are never clipped.
     */
    private fun applyEdgeToEdgeInsets() {
        val basePaddingBottom = binding.recycler.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootLayout) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.rootLayout.updatePadding(left = bars.left, top = bars.top, right = bars.right)
            binding.recycler.updatePadding(bottom = basePaddingBottom + bars.bottom)
            insets
        }
    }

    override fun onResume() {
        super.onResume()
        AppState.onActivityResumed()
        ClipStore.addListener(storeListener)
        updateSetupCards()
        refresh()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Clipboard reads are only permitted once we actually hold window focus
        // (not merely resumed). This is also when an image clip's URI read-grant
        // is available, so this is where we snapshot the current clip.
        if (hasFocus) {
            ClipboardWatcher.capture(this)
            refresh()
        }
    }

    override fun onPause() {
        AppState.onActivityPaused()
        ClipStore.removeListener(storeListener)
        super.onPause()
    }

    private fun refresh() {
        val all = ClipStore.all()
        val filtered = if (query.isEmpty()) {
            all
        } else {
            all.filter { it.text.contains(query, ignoreCase = true) }
        }
        adapter.submitList(filtered)
        binding.emptyView.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun copyToClipboard(item: ClipItem) {
        ClipboardCopier.copy(this, item)
    }

    private fun confirmDelete(item: ClipItem) {
        AlertDialog.Builder(this)
            .setMessage("Delete this clip?")
            .setPositiveButton("Delete") { _, _ -> ClipStore.delete(item.id) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmClearAll() {
        AlertDialog.Builder(this)
            .setTitle("Clear history")
            .setMessage("Delete all clips except pinned ones?")
            .setPositiveButton("Clear") { _, _ -> ClipStore.clearUnpinned() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun hasBackgroundClipboardPermission(): Boolean =
        checkSelfPermission("android.permission.READ_CLIPBOARD_IN_BACKGROUND") ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun backgroundWorks(rooted: Boolean): Boolean =
        rooted ||
            hasBackgroundClipboardPermission() ||
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || // Android 9- allows it outright
            Prefs.isBgConfirmed(this)

    private fun applyBackgroundCards(rooted: Boolean) {
        val hasPerm = hasBackgroundClipboardPermission()
        val osAllows = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
        val bgWorks = backgroundWorks(rooted)

        // The accessibility nag is redundant when background capture already works.
        binding.statusCard.visibility =
            if (bgWorks || isAccessibilityEnabled()) View.GONE else View.VISIBLE

        if (bgWorks) {
            val (title, sub) = when {
                rooted -> "Root background capture is on" to
                    "Clips are recorded in the background from your keyboard's clipboard history."
                hasPerm -> "Background sync unlocked (ADB)" to
                    "The background-clipboard permission is granted — clips save automatically."
                osAllows -> "Background capture is on" to
                    "Android ${Build.VERSION.RELEASE} allows background clipboard access — clips save automatically."
                else -> "Background capture is on" to
                    "Your device allows background clipboard access — clips save automatically."
            }
            binding.bgOnTitle.text = title
            binding.bgOnSubtitle.text = sub
            binding.bgOnCard.visibility = View.VISIBLE
            binding.bgInfoCard.visibility = View.GONE
        } else {
            binding.bgOnCard.visibility = View.GONE
            binding.bgInfoCard.visibility = View.VISIBLE
            binding.bgInfoSubtitle.text =
                "Not automatic on Android ${Build.VERSION.RELEASE}. Tap for save options & ADB setup."
        }
    }

    private fun updateSetupCards() {
        applyBackgroundCards(RootCapture.isRooted())
        // Confirm root off the main thread (exec'ing su can block / prompt).
        Thread {
            val rooted = RootCapture.probe()
            runOnUiThread { applyBackgroundCards(rooted) }
        }.start()
        // statusCard (accessibility) visibility is handled in applyBackgroundCards.
        binding.batteryCard.visibility =
            if (isIgnoringBatteryOptimizations()) View.GONE else View.VISIBLE
        // Only nudge for the floating button if the user still wants it.
        binding.overlayCard.visibility =
            if (Settings.canDrawOverlays(this) || !Prefs.isOverlayEnabled(this)) View.GONE else View.VISIBLE
    }

    private fun requestOverlayPermission() {
        try {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
            Toast.makeText(
                this,
                "Allow \"Clipboard Vault\" to display over other apps",
                Toast.LENGTH_LONG
            ).show()
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
        }
    }

    private fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    @android.annotation.SuppressLint("BatteryLife")
    private fun requestIgnoreBatteryOptimizations() {
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                .setData(Uri.parse("package:$packageName"))
            startActivity(intent)
        } catch (e: Exception) {
            // Some OEM builds block the direct request; fall back to the list.
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            Toast.makeText(
                this,
                "Find \"Clipboard Vault\" and set it to not optimized / unrestricted",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun isAccessibilityEnabled(): Boolean {
        val flat = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val component = "$packageName/${ClipAccessibilityService::class.java.name}"
        return flat.split(':').any { it.equals(component, ignoreCase = true) }
    }

    private fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        Toast.makeText(
            this,
            "Find \"Clipboard Vault\" in the list and turn it on to record in the background",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun requestNotifPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(R.id.action_overlay)?.title =
            if (Prefs.isOverlayEnabled(this)) "Copy popup: ON" else "Copy popup: OFF"
        menu.findItem(R.id.action_save_prompt)?.title =
            if (Prefs.isSavePromptEnabled(this)) "Save prompt on copy: ON" else "Save prompt on copy: OFF"
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_enable -> {
                openAccessibilitySettings(); true
            }
            R.id.action_overlay -> {
                toggleFloatingButton(); true
            }
            R.id.action_save_prompt -> {
                toggleSavePrompt(); true
            }
            R.id.action_bg_help -> {
                showBackgroundHelpDialog(); true
            }
            R.id.action_clear -> {
                confirmClearAll(); true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun toggleSavePrompt() {
        val enabled = !Prefs.isSavePromptEnabled(this)
        Prefs.setSavePromptEnabled(this, enabled)
        Toast.makeText(
            this,
            if (enabled) "Save prompt on copy enabled" else "Save prompt on copy disabled",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun showBackgroundHelpDialog() {
        val cmd = "adb shell pm grant $packageName android.permission.READ_CLIPBOARD_IN_BACKGROUND"
        val message = buildString {
            append("Android ${Build.VERSION.RELEASE} blocks apps from reading the clipboard ")
            append("in the background, so clips can't always be saved automatically.\n\n")
            append("Save a clip without opening the app:\n")
            append("•  Tap the \"Item copied – tap to save\" notification\n")
            append("•  Tap the Save popup that appears when you copy\n\n")
            append("Automatic background sync:\n")
            append("•  Rooted device: works automatically (reads your keyboard's clipboard history).\n")
            append("•  No root — try granting the background permission from a computer:\n")
            append("   1.  Enable Developer options, then USB or Wireless debugging\n")
            append("   2.  Run:\n        $cmd\n")
            append("   3.  Reopen this app — it will detect it automatically.\n\n")
            append("Note: on Android 12+ the system usually blocks this command; if it ")
            append("doesn't take effect, use the save options above.")
        }
        AlertDialog.Builder(this)
            .setTitle("Background sync setup")
            .setMessage(message)
            .setPositiveButton("OK", null)
            .setNeutralButton("Copy command") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("adb command", cmd))
                Toast.makeText(this, "Command copied to clipboard", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun toggleFloatingButton() {
        val enabling = !Prefs.isOverlayEnabled(this)
        Prefs.setOverlayEnabled(this, enabling)
        if (enabling && !Settings.canDrawOverlays(this)) {
            requestOverlayPermission()
        } else {
            ClipboardService.start(this) // reconcile the popup
            Toast.makeText(
                this,
                if (enabling) "Copy popup on" else "Copy popup off",
                Toast.LENGTH_SHORT
            ).show()
        }
        updateSetupCards()
    }
}
