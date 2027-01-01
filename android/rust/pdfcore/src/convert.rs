//! PDF <-> Word (.docx) conversion, fully local.
//!
//! Honest fidelity note: PDF has no paragraph/heading semantics — it is
//! positioned glyphs. PDF->Word therefore reconstructs structure with
//! heuristics (line grouping, heading detection). Text content is preserved;
//! exact layout (columns, tables, floating elements) is best-effort, unlike
//! a server-side LibreOffice conversion. Word->PDF lays out paragraphs,
//! runs (bold/italic/size), headings and tables with a simple flow layout.

use crate::{load, load_pw, page_ids, save, PdfError, Result};
use lopdf::content::{Content, Operation};
use lopdf::{dictionary, Document, Object, Stream};
use std::io::{Cursor, Read};

// ------------------------------------------------------------- PDF -> DOCX

fn is_heading(line: &str) -> bool {
    let t = line.trim();
    if t.is_empty() || t.len() > 70 {
        return false;
    }
    if t.ends_with('.') || t.ends_with(',') || t.ends_with(';') {
        return false;
    }
    let letters: Vec<char> = t.chars().filter(|c| c.is_alphabetic()).collect();
    if letters.len() >= 3 && letters.iter().all(|c| c.is_uppercase()) {
        return true; // ALL CAPS line
    }
    // Numbered heading: "1. Introduction", "2.3 Methods"
    let mut chars = t.chars();
    if chars.next().map(|c| c.is_ascii_digit()).unwrap_or(false)
        && t.contains(". ")
        && t.split_whitespace().count() <= 8
    {
        return true;
    }
    // Short title-case line without sentence punctuation
    let words: Vec<&str> = t.split_whitespace().collect();
    words.len() >= 2
        && words.len() <= 7
        && words
            .iter()
            .all(|w| w.chars().next().map(|c| c.is_uppercase() || c.is_ascii_digit()).unwrap_or(false))
}

/// Extract embedded JPEG images (DCTDecode XObjects) as raw bytes + size.
fn extract_jpeg_images(doc: &Document) -> Vec<(Vec<u8>, u32, u32)> {
    let mut images = Vec::new();
    for (_, obj) in &doc.objects {
        if let Object::Stream(stream) = obj {
            let d = &stream.dict;
            let is_image = matches!(d.get(b"Subtype"), Ok(Object::Name(n)) if n == b"Image");
            let is_jpeg = match d.get(b"Filter") {
                Ok(Object::Name(n)) => n == b"DCTDecode",
                Ok(Object::Array(a)) => a
                    .iter()
                    .any(|o| matches!(o, Object::Name(n) if n == b"DCTDecode")),
                _ => false,
            };
            if is_image && is_jpeg {
                let w = match d.get(b"Width") {
                    Ok(Object::Integer(i)) => *i as u32,
                    _ => 0,
                };
                let h = match d.get(b"Height") {
                    Ok(Object::Integer(i)) => *i as u32,
                    _ => 0,
                };
                if w > 0 && h > 0 && stream.content.starts_with(&[0xFF, 0xD8]) {
                    images.push((stream.content.clone(), w, h));
                }
            }
        }
    }
    images
}

