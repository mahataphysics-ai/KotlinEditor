package com.example.editor

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.widget.Button
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var editorBox: CodeEditText
    private var currentFontSize = 15f
    private var currentFontIndex = 0

    private val fontNames = arrayOf("Monospace", "Sans Serif", "Serif", "Cursive")
    private val fontTypes = arrayOf(
        Typeface.MONOSPACE,
        Typeface.SANS_SERIF,
        Typeface.SERIF,
        Typeface.create("cursive", Typeface.NORMAL)
    )

    private val openFileLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let {
            contentResolver.openInputStream(it)?.bufferedReader().use { reader ->
                editorBox.setText(reader?.readText() ?: "")
            }
        }
    }

    private val saveFileLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri: Uri? ->
        uri?.let {
            contentResolver.openOutputStream(it)?.bufferedWriter().use { writer ->
                writer?.write(editorBox.text.toString())
            }
            Toast.makeText(this, "Saved!", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        supportActionBar?.hide()

        editorBox = findViewById(R.id.editorBox)

        // Load saved font and size settings
        val prefs = getSharedPreferences("EditorPrefs", Context.MODE_PRIVATE)
        currentFontSize = prefs.getFloat("fontSize", 15f)
        currentFontIndex = prefs.getInt("fontIndex", 0)
        applyEditorSettings()

        findViewById<Button>(R.id.btnOpen).setOnClickListener {
            openFileLauncher.launch(arrayOf("*/*"))
        }

        findViewById<Button>(R.id.btnSave).setOnClickListener {
            saveFileLauncher.launch("Main.kt")
        }

        findViewById<Button>(R.id.btnFont).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Select Editor Font")
                .setSingleChoiceItems(fontNames, currentFontIndex) { dialog, which ->
                    currentFontIndex = which
                    applyEditorSettings()
                    saveSettings()
                    dialog.dismiss()
                }
                .show()
        }

        findViewById<Button>(R.id.btnSizeDown).setOnClickListener {
            if (currentFontSize > 10f) {
                currentFontSize -= 2f
                applyEditorSettings()
                saveSettings()
            }
        }

        findViewById<Button>(R.id.btnSizeUp).setOnClickListener {
            if (currentFontSize < 32f) {
                currentFontSize += 2f
                applyEditorSettings()
                saveSettings()
            }
        }
    }

    private fun applyEditorSettings() {
        editorBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, currentFontSize)
        editorBox.typeface = fontTypes[currentFontIndex]
        editorBox.invalidate()
    }

    private fun saveSettings() {
        getSharedPreferences("EditorPrefs", Context.MODE_PRIVATE).edit()
            .putFloat("fontSize", currentFontSize)
            .putInt("fontIndex", currentFontIndex)
            .apply()
    }
}
