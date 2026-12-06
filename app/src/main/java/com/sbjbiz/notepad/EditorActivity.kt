package com.sbjbiz.notepad

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.text.style.URLSpan
import android.text.util.Linkify
import android.util.TypedValue
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.EditText
import android.widget.Toast
import kotlin.math.abs

class EditorActivity : LockedActivity() {
    private lateinit var db: Db
    private lateinit var edit: EditText
    private var id = 0L
    private var saved = ""
    private var discarded = false

    // Web and email only: phone-number links would turn every number code in a note into a dialer link.
    private val linkify = Runnable { Linkify.addLinks(edit.text, Linkify.WEB_URLS or Linkify.EMAIL_ADDRESSES) }

    // Save a second after typing stops, so a crash or a dead battery loses at most that second.
    // Blank text waits for leaving the editor, where an emptied note is removed.
    private val autosave = Runnable { if (edit.text.isNotBlank()) save() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_editor)
        actionBar?.setDisplayHomeAsUpEnabled(true)
        title = ""
        db = Db(this)
        edit = findViewById(R.id.edit)
        edit.setTextSize(TypedValue.COMPLEX_UNIT_SP, app.textSize.toFloat())

        // After rotation, pick up the id the first instance already saved under.
        id = savedInstanceState?.getLong("id") ?: intent.getLongExtra("id", 0L)
        val note = if (id > 0) db.note(id) else null
        if (note != null) {
            saved = note.text
            if (savedInstanceState == null) edit.setText(note.text)
        } else {
            id = 0L
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
            edit.requestFocus()
        }
        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable) {
                edit.removeCallbacks(autosave)
                edit.postDelayed(autosave, 1000)
                if (app.links) {
                    edit.removeCallbacks(linkify)
                    edit.postDelayed(linkify, 300)
                }
            }
        })
        if (app.links) enableLinks()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun enableLinks() {
        linkify.run()
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var downAt = 0L
        edit.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; downAt = e.eventTime }
                MotionEvent.ACTION_UP -> {
                    val tap = abs(e.x - downX) < slop && abs(e.y - downY) < slop &&
                            e.eventTime - downAt < ViewConfiguration.getLongPressTimeout()
                    val url = if (tap && !edit.hasSelection()) linkAt(e) else null
                    if (url != null) {
                        edit.cancelLongPress() // we swallow this UP, so stop the pending text-selection long-press
                        openLink(url)
                        return@setOnTouchListener true
                    }
                }
            }
            false
        }
    }

    /** The link under the finger, or null when the tap is on plain text or past the end of the line. */
    private fun linkAt(e: MotionEvent): String? {
        val layout = edit.layout ?: return null
        val x = e.x - edit.totalPaddingLeft + edit.scrollX
        val line = layout.getLineForVertical((e.y - edit.totalPaddingTop + edit.scrollY).toInt())
        if (x < layout.getLineLeft(line) || x > layout.getLineRight(line)) return null
        val off = layout.getOffsetForHorizontal(line, x)
        val text = edit.text
        return text.getSpans(off, off, URLSpan::class.java)
            .firstOrNull { text.getSpanStart(it) <= off && off < text.getSpanEnd(it) }?.url
    }

    private fun openLink(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "No app can open this link", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        save()
        super.onSaveInstanceState(out)
        out.putLong("id", id)
    }

    override fun onPause() {
        super.onPause()
        save()
    }

    /** Saves only when the text changed, so opening a note doesn't bump its date. */
    private fun save() {
        if (discarded) return
        val text = edit.text.toString()
        if (text == saved) return
        if (text.isBlank()) {
            if (id > 0) db.purge(id) // emptied note: nothing worth keeping in the bin
            id = 0L
        } else {
            id = db.save(id, text)
        }
        saved = text
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_editor, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> finish()
            R.id.delete -> {
                save()
                if (id > 0) {
                    db.setDeleted(id, true)
                    Toast.makeText(this, "Moved to recycle bin", Toast.LENGTH_SHORT).show()
                }
                discarded = true
                finish()
            }
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }
}
