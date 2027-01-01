//! Position-aware layout reconstruction for PDF -> Word fidelity.
//!
//! Technique (same family as Camelot/Tabula + professional converters):
//! 1. Parse the page content stream: every text segment with exact (x, y),
//!    font size, bold/italic (from BaseFont), fill colour; every drawn
//!    rectangle/line (ruling lines, cell shading).
//! 2. **Lattice table detection**: ruling lines form a grid; cells are the
//!    spaces between lines; a missing internal line = merged cell
//!    (colspan); filled rects behind a cell = shading colour.
//! 3. **Column detection**: vertical gutter clustering; reading order is
//!    full-width blocks in y-order, then left column, then right column.
//! 4. Emit DOCX with real tables (exact cell widths, borders, shading,
//!    gridSpan), coloured/bold runs at original sizes, and borderless
//!    2-column tables for multi-column text so Word shows the same layout.

use crate::{load, load_pw, page_box_pub, page_ids, PdfError, Result};
use lopdf::{Document, Object, ObjectId};
use std::collections::BTreeMap;

#[derive(Debug, Clone)]
pub struct Segment {
    pub text: String,
    pub x: f32,
    pub y: f32,
    pub size: f32,
    pub bold: bool,
    pub italic: bool,
    pub color: (u8, u8, u8),
    pub width: f32,
}

#[derive(Debug, Clone)]
pub struct DrawRect {
    pub x: f32,
    pub y: f32,
    pub w: f32,
    pub h: f32,
    pub fill: Option<(u8, u8, u8)>,
    pub stroke: bool,
}

#[derive(Debug, Clone, Default)]
pub struct PageLayout {
    pub width: f32,
    pub height: f32,
    pub segments: Vec<Segment>,
    pub rects: Vec<DrawRect>,
}

fn num(o: &Object) -> f32 {
    match o {
        Object::Integer(i) => *i as f32,
        Object::Real(r) => *r as f32,
        _ => 0.0,
    }
}

fn font_flags(doc: &Document, page_id: ObjectId) -> BTreeMap<Vec<u8>, (bool, bool)> {
    let mut map = BTreeMap::new();
    if let Ok(fonts) = doc.get_page_fonts(page_id) {
        for (name, font_dict) in fonts {
            let mut bold = false;
            let mut italic = false;
            if let Ok(Object::Name(n)) = font_dict.get(b"BaseFont") {
                let s = String::from_utf8_lossy(n).to_lowercase();
                bold = s.contains("bold");
                italic = s.contains("italic") || s.contains("oblique");
            }
            map.insert(name, (bold, italic));
        }
    }
    map
}

