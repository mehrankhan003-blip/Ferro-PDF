//! pdfjni — hand-written JNI bridge between the Kotlin UI
//! (`com.pdftoolkit.rustapp.PdfNative`) and the pure-Rust `pdfcore` engine.
//!
//! Why hand-written JNI instead of UniFFI (see README for the full note):
//! every operation here is bytes-in / bytes-out, so the binding surface is
//! tiny and stable. JNI needs no code generation step, no JNA runtime and
//! no extra Gradle plugin in CI — `cargo-ndk` produces one `.so` per ABI
//! and Gradle packages it from `jniLibs`. Fewer moving parts = the GitHub
//! Actions build succeeds on the first try.
//!
//! Safety rules:
//! - Every entry point runs inside `catch_unwind`; a panic in the engine
//!   becomes a Java `RuntimeException`, never a process crash.
//! - `pdfcore` errors are thrown as `RuntimeException` with the engine's
//!   message, so Kotlin sees normal exceptions.
//! - No filesystem, no network: byte arrays only. Files never leave the
//!   device (the app also declares no INTERNET permission).

use jni::objects::{JByteArray, JClass, JIntArray, JObject, JObjectArray, JString};
use jni::sys::{jbyteArray, jint, jobjectArray, jstring};
use jni::JNIEnv;
use pdfcore::{Metadata, PageNumberOptions, WatermarkOptions};
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::ptr::null_mut;

// ---------------------------------------------------------------- helpers

fn throw(env: &mut JNIEnv, message: &str) {
    // If throwing itself fails there is nothing else we can do; the JVM
    // will surface the pending error. Never panic across the FFI boundary.
    let _ = env.throw_new("java/lang/RuntimeException", message);
}

/// Run `f`, converting panics and engine errors into a thrown exception.
/// Returns `None` when an exception is pending (caller returns null).
fn guard<T, F>(env: &mut JNIEnv, f: F) -> Option<T>
where
    F: FnOnce() -> pdfcore::Result<T>,
{
    match catch_unwind(AssertUnwindSafe(f)) {
        Ok(Ok(value)) => Some(value),
        Ok(Err(e)) => {
            throw(env, &e.to_string());
            None
        }
        Err(_) => {
            throw(env, "PDF engine hit an internal error on this file");
            None
        }
    }
}

fn read_bytes(env: &mut JNIEnv, array: &JByteArray) -> Option<Vec<u8>> {
    match env.convert_byte_array(array) {
        Ok(bytes) => Some(bytes),
        Err(_) => {
            throw(env, "could not read the selected file bytes");
            None
        }
    }
}

fn read_string(env: &mut JNIEnv, s: &JString) -> Option<String> {
    match env.get_string(s) {
        Ok(js) => Some(js.to_string_lossy().into_owned()),
        Err(_) => {
            throw(env, "could not read text input");
            None
        }
    }
}

fn read_pages(env: &mut JNIEnv, array: &JIntArray) -> Option<Vec<u32>> {
    let len = match env.get_array_length(array) {
        Ok(n) => n,
        Err(_) => {
            throw(env, "could not read page selection");
            return None;
        }
    };
    let mut buf = vec![0i32; len as usize];
    if len > 0 && env.get_int_array_region(array, 0, &mut buf).is_err() {
        throw(env, "could not read page selection");
        return None;
    }
    Some(buf.iter().map(|&p| p.max(0) as u32).collect())
}

fn return_bytes(env: &mut JNIEnv, bytes: &[u8]) -> jbyteArray {
    match env.byte_array_from_slice(bytes) {
        Ok(array) => array.into_raw(),
        Err(_) => {
            throw(env, "result is too large to return to the app");
            null_mut()
        }
    }
}

fn return_string(env: &mut JNIEnv, text: &str) -> jstring {
    match env.new_string(text) {
        Ok(s) => s.into_raw(),
        Err(_) => {
            throw(env, "could not return text to the app");
            null_mut()
        }
    }
}

fn json_escape(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    for c in s.chars() {
        match c {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            c if (c as u32) < 0x20 => out.push_str(&format!("\\u{:04x}", c as u32)),
            c => out.push(c),
        }
    }
    out
}

fn opt_json(v: &Option<String>) -> String {
    match v {
        Some(s) => format!("\"{}\"", json_escape(s)),
        None => "null".to_string(),
    }
}

// ------------------------------------------------------------------ entry

