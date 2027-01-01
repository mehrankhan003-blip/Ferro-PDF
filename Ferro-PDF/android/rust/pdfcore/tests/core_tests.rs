use pdfcore::*;

fn sample() -> Vec<u8> {
    create_text_pdf(
        &["Page One Alpha", "Page Two Bravo", "Page Three Charlie", "Page Four Delta"],
        595.0,
        842.0,
    )
    .unwrap()
}

#[test]
fn info_and_text() {
    let pdf = sample();
    let info = info(&pdf).unwrap();
    assert_eq!(info.page_count, 4);
    assert!(!info.encrypted);
    assert_eq!(info.page_sizes[0], (595.0, 842.0));
    let text = extract_text(&pdf, "").unwrap();
    assert!(text.contains("Alpha"), "text was: {text}");
    assert!(text.contains("Delta"), "text was: {text}");
}

#[test]
fn merge_two() {
    let a = sample();
    let b = create_text_pdf(&["Extra One", "Extra Two"], 595.0, 842.0).unwrap();
    let merged = merge(&[&a, &b]).unwrap();
    assert_eq!(info(&merged).unwrap().page_count, 6);
    let text = extract_text(&merged, "").unwrap();
    assert!(text.contains("Alpha") && text.contains("Extra Two"));
}

#[test]
fn extract_delete_reorder_split() {
    let pdf = sample();
    let ex = extract_pages(&pdf, &[2, 4]).unwrap();
    assert_eq!(info(&ex).unwrap().page_count, 2);
    let t = extract_text(&ex, "").unwrap();
    assert!(t.contains("Bravo") && t.contains("Delta") && !t.contains("Alpha"));

    let del = delete_pages(&pdf, &[1, 3]).unwrap();
    assert_eq!(info(&del).unwrap().page_count, 2);

    let re = reorder_pages(&pdf, &[4, 3, 2, 1]).unwrap();
    let t = extract_text(&re, "").unwrap();
    assert!(t.find("Delta").unwrap() < t.find("Alpha").unwrap(), "text: {t}");

    let parts = split_each(&pdf).unwrap();
    assert_eq!(parts.len(), 4);
    for p in &parts {
        assert_eq!(info(p).unwrap().page_count, 1);
    }
}

#[test]
fn rotate_pages() {
    let pdf = sample();
    let rot = rotate(&pdf, &[1], 90).unwrap();
    let rot_info = info(&rot).unwrap();
    assert_eq!(rot_info.page_sizes[0], (842.0, 595.0));
    assert_eq!(rot_info.page_sizes[1], (595.0, 842.0));
    let all = rotate(&pdf, &[], 180).unwrap();
    assert_eq!(info(&all).unwrap().page_sizes[0], (595.0, 842.0));
    assert!(rotate(&pdf, &[], 45).is_err());
}

#[test]
fn metadata_roundtrip() {
    let pdf = sample();
    let meta = Metadata {
        title: Some("Jerry Report".into()),
        author: Some("Jerry".into()),
        keywords: Some("pdf,rust,offline".into()),
        ..Default::default()
    };
    let out = set_metadata(&pdf, &meta).unwrap();
    let info = info(&out).unwrap();
    assert_eq!(info.metadata.title.as_deref(), Some("Jerry Report"));
    assert_eq!(info.metadata.author.as_deref(), Some("Jerry"));
    assert_eq!(info.metadata.keywords.as_deref(), Some("pdf,rust,offline"));
}

#[test]
fn watermark_and_page_numbers() {
    let pdf = sample();
    let wm = watermark(&pdf, "CONFIDENTIAL", &WatermarkOptions::default()).unwrap();
    assert_eq!(info(&wm).unwrap().page_count, 4);
    assert!(extract_text(&wm, "").unwrap().contains("CONFIDENTIAL"));

    let tiled = watermark(
        &pdf,
        "DRAFT",
        &WatermarkOptions { tile: true, font_size: 36.0, ..Default::default() },
    )
    .unwrap();
    assert!(extract_text(&tiled, "").unwrap().matches("DRAFT").count() >= 4);

    let numbered = page_numbers(&pdf, &PageNumberOptions::default()).unwrap();
    let t = extract_text(&numbered, "").unwrap();
    assert!(t.contains("Page 1 of 4"), "text: {t}");
    assert!(t.contains("Page 4 of 4"), "text: {t}");
}

