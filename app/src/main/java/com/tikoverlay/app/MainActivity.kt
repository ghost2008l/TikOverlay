package com.tikoverlay.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : Activity() {

    private val prefs by lazy { getSharedPreferences("tikoverlay_prefs", MODE_PRIVATE) }
    private lateinit var listContainer: LinearLayout
    private var alphaPercent: Int = 80

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
        }

        alphaPercent = prefs.getInt("alpha_percent", 80)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 48, 40, 48)
        }

        root.addView(TextView(this).apply {
            text = "TikOverlay - Fuentes TikFinity"
            textSize = 20f
        })

        val nameInput = EditText(this).apply {
            hint = "Nombre (ej. Alertas o Meta)"
        }
        val urlInput = EditText(this).apply {
            hint = "Pega tu enlace https:// de TikFinity"
        }
        root.addView(nameInput)
        root.addView(urlInput)

        val addBtn = Button(this).apply {
            text = "Agregar enlace"
            setOnClickListener {
                val url = urlInput.text.toString().trim()
                val name = nameInput.text.toString().trim().ifEmpty { "Fuente" }
                if (!url.startsWith("https://")) {
                    Toast.makeText(this@MainActivity, "Usa un enlace que empiece con https://", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                addSource(name, url)
                nameInput.text.clear()
                urlInput.text.clear()
                renderSources()
            }
        }
        root.addView(addBtn)

        val alphaLabel = TextView(this).apply {
            text = "Opacidad: $alphaPercent% (en Android 12+ usa <= 80% para no bloquear toques)"
            setPadding(0, 24, 0, 8)
        }
        val alphaSeek = SeekBar(this).apply {
            max = 100
            progress = alphaPercent
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    alphaPercent = progress.coerceAtLeast(10)
                    alphaLabel.text = "Opacidad: $alphaPercent% (en Android 12+ usa <= 80% para no bloquear toques)"
                    prefs.edit().putInt("alpha_percent", alphaPercent).apply()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        root.addView(alphaLabel)
        root.addView(alphaSeek)

        val startBtn = Button(this).apply {
            text = "Iniciar capa en pantalla"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    Toast.makeText(this@MainActivity, "Activa 'Mostrar sobre otras apps'", Toast.LENGTH_LONG).show()
                    startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                    )
                    return@setOnClickListener
                }
                val intent = Intent(this@MainActivity, OverlayService::class.java).apply {
                    action = OverlayService.ACTION_START
                }
                startForegroundService(intent)
            }
        }
        val stopBtn = Button(this).apply {
            text = "Detener capa"
            setOnClickListener {
                startService(Intent(this@MainActivity, OverlayService::class.java).apply {
                    action = OverlayService.ACTION_STOP
                })
            }
        }
        root.addView(startBtn)
        root.addView(stopBtn)

        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 24, 0, 0)
        }
        root.addView(listContainer)
        renderSources()

        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun loadSources(): JSONArray {
        return JSONArray(prefs.getString("sources_json", "[]") ?: "[]")
    }

    private fun saveSources(array: JSONArray) {
        prefs.edit().putString("sources_json", array.toString()).apply()
    }

    private fun addSource(name: String, url: String) {
        val arr = loadSources()
        arr.put(JSONObject().apply {
            put("name", name)
            put("url", url)
            put("enabled", true)
        })
        saveSources(arr)
    }

    private fun renderSources() {
        listContainer.removeAllViews()
        val arr = loadSources()
        for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val check = CheckBox(this).apply {
                text = item.getString("name")
                isChecked = item.getBoolean("enabled")
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnCheckedChangeListener { _, checked ->
                    val current = loadSources()
                    current.getJSONObject(i).put("enabled", checked)
                    saveSources(current)
                }
            }
            val deleteBtn = Button(this).apply {
                text = "Borrar"
                setOnClickListener {
                    val current = loadSources()
                    val next = JSONArray()
                    for (j in 0 until current.length()) {
                        if (j != i) next.put(current.getJSONObject(j))
                    }
                    saveSources(next)
                    renderSources()
                }
            }
            row.addView(check)
            row.addView(deleteBtn)
            listContainer.addView(row)
        }
    }
}