/// Engine version string, shown in the UI ("Rust Engine" badge tooltip).
#[no_mangle]
pub extern "system" fn Java_com_pdftoolkit_rustapp_PdfNative_nativeVersion(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    return_string(
        &mut env,
        concat!("pdfcore ", env!("CARGO_PKG_VERSION"), " (Rust, on-device)"),
    )
}

/// PDF info + metadata as JSON:
/// {"version":"1.7","pageCount":3,"encrypted":false,
///  "pageSizes":[[595.0,842.0]],"title":...,"author":...,...}
#[no_mangle]
pub extern "system" fn Java_com_pdftoolkit_rustapp_PdfNative_info(
    mut env: JNIEnv,
    _class: JClass,
    bytes: JByteArray,
    password: JString,
) -> jstring {
    let Some(data) = read_bytes(&mut env, &bytes) else { return null_mut() };
    let Some(pw) = read_string(&mut env, &password) else { return null_mut() };
    let Some(info) = guard(&mut env, || pdfcore::info_with_password(&data, &pw)) else {
        return null_mut();
    };
    let sizes: Vec<String> = info
        .page_sizes
        .iter()
        .map(|(w, h)| format!("[{w:.1},{h:.1}]"))
        .collect();
    let m = &info.metadata;
    let json = format!(
        "{{\"version\":\"{}\",\"pageCount\":{},\"encrypted\":{},\"pageSizes\":[{}],\
         \"title\":{},\"author\":{},\"subject\":{},\"keywords\":{},\"creator\":{},\"producer\":{}}}",
        json_escape(&info.version),
        info.page_count,
        info.encrypted,
        sizes.join(","),
        opt_json(&m.title),
        opt_json(&m.author),
        opt_json(&m.subject),
        opt_json(&m.keywords),
        opt_json(&m.creator),
        opt_json(&m.producer),
    );
    return_string(&mut env, &json)
}

/// Merge an array of PDF byte arrays, in order.
#[no_mangle]
pub extern "system" fn Java_com_pdftoolkit_rustapp_PdfNative_merge(
    mut env: JNIEnv,
    _class: JClass,
    inputs: JObjectArray,
) -> jbyteArray {
    let count = match env.get_array_length(&inputs) {
        Ok(n) => n,
        Err(_) => {
            throw(&mut env, "could not read the selected files");
            return null_mut();
        }
    };
    let mut docs: Vec<Vec<u8>> = Vec::with_capacity(count as usize);
    for i in 0..count {
        let element = match env.get_object_array_element(&inputs, i) {
            Ok(e) => e,
            Err(_) => {
                throw(&mut env, "could not read the selected files");
                return null_mut();
            }
        };
        let array = JByteArray::from(element);
        let Some(bytes) = read_bytes(&mut env, &array) else { return null_mut() };
        docs.push(bytes);
    }
    let refs: Vec<&[u8]> = docs.iter().map(|d| d.as_slice()).collect();
    match guard(&mut env, || pdfcore::merge(&refs)) {
        Some(out) => return_bytes(&mut env, &out),
        None => null_mut(),
    }
}

macro_rules! pages_op {
    ($name:ident, $call:expr) => {
        #[no_mangle]
        pub extern "system" fn $name(
            mut env: JNIEnv,
            _class: JClass,
            bytes: JByteArray,
            pages: JIntArray,
        ) -> jbyteArray {
            let Some(data) = read_bytes(&mut env, &bytes) else { return null_mut() };
            let Some(pages) = read_pages(&mut env, &pages) else { return null_mut() };
            let call: fn(&[u8], &[u32]) -> pdfcore::Result<Vec<u8>> = $call;
            match guard(&mut env, || call(&data, &pages)) {
                Some(out) => return_bytes(&mut env, &out),
                None => null_mut(),
            }
        }
    };
}

pages_op!(
    Java_com_pdftoolkit_rustapp_PdfNative_extractPages,
    pdfcore::extract_pages
);
pages_op!(
    Java_com_pdftoolkit_rustapp_PdfNative_deletePages,
    pdfcore::delete_pages
);
pages_op!(
    Java_com_pdftoolkit_rustapp_PdfNative_reorderPages,
    pdfcore::reorder_pages
);

