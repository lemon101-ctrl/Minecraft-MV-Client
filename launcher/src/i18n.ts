// All 13 languages are bundled: no network request is ever needed for text.
import en from "./locales/en.json";
import it from "./locales/it.json";
import ar from "./locales/ar.json";
import es from "./locales/es.json";
import fr from "./locales/fr.json";
import de from "./locales/de.json";
import pt from "./locales/pt.json";
import ru from "./locales/ru.json";
import tr from "./locales/tr.json";
import pl from "./locales/pl.json";
import zh from "./locales/zh.json";
import ja from "./locales/ja.json";
import ko from "./locales/ko.json";

type Dict = Record<string, string>;
export const LOCALES: Record<string, Dict> = { en, it, ar, es, fr, de, pt, ru, tr, pl, zh, ja, ko };
const RTL = new Set(["ar"]);

let current = "en";

export function detect(pref: string): string {
  if (pref && pref !== "auto" && LOCALES[pref]) return pref;
  for (const l of navigator.languages ?? [navigator.language]) {
    const base = l.toLowerCase().split("-")[0];
    if (LOCALES[base]) return base;
  }
  return "en";
}

export function setLanguage(code: string) {
  current = LOCALES[code] ? code : "en";
  document.documentElement.lang = current;
  document.documentElement.dir = RTL.has(current) ? "rtl" : "ltr";
  apply();
}

export function t(key: string, vars: Record<string, string | number> = {}): string {
  let s = LOCALES[current][key] ?? LOCALES.en[key] ?? key;
  for (const [k, v] of Object.entries(vars)) s = s.split(`{${k}}`).join(String(v));
  return s;
}

export function apply(root: ParentNode = document) {
  root.querySelectorAll<HTMLElement>("[data-i18n]").forEach((el) => (el.textContent = t(el.dataset.i18n!)));
  root.querySelectorAll<HTMLElement>("[data-i18n-title]").forEach((el) => (el.title = t(el.dataset.i18nTitle!)));
  root.querySelectorAll<HTMLInputElement>("[data-i18n-placeholder]").forEach((el) => (el.placeholder = t(el.dataset.i18nPlaceholder!)));
}

export function currentLanguage() {
  return current;
}
