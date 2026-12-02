package com.example.bac1

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.view.View
import android.webkit.MimeTypeMap
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID

class TeacherLibraryActivity : AppCompatActivity() {

    private class Item(
        val id: String, var title: String, var cat: Int, val stored: String,
        val orig: String, val mime: String, val size: Long, val addedAt: Long
    )

    private val cats = listOf("📕 كتاب", "📝 مذكرة", "📋 امتحان قديم", "📎 أخرى")
    private val maxBytes = 150L * 1024 * 1024
    private val items = ArrayList<Item>()
    private val queue = ArrayList<Uri>()
    private var query = ""
    private var catFilter = -1
    private var busy = false

    private lateinit var container: LinearLayout
    private var listBox: LinearLayout? = null
    private var tvCount: TextView? = null
    private var btnCat: Button? = null
    private val dateFmt = SimpleDateFormat("yyyy/MM/dd", Locale.US)

    private val dir: File get() = File(filesDir, "library").also { it.mkdirs() }
    private val indexFile: File get() = File(filesDir, "library_index.json")

    private val picker =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNullOrEmpty()) return@registerForActivityResult
            if (uris.size > 20) toast("الحد الأقصى 20 ملف في المرة، اخترت أول 20")
            queue.clear()
            queue.addAll(uris.take(20))
            nextInQueue()
        }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun tv(text: String, size: Float = 16f, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(0xFF222222.toInt())
        t.setPadding(0, dp(8), 0, dp(4))
        if (bold) t.setTypeface(null, Typeface.BOLD)
        return t
    }

    // ---------- بحث متسامح مع الكتابة العربي ----------
    private fun norm(s: String): String {
        val digits = "٠١٢٣٤٥٦٧٨٩"
        val sb = StringBuilder()
        for (c0 in s.lowercase()) {
            if (c0 in '\u064B'..'\u065F' || c0 == '\u0640' || c0 == '\u0670') continue
            var c = when (c0) {
                'أ', 'إ', 'آ', 'ٱ' -> 'ا'
                'ى', 'ئ' -> 'ي'
                'ة' -> 'ه'
                'ؤ' -> 'و'
                else -> c0
            }
            val i = digits.indexOf(c)
            if (i >= 0) c = '0' + i
            sb.append(c)
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    private fun fmtSize(b: Long): String = when {
        b >= 1024L * 1024 -> String.format(Locale.US, "%.1f MB", b / 1048576.0)
        b >= 1024L -> "${b / 1024} KB"
        else -> "$b B"
    }

    private fun iconOf(mime: String): String = when {
        mime == "application/pdf" -> "📕"
        mime.startsWith("image/") -> "🖼️"
        mime.contains("word") -> "📝"
        mime.contains("sheet") || mime.contains("excel") -> "📊"
        mime.contains("presentation") || mime.contains("powerpoint") -> "📽️"
        mime.startsWith("text/") -> "📄"
        else -> "📎"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_admin_questions)
        container = findViewById(R.id.adminContainer)
        loadIndex()
        render()
    }

    // ---------- الفهرس ----------
    private fun loadIndex() {
        items.clear()
        try {
            if (!indexFile.exists()) return
            val arr = JSONArray(indexFile.readText())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val stored = o.optString("stored")
                if (stored.isEmpty() || !File(dir, stored).exists()) continue
                items.add(
                    Item(
                        o.optString("id"), o.optString("title"), o.optInt("cat", 3).coerceIn(0, 3),
                        stored, o.optString("orig"), o.optString("mime", "application/octet-stream"),
                        o.optLong("size"), o.optLong("addedAt")
                    )
                )
            }
        } catch (e: Exception) {
        }
    }

    private fun saveIndex() {
        try {
            val arr = JSONArray()
            items.forEach {
                arr.put(
                    JSONObject().put("id", it.id).put("title", it.title).put("cat", it.cat)
                        .put("stored", it.stored).put("orig", it.orig).put("mime", it.mime)
                        .put("size", it.size).put("addedAt", it.addedAt)
                )
            }
            val tmp = File(filesDir, "library_index.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(indexFile)) {
                indexFile.writeText(arr.toString())
                tmp.delete()
            }
        } catch (e: Exception) {
            toast("تعذّر حفظ فهرس المكتبة")
        }
    }

    // ---------- العرض ----------
    private fun render() {
        container.removeAllViews()
        container.addView(tv("🗂️ ملفاتي", 22f, true))
        container.addView(tv("ملفاتك محفوظة على موبايلك ده بس، فاحتفظ بنسخة منها لو هتغيّر الموبايل.", 12f))

        val count = tv("", 13f)
        tvCount = count
        container.addView(count)

        val add = Button(this)
        add.isAllCaps = false
        add.text = "➕ أضف ملفات (كتب، مذكرات...)"
        add.setOnClickListener { if (!busy) picker.launch(arrayOf("*/*")) }
        container.addView(add)

        val search = EditText(this)
        search.hint = "🔍 ابحث بعنوان الملف"
        search.setTextColor(0xFF000000.toInt())
        search.setText(query)
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString() ?: ""
                renderList()
            }

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
        container.addView(search)

        val cb = Button(this)
        cb.isAllCaps = false
        cb.setOnClickListener {
            val names = arrayOf("الكل") + cats.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle("التصنيف")
                .setItems(names) { _, which ->
                    catFilter = which - 1
                    renderList()
                }
                .show()
        }
        btnCat = cb
        container.addView(cb)

        val lb = LinearLayout(this)
        lb.orientation = LinearLayout.VERTICAL
        listBox = lb
        container.addView(lb)

        renderList()
    }

    private fun renderList() {
        val box = listBox ?: return
        box.removeAllViews()
        btnCat?.text = "التصنيف: " + (if (catFilter < 0) "الكل" else cats[catFilter]) + " ▾"
        tvCount?.text = "${items.size} ملف · ${fmtSize(items.sumOf { it.size })}"

        if (items.isEmpty()) {
            box.addView(tv("المكتبة فاضية. اضغط ➕ وضيف أول ملف.", 14f))
            return
        }
        val toks = norm(query).split(" ").filter { it.isNotEmpty() }
        val shown = items.filter { it ->
            val okCat = catFilter < 0 || it.cat == catFilter
            val h = norm(it.title + " " + it.orig + " " + cats[it.cat])
            okCat && (toks.isEmpty() || toks.all { t -> h.contains(t) })
        }.sortedByDescending { it.addedAt }

        if (shown.isEmpty()) {
            box.addView(tv("مفيش نتيجة للبحث.", 14f))
            return
        }
                shown.forEach { item ->
            val b = Button(this)
            b.isAllCaps = false
            b.text = "${iconOf(item.mime)} ${item.title}\n${cats[item.cat]} · ${fmtSize(item.size)} · ${dateFmt.format(item.addedAt)}"
            b.setOnClickListener { itemMenu(item) }
            box.addView(b)
                }
    }

    // ---------- إضافة الملفات ----------
    private fun meta(uri: Uri): Pair<String, Long> {
        var name = ""
        var size = -1L
        try {
            contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0) name = c.getString(ni) ?: ""
                    if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                }
            }
        } catch (e: Exception) {
        }
        if (name.isEmpty()) name = uri.lastPathSegment ?: "ملف"
        return Pair(name, size)
    }

    private fun nextInQueue() {
        if (isFinishing || isDestroyed || queue.isEmpty()) return
        val uri = queue.removeAt(0)
        val (name, size) = meta(uri)
        if (size > maxBytes) {
            toast("الملف \"$name\" أكبر من 150 ميجا، اتسابوا")
            nextInQueue()
            return
        }
        val defTitle = name.substringBeforeLast('.', name)
        val more = if (queue.isEmpty()) "" else " (باقي ${queue.size})"
        infoDialog("🗂️ $name$more", defTitle, 1, "حفظ", "تخطي",
            onOk = { title, cat -> copyIn(uri, name, title, cat) },
            onCancel = { nextInQueue() })
    }

    private fun copyIn(uri: Uri, orig: String, title: String, cat: Int) {
        busy = true
        val dlg = AlertDialog.Builder(this).setMessage("بحفظ الملف في المكتبة...").setCancelable(false).create()
        dlg.show()
        Thread {
            val id = UUID.randomUUID().toString()
            val ext = orig.substringAfterLast('.', "").lowercase().filter { it.isLetterOrDigit() }.take(6)
            val stored = if (ext.isEmpty()) id else "$id.$ext"
            val f = File(dir, stored)
            var ok = false
            var size = 0L
            try {
                contentResolver.openInputStream(uri)?.use { i ->
                    f.outputStream().use { o -> size = i.copyTo(o) }
                    ok = true
                }
            } catch (e: Exception) {
                ok = false
            }
            val mime = contentResolver.getType(uri)
                ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                ?: "application/octet-stream"
            runOnUiThread {
                busy = false
                if (dlg.isShowing) dlg.dismiss()
                if (ok) {
                    items.add(Item(id, title, cat, stored, orig, mime, size, System.currentTimeMillis()))
                    saveIndex()
                    if (!isFinishing && !isDestroyed) {
                        renderList()
                        toast("اتحفظ ✅")
                    }
                } else {
                    f.delete()
                    toast("تعذّر حفظ الملف. اتأكد من المساحة الفاضية على الموبايل")
                }
                nextInQueue()
            }
        }.start()
    }

    private fun infoDialog(
        heading: String, defTitle: String, defCat: Int, okText: String, cancelText: String,
        onOk: (String, Int) -> Unit, onCancel: () -> Unit
    ) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), 0)

        val et = EditText(this)
        et.hint = "عنوان الملف (للبحث)"
        et.filters = arrayOf<InputFilter>(InputFilter.LengthFilter(100))
        et.setTextColor(0xFF000000.toInt())
        et.setText(defTitle)
        et.setSelection(et.text.length)
        box.addView(et)

        box.addView(tv("التصنيف", 14f, true))
        val rg = RadioGroup(this)
        cats.forEachIndexed { i, n ->
            val rb = RadioButton(this)
            rb.id = View.generateViewId()
            rb.text = n
            rg.addView(rb)
            if (i == defCat) rg.check(rb.id)
        }
        box.addView(rg)

        val sv = ScrollView(this)
        sv.addView(box)

        AlertDialog.Builder(this)
            .setTitle(heading)
            .setView(sv)
            .setCancelable(false)
            .setPositiveButton(okText, null)
            .setNegativeButton(cancelText) { _, _ -> onCancel() }
            .create().also { d ->
                d.show()
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val t = et.text.toString().trim()
                    if (t.isEmpty()) {
                        toast("اكتب عنوان للملف")
                        return@setOnClickListener
                    }
                    val idx = rg.indexOfChild(rg.findViewById(rg.checkedRadioButtonId)).coerceAtLeast(0)
                    d.dismiss()
                    onOk(t, idx)
                }
            }
    }

    // ---------- الإجراءات ----------
    private fun fileOf(it: Item) = File(dir, it.stored)

    private fun uriFor(f: File): Uri = FileProvider.getUriForFile(this, "$packageName.libprovider", f)

    private fun itemMenu(it: Item) {
        val labels = ArrayList<String>()
        val acts = ArrayList<() -> Unit>()
        labels.add("📂 فتح"); acts.add { openFile(it) }
        if (it.mime == "application/pdf" || it.mime.startsWith("image/")) {
            labels.add("🖊️ فتح في السبورة"); acts.add { openInBoard(it) }
        }
        labels.add("📤 مشاركة (واتساب وغيره)"); acts.add { shareFile(it) }
        labels.add("✏️ تعديل العنوان والتصنيف"); acts.add { editItem(it) }
        labels.add("🗑️ حذف"); acts.add { deleteItem(it) }
        AlertDialog.Builder(this)
            .setTitle(it.title)
            .setItems(labels.toTypedArray()) { _, which -> acts[which]() }
            .show()
    }

    private fun openFile(it: Item) {
        val f = fileOf(it)
        if (!f.exists()) {
            toast("الملف مش موجود")
            return
        }
        try {
            val i = Intent(Intent.ACTION_VIEW)
            i.setDataAndType(uriFor(f), it.mime)
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(i)
        } catch (e: ActivityNotFoundException) {
            toast("مفيش تطبيق على موبايلك يفتح الملف ده")
        } catch (e: Exception) {
            toast("تعذّر فتح الملف")
        }
    }

    private fun openInBoard(it: Item) {
        val f = fileOf(it)
        if (!f.exists()) {
            toast("الملف مش موجود")
            return
        }
        val key = if (it.mime == "application/pdf") "libPdf" else "libImage"
        startActivity(Intent(this, WhiteboardActivity::class.java).putExtra(key, f.absolutePath))
    }

    private fun shareFile(it: Item) {
        val f = fileOf(it)
        if (!f.exists()) {
            toast("الملف مش موجود")
            return
        }
        try {
            val i = Intent(Intent.ACTION_SEND)
            i.type = it.mime
            i.putExtra(Intent.EXTRA_STREAM, uriFor(f))
            i.putExtra(Intent.EXTRA_SUBJECT, it.title)
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(i, "مشاركة الملف"))
        } catch (e: Exception) {
            toast("تعذّرت المشاركة")
        }
    }

    private fun editItem(it: Item) {
        infoDialog("✏️ تعديل", it.title, it.cat, "حفظ", "إلغاء",
            onOk = { title, cat ->
                it.title = title
                it.cat = cat
                saveIndex()
                renderList()
            },
            onCancel = {})
    }

    private fun deleteItem(it: Item) {
        AlertDialog.Builder(this)
            .setMessage("تحذف \"${it.title}\" من المكتبة؟ الملف هيتمسح من التطبيق ومش هتقدر ترجّعه.")
            .setPositiveButton("حذف") { _, _ ->
                fileOf(it).delete()
                items.remove(it)
                saveIndex()
                renderList()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }
}
