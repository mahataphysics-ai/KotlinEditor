package com.example.editor

import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.documentfile.provider.DocumentFile

data class EditorTab(
    var title: String,
    var content: String,
    var uri: Uri? = null,
    var cursorPosition: Int = 0,
    var isDirty: Boolean = false,
    var language: EditorLang = EditorLang.KOTLIN
)

data class EditorTheme(
    val name: String,
    val bgHex: String,
    val gutterHex: String,
    val barHex: String,
    val isLight: Boolean
)

class MainActivity : AppCompatActivity() {

    private lateinit var rootLayout: LinearLayout
    private lateinit var toolbarScroll: HorizontalScrollView
    private lateinit var tabBarScroll: HorizontalScrollView
    private lateinit var tabContainer: LinearLayout
    private lateinit var treeSidePanel: ScrollView
    private lateinit var treeContainer: LinearLayout
    private lateinit var editorBox: CodeEditText

    private var currentFontSize = 15f
    private var currentFontIndex = 0
    private var currentThemeIndex = 0

    private val tabs = mutableListOf<EditorTab>()
    private var activeTabIndex = 0
    private var untitledCounter = 1

    private var projectRootDoc: DocumentFile? = null
    private val expandedFolders = mutableSetOf<String>()
    private var pendingAppName = "HelloWorld"
    private var pendingPackageName = "com.example.helloworld"

    private val themes = listOf(
        EditorTheme("VS Dark (Default)", "#1E1E1E", "#252526", "#2D2D30", false),
        EditorTheme("Midnight Blue", "#0F172A", "#1E293B", "#334155", false),
        EditorTheme("Light: Pure White", "#FFFFFF", "#F3F3F3", "#E4E4E7", true),
        EditorTheme("Light: Warm Sepia", "#FBF0D9", "#F2E3C6", "#E6D3B3", true),
        EditorTheme("Light: Soft Mint", "#F0FDF4", "#DCFCE7", "#BBF7D0", true),
        EditorTheme("Light: Cool Sky", "#F0F9FF", "#E0F2FE", "#BAE6FD", true)
    )

    private val fontNames = arrayOf("Monospace", "Sans Serif", "Serif", "Cursive")
    private val fontTypes = arrayOf(
        Typeface.MONOSPACE,
        Typeface.SANS_SERIF,
        Typeface.SERIF,
        Typeface.create("cursive", Typeface.NORMAL)
    )

