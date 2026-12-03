import { HttpResponse } from '@angular/common/http';
import { AssistantMode } from './assistant-models';
import { object } from '../finance/finance-models';

export const MAX_AUDIO_BYTES = 2_000_000;
export function parseTranscript(value: unknown, mode: AssistantMode): string {
  const v = object(value);
  if (v['mode'] !== mode || v['simulated'] !== (mode === 'MOCK') || typeof v['transcript'] !== 'string'
    || !v['transcript'].trim() || v['transcript'].length > 2000 || v['transcript'].includes('\0')
    || /[\uD800-\uDBFF](?![\uDC00-\uDFFF])|(?:^|[^\uD800-\uDBFF])[\uDC00-\uDFFF]/.test(v['transcript'])) throw new Error('Invalid transcript');
  return v['transcript'].trim();
}
export function parseSpeech(response: HttpResponse<Blob>, mode: AssistantMode): Blob {
  const blob = response.body;
  if (!blob || !blob.size || blob.size > MAX_AUDIO_BYTES || blob.type.split(';')[0] !== (mode === 'GEMINI' ? 'audio/wav' : 'audio/mpeg')
    || response.headers.get('X-Assistant-Mode') !== mode || response.headers.get('X-Audio-Simulated') !== String(mode === 'MOCK')) throw new Error('Invalid audio response');
  return blob;
}

/** Exact PCM WAV format used by both microphone conversion and upload; money is never processed here. */
export function pcmWav(samples: Float32Array): Blob {
  if (samples.length < 16000 || samples.length > 960000) throw new Error('Audio duration outside limits');
  const buffer = new ArrayBuffer(44 + samples.length * 2), view = new DataView(buffer);
  function tag(offset: number, text: string) { for (let i = 0; i < text.length; i++) view.setUint8(offset + i, text.charCodeAt(i)); }
  tag(0, 'RIFF'); view.setUint32(4, buffer.byteLength - 8, true); tag(8, 'WAVE'); tag(12, 'fmt '); view.setUint32(16, 16, true);
  view.setUint16(20, 1, true); view.setUint16(22, 1, true); view.setUint32(24, 16000, true); view.setUint32(28, 32000, true);
  view.setUint16(32, 2, true); view.setUint16(34, 16, true); tag(36, 'data'); view.setUint32(40, samples.length * 2, true);
  samples.forEach((value, i) => { const sample = Number.isFinite(value) ? Math.max(-1, Math.min(1, value)) : 0; view.setInt16(44 + i * 2, Math.round(sample * (sample < 0 ? 32768 : 32767)), true); });
  return new Blob([buffer], { type: 'audio/wav' });
}

export function validateWav(buffer: ArrayBuffer): void {
  validatePcmWav(buffer, 16000, 32000);
}
export function validateSynthesizedWav(buffer: ArrayBuffer): void {
  validatePcmWav(buffer, 24000, 2);
}
function validatePcmWav(buffer: ArrayBuffer, sampleRate: number, minimumBytes: number): void {
  const view = new DataView(buffer), length = buffer.byteLength;
  const invalid = () => new Error('Envie WAV PCM16 mono a 16000 Hz, completo, com duração de 1 a 60 segundos e até 2.000.000 bytes.');
  function tag(offset: number, text: string): boolean { return offset + text.length <= length && [...text].every((letter, i) => view.getUint8(offset + i) === letter.charCodeAt(0)); }
  if (length < 44 || length > MAX_AUDIO_BYTES || !tag(0, 'RIFF') || !tag(8, 'WAVE') || view.getUint32(4, true) + 8 !== length) throw invalid();
  let offset = 12, chunks = 0, format = false, data = false;
  while (offset < length) {
    if (++chunks > 32 || offset + 8 > length) throw invalid();
    const size = view.getUint32(offset + 4, true), start = offset + 8, end = start + size;
    if (end > length) throw invalid();
    if (tag(offset, 'fmt ')) {
      if (format || size < 16 || view.getUint16(start, true) !== 1 || view.getUint16(start + 2, true) !== 1 || view.getUint32(start + 4, true) !== sampleRate
        || view.getUint32(start + 8, true) !== sampleRate * 2 || view.getUint16(start + 12, true) !== 2 || view.getUint16(start + 14, true) !== 16) throw invalid();
      format = true;
    } else if (tag(offset, 'data')) {
      if (!format || data || size < minimumBytes || size > sampleRate * 2 * 60 || size % 2 !== 0) throw invalid(); data = true;
    }
    offset = end + size % 2; if (offset > length) throw invalid();
  }
  if (!format || !data) throw invalid();
}