/// Split into one PDF per page: returns byte[][].
#[no_mangle]
pub extern "system" fn Java_com_pdftoolkit_rustapp_PdfNative_splitEach(
    mut env: JNIEnv,
    _class: JClass,
    bytes: JByteArray,
) -> jobjectArray {
    let Some(data) = read_bytes(&mut env, &bytes) else { return null_mut() };
    let Some(parts) = guard(&mut env, || pdfcore::split_each(&data)) else {
        return null_mut();
    };
    let array = match env.new_object_array(parts.len() as i32, "[B", JObject::null()) {
        Ok(a) => a,
        Err(_) => {
            throw(&mut env, "could not return the split pages");
            return null_mut();
        }
    };
    for (i, part) in parts.iter().enumerate() {
        let element = match env.byte_array_from_slice(part) {
            Ok(a) => a,
            Err(_) => {
                throw(&mut env, "a split page is too large to return");
                return null_mut();
            }
        };
        if env
            .set_object_array_element(&array, i as i32, &element)
            .is_err()
        {
            throw(&mut env, "could not return the split pages");
            return null_mut();
        }
    }
    array.into_raw()
}

/// Rotate selected pages (empty array = all pages) by 90/180/270 degrees.
#[no_mangle]
pub extern "system" fn Java_com_pdftoolkit_rustapp_PdfNative_rotate(
    mut env: JNIEnv,
    _class: JClass,
    bytes: JByteArray,
    pages: JIntArray,
    degrees: jint,
) -> jbyteArray {
    let Some(data) = read_bytes(&mut env, &bytes) else { return null_mut() };
    let Some(pages) = read_pages(&mut env, &pages) else { return null_mut() };
    match guard(&mut env, || pdfcore::rotate(&data, &pages, degrees as i64)) {
        Some(out) => return_bytes(&mut env, &out),
        None => null_mut(),
    }
}

/// Text watermark. opacityPercent 5..=100, tile = repeating pattern.
#[no_mangle]
pub extern "system" fn Java_com_pdftoolkit_rustapp_PdfNative_watermark(
    mut env: JNIEnv,
    _class: JClass,
    bytes: JByteArray,
    text: JString,
    font_size: jint,
    opacity_percent: jint,
    rotation_degrees: jint,
    tile: jni::sys::jboolean,
) -> jbyteArray {
    let Some(data) = read_bytes(&mut env, &bytes) else { return null_mut() };
    let Some(text) = read_string(&mut env, &text) else { return null_mut() };
    let opts = WatermarkOptions {
        font_size: (font_size.max(8)) as f32,
        opacity: (opacity_percent.clamp(5, 100)) as f32 / 100.0,
        rotation_degrees: rotation_degrees as f32,
        tile: tile != 0,
    };
    match guard(&mut env, || pdfcore::watermark(&data, &text, &opts)) {
        Some(out) => return_bytes(&mut env, &out),
        None => null_mut(),
    }
}

/// Stamp page numbers; format may contain {n} and {total}.
#[no_mangle]
pub extern "system" fn Java_com_pdftoolkit_rustapp_PdfNative_pageNumbers(
    mut env: JNIEnv,
    _class: JClass,
    bytes: JByteArray,
    format: JString,
    start_at: jint,
    font_size: jint,
) -> jbyteArray {
    let Some(data) = read_bytes(&mut env, &bytes) else { return null_mut() };
    let Some(format) = read_string(&mut env, &format) else { return null_mut() };
    let opts = PageNumberOptions {
        font_size: (font_size.max(6)) as f32,
        start_at: start_at.max(0) as u32,
        format: if format.trim().is_empty() {
            "Page {n} of {total}".to_string()
        } else {
            format
        },
        margin_bottom: 28.0,
    };
    match guard(&mut env, || pdfcore::page_numbers(&data, &opts)) {
        Some(out) => return_bytes(&mut env, &out),
        None => null_mut(),
    }
}

/// Write metadata. Empty string clears a field.
#[no_mangle]
pub extern "system" fn Java_com_pdftoolkit_rustapp_PdfNative_setMetadata(
    mut env: JNIEnv,
    _class: JClass,
    bytes: JByteArray,
    title: JString,
    author: JString,
    subject: JString,
    keywords: JString,
) -> jbyteArray {
    let Some(data) = read_bytes(&mut env, &bytes) else { return null_mut() };
    let mut fields = Vec::with_capacity(4);
    for s in [&title, &author, &subject, &keywords] {
        let Some(v) = read_string(&mut env, s) else { return null_mut() };
        fields.push(Some(v));
    }
    let meta = Metadata {
        title: fields[0].clone(),
        author: fields[1].clone(),
        subject: fields[2].clone(),
        keywords: fields[3].clone(),
        creator: None,
        producer: None,
    };
    match guard(&mut env, || pdfcore::set_metadata(&data, &meta)) {
        Some(out) => return_bytes(&mut env, &out),
        None => null_mut(),
    }
}