    private val createProjectFolderLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri: Uri? ->
        treeUri?.let {
            try {
                contentResolver.takePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: Exception) {}

            val generatedRoot = ProjectGenerator.generateAndroidProject(this, it, pendingAppName, pendingPackageName)
            if (generatedRoot != null) {
                projectRootDoc = generatedRoot
                expandedFolders.clear()
                expandedFolders.add(generatedRoot.uri.toString())
                treeSidePanel.visibility = View.VISIBLE
                renderProjectTree()
                Toast.makeText(this, "Project '$pendingAppName' created!", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, "Failed to create project files", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val openFolderTreeLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri: Uri? ->
        treeUri?.let {
            try {
                contentResolver.takePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: Exception) {}
            projectRootDoc = DocumentFile.fromTreeUri(this, it)
            expandedFolders.clear()
            projectRootDoc?.uri?.toString()?.let { u -> expandedFolders.add(u) }
            treeSidePanel.visibility = View.VISIBLE
            renderProjectTree()
        }
    }

    private val openFileLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { openUriInTab(it) }
    }

    private val saveFileAsLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri: Uri? ->
        uri?.let {
            saveCurrentTabState()
            val currentTab = tabs[activeTabIndex]
            contentResolver.openOutputStream(it)?.bufferedWriter()?.use { writer ->
                writer.write(currentTab.content)
            }
            val newName = getFileName(it)
            currentTab.uri = it
            currentTab.title = newName
            currentTab.language = detectLanguage(newName)
            currentTab.isDirty = false
            editorBox.language = currentTab.language
            renderTabs()
            renderProjectTree()
            Toast.makeText(this, "Saved ${currentTab.title}!", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        supportActionBar?.hide()

        rootLayout = findViewById(R.id.rootLayout)
        toolbarScroll = findViewById(R.id.toolbarScroll)
        tabBarScroll = findViewById(R.id.tabBarScroll)
        tabContainer = findViewById(R.id.tabContainer)
        treeSidePanel = findViewById(R.id.treeSidePanel)
        treeContainer = findViewById(R.id.treeContainer)
        editorBox = findViewById(R.id.editorBox)

        val prefs = getSharedPreferences("EditorPrefs", Context.MODE_PRIVATE)
        currentFontSize = prefs.getFloat("fontSize", 15f)
        currentFontIndex = prefs.getInt("fontIndex", 0)
        currentThemeIndex = prefs.getInt("themeIndex", 0).coerceIn(0, themes.lastIndex)

        editorBox.onTextModified = {
            if (tabs.isNotEmpty() && activeTabIndex in tabs.indices) {
                val tab = tabs[activeTabIndex]
                if (!tab.isDirty) {
                    tab.isDirty = true
                    renderTabs()
                }
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                saveCurrentTabState()
                val unsavedTabs = tabs.filter { it.isDirty }
                if (unsavedTabs.isNotEmpty()) {
                    val names = unsavedTabs.joinToString(", ") { it.title }
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Unsaved Changes")
                        .setMessage("You have unsaved changes in: $names.\n\nExit without saving?")
                        .setPositiveButton("Exit Without Saving") { _, _ -> finish() }
                        .setNegativeButton("Cancel", null)
                        .show()
                } else {
                    finish()
                }
            }
        })

        tabs.add(EditorTab("Main.kt", "", null, 0, isDirty = false, language = EditorLang.KOTLIN))
        activeTabIndex = 0
        loadActiveTab()
        applyEditorSettings()
        applyTheme()
        renderTabs()
        renderProjectTree()

        findViewById<Button>(R.id.btnToggleTree).setOnClickListener {
            if (treeSidePanel.visibility == View.VISIBLE) {
                treeSidePanel.visibility = View.GONE
            } else {
                treeSidePanel.visibility = View.VISIBLE
                renderProjectTree()
            }
        }

        findViewById<Button>(R.id.btnProject).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Android Project")
                .setItems(arrayOf("New Android Project (Hello World)", "Open Project Folder")) { _, which ->
                    if (which == 0) showNewProjectDialog() else openFolderTreeLauncher.launch(null)
                }
                .show()
        }

        findViewById<Button>(R.id.btnNewTab).setOnClickListener {
            val fileTypes = arrayOf("Kotlin (.kt)", "Java (.java)", "XML (.xml)", "Plain Text (.txt)")
            AlertDialog.Builder(this)
                .setTitle("Create New File")
                .setItems(fileTypes) { _, which ->
                    saveCurrentTabState()
                    untitledCounter++
                    val (ext, lang, template) = when (which) {
                        0 -> Triple("kt", EditorLang.KOTLIN, "fun main() {\n    println(\"Hello World!\")\n}\n")
                        1 -> Triple("java", EditorLang.JAVA, "public class Main {\n    public static void main(String[] args) {\n        System.out.println(\"Hello World!\");\n    }\n}\n")
                        2 -> Triple("xml", EditorLang.XML, ProjectGenerator.decodeB64(
                            "PD94bWwgdmVyc2lvbj0iMS4wIiBlbmNvZGluZz0idXRmLTgiPz4KPFJlbGF0aXZlTGF5b3V0IHhtbG5zOmFuZHJvaWQ9Imh0dHA6Ly9zY2hlbWFzLmFuZHJvaWQuY29tL2Fway9yZXMvYW5kcm9pZCIKICAgIGFuZHJvaWQ6bGF5b3V0X3dpZHRoPSJtYXRjaF9wYXJlbnQiCiAgICBhbmRyb2lkOmxheW91dF9oZWlnaHQ9Im1hdGNoX3BhcmVudCI+CiAgICA8VGV4dFZpZXcKICAgICAgICBhbmRyb2lkOmlkPSJAI2lkL3R2SGVsbG8iCiAgICAgICAgYW5kcm9pZDpsYXlvdXRfd2lkdGg9IndyYXBfY29udGVudCIKICAgICAgICBhbmRyb2lkOmxheW91dF9oZWlnaHQ9IndyYXBfY29udGVudCIKICAgICAgICBhbmRyb2lkOmxheW91dF9jZW50ZXJJblBhcmVudD0idHJ1ZSIKICAgICAgICBhbmRyb2lkOnRleHQ9IkhlbGxvIFdvcmxkISIKICAgICAgICBhbmRyb2lkOnRleHRTaXplPSIyNHNwIiAvPgo8L1JlbGF0aXZlTGF5b3V0Pgo="
                        ))
                        else -> Triple("txt", EditorLang.TEXT, "")
                    }
                    tabs.add(EditorTab("Untitled-$untitledCounter.$ext", template, null, template.length, template.isNotEmpty(), lang))
                    activeTabIndex = tabs.lastIndex
                    loadActiveTab()
                    renderTabs()
                }
                .show()
        }

        findViewById<Button>(R.id.btnOpen).setOnClickListener { openFileLauncher.launch(arrayOf("*/*")) }

        findViewById<Button>(R.id.btnSave).setOnClickListener {
            saveCurrentTabState()
            val currentTab = tabs[activeTabIndex]
            val existingUri = currentTab.uri
            if (existingUri != null) {
                try {
                    contentResolver.openOutputStream(existingUri, "wt")?.bufferedWriter()?.use { it.write(currentTab.content) }
                    currentTab.isDirty = false
                    renderTabs()
                    Toast.makeText(this, "Saved ${currentTab.title}!", Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {
                    saveFileAsLauncher.launch(currentTab.title)
                }
            } else {
                saveFileAsLauncher.launch(currentTab.title)
            }
        }

        findViewById<Button>(R.id.btnTheme).setOnClickListener {
            val names = themes.map { it.name }.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle("Select Background Theme")
                .setSingleChoiceItems(names, currentThemeIndex) { dialog, which ->
                    currentThemeIndex = which
                    applyTheme()
                    renderTabs()
                    renderProjectTree()
                    saveSettings()
                    dialog.dismiss()
                }
                .show()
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
            if (currentFontSize > 10f) { currentFontSize -= 2f; applyEditorSettings(); saveSettings() }
        }

        findViewById<Button>(R.id.btnSizeUp).setOnClickListener {
            if (currentFontSize < 32f) { currentFontSize += 2f; applyEditorSettings(); saveSettings() }
        }
    }

    private fun showNewProjectDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val etAppName = EditText(this).apply { hint = "App Name"; setText("HelloWorld") }
        val etPackage = EditText(this).apply { hint = "Package Name"; setText("com.example.helloworld") }
        layout.addView(etAppName)
        layout.addView(etPackage)

        AlertDialog.Builder(this)
            .setTitle("New Android Project")
            .setMessage("Choose an empty folder on your phone after tapping Next.")
            .setView(layout)
            .setPositiveButton("Next: Pick Folder") { _, _ ->
                pendingAppName = etAppName.text.toString().trim().ifEmpty { "HelloWorld" }
                pendingPackageName = etPackage.text.toString().trim().ifEmpty { "com.example.helloworld" }
                createProjectFolderLauncher.launch(null)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun renderProjectTree() {
        treeContainer.removeAllViews()
        val theme = themes[currentThemeIndex]
        val textColor = Color.parseColor(if (theme.isLight) "#1E1E1E" else "#E4E4E7")
        val root = projectRootDoc

        if (root == null) {
            treeContainer.addView(TextView(this).apply {
                text = "No project folder open.\nTap 'Project' above to create or open one."
                textSize = 12f
                setTextColor(textColor)
                setPadding(8, 12, 8, 12)
            })
            return
        }

        renderDocumentNode(root, 0, textColor)
    }

    private fun renderDocumentNode(doc: DocumentFile, depth: Int, textColor: Int) {
        val uriKey = doc.uri.toString()
        val isDir = doc.isDirectory
        val isExpanded = expandedFolders.contains(uriKey)
        val icon = when {
            isDir && isExpanded -> "▼ 📁 "
            isDir && !isExpanded -> "▶ 📁 "
            else -> "   📄 "
        }

        val itemView = TextView(this).apply {
            text = "$icon${doc.name ?: "item"}"
            textSize = 12f
            setTextColor(textColor)
            setPadding(depth * 24 + 8, 10, 8, 10)
            setOnClickListener {
                if (isDir) {
                    if (isExpanded) expandedFolders.remove(uriKey) else expandedFolders.add(uriKey)
                    renderProjectTree()
                } else {
                    openUriInTab(doc.uri)
                }
            }
        }
        treeContainer.addView(itemView)

        if (isDir && isExpanded) {
            val children = doc.listFiles().sortedWith(compareBy({ !it.isDirectory }, { it.name?.lowercase() }))
            for (child in children) {
                renderDocumentNode(child, depth + 1, textColor)
            }
        }
    }

    private fun openUriInTab(uri: Uri) {
        val existingIdx = tabs.indexOfFirst { it.uri == uri }
        if (existingIdx >= 0) {
            saveCurrentTabState()
            activeTabIndex = existingIdx
            loadActiveTab()
            renderTabs()
            return
        }

        val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { r -> r.readText() } ?: ""
        val name = getFileName(uri)
        val lang = detectLanguage(name)

        saveCurrentTabState()
        if (tabs.size == 1 && tabs[0].uri == null && tabs[0].content.isEmpty() && !tabs[0].isDirty) {
            tabs[0] = EditorTab(name, text, uri, 0, isDirty = false, language = lang)
            activeTabIndex = 0
        } else {
            tabs.add(EditorTab(name, text, uri, 0, isDirty = false, language = lang))
            activeTabIndex = tabs.lastIndex
        }
        loadActiveTab()
        renderTabs()
    }

    private fun detectLanguage(filename: String): EditorLang {
        return when (filename.substringAfterLast('.', "").lowercase()) {
            "kt", "kts" -> EditorLang.KOTLIN
            "java" -> EditorLang.JAVA
            "xml", "html", "svg", "yml", "yaml" -> EditorLang.XML
            else -> EditorLang.TEXT
        }
    }

    private fun saveCurrentTabState() {
        if (tabs.isNotEmpty() && activeTabIndex in tabs.indices) {
            tabs[activeTabIndex].content = editorBox.text?.toString() ?: ""
            tabs[activeTabIndex].cursorPosition = editorBox.selectionStart.coerceAtLeast(0)
        }
    }

    private fun loadActiveTab() {
        editorBox.suppressChangeCallback = true
        val tab = tabs[activeTabIndex]
        editorBox.language = tab.language
        editorBox.setText(tab.content)
        editorBox.setSelection(tab.cursorPosition.coerceIn(0, tab.content.length))
        editorBox.suppressChangeCallback = false
    }

    private fun renderTabs() {
        tabContainer.removeAllViews()
        val theme = themes[currentThemeIndex]

        tabs.forEachIndexed { index, tab ->
            val isActive = index == activeTabIndex
            val tabPill = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(24, 12, 16, 12)
                background = GradientDrawable().apply {
                    cornerRadius = 12f
                    val pillColor = when {
                        isActive && theme.isLight -> "#FFFFFF"
                        isActive && !theme.isLight -> "#1E1E1E"
                        !isActive && theme.isLight -> "#D4D4D8"
                        else -> "#3E3E42"
                    }
                    setColor(Color.parseColor(pillColor))
                    if (isActive) setStroke(2, Color.parseColor(if (theme.isLight) "#0284C7" else "#569CD6"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 10, 0) }
            }

            val titleView = TextView(this).apply {
                text = if (tab.isDirty) "* ${tab.title}" else tab.title
                textSize = 12f
                setTypeface(null, if (isActive || tab.isDirty) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(Color.parseColor(if (theme.isLight) "#1E1E1E" else "#E4E4E7"))
                setPadding(0, 0, 16, 0)
                setOnClickListener {
                    if (activeTabIndex != index) {
                        saveCurrentTabState()
                        activeTabIndex = index
                        loadActiveTab()
                        renderTabs()
                    }
                }
            }

            val closeBtn = TextView(this).apply {
                text = "✕"
                textSize = 12f
                setTextColor(Color.parseColor(if (theme.isLight) "#DC2626" else "#F87171"))
                setPadding(8, 0, 8, 0)
                setOnClickListener {
                    if (tab.isDirty) {
                        AlertDialog.Builder(this@MainActivity)
                            .setTitle("Unsaved File")
                            .setMessage("Close '${tab.title}' without saving changes?")
                            .setPositiveButton("Close") { _, _ -> closeTab(index) }
                            .setNegativeButton("Cancel", null)
                            .show()
                    } else {
                        closeTab(index)
                    }
                }
            }

            tabPill.addView(titleView)
            tabPill.addView(closeBtn)
            tabContainer.addView(tabPill)
        }
    }

    private fun closeTab(index: Int) {
        if (tabs.size == 1) {
            untitledCounter++
            tabs[0] = EditorTab("Untitled-$untitledCounter.kt", "", null, 0, isDirty = false, language = EditorLang.KOTLIN)
            activeTabIndex = 0
            loadActiveTab()
            renderTabs()
            return
        }
        if (index == activeTabIndex) {
            tabs.removeAt(index)
            activeTabIndex = (index - 1).coerceAtLeast(0)
            loadActiveTab()
        } else {
            saveCurrentTabState()
            tabs.removeAt(index)
            if (index < activeTabIndex) activeTabIndex--
        }
        renderTabs()
    }

    private fun getFileName(uri: Uri): String {
        var result: String? = null
        if (uri.scheme == "content") {
            val cursor: Cursor? = contentResolver.query(uri, null, null, null, null)
            cursor?.use {
                if (it.moveToFirst()) {
                    val idx = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) result = it.getString(idx)
                }
            }
        }
        return result ?: uri.lastPathSegment?.substringAfterLast('/') ?: "File.txt"
    }

    private fun applyTheme() {
        val theme = themes[currentThemeIndex]
        rootLayout.setBackgroundColor(Color.parseColor(theme.bgHex))
        toolbarScroll.setBackgroundColor(Color.parseColor(theme.gutterHex))
        tabBarScroll.setBackgroundColor(Color.parseColor(theme.barHex))
        treeSidePanel.setBackgroundColor(Color.parseColor(theme.gutterHex))
        editorBox.setEditorTheme(theme.bgHex, theme.gutterHex, theme.isLight)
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
            .putInt("themeIndex", currentThemeIndex)
            .apply()
    }
}
