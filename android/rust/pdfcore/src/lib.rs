//! pdfcore — the offline Rust heart of the PDF Toolkit.
//!
//! Design rules (Jerry's requirement: *entire system offline, data never
//! leaves the device*):
//! - **Bytes in, bytes out.** No filesystem, no network, no telemetry.
//!   The same crate compiles for native Android (UniFFI/JNI), WebAssembly
//!   (browser), and desktop.
//! - Every operation is a pure function `&[u8] -> Result<Vec<u8>>`; the UI
//!   layer (Kotlin / JS / Tauri) only handles file picking and saving.
//! - Structure manipulation via `lopdf` (pure Rust, MIT). Page *rendering*
//!   (PDF -> JPG/PNG) is separate: PDFium on Android, hayro (pure-Rust
//!   renderer) as the WASM path — see ARCHITECTURE.md.

pub mod convert;
pub mod layout;
pub use layout::pdf_to_docx_layout;
pub use convert::{docx_to_pdf, pdf_to_docx};

use lopdf::content::{Content, Operation};
use lopdf::encryption::crypt_filters::{Aes256CryptFilter, CryptFilter};
use lopdf::{
    dictionary, decode_text_string, text_string, Dictionary, Document, EncryptionState,
    EncryptionVersion, Object, ObjectId, Permissions, Stream,
};
use std::collections::{BTreeMap, HashSet};
use std::sync::Arc;

#[derive(Debug)]
pub enum PdfError {
    InvalidPdf(String),
    InvalidRequest(String),
}

impl std::fmt::Display for PdfError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            PdfError::InvalidPdf(m) => write!(f, "invalid PDF: {m}"),
            PdfError::InvalidRequest(m) => write!(f, "invalid request: {m}"),
        }
    }
}
impl std::error::Error for PdfError {}

pub type Result<T> = std::result::Result<T, PdfError>;

pub(crate) fn load(bytes: &[u8]) -> Result<Document> {
    Document::load_mem(bytes).map_err(|e| PdfError::InvalidPdf(e.to_string()))
}
pub(crate) fn load_pw(bytes: &[u8], password: &str) -> Result<Document> {
    Document::load_mem_with_password(bytes, password)
        .map_err(|e| PdfError::InvalidPdf(e.to_string()))
}
pub(crate) fn save(doc: &mut Document) -> Result<Vec<u8>> {
    let mut out = Vec::new();
    doc.save_to(&mut out)
        .map_err(|e| PdfError::InvalidPdf(e.to_string()))?;
    Ok(out)
}
pub(crate) fn page_ids(doc: &Document) -> Vec<ObjectId> {
    doc.get_pages().into_values().collect()
}
fn check_pages(total: usize, pages: &[u32]) -> Result<()> {
    if pages.is_empty() {
        return Err(PdfError::InvalidRequest("no pages selected".into()));
    }
    for &p in pages {
        if p == 0 || p as usize > total {
            return Err(PdfError::InvalidRequest(format!(
                "page {p} out of range 1..={total}"
            )));
        }
    }
    Ok(())
}

// ---------------------------------------------------------------- info

#[derive(Debug, Clone, Default, PartialEq)]
pub struct Metadata {
    pub title: Option<String>,
    pub author: Option<String>,
    pub subject: Option<String>,
    pub keywords: Option<String>,
    pub creator: Option<String>,
    pub producer: Option<String>,
}

#[derive(Debug, Clone, PartialEq)]
pub struct PdfInfo {
    pub version: String,
    pub page_count: usize,
    pub encrypted: bool,
    pub page_sizes: Vec<(f32, f32)>,
    pub metadata: Metadata,
}

fn dict_text(dict: &Dictionary, key: &[u8]) -> Option<String> {
    match dict.get(key) {
        Ok(obj @ Object::String(..)) => decode_text_string(obj).ok(),
        _ => None,
    }
}

fn read_metadata(doc: &Document) -> Metadata {
    let info_id = match doc.trailer.get(b"Info") {
        Ok(Object::Reference(id)) => Some(*id),
        _ => None,
    };
    let Some(id) = info_id else { return Metadata::default() };
    let Ok(Object::Dictionary(d)) = doc.get_object(id) else {
        return Metadata::default();
    };
    Metadata {
        title: dict_text(d, b"Title"),
        author: dict_text(d, b"Author"),
        subject: dict_text(d, b"Subject"),
        keywords: dict_text(d, b"Keywords"),
        creator: dict_text(d, b"Creator"),
        producer: dict_text(d, b"Producer"),
    }
}