/// Parse one page's content stream into positioned segments + drawn rects.
pub fn extract_page_layout(doc: &Document, page_id: ObjectId) -> PageLayout {
    let (width, height) = page_box_pub(doc, page_id);
    let fonts = font_flags(doc, page_id);
    let content_bytes = doc.get_page_content(page_id);
    let content = match lopdf::content::Content::decode(&content_bytes) {
        Ok(c) => c,
        Err(_) => return PageLayout { width, height, ..Default::default() },
    };

    #[derive(Clone, Copy)]
    struct State {
        ctm: [f32; 6],
        fill: (u8, u8, u8),
    }
    let mut state = State { ctm: [1.0, 0.0, 0.0, 1.0, 0.0, 0.0], fill: (0, 0, 0) };
    let mut stack: Vec<State> = Vec::new();
    let apply = |ctm: [f32; 6], x: f32, y: f32| -> (f32, f32) {
        (ctm[0] * x + ctm[2] * y + ctm[4], ctm[1] * x + ctm[3] * y + ctm[5])
    };

    let mut segments: Vec<Segment> = Vec::new();
    let mut rects: Vec<DrawRect> = Vec::new();
    let mut path_rects: Vec<(f32, f32, f32, f32)> = Vec::new();
    let mut path_points: Vec<(f32, f32)> = Vec::new();

    // Text state
    let mut font_name: Vec<u8> = Vec::new();
    let mut font_size: f32 = 11.0;
    let mut tx = 0.0f32;
    let mut ty = 0.0f32;
    let mut line_x = 0.0f32;
    let mut leading = 0.0f32;

    let push_text = |segments: &mut Vec<Segment>,
                         text: String,
                         tx: &mut f32,
                         ty: f32,
                         font_size: f32,
                         font_name: &[u8],
                         fill: (u8, u8, u8),
                         ctm: [f32; 6]| {
        if text.trim().is_empty() {
            return;
        }
        let (bold, italic) = fonts.get(font_name).copied().unwrap_or((false, false));
        let scale = ctm[0].abs().max(0.01);
        let size = font_size * scale;
        let width = text.chars().count() as f32 * size * if bold { 0.58 } else { 0.52 };
        let (x, y) = apply(ctm, *tx, ty);
        segments.push(Segment { text, x, y, size, bold, italic, color: fill, width });
        *tx += width / scale;
    };

    for op in &content.operations {
        let ops = &op.operands;
        match op.operator.as_str() {
            "q" => stack.push(state),
            "Q" => {
                if let Some(s) = stack.pop() {
                    state = s;
                }
            }
            "cm" if ops.len() == 6 => {
                let m = [num(&ops[0]), num(&ops[1]), num(&ops[2]), num(&ops[3]), num(&ops[4]), num(&ops[5])];
                let c = state.ctm;
                state.ctm = [
                    m[0] * c[0] + m[1] * c[2],
                    m[0] * c[1] + m[1] * c[3],
                    m[2] * c[0] + m[3] * c[2],
                    m[2] * c[1] + m[3] * c[3],
                    m[4] * c[0] + m[5] * c[2] + c[4],
                    m[4] * c[1] + m[5] * c[3] + c[5],
                ];
            }
            "rg" if ops.len() == 3 => {
                state.fill = (
                    (num(&ops[0]).clamp(0.0, 1.0) * 255.0) as u8,
                    (num(&ops[1]).clamp(0.0, 1.0) * 255.0) as u8,
                    (num(&ops[2]).clamp(0.0, 1.0) * 255.0) as u8,
                );
            }
            "g" if ops.len() == 1 => {
                let v = (num(&ops[0]).clamp(0.0, 1.0) * 255.0) as u8;
                state.fill = (v, v, v);
            }
            "k" if ops.len() == 4 => {
                let (c, m, yv, k) = (num(&ops[0]), num(&ops[1]), num(&ops[2]), num(&ops[3]));
                state.fill = (
                    (255.0 * (1.0 - c) * (1.0 - k)) as u8,
                    (255.0 * (1.0 - m) * (1.0 - k)) as u8,
                    (255.0 * (1.0 - yv) * (1.0 - k)) as u8,
                );
            }
            "Tf" if ops.len() == 2 => {
                if let Object::Name(n) = &ops[0] {
                    font_name = n.clone();
                }
                font_size = num(&ops[1]);
            }
            "TL" if ops.len() == 1 => leading = num(&ops[0]),
            "Td" | "TD" if ops.len() == 2 => {
                line_x += num(&ops[0]);
                ty += num(&ops[1]);
                tx = line_x;
                if op.operator == "TD" {
                    leading = -num(&ops[1]);
                }
            }
            "Tm" if ops.len() == 6 => {
                tx = num(&ops[4]);
                ty = num(&ops[5]);
                line_x = tx;
                if num(&ops[3]).abs() > 0.01 {
                    // vertical scale folded into size via CTM-like factor
                    font_size = font_size.max(1.0);
                }
            }
            "T*" => {
                ty -= if leading > 0.0 { leading } else { font_size * 1.2 };
                tx = line_x;
            }
            "Tj" | "'" | "\"" => {
                if op.operator != "Tj" {
                    ty -= if leading > 0.0 { leading } else { font_size * 1.2 };
                    tx = line_x;
                }
                if let Some(Object::String(bytes, _)) = ops.last() {
                    let text = String::from_utf8_lossy(bytes).into_owned();
                    push_text(&mut segments, text, &mut tx, ty, font_size, &font_name, state.fill, state.ctm);
                }
            }
            "TJ" => {
                if let Some(Object::Array(arr)) = ops.first() {
                    let mut text = String::new();
                    for item in arr {
                        match item {
                            Object::String(bytes, _) => {
                                text.push_str(&String::from_utf8_lossy(bytes));
                            }
                            Object::Integer(i) if *i < -120 => text.push(' '),
                            Object::Real(r) if *r < -120.0 => text.push(' '),
                            _ => {}
                        }
                    }
                    push_text(&mut segments, text, &mut tx, ty, font_size, &font_name, state.fill, state.ctm);
                }
            }
            "re" if ops.len() == 4 => {
                let (x, y) = apply(state.ctm, num(&ops[0]), num(&ops[1]));
                let w = num(&ops[2]) * state.ctm[0].abs();
                let h = num(&ops[3]) * state.ctm[3].abs();
                path_rects.push((x, y, w, h));
            }
            "m" | "l" if ops.len() == 2 => {
                path_points.push(apply(state.ctm, num(&ops[0]), num(&ops[1])));
            }
            "S" | "s" | "f" | "F" | "f*" | "B" | "B*" | "b" | "b*" => {
                let filled = op.operator.contains('f') || op.operator.contains('B') || op.operator.contains('b');
                let stroked = op.operator.contains('S') || op.operator.contains('B') || op.operator.contains('b');
                for (x, y, w, h) in path_rects.drain(..) {
                    rects.push(DrawRect {
                        x,
                        y,
                        w,
                        h,
                        fill: if filled { Some(state.fill) } else { None },
                        stroke: stroked,
                    });
                }
                // Line segments -> thin rects
                for pair in path_points.windows(2) {
                    let (x1, y1) = pair[0];
                    let (x2, y2) = pair[1];
                    if (x1 - x2).abs() < 1.0 && (y1 - y2).abs() > 4.0 {
                        rects.push(DrawRect {
                            x: x1 - 0.5,
                            y: y1.min(y2),
                            w: 1.0,
                            h: (y2 - y1).abs(),
                            fill: None,
                            stroke: true,
                        });
                    } else if (y1 - y2).abs() < 1.0 && (x1 - x2).abs() > 4.0 {
                        rects.push(DrawRect {
                            x: x1.min(x2),
                            y: y1 - 0.5,
                            w: (x2 - x1).abs(),
                            h: 1.0,
                            fill: None,
                            stroke: true,
                        });
                    }
                }
                path_points.clear();
            }
            "n" => {
                path_rects.clear();
                path_points.clear();
            }
            _ => {}
        }
    }
    PageLayout { width, height, segments, rects }
}

