package com.example.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.Editable
import android.text.InputFilter
import android.text.Spannable
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatEditText
import java.util.regex.Pattern

enum class EditorLang { KOTLIN, JAVA, XML, TEXT }

class CodeEditText @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : AppCompatEditText(context, attrs) {

    var language: EditorLang = EditorLang.KOTLIN
        set(value) {
            field = value
            refreshHighlighting()
        }

    var onTextModified: (() -> Unit)? = null
    var suppressChangeCallback = false

    private var isLightTheme = false
    private var isHighlighting = false

    private val gutterPaint = Paint().apply {
        color = Color.parseColor("#252526")
        style = Paint.Style.FILL
    }
    private val lineBorderPaint = Paint().apply {
        color = Color.parseColor("#333333")
        strokeWidth = 2f
    }
    private val numberPaint = Paint().apply {
        color = Color.parseColor("#858585")
        isAntiAlias = true
        textAlign = Paint.Align.RIGHT
    }

    private val kotlinKeywords = Pattern.compile(
        "\\b(package|import|class|interface|object|fun|val|var|if|else|when|for|while|do|return|break|continue|in|is|as|null|true|false|this|super|try|catch|finally|throw|private|public|protected|internal|open|override|abstract|sealed|data|enum|companion|lateinit|suspend|inline)\\b"
    )
    private val javaKeywords = Pattern.compile(
        "\\b(package|import|class|interface|enum|extends|implements|public|private|protected|static|final|abstract|synchronized|volatile|transient|native|strictfp|void|boolean|byte|short|char|int|long|float|double|if|else|switch|case|default|for|while|do|return|break|continue|new|instanceof|null|true|false|this|super|try|catch|finally|throw|throws)\\b"
    )
    private val typePattern = Pattern.compile("\\b[A-Z][a-zA-Z0-9_]*\\b")
    private val numberPattern = Pattern.compile("\\b\\d+(\\.\\d+)?[fFdDlL]?\\b")
    private val annotationPattern = Pattern.compile("@[a-zA-Z0-9_]+")
    private val stringPattern = Pattern.compile("\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'")
    private val codeCommentPattern = Pattern.compile("//.*|/\\*[\\s\\S]*?\\*/")

    private val xmlTagPattern = Pattern.compile("</?[a-zA-Z0-9_.:-]+|/?>")
    private val xmlAttrPattern = Pattern.compile("\\b[a-zA-Z0-9_.:-]+(?=\\s*=)")
    private val xmlCommentPattern = Pattern.compile("<!--[\\s\\S]*?-->")

