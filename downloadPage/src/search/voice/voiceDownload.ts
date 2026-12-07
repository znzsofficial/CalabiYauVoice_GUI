import type { VoiceLine } from '../searchApi';
import { downloadBlob, generateZip, saveZip, uniqueFileName } from '../download';
import type { VoiceSectionGroup } from './voiceParser';
import type { VoiceSectionSelections } from './voiceSelection';

export const voiceLanguages = ['cn', 'jp', 'en'] as const;
export type LangKey = (typeof voiceLanguages)[number];
export type SubtitleMode = 'merged' | 'perLine' | 'none';
export type SubtitleFormat = 'full' | 'plain';
export type FolderMode = 'none' | 'lang' | 'category' | 'chapter' | 'both';
export type MergeMode = 'none' | 'byLang' | 'all';
export type NamingMode = 'both' | 'category' | 'subtitle' | 'original' | 'template';
export type AudioExportFormat = 'mp3' | 'wav';
export type WavBitDepth = 16 | 24;

export const langLabels: Record<LangKey, string> = { cn: '中文', jp: '日文', en: '英文' };

export function getAudio(line: VoiceLine, lang: LangKey): string {
  return line[`${lang}Audio`] || '';
}

export function getText(line: VoiceLine, lang: LangKey): string {
  return line[`${lang}Text`] || '';
}

