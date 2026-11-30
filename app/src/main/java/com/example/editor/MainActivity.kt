package com.example.editor

import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var editorBox: EditText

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

        editorBox = findViewById(R.id.editorBox)

        findViewById<Button>(R.id.btnOpen).setOnClickListener {
            openFileLauncher.launch(arrayOf("*/*"))
        }

        findViewById<Button>(R.id.btnSave).setOnClickListener {
            saveFileLauncher.launch("Main.kt")
        }
    }
}
