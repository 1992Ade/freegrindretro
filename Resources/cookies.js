function (choice) {
	// Answers a cookie notice as the person chose: "refuse", "accept", or "hide"
	// (puts the notice away without answering). Returns what it did, or "".
	var known = {
		refuse: '[data-cookiebanner="accept_only_essential_button"], [data-testid="cookie-policy-manage-dialog-decline-button"]',
		accept: '[data-cookiebanner="accept_button"], [data-testid="cookie-policy-manage-dialog-accept-button"], [data-testid="cookie-policy-dialog-accept-button"]'
	};
	var words = {
		refuse: /declin|refus|only allow essential|essential (cookies )?only|ablehnen|nur (erforderliche|essenzielle|notwendige)|rechaz|solo.*(esencial|necesari|essenzial)|rifiuta|recus|apenas.*essencia|отклон|только необходим|拒绝|仅/i,
		accept: /(allow|accept) (all|cookies)|accept$|autoriser (tous|les cookies)|tout accepter|accepter|alle (cookies )?(erlauben|akzeptieren)|zulassen|permitir|aceptar|consenti|accetta|aceitar|разреш|принять|允许|接受/i
	};
	function text(e) { return ((e.getAttribute("aria-label") || "") + " " + (e.value || "") + " " + (e.textContent || "")).replace(/\s+/g, " ").trim(); }
	function press(e) {
		var r = e.getBoundingClientRect(), at = { bubbles: true, cancelable: true, view: window, clientX: r.left + r.width / 2, clientY: r.top + r.height / 2 };
		["mousedown", "mouseup"].forEach(function (t) { e.dispatchEvent(new MouseEvent(t, at)); });
		e.click();
	}
	if (choice !== "hide") {
		var sure = document.querySelector(known[choice]);
		if (sure) { press(sure); return "pressed " + (sure.getAttribute("data-cookiebanner") || sure.getAttribute("data-testid")); }
		var all = [].slice.call(document.querySelectorAll("button, [role=button], input[type=submit], a")), best = null;
		all.forEach(function (e) {
			var t = text(e);
			if (t.length > 90 || !words[choice].test(t)) return;
			if (choice === "accept" && words.refuse.test(t)) return;
			if (!best || t.length < text(best).length) best = e;
		});
		if (!best) return "";
		press(best);
		return "pressed " + text(best).slice(0, 60);
	}
	var hidden = 0;
	[].slice.call(document.querySelectorAll("div, section, dialog, aside, form")).forEach(function (e) {
		var c = getComputedStyle(e);
		if (c.position !== "fixed" && c.position !== "absolute") return;
		var r = e.getBoundingClientRect();
		if (r.width < innerWidth * 0.6 || r.height < 80) return;
		if (!/cookie/i.test(e.textContent || "") || e.querySelector("input[type=password], input[name=email]")) return;
		e.style.setProperty("display", "none", "important");
		hidden++;
	});
	// The dark layers that were behind it.
	for (var i = 0; i < 4; i++) {
		var top = document.elementFromPoint(innerWidth / 2, innerHeight / 2);
		while (top && top !== document.body && top !== document.documentElement) {
			var s = getComputedStyle(top);
			if (s.position === "fixed" && !top.querySelector("input") && !(top.textContent || "").trim()) { top.style.setProperty("display", "none", "important"); hidden++; break; }
			top = top.parentElement;
		}
	}
	[document.documentElement, document.body].forEach(function (e) { e.style.setProperty("overflow", "auto", "important"); e.style.setProperty("position", "static", "important"); });
	return hidden ? "hidden " + hidden : "";
}
