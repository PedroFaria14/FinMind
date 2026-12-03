import { HttpErrorResponse, HttpHeaders, HttpResponse } from '@angular/common/http';
import { parseAssistantHistory } from './assistant-models';
import { parseSpeech, parseTranscript, pcmWav, validateWav, validateSynthesizedWav } from './audio-models';
import { audioError } from './assistant-errors';

describe('Audio response and file boundaries', () => {
  it('requires Gemini consent metadata and accepts only matching WAV speech headers', () => {
    const history = { items: [], pagination: { page: 0, size: 20, totalItems: 0, totalPages: 0 }, mode: 'GEMINI', providerConsentRequired: true };
    expect(parseAssistantHistory(history).mode).toBe('GEMINI');
    expect(() => parseAssistantHistory({ ...history, providerConsentRequired: false })).toThrow();
    const headers = new HttpHeaders({ 'X-Assistant-Mode': 'GEMINI', 'X-Audio-Simulated': 'false' });
    const blob = new Blob(['fixture'], { type: 'audio/wav' });
    expect(parseSpeech(new HttpResponse({ body: blob, headers }), 'GEMINI')).toBe(blob);
    expect(() => parseSpeech(new HttpResponse({ body: new Blob(['fixture'], { type: 'audio/mpeg' }), headers }), 'GEMINI')).toThrow();
    expect(() => parseSpeech(new HttpResponse({ body: blob, headers }), 'OPENAI')).toThrow();
    expect(parseTranscript({ mode: 'GEMINI', simulated: false, transcript: 'Texto revisável' }, 'GEMINI')).toBe('Texto revisável');
  });
  it('validates synthesized PCM24k independently from PCM16k input and rejects spoofed WAV', async () => {
    const bytes = await pcmWav(new Float32Array(16000)).arrayBuffer();
    expect(() => validateSynthesizedWav(bytes)).toThrow();
    const view = new DataView(bytes); view.setUint32(24, 24000, true); view.setUint32(28, 48000, true);
    expect(() => validateSynthesizedWav(bytes)).not.toThrow(); expect(() => validateWav(bytes)).toThrow();
    expect(() => validateSynthesizedWav(bytes.slice(0, -1))).toThrow();
    view.setUint32(40, 0xffffffff, true); expect(() => validateSynthesizedWav(bytes)).toThrow();
  });
  it('validates editable transcript, mode, simulation, length and Unicode', () => {
    const transcript = { transcript: '  texto 🪙  ', mode: 'MOCK', simulated: true };
    expect(parseTranscript(transcript, 'MOCK')).toBe('texto 🪙');
    for (const text of ['', ' ', 'x'.repeat(2001), 'a\0b', '\ud800', '\udc00']) expect(() => parseTranscript({ ...transcript, transcript: text }, 'MOCK')).toThrow();
    expect(() => parseTranscript(transcript, 'OPENAI')).toThrow();
    expect(() => parseTranscript({ ...transcript, simulated: false }, 'MOCK')).toThrow();
  });
  it('requires consistent capabilities and fails closed if an older server has none', () => {
    const history = { items: [], pagination: { page: 0, size: 20, totalItems: 0, totalPages: 0 }, mode: 'MOCK', providerConsentRequired: false };
    expect(parseAssistantHistory(history).audio.transcriptionAvailable).toBe(false);
    expect(parseAssistantHistory({ ...history, audio: { transcriptionAvailable: true, speechAvailable: false, simulated: true } }).audio.transcriptionAvailable).toBe(true);
    expect(() => parseAssistantHistory({ ...history, audio: { transcriptionAvailable: true, speechAvailable: true, simulated: false } })).toThrow();
  });
  it('requires bounded MP3 and matching provider headers', () => {
    const headers = new HttpHeaders({ 'X-Assistant-Mode': 'MOCK', 'X-Audio-Simulated': 'true' });
    const blob = new Blob(['fixture'], { type: 'audio/mpeg' });
    expect(parseSpeech(new HttpResponse({ body: blob, headers }), 'MOCK')).toBe(blob);
    for (const body of [null, new Blob(), new Blob(['html'], { type: 'text/html' }), new Blob([new Uint8Array(2_000_001)], { type: 'audio/mpeg' })]) {
      expect(() => parseSpeech(new HttpResponse({ body, headers }), 'MOCK')).toThrow();
    }
    expect(() => parseSpeech(new HttpResponse({ body: blob }), 'MOCK')).toThrow();
    expect(() => parseSpeech(new HttpResponse({ body: blob, headers }), 'OPENAI')).toThrow();
  });
  it('encodes exact mono PCM16 16k WAV within inclusive duration limits', async () => {
    for (const size of [16000, 960000]) {
      const wav = pcmWav(new Float32Array(size)); expect(wav.size).toBe(44 + size * 2); expect(wav.type).toBe('audio/wav');
      const buffer = await wav.arrayBuffer(); expect(() => validateWav(buffer)).not.toThrow();
      const view = new DataView(buffer); expect(view.getUint32(24, true)).toBe(16000); expect(view.getUint16(22, true)).toBe(1);
    }
    for (const size of [15999, 960001]) expect(() => pcmWav(new Float32Array(size))).toThrow();
  });
  it('clamps PCM peaks and does not emit NaN samples', async () => {
    const samples = new Float32Array(16000); samples.set([-2, 2, NaN]); const view = new DataView(await pcmWav(samples).arrayBuffer());
    expect(view.getInt16(44, true)).toBe(-32768); expect(view.getInt16(46, true)).toBe(32767); expect(view.getInt16(48, true)).toBe(0);
  });
  it('rejects spoofed signatures, bad format, truncation and overflowing chunks', async () => {
    const buffer = await pcmWav(new Float32Array(16000)).arrayBuffer();
    expect(() => validateWav(buffer.slice(0, -1))).toThrow();
    for (const offset of [0, 20, 22, 24, 28, 32, 34, 40]) {
      const copy = buffer.slice(0), view = new DataView(copy); view.setUint8(offset, view.getUint8(offset) + 1);
      expect(() => validateWav(copy)).toThrow();
    }
    new DataView(buffer).setUint32(40, 0xffffffff, true); expect(() => validateWav(buffer)).toThrow();
  });
  it('decodes cataloged blob errors without exposing raw remote text', async () => {
    const error = new HttpErrorResponse({ status: 404, error: new Blob([JSON.stringify({ code: 'ASSISTANT_SPEECH_NOT_FOUND', detail: 'private-marker' })], { type: 'application/problem+json' }) });
    expect(await audioError(error)).toContain('Resposta de voz expirada'); expect(await audioError(error)).not.toContain('private-marker');
    expect(await audioError(new HttpErrorResponse({ status: 502, error: new Blob(['<html>private-marker</html>']) }))).not.toContain('private-marker');
  });
});
