function () {
	// "Facebook is not available on this browser": returns the sentence, or "".
	// Only short pages without a form: the words can also appear in a help text.
	var body = document.body;
	if (!body) return "";
	var t = (body.innerText || "").replace(/[\u2019\u02bc]/g, "'").replace(/\s+/g, " ").trim();
	if (t.length > 1500 || document.querySelector("input[type=password], input[name=email], input[name=pass]")) return "";
	var said = [
		/(isn't|is not|not) (currently )?(available|supported)( for you)? (on|in|by|with) (this|your) (web )?browser/i,
		/(this|your) (web )?browser (is not|isn't|is no longer) (supported|compatible)|unsupported browser/i,
		/(n'est|n'est actuellement|n'est plus) (pas |plus )?(disponible|prise? en charge|compatible)[^.]{0,30} (ce|cet|votre|ton) navigateur/i,
		/navigateur (n'est )?(pas|plus|non) (pris en charge|compatible|supporté)/i,
		/(in|auf|mit|von) (diesem|deinem) browser nicht|browser (wird )?(nicht|nicht mehr) unterstützt/i,
		/no (está|es) (disponible|compatible) (en|con) (este|tu) navegador|navegador no (es |está )?(compatible|admitido)/i,
		/non è (disponibile|supportato) (su|in|con|da) (questo|il tuo) browser|browser non (è )?(supportato|compatibile)/i,
		/não está disponível (neste|no teu|no seu|nesse) navegador|navegador não (é )?(suportado|compatível)/i,
		/(недоступен|недоступна|не поддерживается)[^.]{0,20} браузер|браузер не поддерживается/i,
		/(此|该|你的|您的)浏览器[^。]{0,8}(不支持|无法使用|不可用)|不支持(此|该|你的|您的)浏览器/
	];
	for (var i = 0; i < said.length; i++) { var m = said[i].exec(t); if (m) return m[0].slice(0, 90); }
	return "";
}