#[test]
fn protect_unlock_aes256() {
    let pdf = sample();
    let locked = protect(&pdf, "user123", "owner456").unwrap();
    // Without password: cannot read content.
    assert!(extract_text(&locked, "").is_err() || info(&locked).map(|i| i.encrypted).unwrap_or(true));
    // Wrong password fails.
    assert!(unlock(&locked, "wrong").is_err());
    // Correct user password unlocks; result is a normal readable PDF.
    let opened = unlock(&locked, "user123").unwrap();
    assert_eq!(info(&opened).unwrap().page_count, 4);
    assert!(extract_text(&opened, "").unwrap().contains("Alpha"));
    // Info with password reports encryption.
    let info = info_with_password(&locked, "user123").unwrap();
    assert_eq!(info.page_count, 4);
}

#[test]
fn invalid_inputs_error_cleanly() {
    assert!(info(b"not a pdf").is_err());
    assert!(merge(&[]).is_err());
    let pdf = sample();
    assert!(extract_pages(&pdf, &[99]).is_err());
    assert!(extract_pages(&pdf, &[]).is_err());
    assert!(delete_pages(&pdf, &[1, 2, 3, 4]).is_err());
    assert!(reorder_pages(&pdf, &[1, 1, 2, 3]).is_err());
    assert!(watermark(&pdf, "  ", &WatermarkOptions::default()).is_err());
    assert!(protect(&pdf, "", "").is_err());
}

#[test]
fn resave_clean_keeps_pages() {
    let pdf = sample();
    let out = resave_clean(&pdf).unwrap();
    assert_eq!(info(&out).unwrap().page_count, 4);
    assert!(out.starts_with(b"%PDF"));
}

#[test]
fn pdf_to_docx_and_back() {
    let pdf = create_text_pdf(
        &["ANNUAL REPORT", "Revenue grew strongly this year across all regions and product lines."],
        595.0,
        842.0,
    )
    .unwrap();
    let docx = pdf_to_docx(&pdf, "").unwrap();
    assert!(docx.starts_with(b"PK"), "docx must be a zip");
    // Verify document.xml inside the docx contains our text + heading style.
    let mut archive = zip::ZipArchive::new(std::io::Cursor::new(&docx)).unwrap();
    let mut xml = String::new();
    use std::io::Read;
    archive.by_name("word/document.xml").unwrap().read_to_string(&mut xml).unwrap();
    assert!(xml.contains("ANNUAL REPORT"), "xml: {xml:.400}");
    assert!(xml.contains("Revenue grew"), "xml: {xml:.400}");
    assert!(xml.contains("Heading1"), "heading style missing: {xml:.400}");

    // Round trip: docx -> pdf keeps the text.
    let back = docx_to_pdf(&docx).unwrap();
    assert!(back.starts_with(b"%PDF"));
    assert_eq!(info(&back).unwrap().page_count, 1);
    let text = extract_text(&back, "").unwrap();
    assert!(text.contains("ANNUAL REPORT"), "text: {text}");
    assert!(text.contains("Revenue grew"), "text: {text}");
}

