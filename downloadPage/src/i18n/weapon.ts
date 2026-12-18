import { derived } from 'svelte/store';
import notes from './data/weapon-notes.json';
import { english } from './locale';
import { englishBuild, englishMetrics, formatWeaponState, metrics } from '../weaponStats';

// A changed source note must never inherit an outdated numerical claim.
const translations = new Map(Object.entries(notes));
export const weaponNote = derived(english, en => (text: string) => en ? translations.get(text) ?? text : text);
export const buildName = derived(english, en => en ? englishBuild : formatWeaponState);
export const metricLabels = derived(english, en => en ? englishMetrics : metrics);