// ------------------------------------------------------------ table detect

#[derive(Debug, Clone)]
pub struct TableCell {
    pub segments: Vec<Segment>,
    pub colspan: usize,
    pub shading: Option<(u8, u8, u8)>,
    pub width_pt: f32,
}

#[derive(Debug, Clone)]
pub struct DetectedTable {
    pub x: f32,
    pub y_top: f32,
    pub y_bottom: f32,
    pub rows: Vec<Vec<TableCell>>,
    pub col_widths: Vec<f32>,
    pub row_heights: Vec<f32>,
}

fn cluster(values: &mut Vec<f32>, tol: f32) -> Vec<f32> {
    values.sort_by(|a, b| a.partial_cmp(b).unwrap());
    let mut out: Vec<f32> = Vec::new();
    for v in values.drain(..) {
        if out.last().map(|l: &f32| (l - v).abs() > tol).unwrap_or(true) {
            out.push(v);
        }
    }
    out
}

/// Lattice method: ruling lines -> grid -> cells (merged = missing line).
pub fn detect_table(layout: &PageLayout) -> Option<DetectedTable> {
    #[derive(Clone, Copy)]
    #[allow(dead_code)]
    struct HLine { y: f32, x1: f32, x2: f32 }
    #[derive(Clone, Copy)]
    struct VLine { x: f32, y1: f32, y2: f32 }
    let mut hlines: Vec<HLine> = Vec::new();
    let mut vlines: Vec<VLine> = Vec::new();
    for r in &layout.rects {
        if r.h <= 2.5 && r.w > 30.0 {
            hlines.push(HLine { y: r.y + r.h / 2.0, x1: r.x, x2: r.x + r.w });
        } else if r.w <= 2.5 && r.h > 12.0 {
            vlines.push(VLine { x: r.x + r.w / 2.0, y1: r.y, y2: r.y + r.h });
        } else if r.stroke && r.w > 30.0 && r.h > 12.0 {
            // Stroked outline rect contributes its four edges.
            hlines.push(HLine { y: r.y, x1: r.x, x2: r.x + r.w });
            hlines.push(HLine { y: r.y + r.h, x1: r.x, x2: r.x + r.w });
            vlines.push(VLine { x: r.x, y1: r.y, y2: r.y + r.h });
            vlines.push(VLine { x: r.x + r.w, y1: r.y, y2: r.y + r.h });
        }
    }
    if hlines.len() < 3 || vlines.len() < 3 {
        return None;
    }
    let mut ys: Vec<f32> = hlines.iter().map(|l| l.y).collect();
    let ys = cluster(&mut ys, 2.0);
    let mut xs: Vec<f32> = vlines.iter().map(|l| l.x).collect();
    let xs = cluster(&mut xs, 2.0);
    if ys.len() < 3 || xs.len() < 3 {
        return None;
    }
    // Table must contain some text inside its bounds.
    let (x_min, x_max) = (xs[0], *xs.last().unwrap());
    let (y_min, y_max) = (ys[0], *ys.last().unwrap());
    let inside = layout
        .segments
        .iter()
        .filter(|s| s.x >= x_min - 2.0 && s.x <= x_max && s.y >= y_min - 4.0 && s.y <= y_max + 4.0)
        .count();
    if inside < 2 {
        return None;
    }

    let col_widths: Vec<f32> = xs.windows(2).map(|w| w[1] - w[0]).collect();
    let mut rows: Vec<Vec<TableCell>> = Vec::new();
    let mut row_heights: Vec<f32> = Vec::new();
    // PDF y grows upward; rows top-first = descending y bands.
    for band in (0..ys.len() - 1).rev() {
        let (y_bottom, y_top) = (ys[band], ys[band + 1]);
        let mid = (y_bottom + y_top) / 2.0;
        // Vertical lines covering this band.
        let mut band_xs: Vec<f32> = vlines
            .iter()
            .filter(|v| v.y1 <= mid + 1.0 && v.y2 >= mid - 1.0)
            .map(|v| v.x)
            .collect();
        let band_xs = cluster(&mut band_xs, 2.0);
        if band_xs.len() < 2 {
            continue;
        }
        let mut row: Vec<TableCell> = Vec::new();
        for cell in band_xs.windows(2) {
            let (cx1, cx2) = (cell[0], cell[1]);
            let colspan = xs
                .iter()
                .filter(|x| **x > cx1 + 2.0 && **x < cx2 - 2.0)
                .count()
                + 1;
            let mut segs: Vec<Segment> = layout
                .segments
                .iter()
                .filter(|s| {
                    let cx = s.x + s.width / 2.0;
                    cx >= cx1 - 1.0 && cx <= cx2 + 1.0 && s.y >= y_bottom - 2.0 && s.y <= y_top + 2.0
                })
                .cloned()
                .collect();
            segs.sort_by(|a, b| b.y.partial_cmp(&a.y).unwrap().then(a.x.partial_cmp(&b.x).unwrap()));
            // Shading: filled rect covering most of the cell, not near-white.
            let shading = layout
                .rects
                .iter()
                .filter(|r| r.h > 4.0 && r.w > 10.0)
                .filter_map(|r| r.fill.map(|c| (r, c)))
                .find(|(r, c)| {
                    let covers = r.x <= cx1 + 3.0
                        && r.x + r.w >= cx2 - 3.0
                        && r.y <= y_bottom + 3.0
                        && r.y + r.h >= y_top - 3.0;
                    let near_white = c.0 > 245 && c.1 > 245 && c.2 > 245;
                    covers && !near_white
                })
                .map(|(_, c)| c);
            row.push(TableCell { segments: segs, colspan, shading, width_pt: cx2 - cx1 });
        }
        rows.push(row);
        row_heights.push(y_top - y_bottom);
    }
    if rows.is_empty() {
        return None;
    }
    Some(DetectedTable { x: x_min, y_top: y_max, y_bottom: y_min, rows, col_widths, row_heights })
}

