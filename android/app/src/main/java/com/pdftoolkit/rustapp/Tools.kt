package com.pdftoolkit.rustapp

import android.graphics.Color
import android.text.InputType

/** One option field shown on a tool screen. */
data class ToolField(
    val key: String,
    val label: String,
    val hint: String,
    val default: String = "",
    val inputType: Int = InputType.TYPE_CLASS_TEXT,
    val password: Boolean = false
)

/** A tool card on the home grid + its dedicated screen definition. */
data class Tool(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: String,
    val icon: String,
    val colorStart: Int,
    val colorEnd: Int,
    val multipleFiles: Boolean = false,
    val acceptMime: String = "application/pdf",
    val pickLabel: String = "Tap to choose a PDF",
    val actionLabel: String,
    val outputSuffix: String,
    val outputExtension: String = "pdf",
    val outputMime: String = "application/pdf",
    val fields: List<ToolField> = emptyList()
)

object Tools {
    val categories = listOf("All", "Organize", "Convert", "Edit", "Secure", "Inspect")

    private fun c(hex: String): Int = Color.parseColor(hex)

    private val pagesField = ToolField(
        "pages", "Pages", "e.g. 1, 3-5, 8"
    )
    private val passwordField = ToolField(
        "password", "Password", "Password (if protected)",
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, password = true
    )

    val all: List<Tool> = listOf(
        Tool(
            "merge", "Merge PDF", "Combine files into one", "Organize", "merge",
            c("#FF3B30"), c("#FF7A45"), multipleFiles = true,
            pickLabel = "Tap to choose PDFs to merge",
            actionLabel = "Merge PDFs", outputSuffix = "merged"
        ),
        Tool(
            "pdf-to-word", "PDF to Word", "Layout-aware DOCX", "Convert", "pdf-to-word",
            c("#2F7CFF"), c("#1B4FD8"),
            actionLabel = "Convert to Word", outputSuffix = "converted",
            outputExtension = "docx",
            outputMime = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            fields = listOf(passwordField)
        ),
        Tool(
            "word-to-pdf", "Word to PDF", "DOCX to clean PDF", "Convert", "word-to-pdf",
            c("#FF4D6D"), c("#C9184A"),
            acceptMime = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            pickLabel = "Tap to choose a Word (.docx) file",
            actionLabel = "Convert to PDF", outputSuffix = "converted"
        ),
        Tool(
            "split", "Split / Extract", "Pick pages or split all", "Organize", "split",
            c("#12C2A0"), c("#07856F"),
            actionLabel = "Extract pages", outputSuffix = "extracted",
            fields = listOf(
                ToolField(
                    "pages", "Pages to extract (leave empty = one PDF per page)",
                    "e.g. 1, 3-5  —  or empty to split every page"
                )
            )
        ),
        Tool(
            "delete", "Delete Pages", "Remove unwanted pages", "Organize", "delete",
            c("#FF5A5A"), c("#C81E1E"),
            actionLabel = "Delete pages", outputSuffix = "trimmed",
            fields = listOf(pagesField.copy(label = "Pages to delete"))
        ),
        Tool(
            "reorder", "Reorder Pages", "New page order", "Organize", "reorder",
            c("#8B5CF6"), c("#5B21B6"),
            actionLabel = "Reorder pages", outputSuffix = "reordered",
            fields = listOf(
                ToolField("order", "New order (every page once)", "e.g. 3, 1, 2, 4")
            )
        ),
        Tool(
            "rotate", "Rotate PDF", "Fix page orientation", "Edit", "rotate",
            c("#C026D3"), c("#7E22CE"),
            actionLabel = "Rotate pages", outputSuffix = "rotated",
            fields = listOf(
                ToolField("degrees", "Rotate by (90, 180 or 270)", "90", default = "90",
                    inputType = InputType.TYPE_CLASS_NUMBER),
                ToolField("pages", "Pages (empty = all pages)", "e.g. 1, 3-5")
            )
        ),
        Tool(
            "watermark", "Watermark", "Stamp text on pages", "Edit", "watermark",
            c("#F59E0B"), c("#B45309"),
            actionLabel = "Add watermark", outputSuffix = "watermarked",
            fields = listOf(
                ToolField("text", "Watermark text", "e.g. CONFIDENTIAL", default = "CONFIDENTIAL"),
                ToolField("size", "Font size", "48", default = "48",
                    inputType = InputType.TYPE_CLASS_NUMBER),
                ToolField("opacity", "Opacity % (5-100)", "25", default = "25",
                    inputType = InputType.TYPE_CLASS_NUMBER),
                ToolField("rotation", "Rotation degrees", "45", default = "45",
                    inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED),
                ToolField("tile", "Tile pattern? (yes / no)", "no", default = "no")
            )
        ),
        Tool(
            "page-numbers", "Page Numbers", "Stamp {n} of {total}", "Edit", "page-numbers",
            c("#10B981"), c("#047857"),
            actionLabel = "Add page numbers", outputSuffix = "numbered",
            fields = listOf(
                ToolField("format", "Format — {n} and {total} are replaced",
                    "Page {n} of {total}", default = "Page {n} of {total}"),
                ToolField("start", "Start counting at", "1", default = "1",
                    inputType = InputType.TYPE_CLASS_NUMBER),
                ToolField("size", "Font size", "11", default = "11",
                    inputType = InputType.TYPE_CLASS_NUMBER)
            )
        ),
        Tool(
            "metadata", "Edit Metadata", "Title, author & more", "Edit", "metadata",
            c("#EC4899"), c("#9D174D"),
            actionLabel = "Save metadata", outputSuffix = "metadata",
            fields = listOf(
                ToolField("title", "Title", "Document title"),
                ToolField("author", "Author", "Author name"),
                ToolField("subject", "Subject", "Subject"),
                ToolField("keywords", "Keywords", "comma, separated, keywords")
            )
        ),
        Tool(
            "protect", "Protect PDF", "AES-256 password lock", "Secure", "protect",
            c("#FB7A1A"), c("#C2410C"),
            actionLabel = "Protect with AES-256", outputSuffix = "protected",
            fields = listOf(
                ToolField("user", "Password to open the PDF", "New password",
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, password = true),
                ToolField("owner", "Owner password (optional)", "Defaults to the open password",
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, password = true)
            )
        ),
        Tool(
            "unlock", "Unlock PDF", "Remove password", "Secure", "unlock",
            c("#0EA5E9"), c("#0369A1"),
            actionLabel = "Remove password", outputSuffix = "unlocked",
            fields = listOf(
                ToolField("password", "Current PDF password", "Password",
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, password = true)
            )
        ),
        Tool(
            "extract-text", "Extract Text", "Copy the text layer", "Inspect", "extract-text",
            c("#6366F1"), c("#3730A3"),
            actionLabel = "Extract text", outputSuffix = "text",
            outputExtension = "txt", outputMime = "text/plain",
            fields = listOf(passwordField)
        ),
        Tool(
            "info", "PDF Info", "Pages, size, metadata", "Inspect", "info",
            c("#64748B"), c("#334155"),
            actionLabel = "Read PDF info", outputSuffix = "info",
            outputExtension = "txt", outputMime = "text/plain",
            fields = listOf(passwordField)
        ),
        Tool(
            "repair", "Repair PDF", "Clean re-save & fix", "Inspect", "repair",
            c("#22C55E"), c("#15803D"),
            actionLabel = "Repair & clean", outputSuffix = "repaired"
        )
    )
}