/// Convert PDF to .docx: reconstructed paragraphs + headings, page breaks,
/// embedded JPEG images appended per document. Text is preserved;
/// layout is best-effort (see module docs).
pub fn pdf_to_docx(bytes: &[u8], password: &str) -> Result<Vec<u8>> {
    let doc = if password.is_empty() { load(bytes)? } else { load_pw(bytes, password)? };
    let total = page_ids(&doc).len() as u32;

    let mut docx = docx_rs::Docx::new()
        .add_style(
            docx_rs::Style::new("Heading1", docx_rs::StyleType::Paragraph)
                .name("Heading 1")
                .size(32)
                .bold(),
        )
        .add_style(
            docx_rs::Style::new("Heading2", docx_rs::StyleType::Paragraph)
                .name("Heading 2")
                .size(28)
                .bold(),
        );

    for page in 1..=total {
        let text = doc
            .extract_text(&[page])
            .map_err(|e| PdfError::InvalidPdf(e.to_string()))?;
        let mut paragraph = String::new();
        let mut flush = |docx: docx_rs::Docx, paragraph: &mut String| -> docx_rs::Docx {
            let trimmed = paragraph.trim().to_string();
            paragraph.clear();
            if trimmed.is_empty() {
                return docx;
            }
            docx.add_paragraph(
                docx_rs::Paragraph::new()
                    .add_run(docx_rs::Run::new().add_text(trimmed).size(22)),
            )
        };
        for raw_line in text.lines() {
            let line = raw_line.trim();
            if line.is_empty() {
                docx = flush(docx, &mut paragraph);
                continue;
            }
            if is_heading(line) && paragraph.trim().is_empty() {
                docx = docx.add_paragraph(
                    docx_rs::Paragraph::new()
                        .style("Heading1")
                        .add_run(docx_rs::Run::new().add_text(line).size(32).bold()),
                );
                continue;
            }
            if !paragraph.is_empty() {
                paragraph.push(' ');
            }
            paragraph.push_str(line);
            // Sentence end + reasonably long => paragraph boundary.
            if (line.ends_with('.') || line.ends_with('!') || line.ends_with('?'))
                && paragraph.len() > 200
            {
                docx = flush(docx, &mut paragraph);
            }
        }
        docx = flush(docx, &mut paragraph);
        if page < total {
            docx = docx.add_paragraph(
                docx_rs::Paragraph::new()
                    .add_run(docx_rs::Run::new().add_break(docx_rs::BreakType::Page)),
            );
        }
    }

    for (jpeg, w, h) in extract_jpeg_images(&doc) {
        // Scale to max 450pt wide (EMU: 12700 per point).
        let scale = (450.0 / w as f32).min(1.0);
        let pic = docx_rs::Pic::new(&jpeg)
            .size((w as f32 * scale * 12700.0) as u32, (h as f32 * scale * 12700.0) as u32);
        docx = docx.add_paragraph(
            docx_rs::Paragraph::new().add_run(docx_rs::Run::new().add_image(pic)),
        );
    }

    let mut cursor = Cursor::new(Vec::new());
    docx.build()
        .pack(&mut cursor)
        .map_err(|e| PdfError::InvalidPdf(e.to_string()))?;
    Ok(cursor.into_inner())
}

// ------------------------------------------------------------- DOCX -> PDF

#[derive(Debug, Clone, Default)]
struct Run {
    text: String,
    bold: bool,
    italic: bool,
    size_pt: f32,
}

#[derive(Debug, Clone, Default)]
struct Para {
    runs: Vec<Run>,
    heading: u8, // 0 = body, 1..=3
}

impl Para {
    fn text(&self) -> String {
        self.runs.iter().map(|r| r.text.as_str()).collect()
    }
    fn font_size(&self) -> f32 {
        match self.heading {
            1 => 20.0,
            2 => 16.0,
            3 => 13.0,
            _ => self
                .runs
                .iter()
                .map(|r| r.size_pt)
                .fold(11.0f32, |a, b| if b > 0.0 { a.max(b) } else { a }),
        }
    }
}