    init {
        setHorizontallyScrolling(true)

        // Auto-indentation when pressing Enter
        filters = arrayOf(object : InputFilter {
            override fun filter(
                source: CharSequence, start: Int, end: Int,
                dest: Spanned, dstart: Int, dend: Int
            ): CharSequence? {
                if (end - start == 1 && source[start] == '\n') {
                    var lineStart = dstart - 1
                    while (lineStart >= 0 && dest[lineStart] != '\n') {
                        lineStart--
                    }
                    lineStart++
                    val indent = StringBuilder()
                    var idx = lineStart
                    while (idx < dstart && (dest[idx] == ' ' || dest[idx] == '\t')) {
                        indent.append(dest[idx])
                        idx++
                    }
                    val trimmedBefore = dest.subSequence(lineStart, dstart).toString().trimEnd()
                    if (trimmedBefore.endsWith("{") ||
                        (language == EditorLang.XML && trimmedBefore.endsWith(">") &&
                            !trimmedBefore.endsWith("/>") && !trimmedBefore.startsWith("</"))
                    ) {
                        indent.append("    ")
                    }
                    return "\n$indent"
                }
                return null
            }
        })

        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (!isHighlighting && s != null) {
                    isHighlighting = true
                    highlightSyntax(s)
                    isHighlighting = false
                    if (!suppressChangeCallback) {
                        onTextModified?.invoke()
                    }
                }
            }
        })
    }

    fun setEditorTheme(bgHex: String, gutterHex: String, isLight: Boolean) {
        isLightTheme = isLight
        setBackgroundColor(Color.parseColor(bgHex))
        setTextColor(Color.parseColor(if (isLight) "#1E1E1E" else "#D4D4D4"))
        setHintTextColor(Color.parseColor(if (isLight) "#888888" else "#6A6A6A"))
        gutterPaint.color = Color.parseColor(gutterHex)
        lineBorderPaint.color = Color.parseColor(if (isLight) "#CCCCCC" else "#333333")
        numberPaint.color = Color.parseColor(if (isLight) "#666666" else "#858585")
        refreshHighlighting()
        invalidate()
    }

    fun refreshHighlighting() {
        text?.let {
            isHighlighting = true
            highlightSyntax(it)
            isHighlighting = false
        }
    }

    override fun onDraw(canvas: Canvas) {
        numberPaint.textSize = textSize * 0.85f
        numberPaint.typeface = typeface

        val digitCount = maxOf(2, lineCount.toString().length)
        val gutterWidth = (numberPaint.measureText("9") * (digitCount + 2)).toInt()

        if (paddingLeft != gutterWidth + 16) {
            setPadding(gutterWidth + 16, paddingTop, paddingRight, paddingBottom)
        }

        canvas.drawRect(0f, 0f, gutterWidth.toFloat(), height.toFloat(), gutterPaint)
        canvas.drawLine(gutterWidth.toFloat(), 0f, gutterWidth.toFloat(), height.toFloat(), lineBorderPaint)

        val count = lineCount
        for (i in 0 until count) {
            val baseline = getLineBounds(i, null)
            canvas.drawText(
                (i + 1).toString(),
                (gutterWidth - 12).toFloat(),
                baseline.toFloat(),
                numberPaint
            )
        }
        super.onDraw(canvas)
    }

    private fun highlightSyntax(editable: Editable) {
        val oldSpans = editable.getSpans(0, editable.length, ForegroundColorSpan::class.java)
        for (span in oldSpans) {
            editable.removeSpan(span)
        }

        when (language) {
            EditorLang.TEXT -> return
            EditorLang.XML -> {
                if (isLightTheme) {
                    applyColor(editable, xmlTagPattern, "#800000")
                    applyColor(editable, xmlAttrPattern, "#FF0000")
                    applyColor(editable, stringPattern, "#0000FF")
                    applyColor(editable, xmlCommentPattern, "#008000")
                } else {
                    applyColor(editable, xmlTagPattern, "#569CD6")
                    applyColor(editable, xmlAttrPattern, "#9CDCFE")
                    applyColor(editable, stringPattern, "#CE9178")
                    applyColor(editable, xmlCommentPattern, "#6A9955")
                }
            }
            EditorLang.KOTLIN, EditorLang.JAVA -> {
                val kwPattern = if (language == EditorLang.KOTLIN) kotlinKeywords else javaKeywords
                if (isLightTheme) {
                    applyColor(editable, typePattern, "#267F99")
                    applyColor(editable, kwPattern, "#0000FF")
                    applyColor(editable, numberPattern, "#098658")
                    applyColor(editable, annotationPattern, "#795E26")
                    applyColor(editable, stringPattern, "#A31515")
                    applyColor(editable, codeCommentPattern, "#008000")
                } else {
                    applyColor(editable, typePattern, "#4EC9B0")
                    applyColor(editable, kwPattern, "#569CD6")
                    applyColor(editable, numberPattern, "#B5CEA8")
                    applyColor(editable, annotationPattern, "#DCDCAA")
                    applyColor(editable, stringPattern, "#CE9178")
                    applyColor(editable, codeCommentPattern, "#6A9955")
                }
            }
        }
    }

    private fun applyColor(editable: Editable, pattern: Pattern, hexColor: String) {
        val matcher = pattern.matcher(editable)
        val color = Color.parseColor(hexColor)
        while (matcher.find()) {
            editable.setSpan(
                ForegroundColorSpan(color),
                matcher.start(),
                matcher.end(),
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
    }
}