// ------------------------------------------------------------- docx output

fn hex(c: (u8, u8, u8)) -> String {
    format!("{:02X}{:02X}{:02X}", c.0, c.1, c.2)
}

fn seg_run(seg: &Segment) -> docx_rs::Run {
    let mut run = docx_rs::Run::new()
        .add_text(seg.text.clone())
        .size((seg.size * 2.0).round() as usize)
        .color(hex(seg.color));
    if seg.bold {
        run = run.bold();
    }
    if seg.italic {
        run = run.italic();
    }
    run
}

/// Group segments into visual lines (same baseline), top-first.
fn lines_of(mut segs: Vec<Segment>) -> Vec<Vec<Segment>> {
    segs.sort_by(|a, b| b.y.partial_cmp(&a.y).unwrap().then(a.x.partial_cmp(&b.x).unwrap()));
    let mut lines: Vec<Vec<Segment>> = Vec::new();
    for seg in segs {
        if let Some(line) = lines.last_mut() {
            let base_y = line[0].y;
            if (base_y - seg.y).abs() <= seg.size.max(8.0) * 0.45 {
                line.push(seg);
                continue;
            }
        }
        lines.push(vec![seg]);
    }
    for line in &mut lines {
        line.sort_by(|a, b| a.x.partial_cmp(&b.x).unwrap());
    }
    lines
}