/// Parse word/document.xml into paragraphs (tables become tab-joined lines).
fn parse_docx(bytes: &[u8]) -> Result<Vec<Para>> {
    let mut archive = zip::ZipArchive::new(Cursor::new(bytes))
        .map_err(|e| PdfError::InvalidPdf(format!("not a docx: {e}")))?;
    let mut xml = String::new();
    archive
        .by_name("word/document.xml")
        .map_err(|e| PdfError::InvalidPdf(format!("docx missing document.xml: {e}")))?
        .read_to_string(&mut xml)
        .map_err(|e| PdfError::InvalidPdf(e.to_string()))?;

    use quick_xml::events::Event;
    let mut reader = quick_xml::Reader::from_str(&xml);
    let mut paras: Vec<Para> = Vec::new();
    let mut cur_para = Para::default();
    let mut cur_run = Run { size_pt: 11.0, ..Default::default() };
    let mut in_text = false;
    let mut in_run_props = false;
    let mut in_para_props = false;
    let mut table_depth = 0usize;
    let mut cell_texts: Vec<String> = Vec::new();
    let mut buf = Vec::new();

    fn local_name(e: &quick_xml::events::BytesStart) -> String {
        e.name().local_name().as_ref().to_string()
    }

    loop {
        match reader.read_event_into(&mut buf) {
            Ok(Event::Start(e)) => match local_name(&e).as_str() {
                "p" => {
                    cur_para = Para::default();
                }
                "pPr" => in_para_props = true,
                "r" => {
                    cur_run = Run { size_pt: 11.0, ..Default::default() };
                }
                "rPr" => in_run_props = true,
                "t" => in_text = true,
                "tbl" => table_depth += 1,
                "tc" => cell_texts.push(String::new()),
                "pStyle" if in_para_props => {
                    for attr in e.attributes().flatten() {
                        if attr.key.local_name().as_ref() == "val" {
                            let v = attr.value.to_lowercase();
                            if v.contains("heading1") || v == "title" {
                                cur_para.heading = 1;
                            } else if v.contains("heading2") {
                                cur_para.heading = 2;
                            } else if v.contains("heading") {
                                cur_para.heading = 3;
                            }
                        }
                    }
                }
                "b" if in_run_props => cur_run.bold = true,
                "i" if in_run_props => cur_run.italic = true,
                "sz" if in_run_props => {
                    for attr in e.attributes().flatten() {
                        if attr.key.local_name().as_ref() == "val" {
                            if let Ok(half) =
                                attr.value.parse::<f32>()
                            {
                                cur_run.size_pt = half / 2.0;
                            }
                        }
                    }
                }
                "tab" => cur_run.text.push('\t'),
                "br" => cur_run.text.push('\n'),
                _ => {}
            },
            Ok(Event::Empty(e)) => match local_name(&e).as_str() {
                "b" if in_run_props => cur_run.bold = true,
                "i" if in_run_props => cur_run.italic = true,
                "sz" if in_run_props => {
                    for attr in e.attributes().flatten() {
                        if attr.key.local_name().as_ref() == "val" {
                            if let Ok(half) =
                                attr.value.parse::<f32>()
                            {
                                cur_run.size_pt = half / 2.0;
                            }
                        }
                    }
                }
                "pStyle" if in_para_props => {
                    for attr in e.attributes().flatten() {
                        if attr.key.local_name().as_ref() == "val" {
                            let v = attr.value.to_lowercase();
                            if v.contains("heading1") || v == "title" {
                                cur_para.heading = 1;
                            } else if v.contains("heading2") {
                                cur_para.heading = 2;
                            } else if v.contains("heading") {
                                cur_para.heading = 3;
                            }
                        }
                    }
                }
                "tab" => cur_run.text.push('\t'),
                "br" => cur_run.text.push('\n'),
                _ => {}
            },
            Ok(Event::Text(e)) => {
                if in_text {
                    let t = e
                        .xml_content(quick_xml::XmlVersion::Implicit1_0)
                        .replace("&lt;", "<")
                        .replace("&gt;", ">")
                        .replace("&quot;", "\"")
                        .replace("&apos;", "'")
                        .replace("&amp;", "&");
                    cur_run.text.push_str(&t);
                }
            }
            Ok(Event::End(e)) => match e.name().local_name().as_ref() {
                "t" => in_text = false,
                "rPr" => in_run_props = false,
                "pPr" => in_para_props = false,
                "r" => {
                    if !cur_run.text.is_empty() {
                        if table_depth > 0 {
                            if let Some(cell) = cell_texts.last_mut() {
                                cell.push_str(&cur_run.text);
                            }
                        }
                        cur_para.runs.push(std::mem::take(&mut cur_run));
                    }
                }
                "p" => {
                    if table_depth == 0 && !cur_para.text().trim().is_empty() {
                        paras.push(std::mem::take(&mut cur_para));
                    }
                }
                "tr" => {
                    if !cell_texts.is_empty() {
                        let line = cell_texts.join("   |   ");
                        cell_texts.clear();
                        paras.push(Para {
                            runs: vec![Run { text: line, size_pt: 11.0, ..Default::default() }],
                            heading: 0,
                        });
                    }
                }
                "tbl" => table_depth = table_depth.saturating_sub(1),
                _ => {}
            },
            Ok(Event::Eof) => break,
            Err(e) => return Err(PdfError::InvalidPdf(format!("docx xml error: {e}"))),
            _ => {}
        }
        buf.clear();
    }
    if paras.is_empty() {
        return Err(PdfError::InvalidRequest("no text found in docx".into()));
    }
    Ok(paras)
}