#[test]
fn docx_to_pdf_multipage_and_table() {
    // Build a docx with heading, long body (forces wrap) and a table.
    let long = "Offline processing keeps every file on the device. ".repeat(60);
    let mut cursor = std::io::Cursor::new(Vec::new());
    docx_rs::Docx::new()
        .add_style(
            docx_rs::Style::new("Heading1", docx_rs::StyleType::Paragraph)
                .name("Heading 1").size(32).bold(),
        )
        .add_paragraph(
            docx_rs::Paragraph::new().style("Heading1")
                .add_run(docx_rs::Run::new().add_text("Privacy First").size(32).bold()),
        )
        .add_paragraph(
            docx_rs::Paragraph::new()
                .add_run(docx_rs::Run::new().add_text(long).size(22)),
        )
        .add_table(docx_rs::Table::new(vec![
            docx_rs::TableRow::new(vec![
                docx_rs::TableCell::new().add_paragraph(
                    docx_rs::Paragraph::new().add_run(docx_rs::Run::new().add_text("Tool")),
                ),
                docx_rs::TableCell::new().add_paragraph(
                    docx_rs::Paragraph::new().add_run(docx_rs::Run::new().add_text("Status")),
                ),
            ]),
            docx_rs::TableRow::new(vec![
                docx_rs::TableCell::new().add_paragraph(
                    docx_rs::Paragraph::new().add_run(docx_rs::Run::new().add_text("Merge")),
                ),
                docx_rs::TableCell::new().add_paragraph(
                    docx_rs::Paragraph::new().add_run(docx_rs::Run::new().add_text("Working")),
                ),
            ]),
        ]))
        .build()
        .pack(&mut cursor)
        .unwrap();
    let docx = cursor.into_inner();
    let pdf = docx_to_pdf(&docx).unwrap();
    let info = info(&pdf).unwrap();
    assert!(info.page_count >= 1);
    let text = extract_text(&pdf, "").unwrap();
    assert!(text.contains("Privacy First"), "text: {text:.300}");
    assert!(text.contains("Offline processing"), "text: {text:.300}");
    assert!(text.contains("Merge") && text.contains("Working"), "table text: {text:.500}");
    assert!(docx_to_pdf(b"not a docx").is_err());
}

