// Fills what the WebKit of iOS 12 to 13.3 lacks and current sign-in pages use.
// Each piece is added only when missing. Written for iOS 12 (no "?.", no "??").
(function () {
	"use strict";
	var w = window;
	function add(o, name, value) {
		if (!o || name in o) return;
		try { Object.defineProperty(o, name, { value: value, configurable: true, writable: true }); } catch (e) {}
	}
	add(w, "globalThis", w);
	add(w, "queueMicrotask", function (f) { Promise.resolve().then(f); });
	add(w, "requestIdleCallback", function (f) {
		return setTimeout(function () { f({ didTimeout: false, timeRemaining: function () { return 10; } }); }, 1);
	});
	add(w, "cancelIdleCallback", function (id) { clearTimeout(id); });
	add(w, "structuredClone", function (v) { return v === undefined ? v : JSON.parse(JSON.stringify(v)); });

	// Lists and texts
	function at(i) { i = Math.trunc(i) || 0; if (i < 0) i += this.length; return this[i]; }
	function findLast(f, me) { for (var i = this.length - 1; i >= 0; i--) if (f.call(me, this[i], i, this)) return this[i]; }
	function findLastIndex(f, me) { for (var i = this.length - 1; i >= 0; i--) if (f.call(me, this[i], i, this)) return i; return -1; }
	add(Array.prototype, "at", at);
	add(String.prototype, "at", at);
	add(Array.prototype, "findLast", findLast);
	add(Array.prototype, "findLastIndex", findLastIndex);
	add(Array.prototype, "toSorted", function (f) { return this.slice().sort(f); });
	add(Array.prototype, "toReversed", function () { return this.slice().reverse(); });
	add(Array.prototype, "flat", function (d) {
		d = d === undefined ? 1 : d;
		return this.reduce(function (o, x) { return o.concat(Array.isArray(x) && d > 1 ? x.flat(d - 1) : x); }, []);
	});
	add(Array.prototype, "flatMap", function (f, me) { return this.map(f, me).flat(); });
	add(String.prototype, "replaceAll", function (a, b) {
		if (a instanceof RegExp) return this.replace(a, b);
		var s = String(this), parts = s.split(String(a));
		return typeof b === "function" ? parts.reduce(function (o, x) { return o + b(a) + x; }) : parts.join(String(b).replace(/\$\$/g, "$"));
	});
	add(String.prototype, "matchAll", function (re) {
		var r = new RegExp(re, re.flags), s = String(this), out = [], m;
		while ((m = r.exec(s))) { out.push(m); if (m[0] === "") r.lastIndex++; }
		return out[Symbol.iterator]();
	});
	add(Object, "fromEntries", function (list) { var o = {}; Array.from(list).forEach(function (p) { o[p[0]] = p[1]; }); return o; });
	add(Object, "hasOwn", function (o, k) { return Object.prototype.hasOwnProperty.call(o, k); });

	// Promises
	add(Promise, "allSettled", function (list) {
		return Promise.all(Array.from(list).map(function (p) {
			return Promise.resolve(p).then(function (v) { return { status: "fulfilled", value: v }; }, function (e) { return { status: "rejected", reason: e }; });
		}));
	});
	add(Promise, "any", function (list) {
		return new Promise(function (ok, no) {
			var all = Array.from(list), left = all.length, errors = [];
			if (!left) no(new Error("All promises were rejected"));
			all.forEach(function (p, i) {
				Promise.resolve(p).then(ok, function (e) { errors[i] = e; if (!--left) { var x = new Error("All promises were rejected"); x.errors = errors; no(x); } });
			});
		});
	});
	if (!Promise.withResolvers) add(Promise, "withResolvers", function () {
		var o = {}; o.promise = new Promise(function (a, b) { o.resolve = a; o.reject = b; }); return o;
	});
	add(w, "WeakRef", function WeakRef(v) { this.deref = function () { return v; }; });
	add(w, "FinalizationRegistry", function FinalizationRegistry() { this.register = this.unregister = function () {}; });

	// Page
	if (w.MediaQueryList) {
		add(MediaQueryList.prototype, "addEventListener", function (t, f) { this.addListener(f); });
		add(MediaQueryList.prototype, "removeEventListener", function (t, f) { this.removeListener(f); });
	}
	if (w.Element) {
		add(Element.prototype, "replaceChildren", function () {
			while (this.firstChild) this.removeChild(this.firstChild);
			this.append.apply(this, arguments);
		});
		add(Element.prototype, "getAnimations", function () { return []; });
		// The end state at once: a page waiting for the animation goes on.
		add(Element.prototype, "animate", function (frames) {
			var last = Array.isArray(frames) ? frames[frames.length - 1] : null, el = this;
			if (last) Object.keys(last).forEach(function (k) { if (k !== "offset" && k !== "easing" && k !== "composite") el.style[k] = last[k]; });
			var a = { playState: "finished", currentTime: 0, onfinish: null, oncancel: null, effect: null,
				play: function () {}, pause: function () {}, cancel: function () {}, finish: function () {}, reverse: function () {}, commitStyles: function () {},
				addEventListener: function (t, f) { if (t === "finish") setTimeout(f, 0); }, removeEventListener: function () {} };
			a.finished = a.ready = Promise.resolve(a);
			setTimeout(function () { if (typeof a.onfinish === "function") a.onfinish({ target: a }); }, 0);
			return a;
		});
	}
	if (w.HTMLFormElement) add(HTMLFormElement.prototype, "requestSubmit", function (button) {
		if (button) { button.click(); return; }
		var e = new Event("submit", { bubbles: true, cancelable: true });
		if (this.dispatchEvent(e)) this.submit();
	});
	if (w.Blob) {
		var read = function (blob, how) {
			return new Promise(function (ok, no) { var r = new FileReader(); r.onload = function () { ok(r.result); }; r.onerror = no; r[how](blob); });
		};
		add(Blob.prototype, "text", function () { return read(this, "readAsText"); });
		add(Blob.prototype, "arrayBuffer", function () { return read(this, "readAsArrayBuffer"); });
	}
	if (w.crypto) add(w.crypto, "randomUUID", function () {
		return "10000000-1000-4000-8000-100000000000".replace(/[018]/g, function (c) {
			return (c ^ (crypto.getRandomValues(new Uint8Array(1))[0] & (15 >> (c / 4)))).toString(16);
		});
	});
	if (!("visualViewport" in w)) {
		var vv = document.createElement("i");
		Object.defineProperties(vv, {
			width: { get: function () { return w.innerWidth; } }, height: { get: function () { return w.innerHeight; } },
			scale: { get: function () { return 1; } }, offsetTop: { get: function () { return 0; } }, offsetLeft: { get: function () { return 0; } },
			pageTop: { get: function () { return w.pageYOffset; } }, pageLeft: { get: function () { return w.pageXOffset; } } });
		add(w, "visualViewport", vv);
		w.addEventListener("resize", function () { vv.dispatchEvent(new Event("resize")); });
	}
	try { new EventTarget(); } catch (e) {
		var Old = w.EventTarget, New = function EventTarget() {
			var node = document.createTextNode(""), me = this;
			["addEventListener", "removeEventListener", "dispatchEvent"].forEach(function (n) { me[n] = node[n].bind(node); });
		};
		New.prototype = Old ? Old.prototype : {};
		try { w.EventTarget = New; } catch (x) {}
	}

	// Observers: sizes looked at four times a second.
	add(w, "ResizeObserver", (function () {
		var all = [], timer = 0;
		function size(e) { var r = e.getBoundingClientRect(); return { w: r.width, h: r.height }; }
		function look() {
			all.forEach(function (o) {
				var entries = [];
				o._seen.forEach(function (last, e) {
					var s = size(e);
					if (last && last.w === s.w && last.h === s.h) return;
					o._seen.set(e, s);
					var box = [{ inlineSize: s.w, blockSize: s.h }];
					entries.push({ target: e, contentRect: { x: 0, y: 0, top: 0, left: 0, width: s.w, height: s.h, right: s.w, bottom: s.h },
						borderBoxSize: box, contentBoxSize: box, devicePixelContentBoxSize: box });
				});
				if (entries.length) try { o._f.call(o, entries, o); } catch (x) { setTimeout(function () { throw x; }, 0); }
			});
		}
		function ResizeObserver(f) { this._f = f; this._seen = new Map(); }
		ResizeObserver.prototype.observe = function (e) {
			this._seen.set(e, null);
			if (all.indexOf(this) < 0) all.push(this);
			if (!timer) timer = setInterval(look, 250);
			setTimeout(look, 0);
		};
		ResizeObserver.prototype.unobserve = function (e) { this._seen.delete(e); };
		ResizeObserver.prototype.disconnect = function () {
			this._seen.clear();
			all = all.filter(function (o) { return o !== this; }, this);
			if (!all.length) { clearInterval(timer); timer = 0; }
		};
		return ResizeObserver;
	})());
	add(w, "IntersectionObserver", (function () {
		function IntersectionObserver(f) { this._f = f; this.root = null; this.rootMargin = "0px"; this.thresholds = [0]; }
		IntersectionObserver.prototype.observe = function (e) {
			var me = this;
			setTimeout(function () {
				var r = e.getBoundingClientRect();
				me._f([{ target: e, isIntersecting: true, intersectionRatio: 1, boundingClientRect: r, intersectionRect: r, rootBounds: null, time: performance.now() }], me);
			}, 0);
		};
		IntersectionObserver.prototype.unobserve = IntersectionObserver.prototype.disconnect = function () {};
		IntersectionObserver.prototype.takeRecords = function () { return []; };
		return IntersectionObserver;
	})());
	add(w, "BroadcastChannel", (function () {
		function BroadcastChannel(name) { this.name = name; this.onmessage = null; }
		["postMessage", "close", "addEventListener", "removeEventListener"].forEach(function (n) { BroadcastChannel.prototype[n] = function () {}; });
		return BroadcastChannel;
	})());

	// Texts in the reader's language: the plain form is enough here.
	if (w.Intl) {
		add(Intl, "ListFormat", (function () { function F() {} F.prototype.format = function (l) { return Array.from(l).join(", "); }; return F; })());
		add(Intl, "PluralRules", (function () { function F() {} F.prototype.select = function (n) { return n === 1 ? "one" : "other"; }; F.prototype.resolvedOptions = function () { return { locale: "en" }; }; return F; })());
		add(Intl, "RelativeTimeFormat", (function () { function F() {} F.prototype.format = function (n, u) { return n + " " + u; }; return F; })());
		add(Intl, "DisplayNames", (function () { function F() {} F.prototype.of = function (c) { return c; }; return F; })());
		add(Intl, "getCanonicalLocales", function (l) { return [].concat(l || []); });
	}

	// What still fails is written in the app's journal: messages and file
	// names, never what is typed nor the parameters of the addresses.
	var told = 0;
	function tell(kind, text) {
		if (told++ > 25) return;
		try { w.webkit.messageHandlers.fgreport.postMessage(kind + ": " + String(text).slice(0, 300)); } catch (e) {}
	}
	function file(u) { return String(u || "").split(/[?#]/)[0]; }
	w.addEventListener("error", function (e) {
		if (e.target && e.target !== w && e.target.tagName) tell("not loaded", e.target.tagName + " " + file(e.target.src || e.target.href));
		else tell("error", e.message + " @ " + file(e.filename) + ":" + e.lineno);
	}, true);
	w.addEventListener("unhandledrejection", function (e) { tell("rejected", e.reason && (e.reason.message || e.reason)); });
	w.addEventListener("load", function () {
		setTimeout(function () {
			var list = [].slice.call(document.querySelectorAll("input:not([type=hidden]), button")).slice(0, 12).map(function (e) {
				var r = e.getBoundingClientRect(), c = getComputedStyle(e);
				return e.tagName + (e.type ? "/" + e.type : "") + " " + Math.round(r.left) + "," + Math.round(r.top) + " " + Math.round(r.width) + "x" + Math.round(r.height) +
					(c.display === "none" || c.visibility !== "visible" || c.opacity === "0" ? " hidden" : "");
			});
			tell("fields", location.host + " " + w.innerWidth + "x" + w.innerHeight + " " + (list.join(" | ") || "none"));
		}, 4000);
	});
})();