/// Word-wrap text to a max character count (approx Helvetica metrics).
fn wrap(text: &str, max_chars: usize) -> Vec<String> {
    let mut lines = Vec::new();
    for hard in text.split('\n') {
        let mut line = String::new();
        for word in hard.split_whitespace() {
            if line.is_empty() {
                line = word.to_string();
            } else if line.len() + 1 + word.len() <= max_chars {
                line.push(' ');
                line.push_str(word);
            } else {
                lines.push(std::mem::take(&mut line));
                line = word.to_string();
            }
        }
        lines.push(line);
    }
    lines
}

/// Convert .docx to PDF with flow layout: A4, margins, headings, bold/italic.
pub fn docx_to_pdf(bytes: &[u8]) -> Result<Vec<u8>> {
    let paras = parse_docx(bytes)?;
    const PAGE_W: f32 = 595.0;
    const PAGE_H: f32 = 842.0;
    const MARGIN: f32 = 56.0;

    // Layout into pages of (text, size, bold, italic, y).
    struct Line {
        text: String,
        size: f32,
        bold: bool,
        italic: bool,
        y: f32,
    }
    let mut pages: Vec<Vec<Line>> = vec![Vec::new()];
    let mut y = PAGE_H - MARGIN;
    for para in &paras {
        let size = para.font_size();
        let bold = para.heading > 0 || para.runs.iter().any(|r| r.bold);
        let italic = para.runs.iter().any(|r| r.italic);
        let max_chars = ((PAGE_W - 2.0 * MARGIN) / (size * 0.52)) as usize;
        let line_height = size * 1.45;
        y -= if para.heading > 0 { size * 0.9 } else { size * 0.55 };
        for line in wrap(&para.text(), max_chars.max(10)) {
            if y < MARGIN + line_height {
                pages.push(Vec::new());
                y = PAGE_H - MARGIN;
            }
            pages.last_mut().unwrap().push(Line {
                text: line,
                size,
                bold,
                italic,
                y,
            });
            y -= line_height;
        }
    }

    let mut doc = Document::with_version("1.5");
    let pages_id = doc.new_object_id();
    let fonts: [(&str, &str); 4] = [
        ("F1", "Helvetica"),
        ("F2", "Helvetica-Bold"),
        ("F3", "Helvetica-Oblique"),
        ("F4", "Helvetica-BoldOblique"),
    ];
    let mut font_dict = lopdf::Dictionary::new();
    for (name, base) in fonts {
        let fid = doc.add_object(dictionary! {
            "Type" => "Font", "Subtype" => "Type1",
            "BaseFont" => base, "Encoding" => "WinAnsiEncoding",
        });
        font_dict.set(name, fid);
    }
    let mut kids = Vec::new();
    for page_lines in &pages {
        let mut ops = Vec::new();
        for line in page_lines {
            if line.text.is_empty() {
                continue;
            }
            let font = match (line.bold, line.italic) {
                (true, true) => "F4",
                (true, false) => "F2",
                (false, true) => "F3",
                (false, false) => "F1",
            };
            ops.push(Operation::new("BT", vec![]));
            ops.push(Operation::new("Tf", vec![font.into(), line.size.into()]));
            ops.push(Operation::new("Td", vec![MARGIN.into(), line.y.into()]));
            ops.push(Operation::new(
                "Tj",
                vec![Object::String(
                    crate::escape_pdf_text(&line.text),
                    lopdf::StringFormat::Literal,
                )],
            ));
            ops.push(Operation::new("ET", vec![]));
        }
        let encoded = Content { operations: ops }
            .encode()
            .map_err(|e| PdfError::InvalidPdf(e.to_string()))?;
        let content_id = doc.add_object(Stream::new(dictionary! {}, encoded));
        let page_id = doc.add_object(dictionary! {
            "Type" => "Page",
            "Parent" => pages_id,
            "MediaBox" => vec![0.into(), 0.into(), PAGE_W.into(), PAGE_H.into()],
            "Contents" => content_id,
            "Resources" => dictionary! { "Font" => Object::Dictionary(font_dict.clone()) },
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