/// Effective MediaBox, walking the Parent chain (inheritance), rotation applied.
pub(crate) fn page_box(doc: &Document, page_id: ObjectId) -> (f32, f32) {
    let mut cur = Some(page_id);
    let mut rotation = 0i64;
    while let Some(id) = cur {
        let Ok(Object::Dictionary(d)) = doc.get_object(id) else { break };
        if let Ok(Object::Integer(r)) = d.get(b"Rotate") {
            rotation = *r;
        }
        if let Ok(Object::Array(arr)) = d.get(b"MediaBox") {
            let nums: Vec<f32> = arr
                .iter()
                .filter_map(|o| match o {
                    Object::Integer(i) => Some(*i as f32),
                    Object::Real(r) => Some(*r as f32),
                    _ => None,
                })
                .collect();
            if nums.len() == 4 {
                let (w, h) = ((nums[2] - nums[0]).abs(), (nums[3] - nums[1]).abs());
                return if rotation % 180 != 0 { (h, w) } else { (w, h) };
            }
        }
        cur = match d.get(b"Parent") {
            Ok(Object::Reference(p)) => Some(*p),
            _ => None,
        };
    }
    (595.0, 842.0)
}

pub fn info(bytes: &[u8]) -> Result<PdfInfo> {
    info_with_password(bytes, "")
}

pub fn info_with_password(bytes: &[u8], password: &str) -> Result<PdfInfo> {
    let doc = if password.is_empty() { load(bytes)? } else { load_pw(bytes, password)? };
    let ids = page_ids(&doc);
    Ok(PdfInfo {
        version: doc.version.clone(),
        page_count: ids.len(),
        encrypted: doc.is_encrypted(),
        page_sizes: ids.iter().map(|&id| page_box(&doc, id)).collect(),
        metadata: read_metadata(&doc),
    })
}

// ---------------------------------------------------------------- merge

/// Merge N PDFs into one, in order. Source bookmarks are dropped
/// (lopdf limitation); page content/annotations are preserved.
pub fn merge(inputs: &[&[u8]]) -> Result<Vec<u8>> {
    if inputs.is_empty() {
        return Err(PdfError::InvalidRequest("no input PDFs".into()));
    }
    if inputs.len() == 1 {
        let mut doc = load(inputs[0])?;
        return save(&mut doc);
    }
    let mut max_id = 1u32;
    let mut documents: Vec<Document> = Vec::new();
    for bytes in inputs {
        let mut doc = load(bytes)?;
        doc.renumber_objects_with(max_id);
        max_id = doc.max_id + 1;
        documents.push(doc);
    }
    let mut document = Document::with_version("1.5");
    document.max_id = max_id; // new ids must not collide with source objects
    let mut page_objects: Vec<(ObjectId, Object)> = Vec::new();
    let mut other_objects: Vec<(ObjectId, Object)> = Vec::new();
    for doc in documents {
        for (id, object) in doc.objects {
            match object.type_name() {
                Ok(b"Catalog") | Ok(b"Pages") | Ok(b"Outlines") | Ok(b"Outline") => {}
                Ok(b"Page") => page_objects.push((id, object)),
                _ => other_objects.push((id, object)),
            }
        }
    }
    let pages_id = document.new_object_id();
    let catalog_id = document.new_object_id();
    for (id, object) in other_objects {
        document.objects.insert(id, object);
    }
    let mut kids: Vec<Object> = Vec::new();
    for (id, mut object) in page_objects {
        if let Object::Dictionary(ref mut dict) = object {
            dict.set("Parent", pages_id);
        }
        kids.push(id.into());
        document.objects.insert(id, object);
    }
    let count = kids.len() as i64;
    document.objects.insert(
        pages_id,
        Object::Dictionary(dictionary! { "Type" => "Pages", "Kids" => kids, "Count" => count }),
    );
    document.objects.insert(
        catalog_id,
        Object::Dictionary(dictionary! { "Type" => "Catalog", "Pages" => pages_id }),
    );
    document.trailer.set("Root", catalog_id);
    document.max_id = document.objects.keys().map(|(n, _)| *n).max().unwrap_or(0);
    document.renumber_objects();
    save(&mut document)
}

// ------------------------------------------------- page selection / order

