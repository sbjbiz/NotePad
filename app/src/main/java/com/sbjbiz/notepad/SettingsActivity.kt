package com.sbjbiz.notepad

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.util.Linkify
import android.view.MenuItem
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SettingsActivity : LockedActivity() {
    private lateinit var db: Db
    private var exportPassword: CharArray? = null

    private val sizes = arrayOf("Small" to 13, "Default" to 15, "Large" to 17, "Extra large" to 20)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        actionBar?.setDisplayHomeAsUpEnabled(true)
        title = "Settings"
        db = Db(this)

        findViewById<View>(R.id.row_text_size).setOnClickListener { pickTextSize() }

        val lock = findViewById<Switch>(R.id.switch_lock)
        findViewById<View>(R.id.row_lock).setOnClickListener {
            if (!app.lockEnabled && !app.canLock()) {
                toast("Set up a fingerprint, face or screen lock on your phone first")
            } else {
                app.lockEnabled = !app.lockEnabled
                lock.isChecked = app.lockEnabled
            }
        }

        val links = findViewById<Switch>(R.id.switch_links)
        findViewById<View>(R.id.row_links).setOnClickListener {
            app.links = !app.links
            links.isChecked = app.links
        }

        findViewById<View>(R.id.row_export).setOnClickListener { askExportPassword() }
        findViewById<View>(R.id.row_import).setOnClickListener { startImport() }
        // Sent here by the recovery screen to restore a backup straight away.
        if (savedInstanceState == null && intent.getBooleanExtra("import", false)) startImport()

        val version = packageManager.getPackageInfo(packageName, 0).versionName
        val label = "Licenses"
        val footer = SpannableString("NotePad $version  ·  $label")
        val start = footer.length - label.length
        footer.setSpan(object : ClickableSpan() {
            override fun onClick(v: View) = startActivity(Intent(this@SettingsActivity, LicensesActivity::class.java))
        }, start, footer.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        findViewById<TextView>(R.id.footer).apply {
            text = footer
            movementMethod = LinkMovementMethod.getInstance()
        }
    }

    override fun onResume() {
        super.onResume()
        findViewById<Switch>(R.id.switch_lock).isChecked = app.lockEnabled && app.canLock()
        findViewById<Switch>(R.id.switch_links).isChecked = app.links
        findViewById<TextView>(R.id.summary_text_size).text =
            sizes.firstOrNull { it.second == app.textSize }?.first ?: "Default"
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }

    private fun pickTextSize() {
        val current = sizes.indexOfFirst { it.second == app.textSize }.coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Text size")
            .setSingleChoiceItems(sizes.map { it.first }.toTypedArray(), current) { d, which ->
                app.textSize = sizes[which].second
                findViewById<TextView>(R.id.summary_text_size).text = sizes[which].first
                d.dismiss()
            }
            .show()
    }

    // --- Backup ---

    private fun askExportPassword() {
        val pass = passwordField("Password")
        val again = passwordField("Repeat password")
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(24)
            setPadding(pad, dp(8), pad, 0)
            addView(TextView(context).apply {
                text = "Your backup is encrypted with this password. Without it the backup can't be opened, so keep it safe."
                setTextColor(getColor(R.color.text_secondary))
                textSize = 14f
            })
            addView(pass)
            addView(again)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Export backup")
            .setView(box)
            .setPositiveButton("Next", null)
            .setNegativeButton("Cancel", null)
            .show()
        // Validate without closing the dialog on a mistake.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val p = pass.text.toString()
            when {
                p.length < 6 -> pass.error = "Use at least 6 characters"
                p != again.text.toString() -> again.error = "Passwords don't match"
                else -> {
                    exportPassword = p.toCharArray()
                    dialog.dismiss()
                    pick(REQ_EXPORT, Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/octet-stream")
                        .putExtra(Intent.EXTRA_TITLE, "notepad-backup-" +
                                SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".notepad"))
                }
            }
        }
    }

    private fun startImport() =
        pick(REQ_IMPORT, Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"))

    // shortcut: if you leave the app while the file picker is open, it won't re-lock until the picker returns.
    private fun pick(req: Int, intent: Intent) {
        app.gate.holdOpen = true
        startActivityForResult(intent, req)
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        app.gate.holdOpen = false
        val uri = data?.data
        if (res != RESULT_OK || uri == null) {
            exportPassword?.fill(' ')
            exportPassword = null
            return
        }
        if (req == REQ_EXPORT) exportTo(uri) else if (req == REQ_IMPORT) importFrom(uri)
    }

    private fun exportTo(uri: Uri) {
        val password = exportPassword ?: return
        exportPassword = null
        toast("Encrypting backup…")
        // Key derivation is deliberately slow, so keep it off the UI thread.
        Thread {
            val msg = try {
                val (salt, sealed) = BackupCrypto.lock(db.export(), password)
                val file = JSONObject().put("app", "notepad").put("version", 2).put("salt", salt).put("data", sealed)
                contentResolver.openOutputStream(uri, "wt")!!.use { it.write(file.toString().toByteArray()) }
                "Backup saved"
            } catch (e: Exception) {
                "Couldn't save backup"
            } finally {
                password.fill(' ')
            }
            runOnUiThread { toast(msg) }
        }.start()
    }

    private fun importFrom(uri: Uri) {
        val root = try {
            JSONObject(contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() })
                .also { require(it.optString("app") == "notepad") }
        } catch (e: Exception) {
            toast("That file isn't a NotePad backup")
            return
        }
        if (!root.has("data")) return importJson(root.toString()) // older unencrypted backup
        val pass = passwordField("Backup password")
        AlertDialog.Builder(this)
            .setTitle("Import backup")
            .setView(LinearLayout(this).apply { setPadding(dp(24), dp(8), dp(24), 0); addView(pass) })
            .setPositiveButton("Import") { _, _ ->
                val password = pass.text.toString().toCharArray()
                Thread {
                    val json = try {
                        BackupCrypto.unlock(root.getString("salt"), root.getString("data"), password)
                    } catch (e: Exception) { // wrong password (AEADBadTagException) or damaged file
                        null
                    } finally {
                        password.fill(' ')
                    }
                    runOnUiThread { if (json == null) toast("Wrong password, or the file is damaged") else importJson(json) }
                }.start()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun importJson(json: String) {
        try {
            toast("Imported ${db.import(json)} notes")
        } catch (e: Exception) {
            toast("That file isn't a NotePad backup")
        }
    }

    private fun passwordField(hint: String) = EditText(this).apply {
        this.hint = hint
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        setSingleLine()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    companion object {
        const val REQ_EXPORT = 1
        const val REQ_IMPORT = 2
    }
}

/** What NotePad is built from, and the license each part comes under. */
class LicensesActivity : LockedActivity() {
    private val parts = listOf(
        Triple("NotePad", "GPL-3.0", "https://github.com/sbjbiz/NotePad"),
        Triple("Kotlin standard library", "Apache-2.0", "https://github.com/JetBrains/kotlin"),
        Triple("Material Design icons", "Apache-2.0", "https://github.com/google/material-design-icons"),
        Triple("Android platform", "Apache-2.0", "https://source.android.com"),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        actionBar?.setDisplayHomeAsUpEnabled(true)
        title = "Licenses"
        val pad = (20 * resources.displayMetrics.density).toInt()
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, pad)
        }
        list.addView(TextView(this, null, 0, R.style.Notepad_Summary).apply {
            text = "NotePad is free software under the GPL-3.0. You can use, study, share and change it. " +
                    "Read the full text at https://www.gnu.org/licenses/gpl-3.0.html"
            Linkify.addLinks(this, Linkify.WEB_URLS)
        })
        parts.forEach { (name, license, url) ->
            list.addView(TextView(this, null, 0, R.style.Notepad_RowTitle).apply {
                text = name
                setPadding(0, pad, 0, 0)
            })
            list.addView(TextView(this, null, 0, R.style.Notepad_Summary).apply {
                text = "$license  ·  $url"
                Linkify.addLinks(this, Linkify.WEB_URLS)
            })
        }
        setContentView(ScrollView(this).apply { addView(list) })
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }
}
