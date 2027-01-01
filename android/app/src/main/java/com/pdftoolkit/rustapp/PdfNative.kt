package com.pdftoolkit.rustapp

/**
 * Bridge to the Rust `pdfcore` engine via hand-written JNI (`pdfjni` crate).
 *
 * Every function is bytes-in / bytes-out: files are read by Kotlin through
 * the system picker, processed entirely on-device in Rust, and the result
 * bytes are saved/shared by Kotlin. Nothing here touches the network —
 * the app does not even declare the INTERNET permission.
 *
 * Engine errors (bad PDF, wrong password, invalid pages...) are thrown as
 * [RuntimeException] with a human-readable message. Native panics are
 * caught in Rust (`catch_unwind`) and converted the same way, so a
 * malformed file can never crash the app.
 */
object PdfNative {

    /** True when libpdfjni.so loaded (it is built by CI into jniLibs). */
    val available: Boolean = try {
        System.loadLibrary("pdfjni")
        true
    } catch (e: UnsatisfiedLinkError) {
        false
    }

    external fun nativeVersion(): String

    /** PDF info + metadata as JSON (version, pageCount, encrypted,
     *  pageSizes, title, author, subject, keywords, creator, producer). */
    external fun info(bytes: ByteArray, password: String): String

    external fun merge(inputs: Array<ByteArray>): ByteArray
    external fun extractPages(bytes: ByteArray, pages: IntArray): ByteArray
    external fun splitEach(bytes: ByteArray): Array<ByteArray>
    external fun deletePages(bytes: ByteArray, pages: IntArray): ByteArray
    external fun reorderPages(bytes: ByteArray, order: IntArray): ByteArray

    /** Empty [pages] = all pages. [degrees] must be a multiple of 90. */
    external fun rotate(bytes: ByteArray, pages: IntArray, degrees: Int): ByteArray

    external fun watermark(
        bytes: ByteArray,
        text: String,
        fontSize: Int,
        opacityPercent: Int,
        rotationDegrees: Int,
        tile: Boolean
    ): ByteArray

    /** [format] may contain {n} and {total}. */
    external fun pageNumbers(
        bytes: ByteArray,
        format: String,
        startAt: Int,
        fontSize: Int
    ): ByteArray

    /** Empty string clears a metadata field. */
    external fun setMetadata(
        bytes: ByteArray,
        title: String,
        author: String,
        subject: String,
        keywords: String
    ): ByteArray

    /** PDF 2.0 AES-256 (V5/R6) password protection. */
    external fun protect(bytes: ByteArray, userPassword: String, ownerPassword: String): ByteArray

    /** Remove protection; the password must be known (no cracking). */
    external fun unlock(bytes: ByteArray, password: String): ByteArray

    /** Embedded text layer extraction (not OCR). */
    external fun extractText(bytes: ByteArray, password: String): String

    /** PDF -> Word (.docx), position-aware layout reconstruction. */
    external fun pdfToWord(bytes: ByteArray, password: String): ByteArray

    /** Word (.docx) -> PDF. */
    external fun wordToPdf(bytes: ByteArray): ByteArray

    /** Light repair: prune dead objects, renumber, recompress, re-save. */
    external fun repair(bytes: ByteArray): ByteArray
}
