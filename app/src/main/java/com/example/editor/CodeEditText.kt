package com.example.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.Editable
import android.text.Spannable
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatEditText
import java.util.regex.Pattern

class CodeEditText @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : AppCompatEditText(context, attrs) {

    private var isLightTheme = false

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

    private val keywordPattern = Pattern.compile(
        "\\b(package|import|class|interface|object|fun|val|var|if|else|when|for|while|do|return|break|continue|in|is|as|null|true|false|this|super|try|catch|finally|throw|private|public|protected|internal|open|override|abstract|sealed|data|enum|companion|lateinit|suspend|inline)\\b"
    )
    private val typePattern = Pattern.compile("\\b[A-Z][a-zA-Z0-9_]*\\b")
    private val numberPattern = Pattern.compile("\\b\\d+(\\.\\d+)?[fFL]?\\b")
    private val annotationPattern = Pattern.compile("@[a-zA-Z0-9_]+")
    private val stringPattern = Pattern.compile("\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'")
    private val commentPattern = Pattern.compile("//.*|/\\*[\\s\\S]*?\\*/")

    private var isHighlighting = false

    init {
        setHorizontallyScrolling(true)
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (!isHighlighting && s != null) {
                    isHighlighting = true
                    highlightSyntax(s)
                    isHighlighting = false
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

        text?.let {
            isHighlighting = true
            highlightSyntax(it)
            isHighlighting = false
        }
        invalidate()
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

        if (isLightTheme) {
            applyColor(editable, typePattern, "#267F99")       // Deep Teal
            applyColor(editable, keywordPattern, "#0000FF")    // Classic Blue
            applyColor(editable, numberPattern, "#098658")     // Forest Green
            applyColor(editable, annotationPattern, "#795E26") // Dark Gold
            applyColor(editable, stringPattern, "#A31515")     // Crimson Red
            applyColor(editable, commentPattern, "#008000")    // Green
        } else {
            applyColor(editable, typePattern, "#4EC9B0")       // Bright Teal
            applyColor(editable, keywordPattern, "#569CD6")    // Soft Blue
            applyColor(editable, numberPattern, "#B5CEA8")     // Light Green
            applyColor(editable, annotationPattern, "#DCDCAA") // Soft Yellow
            applyColor(editable, stringPattern, "#CE9178")     // Warm Orange
            applyColor(editable, commentPattern, "#6A9955")    // Muted Green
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