fn rebuild_pages(doc: &mut Document, keep: &[usize]) -> Result<()> {
    let ids = page_ids(doc);
    for &idx in keep {
        let pid = ids[idx];
        let (w, h) = page_box(doc, pid);
        let inherited_resources = {
            let mut cur = Some(pid);
            let mut found = None;
            while let Some(id) = cur {
                let Ok(Object::Dictionary(d)) = doc.get_object(id) else { break };
                if let Ok(r) = d.get(b"Resources") {
                    found = Some(r.clone());
                    break;
                }
                cur = match d.get(b"Parent") {
                    Ok(Object::Reference(p)) => Some(*p),
                    _ => None,
                };
            }
            found
        };
        if let Ok(Object::Dictionary(d)) = doc.get_object_mut(pid) {
            if d.get(b"MediaBox").is_err() {
                d.set("MediaBox", Object::Array(vec![0.into(), 0.into(), w.into(), h.into()]));
            }
            if d.get(b"Resources").is_err() {
                if let Some(r) = inherited_resources {
                    d.set("Resources", r);
                }
            }
        }
    }
    let pages_id = doc.new_object_id();
    let mut kids: Vec<Object> = Vec::new();
    for &idx in keep {
        let pid = ids[idx];
        if let Ok(Object::Dictionary(d)) = doc.get_object_mut(pid) {
            d.set("Parent", pages_id);
        }
        kids.push(pid.into());
    }
    let count = kids.len() as i64;
    doc.objects.insert(
        pages_id,
        Object::Dictionary(dictionary! { "Type" => "Pages", "Kids" => kids, "Count" => count }),
    );
    let catalog_id = match doc.trailer.get(b"Root") {
        Ok(Object::Reference(id)) => *id,
        _ => return Err(PdfError::InvalidPdf("missing catalog".into())),
    };
    if let Ok(Object::Dictionary(cat)) = doc.get_object_mut(catalog_id) {
        cat.set("Pages", pages_id);
        cat.remove(b"Outlines");
    }
    doc.prune_objects();
    doc.renumber_objects();
    Ok(())
}

/// Extract the given 1-based pages into a new PDF (order as given).
pub fn extract_pages(bytes: &[u8], pages: &[u32]) -> Result<Vec<u8>> {
    let mut doc = load(bytes)?;
    let total = page_ids(&doc).len();
    check_pages(total, pages)?;
    let keep: Vec<usize> = pages.iter().map(|p| (*p - 1) as usize).collect();
    rebuild_pages(&mut doc, &keep)?;
    save(&mut doc)
}

/// Split into one PDF per page.
pub fn split_each(bytes: &[u8]) -> Result<Vec<Vec<u8>>> {
    let total = info(bytes)?.page_count;
    (1..=total as u32).map(|p| extract_pages(bytes, &[p])).collect()
}

/// Delete the given 1-based pages.
pub fn delete_pages(bytes: &[u8], pages: &[u32]) -> Result<Vec<u8>> {
    let mut doc = load(bytes)?;
    let total = page_ids(&doc).len();
    check_pages(total, pages)?;
    let drop: HashSet<u32> = pages.iter().copied().collect();
    let keep: Vec<usize> = (1..=total as u32)
        .filter(|p| !drop.contains(p))
        .map(|p| (p - 1) as usize)
        .collect();
    if keep.is_empty() {
        return Err(PdfError::InvalidRequest("cannot delete every page".into()));
    }
    rebuild_pages(&mut doc, &keep)?;
    save(&mut doc)
}

/// Reorder pages; `order` is a permutation of 1..=page_count.
pub fn reorder_pages(bytes: &[u8], order: &[u32]) -> Result<Vec<u8>> {
    let mut doc = load(bytes)?;
    let total = page_ids(&doc).len();
    check_pages(total, order)?;
    let mut sorted = order.to_vec();
    sorted.sort_unstable();
    if sorted != (1..=total as u32).collect::<Vec<_>>() {
        return Err(PdfError::InvalidRequest(
            "order must be a permutation of all pages".into(),
        ));
    }
    let keep: Vec<usize> = order.iter().map(|p| (*p - 1) as usize).collect();
    rebuild_pages(&mut doc, &keep)?;
    save(&mut doc)
}

// ---------------------------------------------------------------- rotate

