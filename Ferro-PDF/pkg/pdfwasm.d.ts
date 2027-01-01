declare namespace wasm_bindgen {
    /* tslint:disable */
    /* eslint-disable */

    export function docx_to_pdf(bytes: Uint8Array | number[]): Uint8Array;

    export function pdf_delete_pages(bytes: Uint8Array | number[], pages_csv: string): Uint8Array;

    /**
     * pages_csv: "1,3,5" (1-based)
     */
    export function pdf_extract_pages(bytes: Uint8Array | number[], pages_csv: string): Uint8Array;

    export function pdf_extract_text(bytes: Uint8Array | number[]): string;

    export function pdf_extract_text_pw(bytes: Uint8Array | number[], password: string): string;

    /**
     * Full info incl. all metadata fields.
     */
    export function pdf_info_full_json(bytes: Uint8Array | number[], password: string): string;

    export function pdf_info_json(bytes: Uint8Array | number[]): string;

    export function pdf_merge_two(a: Uint8Array | number[], b: Uint8Array | number[]): Uint8Array;

    export function pdf_page_numbers(bytes: Uint8Array | number[], start_at: number): Uint8Array;

    /**
     * format supports {n} and {total}, e.g. "Page {n} of {total}".
     */
    export function pdf_page_numbers_opts(bytes: Uint8Array | number[], start_at: number, format: string, font_size: number): Uint8Array;

    export function pdf_protect(bytes: Uint8Array | number[], password: string): Uint8Array;

    /**
     * Owner password may differ; empty owner = same as user.
     */
    export function pdf_protect_owner(bytes: Uint8Array | number[], user_password: string, owner_password: string): Uint8Array;

    export function pdf_reorder_pages(bytes: Uint8Array | number[], order_csv: string): Uint8Array;

    export function pdf_resave_clean(bytes: Uint8Array | number[]): Uint8Array;

    export function pdf_rotate_all(bytes: Uint8Array | number[], degrees: number): Uint8Array;

    /**
     * pages_csv empty = all pages.
     */
    export function pdf_rotate_pages(bytes: Uint8Array | number[], pages_csv: string, degrees: number): Uint8Array;

    /**
     * Empty string clears the field.
     */
    export function pdf_set_metadata(bytes: Uint8Array | number[], title: string, author: string, subject: string, keywords: string): Uint8Array;

    /**
     * Position-aware PDF -> Word: tables, columns, colours, sizes and bold
     * are reconstructed from the PDF content stream. Runs fully in-tab.
     */
    export function pdf_to_docx(bytes: Uint8Array | number[], password: string): Uint8Array;

    export function pdf_unlock(bytes: Uint8Array | number[], password: string): Uint8Array;

    export function pdf_watermark(bytes: Uint8Array | number[], text: string): Uint8Array;

    export function pdf_watermark_opts(bytes: Uint8Array | number[], text: string, font_size: number, opacity: number, rotation: number, tile: boolean): Uint8Array;

}
declare type InitInput = RequestInfo | URL | Response | BufferSource | WebAssembly.Module;

declare interface InitOutput {
    readonly memory: WebAssembly.Memory;
    readonly docx_to_pdf: (a: number, b: number, c: number) => void;
    readonly pdf_delete_pages: (a: number, b: number, c: number, d: number, e: number) => void;
    readonly pdf_extract_pages: (a: number, b: number, c: number, d: number, e: number) => void;
    readonly pdf_extract_text: (a: number, b: number, c: number) => void;
    readonly pdf_extract_text_pw: (a: number, b: number, c: number, d: number, e: number) => void;
    readonly pdf_info_full_json: (a: number, b: number, c: number, d: number, e: number) => void;
    readonly pdf_info_json: (a: number, b: number, c: number) => void;
    readonly pdf_merge_two: (a: number, b: number, c: number, d: number, e: number) => void;
    readonly pdf_page_numbers: (a: number, b: number, c: number, d: number) => void;
    readonly pdf_page_numbers_opts: (a: number, b: number, c: number, d: number, e: number, f: number, g: number) => void;
    readonly pdf_protect: (a: number, b: number, c: number, d: number, e: number) => void;
    readonly pdf_protect_owner: (a: number, b: number, c: number, d: number, e: number, f: number, g: number) => void;
    readonly pdf_reorder_pages: (a: number, b: number, c: number, d: number, e: number) => void;
    readonly pdf_resave_clean: (a: number, b: number, c: number) => void;
    readonly pdf_rotate_all: (a: number, b: number, c: number, d: number) => void;
    readonly pdf_rotate_pages: (a: number, b: number, c: number, d: number, e: number, f: number) => void;
    readonly pdf_set_metadata: (a: number, b: number, c: number, d: number, e: number, f: number, g: number, h: number, i: number, j: number, k: number) => void;
    readonly pdf_to_docx: (a: number, b: number, c: number, d: number, e: number) => void;
    readonly pdf_unlock: (a: number, b: number, c: number, d: number, e: number) => void;
    readonly pdf_watermark: (a: number, b: number, c: number, d: number, e: number) => void;
    readonly pdf_watermark_opts: (a: number, b: number, c: number, d: number, e: number, f: number, g: number, h: number, i: number) => void;
    readonly __wbindgen_export: (a: number) => void;
    readonly __wbindgen_export2: () => number;
    readonly __wbindgen_externrefs: WebAssembly.Table;
    readonly __wbindgen_add_to_stack_pointer: (a: number) => number;
    readonly __wbindgen_export3: (a: number, b: number) => number;
    readonly __wbindgen_export4: (a: number, b: number, c: number) => void;
    readonly __wbindgen_export5: (a: number) => void;
    readonly __wbindgen_export6: (a: number, b: number, c: number, d: number) => number;
    readonly __wbindgen_start: () => void;
}

declare type SyncInitInput = BufferSource | WebAssembly.Module;

declare namespace wasm_bindgen {
    /**
     * Instantiates the given `module`, which can either be bytes or
     * a precompiled `WebAssembly.Module`.
     *
     * @param {{ module: SyncInitInput }} module - Passing `SyncInitInput` directly is deprecated.
     *
     * @returns {InitOutput}
     */
    export function initSync(module: { module: SyncInitInput } | SyncInitInput): InitOutput;
}

/**
 * If `module_or_path` is {RequestInfo} or {URL}, makes a request and
 * for everything else, calls `WebAssembly.instantiate` directly.
 *
 * @param {{ module_or_path: InitInput | Promise<InitInput> }} module_or_path - Passing `InitInput` directly is deprecated.
 *
 * @returns {Promise<InitOutput>}
 */
declare function wasm_bindgen (module_or_path?: { module_or_path: InitInput | Promise<InitInput> } | InitInput | Promise<InitInput>): Promise<InitOutput>;
