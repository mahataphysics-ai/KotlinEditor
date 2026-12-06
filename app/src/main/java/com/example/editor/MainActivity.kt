package com.example.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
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
import androidx.appcompat.app.AppCompatActivity\nimport androidx.core.view.GravityCompat\nimport androidx.drawerlayout.widget.DrawerLayout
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

    private lateinit var drawerLayout: DrawerLayout
    private lateinit var rightDrawerScroll: ScrollView
    private lateinit var rootLayout: LinearLayout
    private lateinit var toolbarScroll: HorizontalScrollView
    private lateinit var tabBarScroll: HorizontalScrollView
    private lateinit var tabContainer: LinearLayout
    private lateinit var treeSidePanel: ScrollView
    private lateinit var treeContainer: LinearLayout
    private lateinit var editorBox: CodeEditText
    private lateinit var findPanel: LinearLayout
    private lateinit var etFindQuery: EditText
    private lateinit var etReplaceQuery: EditText
    private lateinit var tvFindCount: TextView
    private lateinit var symbolBarScroll: HorizontalScrollView
    private lateinit var symbolContainer: LinearLayout

    private var currentFontSize = 17f
    private var currentFontIndex = 0
    private var currentThemeIndex = 0

    private val tabs = mutableListOf<EditorTab>()
    private var activeTabIndex = 0
    private var untitledCounter = 1

    private var projectRootDoc: DocumentFile? = null
    private val expandedFolders = mutableSetOf<String>()
    private var pendingAppName = "HelloWorld"
    private var pendingPackageName = "com.example.helloworld"

    private val undoStack = mutableListOf<String>()
    private val redoStack = mutableListOf<String>()
    private var lastSnapshot = ""
    private var isRestoringHistory = false

    private var findMatches = listOf<Int>()
    private var currentMatchIndex = -1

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

    private fun showCrashScreen(t: Throwable) {
        val sw = java.io.StringWriter()
        t.printStackTrace(java.io.PrintWriter(sw))
        val trace = sw.toString()
        val tv = TextView(this).apply {
            text = "CRASH:\n" + trace
            textSize = 11f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#7F1D1D"))
            setPadding(24, 24, 24, 24)
            setTextIsSelectable(true)
        }
        val sv = ScrollView(this).apply { addView(tv) }
        setContentView(sv)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
        setContentView(R.layout.activity_main)
        supportActionBar?.hide()

        drawerLayout = findViewById(R.id.drawerLayout)
        rightDrawerScroll = findViewById(R.id.rightDrawerScroll)
        rootLayout = findViewById(R.id.rootLayout)
        findViewById<Button>(R.id.btnMenu).setOnClickListener {
            if (drawerLayout.isDrawerOpen(GravityCompat.END)) drawerLayout.closeDrawer(GravityCompat.END)
            else drawerLayout.openDrawer(GravityCompat.END)
        }
        toolbarScroll = findViewById(R.id.toolbarScroll)
        tabBarScroll = findViewById(R.id.tabBarScroll)
        tabContainer = findViewById(R.id.tabContainer)
        treeSidePanel = findViewById(R.id.treeSidePanel)
        treeContainer = findViewById(R.id.treeContainer)
        editorBox = findViewById(R.id.editorBox)
        findPanel = findViewById(R.id.findPanel)
        etFindQuery = findViewById(R.id.etFindQuery)
        etReplaceQuery = findViewById(R.id.etReplaceQuery)
        tvFindCount = findViewById(R.id.tvFindCount)
        symbolBarScroll = findViewById(R.id.symbolBarScroll)
        symbolContainer = findViewById(R.id.symbolContainer)

        val prefs = getSharedPreferences("EditorPrefs", Context.MODE_PRIVATE)
        currentFontSize = prefs.getFloat("fontSize", 17f)
        currentFontIndex = prefs.getInt("fontIndex", 0)
        currentThemeIndex = prefs.getInt("themeIndex", 0).coerceIn(0, themes.lastIndex)

        editorBox.onTextModified = {
            if (!isRestoringHistory) {
                val currentText = editorBox.text?.toString() ?: ""
                if (currentText != lastSnapshot) {
                    if (undoStack.size > 40) undoStack.removeAt(0)
                    undoStack.add(lastSnapshot)
                    redoStack.clear()
                    lastSnapshot = currentText
                }
            }
            if (tabs.isNotEmpty() && !tabs[activeTabIndex].isDirty) {
                tabs[activeTabIndex].isDirty = true
                renderTabs()
            }
            if (drawerLayout.isDrawerOpen(GravityCompat.END)) {
                    drawerLayout.closeDrawer(GravityCompat.END)
                    return
                }
                if (findPanel.visibility == View.VISIBLE) {
                updateFindMatches(false)
            }
        }

        findViewById<Button>(R.id.btnToggleTree).setOnClickListener {
            treeSidePanel.visibility = if (treeSidePanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        findViewById<Button>(R.id.btnProject).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Android Project")
                .setItems(arrayOf("New Hello World Project", "Open Existing Folder")) { _, which ->
                    if (which == 0) showNewProjectDialog() else openFolderTreeLauncher.launch(null)
                }
                .show()
        }

        findViewById<Button>(R.id.btnBuildHelper).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.END)
            showBuildHelperDialog()
        }

        findViewById<Button>(R.id.btnSave).setOnClickListener {
            saveCurrentTabState()
            val currentTab = tabs[activeTabIndex]
            val targetUri = currentTab.uri
            if (targetUri != null) {
                contentResolver.openOutputStream(targetUri, "wt")?.bufferedWriter()?.use { writer ->
                    writer.write(currentTab.content)
                }
                currentTab.isDirty = false
                renderTabs()
                Toast.makeText(this, "Saved ${currentTab.title}", Toast.LENGTH_SHORT).show()
            } else {
                saveFileAsLauncher.launch(currentTab.title)
            }
        }

        findViewById<Button>(R.id.btnUndo).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.END); performUndo() }
        findViewById<Button>(R.id.btnRedo).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.END); performRedo() }
        findViewById<Button>(R.id.btnTemplates).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.END); showTemplatesDialog() }
        findViewById<Button>(R.id.btnGotoLine).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.END); showGotoLineDialog() }

        findViewById<Button>(R.id.btnNewTab).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.END)
            saveCurrentTabState()
            untitledCounter++
            tabs.add(EditorTab("Untitled-$untitledCounter.kt", "", null, 0, isDirty = false, language = EditorLang.KOTLIN))
            activeTabIndex = tabs.lastIndex
            loadActiveTab()
            renderTabs()
        }

        findViewById<Button>(R.id.btnOpen).setOnClickListener {
            openFileLauncher.launch(arrayOf("*/*"))
        }

        findViewById<Button>(R.id.btnTheme).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.END)
            AlertDialog.Builder(this)
                .setTitle("Select Editor Theme")
                .setSingleChoiceItems(themes.map { it.name }.toTypedArray(), currentThemeIndex) { dialog, which ->
                    currentThemeIndex = which
                    applyTheme()
                    renderTabs()
                    renderProjectTree()
                    renderSymbolBar()
                    saveSettings()
                    dialog.dismiss()
                }
                .show()
        }

        findViewById<Button>(R.id.btnFont).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.END)
            AlertDialog.Builder(this)
                .setTitle("Select Font Style")
                .setSingleChoiceItems(fontNames, currentFontIndex) { dialog, which ->
                    currentFontIndex = which
                    applyEditorSettings()
                    saveSettings()
                    dialog.dismiss()
                }
                .show()
        }

        findViewById<Button>(R.id.btnSizeDown).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.END)
            if (currentFontSize > 10f) {
                currentFontSize -= 2f
                applyEditorSettings()
                saveSettings()
            }
        }

        findViewById<Button>(R.id.btnSizeUp).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.END)
            if (currentFontSize < 32f) {
                currentFontSize += 2f
                applyEditorSettings()
                saveSettings()
            }
        }

        setupFindAndReplace()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (drawerLayout.isDrawerOpen(GravityCompat.END)) {
                    drawerLayout.closeDrawer(GravityCompat.END)
                    return
                }
                if (findPanel.visibility == View.VISIBLE) {
                    findPanel.visibility = View.GONE
                    return
                }
                if (tabs.any { it.isDirty }) {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Unsaved Changes")
                        .setMessage("You have unsaved files. Exit anyway?")
                        .setPositiveButton("Exit") { _, _ -> finish() }
                        .setNegativeButton("Cancel", null)
                        .show()
                } else {
                    finish()
                }
            }
        })

        tabs.add(EditorTab("Untitled-1.kt", "", null, 0, isDirty = false, language = EditorLang.KOTLIN))
        activeTabIndex = 0
        applyTheme()
        applyEditorSettings()
        loadActiveTab()
        renderTabs()
        renderProjectTree()
        renderSymbolBar()
        } catch (t: Throwable) {
            showCrashScreen(t)
        }
    }

    private fun performUndo() {
        if (undoStack.isEmpty()) {
            Toast.makeText(this, "Nothing to undo", Toast.LENGTH_SHORT).show()
            return
        }
        isRestoringHistory = true
        val currentText = editorBox.text?.toString() ?: ""
        redoStack.add(currentText)
        val prev = undoStack.removeAt(undoStack.lastIndex)
        lastSnapshot = prev
        val pos = editorBox.selectionStart.coerceIn(0, prev.length)
        editorBox.setText(prev)
        editorBox.setSelection(pos)
        isRestoringHistory = false
    }

    private fun performRedo() {
        if (redoStack.isEmpty()) {
            Toast.makeText(this, "Nothing to redo", Toast.LENGTH_SHORT).show()
            return
        }
        isRestoringHistory = true
        val currentText = editorBox.text?.toString() ?: ""
        undoStack.add(currentText)
        val next = redoStack.removeAt(redoStack.lastIndex)
        lastSnapshot = next
        val pos = editorBox.selectionStart.coerceIn(0, next.length)
        editorBox.setText(next)
        editorBox.setSelection(pos)
        isRestoringHistory = false
    }

    private fun setupFindAndReplace() {
        findViewById<Button>(R.id.btnFind).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.END)
            if (drawerLayout.isDrawerOpen(GravityCompat.END)) {
                    drawerLayout.closeDrawer(GravityCompat.END)
                    return
                }
                if (findPanel.visibility == View.VISIBLE) {
                findPanel.visibility = View.GONE
            } else {
                findPanel.visibility = View.VISIBLE
                etFindQuery.requestFocus()
                updateFindMatches(true)
            }
        }

        findViewById<Button>(R.id.btnCloseFind).setOnClickListener {
            findPanel.visibility = View.GONE
        }

        etFindQuery.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { updateFindMatches(true) }
        })

        findViewById<Button>(R.id.btnFindNext).setOnClickListener {
            if (findMatches.isNotEmpty()) {
                currentMatchIndex = (currentMatchIndex + 1) % findMatches.size
                highlightCurrentMatch()
            }
        }

        findViewById<Button>(R.id.btnFindPrev).setOnClickListener {
            if (findMatches.isNotEmpty()) {
                currentMatchIndex = if (currentMatchIndex - 1 < 0) findMatches.lastIndex else currentMatchIndex - 1
                highlightCurrentMatch()
            }
        }

        findViewById<Button>(R.id.btnReplaceOne).setOnClickListener {
            val query = etFindQuery.text.toString()
            val replacement = etReplaceQuery.text.toString()
            if (query.isEmpty() || findMatches.isEmpty() || currentMatchIndex !in findMatches.indices) return@setOnClickListener
            val start = findMatches[currentMatchIndex]
            val end = (start + query.length).coerceAtMost(editorBox.text?.length ?: 0)
            editorBox.text?.replace(start, end, replacement)
            updateFindMatches(true)
        }

        findViewById<Button>(R.id.btnReplaceAll).setOnClickListener {
            val query = etFindQuery.text.toString()
            val replacement = etReplaceQuery.text.toString()
            if (query.isEmpty()) return@setOnClickListener
            val content = editorBox.text?.toString() ?: ""
            val updated = content.replace(query, replacement, ignoreCase = true)
            editorBox.setText(updated)
            updateFindMatches(true)
            Toast.makeText(this, "Replaced all occurrences", Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateFindMatches(jumpToFirst: Boolean) {
        val query = etFindQuery.text.toString()
        val text = editorBox.text?.toString() ?: ""
        if (query.isEmpty()) {
            findMatches = emptyList()
            currentMatchIndex = -1
            tvFindCount.text = "0/0"
            return
        }
        val matches = mutableListOf<Int>()
        var idx = text.indexOf(query, 0, ignoreCase = true)
        while (idx >= 0) {
            matches.add(idx)
            idx = text.indexOf(query, idx + query.length.coerceAtLeast(1), ignoreCase = true)
        }
        findMatches = matches
        if (matches.isEmpty()) {
            currentMatchIndex = -1
            tvFindCount.text = "0/0"
        } else {
            if (jumpToFirst || currentMatchIndex !in matches.indices) currentMatchIndex = 0
            highlightCurrentMatch()
        }
    }

    private fun highlightCurrentMatch() {
        val query = etFindQuery.text.toString()
        if (currentMatchIndex in findMatches.indices) {
            val start = findMatches[currentMatchIndex]
            val end = (start + query.length).coerceAtMost(editorBox.text?.length ?: 0)
            editorBox.requestFocus()
            editorBox.setSelection(start, end)
            tvFindCount.text = "${currentMatchIndex + 1}/${findMatches.size}"
        }
    }

    private fun showGotoLineDialog() {
        val totalLines = (editorBox.text?.toString()?.count { it == '\n' } ?: 0) + 1
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "1 - $totalLines"
        }
        AlertDialog.Builder(this)
            .setTitle("Go to Line (1–$totalLines)")
            .setView(input)
            .setPositiveButton("Jump") { _, _ ->
                val targetLine = input.text.toString().toIntOrNull() ?: return@setPositiveButton
                val text = editorBox.text?.toString() ?: ""
                var line = 1
                var charIdx = 0
                while (line < targetLine && charIdx < text.length) {
                    if (text[charIdx] == '\n') line++
                    charIdx++
                }
                editorBox.requestFocus()
                editorBox.setSelection(charIdx.coerceIn(0, text.length))
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showTemplatesDialog() {
        val names = arrayOf(
            "Empty AppCompatActivity",
            "RecyclerView Adapter",
            "AndroidX ViewModel",
            "Custom Canvas View"
        )
        AlertDialog.Builder(this)
            .setTitle("Insert Kotlin Android Template")
            .setItems(names) { _, which ->
                val snippet = when (which) {
                    0 -> "package $pendingPackageName\n\nimport android.os.Bundle\nimport androidx.appcompat.app.AppCompatActivity\nimport androidx.core.view.GravityCompat\nimport androidx.drawerlayout.widget.DrawerLayout\n\nclass NewActivity : AppCompatActivity() {\n    override fun onCreate(savedInstanceState: Bundle?) {\n        super.onCreate(savedInstanceState)\n    }\n}"
                    1 -> "package $pendingPackageName\n\nimport android.view.LayoutInflater\nimport android.view.View\nimport android.view.ViewGroup\nimport android.widget.TextView\nimport androidx.recyclerview.widget.RecyclerView\n\nclass ItemAdapter(private val items: List<String>) : RecyclerView.Adapter<ItemAdapter.VH>() {\n    class VH(v: View) : RecyclerView.ViewHolder(v) {\n        val tv: TextView = v.findViewById(android.R.id.text1)\n    }\n    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {\n        val v = LayoutInflater.from(parent.context).inflate(android.R.layout.simple_list_item_1, parent, false)\n        return VH(v)\n    }\n    override fun onBindViewHolder(holder: VH, position: Int) {\n        holder.tv.text = items[position]\n    }\n    override fun getItemCount() = items.size\n}"
                    2 -> "package $pendingPackageName\n\nimport androidx.lifecycle.LiveData\nimport androidx.lifecycle.MutableLiveData\nimport androidx.lifecycle.ViewModel\n\nclass MainViewModel : ViewModel() {\n    private val _status = MutableLiveData(\"Ready\")\n    val status: LiveData<String> = _status\n    fun updateStatus(msg: String) { _status.value = msg }\n}"
                    else -> "package $pendingPackageName\n\nimport android.content.Context\nimport android.graphics.Canvas\nimport android.graphics.Color\nimport android.graphics.Paint\nimport android.util.AttributeSet\nimport android.view.View\n\nclass CustomBoardView @JvmOverloads constructor(\n    context: Context, attrs: AttributeSet? = null\n) : View(context, attrs) {\n    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.CYAN; strokeWidth = 6f }\n    override fun onDraw(canvas: Canvas) {\n        super.onDraw(canvas)\n        canvas.drawCircle(width / 2f, height / 2f, 100f, paint)\n    }\n}"
                }
                insertTextAtCursor(snippet)
            }
            .show()
    }

    private fun showBuildHelperDialog() {
        val folderName = projectRootDoc?.name ?: pendingAppName
        val cmd = "cd ~/storage/downloads/$folderName && git add . && git commit -m \"Update $folderName\" && git push && sleep 5 && gh run watch"
        AlertDialog.Builder(this)
            .setTitle("Termux Cloud Build Command")
            .setMessage("Copy this command and run it in Termux to push & build your APK on GitHub Actions:\n\n$cmd")
            .setPositiveButton("Copy Command") { _, _ ->
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("BuildCommand", cmd))
                Toast.makeText(this, "Copied! Paste in Termux.", Toast.LENGTH_LONG).show()
            }
            .setNeutralButton("Copy & Open Termux") { _, _ ->
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("BuildCommand", cmd))
                val launch = packageManager.getLaunchIntentForPackage("com.termux")
                if (launch != null) {
                    startActivity(launch)
                } else {
                    Toast.makeText(this, "Command copied (Termux intent blocked by OS)", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Close", null)
            .show()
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
                textSize = 14f
                setTextColor(textColor)
                setPadding(8, 12, 8, 12)
            })
            return
        }

        treeContainer.addView(TextView(this).apply {
            text = "Tip: Long-press any item to create, rename, or delete"
            textSize = 12f
            setTextColor(Color.parseColor("#888888"))
            setPadding(8, 2, 8, 8)
        })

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
            textSize = 14f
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
            setOnLongClickListener {
                showNodeActionsDialog(doc)
                true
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

    private fun showNodeActionsDialog(doc: DocumentFile) {
        val options = if (doc.isDirectory) {
            arrayOf("New File Here", "New Folder Here", "Rename", "Delete")
        } else {
            arrayOf("Rename", "Delete")
        }
        AlertDialog.Builder(this)
            .setTitle(doc.name ?: "Item")
            .setItems(options) { _, which ->
                when (options[which]) {
                    "New File Here" -> promptCreateInFolder(doc, isFolder = false)
                    "New Folder Here" -> promptCreateInFolder(doc, isFolder = true)
                    "Rename" -> promptRenameNode(doc)
                    "Delete" -> promptDeleteNode(doc)
                }
            }
            .show()
    }

    private fun promptCreateInFolder(parentDir: DocumentFile, isFolder: Boolean) {
        val input = EditText(this).apply {
            hint = if (isFolder) "folder_name" else "NewClass.kt"
        }
        AlertDialog.Builder(this)
            .setTitle(if (isFolder) "Create New Folder" else "Create New File")
            .setView(input)
            .setPositiveButton("Create") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) return@setPositiveButton
                expandedFolders.add(parentDir.uri.toString())
                if (isFolder) {
                    parentDir.createDirectory(name)
                    renderProjectTree()
                } else {
                    val created = parentDir.createFile("text/plain", name)
                    if (created != null) {
                        renderProjectTree()
                        openUriInTab(created.uri)
                    } else {
                        Toast.makeText(this, "Could not create file", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun promptRenameNode(doc: DocumentFile) {
        val input = EditText(this).apply { setText(doc.name ?: "") }
        AlertDialog.Builder(this)
            .setTitle("Rename")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty() && doc.renameTo(newName)) {
                    val tabIdx = tabs.indexOfFirst { it.uri == doc.uri }
                    if (tabIdx >= 0) {
                        tabs[tabIdx].title = newName
                        tabs[tabIdx].language = detectLanguage(newName)
                        if (tabIdx == activeTabIndex) editorBox.language = tabs[tabIdx].language
                        renderTabs()
                    }
                    renderProjectTree()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun promptDeleteNode(doc: DocumentFile) {
        AlertDialog.Builder(this)
            .setTitle("Delete '${doc.name}'?")
            .setMessage("This permanently removes it from storage.")
            .setPositiveButton("Delete") { _, _ ->
                val targetUri = doc.uri
                if (doc.delete()) {
                    val tabIdx = tabs.indexOfFirst { it.uri == targetUri }
                    if (tabIdx >= 0) closeTab(tabIdx)
                    renderProjectTree()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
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
        isRestoringHistory = true
        val tab = tabs[activeTabIndex]
        editorBox.language = tab.language
        editorBox.setText(tab.content)
        editorBox.setSelection(tab.cursorPosition.coerceIn(0, tab.content.length))
        undoStack.clear()
        redoStack.clear()
        lastSnapshot = tab.content
        isRestoringHistory = false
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
                setPadding(28, 15, 20, 15)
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
                textSize = 14f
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
                textSize = 14f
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

    private fun renderSymbolBar() {
        symbolContainer.removeAllViews()
        val theme = themes[currentThemeIndex]
        val symbols = listOf(
            "TAB" to "    ",
            "{}" to "{\n    \n}",
            "()" to "()",
            "[]" to "[]",
            "=" to " = ",
            "\"" to "\"\"",
            ":" to ": ",
            ";" to ";",
            "->" to " -> ",
            "//" to "// ",
            "fun" to "fun name() {\n    \n}",
            "val" to "val x = ",
            "Log" to "android.util.Log.d(\"TAG\", \"\")",
            "Toast" to "Toast.makeText(this, \"\", Toast.LENGTH_SHORT).show()"
        )

        for ((label, snippet) in symbols) {
            val btn = TextView(this).apply {
                text = label
                textSize = 14f
                typeface = Typeface.MONOSPACE
                setTextColor(Color.parseColor(if (theme.isLight) "#1E1E1E" else "#E4E4E7"))
                setPadding(28, 18, 28, 18)
                background = GradientDrawable().apply {
                    cornerRadius = 10f
                    setColor(Color.parseColor(if (theme.isLight) "#E4E4E7" else "#3E3E42"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 8, 0) }
                setOnClickListener { insertTextAtCursor(snippet) }
            }
            symbolContainer.addView(btn)
        }
    }

    private fun insertTextAtCursor(snippet: String) {
        val start = editorBox.selectionStart.coerceAtLeast(0)
        val end = editorBox.selectionEnd.coerceAtLeast(0)
        editorBox.text?.replace(minOf(start, end), maxOf(start, end), snippet)
        val cursorOffset = when (snippet) {
            "{}", "()", "[]", "\"\"" -> 1
            "{\n    \n}" -> 6
            else -> snippet.length
        }
        val newPos = (minOf(start, end) + cursorOffset).coerceIn(0, editorBox.text?.length ?: 0)
        editorBox.setSelection(newPos)
        editorBox.requestFocus()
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
        findPanel.setBackgroundColor(Color.parseColor(theme.barHex))
        tabBarScroll.setBackgroundColor(Color.parseColor(theme.barHex))
        treeSidePanel.setBackgroundColor(Color.parseColor(theme.gutterHex))
        symbolBarScroll.setBackgroundColor(Color.parseColor(theme.gutterHex))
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