/// Rotate selected pages (empty slice = all) by a multiple of 90 degrees.
pub fn rotate(bytes: &[u8], pages: &[u32], degrees: i64) -> Result<Vec<u8>> {
    if degrees % 90 != 0 {
        return Err(PdfError::InvalidRequest("rotation must be a multiple of 90".into()));
    }
    let mut doc = load(bytes)?;
    let ids = page_ids(&doc);
    let targets: Vec<ObjectId> = if pages.is_empty() {
        ids.clone()
    } else {
        check_pages(ids.len(), pages)?;
        pages.iter().map(|p| ids[(*p - 1) as usize]).collect()
    };
    for pid in targets {
        if let Ok(Object::Dictionary(d)) = doc.get_object_mut(pid) {
            let current = match d.get(b"Rotate") {
                Ok(Object::Integer(r)) => *r,
                _ => 0,
            };
            let next = ((current + degrees) % 360 + 360) % 360;
            d.set("Rotate", next);
        }
    }
    save(&mut doc)
}

// -------------------------------------------------------------- metadata

/// Set metadata; `None` = untouched, `Some("")` = clear.
pub fn set_metadata(bytes: &[u8], meta: &Metadata) -> Result<Vec<u8>> {
    let mut doc = load(bytes)?;
    let info_id = match doc.trailer.get(b"Info") {
        Ok(Object::Reference(id)) => *id,
        _ => {
            let id = doc.new_object_id();
            doc.objects.insert(id, Object::Dictionary(Dictionary::new()));
            doc.trailer.set("Info", id);
            id
        }
    };
    let fields: [(&[u8], &Option<String>); 6] = [
        (b"Title", &meta.title),
        (b"Author", &meta.author),
        (b"Subject", &meta.subject),
        (b"Keywords", &meta.keywords),
        (b"Creator", &meta.creator),
        (b"Producer", &meta.producer),
    ];
    if let Ok(Object::Dictionary(d)) = doc.get_object_mut(info_id) {
        for (key, value) in fields {
            match value {
                Some(v) if !v.is_empty() => d.set(key, text_string(v)),
                Some(_) => {
                    d.remove(key);
                }
                None => {}
            }
        }
    }
    save(&mut doc)
}

// ------------------------------------------------- watermark / numbering

#[derive(Debug, Clone)]
pub struct WatermarkOptions {
    pub font_size: f32,
    pub opacity: f32,
    pub rotation_degrees: f32,
    pub tile: bool,
}
impl Default for WatermarkOptions {
    fn default() -> Self {
        Self { font_size: 48.0, opacity: 0.25, rotation_degrees: 45.0, tile: false }
    }
}

#[derive(Debug, Clone)]
pub struct PageNumberOptions {
    pub font_size: f32,
    pub start_at: u32,
    pub format: String,
    pub margin_bottom: f32,
}
impl Default for PageNumberOptions {
    fn default() -> Self {
        Self {
            font_size: 11.0,
            start_at: 1,
            format: "Page {n} of {total}".into(),
            margin_bottom: 28.0,
        }
    }
}

fn ensure_stamp_resources(doc: &mut Document, page_id: ObjectId, opacity: f32) {
    let font_id = doc.add_object(dictionary! {
        "Type" => "Font", "Subtype" => "Type1",
        "BaseFont" => "Helvetica-Bold", "Encoding" => "WinAnsiEncoding",
    });
    let gs_id = doc.add_object(dictionary! {
        "Type" => "ExtGState", "ca" => opacity, "CA" => opacity,
    });
    let mut resources = Dictionary::new();
    let mut cur = Some(page_id);
    while let Some(id) = cur {
        let Ok(Object::Dictionary(d)) = doc.get_object(id) else { break };
        match d.get(b"Resources") {
            Ok(Object::Dictionary(r)) => {
                resources = r.clone();
                break;
            }
            Ok(Object::Reference(rid)) => {
                if let Ok(Object::Dictionary(r)) = doc.get_object(*rid) {
                    resources = r.clone();
                }
                break;
            }
            _ => {}
        }
        cur = match d.get(b"Parent") {
            Ok(Object::Reference(p)) => Some(*p),
            _ => None,
        };
    }
    let mut fonts = match resources.get(b"Font") {
        Ok(Object::Dictionary(f)) => f.clone(),
        Ok(Object::Reference(fid)) => match doc.get_object(*fid) {
            Ok(Object::Dictionary(f)) => f.clone(),
            _ => Dictionary::new(),
        },
        _ => Dictionary::new(),
    };
    fonts.set("F1", font_id);
    resources.set("Font", Object::Dictionary(fonts));
    let mut gstates = match resources.get(b"ExtGState") {
        Ok(Object::Dictionary(g)) => g.clone(),
        _ => Dictionary::new(),
    };
    gstates.set("GS0", gs_id);
    resources.set("ExtGState", Object::Dictionary(gstates));
    if let Ok(Object::Dictionary(d)) = doc.get_object_mut(page_id) {
        d.set("Resources", Object::Dictionary(resources));
    }
}

