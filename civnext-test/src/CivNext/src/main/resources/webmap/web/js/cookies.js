// CivNext: маленькие помощники для cookie — карта запоминает, какие слои маркеров посетитель скрыл или включил.
function getCookie(key) {
	var parts = document.cookie ? document.cookie.split('; ') : [];
	for (var i = 0; i < parts.length; i++) {
		var eq = parts[i].indexOf('=');
		if (eq > 0 && decodeURIComponent(parts[i].substring(0, eq)) === key)
			return decodeURIComponent(parts[i].substring(eq + 1));
	}
	return undefined;
}

function setCookie(key, value, days) {
	var expires = new Date(new Date().getTime() + (days || 365) * 86400000).toUTCString();
	document.cookie = encodeURIComponent(key) + '=' + encodeURIComponent(value) + '; path=/; expires=' + expires;
}