fn line_paragraph(line: &[Segment]) -> docx_rs::Paragraph {
    let mut para = docx_rs::Paragraph::new();
    let max_size = line.iter().map(|s| s.size).fold(0.0f32, f32::max);
    if max_size >= 17.0 {
        para = para.style("Heading1");
    } else if max_size >= 14.0 {
        para = para.style("Heading2");
    }
    for (i, seg) in line.iter().enumerate() {
        if i > 0 {
            let prev = &line[i - 1];
            let gap = seg.x - (prev.x + prev.width);
            if gap > seg.size * 0.25 && !prev.text.ends_with(' ') && !seg.text.starts_with(' ') {
                para = para.add_run(docx_rs::Run::new().add_text(" "));
            }
        }
        para = para.add_run(seg_run(seg));
    }
    para
}

fn table_to_docx(table: &DetectedTable) -> docx_rs::Table {
    let rows: Vec<docx_rs::TableRow> = table
        .rows
        .iter()
        .enumerate()
        .map(|(row_idx, row)| {
            let cells: Vec<docx_rs::TableCell> = row
                .iter()
                .map(|cell| {
                    let mut tc = docx_rs::TableCell::new()
                        .width((cell.width_pt * 20.0) as usize, docx_rs::WidthType::Dxa);
                    if cell.colspan > 1 {
                        tc = tc.grid_span(cell.colspan);
                    }
                    if let Some(color) = cell.shading {
                        tc = tc.shading(docx_rs::Shading::new().fill(hex(color)));
                    }
                    if cell.segments.is_empty() {
                        tc = tc.add_paragraph(docx_rs::Paragraph::new());
                    } else {
                        for line in lines_of(cell.segments.clone()) {
                            tc = tc.add_paragraph(line_paragraph(&line));
                        }
                    }
                    tc
                })
                .collect();
            let height = table.row_heights.get(row_idx).copied().unwrap_or(24.0);
            docx_rs::TableRow::new(cells).row_height(height * 20.0)
        })
        .collect();
    docx_rs::Table::new(rows)
}