pub(crate) fn escape_pdf_text(s: &str) -> Vec<u8> {
    let mut out = Vec::new();
    for ch in s.chars() {
        match ch {
            '(' | ')' | '\\' => {
                out.push(b'\\');
                out.push(ch as u8);
            }
            c if (' '..='~').contains(&c) => out.push(c as u8),
            _ => out.push(b'?'),
        }
    }
    out
}

fn stamp_page(doc: &mut Document, page_id: ObjectId, ops: Vec<Operation>) -> Result<()> {
    let content = Content { operations: ops };
    let encoded = content.encode().map_err(|e| PdfError::InvalidPdf(e.to_string()))?;
    doc.add_page_contents(page_id, encoded)
        .map_err(|e| PdfError::InvalidPdf(e.to_string()))
}

fn text_ops(text: &str, size: f32, x: f32, y: f32, rot_deg: f32, gray: f32) -> Vec<Operation> {
    let rad = rot_deg.to_radians();
    let (cos, sin) = (rad.cos(), rad.sin());
    let half_w = text.chars().count() as f32 * size * 0.3;
    let tx = x - half_w * cos + (size * 0.35) * sin;
    let ty = y - half_w * sin - (size * 0.35) * cos;
    vec![
        Operation::new("q", vec![]),
        Operation::new("gs", vec!["GS0".into()]),
        Operation::new("g", vec![gray.into()]),
        Operation::new("BT", vec![]),
        Operation::new("Tf", vec!["F1".into(), size.into()]),
        Operation::new(
            "Tm",
            vec![cos.into(), sin.into(), (-sin).into(), cos.into(), tx.into(), ty.into()],
        ),
        Operation::new(
            "Tj",
            vec![Object::String(escape_pdf_text(text), lopdf::StringFormat::Literal)],
        ),
        Operation::new("ET", vec![]),
        Operation::new("Q", vec![]),
    ]
}

pub fn watermark(bytes: &[u8], text: &str, opts: &WatermarkOptions) -> Result<Vec<u8>> {
    if text.trim().is_empty() {
        return Err(PdfError::InvalidRequest("watermark text is empty".into()));
    }
    let mut doc = load(bytes)?;
    for pid in page_ids(&doc) {
        let (w, h) = page_box(&doc, pid);
        ensure_stamp_resources(&mut doc, pid, opts.opacity.clamp(0.0, 1.0));
        let mut ops = Vec::new();
        if opts.tile {
            let step_x = (text.chars().count() as f32 * opts.font_size * 0.6) + 80.0;
            let step_y = opts.font_size * 4.0;
            let mut y = step_y / 2.0;
            while y < h + step_y {
                let mut x = step_x / 2.0;
                while x < w + step_x {
                    ops.extend(text_ops(text, opts.font_size, x, y, opts.rotation_degrees, 0.5));
                    x += step_x;
                }
                y += step_y;
            }
        } else {
            ops.extend(text_ops(text, opts.font_size, w / 2.0, h / 2.0, opts.rotation_degrees, 0.5));
        }
        stamp_page(&mut doc, pid, ops)?;
    }
    save(&mut doc)
}

pub fn page_numbers(bytes: &[u8], opts: &PageNumberOptions) -> Result<Vec<u8>> {
    let mut doc = load(bytes)?;
    let ids = page_ids(&doc);
    let total = ids.len();
    for (i, pid) in ids.into_iter().enumerate() {
        let (w, _h) = page_box(&doc, pid);
        ensure_stamp_resources(&mut doc, pid, 1.0);
        let label = opts
            .format
            .replace("{n}", &(opts.start_at + i as u32).to_string())
            .replace("{total}", &total.to_string());
        let ops = text_ops(&label, opts.font_size, w / 2.0, opts.margin_bottom, 0.0, 0.2);
        stamp_page(&mut doc, pid, ops)?;
    }
    save(&mut doc)
}

