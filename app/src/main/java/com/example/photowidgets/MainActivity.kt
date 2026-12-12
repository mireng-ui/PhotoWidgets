package com.example.photowidgets

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File

class MainActivity : ComponentActivity() {

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private val photos = mutableListOf<String>()
    private var caption = ""
    private var shape = 1
    private var fill = true
    private var interval = 0
    private val intervals = intArrayOf(0, 1, 5, 15, 30, 60)
    private val labels = arrayOf("Выкл", "Каждую минуту", "Каждые 5 минут", "Каждые 15 минут", "Каждые 30 минут", "Каждый час")
    private lateinit var root: LinearLayout

    private val picker = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        Thread {
            val names = uris.mapNotNull { Store.importUri(this, it) }
            runOnUiThread { photos.addAll(names); render() }
        }.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)

        val scroll = ScrollView(this)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(40), dp(20), dp(20)) }
        scroll.addView(root)
        setContentView(scroll)

        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            // если юзер выйдет без «Готово» — виджет не добавится
            setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
            load()
        }
        render()
    }

    private fun load() {
        photos.clear(); photos.addAll(Store.photos(this, widgetId))
        caption = Store.caption(this, widgetId)
        shape = Store.shape(this, widgetId)
        fill = Store.fill(this, widgetId)
        interval = Store.interval(this, widgetId)
    }

    private fun render() {
        root.removeAllViews()
        root.addView(text("📷 Фото-виджеты", 26f, bold = true))

        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { renderHome(); return }

        root.addView(text("Подпись (необязательно)", 14f, topMargin = 20))
        root.addView(EditText(this).apply {
            setText(caption); hint = "Например: Лето 2026"
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { caption = s.toString() }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        })

        root.addView(text("Форма фото", 14f, topMargin = 8))
        root.addView(Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, arrayOf("Квадрат", "Скруглённые углы", "Круг"))
            setSelection(shape)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) { shape = pos }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        })
        root.addView(Switch(this).apply {
            text = "Крупнее: фото на весь виджет"; isChecked = fill
            setOnCheckedChangeListener { _, v -> fill = v }
            setPadding(0, dp(12), 0, dp(12))
        })

        root.addView(text("Автосмена фото", 14f))
        root.addView(Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, labels)
            setSelection(intervals.indexOf(interval).coerceAtLeast(0))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) { interval = intervals[pos] }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        })

        root.addView(Button(this).apply {
            text = "➕ Добавить фото"
            setOnClickListener { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        })

        root.addView(text(
            if (photos.isEmpty()) "Фото пока нет" else "Фото: ${photos.size} (долгое нажатие — удалить)", 14f, topMargin = 8))

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        photos.toList().forEach { name ->
            val bmp = BitmapFactory.decodeFile(File(Store.dir(this), name).path) ?: return@forEach
            row.addView(ImageView(this).apply {
                setImageBitmap(android.graphics.Bitmap.createScaledBitmap(bmp, dp(90), dp(90) * bmp.height / bmp.width, true))
                setPadding(dp(4), dp(4), dp(4), dp(4))
                setOnLongClickListener {
                    photos.remove(name); File(Store.dir(this@MainActivity), name).delete(); render(); true
                }
            })
        }
        root.addView(HorizontalScrollView(this).apply { addView(row) })

        root.addView(text("Тап по виджету — следующее фото.\nШестерёнка ⚙ на виджете — эти настройки.", 13f, topMargin = 16, color = Color.GRAY))

        root.addView(Button(this).apply {
            text = "✅ Готово"
            setOnClickListener { save() }
        })
    }

    private fun renderHome() {
        val mgr = AppWidgetManager.getInstance(this)
        val ids = mgr.getAppWidgetIds(ComponentName(this, PhotoWidget::class.java))
        if (ids.isEmpty()) {
            root.addView(text(
                "Виджетов пока нет.\n\nДолго нажми на пустое место рабочего стола → «Виджеты» → «Фото-виджеты», " +
                "перетащи на экран и выбери фото.", 16f, topMargin = 20))
        } else {
            root.addView(text("Твои виджеты:", 16f, topMargin = 20))
            ids.forEachIndexed { i, id ->
                root.addView(Button(this).apply {
                    text = "Настроить виджет ${i + 1}"
                    setOnClickListener { widgetId = id; load(); render() }
                })
            }
        }
    }

    private fun save() {
        Store.save(this, widgetId, photos, caption.trim(), shape, fill, interval)
        PhotoWidget.schedule(this, widgetId)
        PhotoWidget.update(this, AppWidgetManager.getInstance(this), widgetId)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        finish()
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun text(s: String, size: Float, bold: Boolean = false, topMargin: Int = 0, color: Int = Color.BLACK) =
        TextView(this).apply {
            text = s; textSize = size; setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.START
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { this.topMargin = dp(topMargin) }
        }
}