/// Fancy sample: coloured heading, two text columns, bordered table with
/// shaded merged header cell — then verify PDF->Word keeps the structure.
#[test]
fn fancy_table_columns_to_docx() {
    use lopdf::content::{Content, Operation};
    use lopdf::{dictionary, Document, Object, Stream};

    let mut doc = Document::with_version("1.5");
    let pages_id = doc.new_object_id();
    let helv = doc.add_object(dictionary! {
        "Type" => "Font", "Subtype" => "Type1", "BaseFont" => "Helvetica",
        "Encoding" => "WinAnsiEncoding",
    });
    let helv_b = doc.add_object(dictionary! {
        "Type" => "Font", "Subtype" => "Type1", "BaseFont" => "Helvetica-Bold",
        "Encoding" => "WinAnsiEncoding",
    });
    let mut ops: Vec<Operation> = Vec::new();
    let text = |ops: &mut Vec<Operation>, font: &str, size: i64, x: i64, y: i64, s: &str| {
        ops.push(Operation::new("BT", vec![]));
        ops.push(Operation::new("Tf", vec![font.into(), size.into()]));
        ops.push(Operation::new("Tm", vec![1.into(), 0.into(), 0.into(), 1.into(), x.into(), y.into()]));
        ops.push(Operation::new("Tj", vec![Object::string_literal(s)]));
        ops.push(Operation::new("ET", vec![]));
    };
    // Coloured heading (dark blue)
    ops.push(Operation::new("rg", vec![0.0.into(), 0.2.into(), 0.6.into()]));
    text(&mut ops, "F2", 20, 56, 770, "Quarterly Sales Report");
    ops.push(Operation::new("rg", vec![0.into(), 0.into(), 0.into()]));
    // Two columns of body text
    for (i, line) in ["Left column first line here", "Left column second line", "Left column third line"].iter().enumerate() {
        text(&mut ops, "F1", 11, 56, 730 - (i as i64) * 16, line);
    }
    for (i, line) in ["Right column first line", "Right column second line", "Right column third line"].iter().enumerate() {
        text(&mut ops, "F1", 11, 330, 730 - (i as i64) * 16, line);
    }
    // Table: x 56..539, cols at 56/220/380/539, rows y 640/600/560/520
    // Header row merged across all columns, shaded light blue.
    ops.push(Operation::new("rg", vec![0.85.into(), 0.90.into(), 1.0.into()]));
    ops.push(Operation::new("re", vec![56.into(), 600.into(), 483.into(), 40.into()]));
    ops.push(Operation::new("f", vec![]));
    ops.push(Operation::new("rg", vec![0.into(), 0.into(), 0.into()]));
    // Ruling lines as thin filled rects (lattice)
    let hline = |ops: &mut Vec<Operation>, y: i64| {
        ops.push(Operation::new("re", vec![56.into(), y.into(), 483.into(), 1.into()]));
        ops.push(Operation::new("f", vec![]));
    };
    let vline = |ops: &mut Vec<Operation>, x: i64, y: i64, h: i64| {
        ops.push(Operation::new("re", vec![x.into(), y.into(), 1.into(), h.into()]));
        ops.push(Operation::new("f", vec![]));
    };
    for y in [640, 600, 560, 520] { hline(&mut ops, y); }
    for x in [56, 539] { vline(&mut ops, x, 520, 120); }
    for x in [220, 380] { vline(&mut ops, x, 520, 80); } // inner verticals stop below merged header
    text(&mut ops, "F2", 13, 180, 614, "Sales Summary 2026");
    text(&mut ops, "F2", 11, 66, 574, "Region");
    text(&mut ops, "F2", 11, 230, 574, "Units");
    text(&mut ops, "F2", 11, 390, 574, "Revenue");
    text(&mut ops, "F1", 11, 66, 534, "Sindh");
    text(&mut ops, "F1", 11, 230, 534, "1200");
    text(&mut ops, "F1", 11, 390, 534, "Rs 4.5M");

    let encoded = Content { operations: ops }.encode().unwrap();
    let content_id = doc.add_object(Stream::new(dictionary! {}, encoded));
    let page_id = doc.add_object(dictionary! {
        "Type" => "Page", "Parent" => pages_id,
        "MediaBox" => vec![0.into(), 0.into(), 595.into(), 842.into()],
        "Contents" => content_id,
        "Resources" => dictionary! { "Font" => dictionary! { "F1" => helv, "F2" => helv_b } },
    });
    doc.objects.insert(pages_id, Object::Dictionary(dictionary! {
        "Type" => "Pages", "Kids" => vec![page_id.into()], "Count" => 1,
    }));
    let catalog_id = doc.add_object(dictionary! { "Type" => "Catalog", "Pages" => pages_id });
    doc.trailer.set("Root", catalog_id);
    let mut pdf = Vec::new();
    doc.save_to(&mut pdf).unwrap();

    // Layout extraction sanity
    let loaded = Document::load_mem(&pdf).unwrap();
    let pid = *loaded.get_pages().values().next().unwrap();
    let layout = pdfcore::layout::extract_page_layout(&loaded, pid);
    assert!(layout.segments.len() >= 12, "segments: {}", layout.segments.len());
    let table = pdfcore::layout::detect_table(&layout).expect("table must be detected");
    assert_eq!(table.rows.len(), 3, "rows: {:?}", table.rows.len());
    assert_eq!(table.rows[0].len(), 1, "merged header = 1 cell");
    assert_eq!(table.rows[0][0].colspan, 3, "header spans 3 columns");
    assert!(table.rows[0][0].shading.is_some(), "header shading detected");
    assert_eq!(table.rows[1].len(), 3);
    assert_eq!(table.rows[2].len(), 3);

    // Convert and verify document.xml structure
    let docx = pdfcore::pdf_to_docx_layout(&pdf, "").unwrap();
    let _ = std::fs::create_dir_all("/tmp/fancy");
    let _ = std::fs::write("/tmp/fancy/sample.pdf", &pdf);
    let _ = std::fs::write("/tmp/fancy/converted.docx", &docx);
    let mut archive = zip::ZipArchive::new(std::io::Cursor::new(&docx)).unwrap();
    let mut xml = String::new();
    use std::io::Read;
    archive.by_name("word/document.xml").unwrap().read_to_string(&mut xml).unwrap();
    for needle in [
        "Quarterly Sales Report", "Sales Summary 2026", "Region", "Revenue",
        "Sindh", "Rs 4.5M", "Left column first", "Right column first",
        "gridSpan", "shd", "tbl",
    ] {
        assert!(xml.contains(needle), "missing {needle} in docx xml");
    }
    // Column order: left column text appears before right column in the
    // borderless column table cell order.
    assert!(
        xml.find("Left column first").unwrap() < xml.find("Right column first").unwrap(),
        "column reading order"
    );
}
