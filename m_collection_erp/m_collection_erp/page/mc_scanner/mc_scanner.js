// MC Scanner page (Module 3) — camera scanning lives INSIDE the ERP.
// QR codes carry internal identifiers only; every result is fetched from the
// certified ERP database via whitelisted APIs and rendered in the desk UI.
// No URLs are embedded in codes, so nothing can redirect outside the ERP.

frappe.pages["mc-scanner"].on_page_load = function (wrapper) {
	const page = frappe.ui.make_app_page({
		parent: wrapper,
		title: "Scan Product",
		single_column: true,
	});
	const $body = $(page.body);
	let controller = null;
	let current_code = null;
	let last_scan = { code: null, at: 0 };

	$body.html(`
		<div class="mc-scanner-wrap" style="max-width: 720px; margin: 0 auto;">
			<div class="mc-mode btn-group" style="margin-bottom: 12px;">
				<button class="btn btn-default mc-mode-product">Scan Product</button>
				<button class="btn btn-default mc-mode-shelf">Scan Shelf</button>
			</div>
			<div id="mc-video-frame" style="border:1px solid #d1d8dd; border-radius: 4px; min-height: 240px; overflow:hidden;">
				<video id="mc-video" playsinline style="width:100%; display:block;"></video>
			</div>
			<div style="margin-top: 8px; display:flex; gap:8px;">
				<button class="btn btn-primary btn-sm" id="mc-start">Start Camera</button>
				<button class="btn btn-default btn-sm" id="mc-stop">Stop</button>
				<button class="btn btn-default btn-sm" id="mc-torch">Torch</button>
				<select id="mc-camera" class="form-control btn-sm" style="max-width: 220px;"></select>
			</div>
			<div style="margin-top: 12px;">
				<input id="mc-manual" class="form-control" placeholder="Manual SKU search (fallback when camera is unavailable)" />
			</div>
			<div id="mc-result" style="margin-top: 16px;"></div>
		</div>
	`);

	function guard_duplicate(code) {
		const now = Date.now();
		if (current_code === code && now - last_scan.at < 5000) {
			return true;
		}
		last_scan = { code, at: now };
		return false;
	}

	function show_error(msg) {
		$("#mc-result").html(
			`<div class="alert alert-danger">${frappe.utils.escape_html(msg)}</div>`
		);
	}

	function render_product(p) {
		const locs = (p.locations || [])
			.map(
				(l) =>
					`<li><b>SHELF: ${frappe.utils.escape_html(l.shelf)}${l.row ? ", ROW: " + frappe.utils.escape_html(l.row) : ""}</b> — AVAILABLE: ${l.qty} PAIRS</li>`
			)
			.join("");
		const badge = p.quality
			? `<span class="label label-info" style="font-size: 13px; margin-left: 8px;">${p.quality}</span>`
			: "";
		$("#mc-result").html(`
			<div class="panel panel-default">
				<div class="panel-body">
					<h4>${frappe.utils.escape_html(p.full_name || p.item_name)} ${badge}</h4>
					<p class="text-muted">${frappe.utils.escape_html(p.brand || "")} ${frappe.utils.escape_html(p.model || "")} ${frappe.utils.escape_html(p.edition || "")}</p>
					<p>Colour: <b>${frappe.utils.escape_html(p.colour || "—")}</b> · Sole: <b>${frappe.utils.escape_html(p.sole_colour || "—")}</b> · Ankle: <b>${frappe.utils.escape_html(p.ankle_profile || "—")}</b> · UK: <b>${frappe.utils.escape_html(p.uk_size || "—")}</b></p>
					<p>SKU: <b>${frappe.utils.escape_html(p.sku)}</b> · Variant ID: <b>${frappe.utils.escape_html(p.variant_id)}</b></p>
					<p>Available: <b>${p.available}</b> · Reserved: <b>${p.reserved}</b> · Total: <b>${p.total}</b> · Price: <b>${frappe.format(p.price, { fieldtype: "Currency" })}</b> · <span class="label ${p.available > 0 ? "label-success" : "label-danger"}">${frappe.utils.escape_html(p.stock_status)}</span></p>
					${locs ? `<h5>Exact location</h5><ul>${locs}</ul>` : `<p class="text-warning">No row-tagged location recorded.</p>`}
					<div style="margin-top: 10px; display:flex; gap:8px;">
						<button class="btn btn-primary btn-sm" id="mc-pos">Open POS Billing</button>
						<button class="btn btn-default btn-sm" id="mc-locate">Locate Product</button>
						${frappe.user.has_role("Stock Manager") ? `<button class="btn btn-default btn-sm" id="mc-move">Move Stock</button>` : ""}
					</div>
				</div>
			</div>
		`);
		$("#mc-pos").on("click", () => frappe.set_route("pos", "MC Shop Till 1"));
		$("#mc-locate").on("click", () =>
			frappe.set_route("Form", "Item", p.sku)
		);
		$("#mc-move").on("click", () => {
			frappe.prompt(
				{ fieldname: "tgt", label: "Target row (e.g. SH12-R03)", fieldtype: "Data", reqd: 1 },
				(values) => {
					frappe
						.xcall("m_collection_erp.api.scanner.move_stock", {
							code: p.sku, qty: 1, src_row: (p.locations || [{}])[0].row, tgt_row: values.tgt,
						})
						.then((r) => frappe.show_alert({ message: "Moved", indicator: "green" }))
						.catch((e) => frappe.msgprint(e.message || String(e)));
				}
			);
		});
	}

	function render_shelf(s) {
		const rows = (s.shelf_stock || [])
			.map(
				(b) =>
					`<tr><td>${frappe.utils.escape_html(b.item_code)}</td><td>${frappe.utils.escape_html(b.item_name || "")}</td><td>${b.quality || ""}</td><td style="text-align:right">${b.qty}</td></tr>`
			)
			.join("");
		$("#mc-result").html(`
			<div class="panel panel-default">
				<div class="panel-heading"><b>Shelf ${frappe.utils.escape_html(s.shelf)}</b> — stock on this shelf</div>
				<table class="table">
					<tr><th>SKU</th><th>Item</th><th>Quality</th><th style="text-align:right">Pairs</th></tr>
					${rows || `<tr><td colspan="4" class="text-muted">Empty shelf</td></tr>`}
				</table>
			</div>
		`);
	}

	function handle_code(code) {
		if (guard_duplicate(code)) return;
		current_code = code;
		const mode = $body.find(".mc-mode-shelf.btn-primary").length ? "shelf" : "product";
		if (mode === "shelf") {
			frappe
				.xcall("m_collection_erp.api.scanner.scan_shelf", { code })
				.then(render_shelf)
				.catch((e) => show_error(e.message || String(e)));
		} else {
			frappe
				.xcall("m_collection_erp.api.scanner.scan_product", { code })
				.then(render_product)
				.catch((e) => show_error(e.message || String(e)));
		}
	}

	function load_library(cb) {
		if (window.Html5Qrcode) return cb();
		const src = "/assets/m_collection_erp/js/html5-qrcode.min.js";
		$.getScript(src)
			.done(() => cb())
			.fail(() =>
				frappe.show_alert({
					message: "Camera library not available — use the manual SKU search below.",
					indicator: "orange",
				})
			);
	}

	function start_camera() {
		load_library(() => {
			if (!window.Html5Qrcode) return;
			const formats = window.Html5QrcodeSupportedFormats || {};
			controller = new Html5Qrcode("mc-video-frame", {
				formatsToSupport: [formats.QR_CODE, formats.CODE_128, formats.EAN_13, formats.UPC_A].filter(Boolean),
			});
			controller
				.start(
					{ facingMode: "environment" },
					{ fps: 10, qrbox: 260 },
					(text) => handle_code(text),
					() => {}
				)
				.then(() => controller.applyVideoConstraints && controller.applyVideoConstraints().catch(() => {}))
				.catch((err) => {
					frappe.show_alert({
						message: "Camera unavailable or permission denied — use manual SKU search.",
						indicator: "orange",
					});
				});
		});
	}

	function stop_camera() {
		if (controller) {
			controller.stop().then(() => controller.clear()).catch(() => {});
			controller = null;
		}
	}

	$body.on("click", "#mc-start", start_camera);
	$body.on("click", "#mc-stop", stop_camera);
	$body.on("click", "#mc-torch", () => {
		if (controller && controller.toggleFlash) {
			controller.toggleFlash().catch(() => frappe.show_alert({ message: "Torch not available", indicator: "orange" }));
		}
	});
	$body.on("click", ".mc-mode-product", function () {
		$body.find(".mc-mode button").removeClass("btn-primary");
		$(this).addClass("btn-primary");
	});
	$body.on("click", ".mc-mode-shelf", function () {
		$body.find(".mc-mode button").removeClass("btn-primary");
		$(this).addClass("btn-primary");
	});
	$body.on("keypress", "#mc-manual", function (e) {
		if (e.which === 13) {
			const q = $(this).val().trim();
			if (!q) return;
			frappe
				.xcall("m_collection_erp.api.scanner.search_items", { q })
				.then((items) => {
					const rows = (items || [])
						.map(
							(x) =>
								`<li><a href="#" class="mc-hit" data-sku="${frappe.utils.escape_html(x.sku)}">${frappe.utils.escape_html(x.sku)}</a> — ${frappe.utils.escape_html(x.item_name || "")} (${x.quality || ""}, available ${x.available})</li>`
						)
						.join("");
					$("#mc-result").html(`<div class="panel panel-default"><div class="panel-body"><h5>Search results</h5><ul>${rows}</ul></div></div>`);
					$body.find(".mc-hit").on("click", function (e) {
						e.preventDefault();
						handle_code($(this).data("sku"));
					});
				});
		}
	});

	start_camera();
};

frappe.pages["mc-scanner"].on_page_show = function () {};