function safeFileName(text: string, fallback: string): string {
  if (!text) return fallback;
  return text.replace(/[<>:"/\\|?*]/g, '').replace(/\s+/g, '_').slice(0, 80) || fallback;
}

function buildFolderPath(folderMode: FolderMode, langKey: LangKey, category: string, filename: string, chapter?: string): string {
  const parts: string[] = [];
  if (folderMode === 'lang' || folderMode === 'both') parts.push(langLabels[langKey]);
  if (folderMode === 'category' || folderMode === 'both') parts.push(safeFileName(category, 'other'));
  if (folderMode === 'chapter' && chapter) parts.push(safeFileName(chapter, 'other'));
  parts.push(filename);
  return parts.join('/');
}

/** Decode MP3 (or other browser-supported audio) to AudioBuffer. Sample rate is the decoded native rate. */
export async function decodeAudioData(data: ArrayBuffer, sharedCtx?: AudioContext): Promise<AudioBuffer> {
  if (sharedCtx) {
    // decodeAudioData may detach the buffer; always pass a copy
    return await sharedCtx.decodeAudioData(data.slice(0));
  }
  const AC = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
  const ctx = new AC();
  try {
    // decodeAudioData may detach the buffer; always pass a copy
    return await ctx.decodeAudioData(data.slice(0));
  } finally {
    await ctx.close().catch(() => {});
  }
}

function writeString(view: DataView, offset: number, text: string): void {
  for (let i = 0; i < text.length; i++) view.setUint8(offset + i, text.charCodeAt(i));
}

function floatToIntSample(sample: number, bitDepth: WavBitDepth): number {
  const s = Math.max(-1, Math.min(1, sample));
  if (bitDepth === 16) return s < 0 ? Math.round(s * 0x8000) : Math.round(s * 0x7fff);
  // 24-bit
  return s < 0 ? Math.round(s * 0x800000) : Math.round(s * 0x7fffff);
}

/** Encode AudioBuffer as PCM WAV. Uses buffer.sampleRate (native decoded rate). */
export function audioBufferToWav(buffer: AudioBuffer, bitDepth: WavBitDepth = 16): ArrayBuffer {
  const numChannels = buffer.numberOfChannels;
  const sampleRate = buffer.sampleRate;
  const numSamples = buffer.length;
  const bytesPerSample = bitDepth / 8;
  const blockAlign = numChannels * bytesPerSample;
  const dataSize = numSamples * blockAlign;
  const ab = new ArrayBuffer(44 + dataSize);
  const view = new DataView(ab);

  writeString(view, 0, 'RIFF');
  view.setUint32(4, 36 + dataSize, true);
  writeString(view, 8, 'WAVE');
  writeString(view, 12, 'fmt ');
  view.setUint32(16, 16, true);
  view.setUint16(20, 1, true); // PCM
  view.setUint16(22, numChannels, true);
  view.setUint32(24, sampleRate, true);
  view.setUint32(28, sampleRate * blockAlign, true);
  view.setUint16(32, blockAlign, true);
  view.setUint16(34, bitDepth, true);
  writeString(view, 36, 'data');
  view.setUint32(40, dataSize, true);

  const channels: Float32Array[] = [];
  for (let c = 0; c < numChannels; c++) channels.push(buffer.getChannelData(c));

  let offset = 44;
  for (let i = 0; i < numSamples; i++) {
    for (let c = 0; c < numChannels; c++) {
      const v = floatToIntSample(channels[c][i] || 0, bitDepth);
      if (bitDepth === 16) {
        view.setInt16(offset, v, true);
        offset += 2;
      } else {
        view.setUint8(offset, v & 0xff);
        view.setUint8(offset + 1, (v >> 8) & 0xff);
        view.setUint8(offset + 2, (v >> 16) & 0xff);
        offset += 3;
      }
    }
  }
  return ab;
}

export async function mp3BufferToWavBlob(data: ArrayBuffer, bitDepth: WavBitDepth = 16, sharedCtx?: AudioContext): Promise<Blob> {
  const audio = await decodeAudioData(data, sharedCtx);
  const wav = audioBufferToWav(audio, bitDepth);
  return new Blob([wav], { type: 'audio/wav' });
}

/** Concatenate AudioBuffers; resamples later buffers if sample rate/channel count differs from the first. */
export async function concatAudioBuffers(buffers: AudioBuffer[], signal?: AbortSignal): Promise<AudioBuffer> {
  if (buffers.length === 0) throw new Error('没有可合并的音频');
  if (buffers.length === 1) return buffers[0];

  const targetRate = buffers[0].sampleRate;
  const targetChannels = buffers[0].numberOfChannels;
  const normalized: AudioBuffer[] = [];

  for (const buf of buffers) {
    signal?.throwIfAborted();
    if (buf.sampleRate === targetRate && buf.numberOfChannels === targetChannels) {
      normalized.push(buf);
      continue;
    }
    const duration = buf.duration;
    const offline = new OfflineAudioContext(targetChannels, Math.ceil(duration * targetRate), targetRate);
    const src = offline.createBufferSource();
    src.buffer = buf;
    src.connect(offline.destination);
    src.start(0);
    normalized.push(await offline.startRendering());
  }

  signal?.throwIfAborted();
  const totalLength = normalized.reduce((sum, b) => sum + b.length, 0);
  const AC = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
  const ctx = new AC({ sampleRate: targetRate });
  try {
    const out = ctx.createBuffer(targetChannels, totalLength, targetRate);
    let offset = 0;
    for (const buf of normalized) {
      for (let c = 0; c < targetChannels; c++) {
        out.getChannelData(c).set(buf.getChannelData(Math.min(c, buf.numberOfChannels - 1)), offset);
      }
      offset += buf.length;
    }
    return out;
  } finally {
    await ctx.close().catch(() => {});
  }
}

export async function mergeMp3BuffersToWav(buffers: ArrayBuffer[], bitDepth: WavBitDepth = 16, signal?: AbortSignal): Promise<Blob> {
  signal?.throwIfAborted();
  const nonEmpty = buffers.filter(buf => buf.byteLength > 0);
  if (nonEmpty.length === 0) throw new Error('没有可合并的音频');
  const AC = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
  const ctx = new AC();
  const decoded: AudioBuffer[] = [];
  try {
    for (const buf of nonEmpty) {
      signal?.throwIfAborted();
      decoded.push(await decodeAudioData(buf, ctx));
    }
  } finally {
    await ctx.close().catch(() => {});
  }
  const merged = await concatAudioBuffers(decoded, signal);
  signal?.throwIfAborted();
  return new Blob([audioBufferToWav(merged, bitDepth)], { type: 'audio/wav' });
}

export function mergeMp3Buffers(buffers: ArrayBuffer[]): Uint8Array {
  const stripped: Uint8Array[] = [];
  for (const buf of buffers) {
    if (buf.byteLength === 0) continue;
    const bytes = new Uint8Array(buf);
    let start = 0;
    let end = bytes.length;

    if (bytes.length >= 10 && bytes[0] === 0x49 && bytes[1] === 0x44 && bytes[2] === 0x33) {
      const sz = ((bytes[6] & 0x7F) << 21) | ((bytes[7] & 0x7F) << 14) | ((bytes[8] & 0x7F) << 7) | (bytes[9] & 0x7F);
      start = Math.min(10 + sz, bytes.length);
    }
    if (bytes.length > 128 && bytes[bytes.length - 128] === 0x54 && bytes[bytes.length - 127] === 0x41 && bytes[bytes.length - 126] === 0x47) {
      end = Math.max(0, bytes.length - 128);
    }

    let foundSync = false;
    while (start < end - 1) {
      if (bytes[start] === 0xFF && (bytes[start + 1] & 0xE0) === 0xE0) { foundSync = true; break; }
      start++;
    }

    if (foundSync && start < end) {
      stripped.push(bytes.slice(start, end));
    } else if (bytes.length > 0) {
      stripped.push(bytes);
    }
  }

  if (stripped.length === 0) return new Uint8Array(0);

  const totalLen = stripped.reduce((s, a) => s + a.length, 0);
  const out = new Uint8Array(totalLen);
  let offset = 0;
  for (const s of stripped) { out.set(s, offset); offset += s.length; }
  return out;
}

type VoiceZipOptions = {
  characterTitle: string;
  mergeMode: MergeMode;
  exportFormat: AudioExportFormat;
  folderMode: FolderMode;
  namingMode: NamingMode;
  namingTemplate: string;
  subtitleMode: SubtitleMode;
  subtitleFormat: SubtitleFormat;
  exportDetailFiles: boolean;
};

type VoiceClip = { line: VoiceLine; lang: LangKey; audioName: string; chapter: string };
type VoiceAudioFile = { path: string; clips: VoiceClip[]; lang?: LangKey };
type VoiceTextFile = { path: string; text: string };
type SelectedVoiceLine = { line: VoiceLine; chapter?: string };
type VoiceSubtitleOptions = Pick<VoiceZipOptions, 'characterTitle' | 'folderMode' | 'subtitleMode' | 'subtitleFormat' | 'exportDetailFiles'>;
type VoiceSubtitleExport = { fileName: string; format: 'txt' | 'zip'; textFiles: VoiceTextFile[] };

function languageFilePath(folderMode: FolderMode, lang: LangKey, category: string, name: string): string {
  return folderMode === 'lang' || folderMode === 'both' ? buildFolderPath(folderMode, lang, category, name) : name;
}

function clipFileName(clip: VoiceClip, index: number, opts: VoiceZipOptions, categoryCounts: Map<string, number>): string {
  const { line, lang, audioName } = clip;
  const audioExt = /\.(mp3|wav|ogg|flac)$/i;
  let name = audioName;
  if (opts.namingMode === 'both') {
    name = `${safeFileName(line.category, '')}_${safeFileName(getText(line, lang), audioName)}`;
  } else if (opts.namingMode === 'category') {
    const category = line.category || 'voice';
    const number = (categoryCounts.get(category) ?? 0) + 1;
    categoryCounts.set(category, number);
    name = `${safeFileName(category, '')}_${String(number).padStart(3, '0')}`;
  } else if (opts.namingMode === 'subtitle') {
    name = safeFileName(getText(line, lang), audioName);
  } else if (opts.namingMode === 'template') {
    const replacements: Record<string, string> = {
      category: safeFileName(line.category, 'voice'),
      text: safeFileName(getText(line, lang), String(index)),
      lang,
      index: String(index + 1),
      original: audioName.replace(audioExt, ''),
    };
    name = opts.namingTemplate.replace(/\{(\w+)\}/g, (match, key: string) => replacements[key] ?? match);
  }
  return `${name.replace(audioExt, '')}.${opts.exportFormat}`;
}

function buildAudioFiles(clips: VoiceClip[], opts: VoiceZipOptions): VoiceAudioFile[] {
  if (opts.mergeMode === 'all') {
    return [{ path: `${opts.characterTitle}-合并.${opts.exportFormat}`, clips }];
  }
  if (opts.mergeMode === 'byLang') {
    const files: VoiceAudioFile[] = [];
    for (const lang of voiceLanguages) {
      const languageClips = clips.filter(clip => clip.lang === lang);
      if (languageClips.length === 0) continue;
      const name = `${opts.characterTitle}-${langLabels[lang]}-合并.${opts.exportFormat}`;
      files.push({ path: languageFilePath(opts.folderMode, lang, 'merged', name), clips: languageClips, lang });
    }
    return files;
  }

  const usedNames = new Set<string>();
  const categoryCounts = new Map<string, number>();
  return clips.map((clip, index) => {
    const name = uniqueFileName(clipFileName(clip, index, opts, categoryCounts), usedNames);
    const path = buildFolderPath(opts.folderMode, clip.lang, clip.line.category, name, clip.chapter);
    return { path, clips: [clip] };
  });
}

function buildTextFiles(lines: SelectedVoiceLine[], languages: ReadonlySet<LangKey>, opts: VoiceSubtitleOptions): VoiceTextFile[] {
  const files: VoiceTextFile[] = [];
  const plain = opts.subtitleFormat === 'plain';

  if (opts.subtitleMode === 'merged') {
    for (const lang of languages) {
      const entries: string[] = [];
      for (const { line } of lines) {
        const text = getText(line, lang);
        if (!text) continue;
        entries.push(plain ? text : `[${line.category}]\n${text}`);
      }
      const text = entries.join(plain ? '\n' : '\n\n').trim();
      if (!text) continue;
      const name = `subtitles_${langLabels[lang]}.txt`;
      files.push({ path: languageFilePath(opts.folderMode, lang, 'subtitles', name), text: `${text}\n` });
    }
  } else if (opts.subtitleMode === 'perLine') {
    const usedNames = new Set<string>();
    const langCounters: Record<LangKey, number> = { cn: 0, jp: 0, en: 0 };
    for (const { line, chapter } of lines) {
      for (const lang of languages) {
        const text = getText(line, lang);
        if (!text) continue;
        const number = String(++langCounters[lang]).padStart(3, '0');
        const category = plain ? '' : `_${safeFileName(line.category, 'other')}`;
        const name = uniqueFileName(`${number}${category}_${lang}.txt`, usedNames);
        files.push({ path: buildFolderPath(opts.folderMode, lang, line.category, name, chapter), text });
      }
    }
  }

  if (opts.exportDetailFiles) {
    const usedNames = new Set<string>();
    for (const [index, { line, chapter }] of lines.entries()) {
      const entries: string[] = [];
      for (const lang of languages) {
        const text = getText(line, lang);
        if (text) entries.push(`[${langLabels[lang]}] ${text}`);
      }
      if (entries.length === 0) continue;
      const category = line.category || 'other';
      const prefix = safeFileName(category, String(index + 1));
      const number = String(index + 1).padStart(3, '0');
      const name = uniqueFileName(`${prefix}_${number}.txt`, usedNames);
      files.push({ path: buildFolderPath(opts.folderMode, 'cn', category, name, chapter), text: entries.join('\n').trim() });
    }
  }

  return files;
}

function* selectedVoiceLines(sections: readonly VoiceSectionGroup[], selections: VoiceSectionSelections) {
  for (const [sectionIndex, section] of sections.entries()) {
    const selected = selections[sectionIndex];
    if (!selected) continue;
    for (const index of selected) {
      const line = section.lines[index];
      if (line) yield { line, chapter: section.title };
    }
  }
}

export function buildVoiceSubtitleExport(
  sections: readonly VoiceSectionGroup[],
  selections: VoiceSectionSelections,
  languages: ReadonlySet<LangKey>,
  opts: VoiceSubtitleOptions,
): VoiceSubtitleExport | null {
  const selectedLanguages = [...languages];
  const lines: SelectedVoiceLine[] = [];
  for (const item of selectedVoiceLines(sections, selections)) {
    if (selectedLanguages.some(lang => getText(item.line, lang))) lines.push(item);
  }
  const textFiles = buildTextFiles(lines, languages, opts);
  if (textFiles.length === 0) return null;
  if (textFiles.length === 1 && !textFiles[0].path.includes('/')) {
    return { fileName: `${opts.characterTitle}-${textFiles[0].path}`, format: 'txt', textFiles };
  }
  const date = new Date().toISOString().slice(0, 10);
  return { fileName: `${opts.characterTitle}-字幕-${date}.zip`, format: 'zip', textFiles };
}

export async function saveVoiceSubtitleExport(plan: VoiceSubtitleExport, signal: AbortSignal): Promise<void> {
  signal.throwIfAborted();
  if (plan.format === 'txt') {
    downloadBlob(new Blob([plan.textFiles[0].text], { type: 'text/plain;charset=utf-8' }), plan.fileName);
    return;
  }
  const zip = await generateZip();
  signal.throwIfAborted();
  for (const { path, text } of plan.textFiles) zip.file(path, text);
  await saveZip(zip, plan.fileName, signal);
}

/** Plan actual ZIP paths before downloads so the preview and writer use the same entries. */
export function buildVoiceZipEntries(
  sections: readonly VoiceSectionGroup[],
  selections: VoiceSectionSelections,
  languages: ReadonlySet<LangKey>,
  opts: VoiceZipOptions,
): { audioFiles: VoiceAudioFile[]; textFiles: VoiceTextFile[]; clipCount: number } {
  const clips: VoiceClip[] = [];
  const lines: SelectedVoiceLine[] = [];
  for (const { line, chapter } of selectedVoiceLines(sections, selections)) {
    const before = clips.length;
    for (const lang of languages) {
      const audioName = getAudio(line, lang);
      if (audioName) clips.push({ line, lang, audioName, chapter });
    }
    if (clips.length > before) lines.push({ line });
  }
  if (clips.length === 0) return { audioFiles: [], textFiles: [], clipCount: 0 };
  return { audioFiles: buildAudioFiles(clips, opts), textFiles: buildTextFiles(lines, languages, opts), clipCount: clips.length };
}