/// Password-protect with PDF 2.0 AES-256 (V5/R6).
#[no_mangle]
pub extern "system" fn Java_com_pdftoolkit_rustapp_PdfNative_protect(
    mut env: JNIEnv,
    _class: JClass,
    bytes: JByteArray,
    user_password: JString,
    owner_password: JString,
) -> jbyteArray {
    let Some(data) = read_bytes(&mut env, &bytes) else { return null_mut() };
    let Some(user) = read_string(&mut env, &user_password) else { return null_mut() };
    let Some(owner) = read_string(&mut env, &owner_password) else { return null_mut() };
    let owner = if owner.is_empty() { user.clone() } else { owner };
    match guard(&mut env, || pdfcore::protect(&data, &user, &owner)) {
        Some(out) => return_bytes(&mut env, &out),
        None => null_mut(),
    }
}

/// Remove password protection (password must be known — no cracking).
#[no_mangle]
pub extern "system" fn Java_com_pdftoolkit_rustapp_PdfNative_unlock(
    mut env: JNIEnv,
    _class: JClass,
    bytes: JByteArray,
    password: JString,
) -> jbyteArray {
    let Some(data) = read_bytes(&mut env, &bytes) else { return null_mut() };
    let Some(pw) = read_string(&mut env, &password) else { return null_mut() };
    match guard(&mut env, || pdfcore::unlock(&data, &pw)) {
        Some(out) => return_bytes(&mut env, &out),
        None => null_mut(),
    }
}

/// Extract the embedded text layer (not OCR).
#[no_mangle]
pub extern "system" fn Java_com_pdftoolkit_rustapp_PdfNative_extractText(
    mut env: JNIEnv,
    _class: JClass,
    bytes: JByteArray,
    password: JString,
) -> jstring {
    let Some(data) = read_bytes(&mut env, &bytes) else { return null_mut() };
    let Some(pw) = read_string(&mut env, &password) else { return null_mut() };
    match guard(&mut env, || pdfcore::extract_text(&data, &pw)) {
        Some(text) => return_string(&mut env, &text),
        None => null_mut(),
    }
}

/// PDF -> Word (.docx) with position-aware layout reconstruction
/// (bordered tables, columns, shading, run styles).
#[no_mangle]
pub extern "system" fn Java_com_pdftoolkit_rustapp_PdfNative_pdfToWord(
    mut env: JNIEnv,
    _class: JClass,
    bytes: JByteArray,
    password: JString,
) -> jbyteArray {
    let Some(data) = read_bytes(&mut env, &bytes) else { return null_mut() };
    let Some(pw) = read_string(&mut env, &password) else { return null_mut() };
    match guard(&mut env, || pdfcore::pdf_to_docx_layout(&data, &pw)) {
        Some(out) => return_bytes(&mut env, &out),
        None => null_mut(),
    }
}

/// Word (.docx) -> PDF.
#[no_mangle]
pub extern "system" fn Java_com_pdftoolkit_rustapp_PdfNative_wordToPdf(
    mut env: JNIEnv,
    _class: JClass,
    bytes: JByteArray,
) -> jbyteArray {
    let Some(data) = read_bytes(&mut env, &bytes) else { return null_mut() };
    match guard(&mut env, || pdfcore::docx_to_pdf(&data)) {
        Some(out) => return_bytes(&mut env, &out),
        None => null_mut(),
    }
}

/// Light repair: prune dead objects, renumber, recompress, clean re-save.
#[no_mangle]
pub extern "system" fn Java_com_pdftoolkit_rustapp_PdfNative_repair(
    mut env: JNIEnv,
    _class: JClass,
    bytes: JByteArray,
) -> jbyteArray {
    let Some(data) = read_bytes(&mut env, &bytes) else { return null_mut() };
    match guard(&mut env, || pdfcore::resave_clean(&data)) {
        Some(out) => return_bytes(&mut env, &out),
        None => null_mut(),
    }
}