// ------------------------------------------------------------ text extract

pub fn extract_text(bytes: &[u8], password: &str) -> Result<String> {
    let doc = if password.is_empty() { load(bytes)? } else { load_pw(bytes, password)? };
    let total = page_ids(&doc).len() as u32;
    let pages: Vec<u32> = (1..=total).collect();
    doc.extract_text(&pages).map_err(|e| PdfError::InvalidPdf(e.to_string()))
}

// ------------------------------------------------------- protect / unlock

/// Password-protect with AES-256 (PDF 2.0 V5/R6), random file key from OS RNG.
pub fn protect(bytes: &[u8], user_password: &str, owner_password: &str) -> Result<Vec<u8>> {
    if user_password.is_empty() && owner_password.is_empty() {
        return Err(PdfError::InvalidRequest("password is empty".into()));
    }
    let mut doc = load(bytes)?;
    let mut key = [0u8; 32];
    getrandom::fill(&mut key).map_err(|e| PdfError::InvalidPdf(e.to_string()))?;
    let aes256: Arc<dyn CryptFilter> = Arc::new(Aes256CryptFilter);
    let state = EncryptionState::try_from(EncryptionVersion::V5 {
        encrypt_metadata: true,
        crypt_filters: BTreeMap::from([(b"StdCF".to_vec(), aes256)]),
        file_encryption_key: &key,
        stream_filter: b"StdCF".to_vec(),
        string_filter: b"StdCF".to_vec(),
        owner_password,
        user_password,
        permissions: Permissions::all(),
    })
    .map_err(|e| PdfError::InvalidPdf(e.to_string()))?;
    doc.encrypt(&state).map_err(|e| PdfError::InvalidPdf(e.to_string()))?;
    save(&mut doc)
}

/// Remove password protection (caller must know the password).
pub fn unlock(bytes: &[u8], password: &str) -> Result<Vec<u8>> {
    let mut doc = load_pw(bytes, password)?;
    save(&mut doc)
}

// ------------------------------------------------------------------ misc

pub fn resave_clean(bytes: &[u8]) -> Result<Vec<u8>> {
    let mut doc = load(bytes)?;
    doc.prune_objects();
    doc.renumber_objects();
    doc.compress();
    save(&mut doc)
}

/// Create a simple multi-page PDF (tests, demos, JPG->PDF base).
pub fn create_text_pdf(pages_text: &[&str], width_pt: f32, height_pt: f32) -> Result<Vec<u8>> {
    let mut doc = Document::with_version("1.5");
    let pages_id = doc.new_object_id();
    let font_id = doc.add_object(dictionary! {
        "Type" => "Font", "Subtype" => "Type1",
        "BaseFont" => "Helvetica", "Encoding" => "WinAnsiEncoding",
    });
    let mut kids = Vec::new();
    for text in pages_text {
        let content = Content {
            operations: vec![
                Operation::new("BT", vec![]),
                Operation::new("Tf", vec!["F1".into(), 24.into()]),
                Operation::new("Td", vec![72.into(), (height_pt - 100.0).into()]),
                Operation::new(
                    "Tj",
                    vec![Object::String(escape_pdf_text(text), lopdf::StringFormat::Literal)],
                ),
                Operation::new("ET", vec![]),
            ],
        };
        let encoded = content.encode().map_err(|e| PdfError::InvalidPdf(e.to_string()))?;
        let content_id = doc.add_object(Stream::new(dictionary! {}, encoded));
        let page_id = doc.add_object(dictionary! {
            "Type" => "Page",
            "Parent" => pages_id,
            "MediaBox" => vec![0.into(), 0.into(), width_pt.into(), height_pt.into()],
            "Contents" => content_id,
            "Resources" => dictionary! { "Font" => dictionary! { "F1" => font_id } },
        });
        kids.push(page_id.into());
    }
    let count = kids.len() as i64;
    doc.objects.insert(
        pages_id,
        Object::Dictionary(dictionary! { "Type" => "Pages", "Kids" => kids, "Count" => count }),
    );
    let catalog_id = doc.add_object(dictionary! { "Type" => "Catalog", "Pages" => pages_id });
    doc.trailer.set("Root", catalog_id);
    save(&mut doc)
}

pub(crate) fn page_box_pub(doc: &Document, page_id: ObjectId) -> (f32, f32) {
    page_box(doc, page_id)
}
