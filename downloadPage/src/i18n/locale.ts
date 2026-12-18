import { derived, writable } from 'svelte/store';
import { englishName } from './glossary';
import { messages } from './messages';

type Preference = 'system' | 'zh' | 'en';
const key = 'calabiyau.ui.language';
const valid = (value: unknown): Preference => value === 'en' || value === 'zh' ? value : 'system';

function read(): Preference {
  try { return valid(localStorage.getItem(key)); }
  catch { return 'system'; }
}

function detect() {
  return navigator.languages.map(tag => tag.split('-')[0]).find(code => code === 'zh' || code === 'en') ?? 'zh';
}

const preference = writable(read());
const system = writable(detect());
export const language = { subscribe: preference.subscribe };
export function choose(value: string) {
  const next = valid(value);
  preference.set(next);
  try { localStorage.setItem(key, next); } catch { /* Private browsing can disable storage. */ }
}

window.addEventListener('languagechange', () => system.set(detect()));
window.addEventListener('storage', event => {
  if (event.key === key || event.key === null) preference.set(read());
});

export const english = derived([preference, system], ([choice, detected]) =>
  (choice === 'system' ? detected : choice) === 'en');
export const t = derived(english, en => (id: keyof typeof messages) => messages[id][en ? 1 : 0]);
export const gameName = derived(english, en => en ? englishName : (name: string) => name);
