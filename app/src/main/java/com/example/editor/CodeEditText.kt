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

    override fun onDraw(canvas: Canvas) {
        numberPaint.textSize = textSize * 0.85f
        numberPaint.typeface = typeface

        val digitCount = maxOf(2, lineCount.toString().length)
        val gutterWidth = (numberPaint.measureText("9") * (digitCount + 2)).toInt()

        if (paddingLeft != gutterWidth + 16) {
            setPadding(gutterWidth + 16, paddingTop, paddingRight, paddingBottom)
        }

        // Draw gutter background and divider
        canvas.drawRect(0f, 0f, gutterWidth.toFloat(), height.toFloat(), gutterPaint)
        canvas.drawLine(gutterWidth.toFloat(), 0f, gutterWidth.toFloat(), height.toFloat(), lineBorderPaint)

        // Draw line numbers aligned with each line baseline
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

        applyColor(editable, typePattern, "#4EC9B0")       // Teal for Types/Classes
        applyColor(editable, keywordPattern, "#569CD6")    // Blue for Kotlin keywords
        applyColor(editable, numberPattern, "#B5CEA8")     // Light green for numbers
        applyColor(editable, annotationPattern, "#DCDCAA") // Yellow for @Annotations
        applyColor(editable, stringPattern, "#CE9178")     // Orange/Brown for Strings
        applyColor(editable, commentPattern, "#6A9955")    // Green for Comments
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