/// PDF -> DOCX with position-aware layout: tables (lattice), columns,
/// colours, sizes, bold. Falls back to plain text flow when a page has
/// no positioned segments.
pub fn pdf_to_docx_layout(bytes: &[u8], password: &str) -> Result<Vec<u8>> {
    let doc = if password.is_empty() { load(bytes)? } else { load_pw(bytes, password)? };
    let ids = page_ids(&doc);
    let mut docx = docx_rs::Docx::new()
        .add_style(
            docx_rs::Style::new("Heading1", docx_rs::StyleType::Paragraph)
                .name("Heading 1")
                .size(36)
                .bold(),
        )
        .add_style(
            docx_rs::Style::new("Heading2", docx_rs::StyleType::Paragraph)
                .name("Heading 2")
                .size(30)
                .bold(),
        );

    for (page_idx, pid) in ids.iter().enumerate() {
        let layout = extract_page_layout(&doc, *pid);
        if layout.segments.is_empty() {
            // Scanned/image page: no text layer (OCR layer is roadmap).
            if page_idx + 1 < ids.len() {
                docx = docx.add_paragraph(
                    docx_rs::Paragraph::new()
                        .add_run(docx_rs::Run::new().add_break(docx_rs::BreakType::Page)),
                );
            }
            continue;
        }
        let table = detect_table(&layout);
        let (table_top, table_bottom) = table
            .as_ref()
            .map(|t| (t.y_top, t.y_bottom))
            .unwrap_or((f32::MIN, f32::MIN));
        let in_table = |s: &Segment| {
            table.is_some() && s.y >= table_bottom - 2.0 && s.y <= table_top + 2.0
                && s.x >= table.as_ref().unwrap().x - 2.0
        };

        // Blocks in reading order: above-table, table, below-table.
        // Within a block: two-column detection via gutter.
        let emit_block = |docx: docx_rs::Docx, segs: Vec<Segment>, page_w: f32| -> docx_rs::Docx {
            if segs.is_empty() {
                return docx;
            }
            let mid = page_w / 2.0;
            let left: Vec<&Segment> = segs.iter().filter(|s| s.x + s.width < mid - 10.0).collect();
            let right: Vec<&Segment> = segs.iter().filter(|s| s.x > mid + 10.0).collect();
            let full: Vec<&Segment> = segs
                .iter()
                .filter(|s| !(s.x + s.width < mid - 10.0) && !(s.x > mid + 10.0))
                .collect();
            let two_col = left.len() >= 3 && right.len() >= 3 && full.len() * 3 <= segs.len();
            if two_col {
                // Full-width lines first (titles), then columns side by side
                // in a borderless table — Word shows the same 2-column look.
                let mut docx = docx;
                for line in lines_of(full.iter().map(|s| (*s).clone()).collect()) {
                    docx = docx.add_paragraph(line_paragraph(&line));
                }
                let col_cell = |segs: &[&Segment]| {
                    let mut tc = docx_rs::TableCell::new()
                        .width(((page_w / 2.0 - 36.0) * 20.0) as usize, docx_rs::WidthType::Dxa)
                        .clear_all_border();
                    for line in lines_of(segs.iter().map(|s| (*s).clone()).collect()) {
                        tc = tc.add_paragraph(line_paragraph(&line));
                    }
                    tc
                };
                let nil = |pos| {
                    docx_rs::TableBorder::new(pos).border_type(docx_rs::BorderType::Nil)
                };
                let borders = docx_rs::TableBorders::with_empty()
                    .set(nil(docx_rs::TableBorderPosition::Top))
                    .set(nil(docx_rs::TableBorderPosition::Left))
                    .set(nil(docx_rs::TableBorderPosition::Bottom))
                    .set(nil(docx_rs::TableBorderPosition::Right))
                    .set(nil(docx_rs::TableBorderPosition::InsideH))
                    .set(nil(docx_rs::TableBorderPosition::InsideV));
                let table = docx_rs::Table::without_borders(vec![docx_rs::TableRow::new(vec![
                    col_cell(&left),
                    col_cell(&right),
                ])])
                .set_borders(borders);
                docx.add_table(table)
            } else {
                let mut docx = docx;
                for line in lines_of(segs) {
                    docx = docx.add_paragraph(line_paragraph(&line));
                }
                docx
            }
        };

        let above: Vec<Segment> = layout
            .segments
            .iter()
            .filter(|s| !in_table(s) && s.y > table_top)
            .cloned()
            .collect();
        let below: Vec<Segment> = layout
            .segments
            .iter()
            .filter(|s| !in_table(s) && s.y <= table_top)
            .cloned()
            .collect();
        if table.is_some() {
            docx = emit_block(docx, above, layout.width);
            docx = docx.add_table(table_to_docx(table.as_ref().unwrap()));
            docx = emit_block(docx, below, layout.width);
        } else {
            docx = emit_block(docx, layout.segments.clone(), layout.width);
        }
        if page_idx + 1 < ids.len() {
            docx = docx.add_paragraph(
                docx_rs::Paragraph::new()
                    .add_run(docx_rs::Run::new().add_break(docx_rs::BreakType::Page)),
            );
        }
    }

    let mut cursor = std::io::Cursor::new(Vec::new());
    docx.build()
        .pack(&mut cursor)
        .map_err(|e| PdfError::InvalidPdf(e.to_string()))?;
    Ok(cursor.into_inner())
}
