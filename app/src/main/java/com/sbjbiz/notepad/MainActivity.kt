package com.sbjbiz.notepad

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.ListView
import android.widget.SearchView
import android.widget.TextView
import android.widget.Toast
import android.widget.Toolbar
import java.text.DateFormat
import java.util.Date
import javax.crypto.AEADBadTagException

class MainActivity : LockedActivity() {
    private lateinit var db: Db
    private lateinit var adapter: NoteAdapter
    private lateinit var fab: View
    private lateinit var empty: TextView
    private lateinit var binBar: View
    private lateinit var drawer: View
    private lateinit var scrim: View
    private var bin = false
    private var query = ""
    private var recovering = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        db = Db(this)
        bin = savedInstanceState?.getBoolean("bin") ?: false

        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setActionBar(toolbar)
        toolbar.setNavigationOnClickListener { openDrawer() }

        adapter = NoteAdapter(this)
        fab = findViewById(R.id.fab)
        empty = findViewById(R.id.empty)
        binBar = findViewById(R.id.bin_bar)
        drawer = findViewById(R.id.drawer)
        scrim = findViewById(R.id.scrim)

        val list = findViewById<ListView>(R.id.list)
        list.adapter = adapter
        list.emptyView = empty
        list.setOnItemClickListener { _, _, pos, _ ->
            val n = adapter.getItem(pos)!!
            if (bin) binDialog(n) else open(n.id)
        }
        fab.setOnClickListener { open(0) }
        findViewById<View>(R.id.empty_bin).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Empty recycle bin?")
                .setMessage("These notes will be deleted forever.")
                .setPositiveButton("Empty bin") { _, _ -> db.emptyBin(); refresh() }
                .setNegativeButton("Cancel", null)
                .show()
        }

        scrim.setOnClickListener { closeDrawer() }
        findViewById<View>(R.id.nav_notes).setOnClickListener { show(false) }
        findViewById<View>(R.id.nav_bin).setOnClickListener { show(true) }
        findViewById<View>(R.id.nav_settings).setOnClickListener {
            closeDrawer()
            startActivity(Intent(this, SettingsActivity::class.java))
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putBoolean("bin", bin)
    }

    override fun onUnlocked() = refresh()

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            drawer.visibility == View.VISIBLE -> closeDrawer()
            bin -> show(false)
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    private fun show(recycleBin: Boolean) {
        bin = recycleBin
        refresh()
        closeDrawer()
    }

    private fun refresh() {
        val notes = try {
            db.notes(bin, query)
        } catch (e: AEADBadTagException) {
            return showRecovery() // the note key really is gone or wrong
        } catch (e: Exception) {
            // Anything else (e.g. a Keystore hiccup) may pass, so never offer to wipe for it.
            Toast.makeText(this, "Couldn't open your notes right now. Try again.", Toast.LENGTH_LONG).show()
            return
        }
        adapter.sizeSp = app.textSize
        adapter.clear()
        adapter.addAll(notes)
        val inBin = db.count(true)
        title = if (bin) "Recycle bin" else "NotePad"
        fab.visibility = if (bin) View.GONE else View.VISIBLE
        binBar.visibility = if (bin && inBin > 0) View.VISIBLE else View.GONE
        empty.text = when {
            query.isNotBlank() -> "No matches"
            bin -> "Recycle bin is empty"
            else -> "No notes yet"
        }
        findViewById<TextView>(R.id.count_notes).text = db.count(false).toString()
        findViewById<TextView>(R.id.count_bin).text = inBin.toString()
        findViewById<View>(R.id.nav_notes).isActivated = !bin
        findViewById<View>(R.id.nav_bin).isActivated = bin
    }

    private fun open(id: Long) =
        startActivity(Intent(this, EditorActivity::class.java).putExtra("id", id))

    // --- Drawer ---

    private val hiddenX get() = if (drawer.layoutDirection == View.LAYOUT_DIRECTION_RTL) drawer.width.toFloat() else -drawer.width.toFloat()

    private fun openDrawer() {
        drawer.translationX = hiddenX
        drawer.visibility = View.VISIBLE
        scrim.visibility = View.VISIBLE
        drawer.animate().translationX(0f).setDuration(240).setInterpolator(DecelerateInterpolator(2f)).start()
        scrim.animate().alpha(1f).setDuration(240).start()
    }

    private fun closeDrawer() {
        if (drawer.visibility != View.VISIBLE) return
        drawer.animate().translationX(hiddenX).setDuration(200).setInterpolator(DecelerateInterpolator())
            .withEndAction { drawer.visibility = View.INVISIBLE }.start()
        scrim.animate().alpha(0f).setDuration(200).withEndAction { scrim.visibility = View.GONE }.start()
    }

    // --- Search ---

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_main, menu)
        val search = menu.findItem(R.id.search).actionView as SearchView
        search.queryHint = "Search notes"
        search.imeOptions = search.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        search.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(q: String) = true
            override fun onQueryTextChange(q: String): Boolean {
                query = q
                refresh()
                return true
            }
        })
        return true
    }

    // --- Recovery ---

    // The key that seals the notes is gone (moved to a new phone, or a broken system update).
    // Offer a way out instead of crashing on every launch.
    private fun showRecovery() {
        if (recovering) return
        recovering = true
        AlertDialog.Builder(this)
            .setTitle("Can't open your notes")
            .setMessage("The key that unlocks your notes is missing on this phone, so they can't be read. " +
                    "This can happen after moving to a new phone or after a system problem.\n\n" +
                    "Restore a backup, or start fresh. Both delete the notes that can't be read.")
            .setCancelable(false)
            .setPositiveButton("Restore backup") { _, _ ->
                startOver()
                startActivity(Intent(this, SettingsActivity::class.java).putExtra("import", true))
            }
            .setNegativeButton("Start fresh") { _, _ -> startOver(); refresh() }
            .setNeutralButton("Close") { _, _ -> recovering = false; finish() }
            .show()
    }

    private fun startOver() {
        Vault.reset(this)
        db.wipe()
        recovering = false
    }

    // --- Recycle bin ---

    private fun binDialog(n: Note) {
        AlertDialog.Builder(this)
            .setTitle(n.text.trim().lineSequence().first().take(60))
            .setItems(arrayOf("Restore", "Delete forever")) { _, which ->
                if (which == 0) db.setDeleted(n.id, false) else db.purge(n.id)
                refresh()
            }
            .show()
    }
}

class NoteAdapter(ctx: Context) : ArrayAdapter<Note>(ctx, 0) {
    private val fmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
    /** Named so it can't be confused with TextView.textSize (pixels) inside apply {}: that mix-up made rows grow. */
    var sizeSp = 15

    override fun getView(pos: Int, convertView: View?, parent: ViewGroup): View {
        val v = convertView ?: LayoutInflater.from(context).inflate(R.layout.item_note, parent, false)
        val n = getItem(pos)!!
        val lines = n.text.trim().lines()
        v.findViewById<TextView>(R.id.title).apply {
            text = lines.first()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp.toFloat())
        }
        val preview = lines.drop(1).firstOrNull { it.isNotBlank() }?.trim()
        v.findViewById<TextView>(R.id.preview).apply {
            text = preview
            visibility = if (preview == null) View.GONE else View.VISIBLE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp - 2f)
        }
        v.findViewById<TextView>(R.id.date).text = fmt.format(Date(n.updated))
        return v
    }
}
